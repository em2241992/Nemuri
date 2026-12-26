package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration44To45 : Migration(44, 45) {

	override fun migrate(db: SupportSQLiteDatabase) {
		db.execSQL(
			"CREATE TABLE IF NOT EXISTS `manga_alt_titles` (`manga_id` INTEGER NOT NULL, `normalized_slug` TEXT NOT NULL, `title` TEXT NOT NULL, `language` TEXT NOT NULL, `origin` TEXT NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`manga_id`, `normalized_slug`), FOREIGN KEY(`manga_id`) REFERENCES `manga`(`manga_id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
		)
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_alt_titles_manga_id` ON `manga_alt_titles` (`manga_id`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_alt_titles_normalized_slug` ON `manga_alt_titles` (`normalized_slug`)")

		db.execSQL(
			"CREATE TABLE IF NOT EXISTS `title_alias_cache` (`cache_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `query_slug` TEXT NOT NULL, `title_english` TEXT, `title_romaji` TEXT, `title_native` TEXT, `aliases_joined` TEXT NOT NULL, `anilist_id` INTEGER, `mal_id` INTEGER, `mangadex_uuid` TEXT, `updated_at` INTEGER NOT NULL)",
		)
		db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_title_alias_cache_query_slug` ON `title_alias_cache` (`query_slug`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_title_alias_cache_updated_at` ON `title_alias_cache` (`updated_at`)")
	}
}
