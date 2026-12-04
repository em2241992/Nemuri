package org.nemuri.app.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.RecapDepth

class WhereWasICacheStoreTest {

	@get:Rule
	val tempFolder = TemporaryFolder()

	private fun makeEntity(
		mangaId: Long,
		chapterId: Long,
		isDetailed: Boolean,
		summary: String = "Summary for $mangaId ch $chapterId detailed=$isDetailed",
	): MangaAiRecapEntity {
		val depth = if (isDetailed) RecapDepth.DETAILED else RecapDepth.BRIEF
		return MangaAiRecapEntity(
			mangaId = mangaId,
			lastChapterId = chapterId,
			chaptersReadCount = 5,
			summaryText = summary,
			engineUsed = MangaAiRecapEntity.encodeEngineWithDepth("Gemini (gemini-2.5-flash)", depth),
			isAiGenerated = true,
			updatedAt = 1_700_000_000_000L,
		)
	}

	@Test
	fun cacheHitAndChapterInvalidation_persistsAcrossReloads() {
		val cacheFile = tempFolder.newFile("where_was_i_cache.json")
		val store = WhereWasICacheStore(cacheFile)

		val brief = makeEntity(mangaId = 42L, chapterId = 100L, isDetailed = false)
		val detailed = makeEntity(mangaId = 42L, chapterId = 100L, isDetailed = true)
		store.put(brief, isDetailed = false)
		store.put(detailed, isDetailed = true)

		assertNotNull(store.get(mangaId = 42L, lastReadChapterId = 100L, isDetailed = false))
		assertNotNull(store.get(mangaId = 42L, lastReadChapterId = 100L, isDetailed = true))
		assertNull(store.get(mangaId = 42L, lastReadChapterId = 101L, isDetailed = false))
		assertNull(store.get(mangaId = 42L, lastReadChapterId = 101L, isDetailed = true))

		val reloaded = WhereWasICacheStore(cacheFile)
		val reloadedBrief = reloaded.get(mangaId = 42L, lastReadChapterId = 100L, isDetailed = false)
		assertNotNull(reloadedBrief)
		assertEquals(brief.summaryText, reloadedBrief?.summaryText)
		assertNull(reloaded.get(mangaId = 42L, lastReadChapterId = 101L, isDetailed = false))
	}

	@Test
	fun lruEviction_capsStoreAtMax500Entries() {
		val cacheFile = tempFolder.newFile("where_was_i_lru.json")
		val store = WhereWasICacheStore(cacheFile)

		for (idx in 1L..505L) {
			store.put(makeEntity(mangaId = idx, chapterId = idx * 10L, isDetailed = false), isDetailed = false)
		}

		assertEquals(WhereWasICacheStore.MAX_ENTRIES, store.size())
		// Oldest 5 entries (1..5) should be evicted while newest (6..505) remain
		assertNull(store.peek(mangaId = 1L, lastReadChapterId = 10L, isDetailed = false))
		assertNull(store.peek(mangaId = 5L, lastReadChapterId = 50L, isDetailed = false))
		assertNotNull(store.peek(mangaId = 6L, lastReadChapterId = 60L, isDetailed = false))
		assertNotNull(store.peek(mangaId = 505L, lastReadChapterId = 5050L, isDetailed = false))

		val reloaded = WhereWasICacheStore(cacheFile)
		assertEquals(WhereWasICacheStore.MAX_ENTRIES, reloaded.size())
		assertNull(reloaded.peek(mangaId = 1L, lastReadChapterId = 10L, isDetailed = false))
		assertNotNull(reloaded.peek(mangaId = 505L, lastReadChapterId = 5050L, isDetailed = false))
	}

	@Test
	fun incognitoTransientPut_doesNotPersistToDisk() {
		val cacheFile = tempFolder.newFile("where_was_i_incognito.json")
		val store = WhereWasICacheStore(cacheFile)
		val entity = makeEntity(mangaId = 99L, chapterId = 300L, isDetailed = false)

		store.put(entity, isDetailed = false, persistToDisk = false)

		assertNotNull(store.peek(mangaId = 99L, lastReadChapterId = 300L, isDetailed = false))
		val reloaded = WhereWasICacheStore(cacheFile)
		assertNull(reloaded.peek(mangaId = 99L, lastReadChapterId = 300L, isDetailed = false))
	}
}
