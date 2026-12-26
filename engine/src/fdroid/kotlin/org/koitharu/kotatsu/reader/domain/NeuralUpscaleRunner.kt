package org.koitharu.kotatsu.reader.domain

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F-Droid flavor stub keeping FOSS builds free of prebuilt ONNX Runtime, LiteRT, and QNN native libraries.
 */
@Singleton
class NeuralUpscaleRunner @Inject constructor() {

	val isSupported: Boolean = false

	private val _activeDelegateLabel = MutableStateFlow("Unavailable (F-Droid FOSS build)")
	val activeDelegateLabel: StateFlow<String> = _activeDelegateLabel.asStateFlow()

	suspend fun upscaleBitmap2x(
		source: Bitmap,
		modelFile: File,
		accelerator: NeuralAccelerator,
		priority: UpscalePriority = UpscalePriority.VISIBLE_NOW,
		ramResidency: NpuRamResidency = NpuRamResidency.READER_OPEN,
		expectedScale: Int = 2,
		priorityProvider: () -> UpscalePriority = { priority },
	): Bitmap = throw UnsupportedOperationException("Neural upscaler requires native runtime (GitHub build)")

	suspend fun onReaderOpened() = Unit

	suspend fun onReaderClosed(ramResidency: NpuRamResidency) = Unit

	fun onTrimMemory(level: Int) = Unit

	fun cancelAllUpscales() = Unit

	suspend fun warmSession(
		modelFile: File,
		accelerator: NeuralAccelerator,
		expectedScale: Int = 2,
	) = Unit

	suspend fun closeSession() = Unit

	companion object {
		const val FLAT_TILE_LUMA_THRESHOLD = 6

		fun isFlatTilePixels(tilePixels: IntArray, maxDelta: Int = FLAT_TILE_LUMA_THRESHOLD): Boolean {
			if (tilePixels.isEmpty()) return true
			var minLuma = 255
			var maxLuma = 0
			var minR = 255
			var maxR = 0
			var minG = 255
			var maxG = 0
			var minB = 255
			var maxB = 0
			var idx = 0
			while (idx < tilePixels.size) {
				val p = tilePixels[idx]
				val r = (p ushr 16) and 0xFF
				val g = (p ushr 8) and 0xFF
				val b = p and 0xFF
				val luma = (r * 77 + g * 150 + b * 29) ushr 8
				if (luma < minLuma) minLuma = luma
				if (luma > maxLuma) maxLuma = luma
				if (r < minR) minR = r
				if (r > maxR) maxR = r
				if (g < minG) minG = g
				if (g > maxG) maxG = g
				if (b < minB) minB = b
				if (b > maxB) maxB = b
				if ((maxLuma - minLuma) > maxDelta ||
					(maxR - minR) > maxDelta ||
					(maxG - minG) > maxDelta ||
					(maxB - minB) > maxDelta
				) {
					return false
				}
				idx += 4
			}
			return true
		}
	}
}
