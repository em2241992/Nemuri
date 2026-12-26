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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.SemanticTitleMatcher
import org.koitharu.kotatsu.alternatives.domain.AutoFixUseCase
import org.koitharu.kotatsu.alternatives.domain.MigrateUseCase
import org.koitharu.kotatsu.alternatives.domain.MigrationOptions
import org.koitharu.kotatsu.alternatives.domain.SourceCircuitBreaker
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.toManga
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.model.chaptersCount
import org.koitharu.kotatsu.core.model.getLocale
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.mihon.MihonExtensionManager
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.almostEquals
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.search.domain.SearchKind
import org.koitharu.kotatsu.search.domain.SearchV2Helper
import org.nemuri.app.core.crosswalk.TitleNormalizer
import org.nemuri.app.ui.components.NemuriToastManager
import javax.inject.Inject
import javax.inject.Provider

enum class BrokenWizardStep {
	SOURCES,
	TARGETS,
	REVIEW,
	MANUAL_PICK,
}

enum class ReSourceScopeMode {
	BY_SOURCE,
	BY_CATEGORY,
	PRESELECTED,
}

enum class ReSourceReviewFilter(val label: String) {
	ALL("All"),
	READY("Ready"),
	DOWNGRADE("Downgrade"),
	NO_MATCH("No Match"),
	FAILED("Failed"),
	APPLIED("Done"),
}

@Immutable
data class LibrarySourceItem(
	val sourceName: String,
	val displayTitle: String,
	val mangaCount: Int,
	val isUnavailable: Boolean,
	val isNovel: Boolean = false,
)

@Immutable
data class SmartReplaceProposal(
	val seed: Manga,
	val seedSourceTitle: String,
	val seedChaptersCount: Int,
	val seedLatestChapterLabel: String? = null,
	val workingReplacement: Manga?,
	val replacementSourceTitle: String?,
	val replacementChaptersCount: Int,
	val replacementLatestChapterLabel: String? = null,
	val alternateCandidates: List<Manga> = emptyList(),
	val isSelected: Boolean = false,
	val isApplied: Boolean = false,
	val errorMessage: String? = null,
) {
	val chapterDelta: Int
		get() = if (workingReplacement != null) replacementChaptersCount - seedChaptersCount else 0

	val isDowngrade: Boolean
		get() = workingReplacement != null && seedChaptersCount > 0 && replacementChaptersCount < seedChaptersCount
}

@Immutable
data class BrokenSourcesUiState(
	val step: BrokenWizardStep = BrokenWizardStep.SOURCES,
	val scopeMode: ReSourceScopeMode = ReSourceScopeMode.BY_SOURCE,
	val librarySources: List<LibrarySourceItem> = emptyList(),
	val selectedSourceNames: Set<String> = emptySet(),
	val expandedSourceName: String? = null,
	val titlesBySource: Map<String, List<Manga>> = emptyMap(),
	val categories: List<FavouriteCategory> = emptyList(),
	val selectedCategoryIds: Set<Long> = emptySet(),
	val categoryManga: List<Manga> = emptyList(),
	val excludedMangaIds: Set<Long> = emptySet(),
	val selectedTitleCount: Int = 0,
	val orderedTargets: List<MigrationTargetSource> = emptyList(),
	val selectedTargetNames: Set<String> = emptySet(),
	val targetFilterQuery: String = "",
	val preferMostChapters: Boolean = true,
	val verifyPagesOnScan: Boolean = true,
	val isScanning: Boolean = false,
	val scanDone: Int = 0,
	val scanTotal: Int = 0,
	val currentScanTitle: String = "",
	val rateLimitedSources: Map<String, String> = emptyMap(),
	val proposals: List<SmartReplaceProposal> = emptyList(),
	val reviewFilter: ReSourceReviewFilter = ReSourceReviewFilter.ALL,
	val candidatePickerSeedId: Long? = null,
	val isApplying: Boolean = false,
	val applyDone: Int = 0,
	val applyTotal: Int = 0,
	val showBatchConfirmDialog: Boolean = false,
	val manualPickSeed: Manga? = null,
	val manualQuery: String = "",
	val manualAvailableSources: List<MigrationTargetSource> = emptyList(),
	val manualSelectedSourceNames: Set<String> = emptySet(),
	val manualIsSearching: Boolean = false,
	val manualIsRunningAi: Boolean = false,
	val manualAiQueries: List<String> = emptyList(),
	val manualHasSearched: Boolean = false,
	val manualCandidates: List<MigrationCandidateItem> = emptyList(),
	val isAiEnabled: Boolean = false,
)

