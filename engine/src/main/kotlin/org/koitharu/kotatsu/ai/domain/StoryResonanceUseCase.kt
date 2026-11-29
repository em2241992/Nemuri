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
) {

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

		// Optional fast LLM trope keyword expansion when AI is available; degrades cleanly offline.
		var expandedQuery = query
		if (aiRouter.isAiEnabled() && query.contains(' ')) {
			val expanded = withTimeoutOrNull(1_600L) {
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
		rankLibraryByNaturalQuery(expandedQuery, candidates, limit = 24)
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

		val dao = databaseProvider.get().getMangaDao()
		return libraryManga.map { item ->
			val stored = if (item.tags.isEmpty() || item.description.isNullOrBlank()) {
				runCatching { dao.find(item.id)?.toManga() }.getOrNull() ?: item
			} else {
				item
			}
			val pct = historyMap[stored.id] ?: 0f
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
			)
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

		private val STOP_WORDS = setOf(
			"the", "and", "for", "with", "that", "this", "from", "into", "when", "where", "who",
			"what", "about", "after", "before", "their", "there", "have", "been", "they", "them",
			"story", "series", "manga", "novel", "find", "like", "just", "only", "more", "some",
		)

		private val TROPE_SYNONYMS: Map<String, Set<String>> = mapOf(
			"cozy" to setOf("slice", "life", "iyashikei", "relaxing", "warm", "wholesome", "healing", "calm", "gentle"),
			"cooking" to setOf("food", "gourmet", "culinary", "kitchen", "recipe", "restaurant", "chef", "bake", "meal"),
			"gag" to setOf("comedy", "parody", "absurd", "humor", "funny", "deadpan", "slapstick"),
			"comedy" to setOf("gag", "humor", "funny", "parody", "deadpan", "romcom"),
			"deadpan" to setOf("comedy", "gag", "stoic", "dry", "absurd", "quirky"),
			"high" to setOf("school", "academy", "student", "classroom", "campus"),
			"school" to setOf("high", "academy", "student", "club", "campus", "youth"),
			"fantasy" to setOf("magic", "dungeon", "adventure", "isekai", "kingdom", "monster", "guild", "sword"),
			"dark" to setOf("tragedy", "psychological", "horror", "gritty", "thriller", "seinen", "mystery"),
			"romance" to setOf("love", "couple", "shoujo", "crush", "sweet", "relationship"),
			"mystery" to setOf("detective", "investigation", "secret", "crime", "suspense", "thriller"),
		)

		fun extractFeatureTokens(text: String): Set<String> {
			if (text.isBlank()) return emptySet()
			val rawWords = text.lowercase(Locale.ROOT)
				.split(Regex("""[^\p{L}\p{Nd}]+"""))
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
				.split(Regex("""[^\p{L}\p{Nd}]+"""))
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
