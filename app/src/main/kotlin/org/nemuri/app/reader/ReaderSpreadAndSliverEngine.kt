package org.nemuri.app.reader

import android.graphics.Rect
import android.util.Size
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import org.nemuri.app.core.config.NemuriTuningDefaults
import kotlin.math.abs

enum class SplitHalf {
	LEFT,
	RIGHT,
}

enum class WideSplitMode(val label: String) {
	OFF("Off"),
	AUTO("Auto Split"),
	MANUAL("Manual Button"),
}

data class PagerSpreadSlot(
	val primaryIndex: Int,
	val secondaryIndex: Int? = null,
	val splitHalf: SplitHalf? = null,
	val isWidePage: Boolean = false,
)

/**
 * Coordinates double-page portrait pairing, landscape wide-page half splitting,
 * and bottom-sliver aspect heuristics so `ReaderActivity` stays focused on rendering.
 */
object ReaderSpreadAndSliverEngine {

	fun isBottomSliver(size: Size): Boolean =
		size.width > 0 &&
			size.height > 0 &&
			(size.height.toFloat() / size.width.toFloat()) < NemuriTuningDefaults.SLIVER_MAX_ASPECT_RATIO

	fun shouldPreConcatenateSliver(primary: Size, next: Size): Boolean {
		if (primary.width <= 0 || primary.height <= 0 || next.width <= 0 || next.height <= 0) {
			return false
		}
		val widthDiff = abs(primary.width - next.width).toFloat() / maxOf(primary.width, next.width).toFloat()
		if (widthDiff > 0.02f) return false
		val combinedRatio = (primary.height + next.height).toFloat() / primary.width.toFloat()
		return isBottomSliver(next) ||
			combinedRatio in NemuriTuningDefaults.COMBINED_PAGE_MIN_RATIO..NemuriTuningDefaults.COMBINED_PAGE_MAX_RATIO
	}

	fun isWideLandscape(size: Size?, sensitivity: Float): Boolean {
		if (size == null || size.width <= 0 || size.height <= 0) return false
		val wideThreshold = 1.35f - (sensitivity.coerceIn(0f, 1f) * 0.35f)
		return (size.width.toFloat() / size.height.toFloat()) > wideThreshold
	}

	fun computeSplitRegion(width: Int, height: Int, half: SplitHalf): Rect {
		val mid = (width / 2).coerceAtLeast(1)
		return when (half) {
			SplitHalf.LEFT -> Rect(0, 0, mid, height)
			SplitHalf.RIGHT -> Rect(mid, 0, width, height)
		}
	}

	fun buildSlots(
		pages: List<ReaderPage>,
		useDoublePages: Boolean,
		isRtl: Boolean,
		wideSplitMode: WideSplitMode,
		manualSplitPageIds: Set<Long>,
		manualWholePageIds: Set<Long>,
		doublePagesSensitivity: Float,
		sizeProvider: (Long) -> Size?,
	): List<PagerSpreadSlot> {
		if (pages.isEmpty()) return emptyList()
		if (useDoublePages) {
			val built = ArrayList<PagerSpreadSlot>(pages.size)
			var i = 0
			while (i < pages.size) {
				val cur = pages[i]
				val next = pages.getOrNull(i + 1)
				val curWide = isWideLandscape(sizeProvider(cur.id), doublePagesSensitivity)
				val nextWide = next != null && isWideLandscape(sizeProvider(next.id), doublePagesSensitivity)
				if (next != null && cur.chapterId == next.chapterId && !curWide && !nextWide) {
					built += PagerSpreadSlot(primaryIndex = i, secondaryIndex = i + 1)
					i += 2
				} else {
					built += PagerSpreadSlot(primaryIndex = i, isWidePage = curWide)
					i += 1
				}
			}
			return built
		}

		val built = ArrayList<PagerSpreadSlot>(pages.size)
		for (i in pages.indices) {
			val page = pages[i]
			val size = sizeProvider(page.id)
			val isWide = isWideLandscape(size, doublePagesSensitivity)
			if (!isWide) {
				built += PagerSpreadSlot(primaryIndex = i)
				continue
			}
			val shouldSplit = when (wideSplitMode) {
				WideSplitMode.OFF -> false
				WideSplitMode.AUTO -> page.id !in manualWholePageIds
				WideSplitMode.MANUAL -> page.id in manualSplitPageIds
			}
			if (!shouldSplit) {
				built += PagerSpreadSlot(primaryIndex = i, isWidePage = true)
			} else if (isRtl) {
				built += PagerSpreadSlot(primaryIndex = i, splitHalf = SplitHalf.RIGHT, isWidePage = true)
				built += PagerSpreadSlot(primaryIndex = i, splitHalf = SplitHalf.LEFT, isWidePage = true)
			} else {
				built += PagerSpreadSlot(primaryIndex = i, splitHalf = SplitHalf.LEFT, isWidePage = true)
				built += PagerSpreadSlot(primaryIndex = i, splitHalf = SplitHalf.RIGHT, isWidePage = true)
			}
		}
		return built
	}
}
