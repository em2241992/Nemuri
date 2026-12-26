package org.koitharu.kotatsu.favourites.data

import android.database.DatabaseUtils.sqlEscapeString
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import org.intellij.lang.annotations.Language
import org.koitharu.kotatsu.core.db.MangaQueryBuilder
import org.koitharu.kotatsu.core.db.TABLE_FAVOURITES
import org.koitharu.kotatsu.core.db.entity.ChapterEntity
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.core.db.entity.MangaTagsEntity
import org.koitharu.kotatsu.core.db.entity.MangaWithTags
import org.koitharu.kotatsu.favourites.domain.model.Cover
import org.koitharu.kotatsu.history.data.HistoryEntity
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.list.domain.ReadingProgress.Companion.PROGRESS_COMPLETED
import org.koitharu.kotatsu.list.domain.toOrderBy
import org.koitharu.kotatsu.local.data.index.LocalMangaIndexEntity
import org.koitharu.kotatsu.tracker.data.TrackEntity

@Dao
abstract class FavouritesDao : MangaQueryBuilder.ConditionCallback {

	/** SELECT **/

	@Query(
		"SELECT category_id, COUNT(DISTINCT manga_id) AS manga_count FROM favourites " +
			"WHERE deleted_at = 0 GROUP BY category_id",
	)
	abstract fun observeCategoryCounts(): Flow<List<CategoryCountTuple>>

	data class CategoryCountTuple(
		@ColumnInfo(name = "category_id") val categoryId: Long,
		@ColumnInfo(name = "manga_count") val mangaCount: Int,
	)

	@Query(
		"SELECT DISTINCT manga.manga_id, manga.url FROM manga " +
			"INNER JOIN favourites ON favourites.manga_id = manga.manga_id " +
			"WHERE favourites.deleted_at = 0",
	)
	abstract fun observeFavouriteIdUrls(): Flow<List<MangaIdUrlTuple>>

	@Query(
		"SELECT DISTINCT manga.cover_url FROM manga " +
			"INNER JOIN favourites ON favourites.manga_id = manga.manga_id " +
			"WHERE favourites.deleted_at = 0 AND manga.cover_url IS NOT NULL AND manga.cover_url != ''",
	)
	abstract suspend fun findFavouriteCoverUrls(): List<String>

	data class MangaIdUrlTuple(
		@ColumnInfo(name = "manga_id") val mangaId: Long,
		@ColumnInfo(name = "url") val url: String,
	)

	@Transaction
	@Query("SELECT * FROM favourites WHERE deleted_at = 0 GROUP BY manga_id ORDER BY created_at DESC")
	abstract suspend fun findAll(): List<FavouriteManga>

	@Transaction
	@Query("SELECT * FROM favourites WHERE deleted_at = 0 GROUP BY manga_id ORDER BY created_at DESC LIMIT :limit")
	abstract suspend fun findLast(limit: Int): List<FavouriteManga>

	@Transaction
	@Query("SELECT DISTINCT manga.* FROM favourites LEFT JOIN manga ON manga.manga_id = favourites.manga_id WHERE favourites.deleted_at = 0 AND (manga.title LIKE :query OR manga.alt_title LIKE :query) LIMIT :limit")
	abstract suspend fun searchByTitle(query: String, limit: Int): List<MangaWithTags>

	/**
	 * Coarse net for duplicate detection: favourites whose title contains [query] or is contained by it,
	 * in either direction (mihon only matches one way), plus a forward match against the joined alt titles.
	 * Deliberately loose — [org.koitharu.kotatsu.favourites.domain.DuplicatesUseCase] re-checks every hit
	 * against normalized titles, so the SQL only has to avoid missing anything.
	 * The length guards keep `instr` from matching a one-or-two-character title against half the library.
	 */
	@Transaction
	@Query(
		"SELECT * FROM favourites WHERE deleted_at = 0 AND manga_id != :mangaId AND manga_id IN (" +
			"SELECT manga_id FROM manga WHERE " +
			"(length(title) >= 3 AND (instr(lower(title), :query) > 0 OR instr(:query, lower(title)) > 0)) " +
			"OR (alt_title IS NOT NULL AND length(alt_title) >= 3 AND instr(lower(alt_title), :query) > 0)" +
			")",
	)
	abstract suspend fun findSimilar(mangaId: Long, query: String): List<FavouriteManga>

