package tachiyomi.domain.chapter.service

import java.text.Normalizer

/**
 * Enhanced port of Mihon's ChapterRecognition used by the Mihon compat layer and backup restore
 * to derive a chapter number from the chapter name when the source didn't provide one.
 */
object ChapterRecognition {

	private const val NUMBER_PATTERN = """([0-9]+)(\.[0-9]+)?(\.?[a-z]+)?"""

	private val basic = Regex("""(?:\bch(?:apter)?\.?|\bep(?:isode)?\.?|\bno\.?|#)\s*$NUMBER_PATTERN""")
	private val cjkChapter = Regex("""(?:第\s*)?([0-9]+(?:\.[0-9]+)?)\s*[話话화章回장]""")
	private val multiPart = Regex("""(?:\bch(?:apter)?\.?|\bep(?:isode)?\.?|第|#)?\s*([0-9]+)\s*[-:.]?\s*(?:part|pt\.?)\s*([0-9]+)\b""")
	private val number = Regex(NUMBER_PATTERN)
	private val unwanted = Regex("""\b(?:v|ver|vol|version|volume|season|s|part|arc|book|act|stage)[^a-z0-9]?[0-9]+\b|\((?:19|20)[0-9]{2}\)|\[(?:19|20)[0-9]{2}\]""")
	private val unwantedWhiteSpace = Regex("""\s+(?=extra|special|omake)""")
	private val isoDateHyphen = Regex("""\b([0-9]{4})-([0-9]{1,2})-([0-9]{1,2})\b""")
	private val subChapterHyphen = Regex("""([0-9]+)\s*-\s*([0-9]{1,2})\b""")
	private val trailingRangeHyphen = Regex("""([0-9]+)\s*-\s*([0-9]{3,})\b""")
	private val unitTokenBlacklist = setOf("3d", "2b", "5g", "4g", "4k", "8k", "1080p", "720p")

	fun parseChapterNumber(
		mangaTitle: String,
		chapterName: String,
		chapterNumber: Double? = null,
	): Double {
		if (chapterNumber != null && (chapterNumber == -2.0 || chapterNumber > -1.0)) {
			return chapterNumber
		}

		val normalizedName = Normalizer.normalize(chapterName, Normalizer.Form.NFKC).lowercase()
		val normalizedManga = Normalizer.normalize(mangaTitle, Normalizer.Form.NFKC).lowercase()
		val cleanChapterName = normalizedName
			.let { if (normalizedManga.isNotBlank()) it.replace(normalizedManga, "") else it }
			.trim()
			.replace(isoDateHyphen, " ")
			.replace(',', '.')
			.replace(subChapterHyphen) { m -> "${m.groupValues[1]}.${m.groupValues[2]}" }
			.replace(trailingRangeHyphen) { m -> "${m.groupValues[1]} ${m.groupValues[2]}" }
			.replace(unwantedWhiteSpace, "")

		multiPart.find(cleanChapterName)?.let { match ->
			val major = match.groupValues[1].toDoubleOrNull()
			val part = match.groupValues[2].toIntOrNull()
			if (major != null && part != null && part in 1..99) {
				return major + (part / if (part < 10) 10.0 else 100.0)
			}
		}

		val strippedUnwanted = unwanted.replace(cleanChapterName, " ").trim()
		val working = strippedUnwanted.takeIf { number.containsMatchIn(it) } ?: cleanChapterName

		basic.find(working)?.let { return getChapterNumberFromMatch(it, working) }
		cjkChapter.find(working)?.let { match ->
			match.groupValues[1].toDoubleOrNull()?.let { return it }
		}

		val matches = number.findAll(working).toList()
		if (matches.isEmpty()) {
			return chapterNumber ?: -1.0
		}
		return getChapterNumberFromMatch(matches.first(), working)
	}

	private fun getChapterNumberFromMatch(match: MatchResult, source: String): Double {
		val initial = match.groups[1]?.value?.toDoubleOrNull() ?: return -1.0
		val subChapterDecimal = match.groups[2]?.value
		val subChapterAlpha = match.groups[3]?.value
		val wholeToken = match.value
		val addition = checkForDecimal(subChapterDecimal, subChapterAlpha, wholeToken, source)
		return initial + addition
	}

	private fun checkForDecimal(
		decimal: String?,
		alpha: String?,
		wholeToken: String,
		source: String,
	): Double {
		if (!decimal.isNullOrEmpty()) {
			return decimal.toDoubleOrNull() ?: 0.0
		}
		if (!alpha.isNullOrEmpty()) {
			if ("extra" in alpha) return 0.99
			if ("omake" in alpha) return 0.98
			if ("special" in alpha) return 0.97

			val trimmedAlpha = alpha.trimStart('.')
			if (trimmedAlpha.length == 1 && wholeToken !in unitTokenBlacklist && !("." !in alpha && trimmedAlpha[0] in setOf('d', 'b', 'g', 'k', 'h') && source.contains("$wholeToken ", ignoreCase = true))) {
				return parseAlphaPostFix(trimmedAlpha[0])
			}
		}
		return 0.0
	}

	private fun parseAlphaPostFix(alpha: Char): Double {
		val number = alpha.code - ('a'.code - 1)
		if (number !in 1..9) return 0.0
		return number / 10.0
	}
}
