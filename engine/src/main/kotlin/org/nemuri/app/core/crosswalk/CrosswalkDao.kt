package org.nemuri.app.core.crosswalk

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class MangaAltTitlePair(
	@ColumnInfo(name = "manga_id")
	val mangaId: Long,
	@ColumnInfo(name = "title")
	val title: String,
)

data class MangaCrosswalkAliasesRow(
	@ColumnInfo(name = "manga_id")
	val mangaId: Long,
	@ColumnInfo(name = "title_canonical")
	val titleCanonical: String,
	@ColumnInfo(name = "title_english")
	val titleEnglish: String?,
	@ColumnInfo(name = "title_romaji")
	val titleRomaji: String?,
	@ColumnInfo(name = "title_native")
	val titleNative: String?,
)

@Dao
abstract class CrosswalkDao {

	@Query("SELECT COUNT(*) FROM dim_master_crosswalk")
	abstract fun observeMasterCount(): Flow<Int>

	@Query("SELECT COUNT(*) FROM bridge_source_manga")
	abstract fun observeBridgeCount(): Flow<Int>

	@Query("SELECT COUNT(DISTINCT manga_id) FROM bridge_source_manga")
	abstract fun observeLinkedMangaCount(): Flow<Int>

	@Query("SELECT COUNT(*) FROM (SELECT master_work_id FROM bridge_source_manga GROUP BY master_work_id HAVING COUNT(DISTINCT manga_id) > 1)")
	abstract fun observeCrossSourceGroupCount(): Flow<Int>

	@Query("SELECT COUNT(*) FROM dim_master_crosswalk")
	abstract suspend fun countMasters(): Int

	@Query("SELECT COUNT(*) FROM bridge_source_manga")
	abstract suspend fun countBridges(): Int

	@Query("SELECT COUNT(DISTINCT manga_id) FROM bridge_source_manga")
	abstract suspend fun countLinkedManga(): Int

	@Query("SELECT COUNT(*) FROM (SELECT master_work_id FROM bridge_source_manga GROUP BY master_work_id HAVING COUNT(DISTINCT manga_id) > 1)")
	abstract suspend fun countCrossSourceGroups(): Int

	@Query("SELECT * FROM dim_master_crosswalk WHERE master_work_id = :masterWorkId LIMIT 1")
	abstract suspend fun findByMasterId(masterWorkId: Long): MasterCrosswalkEntity?

	open suspend fun findMastersByIds(masterIds: List<Long>): List<MasterCrosswalkEntity> {
		if (masterIds.isEmpty()) return emptyList()
		return masterIds.chunked(500).flatMap { findMastersByIdsChunk(it) }
	}

	@Query("SELECT * FROM dim_master_crosswalk WHERE master_work_id IN (:masterIds)")
	protected abstract suspend fun findMastersByIdsChunk(masterIds: List<Long>): List<MasterCrosswalkEntity>

	@Query("SELECT * FROM dim_master_crosswalk WHERE title_slug = :slug LIMIT 1")
	abstract suspend fun findBySlug(slug: String): MasterCrosswalkEntity?

	@Query("SELECT * FROM dim_master_crosswalk WHERE anilist_id = :anilistId LIMIT 1")
	abstract suspend fun findByAnilistId(anilistId: Long): MasterCrosswalkEntity?

	@Query("SELECT * FROM dim_master_crosswalk WHERE mal_id = :malId LIMIT 1")
	abstract suspend fun findByMalId(malId: Long): MasterCrosswalkEntity?

	@Query("SELECT * FROM dim_master_crosswalk WHERE kitsu_id = :kitsuId LIMIT 1")
	abstract suspend fun findByKitsuId(kitsuId: Long): MasterCrosswalkEntity?

	@Query("SELECT * FROM dim_master_crosswalk WHERE mangadex_uuid = :uuid LIMIT 1")
	abstract suspend fun findByMangadexUuid(uuid: String): MasterCrosswalkEntity?

	@Query("SELECT * FROM dim_master_crosswalk WHERE normalized_aliases_fts != '' LIMIT :limit")
	abstract suspend fun findAllMasters(limit: Int = 5_000): List<MasterCrosswalkEntity>

	@Query("SELECT m.* FROM dim_master_crosswalk m INNER JOIN bridge_source_manga b ON m.master_work_id = b.master_work_id GROUP BY m.master_work_id")
	abstract suspend fun findLibraryMasters(): List<MasterCrosswalkEntity>

	@Query("SELECT * FROM dim_master_crosswalk WHERE mangaupdates_id = :mangaUpdatesId LIMIT 1")
	abstract suspend fun findByMangaUpdatesId(mangaUpdatesId: String): MasterCrosswalkEntity?

	@Query("SELECT docid FROM dim_master_crosswalk_fts WHERE dim_master_crosswalk_fts MATCH :ftsQuery LIMIT :limit")
	abstract suspend fun searchMasterIdsFts(ftsQuery: String, limit: Int = 12): List<Long>

