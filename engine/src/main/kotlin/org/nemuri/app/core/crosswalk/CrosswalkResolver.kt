package org.nemuri.app.core.crosswalk

import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.favourites.data.FavouritesDao
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

data class CrosswalkSyncSummary(
	val masterCount: Int = 0,
	val bridgeCount: Int = 0,
	val trackerSeededCount: Int = 0,
	val remoteEnrichedCount: Int = 0,
)

data class CrosswalkSyncResult(
	val totalIndexedSeries: Int = 0,
	val linkedLibraryManga: Int = 0,
	val newlyLinkedCount: Int = 0,
	val totalLibraryCount: Int = 0,
	val crossSourceGroups: Int = 0,
)

data class LibraryAliasEnrichSummary(
	val totalProcessed: Int = 0,
	val enrichedMangaCount: Int = 0,
	val aliasesAddedCount: Int = 0,
)

/**
 * Crash-proof, pure-Kotlin Master ID & Title Crosswalk Resolver operating strictly through Room
 * `@Dao` queries with zero external SQLite `ATTACH DATABASE` or raw FTS trigger manipulation.
 *
 * Every public entry point catches SQLite/FTS exceptions cleanly and degrades gracefully instead of
 * crashing the app or poisoning the Room connection pool.
 */
@Singleton
class CrosswalkResolver @Inject constructor(
	private val databaseProvider: Provider<MangaDatabase>,
	@BaseHttpClient private val okHttpClientProvider: Provider<OkHttpClient>,
	private val settings: AppSettings,
) {

	private val syncMutex = Mutex()

	fun observeMasterCount(): Flow<Int> =
		databaseProvider.get().getCrosswalkDao().observeMasterCount()
			.catch { err ->
				Log.w(TAG, "observeMasterCount failed cleanly", err)
				emit(0)
			}

	fun observeBridgeCount(): Flow<Int> =
		databaseProvider.get().getCrosswalkDao().observeBridgeCount()
			.catch { err ->
				Log.w(TAG, "observeBridgeCount failed cleanly", err)
				emit(0)
			}

	fun observeLinkedMangaCount(): Flow<Int> =
		databaseProvider.get().getCrosswalkDao().observeLinkedMangaCount()
			.catch { err ->
				Log.w(TAG, "observeLinkedMangaCount failed cleanly", err)
				emit(0)
			}

	fun observeCrossSourceGroupCount(): Flow<Int> =
		databaseProvider.get().getCrosswalkDao().observeCrossSourceGroupCount()
			.catch { err ->
				Log.w(TAG, "observeCrossSourceGroupCount failed cleanly", err)
				emit(0)
			}

	suspend fun getTelemetryCounts(): Pair<Int, Int> = withContext(Dispatchers.IO) {
		runCatching {
			val dao = databaseProvider.get().getCrosswalkDao()
			dao.countMasters() to dao.countLinkedManga()
		}.onFailure { err ->
			Log.w(TAG, "getTelemetryCounts failed cleanly", err)
		}.getOrDefault(0 to 0)
	}

	/**
	 * Normalizes and matches the user's library titles + local tracker mappings in pure Kotlin
	 * memory (`TitleNormalizer.normalize` exact slug + token Jaccard similarity `>= 0.88f`),
	 * persisting canonical records and `bridge_source_manga` links strictly via standard `@Dao` calls.
	 */
	suspend fun matchLibraryTitlesInMemory(): CrosswalkSyncResult = syncMutex.withLock {
		withContext(Dispatchers.IO) {
			runCatchingCancellable {
				val db = databaseProvider.get()
				matchLibraryTitlesInMemoryLocked(db).first
			}.onFailure { err ->
				Log.w(TAG, "matchLibraryTitlesInMemory failed cleanly", err)
			}.getOrDefault(CrosswalkSyncResult())
		}
	}

	suspend fun syncAndNormalizeLibrary(fetchRemoteMetadata: Boolean = true): CrosswalkSyncSummary =
		syncMutex.withLock {
			withContext(Dispatchers.IO) {
				runCatchingCancellable {
					val db = databaseProvider.get()
					val crosswalkDao = db.getCrosswalkDao()
					val (syncResult, trackerSeeded) = matchLibraryTitlesInMemoryLocked(db)
					var remoteEnriched = 0
					if (fetchRemoteMetadata && syncResult.linkedLibraryManga > 0) {
						val libraryMasters = runCatching { crosswalkDao.findLibraryMasters() }
							.getOrDefault(emptyList())
						remoteEnriched += enrichFromAnilistBatch(crosswalkDao, libraryMasters)
						remoteEnriched += enrichFromMangaDexBatch(crosswalkDao, libraryMasters)
					}
					CrosswalkSyncSummary(
						masterCount = runCatching { crosswalkDao.countMasters() }.getOrDefault(syncResult.totalIndexedSeries),
						bridgeCount = runCatching { crosswalkDao.countBridges() }.getOrDefault(syncResult.linkedLibraryManga),
						trackerSeededCount = trackerSeeded,
						remoteEnrichedCount = remoteEnriched,
					)
				}.onFailure { err ->
					Log.w(TAG, "syncAndNormalizeLibrary failed cleanly", err)
				}.getOrDefault(CrosswalkSyncSummary())
			}
		}

	/**
	 * Links both the winning [keep] manga (`isPrimary = true`) and [discard] (`isPrimary = false`,
	 * [isOrphaned] when source is broken/removed) under the same `master_work_id` in
	 * `bridge_source_manga` strictly via `@Dao` queries inside `runCatching`.
	 */
	suspend fun retainMergedSource(
		keep: Manga,
		discard: Manga,
		isOrphaned: Boolean = false,
	) = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val db = databaseProvider.get()
			val crosswalkDao = db.getCrosswalkDao()
			val existingKeepBridge = crosswalkDao.findBridgeByMangaId(keep.id)
			val existingDiscardBridge = crosswalkDao.findBridgeByMangaId(discard.id)
			val slug = TitleNormalizer.normalize(keep.title).ifBlank {
				TitleNormalizer.normalize(discard.title).ifBlank { "manga_${keep.id}" }
			}
			val masterId = existingKeepBridge?.masterWorkId
				?: existingDiscardBridge?.masterWorkId
				?: crosswalkDao.findBySlug(slug)?.masterWorkId
				?: safeUpsertMaster(
					db,
					crosswalkDao,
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
			if (masterId <= 0L) return@runCatchingCancellable

			if (existingDiscardBridge != null && existingDiscardBridge.masterWorkId != masterId) {
				val survivingMaster = crosswalkDao.findByMasterId(masterId)
				val discardMaster = crosswalkDao.findByMasterId(existingDiscardBridge.masterWorkId)
				if (survivingMaster != null && discardMaster != null) {
					val combinedAliases = TitleNormalizer.toSearchableAliases(
						listOfNotNull(
							survivingMaster.titleCanonical,
							survivingMaster.titleEnglish,
							survivingMaster.titleRomaji,
							survivingMaster.titleNative,
							discardMaster.titleCanonical,
							discardMaster.titleEnglish,
							discardMaster.titleRomaji,
							discardMaster.titleNative,
						),
					)
					val mergedAliases = listOf(
						survivingMaster.normalizedAliasesFts,
						discardMaster.normalizedAliasesFts,
						combinedAliases,
					).filter { it.isNotBlank() }.joinToString(" ").split(' ').filter { it.isNotBlank() }.distinct().joinToString(" ")
					safeUpsertMaster(
						db,
						crosswalkDao,
						survivingMaster.copy(
							anilistId = survivingMaster.anilistId ?: discardMaster.anilistId,
							malId = survivingMaster.malId ?: discardMaster.malId,
							mangaUpdatesId = survivingMaster.mangaUpdatesId ?: discardMaster.mangaUpdatesId,
							kitsuId = survivingMaster.kitsuId ?: discardMaster.kitsuId,
							mangadexUuid = survivingMaster.mangadexUuid ?: discardMaster.mangadexUuid,
							titleEnglish = survivingMaster.titleEnglish ?: discardMaster.titleEnglish,
							titleRomaji = survivingMaster.titleRomaji ?: discardMaster.titleRomaji,
							titleNative = survivingMaster.titleNative ?: discardMaster.titleNative,
							normalizedAliasesFts = mergedAliases,
							updatedAt = System.currentTimeMillis(),
						),
					)
				}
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
		}.onFailure { err ->
			Log.w(TAG, "retainMergedSource failed cleanly", err)
		}
		Unit
	}

	/**
	 * Resolves canonical/English/Romaji/Native aliases from the local Crosswalk tables using safe
	 * slug + in-memory fallbacks so corrupted FTS state can never throw.
	 */
	suspend fun expandSearchAliases(query: String, maxAliases: Int = 3): List<String> =
		withContext(Dispatchers.IO) {
			runCatchingCancellable {
				val trimmed = query.trim()
				if (trimmed.length < 2) return@runCatchingCancellable emptyList()
				val crosswalkDao = databaseProvider.get().getCrosswalkDao()
				val matched = LinkedHashMap<Long, MasterCrosswalkEntity>()

				val cleanSlug = TitleNormalizer.normalize(trimmed)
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

				if (matched.isEmpty()) return@runCatchingCancellable emptyList()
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
							if (aliases.size >= maxAliases) return@runCatchingCancellable aliases
						}
					}
				}
				aliases
			}.onFailure { err ->
				Log.w(TAG, "expandSearchAliases failed cleanly", err)
			}.getOrDefault(emptyList())
		}

	fun observeAltTitlesForManga(mangaId: Long): Flow<List<MangaAltTitleEntity>> =
		databaseProvider.get().getCrosswalkDao().observeAltTitlesForManga(mangaId)
			.catch { err ->
				Log.w(TAG, "observeAltTitlesForManga failed cleanly", err)
				emit(emptyList())
			}

	fun observeStoredAltTitleCount(): Flow<Int> =
		databaseProvider.get().getCrosswalkDao().observeAllAltTitleCount()
			.catch { err ->
				Log.w(TAG, "observeStoredAltTitleCount failed cleanly", err)
				emit(0)
			}

	fun observeLibrarySearchAliasMap(): Flow<Map<Long, List<String>>> {
		val dao = databaseProvider.get().getCrosswalkDao()
		return combine(
			dao.observeAllAltTitlePairs().catch { emit(emptyList()) },
			dao.observeBridgeMasterAliases().catch { emit(emptyList()) },
		) { altPairs, bridgeRows ->
			val map = HashMap<Long, LinkedHashSet<String>>()
			for (pair in altPairs) {
				val trimmed = pair.title.trim()
				if (trimmed.isNotEmpty()) {
					map.getOrPut(pair.mangaId) { LinkedHashSet() }.add(trimmed)
				}
			}
			for (row in bridgeRows) {
				val bucket = map.getOrPut(row.mangaId) { LinkedHashSet() }
				row.titleCanonical.trim().takeIf(String::isNotEmpty)?.let(bucket::add)
				row.titleEnglish?.trim()?.takeIf(String::isNotEmpty)?.let(bucket::add)
				row.titleRomaji?.trim()?.takeIf(String::isNotEmpty)?.let(bucket::add)
				row.titleNative?.trim()?.takeIf(String::isNotEmpty)?.let(bucket::add)
			}
			map.mapValues { (_, set) -> set.toList() }
		}.catch { err ->
			Log.w(TAG, "observeLibrarySearchAliasMap failed cleanly", err)
			emit(emptyMap())
		}.flowOn(Dispatchers.IO)
	}

	/**
	 * Resolves smart cross-language search fallback queries and display chips by combining local
	 * Crosswalk masters, offline `title_alias_cache`, and (when missing & enabled) parallel
	 * AniList + MangaDex lookups bounded by a strict timeout.
	 */
	suspend fun resolveSmartSearchAliases(
		query: String,
		allowRemote: Boolean = settings.isSmartSearchAliasesEnabled,
	): SmartSearchAliasPlan = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val trimmed = query.trim()
			if (trimmed.length < 2) return@runCatchingCancellable SmartSearchAliasPlan()
			val db = databaseProvider.get()
			val crosswalkDao = db.getCrosswalkDao()

			val localAliases = expandSearchAliases(trimmed, maxAliases = 6)
			val querySlug = TitleNormalizer.toCleanSlug(trimmed)
			var cachedCandidate = loadCachedCandidate(crosswalkDao, trimmed, querySlug)

			val hasCrossLangLatin = cachedCandidate != null &&
				!cachedCandidate.titleEnglish.isNullOrBlank() &&
				!cachedCandidate.titleRomaji.isNullOrBlank()

			if (!hasCrossLangLatin && allowRemote) {
				val remote = fetchAndCacheRemoteTitles(
					query = trimmed,
					preferEditionMatch = false,
					timeoutMs = SEARCH_REMOTE_TIMEOUT_MS,
				)
				if (remote != null) {
					cachedCandidate = SmartAliasHelper.mergeCandidates(listOfNotNull(cachedCandidate, remote))
				}
			}

			SmartAliasHelper.buildSearchAliasPlan(
				query = trimmed,
				localAliases = localAliases,
				remoteCandidate = cachedCandidate,
				maxAutoFallbacks = 2,
				maxChips = 5,
			)
		}.onFailure { err ->
			Log.w(TAG, "resolveSmartSearchAliases failed cleanly", err)
		}.getOrDefault(SmartSearchAliasPlan())
	}

	/**
	 * Captures source-provided, pre-resolved search, cached, and (optionally) live AniList/MangaDex
	 * alternative titles for [manga], saving them to `manga_alt_titles`, merging into
	 * `manga.alt_title`, and updating `dim_master_crosswalk` / `bridge_source_manga`.
	 */
	suspend fun captureAliasesForManga(
		manga: Manga,
		preResolvedAliases: Collection<String> = emptyList(),
		allowRemote: Boolean = settings.isAutoCaptureAliasesOnAddEnabled,
		forceRemote: Boolean = false,
	): Int = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val db = databaseProvider.get()
			val crosswalkDao = db.getCrosswalkDao()
			val mangaDao = db.getMangaDao()

			val existingRow = mangaDao.find(manga.id)?.manga ?: return@runCatchingCancellable 0
			val existingBridge = crosswalkDao.findBridgeByMangaId(manga.id)
			val existingMaster = existingBridge?.let { crosswalkDao.findByMasterId(it.masterWorkId) }
				?: TitleNormalizer.toCleanSlug(manga.title).takeIf(String::isNotEmpty)?.let { crosswalkDao.findBySlug(it) }

			val existingAltRows = crosswalkDao.findAltTitlesForManga(manga.id)
			val sourceTitlePool = LinkedHashSet<String>().apply {
				manga.altTitles.map(String::trim).filter(String::isNotEmpty).forEach(::add)
				TitleNormalizer.extractAltTitles(existingRow.altTitles).forEach(::add)
			}

			val crosswalkTitlePool = LinkedHashSet<String>().apply {
				preResolvedAliases.map(String::trim).filter(String::isNotEmpty).forEach(::add)
				existingMaster?.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
				existingMaster?.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
				existingMaster?.titleNative?.takeIf(String::isNotBlank)?.let(::add)
			}

			val titleSlug = TitleNormalizer.toCleanSlug(manga.title)
			var candidate = loadCachedCandidate(crosswalkDao, manga.title, titleSlug)
			if (candidate == null) {
				for (alt in sourceTitlePool) {
					val altSlug = TitleNormalizer.toCleanSlug(alt)
					candidate = loadCachedCandidate(crosswalkDao, alt, altSlug)
					if (candidate != null) break
				}
			}

			val latinSlugCount = buildSet {
				(listOf(manga.title) + sourceTitlePool + crosswalkTitlePool +
					listOfNotNull(candidate?.titleEnglish, candidate?.titleRomaji)).forEach { raw ->
					if (!SmartAliasHelper.containsCjk(raw)) {
						TitleNormalizer.toCleanSlug(raw).takeIf(String::isNotEmpty)?.let(::add)
					}
				}
			}.size

			val needsRemote = forceRemote || (allowRemote && latinSlugCount < 2)
			if (needsRemote) {
				val remote = fetchAndCacheRemoteTitles(
					query = manga.title,
					preferEditionMatch = true,
					timeoutMs = CAPTURE_REMOTE_TIMEOUT_MS,
				)
				if (remote != null) {
					candidate = SmartAliasHelper.mergeCandidates(listOfNotNull(candidate, remote))
				}
			}

			candidate?.let { cand ->
				cand.titleEnglish?.takeIf(String::isNotBlank)?.let(crosswalkTitlePool::add)
				cand.titleRomaji?.takeIf(String::isNotBlank)?.let(crosswalkTitlePool::add)
				cand.titleNative?.takeIf(String::isNotBlank)?.let(crosswalkTitlePool::add)
				cand.synonyms.take(MAX_SYNONYMS_PER_MANGA).filter(String::isNotBlank).forEach(crosswalkTitlePool::add)
			}

			persistCapturedAliases(
				db = db,
				mangaId = manga.id,
				mangaTitle = existingRow.title,
				sourceName = existingRow.source,
				sourceUrl = existingRow.url,
				existingAltRowString = existingRow.altTitles,
				existingAltRows = existingAltRows,
				existingMaster = existingMaster,
				sourceAliases = sourceTitlePool,
				crosswalkAliases = crosswalkTitlePool,
				candidate = candidate,
			)
		}.onFailure { err ->
			Log.w(TAG, "captureAliasesForManga failed cleanly for mangaId=${manga.id}", err)
		}.getOrDefault(0)
	}

	/**
	 * Backfills missing English/Romaji/Japanese aliases for existing Library titles via local cache,
	 * tracker batch endpoints, and polite rate-limited AniList + MangaDex title lookups.
	 */
	suspend fun enrichLibraryAliases(
		onProgress: ((done: Int, total: Int, enrichedCount: Int) -> Unit)? = null,
	): LibraryAliasEnrichSummary = syncMutex.withLock {
		withContext(Dispatchers.IO) {
			runCatchingCancellable {
				val db = databaseProvider.get()
				val crosswalkDao = db.getCrosswalkDao()
				val mangaDao = db.getMangaDao()

				// Ensure every library title is clustered and bridged locally first.
				matchLibraryTitlesInMemoryLocked(db)

				val libraryMasters = runCatching { crosswalkDao.findLibraryMasters() }.getOrDefault(emptyList())
				if (libraryMasters.isNotEmpty()) {
					enrichFromAnilistBatch(crosswalkDao, libraryMasters)
					enrichFromMangaDexBatch(crosswalkDao, libraryMasters)
				}

				val seeds = runCatching { db.getFavouritesDao().findDuplicateSeeds() }.getOrDefault(emptyList())
				if (seeds.isEmpty()) {
					return@runCatchingCancellable LibraryAliasEnrichSummary()
				}

				var enrichedManga = 0
				var aliasesAdded = 0
				val total = seeds.size
				for ((index, seed) in seeds.withIndex()) {
					runCatchingCancellable {
						val bridge = crosswalkDao.findBridgeByMangaId(seed.mangaId)
						val master = bridge?.let { crosswalkDao.findByMasterId(it.masterWorkId) }
						val existingAltRows = crosswalkDao.findAltTitlesForManga(seed.mangaId)
						val sourceAliases = TitleNormalizer.extractAltTitles(seed.altTitle).toCollection(LinkedHashSet())
						val crosswalkAliases = LinkedHashSet<String>().apply {
							master?.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
							master?.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
							master?.titleNative?.takeIf(String::isNotBlank)?.let(::add)
						}

						val currentLatinSlugs = buildSet {
							(listOf(seed.title) + sourceAliases + crosswalkAliases + existingAltRows.map { it.title }).forEach { raw ->
								if (!SmartAliasHelper.containsCjk(raw)) {
									TitleNormalizer.toCleanSlug(raw).takeIf(String::isNotEmpty)?.let(::add)
								}
							}
						}

						val missingPrimary = master == null ||
							master.titleEnglish.isNullOrBlank() ||
							master.titleRomaji.isNullOrBlank() ||
							currentLatinSlugs.size < 2

						var candidate: RemoteTitleCandidate? = null
						var hitNetwork = false
						if (missingPrimary) {
							val slug = TitleNormalizer.toCleanSlug(seed.title)
							candidate = loadCachedCandidate(crosswalkDao, seed.title, slug)
							if (candidate == null || candidate.titleEnglish.isNullOrBlank() || candidate.titleRomaji.isNullOrBlank()) {
								hitNetwork = true
								val remote = fetchAndCacheRemoteTitles(
									query = seed.title,
									preferEditionMatch = true,
									timeoutMs = CAPTURE_REMOTE_TIMEOUT_MS,
								)
								if (remote != null) {
									candidate = SmartAliasHelper.mergeCandidates(listOfNotNull(candidate, remote))
								}
							}
						}

						candidate?.let { cand ->
							cand.titleEnglish?.takeIf(String::isNotBlank)?.let(crosswalkAliases::add)
							cand.titleRomaji?.takeIf(String::isNotBlank)?.let(crosswalkAliases::add)
							cand.titleNative?.takeIf(String::isNotBlank)?.let(crosswalkAliases::add)
							cand.synonyms.take(MAX_SYNONYMS_PER_MANGA).filter(String::isNotBlank).forEach(crosswalkAliases::add)
						}

						if (sourceAliases.isNotEmpty() || crosswalkAliases.isNotEmpty() || candidate != null) {
							val existingRow = mangaDao.find(seed.mangaId)?.manga
							if (existingRow != null) {
								val added = persistCapturedAliases(
									db = db,
									mangaId = seed.mangaId,
									mangaTitle = existingRow.title,
									sourceName = existingRow.source,
									sourceUrl = existingRow.url,
									existingAltRowString = existingRow.altTitles,
									existingAltRows = existingAltRows,
									existingMaster = master,
									sourceAliases = sourceAliases,
									crosswalkAliases = crosswalkAliases,
									candidate = candidate,
								)
								if (added > 0) {
									enrichedManga++
									aliasesAdded += added
								}
							}
						}

						if (hitNetwork && index < total - 1) {
							delay(ENRICH_DELAY_MS)
						}
					}.onFailure { err ->
						Log.w(TAG, "enrichLibraryAliases skipped mangaId=${seed.mangaId}", err)
					}
					onProgress?.invoke(index + 1, total, enrichedManga)
				}

				LibraryAliasEnrichSummary(
					totalProcessed = total,
					enrichedMangaCount = enrichedManga,
					aliasesAddedCount = aliasesAdded,
				)
			}.onFailure { err ->
				Log.w(TAG, "enrichLibraryAliases failed cleanly", err)
			}.getOrDefault(LibraryAliasEnrichSummary())
		}
	}

	suspend fun addCustomAltTitle(mangaId: Long, rawAlias: String): Boolean = withContext(Dispatchers.IO) {
		val trimmed = rawAlias.trim()
		if (trimmed.isEmpty() || mangaId == 0L) return@withContext false
		val key = SmartAliasHelper.aliasStorageKey(trimmed)
		if (key.isEmpty()) return@withContext false
		runCatchingCancellable {
			val db = databaseProvider.get()
			val mangaDao = db.getMangaDao()
			val crosswalkDao = db.getCrosswalkDao()
			val mangaRow = mangaDao.find(mangaId)?.manga ?: return@runCatchingCancellable false
			crosswalkDao.upsertAltTitles(
				listOf(
					MangaAltTitleEntity(
						mangaId = mangaId,
						normalizedSlug = key,
						title = trimmed,
						language = SmartAliasHelper.detectLanguageHint(trimmed),
						origin = MangaAltTitleEntity.ORIGIN_USER,
						createdAt = System.currentTimeMillis(),
					),
				),
			)
			val mergedAlt = SmartAliasHelper.mergeAltTitleStrings(mangaRow.altTitles, trimmed)
			mangaDao.updateAltTitles(mangaId, mergedAlt)
			val bridge = crosswalkDao.findBridgeByMangaId(mangaId)
			val master = bridge?.let { crosswalkDao.findByMasterId(it.masterWorkId) }
			if (master != null) {
				val updatedFts = TitleNormalizer.toSearchableAliases(
					listOfNotNull(
						master.titleCanonical,
						master.titleEnglish,
						master.titleRomaji,
						master.titleNative,
						master.normalizedAliasesFts.takeIf(String::isNotBlank),
						trimmed,
					),
				)
				safeUpsertMaster(
					db = db,
					dao = crosswalkDao,
					entity = master.copy(
						normalizedAliasesFts = updatedFts,
						updatedAt = System.currentTimeMillis(),
					),
				)
			}
			true
		}.onFailure { err ->
			Log.w(TAG, "addCustomAltTitle failed cleanly for mangaId=$mangaId", err)
		}.getOrDefault(false)
	}

	suspend fun removeAltTitle(mangaId: Long, normalizedSlug: String): Boolean = withContext(Dispatchers.IO) {
		if (mangaId == 0L || normalizedSlug.isBlank()) return@withContext false
		runCatchingCancellable {
			val db = databaseProvider.get()
			val mangaDao = db.getMangaDao()
			val crosswalkDao = db.getCrosswalkDao()
			val existingRow = mangaDao.find(mangaId)?.manga
			val toRemove = crosswalkDao.findAltTitlesForManga(mangaId).firstOrNull { it.normalizedSlug == normalizedSlug }
			crosswalkDao.deleteAltTitle(mangaId, normalizedSlug)
			val remaining = crosswalkDao.findAltTitlesForManga(mangaId)
			val filteredExisting = existingRow?.altTitles
				?.split('\n')
				?.map(String::trim)
				?.filter { raw ->
					raw.isNotEmpty() &&
						SmartAliasHelper.aliasStorageKey(raw) != normalizedSlug &&
						(toRemove == null || !raw.equals(toRemove.title, ignoreCase = true))
				}
				.orEmpty()
			val rebuilt = SmartAliasHelper.mergeAltTitleStrings(
				filteredExisting.joinToString("\n").takeIf(String::isNotEmpty),
				remaining.joinToString("\n") { it.title }.takeIf(String::isNotEmpty),
			)
			mangaDao.updateAltTitles(mangaId, rebuilt)
			true
		}.onFailure { err ->
			Log.w(TAG, "removeAltTitle failed cleanly for mangaId=$mangaId", err)
		}.getOrDefault(false)
	}

	private fun rebuildFtsSafely(db: MangaDatabase) {
		runCatching {
			db.openHelper.writableDatabase.execSQL(
				"INSERT INTO dim_master_crosswalk_fts(dim_master_crosswalk_fts) VALUES('rebuild')",
			)
		}.onFailure { err ->
			Log.w(TAG, "FTS rebuild failed cleanly", err)
		}
	}

	private suspend fun matchLibraryTitlesInMemoryLocked(
		db: MangaDatabase,
	): Pair<CrosswalkSyncResult, Int> {
		val crosswalkDao = db.getCrosswalkDao()

		val seeds = runCatchingCancellable {
			db.getFavouritesDao().findDuplicateSeeds()
		}.getOrDefault(emptyList())
		if (seeds.isEmpty()) {
			runCatching {
				crosswalkDao.deleteOrphanedMasterRows()
			}
			return CrosswalkSyncResult(
				totalIndexedSeries = runCatching { crosswalkDao.countMasters() }.getOrDefault(0),
				linkedLibraryManga = runCatching { crosswalkDao.countLinkedManga() }.getOrDefault(0),
				newlyLinkedCount = 0,
				totalLibraryCount = 0,
				crossSourceGroups = runCatching { crosswalkDao.countCrossSourceGroups() }.getOrDefault(0),
			) to 0
		}

		val scrobbleByManga = loadScrobbleMap(db)
		val seedByMangaId = seeds.associateBy { it.mangaId }
		val clusterCandidates = seeds.map { seed ->
			val linked = scrobbleByManga[seed.mangaId].orEmpty()
			val trackerKeys = buildSet {
				linked[ScrobblerService.ANILIST]?.let { add("al:$it") }
				linked[ScrobblerService.MAL]?.let { add("mal:$it") }
				linked[ScrobblerService.KITSU]?.let { add("kt:$it") }
				extractMangaDexUuid(seed.source, seed.url)?.let { add("md:${it.lowercase()}") }
			}
			TitleNormalizer.LibraryClusterCandidate(
				mangaId = seed.mangaId,
				title = seed.title,
				altTitles = TitleNormalizer.extractAltTitles(seed.altTitle),
				trackerIds = trackerKeys,
			)
		}
		val clusterSummary = TitleNormalizer.clusterLibraryTitles(clusterCandidates)

		val existingMasters = runCatching { crosswalkDao.findAllMasters(limit = 50_000) }.getOrDefault(emptyList())
		val existingBridgesByManga = runCatching { crosswalkDao.findAllBridges() }
			.getOrDefault(emptyList())
			.associateBy { it.mangaId }

		// Build pure-Kotlin in-memory lookup tables for O(1) ID/slug match & Jaccard scan
		val byAnilist = HashMap<Long, MasterCrosswalkEntity>(existingMasters.size)
		val byMal = HashMap<Long, MasterCrosswalkEntity>(existingMasters.size)
		val byKitsu = HashMap<Long, MasterCrosswalkEntity>(existingMasters.size)
		val byMdUuid = HashMap<String, MasterCrosswalkEntity>(existingMasters.size)
		val bySlug = HashMap<String, MasterCrosswalkEntity>(existingMasters.size * 2)
		val indexedById = LinkedHashMap<Long, IndexedMaster>(existingMasters.size)

		fun indexMaster(entity: MasterCrosswalkEntity) {
			entity.anilistId?.let { byAnilist[it] = entity }
			entity.malId?.let { byMal[it] = entity }
			entity.kitsuId?.let { byKitsu[it] = entity }
			entity.mangadexUuid?.takeIf(String::isNotBlank)?.let { byMdUuid[it.lowercase()] = entity }
			if (entity.titleSlug.isNotBlank()) {
				bySlug[entity.titleSlug] = entity
			}
			val tokenSets = ArrayList<Pair<Set<String>, List<String>>>(4)
			listOfNotNull(
				entity.titleCanonical,
				entity.titleEnglish,
				entity.titleRomaji,
				entity.titleNative,
			).forEach { title ->
				val s = TitleNormalizer.normalize(title)
				if (s.isNotEmpty()) {
					bySlug.putIfAbsent(s, entity)
				}
				val tokens = TitleNormalizer.toNormalizedTokens(title)
				if (tokens.size >= 2) {
					tokenSets += tokens to tokens.filter { tok -> tok.any(Char::isDigit) }
				}
			}
			indexedById[entity.masterWorkId] = IndexedMaster(entity = entity, tokenSets = tokenSets)
		}

		existingMasters.forEach(::indexMaster)

		var trackerSeeded = 0
		var newlyLinked = 0
		val nowMs = System.currentTimeMillis()

		db.withTransaction {
			for (cluster in clusterSummary.clusters) {
				runCatchingCancellable {
					val clusterSeeds = cluster.members.mapNotNull { seedByMangaId[it.mangaId] }
					if (clusterSeeds.isEmpty()) return@runCatchingCancellable
					var alId: Long? = null
					var malId: Long? = null
					var ktId: Long? = null
					var mdUuid: String? = null
					val clusterTokenSets = ArrayList<Pair<Set<String>, List<String>>>(4)

					for (seed in clusterSeeds) {
						val linkedIds = scrobbleByManga[seed.mangaId].orEmpty()
						if (linkedIds.isNotEmpty()) trackerSeeded++
						if (alId == null) alId = linkedIds[ScrobblerService.ANILIST]
						if (malId == null) malId = linkedIds[ScrobblerService.MAL]
						if (ktId == null) ktId = linkedIds[ScrobblerService.KITSU]
						if (mdUuid == null) mdUuid = extractMangaDexUuid(seed.source, seed.url)
						TitleNormalizer.toNormalizedTokens(seed.title).takeIf { it.size >= 2 }?.let { toks ->
							clusterTokenSets += toks to toks.filter { tok -> tok.any(Char::isDigit) }
						}
						TitleNormalizer.extractAltTitles(seed.altTitle).forEach { alt ->
							TitleNormalizer.toNormalizedTokens(alt).takeIf { it.size >= 2 }?.let { toks ->
								clusterTokenSets += toks to toks.filter { tok -> tok.any(Char::isDigit) }
							}
						}
					}

					val matched = clusterSeeds.firstNotNullOfOrNull { s ->
						existingBridgesByManga[s.mangaId]?.masterWorkId?.let { mid ->
							indexedById[mid]?.entity
						}
					} ?: findMasterInMemory(
						alId = alId,
						malId = malId,
						ktId = ktId,
						mdUuid = mdUuid,
						primarySlug = cluster.canonicalSlug,
						altSlugs = cluster.mergedSlugs.toList(),
						seedTokenSets = clusterTokenSets,
						byAnilist = byAnilist,
						byMal = byMal,
						byKitsu = byKitsu,
						byMdUuid = byMdUuid,
						bySlug = bySlug,
						indexedMasters = indexedById.values,
					)

				val aliasPool = LinkedHashSet<String>().apply {
					clusterSeeds.forEach { s ->
						addAll(buildSeedAliasPool(s, matched))
					}
				}.toList()
				val computedAliases = TitleNormalizer.toSearchableAliases(aliasPool)

				val assignedMasterId: Long
				if (matched != null) {
					val nextAl = matched.anilistId ?: alId
					val nextMal = matched.malId ?: malId
					val nextKt = matched.kitsuId ?: ktId
					val nextMd = matched.mangadexUuid ?: mdUuid
					val nextAliases = computedAliases.ifBlank { matched.normalizedAliasesFts }
					val changed = nextAl != matched.anilistId ||
						nextMal != matched.malId ||
						nextKt != matched.kitsuId ||
						nextMd != matched.mangadexUuid ||
						nextAliases != matched.normalizedAliasesFts

					if (changed) {
						val updated = matched.copy(
							anilistId = nextAl,
							malId = nextMal,
							kitsuId = nextKt,
							mangadexUuid = nextMd,
							normalizedAliasesFts = nextAliases,
							updatedAt = nowMs,
						)
						assignedMasterId = safeUpsertMaster(db, crosswalkDao, updated)
						if (assignedMasterId > 0L) {
							indexMaster(updated.copy(masterWorkId = assignedMasterId))
						}
					} else {
						assignedMasterId = matched.masterWorkId
					}
				} else {
					val existingBySlug = runCatching { crosswalkDao.findBySlug(cluster.canonicalSlug) }.getOrNull()
					val created = (existingBySlug ?: MasterCrosswalkEntity(
						anilistId = alId,
						malId = malId,
						kitsuId = ktId,
						mangadexUuid = mdUuid,
						titleCanonical = cluster.canonicalTitle,
						titleSlug = cluster.canonicalSlug,
						normalizedAliasesFts = computedAliases,
						updatedAt = nowMs,
					)).copy(
						anilistId = existingBySlug?.anilistId ?: alId,
						malId = existingBySlug?.malId ?: malId,
						kitsuId = existingBySlug?.kitsuId ?: ktId,
						mangadexUuid = existingBySlug?.mangadexUuid ?: mdUuid,
						normalizedAliasesFts = computedAliases.ifBlank { existingBySlug?.normalizedAliasesFts.orEmpty() },
						updatedAt = nowMs,
					)
					assignedMasterId = safeUpsertMaster(db, crosswalkDao, created)
					if (assignedMasterId > 0L) {
						indexMaster(created.copy(masterWorkId = assignedMasterId))
					}
				}

				if (assignedMasterId > 0L) {
					for ((idx, seed) in clusterSeeds.withIndex()) {
						runCatchingCancellable {
							val existingBridge = existingBridgesByManga[seed.mangaId]
							if (existingBridge != null && existingBridge.masterWorkId != assignedMasterId) {
								runCatching {
									crosswalkDao.deleteOtherBridgesForManga(seed.mangaId, assignedMasterId)
								}
							}
							val targetIsPrimary = existingBridge?.takeIf { it.masterWorkId == assignedMasterId }?.isPrimary
								?: (idx == 0)
							val bridgeChanged = existingBridge == null ||
								existingBridge.masterWorkId != assignedMasterId ||
								existingBridge.title != seed.title ||
								existingBridge.isPrimary != targetIsPrimary
							if (bridgeChanged) {
								crosswalkDao.upsertBridge(
									BridgeSourceMangaEntity(
										masterWorkId = assignedMasterId,
										mangaId = seed.mangaId,
										sourceName = seed.source,
										sourceUrl = seed.url,
										title = seed.title,
										isPrimary = targetIsPrimary,
										isOrphaned = existingBridge?.isOrphaned ?: false,
									),
								)
							}
							if (existingBridge == null) {
								newlyLinked++
							}
						}.onFailure { err ->
							Log.w(TAG, "Bridge upsert skipped cleanly for mangaId=${seed.mangaId}", err)
						}
					}
				}
			}.onFailure { err ->
				Log.w(TAG, "Cluster upsert skipped cleanly for '${cluster.canonicalSlug}'", err)
			}
		}

		runCatching {
			crosswalkDao.deleteOrphanedMasterRows()
		}.onFailure { Log.w(TAG, "Post-prune orphaned masters failed cleanly", it) }
		} // end db.withTransaction

		return CrosswalkSyncResult(
			totalIndexedSeries = runCatching { crosswalkDao.countMasters() }.getOrDefault(0),
			linkedLibraryManga = runCatching { crosswalkDao.countLinkedManga() }.getOrDefault(0),
			newlyLinkedCount = newlyLinked,
			totalLibraryCount = seeds.size,
			crossSourceGroups = runCatching { crosswalkDao.countCrossSourceGroups() }.getOrDefault(0),
		) to trackerSeeded
	}

	private fun findMasterInMemory(
		alId: Long?,
		malId: Long?,
		ktId: Long?,
		mdUuid: String?,
		primarySlug: String,
		altSlugs: List<String>,
		seedTokenSets: List<Pair<Set<String>, List<String>>>,
		byAnilist: Map<Long, MasterCrosswalkEntity>,
		byMal: Map<Long, MasterCrosswalkEntity>,
		byKitsu: Map<Long, MasterCrosswalkEntity>,
		byMdUuid: Map<String, MasterCrosswalkEntity>,
		bySlug: Map<String, MasterCrosswalkEntity>,
		indexedMasters: Collection<IndexedMaster>,
	): MasterCrosswalkEntity? {
		if (alId != null) byAnilist[alId]?.let { return it }
		if (malId != null) byMal[malId]?.let { return it }
		if (ktId != null) byKitsu[ktId]?.let { return it }
		if (!mdUuid.isNullOrBlank()) byMdUuid[mdUuid.lowercase()]?.let { return it }
		if (primarySlug.isNotEmpty()) bySlug[primarySlug]?.let { return it }
		for (altSlug in altSlugs) {
			bySlug[altSlug]?.let { return it }
		}
		if (seedTokenSets.isEmpty()) return null

		var bestMatch: MasterCrosswalkEntity? = null
		var bestScore = JACCARD_MATCH_THRESHOLD
		for (candidate in indexedMasters) {
			for ((seedTokens, seedNums) in seedTokenSets) {
				for ((candTokens, candNums) in candidate.tokenSets) {
					if (seedNums != candNums) continue
					val sim = TitleNormalizer.jaccardSimilarity(seedTokens, candTokens)
					if (sim >= bestScore) {
						bestScore = sim
						bestMatch = candidate.entity
					}
				}
			}
		}
		return bestMatch
	}

	private suspend fun safeUpsertMaster(
		db: MangaDatabase,
		dao: CrosswalkDao,
		entity: MasterCrosswalkEntity,
	): Long {
		return runCatchingCancellable {
			dao.upsertMasterWithFts(entity)
		}.getOrElse { err ->
			Log.w(TAG, "FTS upsert failed for '${entity.titleSlug}'; attempting FTS rebuild & fallback", err)
			rebuildFtsSafely(db)
			runCatchingCancellable {
				dao.upsertMasterWithFts(entity)
			}.getOrElse {
				runCatchingCancellable {
					val assigned = dao.upsertMaster(entity)
					if (assigned > 0L) assigned else (dao.findBySlug(entity.titleSlug)?.masterWorkId ?: 0L)
				}.getOrDefault(0L)
			}
		}
	}

	private suspend fun loadScrobbleMap(db: MangaDatabase): Map<Long, Map<ScrobblerService, Long>> {
		val scrobbleKeys = runCatching { db.getScrobblingDao().findAllKeys() }.getOrDefault(emptyList())
		val scrobbleByManga = HashMap<Long, MutableMap<ScrobblerService, Long>>(scrobbleKeys.size)
		for (row in scrobbleKeys) {
			val service = ScrobblerService.entries.firstOrNull { it.id == row.scrobbler } ?: continue
			scrobbleByManga.getOrPut(row.mangaId) { HashMap(2) }[service] = row.targetId
		}
		return scrobbleByManga
	}

	private fun buildSeedAliasPool(
		seed: FavouritesDao.DuplicateMangaSeed,
		master: MasterCrosswalkEntity?,
	): List<String> = LinkedHashSet<String>().apply {
		if (seed.title.isNotBlank()) add(seed.title.trim())
		addAll(TitleNormalizer.extractAltTitles(seed.altTitle))
		if (master != null) {
			if (master.titleCanonical.isNotBlank()) add(master.titleCanonical)
			master.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
			master.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
			master.titleNative?.takeIf(String::isNotBlank)?.let(::add)
		}
	}.toList()

	private suspend fun enrichFromAnilistBatch(
		dao: CrosswalkDao,
		libraryMasters: List<MasterCrosswalkEntity>,
	): Int {
		val masters = libraryMasters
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
						target.normalizedAliasesFts.takeIf(String::isNotBlank),
					) + synonyms
					safeUpsertMaster(
						db = databaseProvider.get(),
						dao = dao,
						entity = target.copy(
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

	private suspend fun enrichFromMangaDexBatch(
		dao: CrosswalkDao,
		libraryMasters: List<MasterCrosswalkEntity>,
	): Int {
		val masters = libraryMasters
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
					val muId = normalizeMangaUpdatesId(links?.optString("mu"))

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
						target.normalizedAliasesFts.takeIf(String::isNotBlank),
					) + altTitlesList
					safeUpsertMaster(
						db = databaseProvider.get(),
						dao = dao,
						entity = target.copy(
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

	private suspend fun persistCapturedAliases(
		db: MangaDatabase,
		mangaId: Long,
		mangaTitle: String,
		sourceName: String,
		sourceUrl: String,
		existingAltRowString: String?,
		existingAltRows: List<MangaAltTitleEntity>,
		existingMaster: MasterCrosswalkEntity?,
		sourceAliases: Set<String>,
		crosswalkAliases: Set<String>,
		candidate: RemoteTitleCandidate?,
	): Int {
		val crosswalkDao = db.getCrosswalkDao()
		val mangaDao = db.getMangaDao()
		val existingBySlug = existingAltRows.associateBy { it.normalizedSlug }
		val titleKey = SmartAliasHelper.aliasStorageKey(mangaTitle)
		val titleLower = mangaTitle.trim().lowercase(Locale.ROOT)
		val now = System.currentTimeMillis()
		val toUpsert = LinkedHashMap<String, MangaAltTitleEntity>()
		var newCount = 0

		fun rank(origin: String): Int = when (origin) {
			MangaAltTitleEntity.ORIGIN_USER -> 3
			MangaAltTitleEntity.ORIGIN_CROSSWALK -> 2
			else -> 1
		}

		fun enqueue(rawTitle: String, origin: String) {
			val trimmed = rawTitle.trim()
			if (trimmed.isEmpty()) return
			if (trimmed.lowercase(Locale.ROOT) == titleLower) return
			val key = SmartAliasHelper.aliasStorageKey(trimmed)
			if (key.isEmpty() || key == titleKey) return
			val existing = existingBySlug[key]
			val queued = toUpsert[key]
			val winnerOrigin = listOfNotNull(existing?.origin, queued?.origin, origin)
				.maxByOrNull(::rank) ?: origin
			if (existing != null && rank(existing.origin) >= rank(origin) && existing.title == trimmed) {
				return
			}
			if (existing == null && queued == null) {
				newCount++
			}
			toUpsert[key] = MangaAltTitleEntity(
				mangaId = mangaId,
				normalizedSlug = key,
				title = existing?.takeIf { rank(it.origin) > rank(origin) }?.title ?: trimmed,
				language = SmartAliasHelper.detectLanguageHint(trimmed),
				origin = winnerOrigin,
				createdAt = existing?.createdAt ?: now,
			)
		}

		sourceAliases.forEach { enqueue(it, MangaAltTitleEntity.ORIGIN_SOURCE) }
		crosswalkAliases.forEach { enqueue(it, MangaAltTitleEntity.ORIGIN_CROSSWALK) }

		if (toUpsert.isNotEmpty()) {
			runCatchingCancellable {
				crosswalkDao.upsertAltTitles(toUpsert.values.toList())
			}.onFailure { err ->
				Log.w(TAG, "upsertAltTitles failed cleanly for mangaId=$mangaId", err)
			}
		}

		val allAliasTexts = (sourceAliases + crosswalkAliases + toUpsert.values.map { it.title }).distinct()
		val mergedAltString = SmartAliasHelper.mergeAltTitleStrings(
			existingAltRowString,
			allAliasTexts.joinToString("\n").takeIf(String::isNotEmpty),
		)
		if (mergedAltString != existingAltRowString) {
			runCatchingCancellable {
				mangaDao.updateAltTitles(mangaId, mergedAltString)
			}
		}

		// Update or create linked Crosswalk master + bridge so Library/History search sees aliases right away.
		if (candidate != null || allAliasTexts.isNotEmpty()) {
			val baseSlug = TitleNormalizer.toCleanSlug(mangaTitle).ifBlank { "manga_$mangaId" }
			val updatedFts = TitleNormalizer.toSearchableAliases(
				buildList {
					add(mangaTitle)
					existingMaster?.titleCanonical?.takeIf(String::isNotBlank)?.let(::add)
					existingMaster?.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
					existingMaster?.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
					existingMaster?.titleNative?.takeIf(String::isNotBlank)?.let(::add)
					existingMaster?.normalizedAliasesFts?.takeIf(String::isNotBlank)?.let(::add)
					candidate?.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
					candidate?.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
					candidate?.titleNative?.takeIf(String::isNotBlank)?.let(::add)
					addAll(allAliasTexts)
				},
			)
			val masterEntity = (existingMaster ?: MasterCrosswalkEntity(
				titleCanonical = mangaTitle,
				titleSlug = baseSlug,
			)).copy(
				anilistId = existingMaster?.anilistId ?: candidate?.anilistId,
				malId = existingMaster?.malId ?: candidate?.malId,
				mangadexUuid = existingMaster?.mangadexUuid ?: candidate?.mangadexUuid
					?: extractMangaDexUuid(sourceName, sourceUrl),
				titleEnglish = existingMaster?.titleEnglish?.takeIf(String::isNotBlank) ?: candidate?.titleEnglish,
				titleRomaji = existingMaster?.titleRomaji?.takeIf(String::isNotBlank) ?: candidate?.titleRomaji,
				titleNative = existingMaster?.titleNative?.takeIf(String::isNotBlank) ?: candidate?.titleNative,
				normalizedAliasesFts = updatedFts,
				updatedAt = now,
			)
			val masterId = safeUpsertMaster(db, crosswalkDao, masterEntity)
			if (masterId > 0L) {
				val existingBridge = crosswalkDao.findBridgeByMangaId(mangaId)
				if (existingBridge == null) {
					runCatchingCancellable {
						crosswalkDao.upsertBridge(
							BridgeSourceMangaEntity(
								masterWorkId = masterId,
								mangaId = mangaId,
								sourceName = sourceName,
								sourceUrl = sourceUrl,
								title = mangaTitle,
								isPrimary = true,
								isOrphaned = false,
							),
						)
					}
				}
			}
		}

		return newCount
	}

	private suspend fun loadCachedCandidate(
		dao: CrosswalkDao,
		query: String,
		querySlug: String,
	): RemoteTitleCandidate? {
		if (querySlug.isNotEmpty()) {
			val direct = runCatching { dao.findAliasCacheBySlug(querySlug) }.getOrNull()
			if (direct != null) {
				return direct.toRemoteCandidate()
			}
		}
		val cleanQuery = TitleNormalizer.toCleanQuery(query)
		if (cleanQuery.length < 4) return null
		val matches = runCatching { dao.searchAliasCacheLike("%$cleanQuery%", limit = 6) }
			.getOrDefault(emptyList())
		val best = matches
			.map { row ->
				val cand = row.toRemoteCandidate()
				cand to SmartAliasHelper.scoreCandidateMatch(query, cand, preferEditionMatch = false)
			}
			.filter { it.second >= SmartAliasHelper.MIN_CANDIDATE_MATCH_SCORE }
			.sortedByDescending { it.second }
			.take(2)
			.map { it.first }
		return SmartAliasHelper.mergeCandidates(best)
	}

	private fun TitleAliasCacheEntity.toRemoteCandidate(): RemoteTitleCandidate = RemoteTitleCandidate(
		titleEnglish = titleEnglish?.takeIf(String::isNotBlank),
		titleRomaji = titleRomaji?.takeIf(String::isNotBlank),
		titleNative = titleNative?.takeIf(String::isNotBlank),
		synonyms = aliasesJoined.split('\n').map(String::trim).filter(String::isNotEmpty),
		anilistId = anilistId,
		malId = malId,
		mangadexUuid = mangadexUuid,
	)

	private suspend fun fetchAndCacheRemoteTitles(
		query: String,
		preferEditionMatch: Boolean,
		timeoutMs: Long,
	): RemoteTitleCandidate? {
		val cleanQuery = TitleNormalizer.toCleanQuery(query).ifBlank { query.trim() }
		if (cleanQuery.length < 2) return null

		val allFound = withTimeoutOrNull(timeoutMs) {
			supervisorScope {
				val anilistDeferred = async {
					runCatchingCancellable { searchAnilistByTitle(cleanQuery) }.getOrDefault(emptyList())
				}
				val mangadexDeferred = async {
					runCatchingCancellable { searchMangaDexByTitle(cleanQuery) }.getOrDefault(emptyList())
				}
				anilistDeferred.await() + mangadexDeferred.await()
			}
		} ?: return null

		if (allFound.isEmpty()) return null

		val scored = allFound
			.map { cand -> cand to SmartAliasHelper.scoreCandidateMatch(query, cand, preferEditionMatch) }
			.filter { it.second >= SmartAliasHelper.MIN_CANDIDATE_MATCH_SCORE }
			.sortedByDescending { it.second }

		if (scored.isEmpty()) return null

		val primaryAnchor = scored.first().first
		val anchorSlug = listOfNotNull(primaryAnchor.titleEnglish, primaryAnchor.titleRomaji)
			.map { TitleNormalizer.toCleanSlug(it) }
			.firstOrNull { it.isNotEmpty() }

		val selected = if (preferEditionMatch) {
			// Best edition match first, then siblings sharing the same clean base slug for cross-language aliases.
			val siblings = if (anchorSlug != null) {
				scored.drop(1).map { it.first }.filter { cand ->
					listOfNotNull(cand.titleEnglish, cand.titleRomaji).any { TitleNormalizer.toCleanSlug(it) == anchorSlug }
				}.take(2)
			} else {
				emptyList()
			}
			listOf(primaryAnchor) + siblings
		} else {
			scored.take(3).map { it.first }.filter { cand ->
				if (anchorSlug == null) {
					true
				} else {
					val candSlugs = listOfNotNull(cand.titleEnglish, cand.titleRomaji)
						.map { TitleNormalizer.toCleanSlug(it) }
						.filter(String::isNotEmpty)
					candSlugs.isEmpty() || candSlugs.any { it == anchorSlug || it.contains(anchorSlug) || anchorSlug.contains(it) }
				}
			}
		}

		val merged = SmartAliasHelper.mergeCandidates(selected) ?: return null
		cacheRemoteCandidate(query, merged)
		return merged
	}

	private suspend fun cacheRemoteCandidate(query: String, candidate: RemoteTitleCandidate) {
		runCatchingCancellable {
			val dao = databaseProvider.get().getCrosswalkDao()
			val now = System.currentTimeMillis()
			val aliasesJoined = buildList {
				candidate.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
				candidate.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
				candidate.titleNative?.takeIf(String::isNotBlank)?.let(::add)
				addAll(candidate.synonyms)
			}.distinctBy { it.lowercase(Locale.ROOT) }.joinToString("\n")

			val keysToStore = LinkedHashSet<String>().apply {
				TitleNormalizer.toCleanSlug(query).takeIf(String::isNotEmpty)?.let(::add)
				candidate.titleEnglish?.let { TitleNormalizer.toCleanSlug(it).takeIf(String::isNotEmpty)?.let(::add) }
				candidate.titleRomaji?.let { TitleNormalizer.toCleanSlug(it).takeIf(String::isNotEmpty)?.let(::add) }
			}
			for (slug in keysToStore) {
				val existing = dao.findAliasCacheBySlug(slug)
				val entity = TitleAliasCacheEntity(
					cacheId = existing?.cacheId ?: 0L,
					querySlug = slug,
					titleEnglish = candidate.titleEnglish ?: existing?.titleEnglish,
					titleRomaji = candidate.titleRomaji ?: existing?.titleRomaji,
					titleNative = candidate.titleNative ?: existing?.titleNative,
					aliasesJoined = SmartAliasHelper.mergeAltTitleStrings(existing?.aliasesJoined, aliasesJoined).orEmpty(),
					anilistId = candidate.anilistId ?: existing?.anilistId,
					malId = candidate.malId ?: existing?.malId,
					mangadexUuid = candidate.mangadexUuid ?: existing?.mangadexUuid,
					updatedAt = now,
				)
				dao.upsertAliasCache(entity)
			}
			dao.pruneOldAliasCache(keepCount = 2000)
		}.onFailure { err ->
			Log.w(TAG, "cacheRemoteCandidate failed cleanly", err)
		}
	}

	private fun searchAnilistByTitle(searchQuery: String): List<RemoteTitleCandidate> {
		val query = """
			query (${'$'}search: String) {
				Page(page: 1, perPage: 6) {
					media(search: ${'$'}search, type: MANGA) {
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
			put("variables", JSONObject().put("search", searchQuery))
		}
		val request = Request.Builder()
			.url("https://graphql.anilist.co")
			.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
			.build()
		val bodyText = okHttpClientProvider.get().newCall(request).execute().use { resp ->
			if (resp.isSuccessful) resp.body.string() else null
		} ?: return emptyList()

		val results = ArrayList<RemoteTitleCandidate>()
		val media = JSONObject(bodyText)
			.optJSONObject("data")
			?.optJSONObject("Page")
			?.optJSONArray("media") ?: return emptyList()
		for (i in 0 until media.length()) {
			val item = media.optJSONObject(i) ?: continue
			val alId = item.optLong("id", -1L).takeIf { it > 0L }
			val malId = item.optLong("idMal", -1L).takeIf { it > 0L }
			val titleObj = item.optJSONObject("title")
			val romaji = titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
			val english = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
			val nativeTitle = titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
			val synArray = item.optJSONArray("synonyms")
			val synonyms = buildList {
				if (synArray != null) {
					for (j in 0 until synArray.length()) {
						synArray.optString(j)?.takeIf { it.isNotBlank() && it != "null" }?.let(::add)
					}
				}
			}
			results += RemoteTitleCandidate(
				titleEnglish = english,
				titleRomaji = romaji,
				titleNative = nativeTitle,
				synonyms = synonyms,
				anilistId = alId,
				malId = malId,
			)
		}
		return results
	}

	private fun searchMangaDexByTitle(searchQuery: String): List<RemoteTitleCandidate> {
		val encoded = URLEncoder.encode(searchQuery, "UTF-8")
		val ratings = buildString {
			append("&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica")
			if (!settings.isNsfwContentDisabled) {
				append("&contentRating[]=pornographic")
			}
		}
		val url = "https://api.mangadex.org/manga?title=$encoded&limit=6$ratings"
		val request = Request.Builder().url(url).get().build()
		val bodyText = okHttpClientProvider.get().newCall(request).execute().use { resp ->
			if (resp.isSuccessful) resp.body.string() else null
		} ?: return emptyList()

		val results = ArrayList<RemoteTitleCandidate>()
		val data = JSONObject(bodyText).optJSONArray("data") ?: return emptyList()
		for (i in 0 until data.length()) {
			val item = data.optJSONObject(i) ?: continue
			val uuid = item.optString("id").takeIf(String::isNotBlank)?.lowercase(Locale.ROOT)
			val attrs = item.optJSONObject("attributes") ?: continue
			val links = attrs.optJSONObject("links")
			val alId = links?.optString("al")?.toLongOrNull()
			val malId = links?.optString("mal")?.toLongOrNull()
			val mainTitleObj = attrs.optJSONObject("title")
			var enTitle = mainTitleObj?.optString("en")?.takeIf { it.isNotBlank() && it != "null" }
			var jaRoTitle = mainTitleObj?.optString("ja-ro")?.takeIf { it.isNotBlank() && it != "null" }
			var jaTitle = mainTitleObj?.optString("ja")?.takeIf { it.isNotBlank() && it != "null" }

			val altTitlesList = ArrayList<String>(8)
			val altArr = attrs.optJSONArray("altTitles")
			if (altArr != null) {
				for (j in 0 until altArr.length()) {
					val obj = altArr.optJSONObject(j) ?: continue
					val keys = obj.keys()
					while (keys.hasNext()) {
						val k = keys.next()
						val value = obj.optString(k).takeIf { it.isNotBlank() && it != "null" } ?: continue
						when (k) {
							"en" -> {
								if (enTitle == null) enTitle = value
								altTitlesList += value
							}
							"ja-ro" -> {
								if (jaRoTitle == null) jaRoTitle = value
								altTitlesList += value
							}
							"ja" -> {
								if (jaTitle == null) jaTitle = value
								altTitlesList += value
							}
							else -> {
								if (k.startsWith("en") || k.startsWith("ja") || k.startsWith("ko") || k.startsWith("zh")) {
									altTitlesList += value
								}
							}
						}
					}
				}
			}

			results += RemoteTitleCandidate(
				titleEnglish = enTitle,
				titleRomaji = jaRoTitle,
				titleNative = jaTitle,
				synonyms = altTitlesList,
				anilistId = alId,
				malId = malId,
				mangadexUuid = uuid,
			)
		}
		return results
	}

	private fun extractMangaDexUuid(sourceName: String, url: String): String? {
		if (!sourceName.contains("MANGADEX", ignoreCase = true) && !url.contains("mangadex", ignoreCase = true)) {
			return null
		}
		return UUID_REGEX.find(url)?.value?.lowercase()
	}

	private data class IndexedMaster(
		val entity: MasterCrosswalkEntity,
		val tokenSets: List<Pair<Set<String>, List<String>>>,
	)

	internal companion object {
		private const val TAG = "CrosswalkResolver"
		private const val BATCH_LIMIT = 50
		private const val MAX_SYNONYMS_PER_MANGA = 10
		private const val SEARCH_REMOTE_TIMEOUT_MS = 3_000L
		private const val CAPTURE_REMOTE_TIMEOUT_MS = 6_000L
		private const val ENRICH_DELAY_MS = 180L
		private const val JACCARD_MATCH_THRESHOLD = 0.88f
		private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
		private val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

		fun normalizeMangaUpdatesId(raw: String?): String? {
			val trimmed = raw?.trim().orEmpty()
			if (trimmed.isEmpty()) return null
			if (trimmed.all(Char::isDigit)) return trimmed
			return trimmed.toLongOrNull(36)?.takeIf { it > 0L }?.toString()
		}
	}
}
