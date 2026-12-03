package org.koitharu.kotatsu.reader.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.core.model.MissingMangaSource
import org.koitharu.kotatsu.parsers.model.MangaPage

class PageStitcherTest {

	private val source = MissingMangaSource("test")

	private fun makePages(count: Int): List<MangaPage> = List(count) { idx ->
		MangaPage(
			id = (idx + 1).toLong(),
			url = "https://example.org/ch1/page_${idx + 1}.jpg",
			preview = null,
			source = source,
		)
	}

	@Test
	fun pagedAndWebtoonModes_preserveStrictlyOneToOnePageSlotsEvenWithSlivers() {
		val raw = makePages(4)
		val bounds = listOf(1000 to 1400, 1000 to 350, null, 1000 to 1400)

		for (isWebtoon in listOf(false, true)) {
			val grouped = PageStitcher.groupChapterSlicesPure(
				chapterId = 10L,
				rawPages = raw,
				boundsList = bounds,
				isWebtoon = isWebtoon,
			)
			assertEquals(4, grouped.size)
			grouped.forEachIndexed { idx, page ->
				assertFalse("Page $idx must remain unmerged", page.isStitched)
				assertEquals(idx, page.index)
				assertEquals(idx, page.endIndex)
				assertEquals(raw[idx].id, page.id)
			}
		}
	}

	@Test
	fun horizontalSliceSliverDetector_triggersWebtoonModeForFixedSlices() {
		assertTrue(DetectReaderModeUseCase.isHorizontalSliceSliver(1000, 350))
		assertTrue(DetectReaderModeUseCase.isHorizontalSliceSliver(1000, 450))
		assertFalse(DetectReaderModeUseCase.isHorizontalSliceSliver(1000, 600))
		assertFalse(DetectReaderModeUseCase.isHorizontalSliceSliver(2000, 1400))
		assertFalse(DetectReaderModeUseCase.isHorizontalSliceSliver(0, 300))

		// Sliced strip chapter (one sampled slice <= 0.45f aspect) selects Webtoon mode ONLY when Smart Swap is ON
		assertTrue(
			DetectReaderModeUseCase.shouldUseWebtoonForDimensions(
				listOf(1000 to 1400, 1000 to 350, 1000 to 1400),
				allowSliceSlivers = true,
			),
		)
		assertFalse(
			DetectReaderModeUseCase.shouldUseWebtoonForDimensions(
				listOf(1000 to 1400, 1000 to 350, 1000 to 1400),
				allowSliceSlivers = false,
			),
		)
		// Standard portrait manga chapter stays non-webtoon
		assertFalse(
			DetectReaderModeUseCase.shouldUseWebtoonForDimensions(
				listOf(1000 to 1400, 1000 to 1400, 2000 to 1400),
			),
		)
		// Classic tall vertical webtoon still classifies as Webtoon mode
		assertTrue(
			DetectReaderModeUseCase.shouldUseWebtoonForDimensions(
				listOf(800 to 2400, 800 to 2600, 800 to 2200),
			),
		)
	}
}
