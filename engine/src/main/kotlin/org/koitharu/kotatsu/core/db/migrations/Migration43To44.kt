package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration43To44 : Migration(43, 44) {

	override fun migrate(db: SupportSQLiteDatabase) {
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_chapter_id` ON `chapters` (`chapter_id`)")
	}
}
