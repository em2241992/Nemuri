package org.koitharu.kotatsu.core.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import org.koitharu.kotatsu.core.db.entity.ChapterEntity

@Dao
abstract class ChaptersDao {

	@Query("SELECT * FROM chapters WHERE manga_id = :mangaId ORDER BY `index` ASC")
	abstract suspend fun findAll(mangaId: Long): List<ChapterEntity>

	// The table caches every opened manga; only history and favourites are worth a backup
	@Query("SELECT DISTINCT manga_id FROM chapters WHERE manga_id IN (SELECT manga_id FROM history WHERE deleted_at = 0 UNION SELECT manga_id FROM favourites WHERE deleted_at = 0)")
	abstract suspend fun findLibraryMangaIds(): List<Long>

	@Query("SELECT COUNT(*) FROM chapters WHERE manga_id = :mangaId")
	abstract suspend fun count(mangaId: Long): Int

	open suspend fun countByMangaIds(mangaIds: Collection<Long>): List<MangaChapterCountTuple> {
		if (mangaIds.isEmpty()) return emptyList()
		return mangaIds.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap { countByMangaIdsChunk(it) }
	}

	@Query("SELECT manga_id, COUNT(*) AS chapters_count FROM chapters WHERE manga_id IN (:mangaIds) GROUP BY manga_id")
	protected abstract suspend fun countByMangaIdsChunk(mangaIds: Collection<Long>): List<MangaChapterCountTuple>

	open suspend fun countMaxBranchByMangaIds(mangaIds: Collection<Long>): List<MangaChapterCountTuple> {
		if (mangaIds.isEmpty()) return emptyList()
		return mangaIds.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap { countMaxBranchByMangaIdsChunk(it) }
	}

	@Query(
		"SELECT manga_id, MAX(branch_count) AS chapters_count FROM (" +
			"SELECT manga_id, COALESCE(branch, '') AS b, COUNT(*) AS branch_count " +
			"FROM chapters WHERE manga_id IN (:mangaIds) GROUP BY manga_id, b" +
			") GROUP BY manga_id",
	)
	protected abstract suspend fun countMaxBranchByMangaIdsChunk(mangaIds: Collection<Long>): List<MangaChapterCountTuple>

	data class MangaChapterCountTuple(
		@ColumnInfo(name = "manga_id") val mangaId: Long,
		@ColumnInfo(name = "chapters_count") val chaptersCount: Int,
	)

	open suspend fun findMetaByChapterIds(chapterIds: Collection<Long>): List<ChapterMetaTuple> {
		if (chapterIds.isEmpty()) return emptyList()
		return chapterIds.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap { findMetaByChapterIdsChunk(it) }
	}

	@Query("SELECT manga_id, chapter_id, number, `index` FROM chapters WHERE chapter_id IN (:chapterIds)")
	protected abstract suspend fun findMetaByChapterIdsChunk(chapterIds: Collection<Long>): List<ChapterMetaTuple>

	data class ChapterMetaTuple(
		@ColumnInfo(name = "manga_id") val mangaId: Long,
		@ColumnInfo(name = "chapter_id") val chapterId: Long,
		@ColumnInfo(name = "number") val number: Float,
		@ColumnInfo(name = "index") val index: Int,
	)

	private companion object {
		const val IN_CLAUSE_CHUNK_SIZE = 500
	}

	@Query("DELETE FROM chapters WHERE manga_id = :mangaId")
	abstract suspend fun deleteAll(mangaId: Long)

	@Query("DELETE FROM chapters WHERE manga_id NOT IN (SELECT manga_id FROM history WHERE deleted_at = 0) AND manga_id NOT IN (SELECT manga_id FROM favourites WHERE deleted_at = 0)")
	abstract suspend fun gc()

	@Transaction
	open suspend fun replaceAll(mangaId: Long, entities: Collection<ChapterEntity>) {
		deleteAll(mangaId)
		insert(entities)
	}

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	protected abstract suspend fun insert(entities: Collection<ChapterEntity>)
}
