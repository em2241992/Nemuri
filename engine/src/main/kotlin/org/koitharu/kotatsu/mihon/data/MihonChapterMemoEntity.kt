package org.koitharu.kotatsu.mihon.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
	tableName = "mihon_chapter_memos",
	primaryKeys = ["source_id", "manga_url", "chapter_url"],
	indices = [
		Index(value = ["updated_at"]),
	],
)
data class MihonChapterMemoEntity(
	@ColumnInfo(name = "source_id")
	val sourceId: Long,
	@ColumnInfo(name = "manga_url")
	val mangaUrl: String,
	@ColumnInfo(name = "chapter_url")
	val chapterUrl: String,
	@ColumnInfo(name = "memo_json")
	val memoJson: String,
	@ColumnInfo(name = "updated_at")
	val updatedAt: Long,
)
