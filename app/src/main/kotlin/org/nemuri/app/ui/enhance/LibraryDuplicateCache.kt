package org.nemuri.app.ui.enhance

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.model.MangaSource
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isBroken
import org.koitharu.kotatsu.core.model.isLocal
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.favourites.data.FavouritesDao
import org.koitharu.kotatsu.favourites.data.toManga
import org.koitharu.kotatsu.favourites.domain.EditionFlag
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.favourites.domain.ParsedTitleSignature
import org.koitharu.kotatsu.favourites.domain.TitleSignatureParser
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.core.crosswalk.TitleNormalizer
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class DuplicateScanSnapshot(
	val isScanningTier1: Boolean = false,
	val isScanningTier2: Boolean = false,
	val exactPairs: List<DuplicatePairItem> = emptyList(),
	val editionVariantPairs: List<DuplicatePairItem> = emptyList(),
	val needsReviewPairs: List<DuplicatePairItem> = emptyList(),
	val exactPairCount: Int = 0,
	val editionVariantCount: Int = 0,
	val needsReviewCount: Int = 0,
	val lastScanAtMs: Long = 0L,
)

/**
 * Shared singleton edition-aware duplicate-detection engine:
 * 1. Fetches lightweight [FavouritesDao.findDuplicateSeeds] (including author, rating, and tags) +
 *    1-shot [ScrobblingDao.findAllKeys].
 * 2. Parses [TitleSignatureParser] signatures for every title/alias and computes Tier 1 Exact
 *    Duplicates vs Editions & Variants in O(N) hash buckets (`<100ms`), enforcing all hard vetoes
 *    (`Manga != Novel`, sequel/season mismatch, `SPINOFF` mismatch, author conflict, ignored pairs).
 * 3. Computes Tier 2 Needs Review (`wordJaccard >= 0.82f`) via an inverted word-token index on
 *    `Dispatchers.Default` and orders `first` (`★ Winner`) vs `second` by [AppSettings.duplicateWinnerStrategy].
 */
