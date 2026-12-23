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

	@Test
	fun floatToHalfAndBack_preservesEndpointsAndMidtones() {
		val samples = floatArrayOf(0f, 1f, 0.5f, 1f / 255f, 254f / 255f, -0.25f)
		for (v in samples) {
			val bits = NeuralUpscaleRunner.floatToHalfBits(v)
			val roundTrip = NeuralUpscaleRunner.halfBitsToFloat(bits)
			assert(abs(roundTrip - v) <= 0.002f) { "Expected ~$v, got $roundTrip (bits=0x${Integer.toHexString(bits.toInt() and 0xFFFF)})" }
		}
	}

	@Test
	fun nchwHalfTileCompat_handles2xAnd4xTo2xBoxAverage() {
		// 2x2 NCHW 2x output -> 2x2 destination
		val outW2 = 2
		val outH2 = 2
		val outPlane2 = outW2 * outH2
		val half2 = ShortArray(outPlane2 * 3)
		// pixel (0,0) = white, (1,0) = mid gray
		val hOne = NeuralUpscaleRunner.floatToHalfBits(1f)
		val hHalf = NeuralUpscaleRunner.floatToHalfBits(0.5f)
		for (c in 0 until 3) {
			half2[c * outPlane2 + 0] = hOne
			half2[c * outPlane2 + 1] = hHalf
		}
		val dst2 = IntArray(4)
		NeuralUpscaleRunner.writeNchwHalfTileCompat(
			outHalf = half2,
			outW = outW2,
			outH = outH2,
			outPlane = outPlane2,
			modelScale = 2,
			coreStartX = 0,
			coreStartY = 0,
			cw = 1,
			ch = 1,
			dstX0 = 0,
			dstY0 = 0,
			dstW = 2,
			dstH = 2,
			targetScale = 2,
			dstPixels = dst2,
		)
		assertEquals(255, (dst2[0] ushr 16) and 0xFF)
		assertEquals(128, (dst2[1] ushr 16) and 0xFF)

		// 4x4 NCHW 4x output -> 2x2 destination via 2x2 box averaging
		val outW4 = 4
		val outH4 = 4
		val outPlane4 = outW4 * outH4
		val half4 = ShortArray(outPlane4 * 3)
		// top-left 2x2 has one 1.0 and three 0.0 -> 0.25 -> ~64
		for (c in 0 until 3) {
			half4[c * outPlane4 + 0] = hOne
			// top-right 2x2 at x=2..3, y=0..1 has two 0.5 and two 0.5 -> 128
			half4[c * outPlane4 + 2] = hHalf
			half4[c * outPlane4 + 3] = hHalf
			half4[c * outPlane4 + outW4 + 2] = hHalf
			half4[c * outPlane4 + outW4 + 3] = hHalf
		}
		val dst4 = IntArray(4)
		NeuralUpscaleRunner.writeNchwHalfTileCompat(
			outHalf = half4,
			outW = outW4,
			outH = outH4,
			outPlane = outPlane4,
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
			dstPixels = dst4,
		)
		assertEquals(64, (dst4[0] ushr 16) and 0xFF)
		assertEquals(128, (dst4[1] ushr 16) and 0xFF)
	}

	@Test
	fun preferredTileSizeForScale_caps4xModelsTo256EvenOnHighRam() {
		assertEquals(512, NeuralUpscaleRunner.preferredTileSizeForScale(highRam = true, expectedScale = 2))
		assertEquals(256, NeuralUpscaleRunner.preferredTileSizeForScale(highRam = true, expectedScale = 4))
		assertEquals(256, NeuralUpscaleRunner.preferredTileSizeForScale(highRam = false, expectedScale = 2))
		assertEquals(256, NeuralUpscaleRunner.preferredTileSizeForScale(highRam = false, expectedScale = 4))
	}
}
