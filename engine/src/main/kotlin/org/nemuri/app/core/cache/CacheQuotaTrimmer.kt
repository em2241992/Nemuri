package org.nemuri.app.core.cache

import android.content.Context
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.toManga
import org.koitharu.kotatsu.local.data.CacheDir
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

data class CacheUsageReport(
	val npuBytes: Long = 0L,
	val pageBytes: Long = 0L,
	val coverBytes: Long = 0L,
) {
	val totalBytes: Long get() = npuBytes + pageBytes + coverBytes
}

data class CacheTrimResult(
	val freedBytes: Long = 0L,
	val usageAfter: CacheUsageReport = CacheUsageReport(),
	val skippedDueToActiveReader: Boolean = false,
)

/**
 * Rolling LRU disk quota reaper & orphan cover cleaner:
 * - NPU upscale cache (`cache/neural_upscale`, `cache/npu_upscale`): 250 MB cap.
 * - Page cache (`cache/pages`): 400 MB cap.
 * - CoverVault / transient covers: prunes non-library cover files untouched for > 14 days.
 * - Strictly protects any file modified within the last 30 minutes ([RECENT_FILE_GRACE_MS]) and
 *   never auto-trims while [isReaderInForeground] is true.
 */
object CacheQuotaTrimmer {

	const val MAX_NPU_CACHE_BYTES: Long = 250L * 1024L * 1024L
	const val MAX_PAGE_CACHE_BYTES: Long = 400L * 1024L * 1024L
	const val ORPHAN_COVER_MAX_AGE_MS: Long = 14L * 24L * 60L * 60L * 1000L
	const val RECENT_FILE_GRACE_MS: Long = 30L * 60L * 1000L
	const val AUTO_TRIM_INTERVAL_MS: Long = 12L * 60L * 60L * 1000L

	private const val TAG = "CacheQuotaTrimmer"
	private const val PREFS_NAME = "nemuri_cache_quota_prefs"
	private const val KEY_LAST_AUTO_TRIM_MS = "last_auto_trim_ms"

	@Volatile
	var isReaderInForeground: Boolean = false

	private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private val isTrimming = AtomicBoolean(false)

	@EntryPoint
	@InstallIn(SingletonComponent::class)
	internal interface CacheQuotaDbEntryPoint {
		fun mangaDatabase(): MangaDatabase
	}

	fun inspectUsage(context: Context): CacheUsageReport {
		val appCtx = context.applicationContext ?: context
		val npuBytes = resolveNpuCacheDirs(appCtx).sumOf(::computeDirectorySize)
		val pageBytes = resolvePageCacheDirs(appCtx).sumOf(::computeDirectorySize)
		val coverBytes = resolveCoverInspectDirs(appCtx).sumOf(::computeDirectorySize)
		return CacheUsageReport(
			npuBytes = npuBytes,
			pageBytes = pageBytes,
			coverBytes = coverBytes,
		)
	}

	/**
	 * Schedules [trimIfNeeded] asynchronously on [Dispatchers.IO] (debounced once per 12 hours,
	 * skipping whenever the Reader is active or another trim pass is already running).
	 */
	fun trimIfNeededAsync(context: Context) {
		val appCtx = context.applicationContext ?: context
		if (isReaderInForeground) return
		backgroundScope.launch {
			trimIfNeeded(appCtx)
		}
	}

