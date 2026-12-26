package org.koitharu.kotatsu.favourites.domain

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

enum class EditionFlag(
	val key: String,
	val label: String,
	val badgeText: String,
) {
	COLORED("COLORED", "Colored Edition", "🎨 Colored"),
	UNCENSORED("UNCENSORED", "Uncensored / Mature Edition", "🔞 Uncensored"),
	ORIGIN_VARIANT("ORIGIN_VARIANT", "Webcomic / Pre-Serialization", "📜 Webcomic"),
	SPINOFF("SPINOFF", "Spin-Off / Side Story", "🌿 Spin-Off"),
}

data class ParsedTitleSignature(
	val rawTitle: String,
	val cleanCoreTitle: String,
	val wordTokens: List<String>,
	val partOrSequelMarker: String?,
	val editionFlags: Set<EditionFlag>,
	val wordTokenSet: Set<String> = wordTokens.toHashSet(),
	val yearMarker: String? = null,
	val compactSlug: String = wordTokens.joinToString(""),
	val numericTokens: Set<String> = wordTokens.filterTo(HashSet()) { tok -> tok.any(Char::isDigit) },
) {
	val hasNonStandardEdition: Boolean
		get() = editionFlags.any { it != EditionFlag.SPINOFF }
}

object TitleSignatureParser {

	private val BRACKET_SEGMENT_REGEX = Regex("""\[([^\]]+)\]|\(([^)]+)\)|\{([^\}]+)\}|【([^】]+)】|《([^》]+)》|（([^）]+)）""")

	private val COLORED_REGEX = Regex(
		"""\b(full[\s-]*colou?r(?:ed)?|digital[\s-]*colou?r(?:ed)?|fan[\s-]*colou?r(?:ed)?|official[\s-]*colou?r(?:ed)?|colou?red(?:\s+edition|\s+ver\.?)?|all[\s-]*colou?r)\b""",
		RegexOption.IGNORE_CASE,
	)

	private val UNCENSORED_REGEX = Regex(
		"""\b(uncensored|decensored|untrimmed|mature[\s-]*(?:version|ver\.?|edition)|r[\s-]*18[\s-]*(?:version|ver\.?|edition)?|18\+[\s-]*(?:version|edition)|censored[\s-]*(?:version|edition))\b""",
		RegexOption.IGNORE_CASE,
	)

	private val ORIGIN_VARIANT_REGEX = Regex(
		"""\b(original[\s-]*webcomic|web[\s-]*comic|pre[\s-]*seriali[sz](?:ation|ed)|one[\s-]*shot|oneshot|pilot(?:\s+chapter|\s+ver\.?)?|draft[\s-]*version|prototype)\b""",
		RegexOption.IGNORE_CASE,
	)

	private val BRACKET_ORIGIN_EDITION_REGEX = Regex(
		"""^(?:magazine|seriali[sz](?:ation|ed)|pre[\s-]*seriali[sz](?:ation|ed)|tankou?bon|web[\s-]*(?:comic|ver\.?|version|edition)|twitter|pixiv|doujin(?:shi)?|self[\s-]*published)(?:\s+(?:ver\.?|version|edition))?$""",
		RegexOption.IGNORE_CASE,
	)

	private val SPINOFF_REGEX = Regex(
		"""\b(gaiden|side[\s-]*stor(?:y|ies)|spin[\s-]*off|spinoff|anthology|4[\s-]*koma|yonkoma|after[\s-]*story|extra[\s-]*story|omake|official[\s-]*comic[\s-]*anthology|prequel|sequel|another[\s-]*story|sub[\s-]*story|doujinshi|fanbook|guidebook|artbook|remake|reboot|alternative|parallel|kanzenban|omnibus)\b""",
		RegexOption.IGNORE_CASE,
	)

