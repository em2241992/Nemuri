package org.nemuri.app.ui.explore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.search.domain.SearchKind

class GlobalSearchCacheTest {

	private data class FakeSource(override val name: String) : MangaSource

	private fun fakeManga(id: Long, source: MangaSource) = Manga(
		id = id,
		title = "Title $id",
		altTitles = emptySet(),
		url = "/manga/$id",
		publicUrl = "https://example.com/manga/$id",
		rating = -1f,
		contentRating = null,
		coverUrl = null,
		tags = emptySet(),
		state = null,
		authors = emptySet(),
		source = source,
	)

	@Test
	fun get_normalizesQueryAndExpiresAfterTtl() {
		var now = 1_000L
		val cache = GlobalSearchCache(clock = { now })
		val source = FakeSource("SRC_A")
		val items = listOf(fakeManga(1L, source))

		assertNull(cache.get(source.name, "Naruto", SearchKind.SIMPLE))
		cache.put(source.name, "  Naruto  ", SearchKind.SIMPLE, items)

		val hit = cache.get(source.name, "naruto", SearchKind.SIMPLE)
		assertNotNull(hit)
		assertEquals(items, hit)
		assertNull(cache.get(source.name, "naruto", SearchKind.AUTHOR))

		now += GlobalSearchCache.TTL_MS
		assertNotNull(cache.get(source.name, "naruto", SearchKind.SIMPLE))

		now += 1L
		assertNull(cache.get(source.name, "naruto", SearchKind.SIMPLE))
	}

	@Test
	fun put_evictsLeastRecentlyUsedEntriesPastMaxEntries() {
		val cache = GlobalSearchCache(clock = { 0L })
		val source = FakeSource("SRC_LRU")

		for (i in 0 until GlobalSearchCache.MAX_ENTRIES) {
			cache.put(source.name, "q$i", SearchKind.SIMPLE, emptyList())
		}
		// Touch q0 so q1 becomes the least recently used entry.
		assertNotNull(cache.get(source.name, "q0", SearchKind.SIMPLE))

		cache.put(source.name, "q_new", SearchKind.SIMPLE, emptyList())

		assertNotNull(cache.get(source.name, "q0", SearchKind.SIMPLE))
		assertNull(cache.get(source.name, "q1", SearchKind.SIMPLE))
		assertNotNull(cache.get(source.name, "q_new", SearchKind.SIMPLE))
	}

	@Test
	fun invalidateSource_removesOnlyMatchingSourceEntries() {
		val cache = GlobalSearchCache(clock = { 100L })
		val sourceA = FakeSource("SRC_A")
		val sourceB = FakeSource("SRC_B")

		cache.put(sourceA.name, "bleach", SearchKind.SIMPLE, listOf(fakeManga(1L, sourceA)))
		cache.put(sourceA.name, "one piece", SearchKind.SIMPLE, listOf(fakeManga(2L, sourceA)))
		cache.put(sourceB.name, "bleach", SearchKind.SIMPLE, listOf(fakeManga(3L, sourceB)))

		cache.invalidateSource(sourceA.name)

		assertNull(cache.get(sourceA.name, "bleach", SearchKind.SIMPLE))
		assertNull(cache.get(sourceA.name, "one piece", SearchKind.SIMPLE))
		assertNotNull(cache.get(sourceB.name, "bleach", SearchKind.SIMPLE))
	}

	@Test
	fun sortSources_ordersPinnedThenHealthyFastestThenCooldown() {
		var now = 10_000L
		val cache = GlobalSearchCache(clock = { now })
		val slow = FakeSource("SLOW")
		val fast = FakeSource("FAST")
		val pinned = FakeSource("PINNED")
		val flaky = FakeSource("FLAKY")
		val unknown = FakeSource("UNKNOWN")

		cache.recordSuccess(slow.name, 4_000L)
		cache.recordSuccess(fast.name, 250L)
		cache.recordSuccess(pinned.name, 8_000L)
		cache.recordSuccess(flaky.name, 100L)
		cache.recordFailure(flaky.name, isSevere = true)

		val sorted = cache.sortSources(
			sources = listOf(slow, flaky, unknown, fast, pinned),
			pinned = setOf(pinned),
		)
		assertEquals(listOf(pinned, fast, unknown, slow, flaky), sorted)

		// Repeated non-severe failures also trigger cooldown on the 2nd consecutive failure.
		cache.recordFailure(fast.name, isSevere = false)
		assertEquals(listOf(pinned, fast, unknown, slow, flaky), cache.sortSources(listOf(slow, flaky, unknown, fast, pinned), setOf(pinned)))
		cache.recordFailure(fast.name, isSevere = false)
		assertEquals(listOf(pinned, unknown, slow, flaky, fast), cache.sortSources(listOf(slow, flaky, unknown, fast, pinned), setOf(pinned)))

		// clearCooldown restores healthy priority while preserving EMA latency.
		cache.clearCooldown(fast.name)
		assertEquals(listOf(pinned, fast, unknown, slow, flaky), cache.sortSources(listOf(slow, flaky, unknown, fast, pinned), setOf(pinned)))

		// recordSuccess also clears cooldown.
		cache.recordSuccess(flaky.name, 100L)
		assertEquals(listOf(pinned, flaky, fast, unknown, slow), cache.sortSources(listOf(slow, flaky, unknown, fast, pinned), setOf(pinned)))

		// Cooldown expires automatically once COOLDOWN_MS elapses.
		cache.recordFailure(unknown.name, isSevere = true)
		assertEquals(unknown, cache.sortSources(listOf(unknown, slow), emptySet()).last())
		now += GlobalSearchCache.COOLDOWN_MS + 1L
		assertEquals(listOf(unknown, slow), cache.sortSources(listOf(slow, unknown), emptySet()))
	}
}
