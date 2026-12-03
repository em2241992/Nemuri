package org.koitharu.kotatsu.reader.domain

import android.util.Size
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enforces strict 1:1 non-destructive page identity across Paged and Webtoon chapters so
 * `SubsamplingScaleImageView` (`SSIV`) always loads immutable source page URIs directly without
 * composite temp-file generation, bitmap cropping, or `N+1` slot swallowing.
 */
@Singleton
class PageStitcher @Inject constructor() {

	suspend fun groupChapterSlices(
		chapterId: Long,
		rawPages: List<MangaPage>,
		isWebtoon: Boolean,
		boundsProvider: suspend (MangaPage) -> Size?,
	): List<ReaderPage> = rawPages.mapIndexed { idx, page ->
		ReaderPage(page, idx, chapterId)
	}

	companion object {

		fun groupChapterSlicesPure(
			chapterId: Long,
			rawPages: List<MangaPage>,
			boundsList: List<Pair<Int, Int>?>,
			isWebtoon: Boolean,
		): List<ReaderPage> = rawPages.mapIndexed { idx, page ->
			ReaderPage(page, idx, chapterId)
		}

		fun isHorizontalSliceSliver(width: Int, height: Int): Boolean =
			DetectReaderModeUseCase.isHorizontalSliceSliver(width, height)
	}
}
