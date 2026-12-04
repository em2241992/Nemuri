package org.nemuri.app.core.crosswalk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleNormalizerTest {

	@Test
	fun `toCleanSlug strips brackets, edition tags, punctuation, and whitespace`() {
		assertEquals("sololeveling", TitleNormalizer.toCleanSlug("[Official] Solo Leveling (Colored)"))
		assertEquals("sololeveling", TitleNormalizer.toCleanSlug("Solo Leveling: Full Color!"))
		assertEquals("onepiece", TitleNormalizer.toCleanSlug("One Piece [Digital] 【HD】"))
		assertEquals("title", TitleNormalizer.toCleanSlug("[Title]"))
	}

	@Test
	fun `toCleanSlug preserves non-latin CJK scripts`() {
		assertEquals("俺だけレベルアップな件", TitleNormalizer.toCleanSlug("俺だけレベルアップな件 (Official)"))
	}

	@Test
	fun `toSearchableAliases deduplicates tokens and slugs across variants`() {
		val fts = TitleNormalizer.toSearchableAliases(
			listOf(
				"[Official] Tower of God",
				"Kami no Tou",
				"신의 탑",
			),
		)
		val words = fts.split(' ')
		assertTrue("towerofgod" in words)
		assertTrue("kaminotou" in words)
		assertTrue("tower" in words)
		assertTrue("kami" in words)
		assertTrue("신의" in words)
	}

	@Test
	fun `extractAltTitles splits common separators cleanly`() {
		val alts = TitleNormalizer.extractAltTitles("Alias One; Alias Two | Alias Three\nAlias Four")
		assertEquals(listOf("Alias One", "Alias Two", "Alias Three", "Alias Four"), alts)
	}

	@Test
	fun `toNormalizedTokens and jaccardSimilarity support high-precision in-memory title matching`() {
		assertEquals("sololeveling", TitleNormalizer.normalize("[Official] Solo Leveling!"))
		val a = TitleNormalizer.toNormalizedTokens("[Official] That Time I Got Reincarnated as a Slime")
		val b = TitleNormalizer.toNormalizedTokens("That Time I Got Reincarnated as a Slime (Digital)")
		val c = TitleNormalizer.toNormalizedTokens("One Punch Man")
		assertEquals(1.0f, TitleNormalizer.jaccardSimilarity(a, b), 0.001f)
		assertTrue(TitleNormalizer.jaccardSimilarity(a, c) < 0.2f)
	}

	@Test
	fun `clusterLibraryTitles links 100 percent of entries including singletons and enforces numeric guard`() {
		val entries = listOf(
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 1L,
				title = "Solo Leveling",
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 2L,
				title = "[Official] Solo Leveling (Colored)",
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 3L,
				title = "Boku no Hero Academia",
				trackerIds = setOf("al:313"),
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 4L,
				title = "My Hero Academia",
				trackerIds = setOf("al:313"),
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 5L,
				title = "Kagurabachi", // standalone singleton
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 6L,
				title = "Chronicles of the Heavenly Demon Season 1",
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 7L,
				title = "Chronicles of the Heavenly Demon Season 2",
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 8L,
				title = "That Time I Got Reincarnated as a Slime (Digital)",
			),
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = 9L,
				title = "The That Time I Got Reincarnated as a Slime", // high Jaccard >= 0.88 ("the" ignored or similar tokens)
			),
		)

		val summary = TitleNormalizer.clusterLibraryTitles(entries)

		assertEquals(entries.size, summary.totalLibraryCount)
		assertEquals(entries.size, summary.linkedCount)
		assertEquals(6, summary.canonicalGroupCount)
		assertEquals(3, summary.crossSourceDuplicateGroups)

		val season1Cluster = summary.clusters.first { c -> c.members.any { it.mangaId == 6L } }
		val season2Cluster = summary.clusters.first { c -> c.members.any { it.mangaId == 7L } }
		assertTrue(season1Cluster !== season2Cluster)

		val singletonCluster = summary.clusters.first { c -> c.members.any { it.mangaId == 5L } }
		assertEquals(1, singletonCluster.members.size)
	}
}
