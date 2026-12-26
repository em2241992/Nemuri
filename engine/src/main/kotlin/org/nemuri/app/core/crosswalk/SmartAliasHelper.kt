package org.nemuri.app.core.crosswalk

import org.koitharu.kotatsu.favourites.domain.EditionFlag
import org.koitharu.kotatsu.favourites.domain.TitleSignatureParser
import java.util.Locale

data class RemoteTitleCandidate(
	val titleEnglish: String? = null,
	val titleRomaji: String? = null,
	val titleNative: String? = null,
	val synonyms: List<String> = emptyList(),
	val anilistId: Long? = null,
	val malId: Long? = null,
	val mangadexUuid: String? = null,
)

data class SmartSearchAliasPlan(
	val autoFallbackQueries: List<String> = emptyList(),
	val displayChips: List<String> = emptyList(),
	val resolvedCandidate: RemoteTitleCandidate? = null,
)

/**
 * Pure-Kotlin helper for cross-language smart search alias resolution, `(Webcomic)` edition-safe
 * storage keys, candidate scoring, and resilient local alias matching.
 */
object SmartAliasHelper {

	const val MIN_CANDIDATE_MATCH_SCORE = 0.65f
	private val ALT_DIVIDER = '\n'

	fun aliasStorageKey(title: String): String {
		val trimmed = title.trim()
		if (trimmed.isEmpty()) return ""
		val cleanSlug = TitleNormalizer.toCleanSlug(trimmed)
		val base = cleanSlug.ifBlank { trimmed.lowercase(Locale.ROOT) }
		val isWebcomicVariant = EditionFlag.ORIGIN_VARIANT in TitleSignatureParser.parse(trimmed).editionFlags
		return if (isWebcomicVariant) "$base#webcomic" else base
	}

	fun containsCjk(text: String): Boolean {
		for (ch in text) {
			if (ch in '\u3040'..'\u309F' || // Hiragana
				ch in '\u30A0'..'\u30FF' || // Katakana
				ch in '\u4E00'..'\u9FFF' || // CJK Unified Ideographs
				ch in '\uAC00'..'\uD7AF' // Hangul Syllables
			) {
				return true
			}
		}
		return false
	}

	fun detectLanguageHint(title: String): String {
		val trimmed = title.trim()
		if (trimmed.isEmpty()) return "und"
		var hasHiraganaOrKatakana = false
		var hasHan = false
		var hasHangul = false
		for (ch in trimmed) {
			when (ch) {
				in '\u3040'..'\u309F', in '\u30A0'..'\u30FF' -> hasHiraganaOrKatakana = true
				in '\u4E00'..'\u9FFF' -> hasHan = true
				in '\uAC00'..'\uD7AF' -> hasHangul = true
			}
		}
		return when {
			hasHiraganaOrKatakana -> "ja"
			hasHangul -> "ko"
			hasHan -> "zh"
			else -> "latn"
		}
	}

	fun scoreCandidateMatch(
		query: String,
		candidate: RemoteTitleCandidate,
		preferEditionMatch: Boolean = false,
	): Float {
		val queryTrimmed = query.trim()
		if (queryTrimmed.isEmpty()) return 0f

		val allTitles = buildCandidateTitles(candidate)
		if (allTitles.isEmpty()) return 0f

		val querySlug = TitleNormalizer.toCleanSlug(queryTrimmed)
		val queryTokens = TitleNormalizer.toNormalizedTokens(queryTrimmed)
		val sigQ = TitleSignatureParser.parse(queryTrimmed)
		val isNovelQ = TitleSignatureParser.isNovelTitle(queryTrimmed)
		val queryHasOriginVariant = EditionFlag.ORIGIN_VARIANT in sigQ.editionFlags

		var bestScore = 0f
		var anyNonVetoed = false

		for (rawCand in allTitles) {
			val candTrimmed = rawCand.trim()
			if (candTrimmed.isEmpty()) continue
			val sigC = TitleSignatureParser.parse(candTrimmed)
			val isNovelC = TitleSignatureParser.isNovelTitle(candTrimmed)
			val vetoed = TitleSignatureParser.isHardVeto(isNovelQ, isNovelC, sigQ, sigC)
			if (!vetoed) {
				anyNonVetoed = true
			} else if (preferEditionMatch) {
				continue
			}

			val candSlug = TitleNormalizer.toCleanSlug(candTrimmed)
			val candTokens = TitleNormalizer.toNormalizedTokens(candTrimmed)
			var score = when {
				querySlug.isNotEmpty() && candSlug == querySlug -> 1.0f
				querySlug.length >= 6 && candSlug.length >= 6 &&
					(candSlug.contains(querySlug) || querySlug.contains(candSlug)) -> 0.88f
				else -> {
					val tokenScore = computeTokenCoverageScore(queryTokens, candTokens)
					val jaccard = TitleNormalizer.jaccardSimilarity(queryTokens, candTokens)
					maxOf(tokenScore, if (jaccard >= 0.55f) jaccard else 0f)
				}
			}

			if (score <= 0f) continue

			if (preferEditionMatch) {
				val candHasOriginVariant = EditionFlag.ORIGIN_VARIANT in sigC.editionFlags
				score += if (candHasOriginVariant == queryHasOriginVariant) 0.08f else -0.12f
			} else if (vetoed) {
				score -= 0.25f
			}

			if (score > bestScore) {
				bestScore = score
			}
		}

		if (preferEditionMatch && !anyNonVetoed) {
			return 0f
		}
		return bestScore.coerceIn(0f, 1.08f)
	}

