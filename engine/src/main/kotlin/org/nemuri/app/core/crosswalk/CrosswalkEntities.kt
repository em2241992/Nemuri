package org.nemuri.app.core.crosswalk

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import org.koitharu.kotatsu.core.db.entity.MangaEntity

@Entity(
	tableName = "dim_master_crosswalk",
	indices = [
		Index(value = ["title_slug"]),
		Index(value = ["anilist_id"]),
		Index(value = ["mal_id"]),
		Index(value = ["kitsu_id"]),
		Index(value = ["mangadex_uuid"]),
		Index(value = ["mangaupdates_id"]),
	],
)
data class MasterCrosswalkEntity(
	@PrimaryKey(autoGenerate = true)
	@ColumnInfo(name = "master_work_id")
	val masterWorkId: Long = 0L,
	@ColumnInfo(name = "anilist_id")
	val anilistId: Long? = null,
	@ColumnInfo(name = "mal_id")
	val malId: Long? = null,
	@ColumnInfo(name = "mangaupdates_id")
	val mangaUpdatesId: String? = null,
	@ColumnInfo(name = "kitsu_id")
	val kitsuId: Long? = null,
	@ColumnInfo(name = "mangadex_uuid")
	val mangadexUuid: String? = null,
	@ColumnInfo(name = "title_canonical")
	val titleCanonical: String,
	@ColumnInfo(name = "title_slug")
	val titleSlug: String,
	@ColumnInfo(name = "title_english")
	val titleEnglish: String? = null,
	@ColumnInfo(name = "title_romaji")
	val titleRomaji: String? = null,
	@ColumnInfo(name = "title_native")
	val titleNative: String? = null,
	@ColumnInfo(name = "normalized_aliases_fts")
	val normalizedAliasesFts: String = "",
	@ColumnInfo(name = "updated_at")
	val updatedAt: Long = System.currentTimeMillis(),
)

@Fts4(contentEntity = MasterCrosswalkEntity::class)
@Entity(tableName = "dim_master_crosswalk_fts")
data class MasterCrosswalkFtsEntity(
	@ColumnInfo(name = "normalized_aliases_fts")
	val normalizedAliasesFts: String,
)

@Entity(
	tableName = "bridge_source_manga",
	primaryKeys = ["master_work_id", "manga_id"],
	foreignKeys = [
		ForeignKey(
			entity = MasterCrosswalkEntity::class,
			parentColumns = ["master_work_id"],
			childColumns = ["master_work_id"],
			onDelete = ForeignKey.CASCADE,
		),
		ForeignKey(
			entity = MangaEntity::class,
			parentColumns = ["manga_id"],
			childColumns = ["manga_id"],
			onDelete = ForeignKey.CASCADE,
		),
	],
	indices = [
		Index(value = ["manga_id"]),
	],
)
data class BridgeSourceMangaEntity(
	@ColumnInfo(name = "master_work_id")
	val masterWorkId: Long,
	@ColumnInfo(name = "manga_id")
	val mangaId: Long,
	@ColumnInfo(name = "source_name")
	val sourceName: String,
	@ColumnInfo(name = "source_url")
	val sourceUrl: String,
	@ColumnInfo(name = "title")
	val title: String,
	@ColumnInfo(name = "is_primary")
	val isPrimary: Boolean = true,
	@ColumnInfo(name = "is_orphaned")
	val isOrphaned: Boolean = false,
	@ColumnInfo(name = "linked_at")
	val linkedAt: Long = System.currentTimeMillis(),
)
