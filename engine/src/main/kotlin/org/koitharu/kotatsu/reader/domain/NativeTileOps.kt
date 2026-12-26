package org.koitharu.kotatsu.reader.domain

import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * Native C++ / ARM NEON accelerated NPU tile packing & unpacking helpers with
 * automatic fallback to pure Kotlin when running in JVM unit tests or F-Droid FOSS builds.
 */
internal object NativeTileOps {

	@Volatile
	private var loadAttempted = false

	@Volatile
	private var isNativeReady = false

	fun ensureLoaded(): Boolean {
		if (!loadAttempted) {
			synchronized(this) {
				if (!loadAttempted) {
					isNativeReady = runCatching {
						System.loadLibrary("tileops")
						true
					}.getOrDefault(false)
					loadAttempted = true
				}
			}
		}
		return isNativeReady
	}

	fun packArgbToNchwFloat(
		srcPixels: IntArray,
		srcW: Int,
		srcH: Int,
		x0: Int,
		y0: Int,
		pad: Int,
		tileSize: Int,
		outDirectByteBuffer: ByteBuffer,
	): Boolean {
		if (!ensureLoaded() || !outDirectByteBuffer.isDirect) return false
		nativePackArgbToNchwFloat(srcPixels, srcW, srcH, x0, y0, pad, tileSize, outDirectByteBuffer)
		return true
	}

	fun unpackNchwDirectFloatToArgb(
		outDirectFloatBuffer: FloatBuffer,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	): Boolean {
		if (!ensureLoaded() || !outDirectFloatBuffer.isDirect) return false
		nativeUnpackNchwDirectFloatToArgb(
			outDirectFloatBuffer,
			outW,
			outH,
			outPlane,
			modelScale,
			coreStartX,
			coreStartY,
			cw,
			ch,
			dstX0,
			dstY0,
			dstW,
			dstH,
			targetScale,
			featherX,
			featherY,
			dstPixels,
		)
		return true
	}

	fun unpackNchwFloatToArgb(
		outFloat: FloatArray,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int = 0,
		featherY: Int = 0,
		dstPixels: IntArray,
	): Boolean {
		if (!ensureLoaded()) return false
		nativeUnpackNchwFloatToArgb(
			outFloat,
			outW,
			outH,
			outPlane,
			modelScale,
			coreStartX,
			coreStartY,
			cw,
			ch,
			dstX0,
			dstY0,
			dstW,
			dstH,
			targetScale,
			featherX,
			featherY,
			dstPixels,
		)
		return true
	}

	fun unpackNhwcFloatToArgb(
		outFloat: FloatArray,
		outW: Int,
		outH: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int = 0,
		featherY: Int = 0,
		dstPixels: IntArray,
	): Boolean {
		if (!ensureLoaded()) return false
		nativeUnpackNhwcFloatToArgb(
			outFloat,
			outW,
			outH,
			modelScale,
			coreStartX,
			coreStartY,
			cw,
			ch,
			dstX0,
			dstY0,
			dstW,
			dstH,
			targetScale,
			featherX,
			featherY,
			dstPixels,
		)
		return true
	}

	fun packArgbToNchwHalf(
		srcPixels: IntArray,
		srcW: Int,
		srcH: Int,
		x0: Int,
		y0: Int,
		pad: Int,
		tileSize: Int,
		outDirectByteBuffer: ByteBuffer,
	): Boolean {
		if (!ensureLoaded() || !outDirectByteBuffer.isDirect) return false
		nativePackArgbToNchwHalf(srcPixels, srcW, srcH, x0, y0, pad, tileSize, outDirectByteBuffer)
		return true
	}

	fun unpackNchwDirectHalfToArgb(
		outDirectShortBuffer: ShortBuffer,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	): Boolean {
		if (!ensureLoaded() || !outDirectShortBuffer.isDirect) return false
		nativeUnpackNchwDirectHalfToArgb(
			outDirectShortBuffer,
			outW,
			outH,
			outPlane,
			modelScale,
			coreStartX,
			coreStartY,
			cw,
			ch,
			dstX0,
			dstY0,
			dstW,
			dstH,
			targetScale,
			featherX,
			featherY,
			dstPixels,
		)
		return true
	}

	fun unpackNchwHalfToArgb(
		outHalf: ShortArray,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int = 0,
		featherY: Int = 0,
		dstPixels: IntArray,
	): Boolean {
		if (!ensureLoaded()) return false
		nativeUnpackNchwHalfToArgb(
			outHalf,
			outW,
			outH,
			outPlane,
			modelScale,
			coreStartX,
			coreStartY,
			cw,
			ch,
			dstX0,
			dstY0,
			dstW,
			dstH,
			targetScale,
			featherX,
			featherY,
			dstPixels,
		)
		return true
	}

	private external fun nativePackArgbToNchwFloat(
		srcPixels: IntArray,
		srcW: Int,
		srcH: Int,
		x0: Int,
		y0: Int,
		pad: Int,
		tileSize: Int,
		outDirectByteBuffer: ByteBuffer,
	)

	private external fun nativeUnpackNchwDirectFloatToArgb(
		outDirectFloatBuffer: FloatBuffer,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	)

	private external fun nativeUnpackNchwFloatToArgb(
		outFloat: FloatArray,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	)

	private external fun nativeUnpackNhwcFloatToArgb(
		outFloat: FloatArray,
		outW: Int,
		outH: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	)

	private external fun nativePackArgbToNchwHalf(
		srcPixels: IntArray,
		srcW: Int,
		srcH: Int,
		x0: Int,
		y0: Int,
		pad: Int,
		tileSize: Int,
		outDirectByteBuffer: ByteBuffer,
	)

	private external fun nativeUnpackNchwDirectHalfToArgb(
		outDirectShortBuffer: ShortBuffer,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	)

	private external fun nativeUnpackNchwHalfToArgb(
		outHalf: ShortArray,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		targetScale: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	)
}
