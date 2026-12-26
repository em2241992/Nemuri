package org.koitharu.kotatsu.ai.domain

import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.koitharu.kotatsu.bookmarks.domain.BookmarksRepository
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.core.ai.AiPromptVault
import org.nemuri.app.core.crosswalk.TitleNormalizer
import java.util.Collections
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

data class CodexContextSlice(
	val readChapters: List<MangaChapter>,
	val quarantinedChapterLabel: String,
	val readChapterCount: Int,
	val quarantinedBookmarkNotes: List<String>,
	val suggestedEntities: List<String>,
)

data class CharacterCodexAnswer(
	val query: String,
	val answerText: String,
	val quarantinedChapterLabel: String,
	val readChapterCount: Int,
	val engineUsed: String,
	val isAiGenerated: Boolean,
)

/**
 * Spoiler-Safe `"Who Is This Again?"` Character & Term Codex use case.
 * Enforces strict read-chapter quarantine via [AiPromptVault.quarantineReadChapters] so unread
 * chapter titles, bookmarks, or future arc facts are never fed into the prompt or quick chips.
 */
@Singleton
class CharacterCodexUseCase @Inject constructor(
	private val bookmarksRepository: BookmarksRepository,
	private val aiRouter: NemuriAiRouter,
	private val settings: AppSettings,
	@BaseHttpClient private val okHttpClientProvider: Provider<OkHttpClient>,
) {

	private val characterRosterCache = Collections.synchronizedMap(
		object : LinkedHashMap<Long, List<String>>(64, 0.75f, true) {
			override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<String>>?): Boolean =
				size > MAX_ROSTER_CACHE_SIZE
		},
	)

	suspend fun prepareContext(
		manga: Manga,
		orderedChapters: List<MangaChapter>,
		currentChapterId: Long?,
		descriptionText: CharSequence? = manga.description,
		quarantineLocked: Boolean = true,
	): CodexContextSlice = withContext(Dispatchers.IO) {
		val bookmarks = runCatchingCancellable {
			bookmarksRepository.observeBookmarks(manga).first()
		}.getOrDefault(emptyList())
		val chapterTitleMap = orderedChapters.associateBy({ it.id }, { ch ->
			ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.number.toInt()}"
		})
		val bookmarkEntries = bookmarks.map { bm ->
			val chLabel = chapterTitleMap[bm.chapterId] ?: "Saved marker"
			bm.chapterId to "$chLabel (p.${bm.page + 1})"
		}
		val slice = buildQuarantinedContext(
			orderedChapters = orderedChapters,
			currentChapterId = currentChapterId,
			synopsisText = stripHtml(descriptionText?.toString().orEmpty()),
			bookmarkChaptersAndNotes = bookmarkEntries,
			quarantineLocked = quarantineLocked,
		)
		val cachedRosterNames = characterRosterCache[manga.id]
			.orEmpty()
			.mapNotNull { line ->
				line.removePrefix("- ").substringBefore(" (").substringBefore(" [").trim().takeIf { it.isNotEmpty() }
			}
		if (cachedRosterNames.isEmpty()) {
			slice
		} else {
			slice.copy(suggestedEntities = (cachedRosterNames + slice.suggestedEntities).distinct().take(8))
		}
	}

	suspend fun lookupEntity(
		manga: Manga,
		query: String,
		orderedChapters: List<MangaChapter>,
		currentChapterId: Long?,
		descriptionText: CharSequence? = manga.description,
		quarantineLocked: Boolean = true,
	): CharacterCodexAnswer = withContext(Dispatchers.IO) {
		val trimmed = query.trim()
		val contextSlice = prepareContext(
			manga = manga,
			orderedChapters = orderedChapters,
			currentChapterId = currentChapterId,
			descriptionText = descriptionText,
			quarantineLocked = quarantineLocked,
		)
		if (trimmed.isBlank()) {
			return@withContext CharacterCodexAnswer(
				query = trimmed,
				answerText = if (quarantineLocked) {
					"Enter a character, faction, ability, or term to get a reminder strictly quarantined up to ${contextSlice.quarantinedChapterLabel}."
				} else {
					"Enter a character, faction, ability, or term to look up across the full series context (spoilers unlocked)."
				},
				quarantinedChapterLabel = contextSlice.quarantinedChapterLabel,
				readChapterCount = contextSlice.readChapterCount,
				engineUsed = if (quarantineLocked) "Spoiler Quarantine Guard" else "Full Series Codex",
				isAiGenerated = false,
			)
		}

		val readTitles = contextSlice.readChapters.mapIndexed { idx, ch ->
			val label = ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.number}"
			"#${idx + 1}: $label"
		}
		val plainSynopsis = stripHtml(descriptionText?.toString().orEmpty())

		val generated = if (aiRouter.isAiEnabled()) {
			val knownRoster = if (settings.isIncognitoModeEnabled(manga.isNsfw)) {
				emptyList()
			} else {
				getOrFetchCanonicalCharacterRoster(
					mangaId = manga.id,
					title = manga.title,
					altTitles = manga.altTitles.toList(),
					isNsfw = manga.isNsfw,
				)
			}
			val (systemPrompt, userPrompt) = AiPromptVault.buildCharacterCodexPrompt(
				mangaTitle = manga.title,
				entityQuery = trimmed,
				lastReadChapterLabel = contextSlice.quarantinedChapterLabel,
				quarantinedSynopsis = plainSynopsis,
				readChapterTitles = readTitles,
				readBookmarkNotes = contextSlice.quarantinedBookmarkNotes,
				knownCharacterRoster = knownRoster,
				canonicalAltTitles = manga.altTitles.toList(),
				quarantineLocked = quarantineLocked,
			)
			withTimeoutOrNull(45_000L) {
				runCatchingCancellable { aiRouter.generate(systemPrompt, userPrompt, maxTokens = 240).getOrNull() }.getOrNull()
			}
		} else {
			null
		}

		val text = generated?.text?.takeIf { it.isNotBlank() }
			?: buildOfflineCodexFallback(trimmed, contextSlice, plainSynopsis)

		CharacterCodexAnswer(
			query = trimmed,
			answerText = text,
			quarantinedChapterLabel = contextSlice.quarantinedChapterLabel,
			readChapterCount = contextSlice.readChapterCount,
			engineUsed = generated?.engineUsed ?: "Local Codex",
			isAiGenerated = generated != null,
		)
	}

	suspend fun getOrFetchCanonicalCharacterRoster(
		mangaId: Long,
		title: String,
		altTitles: List<String> = emptyList(),
		isNsfw: Boolean = false,
	): List<String> {
		if (settings.isIncognitoModeEnabled(isNsfw)) {
			return emptyList()
		}
		synchronized(characterRosterCache) {
			if (characterRosterCache.containsKey(mangaId)) {
				return characterRosterCache[mangaId].orEmpty()
			}
		}
		val fetched = fetchCanonicalCharacterRoster(title, altTitles, isNsfw = isNsfw)
		characterRosterCache[mangaId] = fetched
		return fetched
	}

	suspend fun fetchCanonicalCharacterRoster(
		title: String,
		altTitles: List<String> = emptyList(),
		isNsfw: Boolean = false,
	): List<String> = withContext(Dispatchers.IO) {
		if (settings.isIncognitoModeEnabled(isNsfw)) {
			return@withContext emptyList()
		}
		val candidates = (listOf(title) + altTitles)
			.map { raw -> runCatching { TitleNormalizer.toCleanQuery(raw) }.getOrDefault(raw.trim()) }
			.filter { it.length >= 2 }
			.distinct()
			.take(2)
		if (candidates.isEmpty()) return@withContext emptyList()
		withTimeoutOrNull(ANILIST_ROSTER_TIMEOUT_MS) {
			for (searchTitle in candidates) {
				val roster = runCatchingCancellable { fetchAniListCharacterRoster(searchTitle) }
					.getOrDefault(emptyList())
				if (roster.isNotEmpty()) {
					return@withTimeoutOrNull roster
				}
			}
			emptyList()
		}.orEmpty()
	}

	private fun fetchAniListCharacterRoster(searchTitle: String): List<String> {
		val query = """
			query (${'$'}search: String) {
				Media(search: ${'$'}search, type: MANGA, sort: SEARCH_MATCH) {
					title { romaji english native }
					characters(sort: [ROLE, RELEVANCE, ID], perPage: 12) {
						edges {
							role
							node { name { full native } }
						}
					}
				}
			}
		""".trimIndent()
		val payload = JSONObject().apply {
			put("query", query)
			put("variables", JSONObject().put("search", searchTitle))
		}
		val request = Request.Builder()
			.url("https://graphql.anilist.co")
			.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
			.build()
		val bodyText = okHttpClientProvider.get().newCall(request).execute().use { resp ->
			if (resp.isSuccessful) resp.body.string() else null
		} ?: return emptyList()

		val edges = JSONObject(bodyText)
			.optJSONObject("data")
			?.optJSONObject("Media")
			?.optJSONObject("characters")
			?.optJSONArray("edges") ?: return emptyList()

		return buildList(edges.length()) {
			for (i in 0 until edges.length()) {
				val edge = edges.optJSONObject(i) ?: continue
				val role = edge.optString("role").takeIf(String::isNotBlank) ?: "CHARACTER"
				if (role != "MAIN" && role != "SUPPORTING" && role != "CHARACTER") continue
				val nameObj = edge.optJSONObject("node")?.optJSONObject("name") ?: continue
				val fullName = nameObj.optString("full").trim()
				if (fullName.isEmpty()) continue
				val nativeName = nameObj.optString("native").trim()
				val formatted = if (nativeName.isNotEmpty() && !nativeName.equals(fullName, ignoreCase = true)) {
					"- $fullName ($nativeName) [$role]"
				} else {
					"- $fullName [$role]"
				}
				add(formatted)
			}
		}
	}

	private fun buildOfflineCodexFallback(
		query: String,
		slice: CodexContextSlice,
		plainSynopsis: String,
	): String {
		val matchingChapters = slice.readChapters
			.mapNotNull { ch -> ch.title?.takeIf { it.contains(query, ignoreCase = true) } }
			.takeLast(2)
		val synopsisSentence = plainSynopsis
			.split(SENTENCE_SPLIT_REGEX)
			.firstOrNull { it.contains(query, ignoreCase = true) }

		return when {
			!synopsisSentence.isNullOrBlank() ->
				"$synopsisSentence (Spoiler-quarantined up to ${slice.quarantinedChapterLabel}; configure an AI backend for deeper character syntheses.)"
			matchingChapters.isNotEmpty() ->
				"\"$query\" appears in read milestone(s): ${matchingChapters.joinToString("; ")}. Context remains strictly quarantined at ${slice.quarantinedChapterLabel}."
			else ->
				"No local synopsis match for \"$query\" within chapters read up to ${slice.quarantinedChapterLabel}. Connect an on-device or cloud AI backend to synthesize read context without unread spoilers."
		}
	}

	private fun stripHtml(raw: String): String {
		if (raw.isBlank()) return ""
		if (!raw.contains('<')) return raw.trim()
		return HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
	}

	companion object {

		private const val MAX_ROSTER_CACHE_SIZE = 200
		private const val ANILIST_ROSTER_TIMEOUT_MS = 2_500L
		private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
		private val CAP_ENTITY_REGEX = Regex("""\b([A-Z][a-z]{2,}(?:\s+[A-Z][a-z]{2,})?)\b""")
		private val ENTITY_STOP_WORDS = setOf(
			"Chapter", "Episode", "Volume", "Vol", "Part", "Act", "Prologue", "Epilogue",
			"The", "And", "For", "With", "After", "Before", "When", "Where", "This", "That",
			"From", "Into", "Under", "Over",
		)

		fun buildQuarantinedContext(
			orderedChapters: List<MangaChapter>,
			currentChapterId: Long?,
			synopsisText: String,
			bookmarkChaptersAndNotes: List<Pair<Long, String>>,
			quarantineLocked: Boolean = true,
		): CodexContextSlice {
			val (readChapters, effectiveIdx) = if (quarantineLocked) {
				AiPromptVault.quarantineReadChapters(
					orderedChapters = orderedChapters,
					currentChapterId = currentChapterId,
				)
			} else {
				orderedChapters to orderedChapters.lastIndex.coerceAtLeast(0)
			}
			val lastReadChapter = readChapters.lastOrNull()
			val label = when {
				!quarantineLocked && orderedChapters.isNotEmpty() ->
					"Full Series (${orderedChapters.size} ch, Spoilers Allowed)"
				lastReadChapter != null -> lastReadChapter.title?.takeIf { it.isNotBlank() }
					?: "Ch. ${if (lastReadChapter.number > 0f) lastReadChapter.number.toInt() else (effectiveIdx + 1)}"
				else -> "Synopsis Only"
			}
			val readIds = readChapters.mapTo(HashSet(readChapters.size)) { it.id }
			val quarantinedNotes = bookmarkChaptersAndNotes
				.filter { (chId, _) -> chId in readIds }
				.map { it.second }

			// Suggest entity chips strictly from synopsis + read chapter titles (NEVER unread chapters).
			val chipCandidates = LinkedHashSet<String>()
			val sourcePool = buildList {
				add(synopsisText)
				readChapters.takeLast(20).forEach { ch -> ch.title?.let(::add) }
			}
			for (text in sourcePool) {
				CAP_ENTITY_REGEX.findAll(text).forEach { match ->
					val phrase = match.groupValues[1].trim()
					if (phrase !in ENTITY_STOP_WORDS && phrase.split(' ').none { it in ENTITY_STOP_WORDS }) {
						chipCandidates.add(phrase)
					}
				}
			}

			return CodexContextSlice(
				readChapters = readChapters,
				quarantinedChapterLabel = label,
				readChapterCount = readChapters.size,
				quarantinedBookmarkNotes = quarantinedNotes,
				suggestedEntities = chipCandidates.take(6),
			)
		}
	}
}

private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")
