package org.nemuri.app.core.ai

import org.koitharu.kotatsu.parsers.model.MangaChapter

/**
 * Centralized prompt builders, non-empty health-check pings, and strict spoiler-quarantine slicing.
 */
object AiPromptVault {

	private val PREAMBLE_REGEX = Regex(
		"""^(sure[,!.]?|here(?:'s| is)\s+(?:your|the|a)?\s*(?:spoiler-safe\s+)?(?:where was i\??\s*)?(?:brief|recap|summary)[:\-—\s]*|recap[:\-—\s]+)\n*""",
		RegexOption.IGNORE_CASE,
	)
	private val MARKDOWN_HEADER_REGEX = Regex("""^#{1,6}\s*""")
	private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")
	private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

	const val HEALTH_CHECK_SYSTEM_PROMPT = "Reply with OK."
	const val HEALTH_CHECK_PING = "Reply with OK."
	const val HEALTH_CHECK_MAX_OUTPUT_TOKENS = 24
	const val HEALTH_CHECK_ARTICLE =
		"High above the sunken kingdom of Veridia, a young cartographer named Ren and his clockwork hawk chart the drifting sky islands left behind after the Great Sundering. Across the opening arc, Ren discovers an ancient brass astrolabe hidden inside the library of Port Halcyon, drawing the attention of the Iron Fleet and their ruthless commander, Lady Vaelen. Joined by Mira, an exiled swordswoman guarding a sealed relic, and Toren, a runaway alchemist, the small crew repairs a battered wind-skiff and crosses the Tempest Wall. By Chapter 42, the companions reach the Spire Harbor citadel, where an old guild master recognizes the astrolabe's star-map."

	/**
	 * Truncates [orderedChapters] strictly at [currentChapterId] so unread chapters are never inspected
	 * or leaked into AI prompts.
	 */
	fun quarantineReadChapters(
		orderedChapters: List<MangaChapter>,
		currentChapterId: Long?,
	): Pair<List<MangaChapter>, Int> {
		val rawIndex = currentChapterId?.let { id -> orderedChapters.indexOfFirst { it.id == id } } ?: -1
		val effectiveIndex = when {
			orderedChapters.isEmpty() -> -1
			rawIndex >= 0 -> rawIndex
			currentChapterId != null -> 0
			else -> -1
		}
		val readChapters = if (effectiveIndex >= 0) {
			orderedChapters.subList(0, effectiveIndex + 1)
		} else {
			emptyList()
		}
		return readChapters to effectiveIndex
	}

	fun buildResonancePrompt(
		targetTitle: String,
		targetSynopsis: String,
		targetTags: List<String>,
		targetAliases: List<String>,
		topLibrarySnapshots: List<String>,
		matchPercent: Int,
	): Pair<String, String> {
		val systemPrompt = "You are Nemuri's literary Story Resonance curator. " +
			"Respond in STRICTLY 2 concise sentences (around 30–50 words total) explaining how the target series' narrative tone, pacing, or core tropes connect to the reader's highest-affinity library parallels. " +
			"No bullet lists, no headers, and no spoilers."
		val userPrompt = buildString {
			appendLine("Target Series: $targetTitle")
			if (targetAliases.isNotEmpty()) {
				appendLine("Known Aliases: ${targetAliases.joinToString(", ")}")
			}
			if (targetTags.isNotEmpty()) {
				appendLine("Tags: ${targetTags.take(12).joinToString(", ")}")
			}
			if (targetSynopsis.isNotBlank()) {
				appendLine("Synopsis: ${targetSynopsis.take(550)}")
			}
			appendLine("Computed Taste Resonance Score: $matchPercent%")
			if (topLibrarySnapshots.isNotEmpty()) {
				appendLine("Reader's Top Library Parallels:")
				topLibrarySnapshots.forEach { appendLine("- $it") }
			}
		}.trim()
		return systemPrompt to userPrompt
	}

