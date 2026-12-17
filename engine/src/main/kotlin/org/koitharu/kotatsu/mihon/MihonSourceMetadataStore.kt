package org.koitharu.kotatsu.mihon

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import eu.kanade.tachiyomi.util.lang.Hash
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.mihon.data.MihonChapterMemoEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kotatsu's Manga model has no fields for Mihon's memo/update strategy/initialized state.
 * Persist manga-level flags in SharedPreferences and chapter-level memos in Room so unbounded
 * per-chapter JSON entries never bloat a single XML prefs file in RAM.
 */
@Singleton
class MihonSourceMetadataStore @Inject constructor(
	@ApplicationContext context: Context,
	private val database: MangaDatabase,
) {

	private val preferences = context.getSharedPreferences(STORAGE_NAME, Context.MODE_PRIVATE)
	private val json = Json

	fun restore(sourceId: Long, mangaUrl: String, manga: SManga) {
		val prefix = keyPrefix(sourceId, mangaUrl)
		readMemo(prefix + KEY_MEMO)?.let { manga.memo = it }
		preferences.getString(prefix + KEY_UPDATE_STRATEGY, null)
			?.let { runCatching { UpdateStrategy.valueOf(it) }.getOrNull() }
			?.let { manga.update_strategy = it }
		if (preferences.contains(prefix + KEY_INITIALIZED)) {
			manga.initialized = preferences.getBoolean(prefix + KEY_INITIALIZED, manga.initialized)
		}
	}

	/**
	 * Persist only the memos of a listing page (used at browse/search time). New-API extensions carry
	 * the manga id in SManga.memo and need it back inside getMangaUpdate; a full [save] here would
	 * also overwrite update_strategy/initialized with pre-details defaults.
	 */
	fun saveMemos(sourceId: Long, mangas: List<SManga>) {
		val changed = mangas.mapNotNull { manga ->
			if (manga.memo.isEmpty()) return@mapNotNull null
			val key = keyPrefix(sourceId, manga.url) + KEY_MEMO
			val value = manga.memo.toString()
			if (preferences.getString(key, null) == value) null else key to value
		}
		if (changed.isEmpty()) return
		preferences.edit {
			for ((key, value) in changed) putString(key, value)
		}
	}

	fun save(sourceId: Long, mangaUrl: String, manga: SManga) {
		val prefix = keyPrefix(sourceId, mangaUrl)
		val memo = manga.memo.toString()
		val strategy = manga.update_strategy.name
		// Runs on every details load; skip the full-file rewrite when nothing changed.
		if (preferences.getString(prefix + KEY_MEMO, null) == memo &&
			preferences.getString(prefix + KEY_UPDATE_STRATEGY, null) == strategy &&
			preferences.contains(prefix + KEY_INITIALIZED) &&
			preferences.getBoolean(prefix + KEY_INITIALIZED, false) == manga.initialized
		) {
			return
		}
		preferences.edit {
			putString(prefix + KEY_MEMO, memo)
			putString(prefix + KEY_UPDATE_STRATEGY, strategy)
			putBoolean(prefix + KEY_INITIALIZED, manga.initialized)
		}
	}

	/**
	 * Batch-loads all persisted chapter memos for a manga in one Room query so chapter-list mapping
	 * never hits an N+1 query bottleneck on 1,000+ chapter series.
	 */
	suspend fun restoreChapterMemosBatch(sourceId: Long, mangaUrl: String): Map<String, JsonObject> {
		val rows = runCatching {
			database.getMihonChapterMemoDao().findByManga(sourceId, mangaUrl)
		}.getOrDefault(emptyList())
		if (rows.isEmpty()) return emptyMap()
		val result = HashMap<String, JsonObject>(rows.size)
		for (row in rows) {
			parseMemo(row.memoJson)?.let { result[row.chapterUrl] = it }
		}
		return result
	}

	/**
	 * New-API extensions (KeiSource/Iken) store the chapter id in SChapter.memo and throw
	 * "Refresh Chapter List" in getPageList when it is missing. Reads Room first and lazily migrates
	 * any legacy SharedPreferences entry on miss.
	 */
	suspend fun restoreChapterMemo(sourceId: Long, mangaUrl: String, chapterUrl: String): JsonObject? {
		val fromDb = runCatching {
			database.getMihonChapterMemoDao().findOne(sourceId, mangaUrl, chapterUrl)
		}.getOrNull()?.let(::parseMemo)
		if (fromDb != null) return fromDb

		val legacyKey = chapterMemoKey(sourceId, mangaUrl, chapterUrl)
		val legacyObj = readMemo(legacyKey) ?: return null
		runCatching {
			database.getMihonChapterMemoDao().upsertAll(
				listOf(
					MihonChapterMemoEntity(
						sourceId = sourceId,
						mangaUrl = mangaUrl,
						chapterUrl = chapterUrl,
						memoJson = legacyObj.toString(),
						updatedAt = System.currentTimeMillis(),
					),
				),
			)
			preferences.edit { remove(legacyKey) }
		}
		return legacyObj
	}

	/**
	 * A memo saved before they were scoped to their manga. Correct for most sources, but for one
	 * whose chapter urls repeat across manga it may belong to whichever manga saved it last.
	 */
	fun restoreLegacyChapterMemo(sourceId: Long, chapterUrl: String): JsonObject? =
		readMemo(keyPrefix(sourceId, chapterUrl) + KEY_MEMO)

	private fun readMemo(key: String): JsonObject? = preferences.getString(key, null)?.let(::parseMemo)

	private fun parseMemo(encoded: String): JsonObject? =
		runCatching { json.parseToJsonElement(encoded).jsonObject }.getOrNull()

	suspend fun saveChapterMemos(sourceId: Long, mangaUrl: String, memos: Map<String, JsonObject>) {
		if (memos.isEmpty()) return
		val dao = database.getMihonChapterMemoDao()
		val existingByUrl = runCatching {
			dao.findByManga(sourceId, mangaUrl).associate { it.chapterUrl to it.memoJson }
		}.getOrDefault(emptyMap())
		val now = System.currentTimeMillis()
		val toUpsert = ArrayList<MihonChapterMemoEntity>(memos.size)
		val legacyKeysToRemove = ArrayList<String>()
		for ((chapterUrl, memo) in memos) {
			val encoded = memo.toString()
			if (existingByUrl[chapterUrl] != encoded) {
				toUpsert += MihonChapterMemoEntity(
					sourceId = sourceId,
					mangaUrl = mangaUrl,
					chapterUrl = chapterUrl,
					memoJson = encoded,
					updatedAt = now,
				)
			}
			val legacyKey = chapterMemoKey(sourceId, mangaUrl, chapterUrl)
			if (preferences.contains(legacyKey)) {
				legacyKeysToRemove += legacyKey
			}
		}
		if (toUpsert.isNotEmpty()) {
			toUpsert.chunked(200).forEach { chunk ->
				dao.upsertAll(chunk)
			}
		}
		if (legacyKeysToRemove.isNotEmpty()) {
			preferences.edit {
				for (key in legacyKeysToRemove) remove(key)
			}
		}
	}

	private fun keyPrefix(sourceId: Long, mangaUrl: String): String =
		Hash.sha256("$sourceId\n$mangaUrl") + "."

	// Urls never contain '\n', so this can't collide with a manga's own keyPrefix.
	private fun chapterMemoKey(sourceId: Long, mangaUrl: String, chapterUrl: String): String =
		keyPrefix(sourceId, "$mangaUrl\n$chapterUrl") + KEY_MEMO

	private companion object {
		const val STORAGE_NAME = "mihon_source_metadata"
		const val KEY_MEMO = "memo"
		const val KEY_UPDATE_STRATEGY = "update_strategy"
		const val KEY_INITIALIZED = "initialized"
	}
}