@HiltViewModel
class BrokenSourcesViewModel @Inject constructor(
	@ApplicationContext private val context: Context,
	private val databaseProvider: Provider<MangaDatabase>,
	private val favouritesRepository: FavouritesRepository,
	private val sourcesRepository: MangaSourcesRepository,
	private val autoFixUseCaseProvider: Provider<AutoFixUseCase>,
	private val migrateUseCaseProvider: Provider<MigrateUseCase>,
	private val semanticTitleMatcherProvider: Provider<SemanticTitleMatcher>,
	private val searchHelperFactory: SearchV2Helper.Factory,
	private val mangaDataRepository: MangaDataRepository,
	private val mangaRepositoryFactoryProvider: Provider<MangaRepository.Factory>,
	private val settings: AppSettings,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val stepFlow = MutableStateFlow(BrokenWizardStep.SOURCES)
	private val scopeBundleFlow = MutableStateFlow(ScopeSelectionBundle())
	private val targetBundleFlow = MutableStateFlow(TargetConfigBundle())
	private val proposalsStateFlow = MutableStateFlow(ProposalsBundle())
	private val manualPickFlow = MutableStateFlow(ManualPickBundle())

	private var initializedSourceDefaults = false
	private var initializedTargetDefaults = false
	private var scanJob: Job? = null
	private var applyJob: Job? = null
	private var manualSearchJob: Job? = null

	init {
		viewModelScope.launch(Dispatchers.IO) {
			combine(
				databaseProvider.get().getMangaDao().observeLibrarySourceUsage(),
				sourcesRepository.observeEnabledSources(),
			) { usages, enabledSources -> usages to enabledSources }
				.collect { (usages, enabledSources) ->
					val enabledNames = enabledSources.mapTo(HashSet(enabledSources.size)) { it.name }
					if (!initializedSourceDefaults && usages.isNotEmpty() && enabledSources.isNotEmpty()) {
						initializedSourceDefaults = true
						val brokenDefaults = usages
							.distinctBy { it.source }
							.filter { it.source !in enabledNames }
							.mapTo(HashSet()) { it.source }
						scopeBundleFlow.update { cur ->
							if (cur.scopeMode == ReSourceScopeMode.PRESELECTED) cur
							else cur.copy(selectedSourceNames = brokenDefaults)
						}
					}
					if (enabledSources.isNotEmpty()) {
						val savedOrder = settings.migrationTargetOrder
						val orderRank = savedOrder.withIndex().associate { (idx, n) -> n to idx }
						val existingOrder = targetBundleFlow.value.orderedTargets
							.withIndex().associate { (idx, t) -> t.name to idx }
						val targets = enabledSources.map {
							MigrationTargetSource(
								name = it.name,
								title = it.getTitle(context),
								isPinned = it.isPinned,
								isNovel = it.isNovelSource,
								language = it.getLocale()?.language?.uppercase(),
							)
						}.sortedWith(
							compareBy<MigrationTargetSource> {
								existingOrder[it.name] ?: orderRank[it.name] ?: Int.MAX_VALUE
							}
								.thenByDescending { it.isPinned }
								.thenBy { it.title },
						)
						if (!initializedTargetDefaults) {
							initializedTargetDefaults = true
							val initialSelected = targets
								.filter { it.name in orderRank || it.isPinned }
								.ifEmpty { targets.take(8) }
								.take(12)
								.mapTo(HashSet()) { it.name }
							targetBundleFlow.update {
								it.copy(orderedTargets = targets, selectedTargetNames = initialSelected)
							}
						} else {
							val availableNames = targets.mapTo(HashSet()) { it.name }
							targetBundleFlow.update { cur ->
								cur.copy(
									orderedTargets = targets,
									selectedTargetNames = cur.selectedTargetNames.intersect(availableNames),
								)
							}
						}
					}
				}
		}
	}

	val uiState: StateFlow<BrokenSourcesUiState> = combine(
		databaseProvider.get().getMangaDao().observeLibrarySourceUsage(),
		sourcesRepository.observeEnabledSources(),
		favouritesRepository.observeCategories(),
		stepFlow,
		combine(scopeBundleFlow, targetBundleFlow, proposalsStateFlow, manualPickFlow) { sc, tg, pr, mn ->
			CombinedMutable(sc, tg, pr, mn)
		},
	) { usages, enabledSources, categories, step, mut ->
		val enabledNames = enabledSources.mapTo(HashSet(enabledSources.size)) { it.name }
		val items = usages.distinctBy { it.source }.map { usage ->
			val matchingInfo = enabledSources.firstOrNull { it.name == usage.source }
			val isNovelFallback = usage.source.startsWith("LN_", ignoreCase = true) ||
				(usage.source.startsWith("MIHON_") &&
					usage.source.removePrefix("MIHON_").substringBefore(':').toLongOrNull()
						?.let { MihonExtensionManager.isNovelSourceId(it) } == true)
			LibrarySourceItem(
				sourceName = usage.source,
				displayTitle = matchingInfo?.getTitle(context) ?: usage.sourceTitle ?: usage.source,
				mangaCount = usage.mangaCount,
				isUnavailable = usage.source !in enabledNames,
				isNovel = matchingInfo?.isNovelSource ?: isNovelFallback,
			)
		}.sortedWith(
			compareByDescending<LibrarySourceItem> { it.isUnavailable }
				.thenByDescending { it.mangaCount }
				.thenBy { it.displayTitle },
		)

		val scope = mut.scope
		val target = mut.target
		val propBundle = mut.proposals
		val manualBundle = mut.manual

		val selectedTitleCount = when (scope.scopeMode) {
			ReSourceScopeMode.BY_SOURCE -> items.filter { it.sourceName in scope.selectedSourceNames }.sumOf { src ->
				val loaded = scope.titlesBySource[src.sourceName]
				if (loaded != null) {
					loaded.count { it.id !in scope.excludedMangaIds }
				} else {
					src.mangaCount
				}
			}
			ReSourceScopeMode.BY_CATEGORY -> scope.categoryManga.count { it.id !in scope.excludedMangaIds }
			ReSourceScopeMode.PRESELECTED -> scope.preselectedManga.count { it.id !in scope.excludedMangaIds }
		}

		BrokenSourcesUiState(
			step = step,
			scopeMode = scope.scopeMode,
			librarySources = items,
			selectedSourceNames = scope.selectedSourceNames,
			expandedSourceName = scope.expandedSourceName,
			titlesBySource = scope.titlesBySource,
			categories = categories,
			selectedCategoryIds = scope.selectedCategoryIds,
			categoryManga = scope.categoryManga,
			excludedMangaIds = scope.excludedMangaIds,
			selectedTitleCount = selectedTitleCount,
			orderedTargets = target.orderedTargets,
			selectedTargetNames = target.selectedTargetNames,
			targetFilterQuery = target.filterQuery,
			preferMostChapters = target.preferMostChapters,
			verifyPagesOnScan = target.verifyPagesOnScan,
			isScanning = propBundle.isScanning,
			scanDone = propBundle.scanDone,
			scanTotal = propBundle.scanTotal,
			currentScanTitle = propBundle.currentScanTitle,
			rateLimitedSources = propBundle.rateLimitedSources,
			proposals = propBundle.proposals,
			reviewFilter = propBundle.reviewFilter,
			candidatePickerSeedId = propBundle.candidatePickerSeedId,
			isApplying = propBundle.isApplying,
			applyDone = propBundle.applyDone,
			applyTotal = propBundle.applyTotal,
			showBatchConfirmDialog = propBundle.showConfirmDialog,
			manualPickSeed = manualBundle.seed,
			manualQuery = manualBundle.query,
			manualAvailableSources = manualBundle.availableSources,
			manualSelectedSourceNames = manualBundle.selectedSourceNames,
			manualIsSearching = manualBundle.isSearching,
			manualIsRunningAi = manualBundle.isRunningAi,
			manualAiQueries = manualBundle.aiQueries,
			manualHasSearched = manualBundle.hasSearched,
			manualCandidates = manualBundle.candidates,
			isAiEnabled = AiMode.fromKey(settings.aiMode) != AiMode.OFF,
		)
	}.stateIn(
		scope = viewModelScope,
		started = SharingStarted.WhileSubscribed(60_000L),
		initialValue = BrokenSourcesUiState(),
	)

	private var preselectedBoundKey: List<Long> = emptyList()

	fun bindPreselectedManga(mangaIds: List<Long>) {
		val distinctIds = mangaIds.distinct()
		if (distinctIds.isEmpty() || distinctIds == preselectedBoundKey) return
		preselectedBoundKey = distinctIds
		viewModelScope.launch(Dispatchers.IO) {
			val loaded = distinctIds.mapNotNull { id ->
				runCatchingCancellable { mangaDataRepository.findMangaById(id, withChapters = true) }.getOrNull()
			}.sortedBy { it.title }
			if (loaded.isEmpty()) {
				toastManager.show("Could not load selected titles for batch migration")
				return@launch
			}
			scopeBundleFlow.update {
				it.copy(
					scopeMode = ReSourceScopeMode.PRESELECTED,
					preselectedManga = loaded,
					excludedMangaIds = emptySet(),
				)
			}
			stepFlow.value = BrokenWizardStep.TARGETS
		}
	}

	fun setScopeMode(mode: ReSourceScopeMode) {
		scopeBundleFlow.update { it.copy(scopeMode = mode) }
	}

	fun toggleSourceSelection(sourceName: String) {
		scopeBundleFlow.update { cur ->
			val next = if (sourceName in cur.selectedSourceNames) {
				cur.selectedSourceNames - sourceName
			} else {
				cur.selectedSourceNames + sourceName
			}
			cur.copy(selectedSourceNames = next)
		}
	}

	fun toggleExpandSource(sourceName: String) {
		val cur = scopeBundleFlow.value
		if (cur.expandedSourceName == sourceName) {
			scopeBundleFlow.update { it.copy(expandedSourceName = null) }
			return
		}
		scopeBundleFlow.update { it.copy(expandedSourceName = sourceName) }
		if (sourceName !in cur.titlesBySource) {
			viewModelScope.launch(Dispatchers.IO) {
				val mangaList = databaseProvider.get().getMangaDao()
					.findLibraryMangaBySources(listOf(sourceName))
					.distinctBy { it.manga.id }
					.map { it.toManga() }
					.sortedBy { it.title }
				scopeBundleFlow.update { bundle ->
					bundle.copy(titlesBySource = bundle.titlesBySource + (sourceName to mangaList))
				}
			}
		}
	}

	fun toggleCategorySelection(categoryId: Long) {
		scopeBundleFlow.update { cur ->
			val next = if (categoryId in cur.selectedCategoryIds) {
				cur.selectedCategoryIds - categoryId
			} else {
				cur.selectedCategoryIds + categoryId
			}
			cur.copy(selectedCategoryIds = next)
		}
		refreshCategoryManga()
	}

	private fun refreshCategoryManga() {
		val selectedIds = scopeBundleFlow.value.selectedCategoryIds
		if (selectedIds.isEmpty()) {
			scopeBundleFlow.update { it.copy(categoryManga = emptyList()) }
			return
		}
		viewModelScope.launch(Dispatchers.IO) {
			val combined = LinkedHashMap<Long, Manga>()
			for (catId in selectedIds) {
				for (m in favouritesRepository.getManga(catId)) {
					combined.putIfAbsent(m.id, m)
				}
			}
			scopeBundleFlow.update {
				it.copy(categoryManga = combined.values.sortedBy { m -> m.title })
			}
		}
	}

	fun toggleMangaIncluded(mangaId: Long) {
		scopeBundleFlow.update { cur ->
			val next = if (mangaId in cur.excludedMangaIds) {
				cur.excludedMangaIds - mangaId
			} else {
				cur.excludedMangaIds + mangaId
			}
			cur.copy(excludedMangaIds = next)
		}
	}

	fun goToTargets() {
		scanJob?.cancel()
		val state = uiState.value
		if (state.scopeMode == ReSourceScopeMode.BY_SOURCE && state.selectedSourceNames.isEmpty()) {
			toastManager.show("Select at least one source to inspect")
			return
		}
		if (state.scopeMode == ReSourceScopeMode.BY_CATEGORY &&
			(state.selectedCategoryIds.isEmpty() || state.selectedTitleCount == 0)
		) {
			toastManager.show("Select at least one category with titles")
			return
		}
		if (state.selectedTitleCount == 0) {
			toastManager.show("Select at least one title to migrate")
			return
		}
		stepFlow.value = BrokenWizardStep.TARGETS
	}

	fun goToSources() {
		scanJob?.cancel()
		stepFlow.value = BrokenWizardStep.SOURCES
	}

	fun setTargetFilterQuery(query: String) {
		targetBundleFlow.update { it.copy(filterQuery = query) }
	}

	fun toggleTarget(sourceName: String) {
		targetBundleFlow.update { cur ->
			val next = if (sourceName in cur.selectedTargetNames) {
				cur.selectedTargetNames - sourceName
			} else {
				cur.selectedTargetNames + sourceName
			}
			cur.copy(selectedTargetNames = next)
		}
	}

	fun selectAllTargets(visibleNames: List<String>? = null) {
		targetBundleFlow.update { cur ->
			val addNames = visibleNames ?: cur.orderedTargets.map { it.name }
			cur.copy(selectedTargetNames = cur.selectedTargetNames + addNames)
		}
	}

	fun selectPinnedTargets() {
		targetBundleFlow.update { cur ->
			val pinned = cur.orderedTargets.filter { it.isPinned }.mapTo(HashSet()) { it.name }
			cur.copy(selectedTargetNames = pinned.ifEmpty { cur.orderedTargets.take(8).mapTo(HashSet()) { it.name } })
		}
	}

	fun clearTargets() {
		targetBundleFlow.update { it.copy(selectedTargetNames = emptySet()) }
	}

	fun moveTargetByName(sourceName: String, swapWithSourceName: String) {
		targetBundleFlow.update { cur ->
			val list = cur.orderedTargets.toMutableList()
			val idxA = list.indexOfFirst { it.name == sourceName }
			val idxB = list.indexOfFirst { it.name == swapWithSourceName }
			if (idxA < 0 || idxB < 0 || idxA == idxB) return@update cur
			val itemA = list[idxA]
			list[idxA] = list[idxB]
			list[idxB] = itemA
			cur.copy(orderedTargets = list)
		}
	}

	fun moveTarget(index: Int, delta: Int) {
		targetBundleFlow.update { cur ->
			val list = cur.orderedTargets.toMutableList()
			val targetIdx = index + delta
			if (index !in list.indices || targetIdx !in list.indices) return@update cur
			val item = list.removeAt(index)
			list.add(targetIdx, item)
			cur.copy(orderedTargets = list)
		}
	}

	fun moveTargetToTop(sourceName: String) {
		targetBundleFlow.update { cur ->
			val list = cur.orderedTargets.toMutableList()
			val idx = list.indexOfFirst { it.name == sourceName }
			if (idx <= 0) return@update cur
			val item = list.removeAt(idx)
			list.add(0, item)
			cur.copy(
				orderedTargets = list,
				selectedTargetNames = cur.selectedTargetNames + sourceName,
			)
		}
	}

	fun setPreferMostChapters(preferMost: Boolean) {
		targetBundleFlow.update { it.copy(preferMostChapters = preferMost) }
	}

	fun setVerifyPagesOnScan(verify: Boolean) {
		targetBundleFlow.update { it.copy(verifyPagesOnScan = verify) }
	}

	fun startSmartReplaceScan() {
		val targetCfg = targetBundleFlow.value
		val priorityTargets = targetCfg.orderedTargets
			.map { it.name }
			.filter { it in targetCfg.selectedTargetNames }

		if (priorityTargets.isEmpty()) {
			toastManager.show("Select at least one target source")
			return
		}
		// Persist priority ordering for future sessions
		settings.migrationTargetOrder = targetCfg.orderedTargets.map { it.name }

		val scopeCfg = scopeBundleFlow.value
		val chosenSources = scopeCfg.selectedSourceNames.toList()
		val categoryMangaSnapshot = scopeCfg.categoryManga
		val preselectedSnapshot = scopeCfg.preselectedManga
		val excludedIds = scopeCfg.excludedMangaIds
		val preferMostChapters = targetCfg.preferMostChapters
		val verifyPages = targetCfg.verifyPagesOnScan

		stepFlow.value = BrokenWizardStep.REVIEW
		scanJob?.cancel()
		scanJob = viewModelScope.launch(Dispatchers.IO) {
			val targetMangaList: List<Manga> = when (scopeCfg.scopeMode) {
				ReSourceScopeMode.BY_SOURCE -> databaseProvider.get().getMangaDao()
					.findLibraryMangaBySources(chosenSources)
					.distinctBy { it.manga.id }
					.map { it.toManga() }
					.filterNot { it.id in excludedIds }
				ReSourceScopeMode.BY_CATEGORY -> categoryMangaSnapshot.filterNot { it.id in excludedIds }
				ReSourceScopeMode.PRESELECTED -> preselectedSnapshot.filterNot { it.id in excludedIds }
			}

			val total = targetMangaList.size
			proposalsStateFlow.value = ProposalsBundle(isScanning = true, scanDone = 0, scanTotal = total)
			if (total == 0) {
				proposalsStateFlow.value = ProposalsBundle(isScanning = false, scanDone = 0, scanTotal = 0)
				return@launch
			}

			val autoFix = autoFixUseCaseProvider.get()
			val circuitBreaker = SourceCircuitBreaker(failureThreshold = 2)
			val semaphore = Semaphore(SCAN_CONCURRENCY)
			val results = ArrayList<SmartReplaceProposal>(total)
			var doneCount = 0

			channelFlow {
				for (baseManga in targetMangaList) {
					launch {
						val proposal = semaphore.withPermit {
							proposalsStateFlow.update { it.copy(currentScanTitle = baseManga.title) }
							val seed = runCatchingCancellable { autoFix.loadSeed(baseManga.id) }.getOrDefault(baseManga)
							val sameKindTargets = priorityTargets.filterNot { it == seed.source.name }
							val candidates = if (sameKindTargets.isNotEmpty()) {
								runCatchingCancellable {
									autoFix.findCandidates(
										seed = seed,
										targets = sameKindTargets,
										preferMostChapters = preferMostChapters,
										timeoutMs = PER_TITLE_SCAN_TIMEOUT_MS,
										circuitBreaker = circuitBreaker,
									)
								}.getOrDefault(emptyList())
									.filter { it.source.isNovelSource == seed.source.isNovelSource }
							} else {
								emptyList()
							}
							val working = runCatchingCancellable {
								autoFix.pickWorking(candidates, verifyPages = verifyPages)
							}.getOrNull()

							SmartReplaceProposal(
								seed = seed,
								seedSourceTitle = seed.source.getTitle(context),
								seedChaptersCount = seed.chaptersCount(),
								seedLatestChapterLabel = formatLatestChapterLabel(seed.chapters),
								workingReplacement = working,
								replacementSourceTitle = working?.source?.getTitle(context),
								replacementChaptersCount = working?.chaptersCount() ?: 0,
								replacementLatestChapterLabel = formatLatestChapterLabel(working?.chapters),
								alternateCandidates = candidates.take(4),
								isSelected = working != null && (working.chaptersCount() >= seed.chaptersCount() || seed.chaptersCount() == 0),
							)
						}
						send(proposal)
					}
				}
			}.collect { proposal ->
				doneCount++
				results += proposal
				proposalsStateFlow.update {
					it.copy(
						scanDone = doneCount,
						scanTotal = total,
						rateLimitedSources = circuitBreaker.trippedSources(),
						proposals = results.sortedBy { p -> p.seed.title },
					)
				}
			}
			proposalsStateFlow.update {
				it.copy(
					isScanning = false,
					currentScanTitle = "",
					rateLimitedSources = circuitBreaker.trippedSources(),
				)
			}
		}
	}

	fun cancelScan() {
		scanJob?.cancel()
		proposalsStateFlow.update { it.copy(isScanning = false) }
	}

	fun setReviewFilter(filter: ReSourceReviewFilter) {
		proposalsStateFlow.update { it.copy(reviewFilter = filter) }
	}

	fun selectAllReady() {
		proposalsStateFlow.update { bundle ->
			bundle.copy(
				proposals = bundle.proposals.map { p ->
					if (!p.isApplied && p.workingReplacement != null) p.copy(isSelected = true) else p
				},
			)
		}
	}

	fun deselectDowngrades() {
		proposalsStateFlow.update { bundle ->
			bundle.copy(
				proposals = bundle.proposals.map { p ->
					if (p.isDowngrade && p.isSelected) p.copy(isSelected = false) else p
				},
			)
		}
	}

	fun deselectAllReady() {
		proposalsStateFlow.update { bundle ->
			bundle.copy(
				proposals = bundle.proposals.map { p -> p.copy(isSelected = false) },
			)
		}
	}

	fun openCandidatePicker(seedId: Long) {
		proposalsStateFlow.update { it.copy(candidatePickerSeedId = seedId) }
	}

	fun dismissCandidatePicker() {
		proposalsStateFlow.update { it.copy(candidatePickerSeedId = null) }
	}

	fun toggleProposalSelected(mangaId: Long) {
		proposalsStateFlow.update { bundle ->
			bundle.copy(
				proposals = bundle.proposals.map { p ->
					if (p.seed.id == mangaId && p.workingReplacement != null && !p.isApplied) {
						p.copy(isSelected = !p.isSelected)
					} else {
						p
					}
				},
			)
		}
	}

	fun selectCandidateForProposal(mangaId: Long, candidate: Manga) {
		proposalsStateFlow.update { bundle ->
			bundle.copy(
				candidatePickerSeedId = null,
				proposals = bundle.proposals.map { p ->
					if (p.seed.id == mangaId && !p.isApplied) {
						p.copy(
							workingReplacement = candidate,
							replacementSourceTitle = candidate.source.getTitle(context),
							replacementChaptersCount = candidate.chaptersCount(),
							replacementLatestChapterLabel = formatLatestChapterLabel(candidate.chapters),
							isSelected = true,
						)
					} else {
						p
					}
				},
			)
		}
	}

	fun confirmSingleProposal(proposal: SmartReplaceProposal) {
		val replacement = proposal.workingReplacement ?: return
		if (proposal.isApplied || proposalsStateFlow.value.isApplying) return
		viewModelScope.launch(Dispatchers.IO) {
			proposalsStateFlow.update { it.copy(isApplying = true, applyDone = 0, applyTotal = 1) }
			val res = runCatchingCancellable {
				migrateUseCaseProvider.get().invoke(
					oldManga = proposal.seed,
					newManga = replacement,
					options = MigrationOptions(),
				)
			}
			proposalsStateFlow.update { bundle ->
				bundle.copy(
					isApplying = false,
					applyDone = 1,
					applyTotal = 1,
					proposals = bundle.proposals.map { p ->
						if (p.seed.id == proposal.seed.id) {
							res.fold(
								onSuccess = { p.copy(isApplied = true, isSelected = false, errorMessage = null) },
								onFailure = { e -> p.copy(errorMessage = e.localizedMessage ?: "Migration failed") },
							)
						} else {
							p
						}
					},
				)
			}
			res.onSuccess {
				toastManager.show("Replaced ${proposal.seed.title}")
			}.onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Migration failed")
			}
		}
	}

	fun openBatchConfirmDialog() {
		proposalsStateFlow.update { it.copy(showConfirmDialog = true) }
	}

	fun dismissBatchConfirmDialog() {
		proposalsStateFlow.update { it.copy(showConfirmDialog = false) }
	}

	fun stopApply() {
		applyJob?.cancel()
		proposalsStateFlow.update { it.copy(isApplying = false, currentScanTitle = "") }
		toastManager.show("Batch swap stopped")
	}

	fun retryFailedProposals(options: MigrationOptions = MigrationOptions()) {
		val failed = proposalsStateFlow.value.proposals.filter {
			!it.isApplied && it.errorMessage != null && it.workingReplacement != null
		}
		if (failed.isEmpty()) return
		runApplyList(failed, options)
	}

	fun confirmBatchMigration(options: MigrationOptions = MigrationOptions()) {
		val toApply = proposalsStateFlow.value.proposals.filter {
			it.isSelected && !it.isApplied && it.workingReplacement != null
		}
		proposalsStateFlow.update { it.copy(showConfirmDialog = false) }
		if (toApply.isEmpty()) return
		runApplyList(toApply, options)
	}

	private fun runApplyList(
		toApply: List<SmartReplaceProposal>,
		options: MigrationOptions,
	) {
		applyJob?.cancel()
		applyJob = viewModelScope.launch(Dispatchers.IO) {
			proposalsStateFlow.update {
				it.copy(isApplying = true, applyDone = 0, applyTotal = toApply.size, currentScanTitle = "")
			}
			val migrator = migrateUseCaseProvider.get()
			var okCount = 0
			for ((idx, item) in toApply.withIndex()) {
				if (!isActive) break
				val replacement = item.workingReplacement ?: continue
				proposalsStateFlow.update { it.copy(currentScanTitle = item.seed.title) }
				val res = runCatchingCancellable {
					migrator.invoke(
						oldManga = item.seed,
						newManga = replacement,
						options = options,
					)
				}
				if (res.isSuccess) okCount++
				proposalsStateFlow.update { bundle ->
					bundle.copy(
						applyDone = idx + 1,
						proposals = bundle.proposals.map { p ->
							if (p.seed.id == item.seed.id) {
								res.fold(
									onSuccess = { p.copy(isApplied = true, isSelected = false, errorMessage = null) },
									onFailure = { e -> p.copy(errorMessage = e.localizedMessage ?: "Migration failed") },
								)
							} else {
								p
							}
						},
					)
				}
			}
			proposalsStateFlow.update { it.copy(isApplying = false, currentScanTitle = "") }
			toastManager.show("Swapped $okCount of ${toApply.size} title(s)")
		}
	}

	fun openManualPicker(seed: Manga) {
		manualSearchJob?.cancel()
		val isNovel = seed.source.isNovelSource
		val targetCfg = targetBundleFlow.value
		viewModelScope.launch(Dispatchers.IO) {
			val enabledSources = sourcesRepository.observeEnabledSources().first()
			val rankMap = targetCfg.orderedTargets.withIndex().associate { (i, t) -> t.name to i }
			val available = enabledSources
				.filter { it.mangaSource != seed.source && it.isNovelSource == isNovel }
				.map {
					MigrationTargetSource(
						name = it.name,
						title = it.getTitle(context),
						isPinned = it.isPinned,
						isNovel = it.isNovelSource,
					)
				}
				.sortedBy { rankMap[it.name] ?: Int.MAX_VALUE }
			val preselected = targetCfg.selectedTargetNames
				.filterTo(HashSet()) { name -> available.any { it.name == name } }
				.ifEmpty { available.take(8).mapTo(HashSet()) { it.name } }
			manualPickFlow.value = ManualPickBundle(
				seed = seed,
				query = seed.title,
				availableSources = available,
				selectedSourceNames = preselected,
			)
			stepFlow.value = BrokenWizardStep.MANUAL_PICK
			if (preselected.isNotEmpty()) {
				searchManualCandidates()
			}
		}
	}

	fun closeManualPicker() {
		manualSearchJob?.cancel()
		stepFlow.value = BrokenWizardStep.REVIEW
	}

	fun setManualQuery(query: String) {
		manualPickFlow.update { it.copy(query = query) }
	}

	fun toggleManualSource(sourceName: String) {
		manualPickFlow.update { cur ->
			val next = cur.selectedSourceNames.toMutableSet()
			if (sourceName in next) next.remove(sourceName) else next.add(sourceName)
			cur.copy(selectedSourceNames = next)
		}
	}

	fun selectAllManualSources() {
		manualPickFlow.update { cur ->
			cur.copy(selectedSourceNames = cur.availableSources.mapTo(HashSet()) { it.name })
		}
	}

	fun clearManualSources() {
		manualPickFlow.update { it.copy(selectedSourceNames = emptySet()) }
	}

	fun searchManualCandidates() {
		val manual = manualPickFlow.value
		val seed = manual.seed ?: return
		val query = manual.query.trim().ifEmpty { seed.title }
		val selectedNames = manual.selectedSourceNames
		if (selectedNames.isEmpty()) {
			toastManager.show("Select at least one target source")
			return
		}
		manualSearchJob?.cancel()
		manualSearchJob = viewModelScope.launch(Dispatchers.IO) {
			manualPickFlow.update {
				it.copy(isSearching = true, isRunningAi = false, aiQueries = emptyList(), hasSearched = true, candidates = emptyList())
			}
			val isNovel = seed.source.isNovelSource
			val repoFactory = mangaRepositoryFactoryProvider.get()
			val targets = sourcesRepository.observeEnabledSources().first()
				.filter { it.mangaSource != seed.source && it.isNovelSource == isNovel && it.name in selectedNames }
			val seen = HashSet<String>()
			val found = ArrayList<MigrationCandidateItem>()
			val semaphore = Semaphore(MANUAL_CONCURRENCY)

			channelFlow {
				for (srcInfo in targets) {
					launch {
						val list = semaphore.withPermit {
							withTimeoutOrNull(MANUAL_TIMEOUT_MS) {
								val hits = runCatchingCancellable {
									searchHelperFactory.create(srcInfo.mangaSource)(query, SearchKind.SIMPLE)?.manga.orEmpty()
								}.getOrDefault(emptyList())
								hits.take(3).map { hit ->
									runCatchingCancellable {
										repoFactory.create(hit.source).getDetails(hit)
									}.getOrDefault(hit)
								}
							}.orEmpty()
						}
						send(list)
					}
				}
			}.collect { batch ->
				for (detailed in batch) {
					val dedupeKey = "${detailed.source.name}:${detailed.id}"
					if (!seen.add(dedupeKey)) continue
					found += MigrationCandidateItem(
						manga = detailed,
						sourceTitle = detailed.source.getTitle(context),
						chaptersCount = detailed.chaptersCount(),
						latestChapterLabel = formatLatestChapterLabel(detailed.chapters),
						matchBadge = "Query",
					)
				}
				manualPickFlow.update {
					it.copy(candidates = found.sortedByDescending { c -> c.chaptersCount })
				}
			}
			manualPickFlow.update { it.copy(isSearching = false) }
		}
	}

	fun runManualAiFallback() {
		val manual = manualPickFlow.value
		val seed = manual.seed ?: return
		if (manual.isSearching || manual.isRunningAi) return
		if (AiMode.fromKey(settings.aiMode) == AiMode.OFF) {
			toastManager.show("AI features are turned off")
			return
		}
		val selectedNames = manual.selectedSourceNames
		if (selectedNames.isEmpty()) {
			toastManager.show("Select at least one target source")
			return
		}
		manualSearchJob?.cancel()
		manualSearchJob = viewModelScope.launch(Dispatchers.IO) {
			manualPickFlow.update { it.copy(isRunningAi = true, aiQueries = emptyList()) }
			val suggestionRes = semanticTitleMatcherProvider.get().suggestAlternateQueries(
				title = seed.title,
				altTitles = seed.altTitles,
				isNovel = seed.source.isNovelSource,
			)
			suggestionRes.onFailure { err ->
				manualPickFlow.update { it.copy(isRunningAi = false) }
				toastManager.show(err.localizedMessage ?: "AI title suggestion unavailable")
				return@launch
			}
			val (queries, _) = suggestionRes.getOrThrow()
			manualPickFlow.update { it.copy(aiQueries = queries) }

			val isNovel = seed.source.isNovelSource
			val repoFactory = mangaRepositoryFactoryProvider.get()
			val targets = sourcesRepository.observeEnabledSources().first()
				.filter { it.mangaSource != seed.source && it.isNovelSource == isNovel && it.name in selectedNames }
			val existing = manualPickFlow.value.candidates.toMutableList()
			val seen = existing.mapTo(HashSet()) { "${it.manga.source.name}:${it.manga.id}" }
			val semaphore = Semaphore(MANUAL_CONCURRENCY)

			val expectedRefs = (queries + seed.title + seed.altTitles)
				.mapNotNull { TitleNormalizer.toCleanQuery(it).lowercase().takeIf(String::isNotBlank) }
				.distinct()
			val expectedSlugs = expectedRefs.mapTo(HashSet()) { TitleNormalizer.normalize(it) }

			channelFlow {
				for (srcInfo in targets) {
					launch {
						val picked = semaphore.withPermit {
							withTimeoutOrNull(MANUAL_TIMEOUT_MS) {
								val searchHelper = searchHelperFactory.create(srcInfo.mangaSource)
								var result: Manga? = null
								for (q in queries) {
									val hits = runCatchingCancellable {
										searchHelper(q, SearchKind.SIMPLE)?.manga.orEmpty()
									}.getOrDefault(emptyList())
									val hit = hits.firstOrNull { cand ->
										if (cand.id == seed.id || cand.source.isNovelSource != isNovel) return@firstOrNull false
										val candTitles = cand.altTitles + cand.title
										val slugMatch = candTitles.any { TitleNormalizer.normalize(it) in expectedSlugs }
										val approxMatch = candTitles.any { t ->
											val cleanT = TitleNormalizer.toCleanQuery(t).lowercase()
											cleanT.isNotBlank() && expectedRefs.any { ref -> cleanT.almostEquals(ref, 0.25f) }
										}
										slugMatch || approxMatch
									}
									if (hit != null) {
										result = runCatchingCancellable {
											repoFactory.create(hit.source).getDetails(hit)
										}.getOrDefault(hit)
										break
									}
								}
								result
							}
						}
						picked?.let { send(it) }
					}
				}
			}.collect { detailed ->
				val key = "${detailed.source.name}:${detailed.id}"
				if (!seen.add(key)) return@collect
				existing += MigrationCandidateItem(
					manga = detailed,
					sourceTitle = detailed.source.getTitle(context),
					chaptersCount = detailed.chaptersCount(),
					latestChapterLabel = formatLatestChapterLabel(detailed.chapters),
					matchBadge = "AI Alias",
				)
				manualPickFlow.update { it.copy(candidates = existing.sortedByDescending { c -> c.chaptersCount }) }
			}
			manualPickFlow.update { it.copy(isRunningAi = false) }
		}
	}

	fun stageManualCandidate(candidate: Manga) {
		val seed = manualPickFlow.value.seed ?: return
		manualSearchJob?.cancel()
		val sourceTitle = candidate.source.getTitle(context)
		proposalsStateFlow.update { bundle ->
			bundle.copy(
				proposals = bundle.proposals.map { p ->
					if (p.seed.id == seed.id && !p.isApplied) {
						val updatedAlts = (listOf(candidate) + p.alternateCandidates)
							.distinctBy { "${it.source.name}:${it.id}" }
						p.copy(
							workingReplacement = candidate,
							replacementSourceTitle = sourceTitle,
							replacementChaptersCount = candidate.chaptersCount(),
							replacementLatestChapterLabel = formatLatestChapterLabel(candidate.chapters),
							alternateCandidates = updatedAlts,
							isSelected = true,
							errorMessage = null,
						)
					} else {
						p
					}
				},
			)
		}
		stepFlow.value = BrokenWizardStep.REVIEW
		toastManager.show("Staged $sourceTitle for ${seed.title}")
	}

	private data class ScopeSelectionBundle(
		val scopeMode: ReSourceScopeMode = ReSourceScopeMode.BY_SOURCE,
		val selectedSourceNames: Set<String> = emptySet(),
		val expandedSourceName: String? = null,
		val titlesBySource: Map<String, List<Manga>> = emptyMap(),
		val selectedCategoryIds: Set<Long> = emptySet(),
		val categoryManga: List<Manga> = emptyList(),
		val preselectedManga: List<Manga> = emptyList(),
		val excludedMangaIds: Set<Long> = emptySet(),
	)

	private data class TargetConfigBundle(
		val orderedTargets: List<MigrationTargetSource> = emptyList(),
		val selectedTargetNames: Set<String> = emptySet(),
		val filterQuery: String = "",
		val preferMostChapters: Boolean = true,
		val verifyPagesOnScan: Boolean = true,
	)

	private data class ProposalsBundle(
		val isScanning: Boolean = false,
		val scanDone: Int = 0,
		val scanTotal: Int = 0,
		val currentScanTitle: String = "",
		val rateLimitedSources: Map<String, String> = emptyMap(),
		val proposals: List<SmartReplaceProposal> = emptyList(),
		val reviewFilter: ReSourceReviewFilter = ReSourceReviewFilter.ALL,
		val candidatePickerSeedId: Long? = null,
		val isApplying: Boolean = false,
		val applyDone: Int = 0,
		val applyTotal: Int = 0,
		val showConfirmDialog: Boolean = false,
	)

	private data class ManualPickBundle(
		val seed: Manga? = null,
		val query: String = "",
		val availableSources: List<MigrationTargetSource> = emptyList(),
		val selectedSourceNames: Set<String> = emptySet(),
		val isSearching: Boolean = false,
		val isRunningAi: Boolean = false,
		val aiQueries: List<String> = emptyList(),
		val hasSearched: Boolean = false,
		val candidates: List<MigrationCandidateItem> = emptyList(),
	)

	private data class CombinedMutable(
		val scope: ScopeSelectionBundle,
		val target: TargetConfigBundle,
		val proposals: ProposalsBundle,
		val manual: ManualPickBundle,
	)

	private companion object {
		const val SCAN_CONCURRENCY = 3
		const val MANUAL_CONCURRENCY = 4
		const val PER_TITLE_SCAN_TIMEOUT_MS = 15_000L
		const val MANUAL_TIMEOUT_MS = 12_000L
	}
}
