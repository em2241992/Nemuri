package org.nemuri.app.ui.explore

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import org.koitharu.kotatsu.ai.domain.LibraryResonanceHit
import org.koitharu.kotatsu.ai.domain.StoryResonanceUseCase
import org.koitharu.kotatsu.core.exceptions.CloudFlareBlockedException
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.parsers.exception.TooManyRequestExceptions
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.search.domain.MangaSearchRepository
import org.koitharu.kotatsu.search.domain.SearchKind
import org.koitharu.kotatsu.search.domain.SearchResults
import org.koitharu.kotatsu.search.domain.SearchV2Helper
import org.nemuri.app.core.crosswalk.CrosswalkResolver
import org.nemuri.app.core.crosswalk.SmartAliasHelper
import org.nemuri.app.ui.components.NemuriToastManager
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

enum class SearchScopeFilter(val label: String) {
	ALL("All Sources"),
	PINNED("Pinned"),
	MANGA("Manga"),
	NOVELS("Novels"),
}

@Immutable
data class GlobalSearchSourceSection(
	val source: MangaSource,
	val sourceName: String,
	val sourceTitle: String,
	val isNovel: Boolean,
	val items: List<Manga>,
	val matchedAlias: String? = null,
)

@Immutable
data class GlobalSearchSourceError(
	val source: MangaSource,
	val sourceName: String,
	val sourceTitle: String,
	val message: String,
	val cloudFlareException: CloudFlareProtectedException? = null,
	val interactiveException: InteractiveActionRequiredException? = null,
)

@Immutable
data class GlobalSearchUiState(
	val query: String = "",
	val activeQuery: String = "",
	val expandedAliases: List<String> = emptyList(),
	val libraryResonanceHits: List<LibraryResonanceHit> = emptyList(),
	val searchKind: SearchKind = SearchKind.SIMPLE,
	val scopeFilter: SearchScopeFilter = SearchScopeFilter.ALL,
	val recentQueries: List<String> = emptyList(),
	val sections: List<GlobalSearchSourceSection> = emptyList(),
	val sourceErrors: List<GlobalSearchSourceError> = emptyList(),
	val favouriteIds: Set<Long> = emptySet(),
	val categories: List<FavouriteCategory> = emptyList(),
	val defaultCategoryId: Long = 0L,
	val isSearching: Boolean = false,
	val completedCount: Int = 0,
	val totalCount: Int = 0,
)

