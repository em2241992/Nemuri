package org.nemuri.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.core.model.FavouriteCategory
import java.time.Instant

class MangaDetailsFormattersTest {

	@Test
	fun formatStarRatingHandlesBlankAndFormattedValues() {
		assertNull(formatStarRating(null))
		assertNull(formatStarRating("   "))
		assertEquals("★ 8.7", formatStarRating("8.7"))
		assertEquals("★ 9.1", formatStarRating("★ 9.1"))
	}

	@Test
	fun resolveActiveLibraryCategoryNameReturnsFirstMatchingCategory() {
		val cat1 = FavouriteCategory(
			id = 1L,
			title = "Reading",
			sortKey = 0,
			order = org.koitharu.kotatsu.list.domain.ListSortOrder.NEWEST,
			createdAt = Instant.EPOCH,
			isTrackingEnabled = true,
			isNewChaptersDownloadEnabled = false,
			isVisibleInLibrary = true,
		)
		val cat2 = cat1.copy(id = 2L, title = "Favorites")

		assertNull(resolveActiveLibraryCategoryName(MangaDetailsUiState()))
		assertEquals(
			"Favorites",
			resolveActiveLibraryCategoryName(
				MangaDetailsUiState(
					isInLibrary = true,
					allCategories = listOf(cat1, cat2),
					memberCategoryIds = setOf(2L),
				),
			),
		)
	}
}