	suspend fun trimIfNeeded(context: Context): CacheTrimResult = withContext(Dispatchers.IO) {
		val appCtx = context.applicationContext ?: context
		if (isReaderInForeground) {
			return@withContext CacheTrimResult(
				freedBytes = 0L,
				usageAfter = inspectUsage(appCtx),
				skippedDueToActiveReader = true,
			)
		}
		val nowMs = System.currentTimeMillis()
		val prefs = runCatching { appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
		val lastTrimMs = prefs?.getLong(KEY_LAST_AUTO_TRIM_MS, 0L) ?: 0L
		if (nowMs - lastTrimMs < AUTO_TRIM_INTERVAL_MS) {
			return@withContext CacheTrimResult(
				freedBytes = 0L,
				usageAfter = inspectUsage(appCtx),
				skippedDueToActiveReader = false,
			)
		}
		val result = trimNow(appCtx, force = false)
		if (!result.skippedDueToActiveReader) {
			runCatching {
				prefs?.edit()?.putLong(KEY_LAST_AUTO_TRIM_MS, System.currentTimeMillis())?.apply()
			}
		}
		result
	}

	suspend fun trimNow(
		context: Context,
		force: Boolean = true,
		protectedCoverHashes: Set<String>? = null,
	): CacheTrimResult = withContext(Dispatchers.IO) {
		val appCtx = context.applicationContext ?: context
		if (!force && isReaderInForeground) {
			return@withContext CacheTrimResult(
				freedBytes = 0L,
				usageAfter = inspectUsage(appCtx),
				skippedDueToActiveReader = true,
			)
		}
		if (!isTrimming.compareAndSet(false, true)) {
			return@withContext CacheTrimResult(
				freedBytes = 0L,
				usageAfter = inspectUsage(appCtx),
			)
		}
		try {
			val nowMs = System.currentTimeMillis()
			val graceMs = RECENT_FILE_GRACE_MS
			var freed = 0L
			freed += trimDirectoriesToQuota(
				dirs = resolveNpuCacheDirs(appCtx),
				maxBytes = MAX_NPU_CACHE_BYTES,
				nowMs = nowMs,
				graceMs = graceMs,
			)
			freed += trimDirectoriesToQuota(
				dirs = resolvePageCacheDirs(appCtx),
				maxBytes = MAX_PAGE_CACHE_BYTES,
				nowMs = nowMs,
				graceMs = graceMs,
			)
			val activeHashes = protectedCoverHashes ?: resolveProtectedLibraryCoverHashes(appCtx)
			freed += trimOrphanCovers(
				context = appCtx,
				protectedHashes = activeHashes,
				maxAgeMs = ORPHAN_COVER_MAX_AGE_MS,
				nowMs = nowMs,
				graceMs = graceMs,
			)
			if (force) {
				runCatching {
					appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
						.edit()
						.putLong(KEY_LAST_AUTO_TRIM_MS, nowMs)
						.apply()
				}
			}
			CacheTrimResult(
				freedBytes = freed,
				usageAfter = inspectUsage(appCtx),
				skippedDueToActiveReader = false,
			)
		} catch (t: Throwable) {
			Log.w(TAG, "Cache quota trim encountered non-fatal error", t)
			CacheTrimResult(usageAfter = runCatching { inspectUsage(appCtx) }.getOrDefault(CacheUsageReport()))
		} finally {
			isTrimming.set(false)
		}
	}

	/**
	 * Enforces [maxBytes] on [dir] using oldest-first (`lastModified` ascending) LRU eviction
	 * while strictly sparing any file modified less than [graceMs] before [nowMs].
	 */
	fun trimDirectoryToQuota(
		dir: File,
		maxBytes: Long,
		nowMs: Long = System.currentTimeMillis(),
		graceMs: Long = RECENT_FILE_GRACE_MS,
	): Long = trimDirectoriesToQuota(
		dirs = listOf(dir),
		maxBytes = maxBytes,
		nowMs = nowMs,
		graceMs = graceMs,
	)

	internal fun trimDirectoriesToQuota(
		dirs: List<File>,
		maxBytes: Long,
		nowMs: Long = System.currentTimeMillis(),
		graceMs: Long = RECENT_FILE_GRACE_MS,
	): Long {
		val files = ArrayList<File>(64)
		var totalBytes = 0L
		for (dir in dirs) {
			if (!dir.exists()) continue
			collectFilesRecursively(dir, files)
		}
		for (f in files) {
			totalBytes += f.length()
		}
		if (totalBytes <= maxBytes) return 0L

		val eligible = files
			.filter { f ->
				val age = nowMs - f.lastModified()
				age >= graceMs
			}
			.sortedBy { it.lastModified() }

		var freed = 0L
		for (file in eligible) {
			if (totalBytes - freed <= maxBytes) break
			val len = file.length()
			val deleted = runCatching { file.delete() }.getOrDefault(false)
			if (deleted) {
				freed += len
			}
		}
		for (dir in dirs) {
			pruneEmptySubdirs(dir, keepRoot = true)
		}
		return freed
	}

	internal fun trimOrphanCoversOlderThan(
		coverDir: File,
		protectedHashes: Set<String>?,
		maxAgeMs: Long = ORPHAN_COVER_MAX_AGE_MS,
		nowMs: Long = System.currentTimeMillis(),
		graceMs: Long = RECENT_FILE_GRACE_MS,
	): Long {
		if (!coverDir.exists()) return 0L
		val files = ArrayList<File>(64)
		collectFilesRecursively(coverDir, files)
		var freed = 0L
		val effectiveMinAge = maxOf(maxAgeMs, graceMs)
		for (file in files) {
			val age = nowMs - file.lastModified()
			if (age < effectiveMinAge) continue
			if (protectedHashes != null) {
				val hashStem = file.name.substringBeforeLast('.')
				if (hashStem in protectedHashes) continue
			}
			val len = file.length()
			if (runCatching { file.delete() }.getOrDefault(false)) {
				freed += len
			}
		}
		pruneEmptySubdirs(coverDir, keepRoot = true)
		return freed
	}

	private fun trimOrphanCovers(
		context: Context,
		protectedHashes: Set<String>?,
		maxAgeMs: Long,
		nowMs: Long,
		graceMs: Long,
	): Long {
		var freed = 0L
		// Transient hero cover cache can safely shed stale entries > 14 days even if DB hash lookup failed.
		for (dir in resolveTransientCoverCacheDirs(context)) {
			freed += trimOrphanCoversOlderThan(
				coverDir = dir,
				protectedHashes = null,
				maxAgeMs = maxAgeMs,
				nowMs = nowMs,
				graceMs = graceMs,
			)
		}
		// Persistent CoverVault shelf thumbs are only pruned when active library hashes were resolved.
		if (protectedHashes != null) {
			val shelfThumbsDir = File(context.filesDir, "cover_vault/thumbs")
			freed += trimOrphanCoversOlderThan(
				coverDir = shelfThumbsDir,
				protectedHashes = protectedHashes,
				maxAgeMs = maxAgeMs,
				nowMs = nowMs,
				graceMs = graceMs,
			)
		}
		return freed
	}

	private suspend fun resolveProtectedLibraryCoverHashes(context: Context): Set<String>? {
		return runCatching {
			val db = EntryPointAccessors.fromApplication(
				context.applicationContext,
				CacheQuotaDbEntryPoint::class.java,
			).mangaDatabase()
			val seeds = db.getFavouritesDao().findDuplicateSeeds()
			val mangaDao = db.getMangaDao()
			val hashes = HashSet<String>(seeds.size)
			for (seed in seeds) {
				val coverUrl = mangaDao.find(seed.mangaId)?.toManga()?.coverUrl?.trim()
				if (!coverUrl.isNullOrEmpty()) {
					hashes.add(sha256Hex(coverUrl))
				}
			}
			hashes
		}.getOrNull()
	}

	private fun resolveNpuCacheDirs(context: Context): List<File> = buildDistinctDirs(context) { root ->
		listOf(
			File(root, "neural_upscale"),
			File(root, "npu_upscale"),
		)
	}

	private fun resolvePageCacheDirs(context: Context): List<File> = buildDistinctDirs(context) { root ->
		listOf(File(root, CacheDir.PAGES.dir))
	}

	private fun resolveTransientCoverCacheDirs(context: Context): List<File> = buildDistinctDirs(context) { root ->
		listOf(File(root, "cover_vault"))
	}

	private fun resolveCoverInspectDirs(context: Context): List<File> = buildList {
		val seen = HashSet<String>()
		val candidates = resolveTransientCoverCacheDirs(context) + File(context.filesDir, "cover_vault")
		for (dir in candidates) {
			if (seen.add(dir.absolutePath)) {
				add(dir)
			}
		}
	}

	private inline fun buildDistinctDirs(
		context: Context,
		mapper: (File) -> List<File>,
	): List<File> {
		val roots = ArrayList<File>(3).apply {
			add(context.cacheDir)
			runCatching { context.externalCacheDirs }.getOrNull()?.forEach { ext ->
				if (ext != null) add(ext)
			}
		}
		val result = ArrayList<File>(roots.size * 2)
		val seen = HashSet<String>()
		for (root in roots) {
			for (candidate in mapper(root)) {
				if (seen.add(candidate.absolutePath)) {
					result.add(candidate)
				}
			}
		}
		return result
	}

	private fun computeDirectorySize(dir: File): Long {
		if (!dir.exists()) return 0L
		val files = ArrayList<File>(32)
		collectFilesRecursively(dir, files)
		var sum = 0L
		for (f in files) {
			sum += f.length()
		}
		return sum
	}

	private fun collectFilesRecursively(dir: File, out: MutableList<File>) {
		val children = dir.listFiles() ?: return
		for (child in children) {
			if (child.isFile) {
				out.add(child)
			} else if (child.isDirectory) {
				collectFilesRecursively(child, out)
			}
		}
	}

	private fun pruneEmptySubdirs(dir: File, keepRoot: Boolean) {
		val children = dir.listFiles() ?: return
		for (child in children) {
			if (child.isDirectory) {
				pruneEmptySubdirs(child, keepRoot = false)
			}
		}
		if (!keepRoot && dir.listFiles().isNullOrEmpty()) {
			runCatching { dir.delete() }
		}
	}

	private fun sha256Hex(input: String): String {
		val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
		val chars = CharArray(digest.size * 2)
		val hex = "0123456789abcdef"
		for (i in digest.indices) {
			val v = digest[i].toInt() and 0xFF
			chars[i * 2] = hex[v ushr 4]
			chars[i * 2 + 1] = hex[v and 0x0F]
		}
		return String(chars)
	}
}