	open suspend fun findByIds(ids: Collection<Long>): List<FavouriteManga> {
		if (ids.isEmpty()) return emptyList()
		return ids.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap { findByIdsChunk(it) }
	}

	@Transaction
	@Query("SELECT * FROM favourites WHERE deleted_at = 0 AND manga_id IN (:ids)")
	protected abstract suspend fun findByIdsChunk(ids: Collection<Long>): List<FavouriteManga>

	@Query(
		"SELECT COUNT(DISTINCT manga_id) AS cnt, COALESCE(MAX(created_at), 0) AS max_ts, " +
			"COALESCE((SELECT COUNT(*) FROM scrobblings), 0) AS scrobble_cnt, " +
			"COALESCE((SELECT COUNT(*) FROM bridge_source_manga), 0) AS bridge_cnt " +
			"FROM favourites WHERE deleted_at = 0",
	)
	abstract suspend fun findLibraryFingerprint(): LibraryFingerprint

	data class LibraryFingerprint(
		@ColumnInfo(name = "cnt") val count: Int,
		@ColumnInfo(name = "max_ts") val latestCreatedAt: Long,
		@ColumnInfo(name = "scrobble_cnt") val scrobbleCount: Int = 0,
		@ColumnInfo(name = "bridge_cnt") val bridgeCount: Int = 0,
	)

	@Query(
		"SELECT manga.manga_id AS manga_id, manga.title AS title, manga.alt_title AS alt_title, " +
			"manga.url AS url, manga.source AS source, manga.source_title AS source_title, " +
			"manga.rating AS rating, manga.author AS author, NULL AS tag_titles " +
			"FROM favourites INNER JOIN manga ON manga.manga_id = favourites.manga_id " +
			"WHERE favourites.deleted_at = 0 " +
			"GROUP BY favourites.manga_id " +
			"ORDER BY MAX(favourites.created_at) DESC",
	)
	abstract suspend fun findDuplicateSeeds(): List<DuplicateMangaSeed>

	@Query(
		"SELECT manga_tags.manga_id AS manga_id, tags.title AS title " +
			"FROM manga_tags INNER JOIN tags ON tags.tag_id = manga_tags.tag_id " +
			"WHERE manga_tags.manga_id IN (SELECT DISTINCT manga_id FROM favourites WHERE deleted_at = 0) " +
			"AND lower(tags.title) IN (" +
			"'full color','full colour','colored','official colored','digital colored','fan colored'," +
			"'uncensored','decensored','oneshot','one-shot','pre-serialization','original webcomic'," +
			"'spin-off','spinoff','anthology','4-koma','yonkoma','side story','gaiden'" +
			")",
	)
	abstract suspend fun findEditionTagRows(): List<MangaTagTitleRow>

	data class MangaTagTitleRow(
		@ColumnInfo(name = "manga_id") val mangaId: Long,
		@ColumnInfo(name = "title") val title: String,
	)

	data class DuplicateMangaSeed(
		@ColumnInfo(name = "manga_id") val mangaId: Long,
		@ColumnInfo(name = "title") val title: String,
		@ColumnInfo(name = "alt_title") val altTitle: String?,
		@ColumnInfo(name = "url") val url: String,
		@ColumnInfo(name = "source") val source: String,
		@ColumnInfo(name = "source_title") val sourceTitle: String?,
		@ColumnInfo(name = "rating") val rating: Float = -1f,
		@ColumnInfo(name = "author") val author: String? = null,
		@ColumnInfo(name = "tag_titles") val tagTitles: String? = null,
	)

