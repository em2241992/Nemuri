package org.koitharu.kotatsu.ai.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.nemuri.app.core.ai.AiPromptVault
import org.koitharu.kotatsu.core.model.MissingMangaSource
import org.koitharu.kotatsu.parsers.model.MangaChapter

class CharacterCodexUseCaseTest {

	private val testSource = MissingMangaSource("test")

	private fun chapter(id: Long, number: Float, title: String?): MangaChapter = MangaChapter(
		id = id,
		title = title,
		number = number,
		volume = 0,
		url = "/ch/$id",
		scanlator = null,
		uploadDate = 0L,
		branch = null,
		source = testSource,
	)

	@Test
	fun buildQuarantinedContext_strictlyStopsAtCurrentReadChapter() {
		val chapters = listOf(
			chapter(101L, 1f, "Arrival at Elderglen with Kaelen"),
			chapter(102L, 2f, "The Silver Guild Oath"),
			chapter(103L, 3f, "Betrayal by TraitorousVesper"),
			chapter(104L, 4f, "SecretFinale Demon King Reveal"),
		)
		val bookmarks = listOf(
			101L to "Kaelen introduced as blacksmith mentor",
			102L to "Silver Guild crest explanation",
			103L to "SPOILER: TraitorousVesper kills the king",
			104L to "SPOILER: SecretFinale resurrects the dragon",
		)

		val slice = CharacterCodexUseCase.buildQuarantinedContext(
			orderedChapters = chapters,
			currentChapterId = 102L,
			synopsisText = "Young apprentice Alistair seeks the lost forge of Elderglen.",
			bookmarkChaptersAndNotes = bookmarks,
		)

		assertEquals(2, slice.readChapterCount)
		assertEquals(listOf(101L, 102L), slice.readChapters.map { it.id })

		val joinedTitles = slice.readChapters.mapNotNull { it.title }.joinToString(" | ")
		assertTrue(joinedTitles.contains("Kaelen"))
		assertFalse("Unread chapter 3 leaked!", joinedTitles.contains("TraitorousVesper"))
		assertFalse("Unread chapter 4 leaked!", joinedTitles.contains("SecretFinale"))

		val joinedBookmarks = slice.quarantinedBookmarkNotes.joinToString(" | ")
		assertTrue(joinedBookmarks.contains("blacksmith mentor"))
		assertFalse("Unread bookmark leaked!", joinedBookmarks.contains("TraitorousVesper"))
		assertFalse("Unread bookmark leaked!", joinedBookmarks.contains("SecretFinale"))

		val joinedSuggested = slice.suggestedEntities.joinToString(" | ")
		assertFalse("Unread entity leaked into chips!", joinedSuggested.contains("TraitorousVesper"))
		assertFalse("Unread entity leaked into chips!", joinedSuggested.contains("SecretFinale"))
	}

	@Test
	fun buildQuarantinedContext_handlesNullCurrentChapterWithoutLeakingChapters() {
		val chapters = listOf(
			chapter(201L, 1f, "HiddenFutureChapter"),
		)
		val slice = CharacterCodexUseCase.buildQuarantinedContext(
			orderedChapters = chapters,
			currentChapterId = null,
			synopsisText = "Prologue premise about Ranger Mira.",
			bookmarkChaptersAndNotes = listOf(201L to "SpoilerNoteInCh1"),
		)

		assertEquals(0, slice.readChapterCount)
		assertTrue(slice.readChapters.isEmpty())
		assertTrue(slice.quarantinedBookmarkNotes.isEmpty())
		assertFalse(slice.suggestedEntities.contains("HiddenFutureChapter"))
	}

