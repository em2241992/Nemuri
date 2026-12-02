package org.nemuri.app.core.crosswalk

import java.text.Normalizer
import java.util.Locale

/**
 * Deterministic title normalizer producing lowercase alphanumeric slugs and FTS-ready alias tokens
 * by stripping scanlator tags (`[Official]`, `(Colored)`, etc.), edition qualifiers, and punctuation.
 */
object TitleNormalizer {

	private val BRACKETED_TAG_REGEX = Regex("""(\[[^\]\r\n]*]|\([^\)\r\n]*\)|\{[^}\r\n]*}|【[^】\r\n]*】|（[^）\r\n]*）)""")
	private val EDITION_QUALIFIER_REGEX = Regex(
		"""\b(official|colored|full\s*color|uncensored|digital|remastered|webtoon|raw|hd)\b""",
		RegexOption.IGNORE_CASE,
	)
	private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}]+""")
	private val TOKEN_SPLIT_REGEX = Regex("""[^\p{L}\p{Nd}]+""")

	/**
	 * Strips bracketed/parenthesized scanlator & edition tags, edition qualifiers, punctuation, and
	 * whitespace, returning a lowercase alphanumeric slug (preserving CJK / non-Latin letters).
	 */
	fun toCleanSlug(raw: String): String {
		if (raw.isBlank()) return ""
		val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
		var stripped = BRACKETED_TAG_REGEX.replace(nfkc, " ")
		stripped = EDITION_QUALIFIER_REGEX.replace(stripped, " ")
		val slug = NON_ALNUM_REGEX.replace(stripped, "").lowercase(Locale.ROOT)
		if (slug.isNotEmpty()) return slug
		// Fallback when the entire title was enclosed in brackets (e.g. "[Title]").
		return NON_ALNUM_REGEX.replace(nfkc, "").lowercase(Locale.ROOT)
	}

	/**
	 * Builds a deduplicated, FTS4-indexable string of normalized word tokens + clean slugs from all
	 * known title variants (`canonical`, `english`, `romaji`, `native`, `synonyms`, source aliases).
	 */
	fun toSearchableAliases(titles: Collection<String>): String {
		if (titles.isEmpty()) return ""
		val tokens = LinkedHashSet<String>(titles.size * 3)
		for (title in titles) {
			val trimmed = title.trim()
			if (trimmed.isEmpty()) continue
			val nfkc = Normalizer.normalize(trimmed, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
			TOKEN_SPLIT_REGEX.split(nfkc)
				.asSequence()
				.map { it.trim() }
				.filter { it.isNotEmpty() }
				.forEach { tokens.add(it) }
			val slug = toCleanSlug(trimmed)
			if (slug.isNotEmpty()) {
				tokens.add(slug)
			}
		}
		return tokens.joinToString(" ")
	}

	fun toCleanQuery(raw: String): String {
		if (raw.isBlank()) return ""
		val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
		var stripped = BRACKETED_TAG_REGEX.replace(nfkc, " ")
		stripped = EDITION_QUALIFIER_REGEX.replace(stripped, " ")
		val cleaned = stripped.replace(Regex("""\s+"""), " ").trim()
		return cleaned.ifBlank { raw.trim() }
	}

	fun extractAltTitles(altTitle: String?): List<String> {
		if (altTitle.isNullOrBlank()) return emptyList()
		return altTitle.split('\n', ';', '|')
			.map { it.trim() }
			.filter { it.isNotEmpty() }
	}
}
