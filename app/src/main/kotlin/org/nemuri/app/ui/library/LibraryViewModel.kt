package org.nemuri.app.ui.library

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.ai.domain.LibraryResonanceHit
import org.koitharu.kotatsu.ai.domain.StoryResonanceUseCase
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.TABLE_FAVOURITES
import org.koitharu.kotatsu.core.db.TABLE_FAVOURITE_CATEGORIES
import org.koitharu.kotatsu.core.github.AppUpdateRepository
import org.koitharu.kotatsu.core.github.AppVersion
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ListMode
import org.koitharu.kotatsu.core.prefs.TriStateOption
import org.koitharu.kotatsu.core.ui.util.reverseAsync
import org.koitharu.kotatsu.download.ui.worker.DownloadTask
import org.koitharu.kotatsu.download.ui.worker.DownloadWorker
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.favourites.domain.model.CategoriesOrder
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.list.domain.ReadingProgress
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.tracker.domain.TrackingRepository
import org.koitharu.kotatsu.tracker.work.TrackWorker
import org.nemuri.app.ui.components.NemuriToastManager
import javax.inject.Inject

enum class LibraryQuickFilter(val label: String, val option: ListFilterOption?) {
	ALL("All", null),
	UNREAD("Unread", ListFilterOption.NOT_COMPLETED),
	DOWNLOADED("Downloaded", ListFilterOption.Downloaded),
	NEW_CHAPTERS("New Chapters", ListFilterOption.Macro.NEW_CHAPTERS),
	ONGOING("Ongoing", ListFilterOption.State(MangaState.ONGOING)),
	COMPLETED("Completed", ListFilterOption.Macro.COMPLETED),
}

@Immutable
data class LibraryMangaItem(
	val manga: Manga,
	val sourceTitle: String,
	val unreadCount: Int,
	val progress: Float,
	val isCaughtUp: Boolean,
	val isDownloaded: Boolean,
	val resonanceMatchPercent: Int? = null,
)

@Immutable
data class LibraryUiState(
	val categories: List<FavouriteCategory> = emptyList(),
	val categoryCounts: Map<Long, Int> = emptyMap(),
	val selectedCategoryId: Long = LibraryViewModel.ALL_CATEGORIES_ID,
	val items: List<LibraryMangaItem> = emptyList(),
	val totalLibraryCount: Int = 0,
	val query: String = "",
	val isResonanceSearchActive: Boolean = false,
	val quickFilter: LibraryQuickFilter = LibraryQuickFilter.ALL,
	val listMode: ListMode = ListMode.GRID,
	val gridColumns: Int = 3,
	val sortOrder: ListSortOrder = ListSortOrder.NEWEST,
	val selectedIds: Set<Long> = emptySet(),
	val isTrackerRunning: Boolean = false,
	val showAllCategoryTab: Boolean = true,
	val isLoaded: Boolean = false,
	val availableUpdate: AppVersion? = null,
	val isDownloadingUpdate: Boolean = false,
	val updateDownloadProgress: Float? = null,
)

private data class LibraryUpdateSnapshot(
	val availableUpdate: AppVersion? = null,
	val isDownloading: Boolean = false,
	val progress: Float? = null,
)

private data class LibraryControls(
	val categoryId: Long = LibraryViewModel.ALL_CATEGORIES_ID,
	val query: String = "",
	val quickFilter: LibraryQuickFilter = LibraryQuickFilter.ALL,
	val sortOrderOverride: ListSortOrder? = null,
)

private data class LibraryPrefSnapshot(
	val listMode: ListMode,
	val gridColumns: Int,
	val allSortOrder: ListSortOrder,
	val showAllTab: Boolean,
)

