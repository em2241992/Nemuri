package org.koitharu.kotatsu.ai.domain

import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.toManga
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.core.ai.AiPromptVault
import org.nemuri.app.core.crosswalk.CrosswalkResolver
import java.util.Collections
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class ResonanceParallel(
	val manga: Manga,
	val similarityPercent: Int,
	val sharedTraits: List<String>,
)

data class StoryResonanceResult(
	val matchPercent: Int,
	val analysisText: String,
	val parallels: List<ResonanceParallel>,
	val engineUsed: String,
	val isAiGenerated: Boolean,
)

data class LibraryResonanceHit(
	val manga: Manga,
	val matchPercent: Int,
	val matchedReasons: List<String>,
)

data class ResonanceScoreSummary(
	val matchPercent: Int,
	val topParallelTitle: String?,
	val sharedTraits: List<String>,
)

data class ResonanceCandidate(
	val manga: Manga,
	val normalizedTags: Set<String>,
	val synopsisTokens: Set<String>,
	val tasteWeight: Float = 1f,
)

/**
 * Story Resonance & Natural-Language Library Discovery engine.
 * - Compares any target manga's synopsis, tags, and Crosswalk aliases against the reader's
 *   library & reading history to compute a Resonance % Match + 2-sentence crossover analysis
 *   + 2–3 tappable `Closest Parallels in Library`.
 * - Supports conversational natural-language queries across local library titles
 *   (e.g. `"cozy fantasy with cooking"` or `"deadpan high school gag comedy"`).
 */
