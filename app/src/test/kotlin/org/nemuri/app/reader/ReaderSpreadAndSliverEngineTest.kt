package org.nemuri.app.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage

class ReaderSpreadAndSliverEngineTest {

	private fun makePages(count: Int, chapterId: Long = 100L, startId: Long = 1L): List<ReaderPage> =
		(0 until count).map { idx ->
			ReaderPage(
				MangaPage(
					id = startId + idx,
					url = "https://example.com/$chapterId/$idx.jpg",
					preview = null,
					source = UnknownMangaSource,
				),
				index = idx,
				chapterId = chapterId,
			)
		}

	@Test
	fun doublePageNormalPairing_pairsConsecutivePortraitPages() {
		val pages = makePages(5)
		val slots = ReaderSpreadAndSliverEngine.buildSlotsWithDimensions(
			pages = pages,
			useDoublePages = true,
			isRtl = false,
			wideSplitMode = WideSplitMode.OFF,
			manualSplitPageIds = emptySet(),
			manualWholePageIds = emptySet(),
			doublePagesSensitivity = 0.5f,
			dimensionsProvider = { 900 to 1400 },
			shiftCoverPage = false,
		)
		assertEquals(3, slots.size)
		assertEquals(0, slots[0].primaryIndex)
		assertEquals(1, slots[0].secondaryIndex)
		assertEquals(2, slots[1].primaryIndex)
		assertEquals(3, slots[1].secondaryIndex)
		assertEquals(4, slots[2].primaryIndex)
		assertNull(slots[2].secondaryIndex)
	}

	@Test
	fun doublePageShiftCover_emitsCoverSoloPerChapterThenPairsRest() {
		val ch1 = makePages(4, chapterId = 1L, startId = 10L)
		val ch2 = makePages(3, chapterId = 2L, startId = 100L)
		val all = ch1 + ch2
		val slots = ReaderSpreadAndSliverEngine.buildSlotsWithDimensions(
			pages = all,
			useDoublePages = true,
			isRtl = false,
			wideSplitMode = WideSplitMode.OFF,
			manualSplitPageIds = emptySet(),
			manualWholePageIds = emptySet(),
			doublePagesSensitivity = 0.5f,
			dimensionsProvider = { 900 to 1400 },
			shiftCoverPage = true,
		)
		// ch1: (0 solo), (1,2), (3 solo) -> 3 slots; ch2: (4 solo), (5,6) -> 2 slots => 5 total
		assertEquals(5, slots.size)
		assertEquals(0, slots[0].primaryIndex)
		assertNull(slots[0].secondaryIndex)
		assertEquals(1, slots[1].primaryIndex)
		assertEquals(2, slots[1].secondaryIndex)
		assertEquals(3, slots[2].primaryIndex)
		assertNull(slots[2].secondaryIndex)
		assertEquals(4, slots[3].primaryIndex)
		assertNull(slots[3].secondaryIndex)
		assertEquals(5, slots[4].primaryIndex)
		assertEquals(6, slots[4].secondaryIndex)
	}
}
