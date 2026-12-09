package org.nemuri.app.ui.enhance

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.SemanticTitleMatcher
import org.koitharu.kotatsu.alternatives.domain.AlternativesUseCase
import org.koitharu.kotatsu.alternatives.domain.MigrateUseCase
import org.koitharu.kotatsu.alternatives.domain.MigrationOptions
import org.koitharu.kotatsu.core.model.chaptersCount
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.search.domain.SearchKind
import org.koitharu.kotatsu.search.domain.SearchV2Helper
import org.nemuri.app.core.crosswalk.TitleNormalizer
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.NemuriToastManager
import javax.inject.Inject
import javax.inject.Provider

@Immutable
data class MigrationTargetSource(
	val name: String,
	val title: String,
	val isPinned: Boolean = false,
	val isNovel: Boolean = false,
)

@Immutable
data class MigrationCandidateItem(
	val manga: Manga,
	val sourceTitle: String,
	val chaptersCount: Int,
	val latestChapterLabel: String? = null,
	val matchBadge: String = "Exact",
)

@Immutable
data class MigrateMangaUiState(
	val isLoadingSeed: Boolean = true,
	val seed: Manga? = null,
	val seedChaptersCount: Int = 0,
	val seedSourceTitle: String = "",
	val seedLatestChapterLabel: String? = null,
	val seedReadProgressLabel: String? = null,
	val quickQueries: List<String> = emptyList(),
	val manualQuery: String = "",
	val availableSources: List<MigrationTargetSource> = emptyList(),
	val selectedSourceNames: Set<String> = emptySet(),
	val sourceQuery: String = "",
	val looseMatch: Boolean = true,
	val isTargetPickerOpen: Boolean = false,
	val isSearching: Boolean = false,
	val searchDone: Int = 0,
	val searchTotal: Int = 0,
	val hasSearched: Boolean = false,
	val candidates: List<MigrationCandidateItem> = emptyList(),
	val pendingConfirm: MigrationCandidateItem? = null,
	val isMigrating: Boolean = false,
	val isAiEnabled: Boolean = false,
	val isRunningAiFallback: Boolean = false,
	val aiSuggestedQueries: List<String> = emptyList(),
	val aiEngineUsed: String? = null,
)

internal fun formatLatestChapterLabel(chapters: List<MangaChapter>?): String? {
	if (chapters.isNullOrEmpty()) return null
	val latest = chapters.maxByOrNull { if (it.number > 0f) it.number else 0f } ?: return "${chapters.size} ch"
	return if (latest.number > 0f) {
		val num = if (latest.number % 1f == 0f) latest.number.toInt().toString() else latest.number.toString()
		"Ch. $num"
	} else {
		"${chapters.size} ch"
	}
}

