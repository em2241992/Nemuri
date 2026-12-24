package org.nemuri.app.reader

import org.junit.Assert.assertEquals
import org.junit.Test
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.parsers.model.MangaChapter

class ReaderChapterSortHelperTest {

	private fun chapter(
		id: Long,
		number: Float,
		volume: Int = 0,
		title: String = "Ch $id",
	) = MangaChapter(
		id = id,
		title = title,
		number = number,
		volume = volume,
		url = "https://example.com/$id",
		scanlator = null,
		uploadDate = 0L,
		branch = null,
		source = UnknownMangaSource,
	)

	@Test
	fun sortChaptersByNumberOrdersByVolumeThenChapterNumber() {
		val c1 = chapter(id = 1L, number = 10f, volume = 2)
		val c2 = chapter(id = 2L, number = 2f, volume = 1)
		val c3 = chapter(id = 3L, number = 1f, volume = 1)
		val unnumbered = chapter(id = 4L, number = 0f, volume = 0)
		val c0 = chapter(id = 5L, number = 1.5f, volume = 0)

		val sorted = ReaderChapterSortHelper.sortChaptersByNumberIfRequested(
			chapters = listOf(c1, c2, unnumbered, c3, c0),
			mode = ReaderChapterSortMode.NUMBER,
		)

		assertEquals(listOf(5L, 4L, 3L, 2L, 1L), sorted.map { it.id })
	}

	@Test
	fun sortChaptersPreservesOrderForSourceAndNameModes() {
		val input = listOf(
			chapter(id = 10L, number = 5f),
			chapter(id = 20L, number = 1f),
		)

		assertEquals(
			listOf(10L, 20L),
			ReaderChapterSortHelper.sortChaptersByNumberIfRequested(input, ReaderChapterSortMode.SOURCE).map { it.id },
		)
		assertEquals(
			listOf(10L, 20L),
			ReaderChapterSortHelper.sortChaptersByNumberIfRequested(input, ReaderChapterSortMode.NAME).map { it.id },
		)
	}

	@Test
	fun formatCompactBytesFormatsZeroSub10AndLargeValues() {
		assertEquals("Custom", ReaderChapterSortHelper.formatCompactBytes(0L))
		assertEquals("Custom", ReaderChapterSortHelper.formatCompactBytes(-5L))
		assertEquals("2.5 MB", ReaderChapterSortHelper.formatCompactBytes((2.5 * 1024 * 1024).toLong()))
		assertEquals("12 MB", ReaderChapterSortHelper.formatCompactBytes(12L * 1024 * 1024))
	}
}