	@Test
	fun promptVaultCodexPrompt_neverContainsUnreadStrings() {
		val chapters = listOf(
			chapter(1L, 1f, "Meeting Soren at White Harbor"),
			chapter(2L, 2f, "The Midnight Assassin Plot"),
		)
		val slice = CharacterCodexUseCase.buildQuarantinedContext(
			orderedChapters = chapters,
			currentChapterId = 1L,
			synopsisText = "Soren is a cartographer mapping northern islands.",
			bookmarkChaptersAndNotes = listOf(
				1L to "White Harbor tide chart",
				2L to "SecretAssassinName unmasked",
			),
		)

		val (systemPrompt, userPrompt) = AiPromptVault.buildCharacterCodexPrompt(
			mangaTitle = "Northern Charts",
			entityQuery = "Who is Soren?",
			lastReadChapterLabel = slice.quarantinedChapterLabel,
			quarantinedSynopsis = "Soren is a cartographer mapping northern islands.",
			readChapterTitles = slice.readChapters.mapNotNull { it.title },
			readBookmarkNotes = slice.quarantinedBookmarkNotes,
		)
		val fullPrompt = "$systemPrompt\n$userPrompt"
		assertTrue(fullPrompt.contains("White Harbor"))
		assertFalse(fullPrompt.contains("Midnight Assassin"))
		assertFalse(fullPrompt.contains("SecretAssassinName"))
	}

	@Test
	fun buildWhereWasIPrompt_briefModeFocusesOnRecentFiveChaptersWithoutUnreadLeaks() {
		val allChapters = listOf(
			chapter(1L, 1f, "Awakening"),
			chapter(2L, 2f, "Double Dungeon"),
			chapter(3L, 3f, "System Quest"),
			chapter(4L, 4f, "Red Gate Ambush"),
			chapter(5L, 5f, "High Orc Citadel"),
			chapter(6L, 6f, "Jeju Island Raid"),
			chapter(7L, 7f, "UnreadShadowMonarchFinale"),
		)
		val (quarantinedRead, _) = AiPromptVault.quarantineReadChapters(allChapters, currentChapterId = 6L)
		val recentFiveLabels = quarantinedRead.takeLast(5).map { ch ->
			"Ch. ${ch.number.toInt()}: ${ch.title}"
		}

		val (systemPrompt, userPrompt) = AiPromptVault.buildWhereWasIPrompt(
			mangaTitle = "Solo Leveling",
			lastReadChapterLabel = "Ch. 6: Jeju Island Raid",
			narrativeStorySheet = "E-rank hunter Jin-Woo gains the System and rises in strength.",
			recentReadChapters = recentFiveLabels,
			isDetailed = false,
			spoilerRule = "Stop strictly at Ch. 6.",
		)

		assertTrue(systemPrompt.contains("Sentence 1 (Premise Anchor)"))
		assertTrue(systemPrompt.contains("Sentences 2–3 (What Recently Happened)"))
		assertTrue(userPrompt.contains("Ch. 2: Double Dungeon"))
		assertTrue(userPrompt.contains("Ch. 6: Jeju Island Raid"))
		assertFalse(userPrompt.contains("Ch. 1: Awakening"))
		assertFalse(userPrompt.contains("UnreadShadowMonarchFinale"))
	}

	@Test
	fun buildCharacterCodexPrompt_includesCanonicalRosterAndForbidsGenericPlaceholders() {
		val (systemPrompt, userPrompt) = AiPromptVault.buildCharacterCodexPrompt(
			mangaTitle = "Solo Leveling",
			entityQuery = "Who is he?",
			lastReadChapterLabel = "Ch. 12",
			quarantinedSynopsis = "Hunters awaken magical abilities to battle dungeon monsters.",
			readChapterTitles = listOf("Gate Opening", "Double Dungeon"),
			readBookmarkNotes = emptyList(),
			knownCharacterRoster = listOf(
				"Sung Jin-Woo (MAIN) — E-rank hunter who unlocks the System.",
				"Cha Hae-In (SUPPORTING) — S-rank swordswoman.",
			),
			canonicalAltTitles = listOf("Ore dake Level Up na Ken"),
		)

		assertTrue(userPrompt.contains("Sung Jin-Woo"))
		assertTrue(userPrompt.contains("Cha Hae-In"))
		assertTrue(systemPrompt.contains("The Protagonist"))
		assertTrue(systemPrompt.contains("proper character names", ignoreCase = true))
	}
}