@HiltViewModel
class MigrateMangaViewModel @Inject constructor(
	@ApplicationContext private val context: Context,
	private val mangaDataRepository: MangaDataRepository,
	private val historyRepository: HistoryRepository,
	private val sourcesRepository: MangaSourcesRepository,
	private val alternativesUseCaseProvider: Provider<AlternativesUseCase>,
	private val migrateUseCaseProvider: Provider<MigrateUseCase>,
	private val semanticTitleMatcherProvider: Provider<SemanticTitleMatcher>,
	private val searchHelperFactory: SearchV2Helper.Factory,
	private val mangaRepositoryFactoryProvider: Provider<MangaRepository.Factory>,
	private val settings: AppSettings,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val _uiState = MutableStateFlow(MigrateMangaUiState())
	val uiState: StateFlow<MigrateMangaUiState> = _uiState.asStateFlow()

	private var boundId: Long = 0L
	private var searchJob: Job? = null

	fun bind(mangaId: Long) {
		if (boundId == mangaId && _uiState.value.seed != null) return
		boundId = mangaId
		searchJob?.cancel()
		viewModelScope.launch(Dispatchers.IO) {
			_uiState.value = MigrateMangaUiState(isLoadingSeed = true)
			val seed = mangaDataRepository.findMangaById(mangaId, withChapters = true)
				?: MangaTransferCache.get(mangaId)
			if (seed == null) {
				_uiState.update { it.copy(isLoadingSeed = false) }
				return@launch
			}
			val isNovel = seed.source.isNovelSource
			val savedOrder = settings.migrationTargetOrder
			val orderRank = savedOrder.withIndex().associate { (idx, name) -> name to idx }
			val enabled = sourcesRepository.observeEnabledSources().first()
			val targets = enabled
				.filter { it.mangaSource != seed.source && it.isNovelSource == isNovel }
				.map {
					MigrationTargetSource(
						name = it.name,
						title = it.getTitle(context),
						isPinned = it.isPinned,
						isNovel = it.isNovelSource,
					)
				}
				.sortedWith(
					compareBy<MigrationTargetSource> { orderRank[it.name] ?: Int.MAX_VALUE }
						.thenByDescending { it.isPinned }
						.thenBy { it.title },
				)

			val defaultSelected = targets
				.filter { it.name in orderRank || it.isPinned }
				.ifEmpty { targets.take(8) }
				.take(12)
				.mapTo(HashSet()) { it.name }

			val history = runCatchingCancellable { historyRepository.getOne(seed) }.getOrNull()
			val readProgressLabel = history?.let { h ->
				val readCh = seed.chapters?.firstOrNull { it.id == h.chapterId }
				val chPart = readCh?.let { ch ->
					if (ch.number > 0f) {
						val num = if (ch.number % 1f == 0f) ch.number.toInt().toString() else ch.number.toString()
						"Read Ch. $num"
					} else {
						ch.title
					}
				}
				val pct = if (h.percent >= 0f) "${(h.percent * 100f).toInt().coerceIn(0, 100)}%" else null
				listOfNotNull(chPart, pct).joinToString(" • ").takeIf { it.isNotEmpty() }
			}

			val quickQueries = buildList {
				val clean = TitleNormalizer.toCleanQuery(seed.title).trim()
				if (clean.isNotEmpty() && !clean.equals(seed.title.trim(), ignoreCase = true)) {
					add(clean)
				}
				add(seed.title.trim())
				seed.altTitles
					.map { it.trim() }
					.filter { it.isNotEmpty() }
					.take(4)
					.forEach { add(it) }
			}.distinct()

			_uiState.update {
				it.copy(
					isLoadingSeed = false,
					seed = seed,
					seedChaptersCount = seed.chaptersCount(),
					seedSourceTitle = seed.source.getTitle(context),
					seedLatestChapterLabel = formatLatestChapterLabel(seed.chapters),
					seedReadProgressLabel = readProgressLabel,
					quickQueries = quickQueries,
					manualQuery = seed.title,
					availableSources = targets,
					selectedSourceNames = defaultSelected,
					isAiEnabled = AiMode.fromKey(settings.aiMode) != AiMode.OFF,
				)
			}
			if (defaultSelected.isNotEmpty()) {
				searchAlternatives()
			}
		}
	}

	fun setManualQuery(query: String) {
		_uiState.update { it.copy(manualQuery = query) }
	}

	fun selectQuickQuery(query: String) {
		_uiState.update { it.copy(manualQuery = query) }
		searchAlternatives()
	}

	fun openTargetPicker() {
		_uiState.update { it.copy(isTargetPickerOpen = true) }
	}

	fun closeTargetPicker() {
		_uiState.update { it.copy(isTargetPickerOpen = false) }
	}

	fun setSourceQuery(query: String) {
		_uiState.update { it.copy(sourceQuery = query) }
	}

	fun toggleSource(sourceName: String) {
		_uiState.update { state ->
			val next = state.selectedSourceNames.toMutableSet()
			if (sourceName in next) next.remove(sourceName) else next.add(sourceName)
			state.copy(selectedSourceNames = next)
		}
	}

	fun pinTargetToTop(sourceName: String) {
		_uiState.update { state ->
			val list = state.availableSources.toMutableList()
			val idx = list.indexOfFirst { it.name == sourceName }
			if (idx <= 0) return@update state
			val moved = list.removeAt(idx)
			list.add(0, moved)
			settings.migrationTargetOrder = list.map { it.name }
			state.copy(
				availableSources = list,
				selectedSourceNames = state.selectedSourceNames + sourceName,
			)
		}
	}

	fun selectAllSources() {
		_uiState.update { state ->
			state.copy(selectedSourceNames = state.availableSources.mapTo(HashSet()) { it.name })
		}
	}

	fun selectPinnedSources() {
		_uiState.update { state ->
			val pinned = state.availableSources.filter { it.isPinned }.mapTo(HashSet()) { it.name }
			state.copy(selectedSourceNames = pinned.ifEmpty { state.availableSources.take(8).mapTo(HashSet()) { it.name } })
		}
	}

	fun clearSources() {
		_uiState.update { it.copy(selectedSourceNames = emptySet()) }
	}

	fun setLooseMatch(loose: Boolean) {
		_uiState.update { it.copy(looseMatch = loose) }
	}

	fun applyTargetSelectionAndSearch() {
		val state = _uiState.value
		val orderedSelected = state.availableSources
			.filter { it.name in state.selectedSourceNames }
			.map { it.name }
		if (orderedSelected.isNotEmpty()) {
			val remaining = state.availableSources
				.filter { it.name !in state.selectedSourceNames }
				.map { it.name }
			settings.migrationTargetOrder = orderedSelected + remaining
		}
		_uiState.update { it.copy(isTargetPickerOpen = false) }
		searchAlternatives()
	}

	fun cancelSearch() {
		searchJob?.cancel()
		_uiState.update { it.copy(isSearching = false, isRunningAiFallback = false) }
	}

	fun searchAlternatives() {
		val state = _uiState.value
		val seed = state.seed ?: return
		val targets = state.selectedSourceNames
		if (targets.isEmpty()) {
			toastManager.show("Select at least one target source")
			return
		}
		searchJob?.cancel()
		val customQuery = state.manualQuery.trim()
		val useCustomQuery = customQuery.isNotEmpty() && !customQuery.equals(seed.title.trim(), ignoreCase = true)
		val seedSlug = TitleNormalizer.normalize(seed.title)
		val seedAltSlugs = (seed.altTitles + seed.title).mapNotNull { TitleNormalizer.normalize(it).takeIf(String::isNotEmpty) }.toSet()

		searchJob = viewModelScope.launch(Dispatchers.IO) {
			_uiState.update {
				it.copy(
					isSearching = true,
					searchDone = 0,
					searchTotal = targets.size,
					hasSearched = true,
					candidates = emptyList(),
					aiSuggestedQueries = emptyList(),
					aiEngineUsed = null,
				)
			}
			val seenKeys = HashSet<String>()
			val found = ArrayList<MigrationCandidateItem>()
			if (useCustomQuery) {
				val isNovel = seed.source.isNovelSource
				val enabledSources = sourcesRepository.observeEnabledSources().first()
					.filter { it.mangaSource != seed.source && it.isNovelSource == isNovel && it.name in targets }
				val repoFactory = mangaRepositoryFactoryProvider.get()
				val semaphore = Semaphore(SEARCH_CONCURRENCY)
				var doneCount = 0
				channelFlow {
					for (sourceInfo in enabledSources) {
						launch {
							val sourceResults = withTimeoutOrNull(PER_SOURCE_TIMEOUT_MS) {
								semaphore.withPermit {
									val hits = runCatchingCancellable {
										searchHelperFactory.create(sourceInfo.mangaSource)(customQuery, SearchKind.SIMPLE)?.manga.orEmpty()
									}.getOrDefault(emptyList())
									hits.take(3).map { hit ->
										runCatchingCancellable {
											repoFactory.create(hit.source).getDetails(hit)
										}.getOrDefault(hit)
									}
								}
							}.orEmpty()
							send(sourceResults)
						}
					}
				}.collect { batch ->
					doneCount++
					for (detailed in batch) {
						val dedupeKey = "${detailed.source.name}:${detailed.id}"
						if (!seenKeys.add(dedupeKey)) continue
						val candSlug = TitleNormalizer.normalize(detailed.title)
						val badge = when {
							candSlug == seedSlug -> "Exact"
							candSlug in seedAltSlugs -> "Alias"
							else -> "Query"
						}
						found += MigrationCandidateItem(
							manga = detailed,
							sourceTitle = detailed.source.getTitle(context),
							chaptersCount = detailed.chaptersCount(),
							latestChapterLabel = formatLatestChapterLabel(detailed.chapters),
							matchBadge = badge,
						)
					}
					_uiState.update {
						it.copy(
							searchDone = doneCount.coerceAtMost(targets.size),
							candidates = found.sortedByDescending { c -> c.chaptersCount },
						)
					}
				}
			} else {
				alternativesUseCaseProvider.get()
					.invoke(seed, targets = targets, loose = state.looseMatch)
					.catch { err ->
						toastManager.show(err.localizedMessage ?: "Source search interrupted")
					}
					.collect { match ->
						val dedupeKey = "${match.source.name}:${match.id}"
						if (!seenKeys.add(dedupeKey)) return@collect
						val candSlug = TitleNormalizer.normalize(match.title)
						val badge = when {
							candSlug == seedSlug -> "Exact"
							candSlug in seedAltSlugs -> "Alias"
							else -> if (state.looseMatch) "Loose" else "Match"
						}
						found += MigrationCandidateItem(
							manga = match,
							sourceTitle = match.source.getTitle(context),
							chaptersCount = match.chaptersCount(),
							latestChapterLabel = formatLatestChapterLabel(match.chapters),
							matchBadge = badge,
						)
						_uiState.update { it.copy(candidates = found.sortedByDescending { c -> c.chaptersCount }) }
					}
			}
			_uiState.update { it.copy(isSearching = false, searchDone = targets.size) }
		}
	}

	/**
	 * Single-title Tier 3 AI Semantic Matcher discovery: generates alternate localized/romanized
	 * queries and searches selected target sources in parallel, merging new candidates cleanly.
	 */
	fun runAiFallbackSearch() {
		val state = _uiState.value
		val seed = state.seed ?: return
		if (state.isSearching || state.isRunningAiFallback) return
		if (AiMode.fromKey(settings.aiMode) == AiMode.OFF) {
			toastManager.show("AI features are turned off")
			return
		}
		val targets = state.selectedSourceNames
		if (targets.isEmpty()) {
			toastManager.show("Select at least one target source")
			return
		}
		searchJob?.cancel()
		searchJob = viewModelScope.launch(Dispatchers.IO) {
			_uiState.update { it.copy(isRunningAiFallback = true, aiSuggestedQueries = emptyList(), aiEngineUsed = null) }
			val suggestionRes = semanticTitleMatcherProvider.get().suggestAlternateQueries(
				title = seed.title,
				altTitles = seed.altTitles,
				isNovel = seed.source.isNovelSource,
			)
			suggestionRes.onFailure { err ->
				_uiState.update { it.copy(isRunningAiFallback = false) }
				toastManager.show(err.localizedMessage ?: "AI title suggestion unavailable")
				return@launch
			}
			val (queries, engineUsed) = suggestionRes.getOrThrow()
			_uiState.update { it.copy(aiSuggestedQueries = queries, aiEngineUsed = engineUsed) }

			val isNovel = seed.source.isNovelSource
			val enabledSources = sourcesRepository.observeEnabledSources().first()
				.filter { it.mangaSource != seed.source && it.isNovelSource == isNovel && it.name in targets }
			val existing = _uiState.value.candidates.toMutableList()
			val seenKeys = existing.mapTo(HashSet()) { "${it.manga.source.name}:${it.manga.id}" }
			val repoFactory = mangaRepositoryFactoryProvider.get()
			val semaphore = Semaphore(SEARCH_CONCURRENCY)

			channelFlow {
				for (sourceInfo in enabledSources) {
					launch {
						val hitDetails = withTimeoutOrNull(PER_SOURCE_TIMEOUT_MS) {
							semaphore.withPermit {
								val searchHelper = searchHelperFactory.create(sourceInfo.mangaSource)
								var picked: Manga? = null
								for (query in queries) {
									val hits = runCatchingCancellable {
										searchHelper(query, SearchKind.SIMPLE)?.manga.orEmpty()
									}.getOrDefault(emptyList())
									val topHit = hits.firstOrNull { it.id != seed.id && it.source.isNovelSource == isNovel }
									if (topHit != null) {
										picked = runCatchingCancellable {
											repoFactory.create(topHit.source).getDetails(topHit)
										}.getOrDefault(topHit)
										break
									}
								}
								picked
							}
						}
						hitDetails?.let { send(it) }
					}
				}
			}.collect { detailed ->
				val dedupeKey = "${detailed.source.name}:${detailed.id}"
				if (!seenKeys.add(dedupeKey)) return@collect
				existing += MigrationCandidateItem(
					manga = detailed,
					sourceTitle = detailed.source.getTitle(context),
					chaptersCount = detailed.chaptersCount(),
					latestChapterLabel = formatLatestChapterLabel(detailed.chapters),
					matchBadge = "AI Alias",
				)
				_uiState.update { it.copy(candidates = existing.sortedByDescending { c -> c.chaptersCount }) }
			}
			_uiState.update { it.copy(isRunningAiFallback = false) }
			if (existing.isEmpty()) {
				toastManager.show("AI queries tried (${queries.joinToString()}), no source matches found")
			}
		}
	}

	fun requestConfirm(candidate: MigrationCandidateItem) {
		_uiState.update { it.copy(pendingConfirm = candidate) }
	}

	fun dismissConfirm() {
		_uiState.update { it.copy(pendingConfirm = null) }
	}

	fun confirmMigration(options: MigrationOptions, onMigrated: (Manga) -> Unit) {
		val state = _uiState.value
		val seed = state.seed ?: return
		val target = state.pendingConfirm ?: return
		if (state.isMigrating) return
		_uiState.update { it.copy(pendingConfirm = null, isMigrating = true) }

		viewModelScope.launch(Dispatchers.IO) {
			val result = runCatchingCancellable {
				migrateUseCaseProvider.get().invoke(
					oldManga = seed,
					newManga = target.manga,
					options = options,
				)
			}
			_uiState.update { it.copy(isMigrating = false) }
			result.onSuccess {
				MangaTransferCache.put(target.manga)
				toastManager.show(
					if (options.keepOldEntry) "Copied to ${target.sourceTitle}" else "Migrated to ${target.sourceTitle}",
				)
				launch(Dispatchers.Main) {
					onMigrated(target.manga)
				}
			}.onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Migration failed")
			}
		}
	}

	private companion object {
		const val SEARCH_CONCURRENCY = 4
		const val PER_SOURCE_TIMEOUT_MS = 12_000L
	}
}
