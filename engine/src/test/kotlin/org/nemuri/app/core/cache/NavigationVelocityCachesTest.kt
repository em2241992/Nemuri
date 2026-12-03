package org.nemuri.app.core.cache

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.core.model.MissingMangaSource
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaPage

class NavigationVelocityCachesTest {

	private val source = MissingMangaSource("test")

	private fun dummyManga(id: Long): Manga = Manga(
		id = id,
		title = "Title $id",
		altTitles = emptySet(),
		url = "/manga/$id",
		publicUrl = "https://example.org/manga/$id",
		rating = 0f,
		contentRating = null,
		coverUrl = null,
		tags = emptySet(),
		state = null,
		authors = emptySet(),
		source = source,
	)

	private fun dummyPages(chapterId: Long, count: Int = 3): List<MangaPage> = (0 until count).map { idx ->
		MangaPage(
			id = chapterId * 100L + idx,
			url = "/page/$chapterId/$idx.jpg",
			preview = null,
			source = source,
		)
	}

	@After
	fun tearDown() {
		MangaSeedCache.clear()
		ChapterPageManifestCache.clear()
	}

	@Test
	fun mangaSeedCache_storesAndEvictsOldestBeyond24Entries() {
		for (id in 1L..25L) {
			MangaSeedCache.put(dummyManga(id))
		}
		assertNull(MangaSeedCache.get(1L))
		for (id in 2L..25L) {
			assertEquals("Title $id", MangaSeedCache.get(id)?.title)
		}
		MangaSeedCache.invalidate(25L)
		assertNull(MangaSeedCache.get(25L))
	}

	@Test
	fun chapterPageManifestCache_respects3EntryLruAnd10MinuteTtl() {
		val t0 = 1_000_000L
		ChapterPageManifestCache.put(10L, dummyPages(10L), nowMs = t0)
		ChapterPageManifestCache.put(20L, dummyPages(20L), nowMs = t0)
		ChapterPageManifestCache.put(30L, dummyPages(30L), nowMs = t0)
		assertNotNull(ChapterPageManifestCache.get(10L, nowMs = t0 + 1_000L))
		assertNotNull(ChapterPageManifestCache.get(20L, nowMs = t0 + 1_000L))
		assertNotNull(ChapterPageManifestCache.get(30L, nowMs = t0 + 1_000L))

		// Adding a 4th evicts the least-recently-used entry (10L).
		ChapterPageManifestCache.put(40L, dummyPages(40L), nowMs = t0 + 2_000L)
		assertNull(ChapterPageManifestCache.get(10L, nowMs = t0 + 2_000L))
		assertNotNull(ChapterPageManifestCache.get(40L, nowMs = t0 + 2_000L))

		// Still valid within 10-minute TTL, expired cleanly past 10 minutes.
		val justBeforeExpiry = t0 + ChapterPageManifestCache.DEFAULT_TTL_MS
		val expiredTime = t0 + ChapterPageManifestCache.DEFAULT_TTL_MS + 1L
		assertNotNull(ChapterPageManifestCache.get(20L, nowMs = justBeforeExpiry))
		assertNull(ChapterPageManifestCache.get(20L, nowMs = expiredTime))

		ChapterPageManifestCache.invalidate(30L)
		assertNull(ChapterPageManifestCache.get(30L, nowMs = t0 + 5_000L))
	}
}