	@Transaction
	@Query("SELECT DISTINCT manga.* FROM favourites LEFT JOIN manga ON manga.manga_id = favourites.manga_id WHERE favourites.deleted_at = 0 AND (manga.author LIKE :query) LIMIT :limit")
	abstract suspend fun searchByAuthor(query: String, limit: Int): List<MangaWithTags>

	@Transaction
	@Query("SELECT DISTINCT manga.* FROM favourites LEFT JOIN manga ON manga.manga_id = favourites.manga_id WHERE favourites.deleted_at = 0 AND EXISTS(SELECT 1 FROM tags LEFT JOIN manga_tags ON manga_tags.tag_id = tags.tag_id WHERE manga_tags.manga_id = manga.manga_id AND tags.title LIKE :query) LIMIT :limit")
	abstract suspend fun searchByTag(query: String, limit: Int): List<MangaWithTags>

	fun observeAll(
		order: ListSortOrder,
		filterOptions: Set<ListFilterOption>,
		limit: Int,
		pinned: List<Long> = emptyList(),
	): Flow<List<FavouriteManga>> = observeAll(0L, order, filterOptions, limit, pinned)

	@Transaction
	@Query(
		"SELECT * FROM favourites WHERE deleted_at = 0 " +
			"AND (manga_id > :lastMangaId OR (manga_id = :lastMangaId AND category_id > :lastCatId)) " +
			"ORDER BY manga_id ASC, category_id ASC LIMIT :limit",
	)
	abstract suspend fun findRawKeyset(lastMangaId: Long, lastCatId: Long, limit: Int): List<FavouriteManga>

	@Transaction
	@Query("SELECT * FROM favourites WHERE deleted_at = 0 ORDER BY created_at DESC LIMIT :limit OFFSET :offset")
	abstract suspend fun findAllRaw(offset: Int, limit: Int): List<FavouriteManga>

	@Query("SELECT DISTINCT manga_id FROM favourites WHERE deleted_at = 0 AND category_id IN (SELECT category_id FROM favourite_categories WHERE (`track` = 1 OR download_new_chapters = 1) AND deleted_at = 0)")
	abstract suspend fun findIdsWithTrackOrNewChaptersDownload(): LongArray

	@Query("SELECT DISTINCT manga_id FROM favourites WHERE deleted_at = 0")
	abstract fun observeAllMangaIds(): Flow<List<Long>>

	@Query("SELECT EXISTS(SELECT 1 FROM favourites LEFT JOIN favourite_categories ON favourite_categories.category_id = favourites.category_id WHERE favourites.manga_id = :mangaId AND favourites.deleted_at = 0 AND favourite_categories.deleted_at = 0 AND favourite_categories.download_new_chapters = 1)")
	abstract suspend fun isNewChaptersDownloadEnabled(mangaId: Long): Boolean

	@Transaction
	@Query(
		"SELECT * FROM favourites WHERE category_id = :categoryId AND deleted_at = 0 " +
			"GROUP BY manga_id ORDER BY created_at DESC",
	)
	abstract suspend fun findAll(categoryId: Long): List<FavouriteManga>

	fun observeAll(
		categoryId: Long,
		order: ListSortOrder,
		filterOptions: Set<ListFilterOption>,
		limit: Int,
		pinned: List<Long> = emptyList(),
	): Flow<List<FavouriteManga>> = observeAllImpl(
		MangaQueryBuilder(TABLE_FAVOURITES, this)
			.join(buildSortJoins(order))
			.where("favourites.deleted_at = 0")
			.where(
				if (categoryId != 0L) {
					"favourites.category_id = $categoryId"
				} else {
					"(SELECT show_in_lib FROM favourite_categories WHERE favourite_categories.category_id = favourites.category_id AND favourite_categories.deleted_at = 0) = 1"
				},
			)
			.filters(filterOptions)
			.groupBy("favourites.manga_id")
			.orderBy(getOrderBy(order, pinned))
			.limit(limit)
			.build(),
	)

