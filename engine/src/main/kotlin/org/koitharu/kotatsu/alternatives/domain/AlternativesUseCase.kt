package org.koitharu.kotatsu.alternatives.domain

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.core.model.chaptersCount
import org.koitharu.kotatsu.core.model.getLocale
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.util.almostEquals
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.search.domain.SearchKind
import org.koitharu.kotatsu.search.domain.SearchV2Helper
import org.nemuri.app.core.crosswalk.TitleNormalizer
import java.util.Locale
import javax.inject.Inject

private const val MAX_PARALLELISM = 4
private const val PER_SOURCE_TIMEOUT_MS = 12_000L
private const val MATCH_THRESHOLD = 0.2f
private const val MIN_LOOSE_LENGTH = 4
private val BRACKETED = Regex("""\([^)]*\)|\[[^\]]*\]""")
private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

/** Title and alt titles, lowercased, without bracketed notes, punctuation or a leading "the". */
internal fun Manga.normalizedTitles(): List<String> = (altTitles + title).mapNotNull { raw ->
	raw.lowercase().replace(BRACKETED, " ").replace(NON_WORD, " ").trim().removePrefix("the ").ifEmpty { null }
}.distinct()

internal fun Manga.cleanCrosswalkSlugs(): Set<String> = (altTitles + title)
	.mapNotNull { TitleNormalizer.normalize(it).takeIf(String::isNotEmpty) }
	.toSet()

/** [loose] also accepts one title inside the other as whole words (a subtitle, a sequel). */
internal fun Manga.matchesTitles(
	refNames: List<String>,
	refSlugs: Set<String> = emptySet(),
	loose: Boolean,
	refTokenSets: List<Set<String>> = refNames.map { TitleNormalizer.toNormalizedTokens(it) },
): Boolean {
	if (refSlugs.isNotEmpty() && cleanCrosswalkSlugs().any { it in refSlugs }) {
		return true
	}
	val candTokensList = (altTitles + title).map { TitleNormalizer.toNormalizedTokens(it) }
	return normalizedTitles().any { name ->
		refNames.any { ref ->
			val numericCompatible = candTokensList.any { cTok ->
				refTokenSets.any { rTok -> TitleNormalizer.hasCompatibleNumericTokens(cTok, rTok) }
			}
			val strictMatch = numericCompatible && name.almostEquals(ref, MATCH_THRESHOLD)
			strictMatch || (loose && minOf(name.length, ref.length) >= MIN_LOOSE_LENGTH &&
				(" $name ".contains(" $ref ") || " $ref ".contains(" $name ")))
		}
	}
}

