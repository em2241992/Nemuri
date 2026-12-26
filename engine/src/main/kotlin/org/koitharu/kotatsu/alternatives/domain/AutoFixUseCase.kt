package org.koitharu.kotatsu.alternatives.domain

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koitharu.kotatsu.core.exceptions.CloudFlareBlockedException
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.core.model.chaptersCount
import org.koitharu.kotatsu.core.model.isBroken
import org.koitharu.kotatsu.core.model.isExternalSource
import org.koitharu.kotatsu.core.model.parcelable.ParcelableManga
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.parsers.exception.TooManyRequestExceptions
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

class SourceCircuitBreaker(private val failureThreshold: Int = 2) {
	private val failureCounts = ConcurrentHashMap<String, AtomicInteger>()
	private val trippedReasons = ConcurrentHashMap<String, String>()

	fun isOpen(sourceName: String): Boolean = trippedReasons.containsKey(sourceName)

	fun recordSuccess(sourceName: String) {
		failureCounts.remove(sourceName)
	}

	fun recordFailure(sourceName: String, error: Throwable) {
		val reason = when (error) {
			is TooManyRequestExceptions -> "429 Rate Limited"
			is CloudFlareBlockedException -> "Cloudflare Blocked"
			is CloudFlareProtectedException -> "Cloudflare Protected"
			else -> null
		} ?: return
		val count = failureCounts.getOrPut(sourceName) { AtomicInteger(0) }.incrementAndGet()
		if (count >= failureThreshold) {
			trippedReasons.putIfAbsent(sourceName, reason)
		}
	}

	fun trippedSources(): Map<String, String> = HashMap(trippedReasons)
}

class AutoFixUseCase @Inject constructor(
	private val mangaRepositoryFactory: MangaRepository.Factory,
	private val alternativesUseCase: AlternativesUseCase,
	private val migrateUseCase: MigrateUseCase,
	private val mangaDataRepository: MangaDataRepository,
) {

	/**
	 * @param targets source names in priority order. Null is the library "Fix" action: only a broken
	 * entry is replaced, by the healthy match with the most chapters among every enabled source.
	 * Otherwise the entry is always replaced, by the first working match in [targets] order.
	 */
	suspend operator fun invoke(mangaId: Long, targets: List<String>? = null): Pair<Manga, Manga?> {
		val seed = loadSeed(mangaId)
		val replacement = if (targets == null) {
			if (seed.isHealthy()) {
				return seed to null // no fix required
			}
			alternativesUseCase(seed)
				.filter { it.isHealthy() }
				.runningFold<Manga, Manga?>(null) { best, candidate ->
					if (best == null || best < candidate) {
						candidate
					} else {
						best
					}
				}.selectLastWithTimeout(4, 40, TimeUnit.SECONDS)
		} else {
			pickWorking(findCandidates(seed, targets))
		}
		migrateUseCase(seed, replacement ?: throw NoAlternativesException(ParcelableManga(seed)))
		return seed to replacement
	}

	suspend fun loadSeed(mangaId: Long): Manga {
		val local = checkNotNull(
			mangaDataRepository.findMangaById(mangaId, withChapters = true),
		) { "Manga $mangaId not found" }
		return if (!local.source.isBroken && local.chapters.isNullOrEmpty()) {
			withTimeoutOrNull(SEED_DETAILS_TIMEOUT_MS) {
				local.getDetailsSafe()
			} ?: local
		} else {
			local
		}
	}

	/** Every match found in [targets], in [targets] order or sorted by chapter count. */
	suspend fun findCandidates(
		seed: Manga,
		targets: List<String>,
		preferMostChapters: Boolean = false,
		timeoutMs: Long = 20_000L,
		circuitBreaker: SourceCircuitBreaker? = null,
	): List<Manga> {
		val activeTargets = if (circuitBreaker == null) {
			targets
		} else {
			targets.filterNot { circuitBreaker.isOpen(it) }
		}
		if (activeTargets.isEmpty()) return emptyList()

		val found = ArrayList<Manga>()
		withTimeoutOrNull(timeoutMs) {
			alternativesUseCase(
				manga = seed,
				targets = activeTargets,
				onSourceOutcome = { src, err ->
					if (circuitBreaker != null) {
						if (err != null) {
							circuitBreaker.recordFailure(src.name, err)
						} else {
							circuitBreaker.recordSuccess(src.name)
						}
					}
				},
			).toList(found)
		}
		fun priorityIndex(sourceName: String): Int {
			val idx = targets.indexOf(sourceName)
			return if (idx < 0) Int.MAX_VALUE else idx
		}
		return if (preferMostChapters) {
			found.sortedWith(
				compareByDescending<Manga> { cand -> cand.chapters?.maxOfOrNull { ch -> ch.number } ?: -1f }
					.thenByDescending { it.chaptersCount() }
					.thenBy { priorityIndex(it.source.name) },
			)
		} else {
			found.sortedBy { priorityIndex(it.source.name) }
		}
	}

	/** The first candidate whose first chapter actually serves pages (or first candidate when [verifyPages] is false). */
	suspend fun pickWorking(candidates: List<Manga>, verifyPages: Boolean = true): Manga? =
		if (!verifyPages) {
			candidates.firstOrNull { !it.chapters.isNullOrEmpty() } ?: candidates.firstOrNull()
		} else {
			candidates.firstOrNull { it.isHealthy() }
		}

	private suspend fun Manga.isHealthy(): Boolean = runCatchingCancellable {
		val repo = mangaRepositoryFactory.create(source)
		val details = if (this.chapters != null) this else repo.getDetails(this)
		val firstChapter = details.chapters?.firstOrNull() ?: return@runCatchingCancellable false
		val pageUrl = repo.getPageUrl(repo.getPages(details, firstChapter).first())
		pageUrl.toHttpUrlOrNull() != null || (source.isExternalSource() && pageUrl.isNotEmpty())
	}.getOrDefault(false)

	private suspend fun Manga.getDetailsSafe() = runCatchingCancellable {
		mangaRepositoryFactory.create(source).getDetails(this)
	}.getOrDefault(this)

	private operator fun Manga.compareTo(other: Manga) = chaptersCount().compareTo(other.chaptersCount())

	@Suppress("UNCHECKED_CAST", "OPT_IN_USAGE")
	private suspend fun <T> Flow<T>.selectLastWithTimeout(
		count: Int,
		timeout: Long,
		timeUnit: TimeUnit,
	): T? = channelFlow {
		var isClosed = false
		launch {
			delay(timeUnit.toMillis(timeout))
			if (!isClosed) {
				close()
			}
		}
		var prevValue: T? = null
		this@selectLastWithTimeout
			.withIndex()
			.transformWhile { (i, v) ->
				prevValue = v
				emit(v)
				i + 1 < count
			}.catch { e ->
				if (e !is CancellationException) throw e
			}.collect {
				send(it)
			}
		isClosed = true
		send(prevValue)
	}.lastOrNull()

	class NoAlternativesException(val seed: ParcelableManga) : NoSuchElementException()

	private companion object {
		const val SEED_DETAILS_TIMEOUT_MS = 5_000L
	}
}