	suspend fun findCovers(categoryId: Long, order: ListSortOrder): List<Cover> {
		val orderBy = getOrderBy(order)
		val joins = buildSortJoins(order)

		@Language("RoomSql")
		val query = SimpleSQLiteQuery(
			"SELECT manga.cover_url AS url, manga.source AS source FROM favourites " +
				"$joins " +
				"WHERE favourites.category_id = ? AND favourites.deleted_at = 0 ORDER BY $orderBy",
			arrayOf<Any>(categoryId),
		)
		return findCoversImpl(query)
	}

	suspend fun findCovers(order: ListSortOrder, limit: Int): List<Cover> {
		val orderBy = getOrderBy(order)
		val joins = buildSortJoins(order)

		@Language("RoomSql")
		val query = SimpleSQLiteQuery(
			"SELECT manga.cover_url AS url, manga.source AS source FROM favourites " +
				"$joins " +
				"WHERE favourites.deleted_at = 0 AND " +
				"(SELECT show_in_lib FROM favourite_categories WHERE favourite_categories.category_id = favourites.category_id AND favourite_categories.deleted_at = 0) = 1 " +
				"GROUP BY manga.manga_id ORDER BY $orderBy LIMIT ?",
			arrayOf<Any>(limit),
		)
		return findCoversImpl(query)
	}

	@Query("SELECT COUNT(DISTINCT manga_id) FROM favourites WHERE deleted_at = 0")
	abstract fun observeMangaCount(): Flow<Int>

	@Query("SELECT * FROM favourites WHERE manga_id = :mangaId AND deleted_at = 0")
	abstract suspend fun findAllRaw(mangaId: Long): List<FavouriteEntity>

	/** All rows INCLUDING soft-deleted tombstones — used by cloud sync to propagate deletions. */
	@Query("SELECT * FROM favourites")
	abstract suspend fun findAllForSync(): List<FavouriteEntity>

	@Query("SELECT favourite_categories.* FROM favourites INNER JOIN favourite_categories ON favourite_categories.category_id = favourites.category_id WHERE favourites.manga_id = :mangaId AND favourites.deleted_at = 0 AND favourite_categories.deleted_at = 0")
	abstract fun observeCategories(mangaId: Long): Flow<List<FavouriteCategoryEntity>>

	@Query("SELECT DISTINCT category_id FROM favourites WHERE manga_id = :mangaId AND deleted_at = 0 ORDER BY favourites.created_at ASC")
	abstract suspend fun findCategoriesIds(mangaId: Long): List<Long>

	@Query("SELECT COUNT(category_id) FROM favourites WHERE manga_id = :mangaId AND deleted_at = 0 AND category_id IN (SELECT category_id FROM favourite_categories WHERE deleted_at = 0)")
	abstract suspend fun findCategoriesCount(mangaId: Long): Int

	@Query(
		"SELECT manga.source AS count FROM favourites LEFT JOIN manga ON manga.manga_id = favourites.manga_id " +
			"WHERE favourites.deleted_at = 0 AND " +
			"(SELECT show_in_lib FROM favourite_categories WHERE favourite_categories.category_id = favourites.category_id AND favourite_categories.deleted_at = 0) = 1 " +
			"GROUP BY manga.source ORDER BY COUNT(manga.source) DESC LIMIT :limit",
	)
	abstract suspend fun findPopularSources(limit: Int): List<String>

	@Query(
		"SELECT manga.source AS count FROM favourites LEFT JOIN manga ON manga.manga_id = favourites.manga_id " +
			"WHERE favourites.category_id = :categoryId AND favourites.deleted_at = 0 " +
			"GROUP BY manga.source ORDER BY COUNT(manga.source) DESC LIMIT :limit",
	)
	abstract suspend fun findPopularSources(categoryId: Long, limit: Int): List<String>