	private val NOVEL_TITLE_MARKER_REGEX = Regex(
		"""(?:\b(?:light|web)\s*novel\b|\[\s*(?:ln|wn)\s*\]|\(\s*(?:ln|wn)\s*\))""",
		RegexOption.IGNORE_CASE,
	)
	private val BRACKET_YEAR_REGEX = Regex("""^(19[5-9][0-9]|20[0-4][0-9])$""")
	private val BRACKET_SEQUEL_NUM_REGEX = Regex("""^(0|[2-9]|1[0-9]|ii|iii|iv|v|vi|vii|viii|ix|x|xi|xii)$""", RegexOption.IGNORE_CASE)

	private val COLON_RE_REGEX = Regex("""(?::\s*re\b|\bre\s*:(?!\s*zero))""", RegexOption.IGNORE_CASE)
	private val PART_SEASON_REGEX = Regex(
		"""\b(?:part|season|cour|arc|act|phase|book|stage)\s*([0-9]+|ii|iii|iv|v|vi|vii|viii|ix|x|xi|xii)\b""",
		RegexOption.IGNORE_CASE,
	)
	private val SHORT_SEASON_REGEX = Regex("""\bs([2-9]|[1-9][0-9])\b""", RegexOption.IGNORE_CASE)
	private val ORDINAL_SEASON_REGEX = Regex("""\b([2-9]|[1-9][0-9])(?:nd|rd|th)\s+season\b""", RegexOption.IGNORE_CASE)
	private val TRAILING_ROMAN_REGEX = Regex("""\s+(ii|iii|iv|v|vi|vii|viii|ix|x|xi|xii)\s*$""", RegexOption.IGNORE_CASE)
	private val TRAILING_NUMBER_REGEX = Regex("""\s+(0|[2-9]|1[0-9])\s*$""")

	private val NOISE_WORDS = setOf(
		"official",
		"digital",
		"scan",
		"scans",
		"scanlation",
		"manga",
		"manhwa",
		"manhua",
		"webtoon",
		"tapas",
		"tappytoon",
		"lezhin",
		"manta",
		"pocket",
		"comics",
		"comic",
		"version",
		"ver",
		"edition",
		"english",
		"eng",
		"raw",
		"hq",
		"hd",
		"remastered",
	)

	private val STOP_WORDS = setOf("the", "a", "an")
	private val BRACKET_NOISE_LANG_TOKENS = setOf("en", "eng", "jp", "jpn", "kr", "kor", "cn", "chn", "raw", "scan", "scans")
	private val APOSTROPHE_REGEX = Regex("""['’`]""")
	private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
	private val WHITESPACE_REGEX = Regex("""\s+""")
	// Strip Latin/combining accents while preserving Japanese kana dakuten (\u3099) & handakuten (\u309A).
	private val DIACRITICS_REGEX = Regex("""[\p{M}&&[^\u3099\u309A]]+""")
	private val TRAILING_NUMBER_SKIP_WORDS = setOf(
		"level", "lv", "lvl", "no", "number", "room", "district", "ward", "unit",
		"type", "rank", "tier", "class", "age", "year", "chapter", "vol", "volume",
	)
	private val AUTHOR_STOP_WORDS = setOf("unknown", "various", "anonymous", "studio", "team", "and")

	fun isNovelTitle(title: String, tags: Collection<String> = emptyList()): Boolean {
		if (NOVEL_TITLE_MARKER_REGEX.containsMatchIn(title)) return true
		return tags.any { tag ->
			val lower = tag.trim().lowercase(Locale.ROOT)
			lower == "light novel" || lower == "web novel" || lower == "novel"
		}
	}

	fun extractEditionFlagsFromTags(tags: Collection<String>): Set<EditionFlag> {
		if (tags.isEmpty()) return emptySet()
		val flags = mutableSetOf<EditionFlag>()
		for (tag in tags) {
			if (isColoredTag(tag)) flags.add(EditionFlag.COLORED)
			if (isUncensoredTag(tag)) flags.add(EditionFlag.UNCENSORED)
			if (isOriginVariantTag(tag)) flags.add(EditionFlag.ORIGIN_VARIANT)
			if (isSpinoffTag(tag)) flags.add(EditionFlag.SPINOFF)
		}
		return flags
	}

