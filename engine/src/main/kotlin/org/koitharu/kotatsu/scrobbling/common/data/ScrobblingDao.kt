package org.koitharu.kotatsu.scrobbling.common.data

import androidx.room.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive

@Dao
abstract class ScrobblingDao {

	@Query("SELECT * FROM scrobblings WHERE scrobbler = :scrobbler AND manga_id = :mangaId")
	abstract suspend fun find(scrobbler: Int, mangaId: Long): ScrobblingEntity?

	@Query("SELECT * FROM scrobblings WHERE scrobbler = :scrobbler AND manga_id = :mangaId")
	abstract fun observe(scrobbler: Int, mangaId: Long): Flow<ScrobblingEntity?>

	@Query("SELECT * FROM scrobblings WHERE scrobbler = :scrobbler")
	abstract fun observe(scrobbler: Int): Flow<List<ScrobblingEntity>>

	@Query("SELECT * FROM scrobblings WHERE manga_id = :mangaId")
	abstract suspend fun findAll(mangaId: Long): List<ScrobblingEntity>

	@Query("SELECT scrobbler, manga_id, target_id FROM scrobblings WHERE target_id != 0")
	abstract suspend fun findAllKeys(): List<ScrobblingKeyTuple>

	data class ScrobblingKeyTuple(
		@ColumnInfo(name = "scrobbler") val scrobbler: Int,
		@ColumnInfo(name = "manga_id") val mangaId: Long,
		@ColumnInfo(name = "target_id") val targetId: Long,
	)

	/**
	 * Other manga linked to the very same remote entry on the same tracker — a definite duplicate,
	 * whatever the titles happen to look like. Mirrors mihon's `track_dupes` CTE.
	 */
	@Query(
		"SELECT DISTINCT s2.manga_id FROM scrobblings s1 " +
			"INNER JOIN scrobblings s2 ON s1.scrobbler = s2.scrobbler " +
			"AND s1.target_id = s2.target_id AND s1.manga_id != s2.manga_id " +
			"WHERE s1.manga_id = :mangaId",
	)
	abstract suspend fun findLinkedMangaIds(mangaId: Long): LongArray

	@Upsert
	abstract suspend fun upsert(entity: ScrobblingEntity)

	@Query("DELETE FROM scrobblings WHERE scrobbler = :scrobbler AND manga_id = :mangaId")
	abstract suspend fun delete(scrobbler: Int, mangaId: Long)

	@Query(
		"SELECT * FROM scrobblings " +
			"WHERE (scrobbler, id, manga_id) > (:lastScrobbler, :lastId, :lastMangaId) " +
			"ORDER BY scrobbler ASC, id ASC, manga_id ASC LIMIT :limit",
	)
	protected abstract suspend fun findKeyset(
		lastScrobbler: Int,
		lastId: Int,
		lastMangaId: Long,
		limit: Int,
	): List<ScrobblingEntity>

	fun dumpEnabled(): Flow<ScrobblingEntity> = flow {
		val window = 500
		var lastScrobbler = Int.MIN_VALUE
		var lastId = Int.MIN_VALUE
		var lastMangaId = Long.MIN_VALUE
		while (currentCoroutineContext().isActive) {
			val list = findKeyset(lastScrobbler, lastId, lastMangaId, window)
			if (list.isEmpty()) {
				break
			}
			val tail = list.last()
			lastScrobbler = tail.scrobbler
			lastId = tail.id
			lastMangaId = tail.mangaId
			list.forEach { emit(it) }
			if (list.size < window) {
				break
			}
		}
	}
}