	fun dump(): Flow<FavouriteManga> = flow {
		val window = 200
		var lastMangaId = Long.MIN_VALUE
		var lastCatId = Long.MIN_VALUE
		while (currentCoroutineContext().isActive) {
			val list = findRawKeyset(lastMangaId, lastCatId, window)
			if (list.isEmpty()) {
				break
			}
			val tail = list.last().favourite
			lastMangaId = tail.mangaId
			lastCatId = tail.categoryId
			list.forEach { emit(it) }
			if (list.size < window) {
				break
			}
		}
	}

	/** INSERT **/

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	abstract suspend fun insert(favourite: FavouriteEntity)

	/** DELETE **/

	suspend fun delete(mangaId: Long) = setDeletedAt(
		mangaId = mangaId,
		deletedAt = System.currentTimeMillis(),
	)

	suspend fun delete(mangaId: Long, categoryId: Long) = setDeletedAt(
		categoryId = categoryId,
		mangaId = mangaId,
		deletedAt = System.currentTimeMillis(),
	)

	suspend fun deleteAll(categoryId: Long) = setDeletedAtAll(
		categoryId = categoryId,
		deletedAt = System.currentTimeMillis(),
	)

	suspend fun recover(mangaId: Long) = setDeletedAt(
		mangaId = mangaId,
		deletedAt = 0L,
	)

	suspend fun recover(categoryId: Long, mangaId: Long) = setDeletedAt(
		categoryId = categoryId,
		mangaId = mangaId,
		deletedAt = 0L,
	)

	@Query("DELETE FROM favourites WHERE deleted_at != 0 AND deleted_at < :maxDeletionTime")
	abstract suspend fun gc(maxDeletionTime: Long)

	/** TOOLS **/

	@Upsert
	abstract suspend fun upsert(entity: FavouriteEntity)

	@Transaction
	@RawQuery(
		observedEntities = [
			FavouriteEntity::class,
			MangaEntity::class,
			HistoryEntity::class,
			ChapterEntity::class,
			TrackEntity::class,
			LocalMangaIndexEntity::class,
			FavouriteCategoryEntity::class,
			MangaTagsEntity::class,
		],
	)
	protected abstract fun observeAllImpl(query: SupportSQLiteQuery): Flow<List<FavouriteManga>>

	@RawQuery
	protected abstract suspend fun findCoversImpl(query: SupportSQLiteQuery): List<Cover>

	@Query("UPDATE favourites SET deleted_at = :deletedAt WHERE manga_id = :mangaId")
	protected abstract suspend fun setDeletedAt(mangaId: Long, deletedAt: Long)

	@Query("UPDATE favourites SET deleted_at = :deletedAt WHERE manga_id = :mangaId AND category_id = :categoryId")
	protected abstract suspend fun setDeletedAt(categoryId: Long, mangaId: Long, deletedAt: Long)

	@Query("UPDATE favourites SET deleted_at = :deletedAt WHERE category_id = :categoryId AND deleted_at = 0")
	protected abstract suspend fun setDeletedAtAll(categoryId: Long, deletedAt: Long)

	private fun getOrderBy(sortOrder: ListSortOrder, pinned: List<Long>): String {
		val orderBy = getOrderBy(sortOrder)
		if (pinned.isEmpty()) {
			return orderBy
		}
		// pinned items first, in pin order, regardless of the selected sort
		val case = buildString {
			append("CASE favourites.manga_id")
			pinned.forEachIndexed { i, id -> append(" WHEN $id THEN $i") }
			append(" ELSE ${pinned.size} END")
		}
		return "$case, $orderBy"
	}