	fun parse(
		rawTitle: String,
		tags: Collection<String> = emptyList(),
	): ParsedTitleSignature {
		val normalizedFull = stripDiacritics(rawTitle).trim()
		val tagFlags = extractEditionFlagsFromTags(tags)
		if (tags.isNotEmpty()) {
			val combinedTagText = buildString {
				for (tag in tags) {
					append(stripDiacritics(tag))
					append(' ')
				}
			}
			val combined = "$normalizedFull $combinedTagText"
			val extra = mutableSetOf<EditionFlag>().apply { addAll(tagFlags) }
			if (COLORED_REGEX.containsMatchIn(combined)) extra.add(EditionFlag.COLORED)
			if (UNCENSORED_REGEX.containsMatchIn(combined)) extra.add(EditionFlag.UNCENSORED)
			if (SPINOFF_REGEX.containsMatchIn(combined)) extra.add(EditionFlag.SPINOFF)
			return parseNormalized(rawTitle, normalizedFull, extra)
		}
		return parseNormalized(rawTitle, normalizedFull, tagFlags)
	}

	fun parse(
		rawTitle: String,
		precomputedTagFlags: Set<EditionFlag>,
	): ParsedTitleSignature {
		val normalizedFull = stripDiacritics(rawTitle).trim()
		return parseNormalized(rawTitle, normalizedFull, precomputedTagFlags)
	}