@Singleton
class StoryResonanceUseCase @Inject constructor(
	private val databaseProvider: Provider<MangaDatabase>,
	private val favouritesRepository: FavouritesRepository,
	private val historyRepository: HistoryRepository,
	private val crosswalkResolver: CrosswalkResolver,
	private val aiRouter: NemuriAiRouter,
	private val localEmbeddingClient: LocalEmbeddingClient,
) {

	private val candidateCache = Collections.synchronizedMap(
		object : LinkedHashMap<String, ResonanceCandidate>(256, 0.75f, true) {
			override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ResonanceCandidate>?): Boolean =
				size > MAX_CACHED_CANDIDATES
		},
	)

	suspend fun analyzeResonance(
		targetManga: Manga,
		targetDescription: String? = targetManga.description,
	): StoryResonanceResult = withContext(Dispatchers.IO) {
		val candidates = loadLibraryCandidates()
		val targetTags = targetManga.tags.map { it.title }
		val plainSynopsis = stripHtml(targetDescription?.takeIf { it.isNotBlank() } ?: targetManga.description.orEmpty())
		val aliases = runCatchingCancellable {
			crosswalkResolver.expandSearchAliases(targetManga.title, maxAliases = 3)
		}.getOrDefault(emptyList())

		val (matchPercent, parallels) = scoreResonanceAgainstLibrary(
			targetMangaId = targetManga.id,
			targetTitle = targetManga.title,
			targetSynopsis = plainSynopsis,
			targetTags = targetTags,
			libraryCandidates = candidates,
			maxParallels = 3,
		)

		val aiEnabled = aiRouter.isAiEnabled()
		val parallelSnapshots = parallels.map { p ->
			val pTags = p.manga.tags.take(6).joinToString(", ") { it.title }
			val pDesc = stripHtml(p.manga.description.orEmpty()).take(160)
			"${p.manga.title} (${p.similarityPercent}% overlap; traits: ${p.sharedTraits.joinToString(", ")}; tags: $pTags${if (pDesc.isNotBlank()) "; premise: $pDesc" else ""})"
		}

		val generated = if (aiEnabled) {
			val (systemPrompt, userPrompt) = AiPromptVault.buildResonancePrompt(
				targetTitle = targetManga.title,
				targetSynopsis = plainSynopsis,
				targetTags = targetTags,
				targetAliases = aliases,
				topLibrarySnapshots = parallelSnapshots,
				matchPercent = matchPercent,
			)
			withTimeoutOrNull(45_000L) {
				runCatchingCancellable { aiRouter.generate(systemPrompt, userPrompt, maxTokens = 160).getOrNull() }.getOrNull()
			}
		} else {
			null
		}

		val text = generated?.text?.takeIf { it.isNotBlank() }
			?: buildOfflineResonanceSummary(targetManga, matchPercent, parallels)

		StoryResonanceResult(
			matchPercent = matchPercent,
			analysisText = text,
			parallels = parallels,
			engineUsed = generated?.engineUsed ?: "Local Taste Graph (Offline)",
			isAiGenerated = generated != null,
		)
	}

	suspend fun searchLibraryByResonance(
		naturalLanguageQuery: String,
		librarySnapshot: List<Manga>? = null,
	): List<LibraryResonanceHit> = withContext(Dispatchers.IO) {
		val query = naturalLanguageQuery.trim()
		if (query.length < 3) return@withContext emptyList()
		val candidates = if (librarySnapshot != null) {
			buildCandidatesFromSnapshot(librarySnapshot)
		} else {
			loadLibraryCandidates()
		}
		if (candidates.isEmpty()) return@withContext emptyList()

		// Only run LLM trope keyword expansion when a fast/warm backend is ready (never cold-start local LLM on keystrokes).
		var expandedQuery = query
		if (query.contains(' ') && aiRouter.isFastTextBackendAvailable()) {
			val expanded = withTimeoutOrNull(3_500L) {
				runCatchingCancellable {
					aiRouter.generate(
						systemPrompt = "Extract 4 to 6 manga genre/trope keywords matching the user's vibe query. Reply with ONLY comma-separated single keywords.",
						userPrompt = query,
						maxTokens = 40,
					).getOrNull()?.text
				}.getOrNull()
			}
			if (!expanded.isNullOrBlank()) {
				expandedQuery = "$query $expanded"
			}
		}
		val lexicalHits = rankLibraryByNaturalQuery(expandedQuery, candidates, limit = 36)
		if (!localEmbeddingClient.isReady()) {
			return@withContext lexicalHits.take(24)
		}
		val queryVec = localEmbeddingClient.embedQuery(query) ?: return@withContext lexicalHits.take(24)
		val pool = LinkedHashMap<Long, Pair<ResonanceCandidate, LibraryResonanceHit?>>(candidates.size)
		val lexById = lexicalHits.associateBy { it.manga.id }
		// Embed top lexical hits plus up to 64 shelf candidates to keep live search snappy
		for (hit in lexicalHits) {
			val cand = candidates.firstOrNull { it.manga.id == hit.manga.id } ?: continue
			pool[cand.manga.id] = cand to hit
		}
		for (cand in candidates.take(64)) {
			if (cand.manga.id !in pool) {
				pool[cand.manga.id] = cand to lexById[cand.manga.id]
			}
		}
		val blended = ArrayList<LibraryResonanceHit>(pool.size)
		for ((_, pair) in pool) {
			val (cand, lexHit) = pair
			val docSummary = buildString {
				append(cand.manga.title)
				if (cand.normalizedTags.isNotEmpty()) {
					append(" | ")
					append(cand.normalizedTags.joinToString(", "))
				}
				val plainDesc = stripHtml(cand.manga.description.orEmpty()).take(280)
				if (plainDesc.isNotBlank()) {
					append(" | ")
					append(plainDesc)
				}
			}
			val docVec = localEmbeddingClient.embedDocument(docSummary) ?: continue
			val cosSim = LocalEmbeddingClient.cosineSimilarity(queryVec, docVec).coerceIn(0f, 1f)
			val lexNorm = (lexHit?.matchPercent ?: 0) / 100f
			val score = 0.55f * cosSim + 0.45f * lexNorm
			if (score < 0.24f && lexHit == null) continue
			val pct = (score * 100f).roundToInt().coerceIn(14, 99)
			val reasons = lexHit?.matchedReasons?.takeIf { it.isNotEmpty() }
				?: cand.manga.tags.take(3).map { it.title }.ifEmpty { listOf("Semantic Match") }
			blended += LibraryResonanceHit(
				manga = cand.manga,
				matchPercent = pct,
				matchedReasons = reasons,
			)
		}
		if (blended.isEmpty()) lexicalHits.take(24) else blended.sortedByDescending { it.matchPercent }.take(24)
	}

	/**
	 * Lightweight batch scorer for For You / Hub discovery candidates.
	 * Uses local library/history taste graph + optional on-device embedding centroid (zero LLM calls).
	 */
	suspend fun scoreDiscoveryCandidates(candidates: List<Manga>): Map<Long, ResonanceScoreSummary> = withContext(Dispatchers.IO) {
		if (candidates.isEmpty()) return@withContext emptyMap()
		val libraryCandidates = loadLibraryCandidates()
		if (libraryCandidates.isEmpty()) return@withContext emptyMap()

		val tasteCentroid: FloatArray? = if (localEmbeddingClient.isReady()) {
			val anchors = libraryCandidates.sortedByDescending { it.tasteWeight }.take(8)
			var accum: FloatArray? = null
			var weightSum = 0f
			for (anchor in anchors) {
				val doc = buildString {
					append(anchor.manga.title)
					if (anchor.normalizedTags.isNotEmpty()) {
						append(" | ")
						append(anchor.normalizedTags.joinToString(", "))
					}
					val plain = stripHtml(anchor.manga.description.orEmpty()).take(220)
					if (plain.isNotBlank()) {
						append(" | ")
						append(plain)
					}
				}
				val vec = localEmbeddingClient.embedDocument(doc) ?: continue
				val buf = accum ?: FloatArray(vec.size).also { accum = it }
				if (buf.size == vec.size) {
					val w = anchor.tasteWeight
					for (i in vec.indices) {
						buf[i] += vec[i] * w
					}
					weightSum += w
				}
			}
			val finalBuf = accum
			if (finalBuf != null && weightSum > 0f) {
				var normSq = 0.0
				for (i in finalBuf.indices) {
					val v = finalBuf[i] / weightSum
					finalBuf[i] = v
					normSq += (v * v).toDouble()
				}
				val norm = sqrt(normSq).toFloat()
				if (norm > 1e-6f) {
					for (i in finalBuf.indices) finalBuf[i] /= norm
					finalBuf
				} else {
					null
				}
			} else {
				null
			}
		} else {
			null
		}

		val uniqueCandidates = candidates.distinctBy { it.id }.take(80)
		val out = HashMap<Long, ResonanceScoreSummary>(uniqueCandidates.size)
		for (manga in uniqueCandidates) {
			val plainDesc = stripHtml(manga.description.orEmpty()).take(240)
			val tagTitles = manga.tags.map { it.title }
			val (lexPct, parallels) = scoreResonanceAgainstLibrary(
				targetMangaId = manga.id,
				targetTitle = manga.title,
				targetSynopsis = plainDesc,
				targetTags = tagTitles,
				libraryCandidates = libraryCandidates,
				maxParallels = 2,
			)
			val finalPct = if (tasteCentroid != null) {
				val candDoc = buildString {
					append(manga.title)
					if (tagTitles.isNotEmpty()) {
						append(" | ")
						append(tagTitles.joinToString(", "))
					}
					if (plainDesc.isNotBlank()) {
						append(" | ")
						append(plainDesc.take(220))
					}
				}
				val candVec = localEmbeddingClient.embedDocument(candDoc)
				if (candVec != null && candVec.size == tasteCentroid.size) {
					val cosSim = LocalEmbeddingClient.cosineSimilarity(tasteCentroid, candVec).coerceIn(0f, 1f)
					((0.55f * cosSim + 0.45f * (lexPct / 100f)) * 100f).roundToInt().coerceIn(12, 99)
				} else {
					lexPct
				}
			} else {
				lexPct
			}
			val topParallel = parallels.firstOrNull()
			out[manga.id] = ResonanceScoreSummary(
				matchPercent = finalPct,
				topParallelTitle = topParallel?.manga?.title,
				sharedTraits = topParallel?.sharedTraits.orEmpty(),
			)
		}
		out
	}

	/**
	 * Fast Resonance vibe scorer for For You discovery mood chips.
	 * Uses trope synonym expansion + optional on-device embedding similarity (zero LLM calls).
	 */
	suspend fun scoreCandidatesForVibe(
		vibeQuery: String,
		candidates: List<Manga>,
	): Map<Long, Int> = withContext(Dispatchers.IO) {
		val query = vibeQuery.trim()
		if (query.length < 2 || candidates.isEmpty()) return@withContext emptyMap()
		val qTokens = extractFeatureTokens(query)
		if (qTokens.isEmpty()) return@withContext emptyMap()
		val rawQueryWords = query.lowercase(Locale.ROOT)
			.split(FEATURE_TOKEN_SPLIT_REGEX)
			.filter { it.length >= 3 && it !in STOP_WORDS }
			.toSet()

		val uniqueCandidates = candidates.distinctBy { it.id }.take(64)
		val queryVec = if (localEmbeddingClient.isReady()) {
			localEmbeddingClient.embedQuery(query)
		} else {
			null
		}
		val out = HashMap<Long, Int>(uniqueCandidates.size)
		for (manga in uniqueCandidates) {
			val tagTitles = manga.tags.map { it.title }
			val tagSet = tagTitles.mapTo(LinkedHashSet()) { it.trim().lowercase(Locale.ROOT) }
			val plainDesc = stripHtml(manga.description.orEmpty()).take(240)
			val candTokens = extractFeatureTokens("${manga.title} $plainDesc ${tagTitles.joinToString(" ")}")

			val directTagHits = tagSet.count { tag ->
				rawQueryWords.any { w -> tag.contains(w) } || qTokens.any { tok -> tag == tok }
			}
			val directWordHits = candTokens.intersect(rawQueryWords).size
			val tokenOverlap = candTokens.intersect(qTokens).size
			val rawPoints = directTagHits * 3.0f + directWordHits * 2.0f + (tokenOverlap - directWordHits) * 0.9f
			val denom = maxOf(rawQueryWords.size, 3).toFloat() * 1.9f
			val lexNorm = (rawPoints / denom).coerceIn(0f, 1f)

			val blended = if (queryVec != null) {
				val docSummary = buildString {
					append(manga.title)
					if (tagTitles.isNotEmpty()) {
						append(" | ")
						append(tagTitles.joinToString(", "))
					}
					if (plainDesc.isNotBlank()) {
						append(" | ")
						append(plainDesc.take(200))
					}
				}
				val docVec = localEmbeddingClient.embedDocument(docSummary)
				if (docVec != null && docVec.size == queryVec.size) {
					val cosSim = LocalEmbeddingClient.cosineSimilarity(queryVec, docVec).coerceIn(0f, 1f)
					0.55f * cosSim + 0.45f * lexNorm
				} else {
					lexNorm
				}
			} else {
				lexNorm
			}
			val pct = (blended * 100f).roundToInt().coerceIn(0, 99)
			if (pct > 0) {
				out[manga.id] = pct
			}
		}
		out
	}

	private suspend fun loadLibraryCandidates(): List<ResonanceCandidate> {
		val favourites = runCatchingCancellable {
			favouritesRepository.observeAll(ListSortOrder.NEWEST, emptySet(), 300).first()
		}.getOrDefault(emptyList())
		val historyManga = runCatchingCancellable {
			historyRepository.observeAllWithHistory(ListSortOrder.LAST_READ, emptySet(), 200).first()
				.map { it.manga }
		}.getOrDefault(emptyList())
		val merged = LinkedHashMap<Long, Manga>(favourites.size + historyManga.size)
		for (m in favourites) merged[m.id] = m
		for (m in historyManga) merged.putIfAbsent(m.id, m)
		if (merged.isEmpty()) return emptyList()
		return buildCandidatesFromSnapshot(merged.values.toList())
	}

	private suspend fun buildCandidatesFromSnapshot(libraryManga: List<Manga>): List<ResonanceCandidate> {
		val historyMap = runCatchingCancellable {
			historyRepository.observeAllWithHistory(ListSortOrder.LAST_READ, emptySet(), 300).first()
				.associate { it.manga.id to it.history.percent.coerceIn(0f, 1f) }
		}.getOrDefault(emptyMap())

		val missingIds = libraryManga
			.filter { it.tags.isEmpty() || it.description.isNullOrBlank() }
			.map { it.id }
			.distinct()
		val hydratedById = HashMap<Long, Manga>(missingIds.size)
		if (missingIds.isNotEmpty()) {
			val dao = databaseProvider.get().getMangaDao()
			for (chunk in missingIds.chunked(500)) {
				val rows = runCatching { dao.findByIds(chunk) }.getOrDefault(emptyList())
				for (row in rows) {
					hydratedById[row.manga.id] = row.toManga()
				}
			}
		}

		return libraryManga.map { item ->
			val stored = hydratedById[item.id] ?: item
			val pct = historyMap[stored.id] ?: 0f
			val weightKey = "${stored.id}:${stored.tags.size}:${stored.description?.hashCode() ?: 0}:${(pct * 20).toInt()}"
			candidateCache[weightKey]?.let { return@map it }

			val ratingBoost = if (stored.rating > 0f) stored.rating * 0.6f else 0.25f
			val weight = (1f + pct * 0.8f + ratingBoost).coerceIn(0.8f, 2.5f)
			val tagTokens = stored.tags.mapTo(LinkedHashSet()) { it.title.trim().lowercase(Locale.ROOT) }
			val synopsisTokens = extractFeatureTokens(
				listOfNotNull(stored.title, stored.description, stored.tags.joinToString(" ") { it.title }).joinToString(" "),
			)
			ResonanceCandidate(
				manga = stored,
				normalizedTags = tagTokens,
				synopsisTokens = synopsisTokens,
				tasteWeight = weight,
			).also { candidateCache[weightKey] = it }
		}
	}

	private fun buildOfflineResonanceSummary(
		target: Manga,
		matchPercent: Int,
		parallels: List<ResonanceParallel>,
	): String {
		if (parallels.isEmpty()) {
			val tagsText = target.tags.take(3).joinToString(", ") { it.title }.ifBlank { "its core premise" }
			return "${target.title} highlights $tagsText with a $matchPercent% baseline affinity to your reading shelf. Save a few favorites or enable an AI engine for deeper narrative crossover breakdowns."
		}
		val topNames = parallels.take(2).joinToString(" & ") { it.manga.title }
		val shared = parallels.flatMap { it.sharedTraits }.distinct().take(3).joinToString(", ").ifBlank { "shared pacing and mood" }
		return "${target.title} resonates closely with $topNames through $shared ($matchPercent% taste match). Expect familiar character chemistry and tonal momentum aligned with your highest-read shelf picks."
	}

	private fun stripHtml(raw: String): String {
		if (raw.isBlank()) return ""
		if (!raw.contains('<')) return raw.trim()
		return HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
	}

	companion object {

		private const val MAX_CACHED_CANDIDATES = 1_000
		private val FEATURE_TOKEN_SPLIT_REGEX = Regex("""[^\p{L}\p{Nd}]+""")

		private val STOP_WORDS = setOf(
			"the", "and", "for", "with", "that", "this", "from", "into", "when", "where", "who",
			"what", "about", "after", "before", "their", "there", "have", "been", "they", "them",
			"story", "series", "manga", "novel", "find", "like", "just", "only", "more", "some",
		)

		private val TROPE_SYNONYMS: Map<String, Set<String>> = mapOf(
			"cozy" to setOf("slice", "life", "iyashikei", "relaxing", "warm", "wholesome", "healing", "calm", "gentle", "comfy"),
			"wholesome" to setOf("cozy", "healing", "warm", "sweet", "heartwarming", "fluff", "slice", "iyashikei"),
			"healing" to setOf("cozy", "iyashikei", "wholesome", "gentle", "relaxing", "peaceful"),
			"cooking" to setOf("food", "gourmet", "culinary", "kitchen", "recipe", "restaurant", "chef", "bake", "meal", "cafe"),
			"food" to setOf("cooking", "gourmet", "culinary", "kitchen", "recipe", "meal", "baking"),
			"gag" to setOf("comedy", "parody", "absurd", "humor", "funny", "deadpan", "slapstick", "hilarious"),
			"comedy" to setOf("gag", "humor", "funny", "parody", "deadpan", "romcom", "hilarious"),
			"deadpan" to setOf("comedy", "gag", "stoic", "dry", "absurd", "quirky"),
			"high" to setOf("school", "academy", "student", "classroom", "campus"),
			"school" to setOf("high", "academy", "student", "club", "campus", "youth", "classroom"),
			"academy" to setOf("school", "magic", "student", "training", "dorm", "campus"),
			"fantasy" to setOf("magic", "dungeon", "adventure", "isekai", "kingdom", "monster", "guild", "sword", "sorcery"),
			"isekai" to setOf("reincarnation", "reincarnated", "transported", "summoned", "fantasy", "cheat", "villainess", "another"),
			"reincarnation" to setOf("isekai", "reborn", "regression", "second", "past", "villainess"),
			"regression" to setOf("regressor", "rewind", "time", "loop", "second", "returner", "reset"),
			"time" to setOf("loop", "regression", "rewind", "chronicle", "future", "past"),
			"loop" to setOf("time", "regression", "repeat", "rewind"),
			"murim" to setOf("martial", "arts", "wuxia", "xianxia", "cultivation", "sect", "qi", "sword"),
			"martial" to setOf("murim", "arts", "wuxia", "fighting", "cultivation", "combat", "tournament"),
			"cultivation" to setOf("xianxia", "murim", "immortal", "sect", "qi", "martial"),
			"villainess" to setOf("otome", "isekai", "noble", "royalty", "revenge", "prince", "engagement"),
			"otome" to setOf("villainess", "romance", "noble", "duke", "royal", "josei", "shoujo"),
			"tower" to setOf("hunter", "climber", "floor", "dungeon", "system", "player", "gate"),
			"dungeon" to setOf("hunter", "gate", "tower", "guild", "raid", "boss", "system", "monster"),
			"hunter" to setOf("dungeon", "gate", "awakened", "guild", "monster", "necromancer", "rank"),
			"system" to setOf("leveling", "status", "window", "skill", "hunter", "litrpg", "player"),
			"necromancer" to setOf("undead", "shadow", "hunter", "dungeon", "summon", "dark"),
			"overpowered" to setOf("strongest", "cheat", "broken", "op", "genius", "invincible"),
			"revenge" to setOf("betrayal", "vengeance", "payback", "edgy", "dark", "banished"),
			"dark" to setOf("tragedy", "psychological", "horror", "gritty", "thriller", "seinen", "mystery", "bleak"),
			"noir" to setOf("detective", "crime", "mystery", "gritty", "cyberpunk", "mafia", "thriller"),
			"psychological" to setOf("mind", "thriller", "mystery", "trauma", "dark", "manipulative", "seinen"),
			"horror" to setOf("gore", "supernatural", "ghost", "cursed", "survival", "scary", "monster", "thriller"),
			"survival" to setOf("apocalypse", "zombie", "death", "game", "despair", "island", "pandemic"),
			"apocalypse" to setOf("post", "survival", "zombie", "ruins", "wasteland", "end"),
			"cyberpunk" to setOf("scifi", "android", "hacker", "neon", "dystopia", "augment", "future"),
			"mecha" to setOf("robot", "mech", "pilot", "gundam", "scifi", "colony", "kaiju"),
			"romance" to setOf("love", "couple", "shoujo", "crush", "sweet", "relationship", "romcom"),
			"romcom" to setOf("romance", "comedy", "crush", "school", "fluff", "dating"),
			"yuri" to setOf("gl", "girls", "romance", "shoujo", "ai"),
			"bl" to setOf("yaoi", "boys", "romance", "shounen", "ai"),
			"harem" to setOf("polygamy", "romance", "fantasy", "ecchi"),
			"mystery" to setOf("detective", "investigation", "secret", "crime", "suspense", "thriller", "clue"),
			"sports" to setOf("team", "tournament", "championship", "coach", "match", "athlete", "basketball", "soccer"),
			"music" to setOf("band", "idol", "guitar", "concert", "song", "orchestra"),
			"historical" to setOf("samurai", "kingdom", "dynasty", "war", "medieval", "period", "ancient"),
			"samurai" to setOf("katana", "historical", "sword", "edo", "ronin", "action"),
			"vampire" to setOf("blood", "immortal", "gothic", "supernatural", "night"),
			"demon" to setOf("devil", "maou", "monster", "magic", "exorcist", "supernatural"),
			"exorcist" to setOf("spirit", "curse", "ghost", "demon", "supernatural", "shrine"),
			"craft" to setOf("smith", "blacksmith", "alchemy", "merchant", "atelier", "building"),
			"merchant" to setOf("trade", "economy", "guild", "money", "travel", "caravan"),
			"seinen" to setOf("mature", "dark", "psychological", "drama", "adult"),
			"drama" to setOf("emotional", "tragedy", "conflict", "family", "coming"),
			"action" to setOf("battle", "fight", "combat", "martial", "shounen", "adventure"),
			"adventure" to setOf("journey", "quest", "travel", "explore", "fantasy", "world"),
			"slice" to setOf("cozy", "everyday", "iyashikei", "daily", "life", "relaxing"),
			"life" to setOf("slice", "everyday", "daily", "cozy", "iyashikei", "workplace"),
			"office" to setOf("workplace", "adult", "coworker", "salaryman", "romance"),
			"medical" to setOf("doctor", "surgeon", "clinic", "hospital", "apothecary", "healing"),
			"apothecary" to setOf("herbalist", "poison", "medicine", "mystery", "palace", "alchemy"),
			"villain" to setOf("antihero", "antagonist", "evil", "dark", "mastermind"),
		)

		fun extractFeatureTokens(text: String): Set<String> {
			if (text.isBlank()) return emptySet()
			val rawWords = text.lowercase(Locale.ROOT)
				.split(FEATURE_TOKEN_SPLIT_REGEX)
				.filter { it.length >= 3 && it !in STOP_WORDS }
			val out = LinkedHashSet<String>(rawWords.size * 2)
			for (w in rawWords) {
				out.add(w)
				TROPE_SYNONYMS[w]?.let(out::addAll)
			}
			return out
		}

		fun scoreResonanceAgainstLibrary(
			targetMangaId: Long,
			targetTitle: String,
			targetSynopsis: String,
			targetTags: List<String>,
			libraryCandidates: List<ResonanceCandidate>,
			maxParallels: Int = 3,
		): Pair<Int, List<ResonanceParallel>> {
			val filtered = libraryCandidates.filter { it.manga.id != targetMangaId }
			if (filtered.isEmpty()) return 50 to emptyList()

			val targetTagSet = targetTags.mapTo(LinkedHashSet()) { it.trim().lowercase(Locale.ROOT) }
			val targetTokens = extractFeatureTokens("$targetTitle $targetSynopsis ${targetTags.joinToString(" ")}")

			val scored = ArrayList<ResonanceParallel>(filtered.size)
			for (cand in filtered) {
				val sharedTags = cand.normalizedTags.intersect(targetTagSet)
				val sharedTokens = cand.synopsisTokens.intersect(targetTokens)
				val tagDenom = sqrt((maxOf(targetTagSet.size, 1) * maxOf(cand.normalizedTags.size, 1)).toDouble()).coerceAtLeast(1.0)
				val tokDenom = sqrt((maxOf(targetTokens.size, 1) * maxOf(cand.synopsisTokens.size, 1)).toDouble()).coerceAtLeast(1.0)

				val tagScore = (sharedTags.size / tagDenom).toFloat()
				val tokScore = (sharedTokens.size / tokDenom).toFloat()
				val rawSim = ((tagScore * 0.58f + tokScore * 0.42f) * (0.85f + 0.15f * cand.tasteWeight))
				val simPct = (rawSim * 100f).roundToInt().coerceIn(8, 99)

				val sharedTraits = (sharedTags.map { it.replaceFirstChar { ch -> ch.uppercaseChar() } } +
					sharedTokens.filterNot { it in sharedTags }.take(3).map { it.replaceFirstChar { ch -> ch.uppercaseChar() } })
					.distinct()
					.take(4)

				if (sharedTags.isNotEmpty() || sharedTokens.size >= 2) {
					scored += ResonanceParallel(
						manga = cand.manga,
						similarityPercent = simPct,
						sharedTraits = sharedTraits,
					)
				}
			}

			// Graceful fallback when library titles have sparse tags/descriptions:
			// surface single-token or top-weighted shelf anchors instead of an empty parallels row.
			if (scored.isEmpty()) {
				for (cand in filtered.sortedByDescending { it.tasteWeight }.take(maxParallels)) {
					val sharedTok = cand.synopsisTokens.intersect(targetTokens)
					val fallbackTraits = if (sharedTok.isNotEmpty()) {
						sharedTok.take(2).map { it.replaceFirstChar { ch -> ch.uppercaseChar() } }
					} else {
						cand.manga.tags.take(2).map { it.title }
					}
					val fallbackPct = (24 + (sharedTok.size * 12) + (cand.tasteWeight * 6f).roundToInt()).coerceIn(18, 62)
					scored += ResonanceParallel(
						manga = cand.manga,
						similarityPercent = fallbackPct,
						sharedTraits = fallbackTraits,
					)
				}
			}

			val sorted = scored.sortedByDescending { it.similarityPercent }
			val top = sorted.take(min(maxParallels, sorted.size))
			val overall = if (top.isNotEmpty()) {
				val weightedAvg = top.mapIndexed { idx, p -> p.similarityPercent * (top.size - idx) }.sum()
				val denom = (1..top.size).sum().coerceAtLeast(1)
				(weightedAvg / denom).coerceIn(18, 98)
			} else {
				24
			}
			return overall to top
		}

		fun rankLibraryByNaturalQuery(
			naturalQuery: String,
			libraryCandidates: List<ResonanceCandidate>,
			limit: Int = 24,
		): List<LibraryResonanceHit> {
			val qTokens = extractFeatureTokens(naturalQuery)
			if (qTokens.isEmpty() || libraryCandidates.isEmpty()) return emptyList()
			val rawQueryWords = naturalQuery.lowercase(Locale.ROOT)
				.split(FEATURE_TOKEN_SPLIT_REGEX)
				.filter { it.length >= 3 && it !in STOP_WORDS }
				.toSet()

			val hits = ArrayList<LibraryResonanceHit>()
			for (cand in libraryCandidates) {
				val directTagHits = cand.normalizedTags.filter { tag ->
					rawQueryWords.any { w -> tag.contains(w) } || qTokens.any { tok -> tag == tok }
				}
				val tokenOverlap = cand.synopsisTokens.intersect(qTokens)
				val directWordHits = cand.synopsisTokens.intersect(rawQueryWords)

				val rawPoints = directTagHits.size * 3.0f + directWordHits.size * 2.2f + (tokenOverlap.size - directWordHits.size) * 1.0f
				if (rawPoints <= 0f) continue

				val denom = maxOf(rawQueryWords.size, 2).toFloat() * 2.4f
				val pct = ((rawPoints / denom).coerceIn(0f, 1f) * 95f * (0.9f + 0.1f * cand.tasteWeight))
					.roundToInt()
					.coerceIn(12, 99)

				val reasons = (directTagHits + directWordHits + tokenOverlap)
					.map { it.replaceFirstChar { ch -> ch.uppercaseChar() } }
					.distinct()
					.take(3)

				hits += LibraryResonanceHit(
					manga = cand.manga,
					matchPercent = pct,
					matchedReasons = reasons,
				)
			}
			return hits.sortedByDescending { it.matchPercent }.take(limit)
		}
	}
}
