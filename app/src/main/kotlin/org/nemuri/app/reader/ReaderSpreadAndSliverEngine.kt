package org.nemuri.app.reader

import android.graphics.Rect
import android.util.Size
import org.koitharu.kotatsu.reader.domain.DetectReaderModeUseCase
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage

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
 * Coordinates 1:1 page slots, double-page portrait pairing, and landscape wide-page half splitting
 * without ever absorbing `N+1` pages or creating composite bitmaps.
 */
object ReaderSpreadAndSliverEngine {

	fun isBottomSliver(size: Size): Boolean =
		DetectReaderModeUseCase.isHorizontalSliceSliver(size.width, size.height)

	fun isWideLandscape(size: Size?, sensitivity: Float): Boolean {
		if (size == null) return false
		return isWideLandscapeDimensions(size.width, size.height, sensitivity)
	}

	internal fun isWideLandscapeDimensions(width: Int, height: Int, sensitivity: Float): Boolean {
		if (width <= 0 || height <= 0) return false
		val wideThreshold = 1.35f - (sensitivity.coerceIn(0f, 1f) * 0.35f)
		return (width.toFloat() / height.toFloat()) > wideThreshold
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
		isWebtoon: Boolean = false,
		shiftCoverPage: Boolean = false,
	): List<PagerSpreadSlot> = buildSlotsWithDimensions(
		pages = pages,
		useDoublePages = useDoublePages,
		isRtl = isRtl,
		wideSplitMode = wideSplitMode,
		manualSplitPageIds = manualSplitPageIds,
		manualWholePageIds = manualWholePageIds,
		doublePagesSensitivity = doublePagesSensitivity,
		dimensionsProvider = { pageId -> sizeProvider(pageId)?.let { it.width to it.height } },
		isWebtoon = isWebtoon,
		shiftCoverPage = shiftCoverPage,
	)

	internal fun buildSlotsWithDimensions(
		pages: List<ReaderPage>,
		useDoublePages: Boolean,
		isRtl: Boolean,
		wideSplitMode: WideSplitMode,
		manualSplitPageIds: Set<Long>,
		manualWholePageIds: Set<Long>,
		doublePagesSensitivity: Float,
		dimensionsProvider: (Long) -> Pair<Int, Int>?,
		isWebtoon: Boolean = false,
		shiftCoverPage: Boolean = false,
	): List<PagerSpreadSlot> {
		if (pages.isEmpty()) return emptyList()
		if (isWebtoon) {
			return pages.indices.map { PagerSpreadSlot(primaryIndex = it) }
		}
		fun isWideAt(pageId: Long): Boolean {
			val dims = dimensionsProvider(pageId) ?: return false
			return isWideLandscapeDimensions(dims.first, dims.second, doublePagesSensitivity)
		}
		if (useDoublePages) {
			val built = ArrayList<PagerSpreadSlot>(pages.size)
			var i = 0
			while (i < pages.size) {
				val cur = pages[i]
				val curWide = isWideAt(cur.id)
				val isChapterFirst = i == 0 || pages[i - 1].chapterId != cur.chapterId
				if (shiftCoverPage && isChapterFirst) {
					built += PagerSpreadSlot(primaryIndex = i, isWidePage = curWide)
					i += 1
					continue
				}
				val next = pages.getOrNull(i + 1)
				val nextWide = next != null && isWideAt(next.id)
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
			val isWide = isWideAt(page.id)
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