	private fun parseNormalized(
		rawTitle: String,
		normalizedFull: String,
		baseFlags: Set<EditionFlag>,
	): ParsedTitleSignature {
		val flags = if (baseFlags.isEmpty()) mutableSetOf() else baseFlags.toMutableSet()
		if (COLORED_REGEX.containsMatchIn(normalizedFull)) {
			flags.add(EditionFlag.COLORED)
		}
		if (UNCENSORED_REGEX.containsMatchIn(normalizedFull)) {
			flags.add(EditionFlag.UNCENSORED)
		}
		if (ORIGIN_VARIANT_REGEX.containsMatchIn(normalizedFull)) {
			flags.add(EditionFlag.ORIGIN_VARIANT)
		}
		if (SPINOFF_REGEX.containsMatchIn(normalizedFull)) {
			flags.add(EditionFlag.SPINOFF)
		}

		var working = normalizedFull
		var yearMarker: String? = null
		var partMarker: String? = null

		if (COLON_RE_REGEX.containsMatchIn(working)) {
			partMarker = "re"
			working = COLON_RE_REGEX.replace(working, " ")
		}

		// Strip bracketed annotations while preserving sequel, year, edition markers, and mid-title parentheticals
		val workingSnapshot = working
		working = BRACKET_SEGMENT_REGEX.replace(workingSnapshot) { match ->
			val inner = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.trim().orEmpty()
			val sequelInside = extractSequelMarker(inner)
			val isOriginInside = BRACKET_ORIGIN_EDITION_REGEX.matches(inner)
			if (isOriginInside) {
				flags.add(EditionFlag.ORIGIN_VARIANT)
			}
			val isYearInside = BRACKET_YEAR_REGEX.matches(inner)
			val isSequelNumInside = BRACKET_SEQUEL_NUM_REGEX.matches(inner)
			if (sequelInside != null && partMarker == null) {
				partMarker = sequelInside
			} else if (isYearInside && yearMarker == null) {
				yearMarker = inner
			} else if (isSequelNumInside && partMarker == null) {
				partMarker = romanToIntString(inner)
			}

			val innerWords = inner
				.lowercase(Locale.ROOT)
				.replace(NON_ALNUM_REGEX, " ")
				.trim()
				.split(WHITESPACE_REGEX)
				.filter { it.isNotBlank() }
			val isKnownMetadataBracket = sequelInside != null ||
				isYearInside ||
				isSequelNumInside ||
				isOriginInside ||
				COLORED_REGEX.containsMatchIn(inner) ||
				UNCENSORED_REGEX.containsMatchIn(inner) ||
				ORIGIN_VARIANT_REGEX.containsMatchIn(inner) ||
				SPINOFF_REGEX.containsMatchIn(inner) ||
				NOVEL_TITLE_MARKER_REGEX.containsMatchIn(inner) ||
				(innerWords.isNotEmpty() && innerWords.all { it in NOISE_WORDS || it in BRACKET_NOISE_LANG_TOKENS })

			val hasBefore = workingSnapshot.substring(0, match.range.first).any(Char::isLetterOrDigit)
			val hasAfter = workingSnapshot.substring(match.range.last + 1).any(Char::isLetterOrDigit)
			if (hasBefore && hasAfter && !isKnownMetadataBracket) {
				if (inner.equals("moto", ignoreCase = true)) {
					flags.add(EditionFlag.SPINOFF)
				}
				" $inner "
			} else {
				" "
			}
		}

		if (partMarker == null) {
			partMarker = extractSequelMarker(working)
		}

		// Remove detected edition/sequel phrases from core title
		working = COLORED_REGEX.replace(working, " ")
		working = UNCENSORED_REGEX.replace(working, " ")
		working = ORIGIN_VARIANT_REGEX.replace(working, " ")
		working = SPINOFF_REGEX.replace(working, " ")
		working = PART_SEASON_REGEX.replace(working, " ")
		working = SHORT_SEASON_REGEX.replace(working, " ")
		working = ORDINAL_SEASON_REGEX.replace(working, " ")

		if (partMarker == null) {
			TRAILING_ROMAN_REGEX.find(working)?.let { m ->
				val prefix = working.substring(0, m.range.first).trim()
				if (prefix.length >= 3) {
					partMarker = romanToIntString(m.groupValues[1])
					working = prefix
				}
			}
		}
		if (partMarker == null) {
			TRAILING_NUMBER_REGEX.find(working)?.let { m ->
				val prefix = working.substring(0, m.range.first).trim()
				val lastWord = prefix.substringAfterLast(' ').lowercase(Locale.ROOT)
				if (prefix.length >= 4 && lastWord !in TRAILING_NUMBER_SKIP_WORDS) {
					partMarker = m.groupValues[1]
					working = prefix
				}
			}
		}

		// Treat explicit "1" ("Season 1" / "Part 1") neutrally vs unsuffixed titles
		if (partMarker == "1") {
			partMarker = null
		}

		val rawTokens = working
			.lowercase(Locale.ROOT)
			.replace(APOSTROPHE_REGEX, "")
			.replace(NON_ALNUM_REGEX, " ")
			.trim()
			.split(WHITESPACE_REGEX)
			.filter { it.isNotBlank() }

		val filteredNoise = rawTokens.filterNot { it in NOISE_WORDS }
		val baseTokens = filteredNoise.ifEmpty { rawTokens }
		val coreTokens = if (baseTokens.size > 1 && baseTokens.first() in STOP_WORDS) {
			baseTokens.drop(1)
		} else {
			baseTokens
		}

		val cleanCore = coreTokens.joinToString(" ")

		return ParsedTitleSignature(
			rawTitle = rawTitle,
			cleanCoreTitle = cleanCore,
			wordTokens = coreTokens,
			partOrSequelMarker = partMarker,
			editionFlags = flags,
			yearMarker = yearMarker,
		)
	}