class AlternativesUseCase @Inject constructor(
	private val sourcesRepository: MangaSourcesRepository,
	private val searchHelperFactory: SearchV2Helper.Factory,
	private val mangaRepositoryFactory: MangaRepository.Factory,
) {

	/**
	 * @param targets source names in priority order to search, or null for every enabled source.
	 * @param loose also accept titles that contain one another (a subtitle, a sequel). Only for the
	 * manual screen, where the user picks: auto-fix and migrate would jump to a spin-off.
	 */
	suspend operator fun invoke(
		manga: Manga,
		targets: Collection<String>? = null,
		loose: Boolean = false,
		onSourceOutcome: ((MangaSource, Throwable?) -> Unit)? = null,
	): Flow<Manga> {
		val isNovel = manga.source.isNovelSource
		val targetOrder = targets?.toList()
		val targetRank = targetOrder?.withIndex()?.associate { it.value to it.index }
		val filtered = getSources().filter {
			it != manga.source && it.isNovelSource == isNovel && (targetRank == null || it.name in targetRank)
		}
		if (filtered.isEmpty()) {
			return emptyFlow()
		}
		val sources = if (targetRank != null) {
			filtered.sortedBy { targetRank[it.name] ?: Int.MAX_VALUE }
		} else {
			filtered
		}

		val refNames = manga.normalizedTitles()
		val refSlugs = manga.cleanCrosswalkSlugs()
		val refTokenSets = refNames.map { TitleNormalizer.toNormalizedTokens(it) }
		val preferredLang = manga.source.getLocale()?.language?.lowercase(Locale.ROOT)
			?: Locale.getDefault().language.lowercase(Locale.ROOT)

		val queries = buildList {
			val cleanTitle = TitleNormalizer.toCleanQuery(manga.title).ifBlank { manga.title }
			add(cleanTitle)
			val colonMain = cleanTitle.substringBefore(':').trim()
			if (colonMain.length >= MIN_LOOSE_LENGTH && colonMain != cleanTitle) {
				add(colonMain)
			}
			for (alt in manga.altTitles) {
				val cleanAlt = TitleNormalizer.toCleanQuery(alt)
				if (cleanAlt.length >= MIN_LOOSE_LENGTH && cleanAlt !in this) {
					add(cleanAlt)
					break
				}
			}
		}.distinct().take(3)

		val semaphore = Semaphore(MAX_PARALLELISM)
		return channelFlow {
			for (source in sources) {
				launch {
					var sourceFailure: Throwable? = null
					val best = runCatchingCancellable {
						semaphore.withPermit {
							withTimeoutOrNull(PER_SOURCE_TIMEOUT_MS) {
								val searchHelper = searchHelperFactory.create(source)
								val collected = ArrayList<Manga>()
								val seenIds = HashSet<Long>()
								for (q in queries) {
									val res = runCatchingCancellable {
										searchHelper(q, SearchKind.SIMPLE)?.manga.orEmpty()
									}.onFailure { err ->
										if (sourceFailure == null) sourceFailure = err
									}.getOrDefault(emptyList())
									for (item in res) {
										if (item.id != manga.id && seenIds.add(item.id)) {
											collected.add(item)
										}
									}
									val hasStrict = collected.any {
										it.matchesTitles(refNames, refSlugs, loose = false, refTokenSets = refTokenSets)
									}
									if (hasStrict) break
								}

								val strictHits = collected.filter {
									it.matchesTitles(refNames, refSlugs, loose = false, refTokenSets = refTokenSets)
								}
								val matched = strictHits.ifEmpty {
									if (loose) {
										collected.filter {
											it.matchesTitles(refNames, refSlugs, loose = true, refTokenSets = refTokenSets)
										}
									} else {
										emptyList()
									}
								}
								if (matched.isEmpty()) return@withTimeoutOrNull null

								// Fetch details for at most the top 2 matched hits inside the permit
								val topHits = matched.take(2)
								val detailed = topHits.map { m ->
									async {
										runCatchingCancellable {
											mangaRepositoryFactory.create(m.source).getDetails(m)
										}.onFailure { err ->
											if (sourceFailure == null) sourceFailure = err
										}.getOrDefault(m)
									}
								}.awaitAll()

								detailed.maxWithOrNull(
									compareBy<Manga> { it in strictHits || it.matchesTitles(refNames, refSlugs, loose = false, refTokenSets = refTokenSets) }
										.thenBy { cand ->
											val lang = cand.source.getLocale()?.language?.lowercase(Locale.ROOT)
											lang != null && lang == preferredLang
										}
										.thenBy { cand -> cand.chapters?.maxOfOrNull { ch -> ch.number } ?: -1f }
										.thenBy { it.chaptersCount() }
										.thenBy { cand -> cand.chapters?.maxOfOrNull { ch -> ch.uploadDate } ?: 0L },
								)
							}
						}
					}.onFailure { err ->
						sourceFailure = err
					}.getOrNull()
					onSourceOutcome?.invoke(source, sourceFailure)
					if (best != null) {
						send(best)
					}
				}
			}
		}
	}

	private suspend fun getSources(): List<MangaSource> {
		return sourcesRepository.getEnabledSources().toList()
	}
}
