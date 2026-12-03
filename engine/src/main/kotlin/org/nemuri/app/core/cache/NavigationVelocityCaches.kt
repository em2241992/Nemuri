package org.nemuri.app.core.cache

import androidx.collection.LruCache
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaPage

/**
 * 24-entry in-memory LRU seed cache populated when a manga card is tapped so Details
 * renders title, cover, author, and metadata on Frame 1 (0ms) while Room/network loads.
 */
object MangaSeedCache {

	private const val MAX_ENTRIES = 24
	private val lock = Any()
	private val cache = LruCache<Long, Manga>(MAX_ENTRIES)

	fun put(manga: Manga) {
		synchronized(lock) {
			cache.put(manga.id, manga)
		}
	}

	fun get(mangaId: Long): Manga? = synchronized(lock) {
		cache.get(mangaId)
	}

	fun invalidate(mangaId: Long) {
		synchronized(lock) {
			cache.remove(mangaId)
		}
	}

	fun clear() {
		synchronized(lock) {
			cache.evictAll()
		}
	}
}

/**
 * 3-entry in-memory LRU page-manifest cache (`chapterId -> List<MangaPage>`) with a 10-minute TTL
 * populated on Details for the active Continue / First-Unread chapter so Reader launches cleanly
 * without waiting for HTML/JSON page-list parsing.
 */
object ChapterPageManifestCache {

	private const val MAX_ENTRIES = 3
	internal const val DEFAULT_TTL_MS = 10 * 60 * 1_000L

	data class CachedManifest(
		val pages: List<MangaPage>,
		val timestampMs: Long,
	)

	private val lock = Any()
	private val cache = LruCache<Long, CachedManifest>(MAX_ENTRIES)

	fun put(
		chapterId: Long,
		pages: List<MangaPage>,
		nowMs: Long = System.currentTimeMillis(),
	) {
		if (pages.isEmpty()) return
		synchronized(lock) {
			cache.put(chapterId, CachedManifest(pages = pages, timestampMs = nowMs))
		}
	}

	fun get(
		chapterId: Long,
		nowMs: Long = System.currentTimeMillis(),
		ttlMs: Long = DEFAULT_TTL_MS,
	): List<MangaPage>? = synchronized(lock) {
		val entry = cache.get(chapterId) ?: return null
		if (nowMs - entry.timestampMs > ttlMs) {
			cache.remove(chapterId)
			return null
		}
		entry.pages
	}

	fun invalidate(chapterId: Long) {
		synchronized(lock) {
			cache.remove(chapterId)
		}
	}

	fun clear() {
		synchronized(lock) {
			cache.evictAll()
		}
	}
}
