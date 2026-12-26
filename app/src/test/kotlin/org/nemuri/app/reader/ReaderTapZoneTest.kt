package org.nemuri.app.reader

import org.junit.Assert.assertEquals
import org.junit.Test
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode

class ReaderTapZoneTest {

	@Test
	fun defaultModeLtrSplitsIntoThirds() {
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.10f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZoneAction(0.50f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.90f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = false, isWebtoon = false))
	}

	@Test
	fun defaultModeRtlFlipsPrevAndNext() {
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.10f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = true, isWebtoon = false))
		assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZoneAction(0.50f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = true, isWebtoon = false))
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.90f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = true, isWebtoon = false))
	}

	@Test
	fun webtoonNeverFlipsEvenWhenRtlFlagSet() {
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.10f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = true, isWebtoon = true))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.90f, 0.50f, ReaderTapZoneMode.DEFAULT, isRtl = true, isWebtoon = true))
	}

	@Test
	fun lShapedModeUsesTopAndBottomBands() {
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.50f, 0.10f, ReaderTapZoneMode.L_SHAPED, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.50f, 0.90f, ReaderTapZoneMode.L_SHAPED, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZoneAction(0.50f, 0.50f, ReaderTapZoneMode.L_SHAPED, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.10f, 0.50f, ReaderTapZoneMode.L_SHAPED, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.90f, 0.50f, ReaderTapZoneMode.L_SHAPED, isRtl = false, isWebtoon = false))
	}

	@Test
	fun lShapedModeFlipsInRtlPagedMode() {
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.50f, 0.10f, ReaderTapZoneMode.L_SHAPED, isRtl = true, isWebtoon = false))
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.50f, 0.90f, ReaderTapZoneMode.L_SHAPED, isRtl = true, isWebtoon = false))
	}

	@Test
	fun kindleModeMapsTopBarToHudAndWideRightToNext() {
		assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZoneAction(0.50f, 0.10f, ReaderTapZoneMode.KINDLE, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.10f, 0.50f, ReaderTapZoneMode.KINDLE, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.50f, 0.50f, ReaderTapZoneMode.KINDLE, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.90f, 0.50f, ReaderTapZoneMode.KINDLE, isRtl = false, isWebtoon = false))
	}

	@Test
	fun kindleModeFlipsLeftAndRightInRtl() {
		assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZoneAction(0.10f, 0.05f, ReaderTapZoneMode.KINDLE, isRtl = true, isWebtoon = false))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.10f, 0.50f, ReaderTapZoneMode.KINDLE, isRtl = true, isWebtoon = false))
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.60f, 0.50f, ReaderTapZoneMode.KINDLE, isRtl = true, isWebtoon = false))
	}

	@Test
	fun edgeOnlyModeKeepsWideCenterForHud() {
		assertEquals(TapZoneAction.PREV, resolveTapZoneAction(0.10f, 0.50f, ReaderTapZoneMode.EDGE_ONLY, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZoneAction(0.20f, 0.50f, ReaderTapZoneMode.EDGE_ONLY, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZoneAction(0.80f, 0.50f, ReaderTapZoneMode.EDGE_ONLY, isRtl = false, isWebtoon = false))
		assertEquals(TapZoneAction.NEXT, resolveTapZoneAction(0.90f, 0.50f, ReaderTapZoneMode.EDGE_ONLY, isRtl = false, isWebtoon = false))
	}
}