@Singleton
class LibraryDuplicateCache @Inject constructor(
	@ApplicationContext private val context: Context,
	private val databaseProvider: Provider<MangaDatabase>,
	private val favouritesRepository: FavouritesRepository,
	private val sourcesRepository: MangaSourcesRepository,
	private val settings: AppSettings,
) {

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
	private val scanMutex = Mutex()
	private var activeScanJob: Job? = null
	@Volatile
	private var lastFingerprint: FavouritesDao.LibraryFingerprint? = null
	@Volatile
	private var lastNovelSourceIds: Set<Long> = emptySet()
	@Volatile
	private var lastIgnoredSignature: Int = 0

	private val _snapshot = MutableStateFlow(DuplicateScanSnapshot())
	val snapshot: StateFlow<DuplicateScanSnapshot> = _snapshot.asStateFlow()

	fun ensureScanned(forceRefresh: Boolean = false) {
		val current = _snapshot.value
		val ageMs = System.currentTimeMillis() - current.lastScanAtMs
		if (!forceRefresh && (current.isScanningTier1 || current.isScanningTier2 || (current.lastScanAtMs > 0L && ageMs < CACHE_TTL_MS))) {
			return
		}
		activeScanJob?.cancel()
		activeScanJob = scope.launch {
			scanMutex.withLock {
				runCatchingCancellable { runTwoStageScan(forceRefresh = forceRefresh) }
			}
		}
	}

	suspend fun refreshNow() {
		activeScanJob?.cancel()
		scanMutex.withLock {
			runTwoStageScan(forceRefresh = true)
		}
	}

	fun removeMergedManga(removedMangaId: Long) {
		_snapshot.update { cur ->
			val nextExact = cur.exactPairs.filterNot {
				it.first.manga.id == removedMangaId || it.second.manga.id == removedMangaId
			}
			val nextEditions = cur.editionVariantPairs.filterNot {
				it.first.manga.id == removedMangaId || it.second.manga.id == removedMangaId
			}
			val nextReview = cur.needsReviewPairs.filterNot {
				it.first.manga.id == removedMangaId || it.second.manga.id == removedMangaId
			}
			cur.copy(
				exactPairs = nextExact,
				editionVariantPairs = nextEditions,
				needsReviewPairs = nextReview,
				exactPairCount = nextExact.size,
				editionVariantCount = nextEditions.size,
				needsReviewCount = nextReview.size,
			)
		}
	}

	fun removeIgnoredPair(idA: Long, idB: Long) {
		val minId = min(idA, idB)
		val maxId = max(idA, idB)
		val pairKey = "${minId}_$maxId"
		_snapshot.update { cur ->
			val nextExact = cur.exactPairs.filterNot { it.key == pairKey }
			val nextEditions = cur.editionVariantPairs.filterNot { it.key == pairKey }
			val nextReview = cur.needsReviewPairs.filterNot { it.key == pairKey }
			cur.copy(
				exactPairs = nextExact,
				editionVariantPairs = nextEditions,
				needsReviewPairs = nextReview,
				exactPairCount = nextExact.size,
				editionVariantCount = nextEditions.size,
				needsReviewCount = nextReview.size,
			)
		}
	}

	private class RawPair(
		val idxA: Int,
		val idxB: Int,
		val bucket: DuplicateConfidenceBucket,
		val reason: String,
		val isEditionVariant: Boolean,
	)

	private suspend fun runTwoStageScan(forceRefresh: Boolean = false) {
		val db = databaseProvider.get()
		val novelSourceIds = settings.novelSourceIds
		val ignoredPairKeys = settings.ignoredDuplicatePairs
		val ignoredSig = ignoredPairKeys.hashCode()
		if (!forceRefresh && _snapshot.value.lastScanAtMs > 0L) {
			val fp = withContext(Dispatchers.IO) { db.getFavouritesDao().findLibraryFingerprint() }
			if (fp == lastFingerprint && novelSourceIds == lastNovelSourceIds && ignoredSig == lastIgnoredSignature) {
				_snapshot.update { it.copy(lastScanAtMs = System.currentTimeMillis()) }
				return
			}
		}

		fun isPairIgnored(idA: Long, idB: Long): Boolean {
			if (ignoredPairKeys.isEmpty() || idA == 0L || idB == 0L || idA == idB) return false
			val key = if (idA < idB) "$idA:$idB" else "$idB:$idA"
			return key in ignoredPairKeys
		}

		_snapshot.update {
			it.copy(
				isScanningTier1 = true,
				isScanningTier2 = true,
			)
		}

		var completed = false
		try {
		val favDao = db.getFavouritesDao()
		val fingerprint = withContext(Dispatchers.IO) { favDao.findLibraryFingerprint() }
		val (seeds, tagsByManga, trackerByManga, masterByManga) = withContext(Dispatchers.IO) {
			val favSeeds = favDao.findDuplicateSeeds()
			val tagMap = HashMap<Long, MutableList<String>>()
			for (row in favDao.findEditionTagRows()) {
				tagMap.getOrPut(row.mangaId) { ArrayList(2) }.add(row.title)
			}
			val scrobbleRows = db.getScrobblingDao().findAllKeys()
			val crosswalkBridges = runCatching { db.getCrosswalkDao().findAllBridges() }.getOrDefault(emptyList())
			val trackerMap = HashMap<Long, MutableSet<Long>>()
			for (row in scrobbleRows) {
				if (row.targetId <= 0L) continue
				val key = (row.scrobbler.toLong() shl 48) xor row.targetId
				trackerMap.getOrPut(row.mangaId) { HashSet(2) }.add(key)
			}
			val masterMap = HashMap<Long, Long>(crosswalkBridges.size)
			for (b in crosswalkBridges) {
				masterMap[b.mangaId] = b.masterWorkId
			}
			LoadBundle(favSeeds, tagMap, trackerMap, masterMap)
		}

		if (seeds.size < 2) {
			lastFingerprint = fingerprint
			lastNovelSourceIds = novelSourceIds
			lastIgnoredSignature = ignoredSig
			_snapshot.value = DuplicateScanSnapshot(
				isScanningTier1 = false,
				isScanningTier2 = false,
				exactPairs = emptyList(),
				editionVariantPairs = emptyList(),
				needsReviewPairs = emptyList(),
				exactPairCount = 0,
				editionVariantCount = 0,
				needsReviewCount = 0,
				lastScanAtMs = System.currentTimeMillis(),
			)
			completed = true
			return
		}

		data class PreparedSeed(
			val index: Int,
			val mangaId: Long,
			val isNovel: Boolean,
			val authorTokens: Set<String>,
			val primarySig: ParsedTitleSignature,
			val allSigs: List<ParsedTitleSignature>,
			val fuzzySigs: List<ParsedTitleSignature>,
			val trackers: Set<Long>,
			val masterWorkId: Long?,
		)

		val prepared = withContext(Dispatchers.Default) {
			seeds.mapIndexed { idx, seed ->
				val source = MangaSource(seed.source, seed.sourceTitle)
				val seedTags = tagsByManga[seed.mangaId].orEmpty()
				val isMihonNovel = seed.source.startsWith("MIHON_") &&
					seed.source.removePrefix("MIHON_").substringBefore(':').toLongOrNull()
						?.let { it in novelSourceIds } == true
				val isNovel = source.isNovelSource ||
					isMihonNovel ||
					seed.source.startsWith("LN_", ignoreCase = true) ||
					seed.url.endsWith(".epub", ignoreCase = true) ||
					seed.source.equals("LOCAL_EPUB", ignoreCase = true) ||
					TitleSignatureParser.isNovelTitle(seed.title, seedTags)

				val tagFlags = TitleSignatureParser.extractEditionFlagsFromTags(seedTags)
				val rawTitles = ArrayList<String>(4).apply {
					if (seed.title.isNotBlank()) add(seed.title)
					TitleNormalizer.extractAltTitles(seed.altTitle).forEach(::add)
				}
				val primarySig = TitleSignatureParser.parse(seed.title, tagFlags)
				val allSigs = if (rawTitles.isEmpty()) {
					listOf(primarySig)
				} else {
					rawTitles.mapIndexed { tIdx, raw ->
						if (tIdx == 0 && raw == seed.title) primarySig else TitleSignatureParser.parse(raw, tagFlags)
					}
				}
				val fuzzySigs = allSigs.filter { sig ->
					sig.wordTokenSet.size > 1 || sig.compactSlug.length >= 4
				}
				PreparedSeed(
					index = idx,
					mangaId = seed.mangaId,
					isNovel = isNovel,
					authorTokens = TitleSignatureParser.tokenizeAuthor(seed.author),
					primarySig = primarySig,
					allSigs = allSigs,
					fuzzySigs = fuzzySigs,
					trackers = trackerByManga[seed.mangaId].orEmpty(),
					masterWorkId = masterByManga[seed.mangaId],
				)
			}
		}

		val seenPairKeys = HashSet<Pair<Long, Long>>()
		fun pairKey(idA: Long, idB: Long): Pair<Long, Long> =
			if (idA <= idB) idA to idB else idB to idA

		val tier1ExactRaw = ArrayList<RawPair>()
		val tier1EditionRaw = ArrayList<RawPair>()
		val tier1CrosswalkReviewRaw = ArrayList<RawPair>()

		withContext(Dispatchers.Default) {
			val trackerBuckets = HashMap<Long, MutableList<Int>>()
			val masterBuckets = HashMap<Long, MutableList<Int>>()
			val coreTitleBuckets = HashMap<String, MutableList<Int>>()

			for (p in prepared) {
				for (tKey in p.trackers) {
					trackerBuckets.getOrPut(tKey) { ArrayList(2) }.add(p.index)
				}
				p.masterWorkId?.let { mWorkId ->
					masterBuckets.getOrPut(mWorkId) { ArrayList(2) }.add(p.index)
				}
				val kind = if (p.isNovel) 'N' else 'M'
				val seenCores = HashSet<String>(p.allSigs.size)
				for (sig in p.allSigs) {
					val core = sig.cleanCoreTitle
					if (core.isNotBlank() && seenCores.add(core)) {
						coreTitleBuckets.getOrPut("$kind:$core") { ArrayList(2) }.add(p.index)
					}
				}
			}

			fun evaluateTier1Group(indices: List<Int>, isTrackerBucket: Boolean, isCrosswalkBucket: Boolean) {
				if (indices.size < 2) return
				val capped = if (indices.size > 14) indices.subList(0, 14) else indices
				for (aPos in 0 until capped.lastIndex) {
					val pa = prepared[capped[aPos]]
					for (bPos in (aPos + 1) until capped.size) {
						val pb = prepared[capped[bPos]]
						if (pa.mangaId == pb.mangaId) continue
						if (isPairIgnored(pa.mangaId, pb.mangaId)) continue
						if (TitleSignatureParser.isHardVeto(pa.isNovel, pb.isNovel, pa.primarySig, pb.primarySig)) {
							continue
						}
						val sharesTracker = isTrackerBucket ||
							(pa.trackers.isNotEmpty() && pb.trackers.any { it in pa.trackers })
						if (TitleSignatureParser.hasAuthorConflict(pa.authorTokens, pb.authorTokens)) {
							continue
						}
						val hasValidCoreMatch = pa.allSigs.any { sigA ->
							pb.allSigs.any { sigB ->
								sigA.cleanCoreTitle.isNotBlank() &&
									sigA.cleanCoreTitle == sigB.cleanCoreTitle &&
									!TitleSignatureParser.isHardVeto(pa.isNovel, pb.isNovel, sigA, sigB)
							}
						}
						if (!sharesTracker && !hasValidCoreMatch && !isCrosswalkBucket) continue

						val key = pairKey(pa.mangaId, pb.mangaId)
						if (!seenPairKeys.add(key)) continue

						val hasEditionDiff = TitleSignatureParser.hasEditionDifference(pa.primarySig, pb.primarySig)
						if (hasEditionDiff) {
							val reason = when {
								sharesTracker -> "Shared Tracker • Edition Variant"
								isCrosswalkBucket && !hasValidCoreMatch -> "Crosswalk Alias • Edition Variant"
								else -> "Edition Variant"
							}
							tier1EditionRaw += RawPair(
								idxA = pa.index,
								idxB = pb.index,
								bucket = DuplicateConfidenceBucket.EDITIONS_VARIANTS,
								reason = reason,
								isEditionVariant = true,
							)
						} else if (sharesTracker && !hasValidCoreMatch &&
							TitleSignatureParser.hasStrictSubtitleExtension(pa.primarySig, pb.primarySig)
						) {
							tier1CrosswalkReviewRaw += RawPair(
								idxA = pa.index,
								idxB = pb.index,
								bucket = DuplicateConfidenceBucket.NEEDS_REVIEW,
								reason = "Shared Tracker • Subtitle Differs",
								isEditionVariant = false,
							)
						} else if (isCrosswalkBucket && !sharesTracker && !hasValidCoreMatch) {
							tier1CrosswalkReviewRaw += RawPair(
								idxA = pa.index,
								idxB = pb.index,
								bucket = DuplicateConfidenceBucket.NEEDS_REVIEW,
								reason = "Crosswalk Alias Match",
								isEditionVariant = false,
							)
						} else {
							val reason = if (sharesTracker) "Shared Tracker ID" else "Exact Title Match"
							tier1ExactRaw += RawPair(
								idxA = pa.index,
								idxB = pb.index,
								bucket = DuplicateConfidenceBucket.EXACT_DUPLICATES,
								reason = reason,
								isEditionVariant = false,
							)
						}
					}
				}
			}

			for (group in trackerBuckets.values) evaluateTier1Group(group, isTrackerBucket = true, isCrosswalkBucket = false)
			for (group in coreTitleBuckets.values) evaluateTier1Group(group, isTrackerBucket = false, isCrosswalkBucket = false)
			for (group in masterBuckets.values) evaluateTier1Group(group, isTrackerBucket = false, isCrosswalkBucket = true)
		}

		val editionFlagsByManga = HashMap<Long, Set<EditionFlag>>(prepared.size)
		for (p in prepared) {
			editionFlagsByManga[p.mangaId] = p.primarySig.editionFlags
		}

		val (categoryTitleMap, enabledSourceNames) = withContext(Dispatchers.IO) {
			val cats = favouritesRepository.observeCategories().first().associate { it.id to it.title }
			val enabled = runCatching {
				sourcesRepository.getEnabledSources().mapTo(HashSet()) { it.name }
			}.getOrDefault(emptySet())
			cats to enabled
		}

		val summaryCache = HashMap<Long, DuplicateEntrySummary>()
		val tier1Combined = tier1ExactRaw + tier1EditionRaw
		if (tier1Combined.isNotEmpty()) {
			val tier1Ids = HashSet<Long>(tier1Combined.size * 2).apply {
				for (r in tier1Combined) {
					add(prepared[r.idxA].mangaId)
					add(prepared[r.idxB].mangaId)
				}
			}
			hydrateSummariesBatch(db, tier1Ids, categoryTitleMap, enabledSourceNames, editionFlagsByManga, summaryCache)
		}

		val strategy = settings.duplicateWinnerStrategy
		val mangaIds = prepared.map { it.mangaId }
		val tier1ExactItems = buildPairItems(tier1ExactRaw, mangaIds, summaryCache, strategy, ignoredPairKeys)
		val tier1EditionItems = buildPairItems(tier1EditionRaw, mangaIds, summaryCache, strategy, ignoredPairKeys)

		_snapshot.update {
			it.copy(
				isScanningTier1 = false,
				isScanningTier2 = true,
				exactPairs = tier1ExactItems,
				editionVariantPairs = tier1EditionItems,
				exactPairCount = tier1ExactItems.size,
				editionVariantCount = tier1EditionItems.size,
				lastScanAtMs = System.currentTimeMillis(),
			)
		}

		// --- Tier 2: Rarest-token + character bigram inverted index on Dispatchers.Default ---
		val tier2EditionRaw = ArrayList<RawPair>()
		val tier2ReviewRaw = ArrayList<RawPair>(tier1CrosswalkReviewRaw)
		withContext(Dispatchers.Default) {
			val docFreq = HashMap<String, Int>(prepared.size * 3)
			val compactSlugBuckets = HashMap<String, MutableList<Int>>(prepared.size)
			for (p in prepared) {
				val kind = if (p.isNovel) 'N' else 'M'
				val seenSlugs = HashSet<String>(p.fuzzySigs.size)
				for (sig in p.fuzzySigs) {
					if (sig.compactSlug.length >= 4 && seenSlugs.add(sig.compactSlug)) {
						compactSlugBuckets.getOrPut("$kind:${sig.compactSlug}") { ArrayList(2) }.add(p.index)
					}
					for (tok in sig.wordTokenSet) {
						if (tok.length >= 2) {
							val key = "$kind:$tok"
							docFreq[key] = (docFreq[key] ?: 0) + 1
						}
					}
				}
			}

			val tokenIndex = HashMap<String, MutableList<Int>>(docFreq.size)
			for (p in prepared) {
				val kind = if (p.isNovel) 'N' else 'M'
				val indexedForManga = HashSet<String>(8)
				for (sig in p.fuzzySigs) {
					val tokens = sig.wordTokenSet.filter { it.length >= 2 }
					if (tokens.size >= 2) {
						val totalLen = sig.wordTokenSet.size
						val prefixLen = (totalLen - ceil(MIN_FUZZY_JACCARD * totalLen).toInt() + 1).coerceAtLeast(1)
						val sortedTokens = tokens.sortedWith(
							compareBy<String> { docFreq["$kind:$it"] ?: Int.MAX_VALUE }.thenBy { it },
						)
						var addedRare = 0
						for (tok in sortedTokens) {
							val key = "$kind:$tok"
							val freq = docFreq[key] ?: 0
							if (freq in 2..MAX_TOKEN_BUCKET_SIZE) {
								if (indexedForManga.add(key)) {
									tokenIndex.getOrPut(key) { ArrayList(2) }.add(p.index)
								}
								addedRare++
								if (addedRare >= prefixLen) break
							}
						}
					} else if (sig.compactSlug.length >= 4) {
						// Index 3-char prefix buckets for 1-token / hyphenated / CJK spelling-variant checks
						val slugPrefix = sig.compactSlug.take(3)
						val key = "$kind:pre:$slugPrefix"
						if (indexedForManga.add(key)) {
							tokenIndex.getOrPut(key) { ArrayList(2) }.add(p.index)
						}
					}
				}
			}

			val candidatePairs = HashSet<Long>(256)
			fun evaluateFuzzyPair(idxA: Int, idxB: Int) {
				if (idxA == idxB) return
				val lo = min(idxA, idxB)
				val hi = max(idxA, idxB)
				val pack = (lo.toLong() shl 24) or hi.toLong()
				if (!candidatePairs.add(pack)) return

				val pa = prepared[lo]
				val pb = prepared[hi]
				if (isPairIgnored(pa.mangaId, pb.mangaId)) return
				val idKey = pairKey(pa.mangaId, pb.mangaId)
				if (idKey in seenPairKeys) return

				if (TitleSignatureParser.isHardVeto(pa.isNovel, pb.isNovel, pa.primarySig, pb.primarySig)) {
					return
				}
				if (TitleSignatureParser.hasAuthorConflict(pa.authorTokens, pb.authorTokens)) {
					return
				}

				var bestScore = 0f
				for (sigA in pa.fuzzySigs) {
					for (sigB in pb.fuzzySigs) {
						if (TitleSignatureParser.isHardVeto(pa.isNovel, pb.isNovel, sigA, sigB)) continue
						val j = TitleSignatureParser.wordJaccardAtLeast(sigA, sigB, MIN_FUZZY_JACCARD)
						if (j > bestScore) bestScore = j
						if (bestScore < MIN_FUZZY_JACCARD) {
							val c = TitleSignatureParser.characterSimilarity(sigA, sigB)
							if (c >= MIN_CHAR_FUZZY && c > bestScore) bestScore = c
						}
					}
				}

				if (bestScore < MIN_FUZZY_JACCARD) return
				seenPairKeys.add(idKey)

				val hasEditionDiff = TitleSignatureParser.hasEditionDifference(pa.primarySig, pb.primarySig)
				val pct = (bestScore * 100f).toInt()
				if (hasEditionDiff) {
					tier2EditionRaw += RawPair(
						idxA = lo,
						idxB = hi,
						bucket = DuplicateConfidenceBucket.EDITIONS_VARIANTS,
						reason = "Edition Variant ($pct% Match)",
						isEditionVariant = true,
					)
				} else {
					tier2ReviewRaw += RawPair(
						idxA = lo,
						idxB = hi,
						bucket = DuplicateConfidenceBucket.NEEDS_REVIEW,
						reason = "$pct% Title Match",
						isEditionVariant = false,
					)
				}
			}

			for (group in compactSlugBuckets.values) {
				if (group.size >= 2) {
					val capped = if (group.size > 14) group.subList(0, 14) else group
					for (i in 0 until capped.lastIndex) {
						for (j in (i + 1) until capped.size) {
							evaluateFuzzyPair(capped[i], capped[j])
						}
					}
				}
			}
			for (group in tokenIndex.values) {
				if (group.size in 2..MAX_TOKEN_BUCKET_SIZE) {
					for (i in 0 until group.lastIndex) {
						for (j in (i + 1) until group.size) {
							evaluateFuzzyPair(group[i], group[j])
						}
					}
				}
			}
		}

		val tier2Combined = tier2EditionRaw + tier2ReviewRaw
		if (tier2Combined.isNotEmpty()) {
			val tier2Ids = HashSet<Long>(tier2Combined.size * 2).apply {
				for (r in tier2Combined) {
					val idA = prepared[r.idxA].mangaId
					val idB = prepared[r.idxB].mangaId
					if (idA !in summaryCache) add(idA)
					if (idB !in summaryCache) add(idB)
				}
			}
			if (tier2Ids.isNotEmpty()) {
				hydrateSummariesBatch(db, tier2Ids, categoryTitleMap, enabledSourceNames, editionFlagsByManga, summaryCache)
			}
		}

		val latestStrategy = settings.duplicateWinnerStrategy
		val allEditionItems = tier1EditionItems + buildPairItems(tier2EditionRaw, mangaIds, summaryCache, latestStrategy, ignoredPairKeys)
		val allReviewItems = buildPairItems(tier2ReviewRaw, mangaIds, summaryCache, latestStrategy, ignoredPairKeys)

		lastFingerprint = fingerprint
		lastNovelSourceIds = novelSourceIds
		lastIgnoredSignature = ignoredSig
		_snapshot.value = DuplicateScanSnapshot(
			isScanningTier1 = false,
			isScanningTier2 = false,
			exactPairs = tier1ExactItems,
			editionVariantPairs = allEditionItems,
			needsReviewPairs = allReviewItems,
			exactPairCount = tier1ExactItems.size,
			editionVariantCount = allEditionItems.size,
			needsReviewCount = allReviewItems.size,
			lastScanAtMs = System.currentTimeMillis(),
		)
		completed = true
		} finally {
			if (!completed) {
				_snapshot.update {
					it.copy(
						isScanningTier1 = false,
						isScanningTier2 = false,
					)
				}
			}
		}
	}

	private suspend fun hydrateSummariesBatch(
		db: MangaDatabase,
		mangaIds: Set<Long>,
		categoryTitleMap: Map<Long, String>,
		enabledSourceNames: Set<String>,
		editionFlagsByManga: Map<Long, Set<EditionFlag>>,
		outCache: MutableMap<Long, DuplicateEntrySummary>,
	) = withContext(Dispatchers.IO) {
		val favDao = db.getFavouritesDao()
		val chaptersDao = db.getChaptersDao()
		val historyDao = db.getHistoryDao()
		val localIndexDao = db.getLocalMangaIndexDao()

		val favsByManga = HashMap<Long, org.koitharu.kotatsu.parsers.model.Manga>(mangaIds.size)
		val catIdsByManga = HashMap<Long, MutableSet<Long>>(mangaIds.size)
		val chCountByManga = HashMap<Long, Int>(mangaIds.size)
		val pctByManga = HashMap<Long, Int>(mangaIds.size)
		val downloadedIds = HashSet<Long>(mangaIds.size)

		for (chunk in mangaIds.chunked(SQL_CHUNK_SIZE)) {
			val favRows = favDao.findByIds(chunk)
			for (row in favRows) {
				val mId = row.manga.id
				favsByManga.putIfAbsent(mId, row.toManga())
				val catSet = catIdsByManga.getOrPut(mId) { LinkedHashSet() }
				row.categories.forEach { catSet.add(it.categoryId.toLong()) }
			}
			for (chRow in chaptersDao.countMaxBranchByMangaIds(chunk)) {
				chCountByManga[chRow.mangaId] = chRow.chaptersCount
			}
			for (hRow in historyDao.findPercentByIds(chunk)) {
				pctByManga[hRow.mangaId] = (hRow.percent * 100f).toInt().coerceIn(-1, 100)
			}
			downloadedIds.addAll(localIndexDao.findIndexedMangaIds(chunk))
		}

		for ((mId, manga) in favsByManga) {
			val catNames = catIdsByManga[mId].orEmpty().mapNotNull { categoryTitleMap[it] }
			val cachedFlags = editionFlagsByManga[mId]
				?: TitleSignatureParser.parse(manga.title, manga.tags.map { it.title }).editionFlags
			val broken = manga.source.isBroken
			val isHealthy = manga.source.isLocal ||
				(!broken && (enabledSourceNames.isEmpty() || manga.source.name in enabledSourceNames))
			outCache[mId] = DuplicateEntrySummary(
				manga = manga,
				sourceTitle = manga.source.getTitle(context),
				chaptersCount = chCountByManga[mId] ?: 0,
				progressPercent = pctByManga[mId] ?: -1,
				categoryTitles = catNames,
				editionFlags = cachedFlags,
				isSourceHealthy = isHealthy,
				rating = manga.rating,
				hasLocalDownloads = mId in downloadedIds || manga.source.isLocal,
				isSourceBroken = broken,
			)
		}
	}

	private fun buildPairItems(
		raw: List<RawPair>,
		mangaIds: List<Long>,
		summaryCache: Map<Long, DuplicateEntrySummary>,
		strategy: org.koitharu.kotatsu.core.prefs.DuplicateWinnerStrategy,
		ignoredPairKeys: Set<String>,
	): List<DuplicatePairItem> {
		if (raw.isEmpty()) return emptyList()
		return raw.mapNotNull { candidate ->
			val idA = mangaIds.getOrNull(candidate.idxA) ?: return@mapNotNull null
			val idB = mangaIds.getOrNull(candidate.idxB) ?: return@mapNotNull null
			val minId = min(idA, idB)
			val maxId = max(idA, idB)
			if ("$minId:$maxId" in ignoredPairKeys) return@mapNotNull null
			val sumA = summaryCache[idA] ?: return@mapNotNull null
			val sumB = summaryCache[idB] ?: return@mapNotNull null
			DuplicatePairItem(
				key = "${minId}_$maxId",
				bucket = candidate.bucket,
				reason = candidate.reason,
				first = sumA,
				second = sumB,
				isEditionVariant = candidate.isEditionVariant,
			).orderedBy(strategy)
		}
	}

	private data class LoadBundle(
		val seeds: List<FavouritesDao.DuplicateMangaSeed>,
		val tagsByManga: Map<Long, List<String>>,
		val trackerByManga: Map<Long, Set<Long>>,
		val masterByManga: Map<Long, Long>,
	)

	private companion object {
		const val SQL_CHUNK_SIZE = 900
		const val CACHE_TTL_MS = 15_000L
		const val MAX_TOKEN_BUCKET_SIZE = 80
		const val MIN_FUZZY_JACCARD = 0.82f
		const val MIN_CHAR_FUZZY = 0.88f
	}
}
