package org.nemuri.app.core.config

/**
 * Shared tuning constants and thresholds across Nemuri's reader, stitching, UI, and caching layers.
 */
object NemuriTuningDefaults {
	const val SLIVER_MAX_ASPECT_RATIO = 0.65f
	const val COMBINED_PAGE_MIN_RATIO = 1.35f
	const val COMBINED_PAGE_MAX_RATIO = 1.65f

	const val WEBP_CACHE_LIMIT_MB = 250
	const val WEBP_CACHE_LIMIT_BYTES = WEBP_CACHE_LIMIT_MB * 1024L * 1024L

	const val COVER_THUMB_WIDTH = 360
	const val COVER_THUMB_HEIGHT = 520
	const val COVER_THUMB_WEBP_QUALITY = 78
	const val COVER_HERO_CACHE_LIMIT_MB = 100
	const val COVER_HERO_CACHE_LIMIT_BYTES = COVER_HERO_CACHE_LIMIT_MB * 1024L * 1024L

	const val CHAPTER_PREBUFFER_PAGE_OFFSET = 2
	const val SQLITE_MMAP_SIZE_BYTES = 33_554_432L

	const val HIATUS_DORMANT_DAYS = 90
	const val CENTERED_MODAL_MAX_HEIGHT = 0.65f
}
