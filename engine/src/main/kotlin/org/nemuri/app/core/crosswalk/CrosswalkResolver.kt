package org.nemuri.app.core.crosswalk

import android.content.Context
import android.net.Uri
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.favourites.data.FavouritesDao
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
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
)

/**
 * Self-owned Master ID & Title Crosswalk Resolver managing [MasterCrosswalkEntity] (`dim_master_crosswalk`),
 * FTS4 alias search (`dim_master_crosswalk_fts`), and multi-source retention (`bridge_source_manga`).
 *
 * Supports:
 * - Zero-transaction raw `ATTACH DATABASE` merging of pre-built SQLite / gzipped `.db.gz` Crosswalk snapshots
 * - Automated FTS4 rebuild + library-to-canonical linking (`linkAllLibraryMangaAgainstCrosswalk`)
 * - On-device resolution & enrichment via AniList GraphQL, MangaDex `/manga`, and MangaUpdates `/v1/series`
 */
@Singleton
class CrosswalkResolver @Inject constructor(
	@ApplicationContext private val context: Context,
	private val databaseProvider: Provider<MangaDatabase>,
	@BaseHttpClient private val okHttpClientProvider: Provider<OkHttpClient>,
) {

	private val syncMutex = Mutex()

	fun observeMasterCount(): Flow<Int> = databaseProvider.get().getCrosswalkDao().observeMasterCount()

	fun observeBridgeCount(): Flow<Int> = databaseProvider.get().getCrosswalkDao().observeBridgeCount()

	fun observeLinkedMangaCount(): Flow<Int> = databaseProvider.get().getCrosswalkDao().observeLinkedMangaCount()

	suspend fun syncAndNormalizeLibrary(fetchRemoteMetadata: Boolean = true): CrosswalkSyncSummary =
		syncMutex.withLock {
			withContext(Dispatchers.IO) {
				val db = databaseProvider.get()
				val crosswalkDao = db.getCrosswalkDao()
				val seeds = db.getFavouritesDao().findDuplicateSeeds()
				val scrobbleByManga = loadScrobbleMap(db)

				var trackerSeeded = 0
				for (seed in seeds) {
					val linkedIds = scrobbleByManga[seed.mangaId].orEmpty()
					if (linkedIds.isNotEmpty()) trackerSeeded++
					val anilistId = linkedIds[ScrobblerService.ANILIST]
					val malId = linkedIds[ScrobblerService.MAL]
					val kitsuId = linkedIds[ScrobblerService.KITSU]
					val mdUuid = extractMangaDexUuid(seed.source, seed.url)
					val slug = TitleNormalizer.toCleanSlug(seed.title).ifBlank { "manga_${seed.mangaId}" }

					val master = findMatchingMaster(crosswalkDao, slug, anilistId, malId, kitsuId, mdUuid, seed)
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
					val libraryMasters = crosswalkDao.findLibraryMasters()
					remoteEnriched += enrichFromAnilistBatch(crosswalkDao, libraryMasters)
					remoteEnriched += enrichFromMangaDexBatch(crosswalkDao, libraryMasters)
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
	 * Streams an imported Crosswalk SQLite `.db` or gzipped `.db.gz` stream into a temporary file,
	 * validates SQLite magic bytes, merges via raw [SupportSQLiteDatabase] `ATTACH DATABASE` + FTS4
	 * rebuild, deletes the temp file, and links all library manga against canonical works.
	 */
	suspend fun importSnapshotFromStream(inputStream: InputStream): CrosswalkSyncResult =
		withContext(Dispatchers.IO) {
			val tempDbFile = File.createTempFile("crosswalk_import_", ".db", context.cacheDir)
			try {
				unpackSnapshotStream(inputStream, tempDbFile)
				syncMutex.withLock {
					val db = databaseProvider.get()
					attachPrebuiltSnapshotToDb(db.openHelper.writableDatabase, tempDbFile)
					db.invalidationTracker.refreshVersionsAsync()
					linkLibraryLocked(db)
				}
			} finally {
				tempDbFile.delete()
			}
		}

	suspend fun importSnapshotFromUri(uri: Uri): CrosswalkSyncResult =
		withContext(Dispatchers.IO) {
			context.contentResolver.openInputStream(uri)?.use { stream ->
				importSnapshotFromStream(stream)
			} ?: throw IOException("Unable to open selected Crosswalk file")
		}

	/**
	 * Downloads a `.db` or `.db.gz` Crosswalk snapshot from [url] (handling GitHub Release 302
	 * CDN redirects cleanly without leaking source auth headers) and imports it into Room.
	 */
	suspend fun downloadAndImportSnapshot(url: String): CrosswalkSyncResult =
		withContext(Dispatchers.IO) {
			val trimmedUrl = url.trim()
			if (!trimmedUrl.startsWith("https://", ignoreCase = true) &&
				!trimmedUrl.startsWith("http://", ignoreCase = true)
			) {
				throw IOException("Snapshot URL must start with https:// or http://")
			}

			val tempDbFile = File.createTempFile("crosswalk_dl_", ".db", context.cacheDir)
			try {
				val downloadClient = buildCleanRedirectClient()
				val request = Request.Builder()
					.url(trimmedUrl)
					.header("Accept", "application/octet-stream, application/gzip, */*")
					.header("User-Agent", USER_AGENT)
					.get()
					.build()

				downloadClient.newCall(request).execute().use { response ->
					if (!response.isSuccessful) {
						throw IOException("Snapshot download failed (HTTP ${response.code})")
					}
					val body = response.body
					body.byteStream().use { stream ->
						unpackSnapshotStream(stream, tempDbFile)
					}
				}

				syncMutex.withLock {
					val db = databaseProvider.get()
					attachPrebuiltSnapshotToDb(db.openHelper.writableDatabase, tempDbFile)
					db.invalidationTracker.refreshVersionsAsync()
					linkLibraryLocked(db)
				}
			} finally {
				tempDbFile.delete()
			}
		}

	/**
	 * Mounts an external pre-built Crosswalk SQLite snapshot (`dim_master_crosswalk`) via raw
	 * `ATTACH DATABASE` outside any Room transaction, merges canonical works into the active database,
	 * and rebuilds `dim_master_crosswalk_fts`.
	 */
	suspend fun attachPrebuiltSnapshot(snapshotDbFile: File): Int = syncMutex.withLock {
		withContext(Dispatchers.IO) {
			if (!snapshotDbFile.isFile || snapshotDbFile.length() == 0L) return@withContext 0
			val db = databaseProvider.get()
			val processed = attachPrebuiltSnapshotToDb(db.openHelper.writableDatabase, snapshotDbFile)
			if (processed > 0) {
				db.invalidationTracker.refreshVersionsAsync()
			}
			processed
		}
	}

	/**
	 * Links all current library manga against indexed works in `dim_master_crosswalk` using
	 * tracker IDs, MangaDex UUIDs, normalized slugs, alt-titles, and FTS4 search.
	 */
	suspend fun linkAllLibraryMangaAgainstCrosswalk(): CrosswalkSyncResult = syncMutex.withLock {
		withContext(Dispatchers.IO) {
			linkLibraryLocked(databaseProvider.get())
		}
	}

	/**
	 * On-device fallback resolver: seeds canonical entries from active tracker links, enriches
	 * existing library masters via batched AniList/MangaDex/MangaUpdates lookups, searches unresolved
	 * library titles with live `(done, total)` progress reporting, and links matches in `bridge_source_manga`.
	 */
	suspend fun resolveLibraryNowOnDevice(
		onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
	): CrosswalkSyncResult = syncMutex.withLock {
		withContext(Dispatchers.IO) {
			val db = databaseProvider.get()
			val crosswalkDao = db.getCrosswalkDao()
			val seeds = db.getFavouritesDao().findDuplicateSeeds()
			val scrobbleByManga = loadScrobbleMap(db)

			// Pass 1: link any matches already present or identifiable by scrobbler/MD UUID
			val unresolved = ArrayList<FavouritesDao.DuplicateMangaSeed>()
			for (seed in seeds) {
				val linkedIds = scrobbleByManga[seed.mangaId].orEmpty()
				val alId = linkedIds[ScrobblerService.ANILIST]
				val malId = linkedIds[ScrobblerService.MAL]
				val ktId = linkedIds[ScrobblerService.KITSU]
				val mdUuid = extractMangaDexUuid(seed.source, seed.url)
				val slug = TitleNormalizer.toCleanSlug(seed.title)

				val matched = if (slug.isNotEmpty() || alId != null || malId != null || ktId != null || mdUuid != null) {
					findMatchingMaster(crosswalkDao, slug, alId, malId, ktId, mdUuid, seed)
						?: findMasterViaFts(crosswalkDao, seed)
				} else {
					null
				}

				if (matched != null) {
					val aliasPool = buildSeedAliasPool(seed, matched)
					val mergedMaster = matched.copy(
						anilistId = matched.anilistId ?: alId,
						malId = matched.malId ?: malId,
						kitsuId = matched.kitsuId ?: ktId,
						mangadexUuid = matched.mangadexUuid ?: mdUuid,
						normalizedAliasesFts = TitleNormalizer.toSearchableAliases(aliasPool)
							.ifBlank { matched.normalizedAliasesFts },
						updatedAt = System.currentTimeMillis(),
					)
					val masterId = crosswalkDao.upsertMasterWithFts(mergedMaster)
					if (masterId > 0L) {
						upsertLibraryBridge(crosswalkDao, masterId, seed)
					}
					if (mergedMaster.anilistId == null && mergedMaster.malId == null && mergedMaster.mangadexUuid.isNullOrBlank()) {
						unresolved += seed
					}
				} else if (alId != null || malId != null || ktId != null || !mdUuid.isNullOrBlank()) {
					val safeSlug = slug.ifBlank { "manga_${seed.mangaId}" }
					val masterId = crosswalkDao.upsertMasterWithFts(
						MasterCrosswalkEntity(
							anilistId = alId,
							malId = malId,
							kitsuId = ktId,
							mangadexUuid = mdUuid,
							titleCanonical = seed.title.ifBlank { safeSlug },
							titleSlug = safeSlug,
							normalizedAliasesFts = TitleNormalizer.toSearchableAliases(buildSeedAliasPool(seed, null)),
						),
					)
					if (masterId > 0L) {
						upsertLibraryBridge(crosswalkDao, masterId, seed)
					}
				} else {
					unresolved += seed
				}
			}

			// Pass 2: batch-enrich already linked library works missing cross-IDs or aliases
			val libraryMasters = crosswalkDao.findLibraryMasters()
			enrichFromAnilistBatch(crosswalkDao, libraryMasters)
			enrichFromMangaDexBatch(crosswalkDao, libraryMasters)
			enrichFromMangaUpdatesBatch(crosswalkDao, libraryMasters)

			// Pass 3: search unresolved library titles across AniList -> MangaDex -> MangaUpdates
			val total = unresolved.size
			if (total > 0) {
				onProgress(0, total)
				val client = buildCleanRedirectClient()
				unresolved.forEachIndexed { idx, seed ->
					runCatchingCancellable {
						resolveSingleSeedOnDevice(client, crosswalkDao, seed)
					}
					onProgress(idx + 1, total)
					if (idx + 1 < total) {
						delay(ON_DEVICE_THROTTLE_MS)
					}
				}
			}

			linkLibraryLocked(db)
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

	private suspend fun linkLibraryLocked(db: MangaDatabase): CrosswalkSyncResult {
		val crosswalkDao = db.getCrosswalkDao()
		val seeds = db.getFavouritesDao().findDuplicateSeeds()
		val scrobbleByManga = loadScrobbleMap(db)
		val existingBridgeMangaIds = crosswalkDao.findAllBridges()
			.mapTo(HashSet()) { it.mangaId }

		var newlyLinked = 0
		for (seed in seeds) {
			val linkedIds = scrobbleByManga[seed.mangaId].orEmpty()
			val alId = linkedIds[ScrobblerService.ANILIST]
			val malId = linkedIds[ScrobblerService.MAL]
			val ktId = linkedIds[ScrobblerService.KITSU]
			val mdUuid = extractMangaDexUuid(seed.source, seed.url)
			val slug = TitleNormalizer.toCleanSlug(seed.title)

			val matched = if (slug.isNotEmpty() || alId != null || malId != null || ktId != null || mdUuid != null) {
				findMatchingMaster(crosswalkDao, slug, alId, malId, ktId, mdUuid, seed)
					?: findMasterViaFts(crosswalkDao, seed)
			} else {
				null
			} ?: continue

			val nextAl = matched.anilistId ?: alId
			val nextMal = matched.malId ?: malId
			val nextKt = matched.kitsuId ?: ktId
			val nextMd = matched.mangadexUuid ?: mdUuid
			val nextAliases = TitleNormalizer.toSearchableAliases(buildSeedAliasPool(seed, matched))
				.ifBlank { matched.normalizedAliasesFts }
			val needsUpdate = nextAl != matched.anilistId ||
				nextMal != matched.malId ||
				nextKt != matched.kitsuId ||
				nextMd != matched.mangadexUuid ||
				nextAliases != matched.normalizedAliasesFts
			val masterId = if (needsUpdate) {
				crosswalkDao.upsertMasterWithFts(
					matched.copy(
						anilistId = nextAl,
						malId = nextMal,
						kitsuId = nextKt,
						mangadexUuid = nextMd,
						normalizedAliasesFts = nextAliases,
						updatedAt = System.currentTimeMillis(),
					),
				)
			} else {
				matched.masterWorkId
			}
			if (masterId > 0L) {
				upsertLibraryBridge(crosswalkDao, masterId, seed)
				if (seed.mangaId !in existingBridgeMangaIds) {
					existingBridgeMangaIds.add(seed.mangaId)
					newlyLinked++
				}
			}
		}

		return CrosswalkSyncResult(
			totalIndexedSeries = crosswalkDao.countMasters(),
			linkedLibraryManga = crosswalkDao.countLinkedManga(),
			newlyLinkedCount = newlyLinked,
		)
	}

	private suspend fun upsertLibraryBridge(
		dao: CrosswalkDao,
		masterWorkId: Long,
		seed: FavouritesDao.DuplicateMangaSeed,
	) {
		val existingBridge = dao.findBridgeByMangaId(seed.mangaId)
		dao.upsertBridge(
			BridgeSourceMangaEntity(
				masterWorkId = masterWorkId,
				mangaId = seed.mangaId,
				sourceName = seed.source,
				sourceUrl = seed.url,
				title = seed.title,
				isPrimary = existingBridge?.isPrimary ?: true,
				isOrphaned = existingBridge?.isOrphaned ?: false,
			),
		)
	}

	private suspend fun loadScrobbleMap(db: MangaDatabase): Map<Long, Map<ScrobblerService, Long>> {
		val scrobbleKeys = db.getScrobblingDao().findAllKeys()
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
		if (slug.isNotEmpty()) dao.findBySlug(slug)?.let { return it }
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

	private suspend fun findMasterViaFts(
		dao: CrosswalkDao,
		seed: FavouritesDao.DuplicateMangaSeed,
	): MasterCrosswalkEntity? {
		val seedSlugs = buildSet {
			val main = TitleNormalizer.toCleanSlug(seed.title)
			if (main.length >= 2) add(main)
			TitleNormalizer.extractAltTitles(seed.altTitle).forEach { alt ->
				val s = TitleNormalizer.toCleanSlug(alt)
				if (s.length >= 2) add(s)
			}
		}
		if (seedSlugs.isEmpty()) return null

		val queryTokens = TitleNormalizer.toSearchableAliases(listOf(seed.title))
			.split(' ')
			.filter { it.length >= 2 }
			.take(5)
		if (queryTokens.isEmpty()) return null

		val ftsQuery = queryTokens.joinToString(" ") { it }
		val candidateIds = runCatching { dao.searchMasterIdsFts(ftsQuery, limit = 10) }
			.getOrDefault(emptyList())
		if (candidateIds.isEmpty()) return null

		val candidates = dao.findMastersByIds(candidateIds)
		for (cand in candidates) {
			val candSlugs = listOfNotNull(
				cand.titleSlug,
				TitleNormalizer.toCleanSlug(cand.titleCanonical),
				cand.titleEnglish?.let(TitleNormalizer::toCleanSlug),
				cand.titleRomaji?.let(TitleNormalizer::toCleanSlug),
				cand.titleNative?.let(TitleNormalizer::toCleanSlug),
			).filter { it.length >= 2 }.toSet()
			if (seedSlugs.any { it in candSlugs }) return cand
			// Also match whole-token normalized aliases written by build_crosswalk.py into normalized_aliases_fts
			val aliasTokens = cand.normalizedAliasesFts.split(' ').toSet()
			if (seedSlugs.any { it in aliasTokens }) return cand
		}
		return null
	}

	private suspend fun resolveSingleSeedOnDevice(
		client: OkHttpClient,
		dao: CrosswalkDao,
		seed: FavouritesDao.DuplicateMangaSeed,
	) {
		val query = TitleNormalizer.toCleanQuery(seed.title)
		if (query.length < 2) return
		val seedSlug = TitleNormalizer.toCleanSlug(seed.title)
		val seedAltSlugs = TitleNormalizer.extractAltTitles(seed.altTitle)
			.mapNotNull { TitleNormalizer.toCleanSlug(it).takeIf(String::isNotEmpty) }
			.toSet()
		val acceptableSlugs = buildSet {
			if (seedSlug.isNotEmpty()) add(seedSlug)
			addAll(seedAltSlugs)
		}

		// 1. AniList single title search
		val alResolved = queryAniListByTitle(client, query, acceptableSlugs)
		if (alResolved != null) {
			val existing = findMatchingMaster(
				dao = dao,
				slug = seedSlug,
				anilistId = alResolved.anilistId,
				malId = alResolved.malId,
				kitsuId = null,
				mdUuid = null,
				seed = seed,
			)
			val merged = mergeResolvedEntity(existing, alResolved, seed)
			dao.upsertMasterWithFts(merged)
			return
		}

		// 2. MangaDex title search
		val mdResolved = queryMangaDexByTitle(client, query, acceptableSlugs)
		if (mdResolved != null) {
			val existing = findMatchingMaster(
				dao = dao,
				slug = seedSlug,
				anilistId = mdResolved.anilistId,
				malId = mdResolved.malId,
				kitsuId = mdResolved.kitsuId,
				mdUuid = mdResolved.mangadexUuid,
				seed = seed,
			)
			val merged = mergeResolvedEntity(existing, mdResolved, seed)
			dao.upsertMasterWithFts(merged)
			return
		}

		// 3. MangaUpdates /v1/series/search fallback
		val muResolved = queryMangaUpdatesByTitle(client, query, acceptableSlugs)
		if (muResolved != null) {
			val existing = muResolved.mangaUpdatesId?.let { dao.findByMangaUpdatesId(it) }
				?: findMatchingMaster(dao, seedSlug, null, null, null, null, seed)
			val merged = mergeResolvedEntity(existing, muResolved, seed)
			dao.upsertMasterWithFts(merged)
		}
	}

	private fun mergeResolvedEntity(
		existing: MasterCrosswalkEntity?,
		resolved: MasterCrosswalkEntity,
		seed: FavouritesDao.DuplicateMangaSeed,
	): MasterCrosswalkEntity {
		val aliases = TitleNormalizer.toSearchableAliases(
			buildList {
				add(seed.title)
				addAll(TitleNormalizer.extractAltTitles(seed.altTitle))
				add(resolved.titleCanonical)
				resolved.titleEnglish?.let(::add)
				resolved.titleRomaji?.let(::add)
				resolved.titleNative?.let(::add)
				if (resolved.normalizedAliasesFts.isNotBlank()) add(resolved.normalizedAliasesFts)
				if (existing != null) {
					add(existing.titleCanonical)
					existing.titleEnglish?.let(::add)
					existing.titleRomaji?.let(::add)
					existing.titleNative?.let(::add)
					if (existing.normalizedAliasesFts.isNotBlank()) add(existing.normalizedAliasesFts)
				}
			},
		)
		return if (existing != null) {
			existing.copy(
				anilistId = existing.anilistId ?: resolved.anilistId,
				malId = existing.malId ?: resolved.malId,
				mangaUpdatesId = existing.mangaUpdatesId ?: resolved.mangaUpdatesId,
				kitsuId = existing.kitsuId ?: resolved.kitsuId,
				mangadexUuid = existing.mangadexUuid ?: resolved.mangadexUuid,
				titleEnglish = existing.titleEnglish ?: resolved.titleEnglish,
				titleRomaji = existing.titleRomaji ?: resolved.titleRomaji,
				titleNative = existing.titleNative ?: resolved.titleNative,
				normalizedAliasesFts = aliases,
				updatedAt = System.currentTimeMillis(),
			)
		} else {
			resolved.copy(normalizedAliasesFts = aliases)
		}
	}

	private fun queryAniListByTitle(
		client: OkHttpClient,
		queryText: String,
		acceptableSlugs: Set<String>,
	): MasterCrosswalkEntity? {
		val query = """
			query (${'$'}search: String) {
				Page(page: 1, perPage: 5) {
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
			put("variables", JSONObject().put("search", queryText))
		}
		val request = Request.Builder()
			.url("https://graphql.anilist.co")
			.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
			.build()
		val bodyText = executeTextWithRateLimit(client, request) ?: return null
		val media = JSONObject(bodyText)
			.optJSONObject("data")
			?.optJSONObject("Page")
			?.optJSONArray("media") ?: return null

		for (i in 0 until media.length()) {
			val item = media.optJSONObject(i) ?: continue
			val alId = item.optLong("id", -1L).takeIf { it > 0L } ?: continue
			val malId = item.optLong("idMal", -1L).takeIf { it > 0L }
			val titleObj = item.optJSONObject("title")
			val romaji = titleObj?.optString("romaji")?.takeIf(String::isNotBlank)
			val english = titleObj?.optString("english")?.takeIf(String::isNotBlank)
			val nativeTitle = titleObj?.optString("native")?.takeIf(String::isNotBlank)
			val synonyms = ArrayList<String>()
			val synArr = item.optJSONArray("synonyms")
			if (synArr != null) {
				for (j in 0 until synArr.length()) {
					synArr.optString(j)?.takeIf(String::isNotBlank)?.let(synonyms::add)
				}
			}
			val candidateTitles = listOfNotNull(english, romaji, nativeTitle) + synonyms
			if (!matchesAcceptableSlug(candidateTitles, acceptableSlugs)) continue
			val canonical = english ?: romaji ?: nativeTitle ?: continue
			val slug = TitleNormalizer.toCleanSlug(canonical).ifBlank { continue }
			return MasterCrosswalkEntity(
				anilistId = alId,
				malId = malId,
				titleCanonical = canonical,
				titleSlug = slug,
				titleEnglish = english,
				titleRomaji = romaji,
				titleNative = nativeTitle,
				normalizedAliasesFts = TitleNormalizer.toSearchableAliases(candidateTitles),
			)
		}
		return null
	}

	private fun queryMangaDexByTitle(
		client: OkHttpClient,
		queryText: String,
		acceptableSlugs: Set<String>,
	): MasterCrosswalkEntity? {
		val encoded = URLEncoder.encode(queryText, Charsets.UTF_8.name())
		val request = Request.Builder()
			.url("https://api.mangadex.org/manga?title=$encoded&limit=5")
			.header("User-Agent", USER_AGENT)
			.get()
			.build()
		val bodyText = executeTextWithRateLimit(client, request) ?: return null
		val data = JSONObject(bodyText).optJSONArray("data") ?: return null

		for (i in 0 until data.length()) {
			val item = data.optJSONObject(i) ?: continue
			val uuid = item.optString("id").takeIf(String::isNotBlank)?.lowercase() ?: continue
			val attrs = item.optJSONObject("attributes") ?: continue
			val mainTitleObj = attrs.optJSONObject("title")
			val enTitle = mainTitleObj?.optString("en")?.takeIf(String::isNotBlank)
			val jaRoTitle = mainTitleObj?.optString("ja-ro")?.takeIf(String::isNotBlank)
			val jaTitle = mainTitleObj?.optString("ja")?.takeIf(String::isNotBlank)
			val allTitles = ArrayList<String>(8)
			if (mainTitleObj != null) {
				val keys = mainTitleObj.keys()
				while (keys.hasNext()) {
					mainTitleObj.optString(keys.next()).takeIf(String::isNotBlank)?.let(allTitles::add)
				}
			}
			val altArr = attrs.optJSONArray("altTitles")
			if (altArr != null) {
				for (j in 0 until altArr.length()) {
					val obj = altArr.optJSONObject(j) ?: continue
					val keys = obj.keys()
					while (keys.hasNext()) {
						obj.optString(keys.next()).takeIf(String::isNotBlank)?.let(allTitles::add)
					}
				}
			}
			if (!matchesAcceptableSlug(allTitles, acceptableSlugs)) continue

			val canonical = enTitle ?: jaRoTitle ?: allTitles.firstOrNull() ?: continue
			val slug = TitleNormalizer.toCleanSlug(canonical).ifBlank { continue }
			val links = attrs.optJSONObject("links")
			return MasterCrosswalkEntity(
				anilistId = links?.optString("al")?.toLongOrNull(),
				malId = links?.optString("mal")?.toLongOrNull(),
				kitsuId = links?.optString("kt")?.toLongOrNull(),
				mangaUpdatesId = normalizeMangaUpdatesId(links?.optString("mu")),
				mangadexUuid = uuid,
				titleCanonical = canonical,
				titleSlug = slug,
				titleEnglish = enTitle,
				titleRomaji = jaRoTitle,
				titleNative = jaTitle,
				normalizedAliasesFts = TitleNormalizer.toSearchableAliases(allTitles),
			)
		}
		return null
	}

	private fun queryMangaUpdatesByTitle(
		client: OkHttpClient,
		queryText: String,
		acceptableSlugs: Set<String>,
	): MasterCrosswalkEntity? {
		val searchPayload = JSONObject().apply {
			put("search", queryText)
			put("perpage", 5)
		}
		val request = Request.Builder()
			.url("https://api.mangaupdates.com/v1/series/search")
			.header("User-Agent", USER_AGENT)
			.post(searchPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
			.build()
		val bodyText = executeTextWithRateLimit(client, request) ?: return null
		val results = JSONObject(bodyText).optJSONArray("results") ?: return null

		for (i in 0 until results.length()) {
			val rec = results.optJSONObject(i)?.optJSONObject("record") ?: continue
			val seriesId = rec.optLong("series_id", -1L).takeIf { it > 0L }?.toString() ?: continue
			val recTitle = rec.optString("title").takeIf(String::isNotBlank) ?: continue
			val assoc = fetchMangaUpdatesAssociatedTitles(client, seriesId)
			val candidateTitles = listOf(recTitle) + assoc
			if (!matchesAcceptableSlug(candidateTitles, acceptableSlugs)) continue
			val slug = TitleNormalizer.toCleanSlug(recTitle).ifBlank { continue }
			return MasterCrosswalkEntity(
				mangaUpdatesId = seriesId,
				titleCanonical = recTitle,
				titleSlug = slug,
				normalizedAliasesFts = TitleNormalizer.toSearchableAliases(candidateTitles),
			)
		}
		return null
	}

	private fun fetchMangaUpdatesAssociatedTitles(client: OkHttpClient, seriesId: String): List<String> {
		val cleanId = normalizeMangaUpdatesId(seriesId) ?: return emptyList()
		val request = Request.Builder()
			.url("https://api.mangaupdates.com/v1/series/$cleanId")
			.header("User-Agent", USER_AGENT)
			.get()
			.build()
		val bodyText = executeTextWithRateLimit(client, request) ?: return emptyList()
		return runCatching {
			val root = JSONObject(bodyText)
			buildList {
				root.optString("title").takeIf(String::isNotBlank)?.let(::add)
				val assoc = root.optJSONArray("associated")
				if (assoc != null) {
					for (i in 0 until assoc.length()) {
						assoc.optJSONObject(i)?.optString("title")?.takeIf(String::isNotBlank)?.let(::add)
					}
				}
			}
		}.getOrDefault(emptyList())
	}

	private fun matchesAcceptableSlug(candidateTitles: List<String>, acceptableSlugs: Set<String>): Boolean {
		if (acceptableSlugs.isEmpty()) return false
		for (cand in candidateTitles) {
			val candSlug = TitleNormalizer.toCleanSlug(cand)
			if (candSlug.isNotEmpty() && candSlug in acceptableSlugs) {
				return true
			}
		}
		return false
	}

	private fun executeTextWithRateLimit(client: OkHttpClient, request: Request): String? {
		return runCatchingCancellable {
			client.newCall(request).execute().use { resp ->
				when {
					resp.isSuccessful -> resp.body.string()
					resp.code == 429 -> null
					else -> null
				}
			}
		}.getOrNull()
	}

	private suspend fun enrichFromAnilistBatch(
		dao: CrosswalkDao,
		libraryMasters: List<MasterCrosswalkEntity>,
	): Int {
		val masters = libraryMasters
			.filter { it.anilistId != null && (it.titleRomaji.isNullOrBlank() || it.malId == null) }
		if (masters.isEmpty()) return 0
		val byAlId = masters.associateBy { it.anilistId!! }
		var enriched = 0
		val client = buildCleanRedirectClient()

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
			val bodyText = executeTextWithRateLimit(client, request) ?: continue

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

	private suspend fun enrichFromMangaDexBatch(
		dao: CrosswalkDao,
		libraryMasters: List<MasterCrosswalkEntity>,
	): Int {
		val masters = libraryMasters
			.filter { !it.mangadexUuid.isNullOrBlank() && (it.anilistId == null || it.titleEnglish.isNullOrBlank()) }
		if (masters.isEmpty()) return 0
		val byUuid = masters.associateBy { it.mangadexUuid!!.lowercase() }
		var enriched = 0
		val client = buildCleanRedirectClient()

		for (batch in byUuid.keys.chunked(BATCH_LIMIT)) {
			val idsParams = batch.joinToString("&") { "ids[]=$it" }
			val url = "https://api.mangadex.org/manga?$idsParams&limit=$BATCH_LIMIT"
			val request = Request.Builder()
				.url(url)
				.header("User-Agent", USER_AGENT)
				.get()
				.build()
			val bodyText = executeTextWithRateLimit(client, request) ?: continue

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

	private suspend fun enrichFromMangaUpdatesBatch(
		dao: CrosswalkDao,
		libraryMasters: List<MasterCrosswalkEntity>,
	): Int {
		val targets = libraryMasters
			.filter { !it.mangaUpdatesId.isNullOrBlank() && it.normalizedAliasesFts.length < 48 }
			.take(MAX_MU_ENRICH_PER_SYNC)
		if (targets.isEmpty()) return 0
		val client = buildCleanRedirectClient()
		var enriched = 0
		for (target in targets) {
			val assoc = fetchMangaUpdatesAssociatedTitles(client, target.mangaUpdatesId!!)
			if (assoc.isEmpty()) continue
			val mergedAliases = TitleNormalizer.toSearchableAliases(
				buildList {
					add(target.titleCanonical)
					target.titleEnglish?.let(::add)
					target.titleRomaji?.let(::add)
					target.titleNative?.let(::add)
					if (target.normalizedAliasesFts.isNotBlank()) add(target.normalizedAliasesFts)
					addAll(assoc)
				},
			)
			if (mergedAliases != target.normalizedAliasesFts) {
				dao.upsertMasterWithFts(
					target.copy(
						normalizedAliasesFts = mergedAliases,
						updatedAt = System.currentTimeMillis(),
					),
				)
				enriched++
			}
			delay(ON_DEVICE_THROTTLE_MS)
		}
		return enriched
	}

	private fun buildCleanRedirectClient(): OkHttpClient =
		okHttpClientProvider.get()
			.newBuilder()
			.followRedirects(true)
			.followSslRedirects(true)
			.connectTimeout(20, TimeUnit.SECONDS)
			.readTimeout(120, TimeUnit.SECONDS)
			.build()

	private fun extractMangaDexUuid(sourceName: String, url: String): String? {
		if (!sourceName.contains("MANGADEX", ignoreCase = true) && !url.contains("mangadex", ignoreCase = true)) {
			return null
		}
		return UUID_REGEX.find(url)?.value?.lowercase()
	}

	internal companion object {
		private const val BATCH_LIMIT = 50
		private const val MAX_MU_ENRICH_PER_SYNC = 25
		private const val ON_DEVICE_THROTTLE_MS = 160L
		private const val USER_AGENT = "Nemuri/1.0 (+https://github.com/em2241992/nemuri-crosswalk)"
		private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
		private val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
		private val SQLITE_MAGIC_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

		fun normalizeMangaUpdatesId(raw: String?): String? {
			val trimmed = raw?.trim().orEmpty()
			if (trimmed.isEmpty()) return null
			if (trimmed.all(Char::isDigit)) return trimmed
			// Convert legacy MangaUpdates base-36 alphanumeric slugs to decimal series IDs
			return trimmed.toLongOrNull(36)?.takeIf { it > 0L }?.toString()
		}

		/**
		 * Detects gzip (`0x1F, 0x8B`) vs raw SQLite stream, unpacks into [targetFile],
		 * and verifies the 16-byte `"SQLite format 3\u0000"` magic header.
		 */
		fun unpackSnapshotStream(inputStream: InputStream, targetFile: File): File {
			val buffered = BufferedInputStream(inputStream, 32 * 1024)
			buffered.mark(2)
			val b0 = buffered.read()
			val b1 = buffered.read()
			if (b0 < 0 || b1 < 0) {
				targetFile.delete()
				throw IOException("Crosswalk snapshot file is empty")
			}
			buffered.reset()
			val isGzip = (b0 and 0xFF) == 0x1F && (b1 and 0xFF) == 0x8B
			val decodedStream: InputStream = if (isGzip) GZIPInputStream(buffered) else buffered

			FileOutputStream(targetFile).use { fos ->
				decodedStream.copyTo(fos, bufferSize = 32 * 1024)
				fos.flush()
			}

			if (!targetFile.isFile || targetFile.length() < 100L) {
				targetFile.delete()
				throw IOException("Crosswalk snapshot is corrupt or truncated")
			}
			val header = ByteArray(SQLITE_MAGIC_HEADER.size)
			FileInputStream(targetFile).use { fis ->
				val read = fis.read(header)
				if (read < SQLITE_MAGIC_HEADER.size || !header.contentEquals(SQLITE_MAGIC_HEADER)) {
					targetFile.delete()
					throw IOException("Invalid Crosswalk file: expected SQLite .db or gzipped .db.gz")
				}
			}
			return targetFile
		}

		/**
		 * Attaches [snapshotDbFile] outside any Room transaction on [writableDb], merges
		 * `snap.dim_master_crosswalk` into `main.dim_master_crosswalk`, rebuilds
		 * `main.dim_master_crosswalk_fts`, and detaches `snap` in `finally`.
		 */
		fun attachPrebuiltSnapshotToDb(
			writableDb: SupportSQLiteDatabase,
			snapshotDbFile: File,
		): Int {
			if (!snapshotDbFile.isFile || snapshotDbFile.length() == 0L) return 0
			check(!writableDb.inTransaction()) {
				"ATTACH DATABASE cannot execute inside an active SQLite transaction"
			}
			val safePath = snapshotDbFile.absolutePath.replace("'", "''")
			writableDb.execSQL("ATTACH DATABASE '$safePath' AS snap")
			try {
				val hasTable = writableDb.query(
					"SELECT 1 FROM snap.sqlite_master WHERE type='table' AND name='dim_master_crosswalk' LIMIT 1",
				).use { c -> c.moveToFirst() }
				if (!hasTable) {
					throw IllegalArgumentException("Snapshot database is missing dim_master_crosswalk")
				}

				val snapCount = writableDb.query(
					"SELECT COUNT(*) FROM snap.dim_master_crosswalk WHERE title_canonical != '' AND title_slug != ''",
				).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
				if (snapCount == 0) return 0

				val existingCount = writableDb.query("SELECT COUNT(*) FROM main.dim_master_crosswalk")
					.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

				writableDb.beginTransaction()
				try {
					if (existingCount == 0L) {
						writableDb.execSQL(
							"""
							INSERT INTO main.dim_master_crosswalk (
								anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
								title_canonical, title_slug, title_english, title_romaji, title_native,
								normalized_aliases_fts, updated_at
							)
							SELECT
								s.anilist_id,
								s.mal_id,
								s.mangaupdates_id,
								s.kitsu_id,
								s.mangadex_uuid,
								s.title_canonical,
								s.title_slug,
								s.title_english,
								s.title_romaji,
								s.title_native,
								CASE
									WHEN COALESCE(s.normalized_aliases_fts, '') != '' THEN s.normalized_aliases_fts
									ELSE lower(s.title_canonical || ' ' || s.title_slug)
								END,
								COALESCE(s.updated_at, 0)
							FROM snap.dim_master_crosswalk s
							WHERE s.title_canonical != '' AND s.title_slug != ''
							""".trimIndent(),
						)
					} else {
						writableDb.execSQL("DROP TABLE IF EXISTS temp._snap_resolved")
						writableDb.execSQL(
							"""
							CREATE TEMP TABLE _snap_resolved AS
							SELECT
								s.anilist_id AS anilist_id,
								s.mal_id AS mal_id,
								s.mangaupdates_id AS mangaupdates_id,
								s.kitsu_id AS kitsu_id,
								s.mangadex_uuid AS mangadex_uuid,
								s.title_canonical AS title_canonical,
								s.title_slug AS title_slug,
								s.title_english AS title_english,
								s.title_romaji AS title_romaji,
								s.title_native AS title_native,
								CASE
									WHEN COALESCE(s.normalized_aliases_fts, '') != '' THEN s.normalized_aliases_fts
									ELSE lower(s.title_canonical || ' ' || s.title_slug)
								END AS normalized_aliases_fts,
								COALESCE(s.updated_at, 0) AS updated_at,
								COALESCE(
									(SELECT m.master_work_id FROM main.dim_master_crosswalk m WHERE s.anilist_id IS NOT NULL AND m.anilist_id = s.anilist_id LIMIT 1),
									(SELECT m.master_work_id FROM main.dim_master_crosswalk m WHERE s.mal_id IS NOT NULL AND m.mal_id = s.mal_id LIMIT 1),
									(SELECT m.master_work_id FROM main.dim_master_crosswalk m WHERE s.kitsu_id IS NOT NULL AND m.kitsu_id = s.kitsu_id LIMIT 1),
									(SELECT m.master_work_id FROM main.dim_master_crosswalk m WHERE s.mangadex_uuid IS NOT NULL AND s.mangadex_uuid != '' AND m.mangadex_uuid = s.mangadex_uuid LIMIT 1),
									(SELECT m.master_work_id FROM main.dim_master_crosswalk m WHERE m.title_slug = s.title_slug LIMIT 1)
								) AS matched_id
							FROM snap.dim_master_crosswalk s
							WHERE s.title_canonical != '' AND s.title_slug != ''
							""".trimIndent(),
						)
						writableDb.execSQL(
							"CREATE INDEX IF NOT EXISTS temp._idx_snap_resolved_id ON _snap_resolved(matched_id)",
						)

						// Preserve existing master_work_id references in bridge_source_manga
						writableDb.execSQL(
							"""
							INSERT OR REPLACE INTO main.dim_master_crosswalk (
								master_work_id, anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
								title_canonical, title_slug, title_english, title_romaji, title_native,
								normalized_aliases_fts, updated_at
							)
							SELECT
								m.master_work_id,
								COALESCE(m.anilist_id, r.anilist_id),
								COALESCE(m.mal_id, r.mal_id),
								COALESCE(m.mangaupdates_id, r.mangaupdates_id),
								COALESCE(m.kitsu_id, r.kitsu_id),
								COALESCE(m.mangadex_uuid, r.mangadex_uuid),
								CASE WHEN m.title_canonical != '' THEN m.title_canonical ELSE r.title_canonical END,
								m.title_slug,
								COALESCE(m.title_english, r.title_english),
								COALESCE(m.title_romaji, r.title_romaji),
								COALESCE(m.title_native, r.title_native),
								CASE
									WHEN r.normalized_aliases_fts != '' AND length(r.normalized_aliases_fts) >= length(m.normalized_aliases_fts) THEN r.normalized_aliases_fts
									WHEN m.normalized_aliases_fts != '' THEN m.normalized_aliases_fts
									ELSE r.normalized_aliases_fts
								END,
								CASE WHEN r.updated_at > m.updated_at THEN r.updated_at ELSE m.updated_at END
							FROM _snap_resolved r
							JOIN main.dim_master_crosswalk m ON m.master_work_id = r.matched_id
							WHERE r.matched_id IS NOT NULL
							GROUP BY m.master_work_id
							""".trimIndent(),
						)

						writableDb.execSQL(
							"""
							INSERT INTO main.dim_master_crosswalk (
								anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
								title_canonical, title_slug, title_english, title_romaji, title_native,
								normalized_aliases_fts, updated_at
							)
							SELECT
								anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
								title_canonical, title_slug, title_english, title_romaji, title_native,
								normalized_aliases_fts, updated_at
							FROM _snap_resolved
							WHERE matched_id IS NULL
							""".trimIndent(),
						)

						writableDb.execSQL("DROP TABLE IF EXISTS temp._snap_resolved")
					}

					writableDb.execSQL("DELETE FROM main.dim_master_crosswalk_fts")
					writableDb.execSQL(
						"""
						INSERT INTO main.dim_master_crosswalk_fts (master_work_id, normalized_aliases_fts)
						SELECT master_work_id, normalized_aliases_fts
						FROM main.dim_master_crosswalk
						WHERE normalized_aliases_fts != ''
						""".trimIndent(),
					)
					writableDb.execSQL(
						"INSERT INTO main.dim_master_crosswalk_fts(dim_master_crosswalk_fts) VALUES('rebuild')",
					)

					writableDb.setTransactionSuccessful()
					return snapCount
				} finally {
					if (writableDb.inTransaction()) {
						writableDb.endTransaction()
					}
				}
			} finally {
				runCatching { writableDb.execSQL("DETACH DATABASE snap") }
			}
		}
	}
}