	fun buildWhereWasIPrompt(
		mangaTitle: String,
		lastReadChapterLabel: String,
		narrativeStorySheet: String,
		recentReadChapters: List<String>,
		isDetailed: Boolean,
		spoilerRule: String,
		focusClause: String = "",
		characterRoster: List<String> = emptyList(),
		altTitles: List<String> = emptyList(),
		authors: String = "",
		tags: List<String> = emptyList(),
		premisePlain: String = "",
		checkpointMeta: String = "",
		chapterTitleSignal: String = "",
		bookmarkNotes: List<String> = emptyList(),
		groundedSnippets: String = "",
		readMilestones: List<String> = emptyList(),
	): Pair<String, String> {
		val recentFive = recentReadChapters.takeLast(5)
		val recentFiveSummary = if (recentFive.isNotEmpty()) {
			recentFive.joinToString(", ")
		} else {
			lastReadChapterLabel
		}
		val hasStructuredFacts = premisePlain.isNotBlank() ||
			characterRoster.isNotEmpty() ||
			checkpointMeta.isNotBlank() ||
			readMilestones.isNotEmpty()

		if (!hasStructuredFacts) {
			if (!isDetailed) {
				val systemPrompt = "You write Nemuri's spoiler-safe 'Where Was I?' brief for \"$mangaTitle\" stopping strictly at $lastReadChapterLabel. " +
					"Respond in STRICTLY 3 sentences (~55–80 words total) with a 2-beat arc:\n" +
					"- Sentence 1 (Premise Anchor): State the core premise/setting hook and where the protagonist stands.\n" +
					"- Sentences 2–3 (What Recently Happened): Highlight the specific plot events, conflict, or turning point from the most recently read chapters ($recentFiveSummary) leading directly up to $lastReadChapterLabel.\n" +
					"NEVER repeat a generic back-cover blurb without describing what happened in the latest read chapters, zero bullet lists, zero headers. $spoilerRule$focusClause"
				val userPrompt = buildString {
					appendLine(narrativeStorySheet)
					appendLine()
					appendLine("Most Recent Read Chapters (<= $lastReadChapterLabel): $recentFiveSummary")
					append(
						"Write a 2-beat 3-sentence 'Where Was I?' brief (~55–80 words) for \"$mangaTitle\" anchored at $lastReadChapterLabel: " +
							"1 sentence for core premise/setting + 2 sentences for what specifically happened across $recentFiveSummary.$focusClause $spoilerRule",
					)
				}
				return systemPrompt to userPrompt
			}

			val systemPrompt = "You write Nemuri's deep, structured 'Where Was I?' story recap for a returning reader ($lastReadChapterLabel). " +
				"Format your answer into 3 clearly titled bullet sections so it is dramatically richer than a short blurb:\n" +
				"• Characters & Dynamics: Name the protagonist, key allies/rivals, abilities, and relationships.\n" +
				"• Story Progression So Far: Weave concrete plot beats and chapter/volume milestones from the chapters provided ($recentFiveSummary -> $lastReadChapterLabel).\n" +
				"• Where You Left Off: Anchor the exact stakes and tension around $lastReadChapterLabel.\n" +
				"$spoilerRule$focusClause"
			val userPrompt = buildString {
				appendLine(narrativeStorySheet)
				appendLine()
				appendLine("Most Recent Read Chapters (<= $lastReadChapterLabel): $recentFiveSummary")
				append(
					"Write a structured 3-part breakdown for \"$mangaTitle\" using these exact bullet headings: " +
						"• Characters & Dynamics, • Story Progression So Far, and • Where You Left Off (anchored at $lastReadChapterLabel).$focusClause $spoilerRule",
				)
			}
			return systemPrompt to userPrompt
		}

		val cleanAliases = altTitles.filter { it.isNotBlank() && !it.equals(mangaTitle, ignoreCase = true) }.take(3)
		val cleanRoster = characterRoster.filter { it.isNotBlank() }.take(if (isDetailed) 10 else 6)
		val cleanTags = tags.filter { it.isNotBlank() }.take(if (isDetailed) 10 else 6)
		val milestones = (if (readMilestones.isNotEmpty()) readMilestones else recentFive).takeLast(if (isDetailed) 15 else 6)
		val titleSignalNote = chapterTitleSignal.ifBlank { "Chapter titles provided" }

		val factsBlock = buildString {
			appendLine("FACTS:")
			append("Series: ").append(mangaTitle)
			if (cleanAliases.isNotEmpty()) {
				append(" (Also known as: ").append(cleanAliases.joinToString(", ")).append(')')
			}
			if (authors.isNotBlank()) {
				append(" | Author: ").append(authors)
			}
			if (cleanTags.isNotEmpty()) {
				append(" | Tags: ").append(cleanTags.joinToString(", "))
			}
			appendLine()
			if (cleanRoster.isNotEmpty()) {
				appendLine("Cast: ${cleanRoster.joinToString("; ")}")
			}
			appendLine("Checkpoint: ${checkpointMeta.ifBlank { lastReadChapterLabel }}")
			if (premisePlain.isNotBlank()) {
				appendLine("Premise: $premisePlain")
			}
			appendLine("Read Milestones ($titleSignalNote): ${milestones.joinToString(" -> ")}")
			if (bookmarkNotes.isNotEmpty()) {
				appendLine("Saved Bookmarks: ${bookmarkNotes.take(4).joinToString(", ")}")
			}
			if (groundedSnippets.isNotBlank()) {
				appendLine("Recent Text / Dialogue: $groundedSnippets")
			}
		}.trim()

		if (!isDetailed) {
			val systemPrompt = buildString {
				appendLine("You write Nemuri's spoiler-safe 'Where Was I?' brief for \"$mangaTitle\" stopping strictly at $lastReadChapterLabel.")
				appendLine("Rules:")
				appendLine("- Write 2 to 3 concrete sentences (45-75 words total). Plain text only (no markdown **, no ### headers, no intro chatter).")
				appendLine("- Use real proper character names from Cast/Premise. NEVER use vague filler phrases like \"the protagonist\", \"central cast\", \"escalating trials\", \"shifting alliances\", or \"pivotal crossroads\".")
				appendLine("- Sentence 1 (Premise Anchor): Name the lead(s), core setup, and main conflict.")
				appendLine("- Sentences 2–3 (What Recently Happened): Anchor specifically at $lastReadChapterLabel using the named chapters, dialogue/excerpt notes, and established canon strictly AT OR BEFORE $lastReadChapterLabel. If chapter titles are numbers only and exact chapter events are uncertain, anchor honestly on the confirmed premise, cast, and checkpoint without inventing fake plot twists.")
				append("- SPOILER LOCK: $spoilerRule$focusClause")
			}.trim()
			val userPrompt = "$factsBlock\n\nWrite the 2-beat brief ending at $lastReadChapterLabel:"
			return systemPrompt to userPrompt
		}

		val systemPrompt = buildString {
			appendLine("You write Nemuri's detailed spoiler-safe 'Where Was I?' recap for \"$mangaTitle\" resuming at $lastReadChapterLabel.")
			appendLine("Rules:")
			appendLine("- Output EXACTLY these 3 plain-text bullet sections (no markdown ** or ###, no intro or outro chatter):")
			appendLine("• Characters & Dynamics: (2-3 sentences naming real characters from Cast/Premise, their roles, abilities, and key rivalries or alliances up to $lastReadChapterLabel)")
			appendLine("• Story Progression So Far: (2-4 sentences tracing concrete milestones across the read chapters/volumes leading into $lastReadChapterLabel)")
			appendLine("• Where You Left Off: (1-2 sentences anchoring the immediate tension, goal, or question right at $lastReadChapterLabel)")
			appendLine("- Ground every claim in FACTS or established canon strictly AT OR BEFORE $lastReadChapterLabel. Never use generic filler (\"escalating trials\", \"shifting alliances\", \"pivotal crossroads\", \"central figures\"). If chapter titles are numbers only, do not fabricate chapter-specific twists.")
			append("- SPOILER LOCK: $spoilerRule$focusClause")
		}.trim()
		val userPrompt = "$factsBlock\n\nWrite the 3-section recap anchored at $lastReadChapterLabel:"
		return systemPrompt to userPrompt
	}