	fun wordJaccard(a: ParsedTitleSignature, b: ParsedTitleSignature): Float {
		if (a.cleanCoreTitle.isBlank() || b.cleanCoreTitle.isBlank()) return 0f
		if (a.cleanCoreTitle == b.cleanCoreTitle) return 1f
		if (a.compactSlug.isNotEmpty() && a.compactSlug == b.compactSlug) return 0.96f
		// Short 1-word titles (<= 10 chars) require exact core/compact match or high CJK/typo similarity
		if ((a.wordTokens.size <= 1 && a.cleanCoreTitle.length <= 10) ||
			(b.wordTokens.size <= 1 && b.cleanCoreTitle.length <= 10)
		) {
			return 0f
		}
		val setA = a.wordTokenSet
		val setB = b.wordTokenSet
		if (setA.isEmpty() || setB.isEmpty()) return 0f
		val intersection = if (setA.size <= setB.size) {
			setA.count { it in setB }
		} else {
			setB.count { it in setA }
		}
		if (intersection == 0) return 0f
		val union = setA.size + setB.size - intersection
		return if (union <= 0) 0f else intersection.toFloat() / union.toFloat()
	}

	fun wordJaccardAtLeast(a: ParsedTitleSignature, b: ParsedTitleSignature, minThreshold: Float): Float {
		if (a.cleanCoreTitle.isBlank() || b.cleanCoreTitle.isBlank()) return 0f
		if (a.cleanCoreTitle == b.cleanCoreTitle) return 1f
		if (a.compactSlug.isNotEmpty() && a.compactSlug == b.compactSlug) return 0.96f
		val sizeA = a.wordTokenSet.size
		val sizeB = b.wordTokenSet.size
		if (sizeA == 0 || sizeB == 0) return 0f
		val minSize = if (sizeA <= sizeB) sizeA else sizeB
		val maxSize = if (sizeA >= sizeB) sizeA else sizeB
		if (minSize.toFloat() < minThreshold * maxSize.toFloat()) return 0f
		return wordJaccard(a, b)
	}