private data class LibrarySupplementary(
	val categories: List<FavouriteCategory>,
	val categoryCounts: Map<Long, Int>,
	val totalLibraryCount: Int,
	val progressByManga: Map<Long, Float>,
	val newChaptersByManga: Map<Long, Int>,
	val downloadedIds: Set<Long>,
	val isTrackerRunning: Boolean,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
	@ApplicationContext private val context: Context,
	private val db: MangaDatabase,
	private val favouritesRepository: FavouritesRepository,
	private val historyRepository: HistoryRepository,
	private val trackingRepository: TrackingRepository,
	private val downloadScheduler: DownloadWorker.Scheduler,
	private val trackScheduler: TrackWorker.Scheduler,
	private val appUpdateRepository: AppUpdateRepository,
	private val storyResonanceUseCase: StoryResonanceUseCase,
	private val settings: AppSettings,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val controls = MutableStateFlow(LibraryControls())
	private val selectedIdsFlow = MutableStateFlow<Set<Long>>(emptySet())
	private val resonanceHitsFlow = MutableStateFlow<Map<Long, LibraryResonanceHit>>(emptyMap())

	@Volatile
	private var latestLibrarySnapshot: List<Manga>? = null

	init {
		viewModelScope.launch(Dispatchers.IO) {
			val resonanceEnabledFlow = settings.observeChanges()
				.filter { it == null || it == AppSettings.KEY_AI_RESONANCE_ENABLED }
				.onStart { emit(null) }
				.map { settings.isResonanceEnabled }
				.distinctUntilChanged()
			combine(
				controls.map { it.query.trim() }.distinctUntilChanged().debounce(240L),
				resonanceEnabledFlow,
			) { q, enabled -> q to enabled }
				.collectLatest { (q, enabled) ->
					if (!enabled || q.length < 3) {
						resonanceHitsFlow.value = emptyMap()
					} else {
						val hits = runCatching {
							storyResonanceUseCase.searchLibraryByResonance(q, librarySnapshot = latestLibrarySnapshot)
						}.getOrDefault(emptyList())
						resonanceHitsFlow.value = hits.associateBy { it.manga.id }
					}
				}
		}
	}

	private val updateFlow = combine(
		appUpdateRepository.observeAvailableUpdate(),
		appUpdateRepository.observeIsDownloading(),
		appUpdateRepository.observeDownloadProgress(),
	) { version, isDownloading, progress ->
		LibraryUpdateSnapshot(
			availableUpdate = version,
			isDownloading = isDownloading,
			progress = progress,
		)
	}

	private val prefsFlow = settings.observeChanges()
		.filter { key ->
			key == null ||
				key == AppSettings.KEY_LIST_MODE ||
				key == AppSettings.KEY_LIST_MODE_FAVORITES ||
				key == AppSettings.KEY_GRID_SIZE ||
				key == AppSettings.KEY_FAVORITES_ORDER ||
				key == AppSettings.KEY_ALL_FAVOURITES_VISIBLE
		}
		.onStart { emit(null) }
		.map {
			LibraryPrefSnapshot(
				listMode = settings.favoritesListMode,
				gridColumns = gridColumnsFromPref(settings.gridSize),
				allSortOrder = settings.allFavoritesSortOrder,
				showAllTab = settings.isAllFavouritesVisible,
			)
		}

	private val categoryCountsFlow = db.getFavouritesDao()
		.observeCategoryCounts()
		.map { rows -> rows.associate { it.categoryId to it.mangaCount } }

	private val supplementaryFlow = combine(
		combine(
			favouritesRepository.observeCategoriesForLibrary(),
			favouritesRepository.observeMangaCount(),
			categoryCountsFlow,
		) { categories, totalCount, catCounts -> Triple(categories, totalCount, catCounts) },
		db.getHistoryDao().observeAllProgress()
			.map { rows ->
				rows.associate { row ->
					val pct = if (ReadingProgress.isValid(row.percent)) row.percent else 0f
					row.mangaId to pct
				}
			},
		db.getTracksDao().observeNewChaptersCounts()
			.map { rows -> rows.associate { it.mangaId to it.chaptersNew } },
		db.getLocalMangaIndexDao().observeAllMangaIds()
			.map { ids -> ids.toHashSet() },
		trackScheduler.observeIsRunning(),
	) { (categories, totalCount, catCounts), progress, newChapters, downloaded, running ->
		LibrarySupplementary(
			categories = categories,
			categoryCounts = catCounts,
			totalLibraryCount = totalCount,
			progressByManga = progress,
			newChaptersByManga = newChapters,
			downloadedIds = downloaded,
			isTrackerRunning = running,
		)
	}.shareIn(
		scope = viewModelScope,
		started = SharingStarted.WhileSubscribed(5_000L),
		replay = 1,
	)

	private val mangaListFlow = combine(controls, prefsFlow, supplementaryFlow) { ctrl, prefs, supp ->
		val effectiveCatId = resolveCategoryId(ctrl.categoryId, supp.categories, prefs.showAllTab)
		val catSort = supp.categories.firstOrNull { it.id == effectiveCatId }?.order ?: prefs.allSortOrder
		val filterSet = setOfNotNull(ctrl.quickFilter.option)
		Triple(effectiveCatId, catSort, filterSet)
	}.distinctUntilChanged().flatMapLatest { (catId, order, filterSet) ->
		if (catId == ALL_CATEGORIES_ID) {
			favouritesRepository.observeAll(order, filterSet, Int.MAX_VALUE)
		} else {
			favouritesRepository.observeAll(catId, order, filterSet, Int.MAX_VALUE)
		}
	}

	private val mappedStateFlow = combine(
		combine(mangaListFlow.onEach { latestLibrarySnapshot = it }, supplementaryFlow, prefsFlow) { list, supp, prefs ->
			Triple(list, supp, prefs)
		},
		controls,
		resonanceHitsFlow,
	) { (list, supp, prefs), ctrl, resonanceHits ->
		val effectiveCatId = resolveCategoryId(ctrl.categoryId, supp.categories, prefs.showAllTab)
		val effectiveSort = supp.categories.firstOrNull { it.id == effectiveCatId }?.order ?: prefs.allSortOrder
		val q = ctrl.query.trim()
		val hasResonanceMatches = q.isNotEmpty() && resonanceHits.isNotEmpty()
		val filtered = list.filter { manga ->
			q.isEmpty() ||
				manga.title.contains(q, ignoreCase = true) ||
				manga.altTitles.any { it.contains(q, ignoreCase = true) } ||
				manga.authors.any { it.contains(q, ignoreCase = true) } ||
				manga.tags.any { it.title.contains(q, ignoreCase = true) } ||
				manga.id in resonanceHits
		}
		val orderedList = if (hasResonanceMatches) {
			filtered.sortedByDescending { manga ->
				val directBoost = if (manga.title.contains(q, ignoreCase = true)) 1_000 else 0
				directBoost + (resonanceHits[manga.id]?.matchPercent ?: 0)
			}
		} else {
			filtered
		}
		val mapped = orderedList.map { manga ->
			val unread = supp.newChaptersByManga[manga.id] ?: 0
			val pct = supp.progressByManga[manga.id] ?: 0f
			LibraryMangaItem(
				manga = manga,
				sourceTitle = buildString {
					append(manga.source.getTitle(context))
					if (manga.source.isNovelSource) append(" • Novel")
				},
				unreadCount = unread,
				progress = pct,
				isCaughtUp = unread == 0 && ReadingProgress.isCompleted(pct),
				isDownloaded = manga.id in supp.downloadedIds,
				resonanceMatchPercent = resonanceHits[manga.id]?.matchPercent,
			)
		}

		LibraryUiState(
			categories = supp.categories,
			categoryCounts = supp.categoryCounts,
			selectedCategoryId = effectiveCatId,
			items = mapped,
			totalLibraryCount = supp.totalLibraryCount,
			query = ctrl.query,
			isResonanceSearchActive = hasResonanceMatches,
			quickFilter = ctrl.quickFilter,
			listMode = prefs.listMode,
			gridColumns = prefs.gridColumns,
			sortOrder = effectiveSort,
			isTrackerRunning = supp.isTrackerRunning,
			showAllCategoryTab = prefs.showAllTab,
			isLoaded = true,
		)
	}.flowOn(Dispatchers.IO)

	val uiState: StateFlow<LibraryUiState> = combine(
		mappedStateFlow,
		selectedIdsFlow,
		updateFlow,
	) { base, selected, upd ->
		base.copy(
			selectedIds = selected,
			availableUpdate = upd.availableUpdate,
			isDownloadingUpdate = upd.isDownloading,
			updateDownloadProgress = upd.progress,
		)
	}.stateIn(
			scope = viewModelScope,
			started = SharingStarted.WhileSubscribed(5_000L),
			initialValue = LibraryUiState(
				listMode = settings.favoritesListMode,
				gridColumns = gridColumnsFromPref(settings.gridSize),
				sortOrder = settings.allFavoritesSortOrder,
				showAllCategoryTab = settings.isAllFavouritesVisible,
				availableUpdate = appUpdateRepository.observeAvailableUpdate().value,
				isDownloadingUpdate = appUpdateRepository.observeIsDownloading().value,
				updateDownloadProgress = appUpdateRepository.observeDownloadProgress().value,
			),
		)

	fun installAvailableUpdate() {
		val version = uiState.value.availableUpdate ?: return
		viewModelScope.launch(Dispatchers.IO) {
			appUpdateRepository.downloadAndInstallUpdate(version).onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Failed to download update")
			}
		}
	}

	fun openAvailableUpdatePrompt() {
		uiState.value.availableUpdate?.let(appUpdateRepository::openUpdatePrompt)
	}

	fun dismissAvailableUpdate() {
		val version = uiState.value.availableUpdate ?: return
		appUpdateRepository.dismissUpdate(version.id)
	}

	fun selectCategory(categoryId: Long) {
		selectedIdsFlow.value = emptySet()
		controls.update { it.copy(categoryId = categoryId) }
	}

	fun setQuery(query: String) {
		controls.update { it.copy(query = query) }
	}

	fun setQuickFilter(filter: LibraryQuickFilter) {
		controls.update { it.copy(quickFilter = filter) }
	}

	fun setListMode(mode: ListMode) {
		settings.favoritesListMode = mode
	}

	fun setGridColumns(columns: Int) {
		settings.gridSize = prefFromGridColumns(columns)
	}

	fun setSortOrder(order: ListSortOrder) {
		val categoryId = uiState.value.selectedCategoryId
		if (categoryId == ALL_CATEGORIES_ID) {
			settings.allFavoritesSortOrder = order
		} else {
			viewModelScope.launch(Dispatchers.IO) {
				favouritesRepository.setCategoryOrder(categoryId, order)
			}
		}
	}

	fun toggleSelection(mangaId: Long) {
		selectedIdsFlow.update { current ->
			if (mangaId in current) current - mangaId else current + mangaId
		}
	}

	fun selectAll() {
		selectedIdsFlow.value = uiState.value.items.mapTo(HashSet()) { it.manga.id }
	}

	fun invertSelection() {
		val allIds = uiState.value.items.map { it.manga.id }
		val current = selectedIdsFlow.value
		selectedIdsFlow.value = allIds.filterTo(HashSet()) { it !in current }
	}

	fun setSelection(ids: Set<Long>) {
		selectedIdsFlow.value = ids
	}

	fun clearSelection() {
		selectedIdsFlow.value = emptySet()
	}

	fun setPortraitColumns(columns: Int) {
		settings.gridColumnsPortrait = columns.coerceIn(2, 6)
	}

	fun setLandscapeColumns(columns: Int) {
		settings.gridColumnsLandscape = columns.coerceIn(4, 9)
	}

	fun createCategory(title: String) {
		val trimmed = title.trim()
		if (trimmed.isEmpty()) return
		viewModelScope.launch(Dispatchers.IO) {
			val cat = favouritesRepository.createCategory(
				title = trimmed,
				sortOrder = settings.defaultCategorySortOrder,
				isTrackerEnabled = true,
				isNewChaptersDownloadEnabled = false,
				isVisibleOnShelf = true,
			)
			controls.update { it.copy(categoryId = cat.id) }
			toastManager.show("Created category \"${cat.title}\"")
		}
	}

	fun deleteSelectedCategory() {
		val categoryId = uiState.value.selectedCategoryId
		if (categoryId == ALL_CATEGORIES_ID) return
		deleteCategory(categoryId)
	}

	fun renameCategory(category: FavouriteCategory, newTitle: String) {
		val trimmed = newTitle.trim()
		if (trimmed.isEmpty() || trimmed == category.title) return
		viewModelScope.launch(Dispatchers.IO) {
			favouritesRepository.updateCategory(
				id = category.id,
				title = trimmed,
				sortOrder = category.order,
				isTrackerEnabled = category.isTrackingEnabled,
				isNewChaptersDownloadEnabled = category.isNewChaptersDownloadEnabled,
				isVisibleOnShelf = category.isVisibleInLibrary,
			)
			toastManager.show("Renamed to \"$trimmed\"")
		}
	}

	fun setCategoryVisibleInLibrary(categoryId: Long, visible: Boolean) {
		viewModelScope.launch(Dispatchers.IO) {
			favouritesRepository.updateCategory(categoryId, visible)
		}
	}

	fun setCategoryTracking(categoryId: Long, enabled: Boolean) {
		viewModelScope.launch(Dispatchers.IO) {
			favouritesRepository.updateCategoryTracking(categoryId, enabled)
		}
	}

	fun setCategoryAutoDownload(category: FavouriteCategory, enabled: Boolean) {
		viewModelScope.launch(Dispatchers.IO) {
			favouritesRepository.updateCategory(
				id = category.id,
				title = category.title,
				sortOrder = category.order,
				isTrackerEnabled = category.isTrackingEnabled,
				isNewChaptersDownloadEnabled = enabled,
				isVisibleOnShelf = category.isVisibleInLibrary,
			)
		}
	}

	fun moveCategory(categoryId: Long, delta: Int) {
		if (delta == 0) return
		val current = uiState.value.categories
		val idx = current.indexOfFirst { it.id == categoryId }
		if (idx < 0) return
		val targetIdx = (idx + delta).coerceIn(0, current.lastIndex)
		if (targetIdx == idx) return
		val mutable = current.toMutableList()
		val moved = mutable.removeAt(idx)
		mutable.add(targetIdx, moved)
		viewModelScope.launch(Dispatchers.IO) {
			settings.favouriteCategoriesOrder = CategoriesOrder.RANDOM
			favouritesRepository.reorderCategories(mutable.map { it.id })
		}
	}

	fun deleteCategory(categoryId: Long) {
		viewModelScope.launch(Dispatchers.IO) {
			favouritesRepository.removeCategories(listOf(categoryId))
			if (uiState.value.selectedCategoryId == categoryId) {
				controls.update { it.copy(categoryId = ALL_CATEGORIES_ID) }
			}
			toastManager.show("Category deleted")
		}
	}

	fun removeSelectedFromLibrary() {
		val ids = selectedIdsFlow.value.toSet()
		if (ids.isEmpty()) return
		selectedIdsFlow.value = emptySet()
		val currentCatId = uiState.value.selectedCategoryId
		viewModelScope.launch(Dispatchers.IO) {
			val handle = if (currentCatId == ALL_CATEGORIES_ID) {
				favouritesRepository.removeFromFavourites(ids)
			} else {
				favouritesRepository.removeFromCategory(currentCatId, ids)
			}
			toastManager.show(
				message = if (currentCatId == ALL_CATEGORIES_ID) {
					"Removed ${ids.size} title(s) from library"
				} else {
					"Removed ${ids.size} title(s) from category"
				},
				actionLabel = "Undo",
				onAction = { handle.reverseAsync() },
			)
		}
	}

	fun addSelectedToCategory(category: FavouriteCategory) {
		val ids = selectedIdsFlow.value
		val mangas = uiState.value.items.filter { it.manga.id in ids }.map { it.manga }
		if (mangas.isEmpty()) return
		selectedIdsFlow.value = emptySet()
		viewModelScope.launch(Dispatchers.IO) {
			favouritesRepository.addToCategory(category.id, mangas)
			toastManager.show("Added ${mangas.size} title(s) to ${category.title}")
		}
	}

	fun addSelectedToCategories(categoryIds: Set<Long>) {
		val ids = selectedIdsFlow.value
		val mangas = uiState.value.items.filter { it.manga.id in ids }.map { it.manga }
		if (mangas.isEmpty()) return
		selectedIdsFlow.value = emptySet()
		viewModelScope.launch(Dispatchers.IO) {
			favouritesRepository.batchAddToCategories(mangas, categoryIds)
			toastManager.show("Added ${mangas.size} title(s) to ${categoryIds.size.coerceAtLeast(1)} category(ies)")
		}
	}

	fun downloadSelected() {
		val ids = selectedIdsFlow.value
		val mangas = uiState.value.items.filter { it.manga.id in ids }.map { it.manga }
		if (mangas.isEmpty()) return
		selectedIdsFlow.value = emptySet()
		viewModelScope.launch(Dispatchers.IO) {
			val meteredAllowed = settings.allowDownloadOnMeteredNetwork != TriStateOption.DISABLED
			val tasks = mangas.map { manga ->
				manga to DownloadTask(
					mangaId = manga.id,
					isPaused = false,
					isSilent = false,
					chaptersIds = null,
					destination = null,
					format = null,
					allowMeteredNetwork = meteredAllowed,
				)
			}
			downloadScheduler.schedule(tasks)
			toastManager.show("Queued ${tasks.size} download(s)")
		}
	}

	fun markSelectedUpdatesRead() {
		val ids = selectedIdsFlow.value.toSet()
		if (ids.isEmpty()) return
		selectedIdsFlow.value = emptySet()
		viewModelScope.launch(Dispatchers.IO) {
			trackingRepository.clearUpdates(ids)
			toastManager.show("Marked ${ids.size} title(s) read")
		}
	}

	fun markSelectedUnread() {
		val ids = selectedIdsFlow.value.toSet()
		if (ids.isEmpty()) return
		selectedIdsFlow.value = emptySet()
		viewModelScope.launch(Dispatchers.IO) {
			val undoHandle = historyRepository.delete(ids)
			toastManager.show(
				message = "Reset reading progress for ${ids.size} title(s)",
				actionLabel = "Undo",
				onAction = { undoHandle.reverseAsync() },
			)
		}
	}

	fun checkForUpdatesNow() {
		viewModelScope.launch(Dispatchers.IO) {
			if (uiState.value.isTrackerRunning) {
				trackScheduler.stopNow()
				toastManager.show("Stopped library update check")
			} else {
				trackScheduler.startNow()
				toastManager.show("Checking library for updates…")
			}
		}
	}

	private fun resolveCategoryId(
		requestedId: Long,
		categories: List<FavouriteCategory>,
		showAllTab: Boolean,
	): Long {
		if (requestedId == ALL_CATEGORIES_ID && (showAllTab || categories.isEmpty())) {
			return ALL_CATEGORIES_ID
		}
		if (categories.any { it.id == requestedId }) {
			return requestedId
		}
		return if (showAllTab || categories.isEmpty()) ALL_CATEGORIES_ID else categories.first().id
	}

	private fun gridColumnsFromPref(gridSize: Int): Int = when {
		gridSize >= 130 -> 2
		gridSize >= 95 -> 3
		gridSize >= 75 -> 4
		else -> 5
	}

	private fun prefFromGridColumns(columns: Int): Int = when (columns) {
		2 -> 135
		3 -> 100
		4 -> 80
		else -> 65
	}

	companion object {
		const val ALL_CATEGORIES_ID = 0L
	}
}