	fun sanitizeRecapOutput(raw: String, isDetailed: Boolean): String {
		var text = raw.replace("\r\n", "\n").trim()
		if (text.isEmpty()) return ""

		text = text.replaceFirst(PREAMBLE_REGEX, "").trim()

		val cleanedLines = text.lines().mapNotNull { line ->
			var l = line.trim()
			if (l.isEmpty()) return@mapNotNull if (isDetailed) "" else null
			l = l.replace(MARKDOWN_HEADER_REGEX, "")
				.replace("**", "")
				.replace("__", "")
				.replace("`", "")
				.trim()
			if (isDetailed && (l.startsWith("- ") || l.startsWith("* "))) {
				l = "• " + l.substring(2).trimStart()
			}
			l.takeIf { it.isNotEmpty() || isDetailed }
		}

		val joined = if (isDetailed) {
			cleanedLines.joinToString("\n").replace(MULTI_NEWLINE_REGEX, "\n\n")
		} else {
			cleanedLines.joinToString(" ").replace(MULTI_SPACE_REGEX, " ")
		}
		return joined.trim()
	}

	fun buildCharacterCodexPrompt(
		mangaTitle: String,
		entityQuery: String,
		lastReadChapterLabel: String,
		quarantinedSynopsis: String,
		readChapterTitles: List<String>,
		readBookmarkNotes: List<String>,
		knownCharacterRoster: List<String> = emptyList(),
		canonicalAltTitles: List<String> = emptyList(),
		quarantineLocked: Boolean = true,
	): Pair<String, String> {
		val spoilerRule = if (quarantineLocked) {
			"STRICT SPOILER QUARANTINE: NEVER invent, reveal, or hint at anything occurring after $lastReadChapterLabel. If uncertain, describe only what has appeared by $lastReadChapterLabel."
		} else {
			"Spoilers are unlocked by the reader; note the current checkpoint ($lastReadChapterLabel) and answer using verified series facts from the context."
		}
		val systemPrompt = "You are Nemuri's spoiler-safe 'Who Is This Again?' Character & Term Codex for \"$mangaTitle\". " +
			"Answer the reader's query in STRICTLY 2 punchy sentences using ONLY facts present in the provided synopsis, verified character roster, read chapter milestones up to $lastReadChapterLabel, and read bookmark notes. " +
			"CRITICAL RULE: You MUST use actual proper character names from this series (e.g., 'Sung Jin-Woo', 'Frieren', 'Fern', 'Guts'). " +
			"NEVER output generic anonymous role placeholders such as 'The Protagonist', 'Main Character', 'The Heroine', or 'Supporting Ally'. " +
			spoilerRule
		val userPrompt = buildString {
			appendLine("Query: $entityQuery")
			if (canonicalAltTitles.isNotEmpty()) {
				appendLine("Canonical Alt Titles: ${canonicalAltTitles.take(6).joinToString(", ")}")
			}
			appendLine(if (quarantineLocked) "Quarantined Progress Limit: $lastReadChapterLabel" else "Series Context: $lastReadChapterLabel")
			if (knownCharacterRoster.isNotEmpty()) {
				appendLine("Verified Series Character Roster (Use these exact proper names):")
				knownCharacterRoster.take(12).forEach { appendLine(it) }
			}
			if (quarantinedSynopsis.isNotBlank()) {
				appendLine("Premise: ${quarantinedSynopsis.take(520)}")
			}
			if (readChapterTitles.isNotEmpty()) {
				appendLine("Read Chapter Milestones (Strictly <= $lastReadChapterLabel):")
				readChapterTitles.takeLast(14).forEach { appendLine("- $it") }
			}
			if (readBookmarkNotes.isNotEmpty()) {
				appendLine("Reader Bookmark Anchors (Strictly <= $lastReadChapterLabel):")
				readBookmarkNotes.take(6).forEach { appendLine("- $it") }
			}
		}.trim()
		return systemPrompt to userPrompt
	}

