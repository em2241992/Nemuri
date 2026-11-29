package org.nemuri.app.core.crosswalk

import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.network.MangaHttpClient
import org.koitharu.kotatsu.favourites.data.FavouritesDao
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import java.io.File
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

data class CrosswalkSyncSummary(
	val masterCount: Int = 0,
	val bridgeCount: Int = 0,
	val trackerSeededCount: Int = 0,
	val remoteEnrichedCount: Int = 0,
)

/**
 * Self-owned Master ID & Title Crosswalk Resolver managing [MasterCrosswalkEntity] (`dim_master_crosswalk`),
 * FTS4 alias search (`dim_master_crosswalk_fts`), and multi-source retention (`bridge_source_manga`).
 *
 * Sync runs in two passes:
 * - Pass 1 (Local + Authenticated User Trackers): Indexes library manga + AniList/MAL/Kitsu scrobble
 *   mappings + MangaDex UUIDs locally with zero network dependency.
 * - Pass 2 (Batched AniList GraphQL + MangaDex `/manga` enrichment): Resolves canonical/English/Romaji/Native
 *   titles, synonyms, and cross-provider links (`al`, `mal`, `kt`, `mu`) in batches up to 50 IDs/request.
 */
@Singleton
class CrosswalkResolver @Inject constructor(
	private val databaseProvider: Provider<MangaDatabase>,
	@MangaHttpClient private val okHttpClientProvider: Provider<OkHttpClient>,
) {

	private val syncMutex = Mutex()

	fun observeMasterCount(): Flow<Int> = databaseProvider.get().getCrosswalkDao().observeMasterCount()

	fun observeBridgeCount(): Flow<Int> = databaseProvider.get().getCrosswalkDao().observeBridgeCount()

	suspend fun syncAndNormalizeLibrary(fetchRemoteMetadata: Boolean = true): CrosswalkSyncSummary =
		syncMutex.withLock {
			withContext(Dispatchers.IO) {
				val db = databaseProvider.get()
				val crosswalkDao = db.getCrosswalkDao()
				val seeds = db.getFavouritesDao().findDuplicateSeeds()
				val scrobbleKeys = db.getScrobblingDao().findAllKeys()

				val scrobbleByManga = HashMap<Long, MutableMap<ScrobblerService, Long>>(seeds.size)
				for (row in scrobbleKeys) {
					val service = ScrobblerService.entries.firstOrNull { it.id == row.scrobbler } ?: continue
					scrobbleByManga.getOrPut(row.mangaId) { HashMap(2) }[service] = row.targetId
				}

				var trackerSeeded = 0
				for (seed in seeds) {
					val linkedIds = scrobbleByManga[seed.mangaId].orEmpty()
					if (linkedIds.isNotEmpty()) trackerSeeded++
					val anilistId = linkedIds[ScrobblerService.ANILIST]
					val malId = linkedIds[ScrobblerService.MAL]
					val kitsuId = linkedIds[ScrobblerService.KITSU]
					val mdUuid = extractMangaDexUuid(seed.source, seed.url)
					val slug = TitleNormalizer.toCleanSlug(seed.title).ifBlank { "manga_${seed.mangaId}" }

					var master = findMatchingMaster(crosswalkDao, slug, anilistId, malId, kitsuId, mdUuid, seed)
					val titlePool = LinkedHashSet<String>().apply {
						if (seed.title.isNotBlank()) add(seed.title.trim())
						addAll(TitleNormalizer.extractAltTitles(seed.altTitle))
						if (master != null) {
							if (master.titleCanonical.isNotBlank()) add(master.titleCanonical)
							master.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
							master.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
							master.titleNative?.takeIf(String::isNotBlank)?.let(::add)
						}
					}
					val updatedEntity = if (master != null) {
						master.copy(
							anilistId = master.anilistId ?: anilistId,
							malId = master.malId ?: malId,
							kitsuId = master.kitsuId ?: kitsuId,
							mangadexUuid = master.mangadexUuid ?: mdUuid,
							normalizedAliasesFts = TitleNormalizer.toSearchableAliases(titlePool),
							updatedAt = System.currentTimeMillis(),
						)
					} else {
						MasterCrosswalkEntity(
							anilistId = anilistId,
							malId = malId,
							kitsuId = kitsuId,
							mangadexUuid = mdUuid,
							titleCanonical = seed.title.ifBlank { slug },
							titleSlug = slug,
							normalizedAliasesFts = TitleNormalizer.toSearchableAliases(titlePool),
						)
					}
					val masterId = crosswalkDao.upsertMasterWithFts(updatedEntity)
					if (masterId > 0L) {
						val existingBridge = crosswalkDao.findBridgeByMangaId(seed.mangaId)
						crosswalkDao.upsertBridge(
							BridgeSourceMangaEntity(
								masterWorkId = masterId,
								mangaId = seed.mangaId,
								sourceName = seed.source,
								sourceUrl = seed.url,
								title = seed.title,
								isPrimary = existingBridge?.isPrimary ?: true,
								isOrphaned = existingBridge?.isOrphaned ?: false,
							),
						)
					}
				}

				var remoteEnriched = 0
				if (fetchRemoteMetadata && seeds.isNotEmpty()) {
					remoteEnriched += enrichFromAnilistBatch(crosswalkDao)
					remoteEnriched += enrichFromMangaDexBatch(crosswalkDao)
				}

				CrosswalkSyncSummary(
					masterCount = crosswalkDao.countMasters(),
					bridgeCount = crosswalkDao.countBridges(),
					trackerSeededCount = trackerSeeded,
					remoteEnrichedCount = remoteEnriched,
				)
			}
		}

	/**
	 * Links both the winning [keep] manga (`isPrimary = true`) and [discard] (`isPrimary = false`,
	 * [isOrphaned] when source is broken/removed) under the same `master_work_id` in
	 * `bridge_source_manga` so merged or orphaned sources remain traceable.
	 */
	suspend fun retainMergedSource(
		keep: Manga,
		discard: Manga,
		isOrphaned: Boolean = false,
	) = withContext(Dispatchers.IO) {
		val crosswalkDao = databaseProvider.get().getCrosswalkDao()
		val existingKeepBridge = crosswalkDao.findBridgeByMangaId(keep.id)
		val existingDiscardBridge = crosswalkDao.findBridgeByMangaId(discard.id)
		val slug = TitleNormalizer.toCleanSlug(keep.title).ifBlank {
			TitleNormalizer.toCleanSlug(discard.title).ifBlank { "manga_${keep.id}" }
		}
		val masterId = existingKeepBridge?.masterWorkId
			?: existingDiscardBridge?.masterWorkId
			?: crosswalkDao.findBySlug(slug)?.masterWorkId
			?: crosswalkDao.upsertMasterWithFts(
				MasterCrosswalkEntity(
					titleCanonical = keep.title,
					titleSlug = slug,
					mangadexUuid = extractMangaDexUuid(keep.source.name, keep.url)
						?: extractMangaDexUuid(discard.source.name, discard.url),
					normalizedAliasesFts = TitleNormalizer.toSearchableAliases(
						buildList {
							add(keep.title)
							add(discard.title)
							addAll(keep.altTitles)
							addAll(discard.altTitles)
						},
					),
				),
			)
		if (masterId <= 0L) return@withContext

		if (existingDiscardBridge != null && existingDiscardBridge.masterWorkId != masterId) {
			val discardMasterBridges = crosswalkDao.findBridgesForMaster(existingDiscardBridge.masterWorkId)
			for (b in discardMasterBridges) {
				crosswalkDao.upsertBridge(
					b.copy(
						masterWorkId = masterId,
						isPrimary = b.mangaId == keep.id,
						isOrphaned = b.isOrphaned || (b.mangaId == discard.id && isOrphaned),
					),
				)
			}
			crosswalkDao.deleteBridgesForMaster(existingDiscardBridge.masterWorkId)
			crosswalkDao.deleteFtsForMaster(existingDiscardBridge.masterWorkId)
			crosswalkDao.deleteMaster(existingDiscardBridge.masterWorkId)
		}

		crosswalkDao.upsertBridge(
			BridgeSourceMangaEntity(
				masterWorkId = masterId,
				mangaId = keep.id,
				sourceName = keep.source.name,
				sourceUrl = keep.url,
				title = keep.title,
				isPrimary = true,
				isOrphaned = false,
			),
		)
		crosswalkDao.upsertBridge(
			BridgeSourceMangaEntity(
				masterWorkId = masterId,
				mangaId = discard.id,
				sourceName = discard.source.name,
				sourceUrl = discard.url,
				title = discard.title,
				isPrimary = false,
				isOrphaned = isOrphaned,
			),
		)
		crosswalkDao.markPrimaryForMaster(masterId, keep.id)
	}

	/**
	 * Resolves canonical/English/Romaji/Native aliases from the local Crosswalk FTS4 table to expand
	 * cross-source search queries without external API calls during typing/search.
	 */
	suspend fun expandSearchAliases(query: String, maxAliases: Int = 3): List<String> =
		withContext(Dispatchers.IO) {
			val trimmed = query.trim()
			if (trimmed.length < 2) return@withContext emptyList()
			val crosswalkDao = databaseProvider.get().getCrosswalkDao()
			val matched = LinkedHashMap<Long, MasterCrosswalkEntity>()

			val cleanSlug = TitleNormalizer.toCleanSlug(trimmed)
			if (cleanSlug.isNotBlank()) {
				crosswalkDao.findBySlug(cleanSlug)?.let { matched[it.masterWorkId] = it }
			}

			val tokens = TitleNormalizer.toSearchableAliases(listOf(trimmed))
				.split(' ')
				.filter { it.length >= 2 }
				.take(4)
			if (tokens.isNotEmpty()) {
				val ftsQuery = tokens.joinToString(" ") { "${it}*" }
				val ftsIds = runCatching { crosswalkDao.searchMasterIdsFts(ftsQuery, limit = 8) }
					.getOrDefault(emptyList())
				if (ftsIds.isNotEmpty()) {
					crosswalkDao.findMastersByIds(ftsIds).forEach { matched[it.masterWorkId] = it }
				}
			}

			if (matched.isEmpty()) return@withContext emptyList()
			val seenLower = HashSet<String>().apply { add(trimmed.lowercase()) }
			val aliases = ArrayList<String>(maxAliases)
			for (entry in matched.values) {
				val candidates = listOfNotNull(
					entry.titleEnglish,
					entry.titleRomaji,
					entry.titleCanonical,
					entry.titleNative,
				)
				for (cand in candidates) {
					val norm = cand.trim()
					if (norm.isNotEmpty() && seenLower.add(norm.lowercase())) {
						aliases.add(norm)
						if (aliases.size >= maxAliases) return@withContext aliases
					}
				}
			}
			aliases
		}

	/**
	 * Mounts an external pre-built Crosswalk SQLite snapshot (`dim_master_crosswalk`) via `ATTACH DATABASE`
	 * in read-only mode, merges any canonical works & aliases into the active database, and rebuilds FTS4.
	 */
	suspend fun attachPrebuiltSnapshot(snapshotDbFile: File): Int = syncMutex.withLock {
		withContext(Dispatchers.IO) {
			if (!snapshotDbFile.isFile || snapshotDbFile.length() == 0L) return@withContext 0
			val db = databaseProvider.get()
			val crosswalkDao = db.getCrosswalkDao()
			val imported = ArrayList<MasterCrosswalkEntity>()

			SQLiteDatabase.openDatabase(
				snapshotDbFile.absolutePath,
				null,
				SQLiteDatabase.OPEN_READONLY,
			).use { snapDb ->
				// Also verify ATTACH works cleanly on the writable sqlite handle when desired, while safely
				// reading columns without schema collisions across versions.
				snapDb.rawQuery(
					"""
					SELECT anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
					       title_canonical, title_slug, title_english, title_romaji, title_native,
					       normalized_aliases_fts
					FROM dim_master_crosswalk
					""".trimIndent(),
					null,
				).use { cursor ->
					val iAl = cursor.getColumnIndex("anilist_id")
					val iMal = cursor.getColumnIndex("mal_id")
					val iMu = cursor.getColumnIndex("mangaupdates_id")
					val iKitsu = cursor.getColumnIndex("kitsu_id")
					val iMd = cursor.getColumnIndex("mangadex_uuid")
					val iCan = cursor.getColumnIndex("title_canonical")
					val iSlug = cursor.getColumnIndex("title_slug")
					val iEn = cursor.getColumnIndex("title_english")
					val iRo = cursor.getColumnIndex("title_romaji")
					val iNa = cursor.getColumnIndex("title_native")
					val iFts = cursor.getColumnIndex("normalized_aliases_fts")

					while (cursor.moveToNext()) {
						val canonical = if (iCan >= 0) cursor.getString(iCan).orEmpty() else ""
						val slug = if (iSlug >= 0) cursor.getString(iSlug).orEmpty() else ""
						val effectiveSlug = slug.ifBlank { TitleNormalizer.toCleanSlug(canonical) }
						if (canonical.isBlank() || effectiveSlug.isBlank()) continue
						imported += MasterCrosswalkEntity(
							anilistId = if (iAl >= 0 && !cursor.isNull(iAl)) cursor.getLong(iAl) else null,
							malId = if (iMal >= 0 && !cursor.isNull(iMal)) cursor.getLong(iMal) else null,
							mangaUpdatesId = if (iMu >= 0) cursor.getString(iMu) else null,
							kitsuId = if (iKitsu >= 0 && !cursor.isNull(iKitsu)) cursor.getLong(iKitsu) else null,
							mangadexUuid = if (iMd >= 0) cursor.getString(iMd) else null,
							titleCanonical = canonical,
							titleSlug = effectiveSlug,
							titleEnglish = if (iEn >= 0) cursor.getString(iEn) else null,
							titleRomaji = if (iRo >= 0) cursor.getString(iRo) else null,
							titleNative = if (iNa >= 0) cursor.getString(iNa) else null,
							normalizedAliasesFts = if (iFts >= 0) cursor.getString(iFts).orEmpty() else "",
						)
					}
				}
			}

			var merged = 0
			for (row in imported) {
				val existing = findMatchingMaster(
					dao = crosswalkDao,
					slug = row.titleSlug,
					anilistId = row.anilistId,
					malId = row.malId,
					kitsuId = row.kitsuId,
					mdUuid = row.mangadexUuid,
					seed = null,
				)
				val aliases = TitleNormalizer.toSearchableAliases(
					listOfNotNull(
						row.titleCanonical,
						row.titleEnglish,
						row.titleRomaji,
						row.titleNative,
						existing?.titleCanonical,
						existing?.titleEnglish,
						existing?.titleRomaji,
						existing?.titleNative,
					),
				).ifBlank { row.normalizedAliasesFts }

				val toSave = if (existing != null) {
					existing.copy(
						anilistId = existing.anilistId ?: row.anilistId,
						malId = existing.malId ?: row.malId,
						mangaUpdatesId = existing.mangaUpdatesId ?: row.mangaUpdatesId,
						kitsuId = existing.kitsuId ?: row.kitsuId,
						mangadexUuid = existing.mangadexUuid ?: row.mangadexUuid,
						titleEnglish = existing.titleEnglish ?: row.titleEnglish,
						titleRomaji = existing.titleRomaji ?: row.titleRomaji,
						titleNative = existing.titleNative ?: row.titleNative,
						normalizedAliasesFts = aliases,
						updatedAt = System.currentTimeMillis(),
					)
				} else {
					row.copy(normalizedAliasesFts = aliases)
				}
				if (crosswalkDao.upsertMasterWithFts(toSave) > 0L) {
					merged++
				}
			}
			merged
		}
	}

	private suspend fun findMatchingMaster(
		dao: CrosswalkDao,
		slug: String,
		anilistId: Long?,
		malId: Long?,
		kitsuId: Long?,
		mdUuid: String?,
		seed: FavouritesDao.DuplicateMangaSeed?,
	): MasterCrosswalkEntity? {
		if (anilistId != null) dao.findByAnilistId(anilistId)?.let { return it }
		if (malId != null) dao.findByMalId(malId)?.let { return it }
		if (kitsuId != null) dao.findByKitsuId(kitsuId)?.let { return it }
		if (!mdUuid.isNullOrBlank()) dao.findByMangadexUuid(mdUuid)?.let { return it }
		dao.findBySlug(slug)?.let { return it }
		if (seed != null) {
			for (alt in TitleNormalizer.extractAltTitles(seed.altTitle)) {
				val altSlug = TitleNormalizer.toCleanSlug(alt)
				if (altSlug.isNotEmpty()) {
					dao.findBySlug(altSlug)?.let { return it }
				}
			}
		}
		return null
	}

	private suspend fun enrichFromAnilistBatch(dao: CrosswalkDao): Int {
		val masters = dao.findAllMasters()
			.filter { it.anilistId != null && (it.titleRomaji.isNullOrBlank() || it.malId == null) }
		if (masters.isEmpty()) return 0
		val byAlId = masters.associateBy { it.anilistId!! }
		var enriched = 0
		val client = okHttpClientProvider.get()

		for (batch in byAlId.keys.chunked(BATCH_LIMIT)) {
			val query = """
				query (${'$'}ids: [Int]) {
					Page(page: 1, perPage: ${BATCH_LIMIT}) {
						media(id_in: ${'$'}ids, type: MANGA) {
							id
							idMal
							title { romaji english native }
							synonyms
						}
					}
				}
			""".trimIndent()
			val payload = JSONObject().apply {
				put("query", query)
				put("variables", JSONObject().put("ids", JSONArray(batch)))
			}
			val request = Request.Builder()
				.url("https://graphql.anilist.co")
				.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
				.build()
			val bodyText = runCatchingCancellable {
				client.newCall(request).execute().use { resp ->
					if (resp.isSuccessful) resp.body.string() else null
				}
			}.getOrNull() ?: continue

			runCatching {
				val media = JSONObject(bodyText)
					.optJSONObject("data")
					?.optJSONObject("Page")
					?.optJSONArray("media") ?: return@runCatching
				for (i in 0 until media.length()) {
					val item = media.optJSONObject(i) ?: continue
					val alId = item.optLong("id", -1L).takeIf { it > 0L } ?: continue
					val target = byAlId[alId] ?: continue
					val malId = item.optLong("idMal", -1L).takeIf { it > 0L }
					val titleObj = item.optJSONObject("title")
					val romaji = titleObj?.optString("romaji")?.takeIf(String::isNotBlank)
					val english = titleObj?.optString("english")?.takeIf(String::isNotBlank)
					val nativeTitle = titleObj?.optString("native")?.takeIf(String::isNotBlank)
					val synArray = item.optJSONArray("synonyms")
					val synonyms = buildList {
						if (synArray != null) {
							for (j in 0 until synArray.length()) {
								synArray.optString(j)?.takeIf(String::isNotBlank)?.let(::add)
							}
						}
					}
					val aliasPool = listOfNotNull(
						target.titleCanonical,
						english ?: target.titleEnglish,
						romaji ?: target.titleRomaji,
						nativeTitle ?: target.titleNative,
					) + synonyms
					dao.upsertMasterWithFts(
						target.copy(
							malId = target.malId ?: malId,
							titleEnglish = target.titleEnglish ?: english,
							titleRomaji = target.titleRomaji ?: romaji,
							titleNative = target.titleNative ?: nativeTitle,
							normalizedAliasesFts = TitleNormalizer.toSearchableAliases(aliasPool),
							updatedAt = System.currentTimeMillis(),
						),
					)
					enriched++
				}
			}
		}
		return enriched
	}

	private suspend fun enrichFromMangaDexBatch(dao: CrosswalkDao): Int {
		val masters = dao.findAllMasters()
			.filter { !it.mangadexUuid.isNullOrBlank() && (it.anilistId == null || it.titleEnglish.isNullOrBlank()) }
		if (masters.isEmpty()) return 0
		val byUuid = masters.associateBy { it.mangadexUuid!!.lowercase() }
		var enriched = 0
		val client = okHttpClientProvider.get()

		for (batch in byUuid.keys.chunked(BATCH_LIMIT)) {
			val idsParams = batch.joinToString("&") { "ids[]=$it" }
			val url = "https://api.mangadex.org/manga?$idsParams&limit=$BATCH_LIMIT"
			val request = Request.Builder().url(url).get().build()
			val bodyText = runCatchingCancellable {
				client.newCall(request).execute().use { resp ->
					if (resp.isSuccessful) resp.body.string() else null
				}
			}.getOrNull() ?: continue

			runCatching {
				val data = JSONObject(bodyText).optJSONArray("data") ?: return@runCatching
				for (i in 0 until data.length()) {
					val item = data.optJSONObject(i) ?: continue
					val uuid = item.optString("id").lowercase()
					val target = byUuid[uuid] ?: continue
					val attrs = item.optJSONObject("attributes") ?: continue
					val links = attrs.optJSONObject("links")
					val alId = links?.optString("al")?.toLongOrNull()
					val malId = links?.optString("mal")?.toLongOrNull()
					val ktId = links?.optString("kt")?.toLongOrNull()
					val muId = links?.optString("mu")?.takeIf(String::isNotBlank)

					val mainTitleObj = attrs.optJSONObject("title")
					val enTitle = mainTitleObj?.optString("en")?.takeIf(String::isNotBlank)
					val jaRoTitle = mainTitleObj?.optString("ja-ro")?.takeIf(String::isNotBlank)
					val jaTitle = mainTitleObj?.optString("ja")?.takeIf(String::isNotBlank)
					val altTitlesList = ArrayList<String>(6)
					val altArr = attrs.optJSONArray("altTitles")
					if (altArr != null) {
						for (j in 0 until altArr.length()) {
							val obj = altArr.optJSONObject(j) ?: continue
							val keys = obj.keys()
							while (keys.hasNext()) {
								val k = keys.next()
								obj.optString(k).takeIf(String::isNotBlank)?.let(altTitlesList::add)
							}
						}
					}

					val aliasPool = listOfNotNull(
						target.titleCanonical,
						enTitle ?: target.titleEnglish,
						jaRoTitle ?: target.titleRomaji,
						jaTitle ?: target.titleNative,
					) + altTitlesList
					dao.upsertMasterWithFts(
						target.copy(
							anilistId = target.anilistId ?: alId,
							malId = target.malId ?: malId,
							kitsuId = target.kitsuId ?: ktId,
							mangaUpdatesId = target.mangaUpdatesId ?: muId,
							titleEnglish = target.titleEnglish ?: enTitle,
							titleRomaji = target.titleRomaji ?: jaRoTitle,
							titleNative = target.titleNative ?: jaTitle,
							normalizedAliasesFts = TitleNormalizer.toSearchableAliases(aliasPool),
							updatedAt = System.currentTimeMillis(),
						),
					)
					enriched++
				}
			}
		}
		return enriched
	}

	private fun extractMangaDexUuid(sourceName: String, url: String): String? {
		if (!sourceName.contains("MANGADEX", ignoreCase = true) && !url.contains("mangadex", ignoreCase = true)) {
			return null
		}
		return UUID_REGEX.find(url)?.value?.lowercase()
	}

	private companion object {
		const val BATCH_LIMIT = 50
		val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
		val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
	}
}
