package org.nemuri.app.ui.explore

import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.search.domain.SearchKind
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GlobalSearchCache internal constructor(
	private val clock: () -> Long,
) {

	@Inject
	constructor() : this(System::currentTimeMillis)

	private data class CacheKey(
		val sourceName: String,
		val normalizedQuery: String,
		val kind: SearchKind,
	)

	private data class CachedEntry(
		val timestampMs: Long,
		val items: List<Manga>,
	)

	private data class SourceMetric(
		val emaLatencyMs: Long,
		val consecutiveFailures: Int,
		val cooldownUntilMs: Long,
	)

	private val cacheLock = Any()
	private val lruCache = object : LinkedHashMap<CacheKey, CachedEntry>(32, 0.75f, true) {
		override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, CachedEntry>): Boolean {
			return size > MAX_ENTRIES
		}
	}
	private val metrics = ConcurrentHashMap<String, SourceMetric>()

	fun get(sourceName: String, query: String, kind: SearchKind): List<Manga>? {
		val key = CacheKey(sourceName, query.normalizeQuery(), kind)
		val now = clock()
		synchronized(cacheLock) {
			val entry = lruCache[key] ?: return null
			if (now - entry.timestampMs > TTL_MS) {
				lruCache.remove(key)
				return null
			}
			return entry.items
		}
	}

	fun put(sourceName: String, query: String, kind: SearchKind, items: List<Manga>) {
		val key = CacheKey(sourceName, query.normalizeQuery(), kind)
		val entry = CachedEntry(timestampMs = clock(), items = items)
		synchronized(cacheLock) {
			lruCache[key] = entry
		}
	}

	fun invalidateSource(sourceName: String) {
		synchronized(cacheLock) {
			val iterator = lruCache.entries.iterator()
			while (iterator.hasNext()) {
				if (iterator.next().key.sourceName == sourceName) {
					iterator.remove()
				}
			}
		}
	}

	fun recordSuccess(sourceName: String, elapsedMs: Long) {
		val clamped = elapsedMs.coerceIn(MIN_LATENCY_MS, MAX_LATENCY_MS)
		metrics.compute(sourceName) { _, prev ->
			val nextEma = if (prev == null) clamped else ((prev.emaLatencyMs * 3L + clamped) / 4L)
			SourceMetric(
				emaLatencyMs = nextEma,
				consecutiveFailures = 0,
				cooldownUntilMs = 0L,
			)
		}
	}

	fun recordFailure(sourceName: String, isSevere: Boolean) {
		val now = clock()
		metrics.compute(sourceName) { _, prev ->
			val nextFailures = (prev?.consecutiveFailures ?: 0) + 1
			val cooldownUntil = if (isSevere || nextFailures >= FAILURE_THRESHOLD) {
				now + COOLDOWN_MS
			} else {
				prev?.cooldownUntilMs ?: 0L
			}
			SourceMetric(
				emaLatencyMs = prev?.emaLatencyMs ?: DEFAULT_LATENCY_MS,
				consecutiveFailures = nextFailures,
				cooldownUntilMs = cooldownUntil,
			)
		}
	}

	fun clearCooldown(sourceName: String) {
		metrics.computeIfPresent(sourceName) { _, prev ->
			prev.copy(
				consecutiveFailures = 0,
				cooldownUntilMs = 0L,
			)
		}
	}

	fun sortSources(sources: List<MangaSource>, pinned: Set<MangaSource>): List<MangaSource> {
		if (sources.size <= 1) return sources
		val now = clock()
		return sources.sortedWith(
			compareBy<MangaSource>(
				{ it !in pinned },
				{ isInCooldown(it.name, now) },
				{ metrics[it.name]?.emaLatencyMs ?: DEFAULT_LATENCY_MS },
			),
		)
	}

	private fun isInCooldown(sourceName: String, nowMs: Long): Boolean {
		val metric = metrics[sourceName] ?: return false
		return metric.cooldownUntilMs > nowMs
	}

	private fun String.normalizeQuery(): String = trim().lowercase()

	internal companion object {
		const val MAX_ENTRIES = 160
		const val TTL_MS = 5 * 60_000L
		const val DEFAULT_LATENCY_MS = 1_500L
		const val COOLDOWN_MS = 2 * 60_000L
		private const val MIN_LATENCY_MS = 50L
		private const val MAX_LATENCY_MS = 15_000L
		private const val FAILURE_THRESHOLD = 2
	}
}
