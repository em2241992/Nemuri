package org.koitharu.kotatsu.core.db

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import dagger.Reusable
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.util.ext.awaitUniqueWorkInfoByName
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.settings.work.PeriodicWorkScheduler
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Cross-flavor periodic SQLite maintenance worker: prunes orphaned manga/chapters/tags/tracks,
 * retires expired sync tombstones using the safe 180-day TTL, rolls up >180-day stats sessions
 * per UTC calendar day, trims old Mihon chapter memos, and runs `PRAGMA optimize` + passive WAL checkpointing.
 */
@HiltWorker
class DatabaseMaintenanceWorker @AssistedInject constructor(
	@Assisted appContext: Context,
	@Assisted params: WorkerParameters,
	private val database: MangaDatabase,
	private val mangaDataRepository: MangaDataRepository,
) : CoroutineWorker(appContext, params) {

	override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
		try {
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

			runCatching {
				val db = database.openHelper.writableDatabase
				db.query("PRAGMA optimize").use { it.moveToFirst() }
				db.query("PRAGMA wal_checkpoint(PASSIVE)").use { it.moveToFirst() }
			}
			Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (_: Throwable) {
			Result.retry()
		}
	}

	@Reusable
	class Scheduler @Inject constructor(
		private val workManager: WorkManager,
	) : PeriodicWorkScheduler {

		override suspend fun schedule() {
			val constraints = Constraints.Builder()
				.setRequiresDeviceIdle(true)
				.setRequiresBatteryNotLow(true)
				.build()
			val request = PeriodicWorkRequestBuilder<DatabaseMaintenanceWorker>(7, TimeUnit.DAYS)
				.setConstraints(constraints)
				.addTag(TAG)
				.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.HOURS)
				.build()
			workManager
				.enqueueUniquePeriodicWork(TAG, ExistingPeriodicWorkPolicy.UPDATE, request)
				.await()
		}

		override suspend fun unschedule() {
			workManager
				.cancelUniqueWork(TAG)
				.await()
		}

		override suspend fun isScheduled(): Boolean {
			return workManager
				.awaitUniqueWorkInfoByName(TAG)
				.any { !it.state.isFinished }
		}
	}

	private companion object {
		const val TAG = "db_maintenance"
		const val DAY_MS = 24L * 60L * 60L * 1000L
		const val TOMBSTONE_TTL_MS = 180L * DAY_MS
		const val STATS_ROLLUP_TTL_MS = 180L * DAY_MS
		const val MIHON_MEMO_TTL_MS = 90L * DAY_MS
	}
}
