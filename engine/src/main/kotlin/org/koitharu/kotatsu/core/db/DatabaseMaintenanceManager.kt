package org.koitharu.kotatsu.core.db

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.backup.local.data.LocalBackupRepository
import org.koitharu.kotatsu.backup.local.domain.BackupUtils
import org.koitharu.kotatsu.backup.local.domain.ExternalBackupStorage
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.progress.Progress
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import java.io.File
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

data class DatabaseHealthSnapshot(
	val dbFileBytes: Long = 0L,
	val walFileBytes: Long = 0L,
	val reclaimableBytes: Long = 0L,
	val totalBytes: Long = 0L,
)

data class DatabaseMaintenanceResult(
	val integrityOk: Boolean = true,
	val integrityMessage: String = "ok",
	val ftsRebuilt: Boolean = false,
	val compacted: Boolean = false,
	val beforeBytes: Long = 0L,
	val afterBytes: Long = 0L,
	val backupLabel: String? = null,
) {
	val reclaimedBytes: Long
		get() = (beforeBytes - afterBytes).coerceAtLeast(0L)
}

@Singleton
class DatabaseMaintenanceManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val database: MangaDatabase,
	private val mangaDataRepository: MangaDataRepository,
	private val localBackupRepositoryProvider: Provider<LocalBackupRepository>,
	private val externalBackupStorageProvider: Provider<ExternalBackupStorage>,
	private val settings: AppSettings,
) {

	private val mutex = Mutex()

	suspend fun inspectHealth(): DatabaseHealthSnapshot = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			readHealthSnapshotLocked()
		}.getOrDefault(DatabaseHealthSnapshot())
	}

	/**
	 * Prunes orphaned records & expired tombstones, verifies SQLite + FTS4 integrity, optionally
	 * writes a `.bk.zip` safety backup, and runs `wal_checkpoint(TRUNCATE)` + `VACUUM` + `PRAGMA optimize`.
	 */
	suspend fun runCheckAndCompact(
		createSafetyBackup: Boolean = settings.isDbBackupBeforeCompactEnabled,
		onlyCompactIfFragmented: Boolean = false,
		onProgress: ((String) -> Unit)? = null,
	): DatabaseMaintenanceResult = mutex.withLock {
		withContext(Dispatchers.IO) {
			val beforeSnap = readHealthSnapshotLocked()

			onProgress?.invoke("Pruning orphaned records & expired tombstones…")
			pruneExpiredRecords()

			onProgress?.invoke("Checking database integrity (PRAGMA quick_check)…")
			val db = database.openHelper.writableDatabase
			val quickCheckMsg = runCatchingCancellable {
				db.query("PRAGMA quick_check(1)").use { cursor ->
					if (cursor.moveToFirst()) cursor.getString(0) else "unknown"
				}
			}.getOrElse { err -> err.localizedMessage ?: "quick_check failed" }

			val integrityOk = quickCheckMsg.equals("ok", ignoreCase = true)
			val ftsRebuilt = checkAndRepairFts(db)

			if (!integrityOk) {
				return@withContext DatabaseMaintenanceResult(
					integrityOk = false,
					integrityMessage = quickCheckMsg,
					ftsRebuilt = ftsRebuilt,
					compacted = false,
					beforeBytes = beforeSnap.totalBytes,
					afterBytes = beforeSnap.totalBytes,
				)
			}

			val postPruneSnap = readHealthSnapshotLocked()
			if (onlyCompactIfFragmented && !shouldAutoVacuum(postPruneSnap.totalBytes, postPruneSnap.reclaimableBytes)) {
				runCatching {
					db.query("PRAGMA optimize").use { it.moveToFirst() }
					db.query("PRAGMA wal_checkpoint(PASSIVE)").use { it.moveToFirst() }
				}
				val afterPassive = readHealthSnapshotLocked()
				return@withContext DatabaseMaintenanceResult(
					integrityOk = true,
					integrityMessage = "ok",
					ftsRebuilt = ftsRebuilt,
					compacted = false,
					beforeBytes = beforeSnap.totalBytes,
					afterBytes = afterPassive.totalBytes,
				)
			}

			var backupLabel: String? = null
			if (createSafetyBackup) {
				onProgress?.invoke("Creating pre-compact safety backup…")
				backupLabel = createSafetyBackupSnapshot()
			}

			onProgress?.invoke("Compacting & defragmenting database (VACUUM)…")
			runCatchingCancellable {
				db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
				db.execSQL("VACUUM")
				db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
				db.query("PRAGMA optimize").use { it.moveToFirst() }
			}.onFailure { err ->
				Log.w(TAG, "Database VACUUM failed cleanly", err)
			}

			val afterSnap = readHealthSnapshotLocked()
			DatabaseMaintenanceResult(
				integrityOk = true,
				integrityMessage = "ok",
				ftsRebuilt = ftsRebuilt,
				compacted = true,
				beforeBytes = beforeSnap.totalBytes,
				afterBytes = afterSnap.totalBytes,
				backupLabel = backupLabel,
			)
		}
	}

	suspend fun pruneExpiredRecords() {
		val now = System.currentTimeMillis()
		val tombstoneCutoff = now - TOMBSTONE_TTL_MS
		val statsRollupCutoff = now - STATS_ROLLUP_TTL_MS
		val mihonMemoCutoff = now - MIHON_MEMO_TTL_MS

		runCatchingCancellable { mangaDataRepository.cleanupDatabase() }
		runCatchingCancellable { database.getTagsDao().gc() }
		runCatchingCancellable { database.getTracksDao().gc() }
		runCatchingCancellable { database.getTrackLogsDao().gc() }

		runCatchingCancellable { database.getFavouritesDao().gc(tombstoneCutoff) }
		runCatchingCancellable { database.getFavouriteCategoriesDao().gc(tombstoneCutoff) }
		runCatchingCancellable { database.getHistoryDao().gc(tombstoneCutoff) }
		runCatchingCancellable { database.getSyncDao().gcTombstones(tombstoneCutoff) }
		runCatchingCancellable { database.getSyncDao().gcRemovedPrefs(tombstoneCutoff) }

		runCatchingCancellable { database.getStatsDao().rollupOldSessions(statsRollupCutoff) }
		runCatchingCancellable { database.getMihonChapterMemoDao().pruneOlderThan(mihonMemoCutoff) }
	}

	private fun checkAndRepairFts(db: androidx.sqlite.db.SupportSQLiteDatabase): Boolean {
		val ftsOk = runCatching {
			db.execSQL("INSERT INTO dim_master_crosswalk_fts(dim_master_crosswalk_fts) VALUES('integrity-check')")
			true
		}.getOrDefault(false)
		if (ftsOk) return false
		return runCatching {
			db.execSQL("INSERT INTO dim_master_crosswalk_fts(dim_master_crosswalk_fts) VALUES('rebuild')")
			true
		}.getOrDefault(false)
	}

	private suspend fun createSafetyBackupSnapshot(): String? {
		val tempFile = BackupUtils.createTempFile(context)
		return try {
			tempFile.outputStream().use { out ->
				ZipOutputStream(out).use { zip ->
					localBackupRepositoryProvider.get().createBackup(zip, MutableStateFlow(Progress.INDETERMINATE))
				}
			}
			if (settings.periodicalBackupDirectory != null) {
				val storage = externalBackupStorageProvider.get()
				storage.put(tempFile)
				if (settings.isPeriodicalBackupTrimEnabled) {
					storage.trim(settings.periodicalBackupMaxCount)
				}
				"Scheduled backup folder"
			} else {
				val dir = File(context.filesDir, SAFETY_BACKUP_DIR).apply { mkdirs() }
				val target = File(dir, "nemuri-precompact-${System.currentTimeMillis()}.bk.zip")
				tempFile.copyTo(target, overwrite = true)
				pruneLocalSafetyBackups(dir, keepCount = MAX_LOCAL_SAFETY_BACKUPS)
				"App safety vault"
			}
		} catch (e: Throwable) {
			if (e is kotlinx.coroutines.CancellationException) throw e
			Log.w(TAG, "Pre-compact safety backup failed cleanly", e)
			null
		} finally {
			tempFile.delete()
		}
	}

	private fun pruneLocalSafetyBackups(dir: File, keepCount: Int) {
		val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".bk.zip") }
			?.sortedByDescending { it.lastModified() }
			?: return
		files.drop(keepCount).forEach { it.delete() }
	}

	private fun readHealthSnapshotLocked(): DatabaseHealthSnapshot {
		val dbFile = context.getDatabasePath(DB_NAME)
		val walFile = File("${dbFile.path}-wal")
		val dbBytes = if (dbFile.isFile) dbFile.length() else 0L
		val walBytes = if (walFile.isFile) walFile.length() else 0L
		val db = database.openHelper.readableDatabase
		val pageSize = runCatching {
			db.query("PRAGMA page_size").use { if (it.moveToFirst()) it.getLong(0) else 4096L }
		}.getOrDefault(4096L)
		val freelistCount = runCatching {
			db.query("PRAGMA freelist_count").use { if (it.moveToFirst()) it.getLong(0) else 0L }
		}.getOrDefault(0L)
		val reclaimable = (freelistCount * pageSize).coerceAtLeast(0L)
		return DatabaseHealthSnapshot(
			dbFileBytes = dbBytes,
			walFileBytes = walBytes,
			reclaimableBytes = reclaimable,
			totalBytes = dbBytes + walBytes,
		)
	}

	internal companion object {
		private const val TAG = "DatabaseMaintenance"
		private const val DB_NAME = "kotatsu-db"
		private const val SAFETY_BACKUP_DIR = "db_safety_backups"
		private const val MAX_LOCAL_SAFETY_BACKUPS = 2
		private const val DAY_MS = 24L * 60L * 60L * 1000L
		private const val TOMBSTONE_TTL_MS = 180L * DAY_MS
		private const val STATS_ROLLUP_TTL_MS = 180L * DAY_MS
		private const val MIHON_MEMO_TTL_MS = 90L * DAY_MS
		private const val AUTO_VACUUM_MIN_BYTES = 4L * 1024L * 1024L
		private const val AUTO_VACUUM_MIN_RATIO = 0.12f

		fun shouldAutoVacuum(totalBytes: Long, reclaimableBytes: Long): Boolean {
			if (reclaimableBytes >= AUTO_VACUUM_MIN_BYTES) return true
			if (totalBytes <= 0L) return false
			return reclaimableBytes.toFloat() / totalBytes.toFloat() >= AUTO_VACUUM_MIN_RATIO
		}
	}
}
