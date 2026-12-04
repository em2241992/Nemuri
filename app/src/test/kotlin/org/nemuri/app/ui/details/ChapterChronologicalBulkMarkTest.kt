package org.nemuri.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.parsers.model.MangaChapter

class ChapterChronologicalBulkMarkTest {

	@Test
	fun `resolveTargetAndPreviousChapterIds produces identical Ch 1 to Target range regardless of Ascending or Descending input`() {
		val ascendingBranch = listOf(
			chapter(id = 1L, number = 1f, branch = "Official"),
			chapter(id = 2L, number = 2f, branch = "Official"),
			chapter(id = 3L, number = 3f, branch = "Official"),
			chapter(id = 4L, number = 4f, branch = "Official"),
			chapter(id = 5L, number = 5f, branch = "Official"),
		)
		val descendingDisplayOrder = ascendingBranch.asReversed()

		val canonicalFromAsc = canonicalAscendingBranchChapters(ascendingBranch, "Official")
		val canonicalFromDesc = canonicalAscendingBranchChapters(descendingDisplayOrder, "Official")

		val resultFromAsc = resolveTargetAndPreviousChapterIds(canonicalFromAsc, targetChapterId = 3L, targetBranch = "Official")
		val resultFromDesc = resolveTargetAndPreviousChapterIds(canonicalFromDesc, targetChapterId = 3L, targetBranch = "Official")

		assertEquals(listOf(1L, 2L, 3L), resultFromAsc)
		assertEquals(resultFromAsc, resultFromDesc)
	}

	@Test
	fun `resolveTargetAndPreviousChapterIds isolates chapters strictly to target branch`() {
		val mixedBranches = listOf(
			chapter(id = 10L, number = 1f, branch = "Fanscan"),
			chapter(id = 1L, number = 1f, branch = "Official"),
			chapter(id = 11L, number = 2f, branch = "Fanscan"),
			chapter(id = 2L, number = 2f, branch = "Official"),
			chapter(id = 3L, number = 3f, branch = "Official"),
			chapter(id = 12L, number = 3f, branch = "Fanscan"),
		)

		val canonical = canonicalAscendingBranchChapters(mixedBranches, "Official")
		val ids = resolveTargetAndPreviousChapterIds(canonical, targetChapterId = 2L, targetBranch = "Official")

		assertEquals(listOf(1L, 2L), ids)
	}

	@Test
	fun `resolveTargetAndPreviousChapterIds returns empty when target id is absent`() {
		val chapters = listOf(
			chapter(id = 1L, number = 1f, branch = null),
			chapter(id = 2L, number = 2f, branch = null),
		)
		assertEquals(
			emptyList<Long>(),
			resolveTargetAndPreviousChapterIds(chapters, targetChapterId = 999L, targetBranch = null),
		)
	}

	private fun chapter(id: Long, number: Float, branch: String?): MangaChapter = MangaChapter(
		id = id,
		title = "Chapter ${number.toInt()}",
		number = number,
		volume = 0,
		url = "/ch/$id",
		scanlator = branch,
		uploadDate = id * 1000L,
		branch = branch,
		source = UnknownMangaSource,
	)
}
