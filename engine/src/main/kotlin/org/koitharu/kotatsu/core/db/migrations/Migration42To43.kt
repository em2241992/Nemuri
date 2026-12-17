package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration42To43 : Migration(42, 43) {

	override fun migrate(db: SupportSQLiteDatabase) {
		// Drop redundant PK-prefix, replaced, and dead indices
		db.execSQL("DROP INDEX IF EXISTS `index_manga_tags_manga_id`")
		db.execSQL("DROP INDEX IF EXISTS `index_favourites_manga_id`")
		db.execSQL("DROP INDEX IF EXISTS `index_favourites_category_id`")
		db.execSQL("DROP INDEX IF EXISTS `index_bookmarks_manga_id`")
		db.execSQL("DROP INDEX IF EXISTS `index_suggestions_manga_id`")
		db.execSQL("DROP INDEX IF EXISTS `index_bridge_source_manga_master_work_id`")
		db.execSQL("DROP INDEX IF EXISTS `index_sources_sort_key`")

		// Add hot-path query and sort indices
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id_index` ON `chapters` (`manga_id`, `index`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id_upload_date` ON `chapters` (`manga_id`, `upload_date`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_deleted_at_updated_at` ON `history` (`deleted_at`, `updated_at`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_favourites_category_id_deleted_at_created_at` ON `favourites` (`category_id`, `deleted_at`, `created_at`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_favourites_deleted_at_created_at` ON `favourites` (`deleted_at`, `created_at`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_last_check_time` ON `tracks` (`last_check_time`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_chapters_new_last_chapter_date` ON `tracks` (`chapters_new`, `last_chapter_date`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_last_chapter_date` ON `tracks` (`last_chapter_date`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_logs_created_at` ON `track_logs` (`created_at`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_logs_unread_created_at` ON `track_logs` (`unread`, `created_at`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_source` ON `manga` (`source`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_public_url` ON `manga` (`public_url`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_state` ON `manga` (`state`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_tags_source` ON `tags` (`source`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_tags_title` ON `tags` (`title`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_stats_started_at` ON `stats` (`started_at`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_manga_id_chapter_id_page` ON `bookmarks` (`manga_id`, `chapter_id`, `page`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_suggestions_relevance` ON `suggestions` (`relevance`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_rows_deleted_v` ON `sync_rows` (`deleted`, `v`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_mangaupdates_id` ON `dim_master_crosswalk` (`mangaupdates_id`)")

		// Mihon per-chapter memos moved out of SharedPreferences XML into Room
		db.execSQL(
			"CREATE TABLE IF NOT EXISTS `mihon_chapter_memos` (`source_id` INTEGER NOT NULL, `manga_url` TEXT NOT NULL, `chapter_url` TEXT NOT NULL, `memo_json` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`source_id`, `manga_url`, `chapter_url`))",
		)
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_mihon_chapter_memos_updated_at` ON `mihon_chapter_memos` (`updated_at`)")

		// Recreate scrobblings with CASCADE FK to manga (copy only valid parents before DROP TABLE so sync_scrobblings_del does not fire)
		db.execSQL(
			"CREATE TABLE IF NOT EXISTS `scrobblings_new` (`scrobbler` INTEGER NOT NULL, `id` INTEGER NOT NULL, `manga_id` INTEGER NOT NULL, `target_id` INTEGER NOT NULL, `status` TEXT, `chapter` INTEGER NOT NULL, `comment` TEXT, `rating` REAL NOT NULL, PRIMARY KEY(`scrobbler`, `id`, `manga_id`), FOREIGN KEY(`manga_id`) REFERENCES `manga`(`manga_id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
		)
		db.execSQL(
			"INSERT INTO `scrobblings_new` (`scrobbler`, `id`, `manga_id`, `target_id`, `status`, `chapter`, `comment`, `rating`) SELECT `scrobbler`, `id`, `manga_id`, `target_id`, `status`, `chapter`, `comment`, `rating` FROM `scrobblings` WHERE `manga_id` IN (SELECT `manga_id` FROM `manga`)",
		)
		db.execSQL("DROP TABLE `scrobblings`")
		db.execSQL("ALTER TABLE `scrobblings_new` RENAME TO `scrobblings`")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_scrobblings_manga_id_scrobbler` ON `scrobblings` (`manga_id`, `scrobbler`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_scrobblings_scrobbler_target_id` ON `scrobblings` (`scrobbler`, `target_id`)")

		// Recreate manga_ai_recaps with CASCADE FK to manga
		db.execSQL(
			"CREATE TABLE IF NOT EXISTS `manga_ai_recaps_new` (`manga_id` INTEGER NOT NULL, `last_chapter_id` INTEGER NOT NULL, `chapters_read_count` INTEGER NOT NULL, `summary_text` TEXT NOT NULL, `engine_used` TEXT NOT NULL, `is_ai_generated` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`manga_id`), FOREIGN KEY(`manga_id`) REFERENCES `manga`(`manga_id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
		)
		db.execSQL(
			"INSERT INTO `manga_ai_recaps_new` (`manga_id`, `last_chapter_id`, `chapters_read_count`, `summary_text`, `engine_used`, `is_ai_generated`, `updated_at`) SELECT `manga_id`, `last_chapter_id`, `chapters_read_count`, `summary_text`, `engine_used`, `is_ai_generated`, `updated_at` FROM `manga_ai_recaps` WHERE `manga_id` IN (SELECT `manga_id` FROM `manga`)",
		)
		db.execSQL("DROP TABLE `manga_ai_recaps`")
		db.execSQL("ALTER TABLE `manga_ai_recaps_new` RENAME TO `manga_ai_recaps`")

		// Recreate bridge_source_manga with CASCADE FKs to dim_master_crosswalk & manga
		db.execSQL(
			"CREATE TABLE IF NOT EXISTS `bridge_source_manga_new` (`master_work_id` INTEGER NOT NULL, `manga_id` INTEGER NOT NULL, `source_name` TEXT NOT NULL, `source_url` TEXT NOT NULL, `title` TEXT NOT NULL, `is_primary` INTEGER NOT NULL, `is_orphaned` INTEGER NOT NULL, `linked_at` INTEGER NOT NULL, PRIMARY KEY(`master_work_id`, `manga_id`), FOREIGN KEY(`master_work_id`) REFERENCES `dim_master_crosswalk`(`master_work_id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`manga_id`) REFERENCES `manga`(`manga_id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
		)
		db.execSQL(
			"INSERT INTO `bridge_source_manga_new` (`master_work_id`, `manga_id`, `source_name`, `source_url`, `title`, `is_primary`, `is_orphaned`, `linked_at`) SELECT `master_work_id`, `manga_id`, `source_name`, `source_url`, `title`, `is_primary`, `is_orphaned`, `linked_at` FROM `bridge_source_manga` WHERE `master_work_id` IN (SELECT `master_work_id` FROM `dim_master_crosswalk`) AND `manga_id` IN (SELECT `manga_id` FROM `manga`)",
		)
		db.execSQL("DROP TABLE `bridge_source_manga`")
		db.execSQL("ALTER TABLE `bridge_source_manga_new` RENAME TO `bridge_source_manga`")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_bridge_source_manga_manga_id` ON `bridge_source_manga` (`manga_id`)")

		// Convert dim_master_crosswalk_fts to external-content FTS4 backed by dim_master_crosswalk + Room sync triggers
		db.execSQL("DROP TABLE IF EXISTS `dim_master_crosswalk_fts`")
		db.execSQL(
			"CREATE VIRTUAL TABLE IF NOT EXISTS `dim_master_crosswalk_fts` USING FTS4(`normalized_aliases_fts` TEXT NOT NULL, content=`dim_master_crosswalk`)",
		)
		db.execSQL(
			"CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_dim_master_crosswalk_fts_BEFORE_UPDATE` BEFORE UPDATE ON `dim_master_crosswalk` BEGIN DELETE FROM `dim_master_crosswalk_fts` WHERE `docid`=OLD.`rowid`; END",
		)
		db.execSQL(
			"CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_dim_master_crosswalk_fts_BEFORE_DELETE` BEFORE DELETE ON `dim_master_crosswalk` BEGIN DELETE FROM `dim_master_crosswalk_fts` WHERE `docid`=OLD.`rowid`; END",
		)
		db.execSQL(
			"CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_dim_master_crosswalk_fts_AFTER_UPDATE` AFTER UPDATE ON `dim_master_crosswalk` BEGIN INSERT INTO `dim_master_crosswalk_fts`(`docid`, `normalized_aliases_fts`) VALUES (NEW.`rowid`, NEW.`normalized_aliases_fts`); END",
		)
		db.execSQL(
			"CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_dim_master_crosswalk_fts_AFTER_INSERT` AFTER INSERT ON `dim_master_crosswalk` BEGIN INSERT INTO `dim_master_crosswalk_fts`(`docid`, `normalized_aliases_fts`) VALUES (NEW.`rowid`, NEW.`normalized_aliases_fts`); END",
		)
		db.execSQL("INSERT INTO `dim_master_crosswalk_fts`(`dim_master_crosswalk_fts`) VALUES('rebuild')")

		db.execSQL("ANALYZE")
	}
}
