package org.koitharu.kotatsu.alternatives.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.parsers.model.MangaChapter

class MigrateUseCaseMatchingTest {

	@Test
	fun findMatchingChapterPrefersExactVolumeAndNumberBeforeVolumeFallback() {
		val targetChapters = listOf(
			ch(id = 101L, volume = 0, number = 115f),
			ch(id = 102L, volume = 12, number = 115f),
		)

		val exactMatch = MigrateUseCase.findMatchingChapter(targetChapters, volume = 12, number = 115f)
		assertEquals(102L, exactMatch?.id)
	}

	@Test
	fun findMatchingChapterFallsBackToChapterNumberWhenVolumesDiffer() {
		val targetChapters = listOf(
			ch(id = 201L, volume = 12, number = 115f),
			ch(id = 202L, volume = 12, number = 116f),
		)

		// Source A stored volume = 0, Source B stored volume = 12 for Chapter 115
		val fallbackMatch = MigrateUseCase.findMatchingChapter(targetChapters, volume = 0, number = 115f)
		assertEquals(201L, fallbackMatch?.id)
	}

	@Test
	fun findMatchingChapterReturnsNullForNonPositiveNumbers() {
		val targetChapters = listOf(ch(id = 301L, volume = 1, number = 1f))
		assertNull(MigrateUseCase.findMatchingChapter(targetChapters, volume = 1, number = 0f))
	}

	private fun ch(id: Long, volume: Int, number: Float): MangaChapter = MangaChapter(
		id = id,
		title = "Chapter ${number.toInt()}",
		number = number,
		volume = volume,
		url = "/ch/$id",
		scanlator = null,
		uploadDate = 0L,
		branch = null,
		source = UnknownMangaSource,
	)
}