	fun buildOcrTranslationPrompt(
		rawExtractedText: String,
		isSpotSfx: Boolean,
		targetLanguage: String = "English",
	): Pair<String, String> {
		val lang = targetLanguage.ifBlank { "English" }
		val systemPrompt = if (isSpotSfx) {
			"You translate Japanese/Korean/Chinese/Latin manga SFX, signs, and margin notes into concise $lang. " +
				"Reply on ONE compact line in format: `Reading/Romaji — Concise $lang translation` (no quotes or chatter)."
		} else {
			"You translate numbered manga speech bubbles and captions into concise natural $lang. " +
				"Preserve the exact [N] prefix on each line."
		}
		val userPrompt = if (isSpotSfx) {
			"Translate this manga SFX or sign text into $lang: $rawExtractedText"
		} else {
			"Translate each numbered text block cleanly into $lang:\n$rawExtractedText"
		}
		return systemPrompt to userPrompt
	}

	fun buildVisionOcrPrompt(
		isSpotSfx: Boolean,
		targetLanguage: String = "English",
	): Pair<String, String> {
		val lang = targetLanguage.ifBlank { "English" }
		return if (isSpotSfx) {
			val sys = "Read any Japanese, Korean, Chinese, or Latin SFX, caption, or sign in this manga crop and reply on ONE line strictly as: OriginalText | RomanizedReading | ${lang}Meaning"
			val usr = "Identify and translate the text or sound effect in this image crop into $lang."
			sys to usr
		} else {
			val sys = "Detect up to 18 dialogue bubbles, signs, or SFX in reading order in this manga page image, translate them into $lang, and return ONLY a JSON array of objects with normalized [0..1] coordinates: " +
				"""[{"left":0.1,"top":0.1,"right":0.4,"bottom":0.25,"original":"...","translation":"..."}]"""
			val usr = "Extract and translate the text blocks in this manga page into $lang as JSON."
			sys to usr
		}
	}
}
