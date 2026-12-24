package org.nemuri.app.reader

import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.details.data.MangaDetails
import org.koitharu.kotatsu.parsers.model.MangaChapter
import java.util.Locale

internal object ReaderChapterSortHelper {

	fun resolveSortedBranchChapters(
		rawDetails: MangaDetails,
		branch: String?,
		mode: ReaderChapterSortMode,
	): Pair<MangaDetails, List<MangaChapter>> {
		val engineOrder = when (mode) {
			ReaderChapterSortMode.NAME -> ChaptersSortOrder.NAME
			else -> ChaptersSortOrder.SOURCE
		}
		val detailsOrdered = rawDetails.withChaptersOrder(engineOrder)
		val baseList = (detailsOrdered.chapters[branch] ?: detailsOrdered.allChapters).distinctBy { it.id }
		val finalChapters = sortChaptersByNumberIfRequested(baseList, mode)
		return detailsOrdered to finalChapters
	}

	fun sortChaptersByNumberIfRequested(
		chapters: List<MangaChapter>,
		mode: ReaderChapterSortMode,
	): List<MangaChapter> {
		if (mode != ReaderChapterSortMode.NUMBER) return chapters
		return chapters.sortedWith(
			compareBy<MangaChapter> { ch -> ch.volume.takeIf { v -> v > 0 } ?: 0 }
				.thenBy { ch -> if (ch.number > 0f) ch.number else Float.MAX_VALUE },
		)
	}

	fun formatCompactBytes(bytes: Long): String {
		if (bytes <= 0L) return "Custom"
		val mb = bytes.toFloat() / (1024f * 1024f)
		return if (mb >= 10f) "${mb.toInt()} MB" else String.format(Locale.US, "%.1f MB", mb)
	}
}
