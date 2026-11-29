package org.koitharu.kotatsu.ai.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.core.model.MissingMangaSource
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaTag

class StoryResonanceUseCaseTest {

	private val testSource = MissingMangaSource("test")

	private fun createManga(
		id: Long,
		title: String,
		tags: List<String>,
		description: String,
	): Manga = Manga(
		id = id,
		title = title,
		altTitles = emptySet(),
		url = "/manga/$id",
		publicUrl = "https://example.org/manga/$id",
		rating = 0.9f,
		contentRating = null,
		coverUrl = null,
		tags = tags.map { MangaTag(title = it, key = it.lowercase(), source = testSource) }.toSet(),
		state = null,
		authors = emptySet(),
		description = description,
		source = testSource,
	)

	private fun toCandidate(manga: Manga, tasteWeight: Float = 1f): ResonanceCandidate {
		val tags = manga.tags.map { it.title.lowercase() }.toSet()
		val tokens = StoryResonanceUseCase.extractFeatureTokens("${manga.title} ${manga.description.orEmpty()} ${tags.joinToString(" ")}")
		return ResonanceCandidate(
			manga = manga,
			normalizedTags = tags,
			synopsisTokens = tokens,
			tasteWeight = tasteWeight,
		)
	}

	@Test
	fun scoreResonanceAgainstLibrary_ranksMatchingParallelsHighest() {
		val cozyCooking = createManga(
			id = 1L,
			title = "Dungeon Meshi Pantry",
			tags = listOf("Fantasy", "Cooking", "Slice of Life"),
			description = "Adventurers forage dungeon ingredients and prepare warm stews by the campfire.",
		)
		val tavernWitch = createManga(
			id = 2L,
			title = "Alchemist Innkeeper",
			tags = listOf("Fantasy", "Cooking", "Cozy"),
			description = "A retired mage runs a peaceful countryside inn cooking hearty meals.",
		)
		val brutalMecha = createManga(
			id = 3L,
			title = "Orbital Siege Zero",
			tags = listOf("Sci-Fi", "Mecha", "Tragedy"),
			description = "Squadrons battle across shattered colonies in a grim war of attrition.",
		)

		val targetSynopsis = "A traveling herbalist camps in ancient ruins and cooks comforting fantasy recipes."
		val targetTags = listOf("Fantasy", "Cooking", "Slice of Life")

		val (matchPercent, parallels) = StoryResonanceUseCase.scoreResonanceAgainstLibrary(
			targetMangaId = 99L,
			targetTitle = "Campfire Herbologist",
			targetSynopsis = targetSynopsis,
			targetTags = targetTags,
			libraryCandidates = listOf(
				toCandidate(brutalMecha, tasteWeight = 1.0f),
				toCandidate(cozyCooking, tasteWeight = 1.2f),
				toCandidate(tavernWitch, tasteWeight = 1.0f),
			),
			maxParallels = 2,
		)

		assertTrue("Expected positive taste match for strong overlap, got $matchPercent", matchPercent >= 50)
		assertEquals(2, parallels.size)
		assertEquals(1L, parallels.first().manga.id)
		assertTrue(parallels.none { it.manga.id == 3L })
		assertTrue(parallels.first().similarityPercent >= parallels[1].similarityPercent)
	}

	@Test
	fun scoreResonanceAgainstLibrary_excludesSelfMangaId() {
		val selfManga = createManga(
			id = 42L,
			title = "Self Target",
			tags = listOf("Mystery", "Thriller"),
			description = "Detective investigates locked room clues.",
		)
		val other = createManga(
			id = 43L,
			title = "Rainy Precinct",
			tags = listOf("Mystery", "Drama"),
			description = "Forensic detective solves cold cases.",
		)

		val (_, parallels) = StoryResonanceUseCase.scoreResonanceAgainstLibrary(
			targetMangaId = 42L,
			targetTitle = selfManga.title,
			targetSynopsis = selfManga.description.orEmpty(),
			targetTags = listOf("Mystery", "Thriller"),
			libraryCandidates = listOf(toCandidate(selfManga), toCandidate(other)),
		)

		assertTrue(parallels.none { it.manga.id == 42L })
		assertEquals(listOf(43L), parallels.map { it.manga.id })
	}

	@Test
	fun rankLibraryByNaturalQuery_ranksNaturalVibeQueriesAccurately() {
		val cookingFantasy = createManga(
			id = 10L,
			title = "Hearthfire Kitchen",
			tags = listOf("Fantasy", "Cooking", "Iyashikei"),
			description = "A cozy fantasy story focused on baking bread and cooking stew for woodland travelers.",
		)
		val gagComedy = createManga(
			id = 11L,
			title = "Sakamoto Style",
			tags = listOf("Comedy", "School Life"),
			description = "A deadpan high school student turns everyday classroom chaos into absurdist gag comedy.",
		)
		val darkThriller = createManga(
			id = 12L,
			title = "Crimson Verdict",
			tags = listOf("Horror", "Psychological"),
			description = "Survivors face ruthless courtroom trials inside a sealed bunker.",
		)
		val library = listOf(
			toCandidate(darkThriller),
			toCandidate(cookingFantasy),
			toCandidate(gagComedy),
		)

		val cozyHits = StoryResonanceUseCase.rankLibraryByNaturalQuery("cozy fantasy with cooking", library)
		assertTrue("Expected cookingFantasy to be ranked first for cozy cooking query", cozyHits.isNotEmpty())
		assertEquals(10L, cozyHits.first().manga.id)

		val gagHits = StoryResonanceUseCase.rankLibraryByNaturalQuery("deadpan high school gag comedy", library)
		assertTrue("Expected gagComedy to be ranked first for deadpan gag query", gagHits.isNotEmpty())
		assertEquals(11L, gagHits.first().manga.id)
	}
}
