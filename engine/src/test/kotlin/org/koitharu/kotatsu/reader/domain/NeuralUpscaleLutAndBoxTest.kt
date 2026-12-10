package org.koitharu.kotatsu.reader.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs

class NeuralUpscaleLutAndBoxTest {

	@Test
	fun uint8QuantAndDequantLuts_preserveUniformAndEndpointValues() {
		val scale = 1f / 255f
		val zeroPoint = 0
		val quantLut = NeuralUpscaleRunner.buildQuantLutCompat(
			isSignedInt8 = false,
			scale = scale,
			zeroPoint = zeroPoint,
		)
		val dequantLut = NeuralUpscaleRunner.buildDequantLutCompat(
			isSignedInt8 = false,
			scale = scale,
			zeroPoint = zeroPoint,
		)

		assertEquals(0, quantLut[0].toInt() and 0xFF)
		assertEquals(128, quantLut[128].toInt() and 0xFF)
		assertEquals(255, quantLut[255].toInt() and 0xFF)

		for (v in 0..255) {
			val qIdx = quantLut[v].toInt() and 0xFF
			val reconstructed = (dequantLut[qIdx] * 255f + 0.5f).toInt()
			assertEquals(v, reconstructed)
		}
	}

	@Test
	fun int8QuantAndDequantLuts_handleSignedZeroPointRoundTrip() {
		val scale = 1f / 255f
		val zeroPoint = -128
		val quantLut = NeuralUpscaleRunner.buildQuantLutCompat(
			isSignedInt8 = true,
			scale = scale,
			zeroPoint = zeroPoint,
		)
		val dequantLut = NeuralUpscaleRunner.buildDequantLutCompat(
			isSignedInt8 = true,
			scale = scale,
			zeroPoint = zeroPoint,
		)

		assertEquals(-128, quantLut[0].toInt())
		assertEquals(0, quantLut[128].toInt())
		assertEquals(127, quantLut[255].toInt())

		for (v in listOf(0, 17, 64, 128, 200, 255)) {
			val lutIdx = quantLut[v].toInt() and 0xFF
			val back = dequantLut[lutIdx] * 255f
			assert(abs(back - v.toFloat()) <= 1.0f) { "Expected $v ± 1.0, got $back" }
		}
	}

	@Test
	fun nhwc4xTo2xBoxAverage_blends2x2BlockInsteadOfPointSampling() {
		// 4x4 NHWC float output representing a single 1x1 input -> 2x2 output block
		// Top-left quadrant has four pixels: 1.0, 0.0, 0.0, 0.0 per channel -> average = 0.25 -> ~64
		val outW = 4
		val outH = 4
		val outFloat = FloatArray(outW * outH * 3)
		// (0,0) = white (1f)
		outFloat[0] = 1f
		outFloat[1] = 1f
		outFloat[2] = 1f
		// (1,0), (0,1), (1,1) = black (0f)
		// Second 2x2 block at (2..3, 0..1) = half intensity: 0.4, 0.6, 0.4, 0.6 -> avg = 0.5 -> ~128
		fun setPixel(x: Int, y: Int, r: Float, g: Float, b: Float) {
			val base = (y * outW + x) * 3
			outFloat[base] = r
			outFloat[base + 1] = g
			outFloat[base + 2] = b
		}
		setPixel(2, 0, 0.4f, 0.4f, 0.4f)
		setPixel(3, 0, 0.6f, 0.6f, 0.6f)
		setPixel(2, 1, 0.4f, 0.4f, 0.4f)
		setPixel(3, 1, 0.6f, 0.6f, 0.6f)

		val dstPixels = IntArray(4) // 2x2
		NeuralUpscaleRunner.writeNhwcTileCompat(
			outFloat = outFloat,
			outBytes = null,
			outDequantLut = null,
			outW = outW,
			outH = outH,
			modelScale = 4,
			coreStartX = 0,
			coreStartY = 0,
			cw = 1,
			ch = 1,
			dstX0 = 0,
			dstY0 = 0,
			dstW = 2,
			dstH = 2,
			targetScale = 2,
			dstPixels = dstPixels,
		)

		val p00 = dstPixels[0]
		val r00 = (p00 ushr 16) and 0xFF
		assertEquals(64, r00)

		val p10 = dstPixels[1]
		val r10 = (p10 ushr 16) and 0xFF
		assertEquals(128, r10)
	}
}
