package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration41To42 : Migration(41, 42) {

	override fun migrate(db: SupportSQLiteDatabase) {
		db.execSQL(
			"""
			CREATE TABLE IF NOT EXISTS `dim_master_crosswalk` (
				`master_work_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
				`anilist_id` INTEGER,
				`mal_id` INTEGER,
				`mangaupdates_id` TEXT,
				`kitsu_id` INTEGER,
				`mangadex_uuid` TEXT,
				`title_canonical` TEXT NOT NULL,
				`title_slug` TEXT NOT NULL,
				`title_english` TEXT,
				`title_romaji` TEXT,
				`title_native` TEXT,
				`normalized_aliases_fts` TEXT NOT NULL,
				`updated_at` INTEGER NOT NULL
			)
			""".trimIndent(),
		)
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_title_slug` ON `dim_master_crosswalk` (`title_slug`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_anilist_id` ON `dim_master_crosswalk` (`anilist_id`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_mal_id` ON `dim_master_crosswalk` (`mal_id`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_kitsu_id` ON `dim_master_crosswalk` (`kitsu_id`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_mangadex_uuid` ON `dim_master_crosswalk` (`mangadex_uuid`)")

		db.execSQL(
			"CREATE VIRTUAL TABLE IF NOT EXISTS `dim_master_crosswalk_fts` USING FTS4(`master_work_id` INTEGER NOT NULL, `normalized_aliases_fts` TEXT NOT NULL)",
		)

		db.execSQL(
			"""
			CREATE TABLE IF NOT EXISTS `bridge_source_manga` (
				`master_work_id` INTEGER NOT NULL,
				`manga_id` INTEGER NOT NULL,
				`source_name` TEXT NOT NULL,
				`source_url` TEXT NOT NULL,
				`title` TEXT NOT NULL,
				`is_primary` INTEGER NOT NULL,
				`is_orphaned` INTEGER NOT NULL,
				`linked_at` INTEGER NOT NULL,
				PRIMARY KEY(`master_work_id`, `manga_id`)
			)
			""".trimIndent(),
		)
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_bridge_source_manga_manga_id` ON `bridge_source_manga` (`manga_id`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_bridge_source_manga_master_work_id` ON `bridge_source_manga` (`master_work_id`)")
	}
}