	@Upsert
	abstract suspend fun upsertMaster(entity: MasterCrosswalkEntity): Long

	@Transaction
	open suspend fun upsertMasterWithFts(entity: MasterCrosswalkEntity): Long {
		return if (entity.masterWorkId > 0L) {
			upsertMaster(entity)
			entity.masterWorkId
		} else {
			val insertedId = upsertMaster(entity)
			if (insertedId > 0L) insertedId else (findBySlug(entity.titleSlug)?.masterWorkId ?: 0L)
		}
	}

	@Upsert
	abstract suspend fun upsertBridge(entity: BridgeSourceMangaEntity)

	@Query("SELECT * FROM bridge_source_manga")
	abstract suspend fun findAllBridges(): List<BridgeSourceMangaEntity>

	@Query("SELECT * FROM bridge_source_manga WHERE manga_id = :mangaId LIMIT 1")
	abstract suspend fun findBridgeByMangaId(mangaId: Long): BridgeSourceMangaEntity?

	@Query("SELECT * FROM bridge_source_manga WHERE master_work_id = :masterWorkId")
	abstract suspend fun findBridgesForMaster(masterWorkId: Long): List<BridgeSourceMangaEntity>

	@Query("UPDATE bridge_source_manga SET is_primary = CASE WHEN manga_id = :primaryMangaId THEN 1 ELSE 0 END WHERE master_work_id = :masterWorkId")
	abstract suspend fun markPrimaryForMaster(masterWorkId: Long, primaryMangaId: Long)

	@Query("DELETE FROM bridge_source_manga WHERE manga_id = :mangaId AND master_work_id != :keepMasterWorkId")
	abstract suspend fun deleteOtherBridgesForManga(mangaId: Long, keepMasterWorkId: Long)

	@Query("DELETE FROM bridge_source_manga WHERE master_work_id = :discardMasterId")
	abstract suspend fun deleteBridgesForMaster(discardMasterId: Long)

	@Query("DELETE FROM dim_master_crosswalk WHERE master_work_id = :masterWorkId")
	abstract suspend fun deleteMaster(masterWorkId: Long)

	@Query("DELETE FROM dim_master_crosswalk WHERE master_work_id NOT IN (SELECT DISTINCT master_work_id FROM bridge_source_manga)")
	abstract suspend fun deleteOrphanedMasterRows(): Int

	@Query("SELECT * FROM manga_alt_titles WHERE manga_id = :mangaId ORDER BY CASE origin WHEN 'user' THEN 0 WHEN 'crosswalk' THEN 1 ELSE 2 END, created_at ASC")
	abstract fun observeAltTitlesForManga(mangaId: Long): Flow<List<MangaAltTitleEntity>>

	@Query("SELECT * FROM manga_alt_titles WHERE manga_id = :mangaId ORDER BY CASE origin WHEN 'user' THEN 0 WHEN 'crosswalk' THEN 1 ELSE 2 END, created_at ASC")
	abstract suspend fun findAltTitlesForManga(mangaId: Long): List<MangaAltTitleEntity>

	@Query("SELECT COUNT(*) FROM manga_alt_titles")
	abstract fun observeAllAltTitleCount(): Flow<Int>

	@Query("SELECT manga_id, title FROM manga_alt_titles")
	abstract fun observeAllAltTitlePairs(): Flow<List<MangaAltTitlePair>>

	@Query("SELECT b.manga_id, m.title_canonical, m.title_english, m.title_romaji, m.title_native FROM bridge_source_manga b INNER JOIN dim_master_crosswalk m ON b.master_work_id = m.master_work_id")
	abstract fun observeBridgeMasterAliases(): Flow<List<MangaCrosswalkAliasesRow>>

	@Upsert
	abstract suspend fun upsertAltTitles(entities: List<MangaAltTitleEntity>)

	@Query("DELETE FROM manga_alt_titles WHERE manga_id = :mangaId AND normalized_slug = :normalizedSlug")
	abstract suspend fun deleteAltTitle(mangaId: Long, normalizedSlug: String)

	@Query("SELECT * FROM title_alias_cache WHERE query_slug = :querySlug LIMIT 1")
	abstract suspend fun findAliasCacheBySlug(querySlug: String): TitleAliasCacheEntity?

	@Query("SELECT * FROM title_alias_cache WHERE aliases_joined LIKE :pattern OR title_english LIKE :pattern OR title_romaji LIKE :pattern OR title_native LIKE :pattern ORDER BY updated_at DESC LIMIT :limit")
	abstract suspend fun searchAliasCacheLike(pattern: String, limit: Int = 6): List<TitleAliasCacheEntity>

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	abstract suspend fun upsertAliasCache(entity: TitleAliasCacheEntity): Long

	@Query("DELETE FROM title_alias_cache WHERE cache_id NOT IN (SELECT cache_id FROM title_alias_cache ORDER BY updated_at DESC LIMIT :keepCount)")
	abstract suspend fun pruneOldAliasCache(keepCount: Int = 2000)
}