	fun characterSimilarity(a: ParsedTitleSignature, b: ParsedTitleSignature): Float {
		val slugA = a.compactSlug
		val slugB = b.compactSlug
		if (slugA.length < 4 || slugB.length < 4) return 0f
		if (slugA == slugB) return 1f
		val maxLen = max(slugA.length, slugB.length)
		if (abs(slugA.length - slugB.length) > (maxLen * 0.25f).toInt().coerceAtLeast(2)) return 0f
		val dist = levenshteinDistance(slugA, slugB)
		return (1f - dist.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
	}

	fun isHardVeto(
		isNovelA: Boolean,
		isNovelB: Boolean,
		sigA: ParsedTitleSignature,
		sigB: ParsedTitleSignature,
	): Boolean {
		if (isNovelA != isNovelB) return true
		if (sigA.partOrSequelMarker != sigB.partOrSequelMarker) return true
		if (sigA.yearMarker != null && sigB.yearMarker != null && sigA.yearMarker != sigB.yearMarker) return true
		if (sigA.numericTokens != sigB.numericTokens) return true
		if ((EditionFlag.SPINOFF in sigA.editionFlags) != (EditionFlag.SPINOFF in sigB.editionFlags)) return true
		return false
	}

	fun hasEditionDifference(sigA: ParsedTitleSignature, sigB: ParsedTitleSignature): Boolean {
		val edA = sigA.editionFlags - EditionFlag.SPINOFF
		val edB = sigB.editionFlags - EditionFlag.SPINOFF
		return edA != edB
	}

	fun hasStrictSubtitleExtension(sigA: ParsedTitleSignature, sigB: ParsedTitleSignature): Boolean {
		val a = sigA.wordTokens
		val b = sigB.wordTokens
		if (a.size < 2 || b.size < 2 || a.size == b.size) return false
		val shorter = if (a.size < b.size) a else b
		val longer = if (a.size < b.size) b else a
		return longer.subList(0, shorter.size) == shorter
	}

	fun hasAuthorConflict(authorA: String?, authorB: String?): Boolean =
		hasAuthorConflict(tokenizeAuthor(authorA), tokenizeAuthor(authorB))

	fun hasAuthorConflict(tokensA: Set<String>, tokensB: Set<String>): Boolean {
		if (tokensA.isEmpty() || tokensB.isEmpty()) return false
		val hasLatinA = tokensA.any { t -> t.any { it in 'a'..'z' } }
		val hasLatinB = tokensB.any { t -> t.any { it in 'a'..'z' } }
		// Avoid false vetoes when one source stores Japanese/Korean/Chinese script and another romanizes it
		if (hasLatinA != hasLatinB) return false
		return tokensA.none { it in tokensB }
	}

	fun tokenizeAuthor(author: String?): Set<String> {
		if (author.isNullOrBlank()) return emptySet()
		return stripDiacritics(author)
			.lowercase(Locale.ROOT)
			.replace(NON_ALNUM_REGEX, " ")
			.trim()
			.split(WHITESPACE_REGEX)
			.filter { it.length >= 2 && it !in AUTHOR_STOP_WORDS }
			.toSet()
	}

	private fun extractSequelMarker(text: String): String? {
		PART_SEASON_REGEX.find(text)?.let { return romanToIntString(it.groupValues[1]) }
		SHORT_SEASON_REGEX.find(text)?.let { return it.groupValues[1] }
		ORDINAL_SEASON_REGEX.find(text)?.let { return it.groupValues[1] }
		return null
	}

	private fun romanToIntString(token: String): String = when (token.lowercase(Locale.ROOT)) {
		"ii" -> "2"
		"iii" -> "3"
		"iv" -> "4"
		"v" -> "5"
		"vi" -> "6"
		"vii" -> "7"
		"viii" -> "8"
		"ix" -> "9"
		"x" -> "10"
		"xi" -> "11"
		"xii" -> "12"
		else -> token.lowercase(Locale.ROOT)
	}

	private fun isColoredTag(tag: String): Boolean {
		val lower = tag.trim().lowercase(Locale.ROOT)
		return lower == "full color" || lower == "full colour" || lower == "colored" ||
			lower == "official colored" || lower == "digital colored" || lower == "fan colored"
	}

	private fun isUncensoredTag(tag: String): Boolean {
		val lower = tag.trim().lowercase(Locale.ROOT)
		return lower == "uncensored" || lower == "decensored"
	}

	private fun isOriginVariantTag(tag: String): Boolean {
		val lower = tag.trim().lowercase(Locale.ROOT)
		return lower == "oneshot" || lower == "one-shot" || lower == "pre-serialization" ||
			lower == "pre-serialized" || lower == "magazine" || lower == "serialization" ||
			lower == "serialized" || lower == "original webcomic" || lower == "webcomic" ||
			lower == "twitter" || lower == "pixiv"
	}

	private fun isSpinoffTag(tag: String): Boolean {
		val lower = tag.trim().lowercase(Locale.ROOT)
		return lower == "spin-off" || lower == "spinoff" || lower == "anthology" ||
			lower == "4-koma" || lower == "yonkoma" || lower == "side story" || lower == "gaiden"
	}

	private fun stripDiacritics(input: String): String {
		val decomposed = Normalizer.normalize(input, Normalizer.Form.NFKD)
		return Normalizer.normalize(decomposed.replace(DIACRITICS_REGEX, ""), Normalizer.Form.NFC)
	}

	private fun levenshteinDistance(a: String, b: String): Int {
		val n = a.length
		val m = b.length
		var prev = IntArray(m + 1) { it }
		var curr = IntArray(m + 1)
		for (i in 1..n) {
			curr[0] = i
			val ca = a[i - 1]
			for (j in 1..m) {
				val cost = if (ca == b[j - 1]) 0 else 1
				curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
			}
			val tmp = prev
			prev = curr
			curr = tmp
		}
		return prev[m]
	}
}