	private fun computeTokenCoverageScore(queryTokens: Set<String>, candTokens: Set<String>): Float {
		if (queryTokens.isEmpty() || candTokens.isEmpty()) return 0f
		if (queryTokens.size == 1) {
			val only = queryTokens.first()
			return if (only.length >= 5 && only in candTokens) 0.80f else 0f
		}
		val matched = queryTokens.count { it in candTokens }
		if (matched < 2) return 0f
		val coverage = matched.toFloat() / queryTokens.size.toFloat()
		if (coverage < 0.75f) return 0f
		val reverseCoverage = matched.toFloat() / candTokens.size.toFloat()
		// Map coverage 0.75..1.0 and precision factor into 0.78..0.92.
		return (0.78f + 0.14f * ((coverage + reverseCoverage) * 0.5f)).coerceIn(0.78f, 0.92f)
	}

	fun mergeCandidates(candidates: List<RemoteTitleCandidate>): RemoteTitleCandidate? {
		if (candidates.isEmpty()) return null
		var titleEnglish: String? = null
		var titleRomaji: String? = null
		var titleNative: String? = null
		var anilistId: Long? = null
		var malId: Long? = null
		var mangadexUuid: String? = null
		val seenLower = HashSet<String>()
		val mergedSynonyms = ArrayList<String>()

		fun addSynonym(raw: String?) {
			val trimmed = raw?.trim().orEmpty()
			if (trimmed.isEmpty()) return
			if (seenLower.add(trimmed.lowercase(Locale.ROOT))) {
				mergedSynonyms += trimmed
			}
		}

		for (cand in candidates) {
			val en = cand.titleEnglish?.trim()?.takeIf(String::isNotEmpty)
			val ro = cand.titleRomaji?.trim()?.takeIf(String::isNotEmpty)
			val na = cand.titleNative?.trim()?.takeIf(String::isNotEmpty)
			if (titleEnglish == null && en != null) titleEnglish = en
			if (titleRomaji == null && ro != null) titleRomaji = ro
			if (titleNative == null && na != null) titleNative = na
			if (anilistId == null && cand.anilistId != null) anilistId = cand.anilistId
			if (malId == null && cand.malId != null) malId = cand.malId
			if (mangadexUuid == null && !cand.mangadexUuid.isNullOrBlank()) mangadexUuid = cand.mangadexUuid
			addSynonym(en)
			addSynonym(ro)
			addSynonym(na)
			for (syn in cand.synonyms) {
				addSynonym(syn)
			}
		}

		val primarySet = buildSet {
			titleEnglish?.lowercase(Locale.ROOT)?.let(::add)
			titleRomaji?.lowercase(Locale.ROOT)?.let(::add)
			titleNative?.lowercase(Locale.ROOT)?.let(::add)
		}
		val extraSynonyms = mergedSynonyms.filterNot { it.lowercase(Locale.ROOT) in primarySet }
		if (titleEnglish == null && titleRomaji == null && titleNative == null && extraSynonyms.isEmpty()) {
			return null
		}
		return RemoteTitleCandidate(
			titleEnglish = titleEnglish,
			titleRomaji = titleRomaji,
			titleNative = titleNative,
			synonyms = extraSynonyms,
			anilistId = anilistId,
			malId = malId,
			mangadexUuid = mangadexUuid,
		)
	}

