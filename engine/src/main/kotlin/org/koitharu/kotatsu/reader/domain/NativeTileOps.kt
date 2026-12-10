package org.koitharu.kotatsu.reader.domain

import java.nio.ByteBuffer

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
		targetScale: Int,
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
			targetScale,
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
		targetScale: Int,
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
		dstPixels: IntArray,
	)
}
