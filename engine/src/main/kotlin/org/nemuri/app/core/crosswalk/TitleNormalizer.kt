package org.nemuri.app.core.crosswalk

import java.text.Normalizer
import java.util.Locale

/**
 * Deterministic title normalizer producing lowercase alphanumeric slugs and FTS-ready alias tokens
 * by stripping scanlator tags (`[Official]`, `(Colored)`, etc.), edition qualifiers, and punctuation.
 */
object TitleNormalizer {

	private val BRACKETED_TAG_REGEX = Regex("""(\[[^\]\r\n]*\]|\([^\)\r\n]*\)|\{[^\}\r\n]*\}|【[^】\r\n]*】|（[^）\r\n]*）)""")
	private val EDITION_QUALIFIER_REGEX = Regex(
		"""\b(official|colored|full\s*color|uncensored|digital|remastered|webtoon|raw|hd)\b""",
		RegexOption.IGNORE_CASE,
	)
	private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}]+""")
	private val TOKEN_SPLIT_REGEX = Regex("""[^\p{L}\p{Nd}]+""")
	private val MULTI_SPACE_REGEX = Regex("""\s+""")
	private val ALT_TITLE_SPLIT_REGEX = Regex("""[\n|]|;\s+""")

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
		val cleaned = stripped.replace(MULTI_SPACE_REGEX, " ").trim()
		return cleaned.ifBlank { raw.trim() }
	}

	fun normalize(raw: String): String = toCleanSlug(raw)

	fun toNormalizedTokens(raw: String): Set<String> {
		if (raw.isBlank()) return emptySet()
		val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
		var stripped = BRACKETED_TAG_REGEX.replace(nfkc, " ")
		stripped = EDITION_QUALIFIER_REGEX.replace(stripped, " ")
		val lower = stripped.lowercase(Locale.ROOT)
		return TOKEN_SPLIT_REGEX.split(lower)
			.asSequence()
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.toCollection(LinkedHashSet())
	}

	fun jaccardSimilarity(a: Set<String>, b: Set<String>): Float {
		if (a.isEmpty() || b.isEmpty()) return 0f
		val smaller = if (a.size <= b.size) a else b
		val larger = if (a.size <= b.size) b else a
		var intersection = 0
		for (token in smaller) {
			if (token in larger) intersection++
		}
		if (intersection == 0) return 0f
		val union = a.size + b.size - intersection
		return intersection.toFloat() / union.toFloat()
	}

	fun extractAltTitles(altTitle: String?): List<String> {
		if (altTitle.isNullOrBlank()) return emptyList()
		return altTitle.split(ALT_TITLE_SPLIT_REGEX)
			.map { it.trim() }
			.filter { it.isNotEmpty() }
	}

	data class LibraryClusterCandidate(
		val mangaId: Long,
		val title: String,
		val altTitles: List<String> = emptyList(),
		val trackerIds: Set<String> = emptySet(),
	)

	data class LibraryTitleCluster(
		val canonicalSlug: String,
		val canonicalTitle: String,
		val members: List<LibraryClusterCandidate>,
		val mergedSlugs: Set<String>,
	)

	data class LibraryClusterSummary(
		val clusters: List<LibraryTitleCluster>,
		val totalLibraryCount: Int,
		val linkedCount: Int,
		val canonicalGroupCount: Int,
		val crossSourceDuplicateGroups: Int,
	)

	private const val CLUSTER_JACCARD_THRESHOLD = 0.88f

	fun hasCompatibleNumericTokens(a: Set<String>, b: Set<String>): Boolean {
		val numsA = a.filter { tok -> tok.any(Char::isDigit) }
		val numsB = b.filter { tok -> tok.any(Char::isDigit) }
		return numsA == numsB
	}

	/**
	 * Deterministically clusters [entries] by shared tracker key, normalized slug, or token Jaccard
	 * similarity `>= 0.88f` (with numeric-token guard). Guarantees every input entry — including
	 * singletons of 1 unique title — belongs to a canonical cluster (`linkedCount == entries.size`).
	 */
	fun clusterLibraryTitles(entries: List<LibraryClusterCandidate>): LibraryClusterSummary {
		if (entries.isEmpty()) {
			return LibraryClusterSummary(
				clusters = emptyList(),
				totalLibraryCount = 0,
				linkedCount = 0,
				canonicalGroupCount = 0,
				crossSourceDuplicateGroups = 0,
			)
		}

		class MutableCluster(
			val canonicalSlug: String,
			val canonicalTitle: String,
		) {
			val members = ArrayList<LibraryClusterCandidate>(2)
			val slugs = LinkedHashSet<String>()
			val tokenSets = ArrayList<Pair<Set<String>, List<String>>>(4)
		}

		val clusters = ArrayList<MutableCluster>(entries.size)
		val byTracker = HashMap<String, MutableCluster>(entries.size)
		val bySlug = HashMap<String, MutableCluster>(entries.size * 2)
		val byToken = HashMap<String, MutableList<MutableCluster>>(entries.size * 4)

		for (entry in entries) {
			val rawSlug = toCleanSlug(entry.title)
			val altSlugs = entry.altTitles.mapNotNull { toCleanSlug(it).takeIf(String::isNotEmpty) }
			val primarySlug = rawSlug.ifBlank { altSlugs.firstOrNull() ?: "manga_${entry.mangaId}" }
			val entryTokenSets = buildList {
				toNormalizedTokens(entry.title).takeIf { it.size >= 2 }?.let { toks ->
					add(toks to toks.filter { tok -> tok.any(Char::isDigit) })
				}
				entry.altTitles.forEach { alt ->
					toNormalizedTokens(alt).takeIf { it.size >= 2 }?.let { toks ->
						add(toks to toks.filter { tok -> tok.any(Char::isDigit) })
					}
				}
			}

			var target: MutableCluster? = null
			for (tid in entry.trackerIds) {
				byTracker[tid]?.let {
					target = it
					break
				}
			}
			if (target == null) {
				target = bySlug[primarySlug]
			}
			if (target == null) {
				for (altSlug in altSlugs) {
					bySlug[altSlug]?.let {
						target = it
						break
					}
				}
			}
			if (target == null && entryTokenSets.isNotEmpty()) {
				val seenCandidates = HashSet<MutableCluster>(16)
				var bestScore = CLUSTER_JACCARD_THRESHOLD
				for ((seedTokens, seedNums) in entryTokenSets) {
					for (tok in seedTokens) {
						if (tok.length < 2) continue
						val bucket = byToken[tok] ?: continue
						if (bucket.size > 120) continue
						for (candidate in bucket) {
							if (!seenCandidates.add(candidate)) continue
							for ((candTokens, candNums) in candidate.tokenSets) {
								if (seedNums != candNums) continue
								val sim = jaccardSimilarity(seedTokens, candTokens)
								if (sim >= bestScore) {
									bestScore = sim
									target = candidate
								}
							}
						}
					}
				}
			}

			val assigned = target ?: MutableCluster(
				canonicalSlug = primarySlug,
				canonicalTitle = entry.title.ifBlank { primarySlug },
			).also { clusters += it }

			assigned.members += entry
			assigned.slugs += primarySlug
			bySlug.putIfAbsent(primarySlug, assigned)
			for (altSlug in altSlugs) {
				assigned.slugs += altSlug
				bySlug.putIfAbsent(altSlug, assigned)
			}
			for (tid in entry.trackerIds) {
				byTracker.putIfAbsent(tid, assigned)
			}
			assigned.tokenSets += entryTokenSets
			for ((tokSet, _) in entryTokenSets) {
				for (tok in tokSet) {
					if (tok.length >= 2) {
						byToken.getOrPut(tok) { ArrayList(2) }.add(assigned)
					}
				}
			}
		}

		val finalClusters = clusters.map { c ->
			LibraryTitleCluster(
				canonicalSlug = c.canonicalSlug,
				canonicalTitle = c.canonicalTitle,
				members = c.members,
				mergedSlugs = c.slugs,
			)
		}
		val linkedCount = finalClusters.sumOf { it.members.size }
		val crossGroups = finalClusters.count { c -> c.members.distinctBy { it.mangaId }.size > 1 }
		return LibraryClusterSummary(
			clusters = finalClusters,
			totalLibraryCount = entries.size,
			linkedCount = linkedCount,
			canonicalGroupCount = finalClusters.size,
			crossSourceDuplicateGroups = crossGroups,
		)
	}
}