	fun buildSearchAliasPlan(
		query: String,
		localAliases: List<String>,
		remoteCandidate: RemoteTitleCandidate?,
		maxAutoFallbacks: Int = 2,
		maxChips: Int = 5,
	): SmartSearchAliasPlan {
		val queryTrimmed = query.trim()
		if (queryTrimmed.length < 2) return SmartSearchAliasPlan(resolvedCandidate = remoteCandidate)

		val cleanBase = TitleNormalizer.toCleanQuery(queryTrimmed)
		val querySlug = TitleNormalizer.toCleanSlug(queryTrimmed)
		val queryTokens = TitleNormalizer.toNormalizedTokens(queryTrimmed)
		val queryHasCjk = containsCjk(queryTrimmed)
		val queryHasWebcomic = EditionFlag.ORIGIN_VARIANT in TitleSignatureParser.parse(queryTrimmed).editionFlags

		val english = remoteCandidate?.titleEnglish?.trim()?.takeIf(String::isNotEmpty)
		val romaji = remoteCandidate?.titleRomaji?.trim()?.takeIf(String::isNotEmpty)
		val native = remoteCandidate?.titleNative?.trim()?.takeIf(String::isNotEmpty)
		val remoteSynonyms = remoteCandidate?.synonyms.orEmpty()
			.map(String::trim)
			.filter(String::isNotEmpty)

		val matchesEnglish = english != null && isSameTitle(querySlug, queryTokens, english)
		val matchesRomaji = romaji != null && isSameTitle(querySlug, queryTokens, romaji)

		val orderedPrimaryLatin = buildList {
			when {
				queryHasCjk -> {
					romaji?.let(::add)
					english?.let(::add)
				}
				matchesRomaji && !matchesEnglish -> {
					english?.let(::add)
					add(romaji)
				}
				else -> {
					// If query matched English or looks like English/non-Romaji, try Romaji first.
					romaji?.let(::add)
					english?.let(::add)
				}
			}
		}

		// Build auto-fallback queries (Latin/non-CJK preferred, stripped of (Webcomic) for max recall).
		val autoFallbacks = ArrayList<String>(maxAutoFallbacks)
		val seenFallbackSlugs = HashSet<String>()

		fun tryAddFallback(raw: String, allowSameBaseWhenStripped: Boolean = false): Boolean {
			if (autoFallbacks.size >= maxAutoFallbacks) return false
			val cleaned = TitleNormalizer.toCleanQuery(raw)
			if (cleaned.length < 2) return false
			if (containsCjk(cleaned) && !queryHasCjk) return false
			val candSlug = TitleNormalizer.toCleanSlug(cleaned)
			if (candSlug.isEmpty() || candSlug in seenFallbackSlugs) return false
			val candTokens = TitleNormalizer.toNormalizedTokens(cleaned)

			val sameSlug = candSlug == querySlug
			if (sameSlug && !(allowSameBaseWhenStripped && !cleaned.equals(queryTrimmed, ignoreCase = true))) {
				return false
			}
			val sameEdition = (EditionFlag.ORIGIN_VARIANT in TitleSignatureParser.parse(raw).editionFlags) == queryHasWebcomic
			if (!allowSameBaseWhenStripped && sameEdition && !sameSlug &&
				queryTokens.isNotEmpty() && candTokens.isNotEmpty() &&
				TitleNormalizer.jaccardSimilarity(queryTokens, candTokens) >= 0.90f
			) {
				return false
			}

			seenFallbackSlugs += candSlug
			autoFallbacks += cleaned
			return true
		}

		for (primary in orderedPrimaryLatin) {
			tryAddFallback(primary)
		}
		if (cleanBase.isNotEmpty() && !cleanBase.equals(queryTrimmed, ignoreCase = true)) {
			tryAddFallback(cleanBase, allowSameBaseWhenStripped = true)
		}
		for (alias in localAliases + remoteSynonyms) {
			if (autoFallbacks.size >= maxAutoFallbacks) break
			tryAddFallback(alias)
		}

		// Build clickable display chips (preserve edition labels like "(Webcomic)" and include native CJK last).
		val displayChips = ArrayList<String>(maxChips)
		val seenChipKeys = HashSet<String>()
		val queryLower = queryTrimmed.lowercase(Locale.ROOT)
		val queryKey = aliasStorageKey(queryTrimmed)

		fun tryAddChip(raw: String) {
			if (displayChips.size >= maxChips) return
			val trimmed = raw.trim()
			if (trimmed.length < 2) return
			if (trimmed.lowercase(Locale.ROOT) == queryLower) return
			val key = aliasStorageKey(trimmed)
			if (key.isEmpty() || key == queryKey || !seenChipKeys.add(key)) return
			displayChips += trimmed
		}

		// 1. Cross-language primary (Romaji / English)
		orderedPrimaryLatin.forEach(::tryAddChip)
		// 2. Clean base title (if query had (Webcomic) or bracketed tag)
		if (cleanBase.isNotEmpty() && !cleanBase.equals(queryTrimmed, ignoreCase = true)) {
			tryAddChip(cleanBase)
		}
		// 3. Matching (Webcomic) variant from synonyms / local aliases (or non-webcomic counterpart)
		val allExtras = localAliases + remoteSynonyms
		for (extra in allExtras) {
			val hasOrigin = EditionFlag.ORIGIN_VARIANT in TitleSignatureParser.parse(extra).editionFlags
			if (hasOrigin != queryHasWebcomic) {
				tryAddChip(extra)
			}
		}
		// 4. Remaining distinct Latin aliases/synonyms
		for (extra in allExtras) {
			if (!containsCjk(extra)) {
				tryAddChip(extra)
			}
		}
		// 5. Native CJK title last
		native?.let(::tryAddChip)
		for (extra in allExtras) {
			if (containsCjk(extra)) {
				tryAddChip(extra)
			}
		}

		return SmartSearchAliasPlan(
			autoFallbackQueries = autoFallbacks,
			displayChips = displayChips,
			resolvedCandidate = remoteCandidate,
		)
	}

