package org.koitharu.kotatsu.ai.domain

import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.bookmarks.domain.BookmarksRepository
import org.koitharu.kotatsu.core.model.getLocalizedTitle
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.core.ai.AiPromptVault
import javax.inject.Inject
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
) {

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
		buildQuarantinedContext(
			orderedChapters = orderedChapters,
			currentChapterId = currentChapterId,
			synopsisText = stripHtml(descriptionText?.toString().orEmpty()),
			bookmarkChaptersAndNotes = bookmarkEntries,
			quarantineLocked = quarantineLocked,
		)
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
			val (systemPrompt, userPrompt) = AiPromptVault.buildCharacterCodexPrompt(
				mangaTitle = manga.title,
				entityQuery = trimmed,
				lastReadChapterLabel = contextSlice.quarantinedChapterLabel,
				quarantinedSynopsis = plainSynopsis,
				readChapterTitles = readTitles,
				readBookmarkNotes = contextSlice.quarantinedBookmarkNotes,
			)
			withTimeoutOrNull(18_000L) {
				runCatchingCancellable { aiRouter.generate(systemPrompt, userPrompt, maxTokens = 160).getOrNull() }.getOrNull()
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

	private fun buildOfflineCodexFallback(
		query: String,
		slice: CodexContextSlice,
		plainSynopsis: String,
	): String {
		val matchingChapters = slice.readChapters
			.mapNotNull { ch -> ch.title?.takeIf { it.contains(query, ignoreCase = true) } }
			.takeLast(2)
		val synopsisSentence = plainSynopsis
			.split(Regex("(?<=[.!?])\\s+"))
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
