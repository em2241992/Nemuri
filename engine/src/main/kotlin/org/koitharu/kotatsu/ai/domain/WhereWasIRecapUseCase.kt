package org.koitharu.kotatsu.ai.domain

import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.ai.data.MangaAiRecapDao
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.bookmarks.domain.BookmarksRepository
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.local.data.isEpub
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.core.ai.AiPromptVault
import org.nemuri.app.core.ai.WhereWasICacheStore
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
class WhereWasIRecapUseCase @Inject constructor(
	private val db: MangaDatabase,
	private val aiRouter: NemuriAiRouter,
	private val settings: AppSettings,
	private val mangaRepositoryFactoryProvider: Provider<MangaRepository.Factory>,
	private val cacheStore: WhereWasICacheStore,
	private val characterCodexUseCaseProvider: Provider<CharacterCodexUseCase>,
	private val bookmarksRepositoryProvider: Provider<BookmarksRepository>,
) {

	private val depthMemoryCache = java.util.concurrent.ConcurrentHashMap<String, MangaAiRecapEntity>()

	private suspend fun safeUpsertRecap(dao: MangaAiRecapDao, entity: MangaAiRecapEntity) {
		if (db.getMangaDao().contains(entity.mangaId)) {
			runCatching { dao.upsert(entity) }
		}
	}

	private fun cacheKey(mangaId: Long, chapterId: Long, readCount: Int, depth: RecapDepth): String =
		"$mangaId:$chapterId:$readCount:${depth.key}"

	private fun isStaleDeletedLocalLabel(engineUsed: String): Boolean {
		if (aiRouter.hasReadyLocalModel()) return false
		val lower = engineUsed.lowercase()
		return lower.startsWith("local ") || ".litertlm" in lower || ".gguf" in lower
	}

	fun observeCached(mangaId: Long): Flow<MangaAiRecapEntity?> =
		db.getMangaAiRecapDao().observe(mangaId)

	suspend fun clearCache(mangaId: Long) = withContext(Dispatchers.IO) {
		val prefix = "$mangaId:"
		depthMemoryCache.keys.removeAll { it.startsWith(prefix) }
		cacheStore.invalidateManga(mangaId)
		db.getMangaAiRecapDao().delete(mangaId)
	}

	suspend fun clearAllCaches() = withContext(Dispatchers.IO) {
		depthMemoryCache.clear()
		cacheStore.clearAll()
		db.getMangaAiRecapDao().deleteAll()
	}

	fun getCachedForDepth(
		mangaId: Long,
		chapterId: Long,
		readCount: Int,
		depth: RecapDepth,
	): MangaAiRecapEntity? {
		val key = "${cacheKey(mangaId, chapterId, readCount, depth)}|true|"
		val memCached = depthMemoryCache[key]
		if (memCached != null) {
			if (isStaleDeletedLocalLabel(memCached.engineUsed)) {
				depthMemoryCache.remove(key)
			} else {
				return memCached
			}
		}
		val diskCached = cacheStore.get(
			mangaId = mangaId,
			lastReadChapterId = chapterId,
			isDetailed = depth == RecapDepth.DETAILED,
		) ?: return null
		if (isStaleDeletedLocalLabel(diskCached.engineUsed) || (!diskCached.isAiGenerated && aiRouter.isAiEnabled())) {
			cacheStore.remove(mangaId, chapterId, depth == RecapDepth.DETAILED)
			return null
		}
		depthMemoryCache[key] = diskCached
		return diskCached
	}

	suspend fun generateRecap(
		manga: Manga,
		orderedChapters: List<MangaChapter>,
		currentChapterId: Long?,
		descriptionText: CharSequence? = manga.description,
		forceRefresh: Boolean = false,
		depthOverride: RecapDepth? = null,
		quarantineLocked: Boolean = true,
		focusQuery: String = "",
	): MangaAiRecapEntity = withContext(Dispatchers.IO) {
		val depth = depthOverride ?: RecapDepth.fromKey(settings.aiRecapDepth)
		val cleanFocus = focusQuery.trim()
		val isIncognitoActive = settings.isIncognitoModeEnabled
		val allowPersistentRead = quarantineLocked && cleanFocus.isEmpty()
		val useDefaultPersistentCache = allowPersistentRead && !isIncognitoActive
		val dao = db.getMangaAiRecapDao()
		val rawIndex = currentChapterId?.let { id -> orderedChapters.indexOfFirst { it.id == id } } ?: -1
		// STRICT SPOILER QUARANTINE when locked: never inspect or pass any chapter after effectiveIndex.
		val (readChapters, effectiveIndex) = if (quarantineLocked) {
			AiPromptVault.quarantineReadChapters(
				orderedChapters = orderedChapters,
				currentChapterId = currentChapterId,
			)
		} else {
			orderedChapters to orderedChapters.lastIndex.coerceAtLeast(0)
		}
		val currentChapter = when {
			effectiveIndex in orderedChapters.indices -> orderedChapters[effectiveIndex]
			currentChapterId != null -> orderedChapters.firstOrNull()
			else -> null
		}
		val targetChapterId = if (rawIndex >= 0) {
			currentChapter?.id ?: 0L
		} else {
			currentChapterId ?: currentChapter?.id ?: 0L
		}
		val readCount = readChapters.size

		// Sanitize deleted local .litertlm models before checking cache or generating
		aiRouter.sanitizeDeletedLocalModel()

		val memKey = "${cacheKey(manga.id, targetChapterId, readCount, depth)}|$quarantineLocked|$cleanFocus"
		val isDetailed = depth == RecapDepth.DETAILED
		if (!forceRefresh) {
			depthMemoryCache[memKey]?.let { memCached ->
				if (!isStaleDeletedLocalLabel(memCached.engineUsed) &&
					(memCached.isAiGenerated || !aiRouter.isAiEnabled())
				) {
					if (useDefaultPersistentCache) {
						cacheStore.put(memCached, isDetailed)
						safeUpsertRecap(dao, memCached)
					}
					return@withContext memCached
				} else {
					depthMemoryCache.remove(memKey)
				}
			}
			if (useDefaultPersistentCache) {
				cacheStore.get(manga.id, targetChapterId, isDetailed)?.let { storeCached ->
					if (!isStaleDeletedLocalLabel(storeCached.engineUsed) &&
						(storeCached.isAiGenerated || !aiRouter.isAiEnabled())
					) {
						depthMemoryCache[memKey] = storeCached
						safeUpsertRecap(dao, storeCached)
						return@withContext storeCached
					} else {
						cacheStore.remove(manga.id, targetChapterId, isDetailed)
					}
				}
			}
		}

		val existing = if (allowPersistentRead) dao.find(manga.id) else null
		val hasCurrentVersionInStore = cacheStore.peek(manga.id, targetChapterId, isDetailed = isDetailed) != null
		if (!forceRefresh &&
			existing != null &&
			existing.lastChapterId == targetChapterId &&
			existing.chaptersReadCount == readCount &&
			existing.parsedDepth() == depth &&
			(hasCurrentVersionInStore || !existing.isAiGenerated) &&
			!isStaleDeletedLocalLabel(existing.engineUsed) &&
			(existing.isAiGenerated || !aiRouter.isAiEnabled())
		) {
			depthMemoryCache[memKey] = existing
			cacheStore.put(existing, isDetailed, persistToDisk = !isIncognitoActive)
			return@withContext existing
		}

		val premiseLimit = if (depth == RecapDepth.BRIEF) MAX_BRIEF_PREMISE_CHARS else MAX_DETAILED_PREMISE_CHARS
		val titleLimit = if (depth == RecapDepth.BRIEF) MAX_BRIEF_CHAPTER_TITLES else MAX_DETAILED_CHAPTER_TITLES
		val genreLimit = if (depth == RecapDepth.BRIEF) 6 else 12

		val premisePlain = htmlToPlain(descriptionText?.toString().orEmpty()).take(premiseLimit)
		val recentSlice = readChapters.takeLast(titleLimit)
		val recentTitles = recentSlice.mapIndexed { idx, ch ->
			val baseIndex = (readCount - recentSlice.size) + idx + 1
			"#$baseIndex: ${ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.number}"}"
		}
		val milestoneChapters = sampleReadMilestones(
			readChapters = readChapters,
			maxItems = if (depth == RecapDepth.BRIEF) 6 else 15,
		)
		val cleanChapterLabels = milestoneChapters.map { ch ->
			formatMilestoneLabel(ch)
		}
		val informativeCount = milestoneChapters.count { isInformativeChapterTitle(it) }
		val chapterTitleSignal = when {
			milestoneChapters.isEmpty() -> "No read chapters yet"
			informativeCount == 0 -> "Chapter titles are numbered only"
			informativeCount == milestoneChapters.size -> "Named arc/chapter titles"
			else -> "Mixed named and numbered chapters"
		}

		val isProse = manga.source.isNovelSource || manga.isEpub
		val includeExcerpt = isProse && settings.isAiIncludeNovelExcerpt &&
			(depth == RecapDepth.DETAILED || premisePlain.isBlank())
		val novelExcerpt = if (includeExcerpt && currentChapter != null) {
			loadReadChapterExcerpt(
				chapter = currentChapter,
				maxChars = if (depth == RecapDepth.BRIEF) MAX_BRIEF_EXCERPT_CHARS else MAX_DETAILED_EXCERPT_CHARS,
			)
		} else {
			""
		}

		val lastReadChapterTitle = if (!quarantineLocked && orderedChapters.isNotEmpty()) {
			"Full Series (${orderedChapters.size} chapters, Spoilers Allowed)"
		} else {
			currentChapter?.let { ch ->
				ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.number}"
			} ?: if (readCount > 0) "Chapter $readCount" else "Chapter 1"
		}

		val recentFiveChapters = readChapters.takeLast(5).mapIndexed { idx, ch ->
			val chNum = if (ch.number > 0f) {
				if (ch.number % 1f == 0f) ch.number.toInt().toString() else ch.number.toString()
			} else {
				((readCount - readChapters.takeLast(5).size) + idx + 1).toString()
			}
			val cleanTitle = ch.title?.trim()?.takeIf { it.isNotEmpty() }
			if (cleanTitle != null && !cleanTitle.contains("Chapter $chNum", ignoreCase = true)) {
				"Ch. $chNum ($cleanTitle)"
			} else {
				cleanTitle ?: "Ch. $chNum"
			}
		}

		val aiResult = if (aiRouter.isAiEnabled()) {
			val spoilerRule = if (quarantineLocked) {
				"NEVER reveal, foreshadow, or hint at anything occurring after $lastReadChapterTitle."
			} else {
				"Full-series context is unlocked by the user (spoilers allowed when summarizing available milestones)."
			}
			val focusClause = if (cleanFocus.isNotBlank()) {
				" Focus specifically on: \"$cleanFocus\"."
			} else {
				""
			}

			val characterRoster = runCatchingCancellable {
				withTimeoutOrNull(ROSTER_FETCH_TIMEOUT_MS) {
					characterCodexUseCaseProvider.get().getOrFetchCanonicalCharacterRoster(
						mangaId = manga.id,
						title = manga.title,
						altTitles = manga.altTitles.toList(),
						isNsfw = manga.isNsfw,
					)
				}
			}.getOrNull().orEmpty()

			val history = runCatchingCancellable { db.getHistoryDao().find(manga.id) }.getOrNull()
			val checkpointMeta = buildCheckpointMeta(
				lastReadChapterTitle = lastReadChapterTitle,
				currentChapter = currentChapter,
				readCount = readCount,
				totalCount = orderedChapters.size,
				historyPage = history?.page,
				historyPercent = history?.percent,
				historyUpdatedAt = history?.updatedAt,
			)

			val readChapterIds = readChapters.mapTo(HashSet(readChapters.size)) { it.id }
			val chapterLabelById = readChapters.associateBy({ it.id }, { formatMilestoneLabel(it) })
			val bookmarkNotes = runCatchingCancellable {
				bookmarksRepositoryProvider.get().observeBookmarks(manga).first()
					.asSequence()
					.filter { it.chapterId in readChapterIds }
					.take(4)
					.map { bm ->
						val chLabel = chapterLabelById[bm.chapterId] ?: "Chapter"
						"$chLabel (p.${bm.page + 1})"
					}
					.toList()
			}.getOrDefault(emptyList())

			val narrativeStorySheet = buildNarrativeStorySheet(
				manga = manga,
				premisePlain = premisePlain,
				genreLimit = genreLimit,
				readCount = readCount,
				totalCount = orderedChapters.size,
				currentChapter = currentChapter,
				lastReadChapterTitle = lastReadChapterTitle,
				cleanChapterLabels = cleanChapterLabels,
				characterRoster = characterRoster,
				novelExcerpt = novelExcerpt,
			)

			val (systemPrompt, rawUserPrompt) = AiPromptVault.buildWhereWasIPrompt(
				mangaTitle = manga.title,
				lastReadChapterLabel = lastReadChapterTitle,
				narrativeStorySheet = narrativeStorySheet,
				recentReadChapters = recentFiveChapters,
				isDetailed = isDetailed,
				spoilerRule = spoilerRule,
				focusClause = focusClause,
				characterRoster = characterRoster,
				altTitles = manga.altTitles.toList(),
				authors = manga.authors.filter { it.isNotBlank() }.joinToString(", "),
				tags = manga.tags.take(genreLimit).mapNotNull { it.title.trim().takeIf(String::isNotEmpty) },
				premisePlain = premisePlain,
				checkpointMeta = checkpointMeta,
				chapterTitleSignal = chapterTitleSignal,
				bookmarkNotes = bookmarkNotes,
				groundedSnippets = novelExcerpt,
				readMilestones = cleanChapterLabels,
			)

			val recapTimeoutMs = if (depth == RecapDepth.BRIEF) RECAP_BRIEF_TIMEOUT_MS else RECAP_DETAILED_TIMEOUT_MS
			withTimeoutOrNull(recapTimeoutMs) {
				runCatchingCancellable {
					aiRouter.summarizeRecap(
						systemPrompt = systemPrompt,
						userPrompt = rawUserPrompt,
						articleText = narrativeStorySheet,
						maxTokens = if (depth == RecapDepth.BRIEF) 160 else 400,
						recapDepth = depth,
					).getOrNull()
				}.getOrNull()
			}
		} else {
			null
		}

		if (aiResult != null) {
			val sanitizedText = AiPromptVault.sanitizeRecapOutput(aiResult.text, isDetailed)
				.ifBlank { aiResult.text.trim() }
			val entity = MangaAiRecapEntity(
				mangaId = manga.id,
				lastChapterId = targetChapterId,
				chaptersReadCount = readCount,
				summaryText = sanitizedText,
				engineUsed = MangaAiRecapEntity.encodeEngineWithDepth(aiResult.engineUsed, depth),
				isAiGenerated = true,
				updatedAt = System.currentTimeMillis(),
			)
			depthMemoryCache[memKey] = entity
			if (useDefaultPersistentCache) {
				cacheStore.put(entity, isDetailed, persistToDisk = true)
				safeUpsertRecap(dao, entity)
			}
			return@withContext entity
		}

		// Honest non-AI fallback ("Reading Trail") when AI is off or unavailable;
		// never overwrite a valid cached AI recap for the same stopping point & depth.
		if (allowPersistentRead &&
			existing != null &&
			existing.isAiGenerated &&
			existing.lastChapterId == targetChapterId &&
			existing.parsedDepth() == depth &&
			!isStaleDeletedLocalLabel(existing.engineUsed) &&
			!forceRefresh
		) {
			depthMemoryCache[memKey] = existing
			return@withContext existing
		}

		val trailText = buildReadingTrail(
			premisePlain = premisePlain,
			readCount = readCount,
			totalCount = orderedChapters.size,
			currentChapter = currentChapter,
			recentTitles = recentTitles,
			novelExcerpt = novelExcerpt,
			depth = depth,
		)
		val fallbackEntity = MangaAiRecapEntity(
			mangaId = manga.id,
			lastChapterId = targetChapterId,
			chaptersReadCount = readCount,
			summaryText = trailText,
			engineUsed = MangaAiRecapEntity.encodeEngineWithDepth(ENGINE_READING_TRAIL, depth),
			isAiGenerated = false,
			updatedAt = System.currentTimeMillis(),
		)
		depthMemoryCache[memKey] = fallbackEntity
		if (useDefaultPersistentCache && (existing == null || !existing.isAiGenerated || isStaleDeletedLocalLabel(existing.engineUsed))) {
			safeUpsertRecap(dao, fallbackEntity)
		}
		fallbackEntity
	}

	private fun buildReadingTrail(
		premisePlain: String,
		readCount: Int,
		totalCount: Int,
		currentChapter: MangaChapter?,
		recentTitles: List<String>,
		novelExcerpt: String,
		depth: RecapDepth = RecapDepth.BRIEF,
	): String = buildString {
		val curName = currentChapter?.let { ch ->
			ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.number}"
		}
		if (depth == RecapDepth.BRIEF) {
			if (premisePlain.isNotBlank()) {
				val firstSentence = premisePlain.substringBefore('.').trim().take(150)
				append(firstSentence)
				if (!firstSentence.endsWith(".") && !firstSentence.endsWith("!") && !firstSentence.endsWith("?")) append(".")
				append(" ")
			}
			if (curName != null) {
				append("Paused at $curName")
				if (totalCount > 0) append(" ($readCount/$totalCount read)")
				append(".")
			} else {
				append("Open a chapter to anchor your recap position.")
			}
			return@buildString
		}

		// Detailed structured fallback matching the 3-part format
		append("• Characters & Dynamics: ")
		if (premisePlain.isNotBlank()) {
			append(premisePlain.take(360))
			if (premisePlain.length > 360) append("…")
		} else {
			append("Series synopsis unavailable on this source.")
		}
		append("\n• Story Progression So Far: ")
		if (recentTitles.size > 1) {
			append(recentTitles.takeLast(6).joinToString(" → ") { it.substringAfter(": ") })
		} else if (curName != null) {
			append("Began reading at $curName.")
		} else {
			append("No chapters read yet.")
		}
		append("\n• Where You Left Off: ")
		if (curName != null) {
			append("Paused at $curName")
			if (totalCount > 0) append(" ($readCount of $totalCount read)")
			append(".")
		} else {
			append("Open a chapter to anchor your checkpoint.")
		}
		if (novelExcerpt.isNotBlank()) {
			append("\n\nExcerpt: \"")
			append(novelExcerpt.take(240))
			if (novelExcerpt.length > 240) append("…")
			append("\"")
		}
	}

	private suspend fun loadReadChapterExcerpt(chapter: MangaChapter, maxChars: Int): String {
		val html = runCatchingCancellable {
			withTimeoutOrNull(5_000L) {
				val url = chapter.url
				val uri = url.toUri()
				val isZip = uri.scheme.equals("zip", ignoreCase = true) ||
					uri.scheme.equals("file+zip", ignoreCase = true) ||
					url.substringBefore('#').endsWith(".epub", ignoreCase = true)
				if (isZip) {
					val zipPath = uri.path?.takeIf { it.isNotBlank() }
						?: uri.schemeSpecificPart.substringBefore('#').removePrefix("//")
					val entryName = uri.fragment.orEmpty().removePrefix("/")
					if (zipPath.isNotBlank() && entryName.isNotBlank()) {
						ZipFile(File(zipPath)).use { zip ->
							val entry = zip.getEntry(entryName)
								?: zip.entries().asSequence().firstOrNull { it.name.equals(entryName, ignoreCase = true) }
							if (entry != null) {
								return@withTimeoutOrNull zip.getInputStream(entry).bufferedReader().use { it.readText() }
							}
						}
					}
				}
				mangaRepositoryFactoryProvider.get().create(chapter.source).getChapterHtml(chapter)
			}
		}.getOrNull().orEmpty()
		if (html.isBlank()) return ""
		val plain = htmlToPlain(html)
		if (plain.length <= maxChars) return plain
		val headLen = (maxChars * 3 / 10).coerceAtLeast(80)
		val tailLen = (maxChars - headLen - 7).coerceAtLeast(120)
		return "${plain.take(headLen)} [...] ${plain.takeLast(tailLen)}"
	}

	private fun isInformativeChapterTitle(chapter: MangaChapter): Boolean {
		val title = chapter.title?.trim().orEmpty()
		if (title.isEmpty()) return false
		return !GENERIC_NUMBERED_CHAPTER_REGEX.matches(title)
	}

	private fun formatMilestoneLabel(chapter: MangaChapter): String {
		val chNum = if (chapter.number > 0f) {
			if (chapter.number % 1f == 0f) chapter.number.toInt().toString() else chapter.number.toString()
		} else {
			""
		}
		val volPrefix = if (chapter.volume > 0) "Vol.${chapter.volume} " else ""
		val cleanTitle = chapter.title?.trim()?.takeIf { it.isNotEmpty() }
		return when {
			cleanTitle != null && chNum.isNotEmpty() && !cleanTitle.contains("Chapter $chNum", ignoreCase = true) ->
				"${volPrefix}Ch.$chNum ($cleanTitle)"
			cleanTitle != null -> "$volPrefix$cleanTitle"
			chNum.isNotEmpty() -> "${volPrefix}Ch.$chNum"
			else -> "Chapter"
		}
	}

	private fun sampleReadMilestones(
		readChapters: List<MangaChapter>,
		maxItems: Int,
	): List<MangaChapter> {
		if (readChapters.size <= maxItems) return readChapters
		val selectedIndices = linkedSetOf<Int>()
		selectedIndices += 0
		val recentCount = (maxItems / 2).coerceIn(3, 6)
		val tailStart = (readChapters.size - recentCount).coerceAtLeast(1)
		// Volume transitions and informative chapter titles in the middle
		var lastVol = readChapters.first().volume
		for (i in 1 until tailStart) {
			val ch = readChapters[i]
			if (selectedIndices.size >= maxItems - recentCount) break
			val volChanged = ch.volume > 0 && ch.volume != lastVol
			if (volChanged) lastVol = ch.volume
			if (volChanged || isInformativeChapterTitle(ch)) {
				selectedIndices += i
			}
		}
		// Fill remaining middle slots evenly if needed
		if (selectedIndices.size < maxItems - recentCount && tailStart > 2) {
			val step = ((tailStart - 1) / ((maxItems - recentCount - selectedIndices.size) + 1)).coerceAtLeast(1)
			var idx = step
			while (idx < tailStart && selectedIndices.size < maxItems - recentCount) {
				selectedIndices += idx
				idx += step
			}
		}
		for (i in tailStart until readChapters.size) {
			selectedIndices += i
		}
		return selectedIndices.sorted().map { readChapters[it] }
	}

	private fun buildCheckpointMeta(
		lastReadChapterTitle: String,
		currentChapter: MangaChapter?,
		readCount: Int,
		totalCount: Int,
		historyPage: Int?,
		historyPercent: Float?,
		historyUpdatedAt: Long?,
	): String = buildString {
		if (currentChapter != null && currentChapter.volume > 0) {
			append("Vol. ${currentChapter.volume}, ")
		}
		append(lastReadChapterTitle)
		if (totalCount > 0) {
			append(" ($readCount/$totalCount chapters read)")
		} else if (readCount > 0) {
			append(" ($readCount chapters read)")
		}
		if (historyPage != null && historyPage >= 0) {
			append(" | Page ${historyPage + 1}")
		}
		if (historyPercent != null && historyPercent > 0f) {
			append(" (${(historyPercent * 100f).toInt().coerceIn(0, 100)}% through chapter)")
		}
		if (historyUpdatedAt != null && historyUpdatedAt > 0L) {
			val daysAgo = ((System.currentTimeMillis() - historyUpdatedAt) / 86_400_000L).coerceAtLeast(0L)
			when {
				daysAgo == 0L -> append(" | Last read today")
				daysAgo == 1L -> append(" | Paused 1 day ago")
				else -> append(" | Paused $daysAgo days ago")
			}
		}
	}

	private fun htmlToPlain(raw: String): String {
		if (raw.isBlank()) return ""
		val stripped = raw
			.replace(SCRIPT_STYLE_REGEX, "")
			.let { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_COMPACT).toString() }
		return stripped.replace(WHITESPACE_REGEX, " ").trim()
	}

	/**
	 * Synthesizes a clean 520+ character pure third-person narrative story-sheet from series
	 * metadata, synopsis (or genre/author prose fallback when blank), chapter progress, and read
	 * chapter trail — strictly free of chat meta-instructions or repetitive loop padding so
	 * task-specific ML Kit `genai-summarization` produces natural story prose.
	 */
	private fun buildNarrativeStorySheet(
		manga: Manga,
		premisePlain: String,
		genreLimit: Int,
		readCount: Int,
		totalCount: Int,
		currentChapter: MangaChapter?,
		lastReadChapterTitle: String,
		cleanChapterLabels: List<String>,
		characterRoster: List<String>,
		novelExcerpt: String,
	): String {
		val title = manga.title.trim().ifEmpty { "this series" }
		val authors = manga.authors.filter { it.isNotBlank() }.joinToString(", ")
		val genres = manga.tags.take(genreLimit).mapNotNull { it.title.trim().takeIf(String::isNotEmpty) }
		val genrePhrase = when {
			genres.isEmpty() -> ""
			genres.size == 1 -> genres.first().lowercase()
			else -> genres.dropLast(1).joinToString(", ") { it.lowercase() } + " and " + genres.last().lowercase()
		}

		return buildString(MIN_RECAP_INPUT_CHARS + 240) {
			when {
				authors.isNotEmpty() && genrePhrase.isNotEmpty() ->
					append("\"$title\", created by $authors, is a serialized $genrePhrase story. ")
				authors.isNotEmpty() ->
					append("\"$title\", created by $authors, is a serialized story. ")
				genrePhrase.isNotEmpty() ->
					append("\"$title\" is a serialized $genrePhrase story. ")
				else ->
					append("\"$title\" is an ongoing serialized story. ")
			}

			if (characterRoster.isNotEmpty()) {
				append("Key characters include ${characterRoster.take(8).joinToString(", ")}. ")
			}

			if (premisePlain.isNotBlank()) {
				append(premisePlain)
				if (premisePlain.last() !in ".!?") append('.')
				append(' ')
			}

			if (currentChapter != null) {
				append("The reader has read $readCount")
				if (totalCount > 0) append(" of $totalCount")
				append(" chapters, pausing at $lastReadChapterTitle. ")
				if (cleanChapterLabels.size > 1) {
					val earlier = cleanChapterLabels.dropLast(1).joinToString(", ")
					append("Read milestones leading to this checkpoint include $earlier before arriving at ${cleanChapterLabels.last()}. ")
				}
			} else {
				append("No chapters have been read yet")
				if (totalCount > 0) append(" out of $totalCount available chapters")
				append(" around $lastReadChapterTitle. ")
			}

			if (novelExcerpt.isNotBlank()) {
				append("Within $lastReadChapterTitle, the text reads: ")
				append(novelExcerpt)
				if (novelExcerpt.last() !in ".!?\"") append('.')
				append(' ')
			}

			// Only pad if still below ML Kit Summarizer's minimum length threshold
			val fallbackBridges = listOf(
				"The summary should highlight the established setting, named characters, and the immediate checkpoint at $lastReadChapterTitle without spoiling unread chapters.",
				"Focus on concrete story developments recorded across the read chapters of \"$title\" up to $lastReadChapterTitle.",
			)
			for (bridge in fallbackBridges) {
				if (length >= MIN_RECAP_INPUT_CHARS) break
				append(bridge)
				append(' ')
			}
		}.trim()
	}

	private companion object {
		const val ENGINE_READING_TRAIL = "Reading Trail (Local)"
		const val MIN_RECAP_INPUT_CHARS = 560
		const val MAX_BRIEF_PREMISE_CHARS = 450
		const val MAX_DETAILED_PREMISE_CHARS = 1200
		const val MAX_BRIEF_CHAPTER_TITLES = 6
		const val MAX_DETAILED_CHAPTER_TITLES = 20
		const val MAX_BRIEF_EXCERPT_CHARS = 400
		const val MAX_DETAILED_EXCERPT_CHARS = 1400
		const val ROSTER_FETCH_TIMEOUT_MS = 2_500L
		const val RECAP_BRIEF_TIMEOUT_MS = 35_000L
		const val RECAP_DETAILED_TIMEOUT_MS = 55_000L
		val GENERIC_NUMBERED_CHAPTER_REGEX = Regex(
			"""^(?:vol\.?\s*\d+\s*[-:.,]?\s*)?(?:chapter|chap\.?|ch\.?|episode|ep\.?|part|#)?\s*\d+(?:\.\d+)?(?:\s*[-:]\s*)?$""",
			RegexOption.IGNORE_CASE,
		)
		val SCRIPT_STYLE_REGEX = Regex("(?is)<(head|style|script|title)[^>]*>.*?</\\1>")
		val WHITESPACE_REGEX = Regex("\\s+")
	}
}
