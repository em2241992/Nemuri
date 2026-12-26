package org.nemuri.app.core.crosswalk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartAliasHelperTest {

	private val elfCandidate = RemoteTitleCandidate(
		titleEnglish = "The Apothecary Is Gonna Make This Ragged Elf Happy",
		titleRomaji = "Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san",
		titleNative = "ボロボロのエルフさんを幸せにする薬売りさん",
		synonyms = listOf(
			"The Apothecary Is Gonna Make This Ragged Elf Happy (Webcomic)",
			"Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san (Webcomic)",
		),
	)

	@Test
	fun `english query prioritizes romaji auto fallback and preserves webcomic and native chips`() {
		val plan = SmartAliasHelper.buildSearchAliasPlan(
			query = "The Apothecary Is Gonna Make This Ragged Elf Happy",
			localAliases = emptyList(),
			remoteCandidate = elfCandidate,
		)
		assertEquals(
			"Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san",
			plan.autoFallbackQueries.first(),
		)
		assertTrue(plan.displayChips.contains("Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san"))
		assertTrue(plan.displayChips.any { it.contains("(Webcomic)") })
		assertTrue(plan.displayChips.contains("ボロボロのエルフさんを幸せにする薬売りさん"))
	}

	@Test
	fun `romaji query prioritizes english auto fallback`() {
		val plan = SmartAliasHelper.buildSearchAliasPlan(
			query = "Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san",
			localAliases = emptyList(),
			remoteCandidate = elfCandidate,
		)
		assertEquals(
			"The Apothecary Is Gonna Make This Ragged Elf Happy",
			plan.autoFallbackQueries.first(),
		)
	}

	@Test
	fun `webcomic query falls back to stripped romaji and stripped english base`() {
		val plan = SmartAliasHelper.buildSearchAliasPlan(
			query = "The Apothecary Is Gonna Make This Ragged Elf Happy (Webcomic)",
			localAliases = emptyList(),
			remoteCandidate = elfCandidate,
		)
		assertTrue(plan.autoFallbackQueries.contains("Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san"))
		assertTrue(plan.autoFallbackQueries.contains("The Apothecary Is Gonna Make This Ragged Elf Happy"))
		assertTrue(plan.displayChips.contains("Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san (Webcomic)"))
	}

	@Test
	fun `bracketed official tag query generates clean base fallback`() {
		val plan = SmartAliasHelper.buildSearchAliasPlan(
			query = "Solo Leveling [Official]",
			localAliases = emptyList(),
			remoteCandidate = null,
		)
		assertEquals(listOf("Solo Leveling"), plan.autoFallbackQueries)
	}

	@Test
	fun `aliasStorageKey keeps serialized and webcomic editions distinct`() {
		val serializedKey = SmartAliasHelper.aliasStorageKey("The Apothecary Is Gonna Make This Ragged Elf Happy")
		val webcomicKey = SmartAliasHelper.aliasStorageKey("The Apothecary Is Gonna Make This Ragged Elf Happy (Webcomic)")
		assertNotEquals(serializedKey, webcomicKey)
		assertTrue(webcomicKey.endsWith("#webcomic"))
		assertFalse(serializedKey.endsWith("#webcomic"))
	}

	@Test
	fun `scoreCandidateMatch prefers matching edition and vetoes sequels spinoffs and novels`() {
		val webcomicCand = RemoteTitleCandidate(
			titleEnglish = "The Apothecary Is Gonna Make This Ragged Elf Happy (Webcomic)",
			titleRomaji = "Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san (Webcomic)",
		)
		val serializedCand = RemoteTitleCandidate(
			titleEnglish = "The Apothecary Is Gonna Make This Ragged Elf Happy",
			titleRomaji = "Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san",
		)
		val novelCand = RemoteTitleCandidate(
			titleEnglish = "The Apothecary Is Gonna Make This Ragged Elf Happy (Light Novel)",
		)
		val sequelCand = RemoteTitleCandidate(
			titleEnglish = "The Apothecary Is Gonna Make This Ragged Elf Happy 2",
		)

		val webQuery = "The Apothecary Is Gonna Make This Ragged Elf Happy (Webcomic)"
		val webScore = SmartAliasHelper.scoreCandidateMatch(webQuery, webcomicCand, preferEditionMatch = true)
		val serScore = SmartAliasHelper.scoreCandidateMatch(webQuery, serializedCand, preferEditionMatch = true)
		val novelScore = SmartAliasHelper.scoreCandidateMatch(webQuery, novelCand, preferEditionMatch = true)
		val seqScore = SmartAliasHelper.scoreCandidateMatch(webQuery, sequelCand, preferEditionMatch = true)

		assertTrue("Expected webcomic match ($webScore) > serialized ($serScore)", webScore > serScore)
		assertEquals(0f, novelScore, 0.001f)
		assertEquals(0f, seqScore, 0.001f)
	}

	@Test
	fun `matchesQueryLocally matches english romaji japanese webcomic and compact slugs`() {
		val title = "The Apothecary Is Gonna Make This Ragged Elf Happy"
		val alts = listOf("Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san")
		val extras = listOf(
			"ボロボロのエルフさんを幸せにする薬売りさん",
			"The Apothecary Is Gonna Make This Ragged Elf Happy (Webcomic)",
		)

		assertTrue(SmartAliasHelper.matchesQueryLocally("boroboro", title, alts, extras))
		assertTrue(SmartAliasHelper.matchesQueryLocally("ボロボロ", title, alts, extras))
		assertTrue(SmartAliasHelper.matchesQueryLocally("ragged elf (webcomic)", title, alts, extras))
		assertTrue(SmartAliasHelper.matchesQueryLocally("boroboronoelfsan", title, alts, extras))
		assertFalse(SmartAliasHelper.matchesQueryLocally("berserk", title, alts, extras))
	}

	@Test
	fun `mergeAltTitleStrings preserves existing aliases, drops blanks, and keeps webcomic distinct`() {
		val merged = SmartAliasHelper.mergeAltTitleStrings(
			existingRaw = "  \nBoroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san\n\n",
			incomingRaw = "boroboro no elf-san wo shiawase ni suru kusuriuri-san\nBoroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san (Webcomic)\n   ",
		)
		assertEquals(
			"Boroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san\nBoroboro no Elf-san wo Shiawase ni Suru Kusuriuri-san (Webcomic)",
			merged,
		)
		assertNull(SmartAliasHelper.mergeAltTitleStrings("   ", "\n\n"))
	}
}