	private fun isSameTitle(querySlug: String, queryTokens: Set<String>, candidate: String): Boolean {
		val candSlug = TitleNormalizer.toCleanSlug(candidate)
		if (querySlug.isNotEmpty() && candSlug == querySlug) return true
		val candTokens = TitleNormalizer.toNormalizedTokens(candidate)
		return TitleNormalizer.jaccardSimilarity(queryTokens, candTokens) >= 0.65f
	}

	fun matchesQueryLocally(
		query: String,
		title: String,
		altTitles: Collection<String>,
		extraAliases: Collection<String> = emptyList(),
	): Boolean {
		val trimmed = query.trim()
		if (trimmed.isEmpty()) return true
		val querySlug = TitleNormalizer.toCleanSlug(trimmed)
		val queryTokens = TitleNormalizer.toNormalizedTokens(trimmed)

		fun matchesOne(candidate: String): Boolean {
			if (candidate.isBlank()) return false
			if (candidate.contains(trimmed, ignoreCase = true)) return true
			if (querySlug.length >= 3) {
				val candSlug = TitleNormalizer.toCleanSlug(candidate)
				if (candSlug.contains(querySlug)) return true
			}
			if (queryTokens.size >= 2) {
				val candTokens = TitleNormalizer.toNormalizedTokens(candidate)
				if (candTokens.isNotEmpty() && queryTokens.all { it in candTokens }) {
					return true
				}
				val candJoined = candTokens.joinToString(" ")
				if (candJoined.isNotEmpty() && queryTokens.all { candJoined.contains(it) }) {
					return true
				}
			}
			return false
		}

		if (matchesOne(title)) return true
		for (alt in altTitles) {
			if (matchesOne(alt)) return true
		}
		for (extra in extraAliases) {
			if (matchesOne(extra)) return true
		}
		return false
	}

	fun mergeAltTitleStrings(existingRaw: String?, incomingRaw: String?): String? {
		val seenKeys = HashSet<String>()
		val merged = ArrayList<String>()

		fun collect(raw: String?) {
			if (raw.isNullOrBlank()) return
			for (part in raw.split(ALT_DIVIDER)) {
				val trimmed = part.trim()
				if (trimmed.isEmpty()) continue
				val key = aliasStorageKey(trimmed)
				if (key.isNotEmpty() && seenKeys.add(key)) {
					merged += trimmed
				}
			}
		}

		collect(existingRaw)
		collect(incomingRaw)
		return if (merged.isEmpty()) null else merged.joinToString(ALT_DIVIDER.toString())
	}

	private fun buildCandidateTitles(candidate: RemoteTitleCandidate): List<String> = buildList {
		candidate.titleEnglish?.takeIf(String::isNotBlank)?.let(::add)
		candidate.titleRomaji?.takeIf(String::isNotBlank)?.let(::add)
		candidate.titleNative?.takeIf(String::isNotBlank)?.let(::add)
		for (syn in candidate.synonyms) {
			if (syn.isNotBlank()) add(syn)
		}
	}
}
