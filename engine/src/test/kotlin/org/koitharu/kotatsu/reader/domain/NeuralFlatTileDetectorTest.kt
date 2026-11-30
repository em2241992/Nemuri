package org.koitharu.kotatsu.reader.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralFlatTileDetectorTest {

	@Test
	fun solidWhiteAndNearBlackTiles_detectedAsFlat() {
		val whiteTile = IntArray(256 * 256) { 0xFFFFFFFF.toInt() }
		assertTrue(NeuralUpscaleRunner.isFlatTilePixels(whiteTile))

		val darkTileWithMinorVariance = IntArray(256 * 256) { idx ->
			if (idx % 8 == 0) 0xFF070707.toInt() else 0xFF020202.toInt()
		}
		assertTrue(NeuralUpscaleRunner.isFlatTilePixels(darkTileWithMinorVariance))
	}

	@Test
	fun lineArtAndHighContrastTiles_rejectedAsNonFlat() {
		val lineArtTile = IntArray(256 * 256) { idx ->
			val x = idx % 256
			if (x in 120..128) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
		}
		assertFalse(NeuralUpscaleRunner.isFlatTilePixels(lineArtTile))

		val grayNoiseAboveThreshold = IntArray(64 * 64) { idx ->
			if (idx % 8 == 0) 0xFF202020.toInt() else 0xFF343434.toInt()
		}
		assertFalse(NeuralUpscaleRunner.isFlatTilePixels(grayNoiseAboveThreshold))
	}
}
