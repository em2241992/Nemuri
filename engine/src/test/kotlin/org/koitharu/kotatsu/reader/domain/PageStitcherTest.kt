package org.koitharu.kotatsu.reader.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
	fun twoNormalVerticalPages_neverMergedOrSkipped() {
		val raw = makePages(3)
		val grouped = PageStitcher.groupChapterSlicesPure(
			chapterId = 10L,
			rawPages = raw,
			boundsList = listOf(1000 to 1400, 1000 to 1400, 1000 to 1400),
			isWebtoon = false,
		)

		assertEquals(3, grouped.size)
		grouped.forEachIndexed { idx, page ->
			assertFalse(page.isStitched)
			assertEquals(idx, page.index)
			assertEquals(idx, page.endIndex)
		}
	}

	@Test
	fun unknownOrOversizedRelativePages_neverAbsorbed() {
		val raw = makePages(2)
		assertEquals(
			2,
			PageStitcher.groupChapterSlicesPure(
				chapterId = 10L,
				rawPages = raw,
				boundsList = listOf(1000 to 1400, null),
				isWebtoon = false,
			).size,
		)
		assertEquals(
			2,
			PageStitcher.groupChapterSlicesPure(
				chapterId = 10L,
				rawPages = raw,
				boundsList = listOf(1000 to 1400, 0 to 0),
				isWebtoon = false,
			).size,
		)
		// 1000x500 is > 0.45 * 1000 (not an orphan sliver relative to 600px height)
		assertEquals(
			2,
			PageStitcher.groupChapterSlicesPure(
				chapterId = 10L,
				rawPages = raw,
				boundsList = listOf(1000 to 600, 1000 to 500),
				isWebtoon = false,
			).size,
		)
		// Short first page followed by normal vertical page must never merge
		assertEquals(
			2,
			PageStitcher.groupChapterSlicesPure(
				chapterId = 10L,
				rawPages = raw,
				boundsList = listOf(1000 to 500, 1000 to 1400),
				isWebtoon = false,
			).size,
		)
	}

	@Test
	fun webtoonMode_neverCollapsesOrSkipsSlivers() {
		val raw = makePages(2)
		val grouped = PageStitcher.groupChapterSlicesPure(
			chapterId = 10L,
			rawPages = raw,
			boundsList = listOf(1000 to 1400, 1000 to 350),
			isWebtoon = true,
		)

		assertEquals(2, grouped.size)
		assertFalse(grouped[0].isStitched)
		assertFalse(grouped[1].isStitched)
	}

	@Test
	fun orphanSliver1000x350_stitchesExact1000x1750WithPrimaryTopAndSliverBottom() {
		val raw = makePages(3)
		val grouped = PageStitcher.groupChapterSlicesPure(
			chapterId = 10L,
			rawPages = raw,
			boundsList = listOf(1000 to 1400, 1000 to 350, 1000 to 1400),
			isWebtoon = false,
		)

		assertEquals(2, grouped.size)
		val first = grouped[0]
		assertTrue(first.isStitched)
		assertEquals(0, first.index)
		assertEquals(1, first.endIndex)
		assertEquals(listOf(1L, 2L), first.stitchedPages.map { it.id })

		val second = grouped[1]
		assertFalse(second.isStitched)
		assertEquals(2, second.index)

		val primaryColor = 0xFF112233.toInt()
		val bottomArtColor = 0xFFAA4455.toInt()
		val sliverColor = 0xFF44CC88.toInt()
		val primaryPixels = IntArray(1000 * 1400) { idx ->
			if (idx >= 1000 * 1390) bottomArtColor else primaryColor
		}
		val sliverPixels = IntArray(1000 * 350) { sliverColor }

		val stitched = PageStitcher.compositePixelSlices(
			listOf(
				Triple(primaryPixels, 1000, 1400),
				Triple(sliverPixels, 1000, 350),
			),
		)
		assertNotNull(stitched)
		val (outPixels, outSize) = stitched!!
		assertEquals(1000 to 1750, outSize)
		// Top row of primary, last row (1399) of primary preserved intact, and sliver starts at row 1400
		assertEquals(primaryColor, outPixels[0])
		assertEquals(bottomArtColor, outPixels[1399 * 1000 + 500])
		assertEquals(sliverColor, outPixels[1400 * 1000 + 500])
		assertEquals(sliverColor, outPixels[1749 * 1000 + 999])
	}

	@Test
	fun safeSolidSeamTrimRows_stopsAtNonUniformArtworkAndCapsAt16Px() {
		val w = 200
		val h = 60
		val white = 0xFFFFFFFF.toInt()
		val black = 0xFF000000.toInt()
		val art = 0xFF3366CC.toInt()
		val pixels = IntArray(w * h) { art }
		// Fill top 8 rows solid white
		for (y in 0 until 8) {
			pixels.fill(white, y * w, (y + 1) * w)
		}
		// Fill bottom 20 rows solid black (should cap trim at 16px)
		for (y in (h - 20) until h) {
			pixels.fill(black, y * w, (y + 1) * w)
		}

		assertEquals(8, PageStitcher.countSafeSolidSeamTrimRows(pixels, w, h, fromBottom = false))
		assertEquals(16, PageStitcher.countSafeSolidSeamTrimRows(pixels, w, h, fromBottom = true))
	}
}
