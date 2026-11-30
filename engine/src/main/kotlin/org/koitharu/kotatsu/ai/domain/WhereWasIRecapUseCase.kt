package org.koitharu.kotatsu.ai.domain

import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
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
) {

	private val depthMemoryCache = java.util.concurrent.ConcurrentHashMap<String, MangaAiRecapEntity>()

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
		val key = cacheKey(mangaId, chapterId, readCount, depth)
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
		val useDefaultPersistentCache = quarantineLocked && cleanFocus.isEmpty()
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
						dao.upsert(memCached)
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
						dao.upsert(storeCached)
						return@withContext storeCached
					} else {
						cacheStore.remove(manga.id, targetChapterId, isDetailed)
					}
				}
			}
		}

		val existing = if (useDefaultPersistentCache) dao.find(manga.id) else null
		if (!forceRefresh &&
			existing != null &&
			existing.lastChapterId == targetChapterId &&
			existing.chaptersReadCount == readCount &&
			existing.parsedDepth() == depth &&
			!isStaleDeletedLocalLabel(existing.engineUsed) &&
			(existing.isAiGenerated || !aiRouter.isAiEnabled())
		) {
			depthMemoryCache[memKey] = existing
			cacheStore.put(existing, isDetailed)
			return@withContext existing
		}

		val premiseLimit = if (depth == RecapDepth.BRIEF) MAX_BRIEF_PREMISE_CHARS else MAX_DETAILED_PREMISE_CHARS
		val titleLimit = if (depth == RecapDepth.BRIEF) MAX_BRIEF_CHAPTER_TITLES else MAX_DETAILED_CHAPTER_TITLES
		val genreLimit = if (depth == RecapDepth.BRIEF) 6 else 14

		val premisePlain = htmlToPlain(descriptionText?.toString().orEmpty()).take(premiseLimit)
		val recentSlice = readChapters.takeLast(titleLimit)
		val recentTitles = recentSlice.mapIndexed { idx, ch ->
			val baseIndex = (readCount - recentSlice.size) + idx + 1
			"#$baseIndex: ${ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.number}"}"
		}
		val cleanChapterLabels = recentSlice.map { ch ->
			ch.title?.takeIf { it.isNotBlank() } ?: "Chapter ${ch.number}"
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
			val systemPrompt = when (depth) {
				RecapDepth.BRIEF ->
					"You write Nemuri's 'Where Was I?' quick hook for a returning reader. " +
						"Respond in STRICTLY 2 punchy sentences (~35–55 words total): name who the lead is, the core hook, " +
						"and the checkpoint ($lastReadChapterTitle). Zero filler, zero bullet lists, zero headers. $spoilerRule$focusClause"

				RecapDepth.DETAILED ->
					"You write Nemuri's deep, structured 'Where Was I?' story recap for a returning reader ($lastReadChapterTitle). " +
						"Format your answer into 3 clearly titled bullet sections so it is dramatically richer than a short blurb:\n" +
						"• Characters & Dynamics: Name the protagonist, key allies/rivals, abilities, and relationships.\n" +
						"• Story Progression So Far: Weave concrete plot beats and chapter/volume milestones from the chapters provided ($lastReadChapterTitle).\n" +
						"• Where You Left Off: Anchor the exact stakes and tension around $lastReadChapterTitle.\n" +
						"$spoilerRule$focusClause"
			}

			val narrativeStorySheet = buildNarrativeStorySheet(
				manga = manga,
				premisePlain = premisePlain,
				genreLimit = genreLimit,
				readCount = readCount,
				totalCount = orderedChapters.size,
				currentChapter = currentChapter,
				lastReadChapterTitle = lastReadChapterTitle,
				cleanChapterLabels = cleanChapterLabels,
				novelExcerpt = novelExcerpt,
			)

			val rawUserPrompt = when (depth) {
				RecapDepth.BRIEF -> buildString {
					appendLine(narrativeStorySheet)
					appendLine()
					append(
						"Write STRICTLY 2 punchy sentences (~35–55 words) for \"${manga.title}\": who the lead is, the core hook, " +
							"and the checkpoint ($lastReadChapterTitle).$focusClause $spoilerRule",
					)
				}

				RecapDepth.DETAILED -> buildString {
					appendLine(narrativeStorySheet)
					appendLine()
					append(
						"Write a structured 3-part breakdown for \"${manga.title}\" using these exact bullet headings: " +
							"• Characters & Dynamics, • Story Progression So Far, and • Where You Left Off (anchored at $lastReadChapterTitle).$focusClause $spoilerRule",
					)
				}
			}

			aiRouter.summarizeRecap(
				systemPrompt = systemPrompt,
				userPrompt = rawUserPrompt,
				articleText = narrativeStorySheet,
				maxTokens = if (depth == RecapDepth.BRIEF) 140 else 550,
				recapDepth = depth,
			).getOrNull()
		} else {
			null
		}

		if (aiResult != null) {
			val entity = MangaAiRecapEntity(
				mangaId = manga.id,
				lastChapterId = targetChapterId,
				chaptersReadCount = readCount,
				summaryText = aiResult.text,
				engineUsed = MangaAiRecapEntity.encodeEngineWithDepth(aiResult.engineUsed, depth),
				isAiGenerated = true,
				updatedAt = System.currentTimeMillis(),
			)
			depthMemoryCache[memKey] = entity
			if (useDefaultPersistentCache) {
				cacheStore.put(entity, isDetailed)
				dao.upsert(entity)
			}
			return@withContext entity
		}

		// Honest non-AI fallback ("Reading Trail") when AI is off or unavailable;
		// never overwrite a valid cached AI recap for the same stopping point & depth.
		if (useDefaultPersistentCache &&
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
			dao.upsert(fallbackEntity)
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
		return htmlToPlain(html).take(maxChars)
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
					append("\"$title\", created by $authors, unfolds as a serialized $genrePhrase story. ")
				authors.isNotEmpty() ->
					append("\"$title\", created by $authors, unfolds as an ongoing serialized chronicle of conflict and discovery. ")
				genrePhrase.isNotEmpty() ->
					append("\"$title\" unfolds as a serialized $genrePhrase chronicle following its central cast through interconnected arcs. ")
				else ->
					append("\"$title\" unfolds as an ongoing serialized story following its central characters through escalating trials and shifting alliances. ")
			}

			if (premisePlain.isNotBlank()) {
				append(premisePlain)
				if (premisePlain.last() !in ".!?") append('.')
				append(' ')
			} else {
				append(
					"From its opening chapters, the narrative introduces a richly drawn setting where personal ambitions, " +
						"loyalties, and buried histories collide across every stage of the journey. ",
				)
			}

			if (currentChapter != null) {
				append("Across the chronicle so far, the narrative has advanced through Chapter $readCount")
				if (totalCount > 0) append(" of $totalCount")
				append(", reaching $lastReadChapterTitle. ")
				if (cleanChapterLabels.size > 1) {
					val earlier = cleanChapterLabels.dropLast(1).takeLast(6).joinToString(", ")
					append("The chapters leading directly to this point move through $earlier before arriving at ${cleanChapterLabels.last()}. ")
				}
			} else {
				append("At the opening threshold")
				if (totalCount > 0) append(" of its $totalCount recorded chapters")
				append(", the story establishes its core cast, initial tensions, and immediate stakes around $lastReadChapterTitle. ")
			}

			if (novelExcerpt.isNotBlank()) {
				append("Within $lastReadChapterTitle, the scene continues as follows: ")
				append(novelExcerpt)
				if (novelExcerpt.last() !in ".!?\"") append('.')
				append(' ')
			}

			val narrativeBridges = listOf(
				"Along the way, early turning points shape the bonds and rivalries among the central figures, grounding each confrontation in the choices made during the opening arcs.",
				"Every milestone leading up to $lastReadChapterTitle sharpens the central conflict of \"$title\", leaving alliances tested and immediate questions hanging in the balance as the chapter concludes.",
				"At this point in \"$title\", the hard-won progress up to $lastReadChapterTitle anchors the cast at a pivotal crossroads before the next stage of the story begins.",
			)
			for (bridge in narrativeBridges) {
				if (length >= MIN_RECAP_INPUT_CHARS) break
				append(bridge)
				append(' ')
			}
		}.trim()
	}

	private companion object {
		const val ENGINE_READING_TRAIL = "Reading Trail (Local)"
		const val MIN_RECAP_INPUT_CHARS = 560
		const val MAX_BRIEF_PREMISE_CHARS = 550
		const val MAX_DETAILED_PREMISE_CHARS = 1600
		const val MAX_BRIEF_CHAPTER_TITLES = 6
		const val MAX_DETAILED_CHAPTER_TITLES = 20
		const val MAX_BRIEF_EXCERPT_CHARS = 400
		const val MAX_DETAILED_EXCERPT_CHARS = 1800
		val SCRIPT_STYLE_REGEX = Regex("(?is)<(head|style|script|title)[^>]*>.*?</\\1>")
		val WHITESPACE_REGEX = Regex("\\s+")
	}
}