@HiltViewModel
class GlobalSearchViewModel @Inject constructor(
	@ApplicationContext private val context: Context,
	private val sourcesRepository: MangaSourcesRepository,
	private val searchRepository: MangaSearchRepository,
	private val searchV2HelperFactory: SearchV2Helper.Factory,
	private val searchCache: GlobalSearchCache,
	private val favouritesRepository: FavouritesRepository,
	private val crosswalkResolver: CrosswalkResolver,
	private val storyResonanceUseCase: StoryResonanceUseCase,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val _uiState = MutableStateFlow(GlobalSearchUiState())
	val uiState: StateFlow<GlobalSearchUiState> = _uiState.asStateFlow()

	private var initializedWith: String? = null
	private var searchJob: Job? = null
	private val activeRetryJobs = CopyOnWriteArrayList<Job>()
	private val searchGeneration = AtomicLong(0L)

	init {
		loadRecentQueries()
		viewModelScope.launch {
			favouritesRepository.observeAllMangaIds()
				.flowOn(Dispatchers.IO)
				.catch { }
				.collect { ids ->
					_uiState.update { it.copy(favouriteIds = ids) }
				}
		}
		viewModelScope.launch {
			favouritesRepository.observeCategoriesForLibrary()
				.flowOn(Dispatchers.IO)
				.catch { }
				.collect { cats ->
					_uiState.update {
						it.copy(
							categories = cats,
							defaultCategoryId = favouritesRepository.defaultCategoryId,
						)
					}
				}
		}
	}

	fun batchAddToLibrary(mangas: Collection<Manga>, categoryIds: Set<Long>) {
		val list = mangas.toList()
		if (list.isEmpty()) return
		val activeQuery = _uiState.value.activeQuery
		val activeAliases = _uiState.value.expandedAliases
		viewModelScope.launch(Dispatchers.IO) {
			val addedCount = runCatchingCancellable {
				favouritesRepository.batchAddToCategories(list, categoryIds)
			}.getOrDefault(0)
			viewModelScope.launch(Dispatchers.IO) {
				runCatchingCancellable { crosswalkResolver.matchLibraryTitlesInMemory() }
				val queryPool = (listOfNotNull(activeQuery.takeIf(String::isNotBlank)) + activeAliases).distinct()
				for (manga in list) {
					val matchingPreResolved = if (queryPool.isNotEmpty() &&
						SmartAliasHelper.matchesQueryLocally(activeQuery, manga.title, manga.altTitles, activeAliases)
					) {
						queryPool
					} else {
						emptyList()
					}
					runCatchingCancellable {
						crosswalkResolver.captureAliasesForManga(
							manga = manga,
							preResolvedAliases = matchingPreResolved,
						)
					}
				}
			}
			toastManager.show(
				if (addedCount > 0) {
					"Added $addedCount series to Library"
				} else {
					"Selected series are already in Library"
				},
			)
		}
	}

	fun bind(initialQuery: String) {
		if (initializedWith == initialQuery) return
		initializedWith = initialQuery
		if (initialQuery.isNotBlank()) {
			_uiState.update { it.copy(query = initialQuery) }
			submitSearch(initialQuery)
		}
	}

	fun setQuery(query: String) {
		_uiState.update { it.copy(query = query) }
	}

	fun setSearchKind(kind: SearchKind) {
		if (_uiState.value.searchKind == kind) return
		_uiState.update { it.copy(searchKind = kind) }
		val current = _uiState.value.activeQuery
		if (current.isNotBlank()) {
			submitSearch(current)
		}
	}

	fun setScopeFilter(scope: SearchScopeFilter) {
		if (_uiState.value.scopeFilter == scope) return
		_uiState.update { it.copy(scopeFilter = scope) }
		val current = _uiState.value.activeQuery
		if (current.isNotBlank()) {
			submitSearch(current)
		}
	}

	fun deleteRecentQuery(query: String) {
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { searchRepository.deleteSearchQuery(query) }
			loadRecentQueries()
		}
	}

	fun clearRecentQueries() {
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { searchRepository.clearSearchHistory() }
			_uiState.update { it.copy(recentQueries = emptyList()) }
			toastManager.show("Search history cleared")
		}
	}

	fun submitSearch(rawQuery: String = _uiState.value.query) {
		val trimmed = rawQuery.trim()
		if (trimmed.isEmpty()) {
			searchGeneration.incrementAndGet()
			searchJob?.cancel()
			cancelRetries()
			_uiState.update {
				it.copy(
					query = "",
					activeQuery = "",
					expandedAliases = emptyList(),
					libraryResonanceHits = emptyList(),
					sections = emptyList(),
					sourceErrors = emptyList(),
					isSearching = false,
					completedCount = 0,
					totalCount = 0,
				)
			}
			return
		}

		val generation = searchGeneration.incrementAndGet()
		searchJob?.cancel()
		cancelRetries()
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { searchRepository.saveSearchQuery(trimmed) }
			loadRecentQueries()
		}

		searchJob = viewModelScope.launch(Dispatchers.IO) {
			sourcesRepository.ensureMihonSourcesLoaded()
			val pinned = sourcesRepository.getPinnedSources()
			val scope = _uiState.value.scopeFilter
			val kind = _uiState.value.searchKind

			val filtered = sourcesRepository.getEnabledSources()
				.filter { source ->
					when (scope) {
						SearchScopeFilter.ALL -> true
						SearchScopeFilter.PINNED -> source in pinned
						SearchScopeFilter.MANGA -> !source.isNovelSource
						SearchScopeFilter.NOVELS -> source.isNovelSource
					}
				}
			val candidates = searchCache.sortSources(filtered, pinned)

			val cachedSections = ArrayList<GlobalSearchSourceSection>()
			val uncachedCandidates = ArrayList<MangaSource>(candidates.size)
			val emptySources = CopyOnWriteArrayList<MangaSource>()
			var cachedHits = 0

			for (source in candidates) {
				val cached = searchCache.get(source.name, trimmed, kind)
				if (cached != null) {
					cachedHits++
					if (cached.isNotEmpty()) {
						cachedSections += GlobalSearchSourceSection(
							source = source,
							sourceName = source.name,
							sourceTitle = source.getTitle(context),
							isNovel = source.isNovelSource,
							items = cached,
						)
					} else {
						emptySources += source
					}
				} else {
					uncachedCandidates += source
				}
			}

			_uiState.update { state ->
				if (searchGeneration.get() != generation) {
					state
				} else {
					state.copy(
						query = trimmed,
						activeQuery = trimmed,
						expandedAliases = emptyList(),
						libraryResonanceHits = emptyList(),
						sections = cachedSections,
						sourceErrors = emptyList(),
						isSearching = uncachedCandidates.isNotEmpty(),
						completedCount = cachedHits,
						totalCount = candidates.size,
					)
				}
			}

			supervisorScope {
				launch {
					val resonanceHits = runCatchingCancellable {
						storyResonanceUseCase.searchLibraryByResonance(trimmed)
					}.getOrDefault(emptyList())
					_uiState.update { state ->
						if (searchGeneration.get() != generation) state else state.copy(libraryResonanceHits = resonanceHits)
					}
				}

				if (candidates.isEmpty()) {
					return@supervisorScope
				}

				val aliasesDeferred = async {
					val plan = runCatchingCancellable {
						crosswalkResolver.resolveSmartSearchAliases(trimmed)
					}.getOrDefault(org.nemuri.app.core.crosswalk.SmartSearchAliasPlan())
					_uiState.update { state ->
						if (searchGeneration.get() != generation) state else state.copy(expandedAliases = plan.displayChips)
					}
					plan
				}

				val semaphore = Semaphore(MAX_CONCURRENT_SOURCES)
				uncachedCandidates.map { source ->
					async {
						semaphore.withPermit {
							queryOneSource(
								generation = generation,
								source = source,
								query = trimmed,
								kind = kind,
								emptySources = emptySources,
							)
						}
					}
				}.awaitAll()

				val aliasPlan = aliasesDeferred.await()
				val fallbackQueries = aliasPlan.autoFallbackQueries
				if (
					fallbackQueries.isNotEmpty() &&
					searchGeneration.get() == generation &&
					emptySources.isNotEmpty()
				) {
					emptySources.take(ALIAS_FALLBACK_MAX_SOURCES).map { source ->
						async {
							semaphore.withPermit {
								runAliasFallback(
									generation = generation,
									source = source,
									primaryQuery = trimmed,
									fallbackQueries = fallbackQueries,
									kind = kind,
								)
							}
						}
					}.awaitAll()
				}
			}

			_uiState.update { state ->
				if (searchGeneration.get() != generation) state else state.copy(isSearching = false)
			}
		}
	}

	fun retrySource(source: MangaSource) {
		val activeQuery = _uiState.value.activeQuery
		val kind = _uiState.value.searchKind
		if (activeQuery.isBlank()) return
		val generation = searchGeneration.get()

		launchRetryJob {
			searchCache.invalidateSource(source.name)
			searchCache.clearCooldown(source.name)
			_uiState.update { state ->
				if (searchGeneration.get() != generation) {
					state
				} else {
					state.copy(sourceErrors = state.sourceErrors.filterNot { it.sourceName == source.name })
				}
			}
			val foundItems = executeAndApplyRetry(
				generation = generation,
				source = source,
				activeQuery = activeQuery,
				kind = kind,
				incrementProgress = false,
			)
			if (foundItems == false && searchGeneration.get() == generation) {
				toastManager.show("No results from ${source.getTitle(context)}")
			}
		}
	}

	fun retryAllFailedSources() {
		val activeQuery = _uiState.value.activeQuery
		val kind = _uiState.value.searchKind
		if (activeQuery.isBlank()) return
		val generation = searchGeneration.get()

		val retryTargets = _uiState.value.sourceErrors
			.filter { it.cloudFlareException == null && it.interactiveException == null }
			.map { it.source }
		if (retryTargets.isEmpty()) return

		val targetNames = retryTargets.mapTo(HashSet()) { it.name }
		retryTargets.forEach { source ->
			searchCache.invalidateSource(source.name)
			searchCache.clearCooldown(source.name)
		}
		_uiState.update { state ->
			if (searchGeneration.get() != generation) {
				state
			} else {
				state.copy(
					sourceErrors = state.sourceErrors.filterNot { it.sourceName in targetNames },
					completedCount = (state.completedCount - retryTargets.size).coerceAtLeast(0),
					isSearching = true,
				)
			}
		}

		launchRetryJob {
			try {
				val semaphore = Semaphore(MAX_CONCURRENT_SOURCES)
				val matchedCount = AtomicInteger(0)
				supervisorScope {
					retryTargets.map { source ->
						async {
							semaphore.withPermit {
								val found = executeAndApplyRetry(
									generation = generation,
									source = source,
									activeQuery = activeQuery,
									kind = kind,
									incrementProgress = true,
								)
								if (found == true) {
									matchedCount.incrementAndGet()
								}
							}
						}
					}.awaitAll()
				}
				if (matchedCount.get() == 0 && searchGeneration.get() == generation) {
					toastManager.show("No results from retried sources")
				}
			} finally {
				if (searchGeneration.get() == generation && searchJob?.isActive != true) {
					_uiState.update { state ->
						if (searchGeneration.get() != generation) state else state.copy(isSearching = false)
					}
				}
			}
		}
	}

	private fun launchRetryJob(block: suspend () -> Unit) {
		val job = viewModelScope.launch(Dispatchers.IO) {
			block()
		}
		activeRetryJobs.add(job)
		job.invokeOnCompletion { activeRetryJobs.remove(job) }
	}

	private fun cancelRetries() {
		activeRetryJobs.forEach { it.cancel() }
		activeRetryJobs.clear()
	}

	private suspend fun executeAndApplyRetry(
		generation: Long,
		source: MangaSource,
		activeQuery: String,
		kind: SearchKind,
		incrementProgress: Boolean,
	): Boolean? {
		val startMs = System.nanoTime() / 1_000_000L
		val outcome = executeSourceSearch(source, activeQuery, kind, RETRY_TIMEOUT_MS)
		val elapsedMs = (System.nanoTime() / 1_000_000L) - startMs
		return outcome.fold(
			onSuccess = { results ->
				searchCache.recordSuccess(source.name, elapsedMs)
				val items = results?.manga.orEmpty().distinctBy { it.id }
				searchCache.put(source.name, activeQuery, kind, items)
				if (items.isNotEmpty()) {
					val section = GlobalSearchSourceSection(
						source = source,
						sourceName = source.name,
						sourceTitle = source.getTitle(context),
						isNovel = source.isNovelSource,
						items = items,
					)
					_uiState.update { state ->
						if (searchGeneration.get() != generation) {
							state
						} else {
							state.copy(
								sections = state.sections.filterNot { it.sourceName == section.sourceName } + section,
								completedCount = if (incrementProgress) {
									(state.completedCount + 1).coerceAtMost(state.totalCount)
								} else {
									state.completedCount
								},
							)
						}
					}
					true
				} else {
					if (incrementProgress) {
						_uiState.update { state ->
							if (searchGeneration.get() != generation) {
								state
							} else {
								state.copy(completedCount = (state.completedCount + 1).coerceAtMost(state.totalCount))
							}
						}
					}
					false
				}
			},
			onFailure = { error ->
				searchCache.recordFailure(source.name, isSevereFailure(error))
				val errEntry = buildErrorEntry(source, error)
				_uiState.update { state ->
					if (searchGeneration.get() != generation) {
						state
					} else {
						state.copy(
							sourceErrors = state.sourceErrors.filterNot { it.sourceName == errEntry.sourceName } + errEntry,
							completedCount = if (incrementProgress) {
								(state.completedCount + 1).coerceAtMost(state.totalCount)
							} else {
								state.completedCount
							},
						)
					}
				}
				null
			},
		)
	}

	private suspend fun queryOneSource(
		generation: Long,
		source: MangaSource,
		query: String,
		kind: SearchKind,
		emptySources: CopyOnWriteArrayList<MangaSource>,
	) {
		val startMs = System.nanoTime() / 1_000_000L
		val result = executeSourceSearch(source, query, kind, SOURCE_SEARCH_TIMEOUT_MS)
		val elapsedMs = (System.nanoTime() / 1_000_000L) - startMs
		result.fold(
			onSuccess = { searchResults ->
				searchCache.recordSuccess(source.name, elapsedMs)
				val items = searchResults?.manga.orEmpty().distinctBy { it.id }
				searchCache.put(source.name, query, kind, items)
				if (items.isNotEmpty()) {
					val section = GlobalSearchSourceSection(
						source = source,
						sourceName = source.name,
						sourceTitle = source.getTitle(context),
						isNovel = source.isNovelSource,
						items = items,
					)
					_uiState.update { state ->
						if (searchGeneration.get() != generation) {
							state
						} else {
							val nextSections = if (state.sections.any { it.sourceName == section.sourceName }) {
								state.sections
							} else {
								state.sections + section
							}
							state.copy(
								sections = nextSections,
								completedCount = state.completedCount + 1,
							)
						}
					}
				} else {
					emptySources += source
					_uiState.update { state ->
						if (searchGeneration.get() != generation) state else state.copy(completedCount = state.completedCount + 1)
					}
				}
			},
			onFailure = { error ->
				searchCache.recordFailure(source.name, isSevereFailure(error))
				val errEntry = buildErrorEntry(source, error)
				_uiState.update { state ->
					if (searchGeneration.get() != generation) {
						state
					} else {
						state.copy(
							sourceErrors = state.sourceErrors.filterNot { it.sourceName == errEntry.sourceName } + errEntry,
							completedCount = state.completedCount + 1,
						)
					}
				}
			},
		)
	}

	private suspend fun runAliasFallback(
		generation: Long,
		source: MangaSource,
		primaryQuery: String,
		fallbackQueries: List<String>,
		kind: SearchKind,
	) {
		for (aliasQuery in fallbackQueries) {
			if (searchGeneration.get() != generation) return
			val fallbackResult = executeSourceSearch(source, aliasQuery, kind, ALIAS_FALLBACK_TIMEOUT_MS)
			val items = fallbackResult.getOrNull()?.manga.orEmpty().distinctBy { it.id }
			if (items.isEmpty()) continue
			searchCache.put(source.name, primaryQuery, kind, items)
			val section = GlobalSearchSourceSection(
				source = source,
				sourceName = source.name,
				sourceTitle = source.getTitle(context),
				isNovel = source.isNovelSource,
				items = items,
				matchedAlias = aliasQuery,
			)
			_uiState.update { state ->
				if (searchGeneration.get() != generation || state.sections.any { it.sourceName == section.sourceName }) {
					state
				} else {
					state.copy(sections = state.sections + section)
				}
			}
			return
		}
	}

	private suspend fun executeSourceSearch(
		source: MangaSource,
		query: String,
		kind: SearchKind,
		timeoutMs: Long,
	): Result<SearchResults?> {
		return try {
			val results = withTimeout(timeoutMs) {
				searchV2HelperFactory.create(source).invoke(query, kind)
			}
			Result.success(results)
		} catch (_: TimeoutCancellationException) {
			currentCoroutineContext().ensureActive()
			Result.failure(SourceSearchTimeoutException(timeoutMs))
		} catch (e: CancellationException) {
			throw e
		} catch (e: Throwable) {
			Result.failure(e)
		}
	}

	private fun isSevereFailure(error: Throwable): Boolean = when (error) {
		is SourceSearchTimeoutException,
		is CloudFlareProtectedException,
		is CloudFlareBlockedException,
		is TooManyRequestExceptions,
		is InteractiveActionRequiredException,
		-> true

		else -> false
	}

	private fun buildErrorEntry(source: MangaSource, error: Throwable): GlobalSearchSourceError =
		GlobalSearchSourceError(
			source = source,
			sourceName = source.name,
			sourceTitle = source.getTitle(context),
			message = if (error is SourceSearchTimeoutException) {
				error.message ?: "Timed out"
			} else {
				error.getDisplayMessage(context.resources)
			},
			cloudFlareException = error as? CloudFlareProtectedException,
			interactiveException = error as? InteractiveActionRequiredException,
		)

	private class SourceSearchTimeoutException(val timeoutMs: Long) :
		Exception("Timed out after ${timeoutMs / 1000}s — tap Retry")

	private fun loadRecentQueries() {
		viewModelScope.launch(Dispatchers.IO) {
			val recent = runCatching { searchRepository.getQuerySuggestion("", 12) }.getOrDefault(emptyList())
			_uiState.update { it.copy(recentQueries = recent) }
		}
	}

	private companion object {
		const val MAX_CONCURRENT_SOURCES = 10
		const val SOURCE_SEARCH_TIMEOUT_MS = 12_000L
		const val ALIAS_FALLBACK_TIMEOUT_MS = 8_000L
		const val RETRY_TIMEOUT_MS = 25_000L
		const val ALIAS_FALLBACK_MAX_SOURCES = 20
	}
}