	private fun buildSortJoins(sortOrder: ListSortOrder): String = buildString {
		append("LEFT JOIN manga ON favourites.manga_id = manga.manga_id")
		when (sortOrder.type) {
			ListSortOrder.Type.UNREAD_COUNT -> {
				append(" LEFT JOIN (SELECT manga_id, COUNT(*) AS ch_count FROM chapters GROUP BY manga_id) ch_stats ON ch_stats.manga_id = favourites.manga_id")
				append(" LEFT JOIN history h_prog ON h_prog.manga_id = favourites.manga_id AND h_prog.deleted_at = 0")
			}
			ListSortOrder.Type.TOTAL_CHAPTERS -> {
				append(" LEFT JOIN (SELECT manga_id, COUNT(*) AS ch_count FROM chapters GROUP BY manga_id) ch_stats ON ch_stats.manga_id = favourites.manga_id")
			}
			ListSortOrder.Type.LAST_READ,
			ListSortOrder.Type.PROGRESS, -> {
				append(" LEFT JOIN history h_prog ON h_prog.manga_id = favourites.manga_id AND h_prog.deleted_at = 0")
			}
			ListSortOrder.Type.LATEST_CHAPTER -> {
				append(" LEFT JOIN (SELECT manga_id, MAX(upload_date) AS max_upload_date FROM chapters GROUP BY manga_id) ch_latest ON ch_latest.manga_id = favourites.manga_id")
				append(" LEFT JOIN tracks tr_latest ON tr_latest.manga_id = favourites.manga_id")
			}
			else -> Unit
		}
	}

	private fun getOrderBy(sortOrder: ListSortOrder) = sortOrder.toOrderBy(
		dateAdded = "favourites.created_at",
		lastRead = when (sortOrder.type) {
			ListSortOrder.Type.LAST_READ -> "IFNULL(h_prog.updated_at, 0)"
			else -> "IFNULL((SELECT updated_at FROM history WHERE history.manga_id = manga.manga_id AND history.deleted_at = 0), 0)"
		},
		progress = when (sortOrder.type) {
			ListSortOrder.Type.UNREAD_COUNT,
			ListSortOrder.Type.PROGRESS, -> "IFNULL(h_prog.percent, 0)"
			else -> "IFNULL((SELECT percent FROM history WHERE history.manga_id = manga.manga_id AND history.deleted_at = 0), 0)"
		},
		totalChapters = when (sortOrder.type) {
			ListSortOrder.Type.UNREAD_COUNT,
			ListSortOrder.Type.TOTAL_CHAPTERS, -> "IFNULL(ch_stats.ch_count, 0)"
			else -> "(SELECT COUNT(*) FROM chapters WHERE chapters.manga_id = manga.manga_id)"
		},
		latestChapterDate = when (sortOrder.type) {
			ListSortOrder.Type.LATEST_CHAPTER -> "IFNULL(ch_latest.max_upload_date, IFNULL(tr_latest.last_chapter_date, 0))"
			else -> "IFNULL((SELECT MAX(upload_date) FROM chapters WHERE chapters.manga_id = manga.manga_id), IFNULL((SELECT last_chapter_date FROM tracks WHERE tracks.manga_id = manga.manga_id), 0))"
		},
	)

	override fun getCondition(option: ListFilterOption): String? = when (option) {
		ListFilterOption.Macro.COMPLETED -> "EXISTS(SELECT * FROM history WHERE history.manga_id = favourites.manga_id AND history.percent >= $PROGRESS_COMPLETED AND history.deleted_at = 0)"
		ListFilterOption.Macro.NEW_CHAPTERS -> "(SELECT chapters_new FROM tracks WHERE tracks.manga_id = favourites.manga_id) > 0"
		ListFilterOption.Macro.NSFW -> "manga.nsfw = 1"
		is ListFilterOption.Tag -> "EXISTS(SELECT * FROM manga_tags WHERE favourites.manga_id = manga_tags.manga_id AND tag_id = ${option.tagId})"
		ListFilterOption.Downloaded -> "EXISTS(SELECT * FROM local_index WHERE local_index.manga_id = favourites.manga_id)"
		is ListFilterOption.Source -> "manga.source = ${sqlEscapeString(option.mangaSource.name)}"
		is ListFilterOption.State -> option.state?.let { "manga.state = ${sqlEscapeString(it.name)}" }
		else -> null
	}

	private companion object {
		const val IN_CLAUSE_CHUNK_SIZE = 500
	}
}
