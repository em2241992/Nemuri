package org.koitharu.kotatsu.mihon.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
abstract class MihonChapterMemoDao {

	@Query("SELECT * FROM mihon_chapter_memos WHERE source_id = :sourceId AND manga_url = :mangaUrl")
	abstract suspend fun findByManga(sourceId: Long, mangaUrl: String): List<MihonChapterMemoEntity>

	@Query("SELECT memo_json FROM mihon_chapter_memos WHERE source_id = :sourceId AND manga_url = :mangaUrl AND chapter_url = :chapterUrl LIMIT 1")
	abstract suspend fun findOne(sourceId: Long, mangaUrl: String, chapterUrl: String): String?

	@Upsert
	abstract suspend fun upsertAll(entities: Collection<MihonChapterMemoEntity>)

	@Query("DELETE FROM mihon_chapter_memos WHERE updated_at < :cutoffMs")
	abstract suspend fun pruneOlderThan(cutoffMs: Long): Int
}
