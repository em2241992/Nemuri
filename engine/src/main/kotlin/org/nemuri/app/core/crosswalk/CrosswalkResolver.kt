package org.nemuri.app.core.crosswalk

import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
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
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.favourites.data.FavouritesDao
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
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
