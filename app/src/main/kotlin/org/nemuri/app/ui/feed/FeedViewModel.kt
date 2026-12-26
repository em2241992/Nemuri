package org.nemuri.app.ui.feed

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.ai.domain.StoryResonanceUseCase
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException
import org.koitharu.kotatsu.core.github.AppUpdateRepository
import org.koitharu.kotatsu.core.github.AppVersion
import org.koitharu.kotatsu.core.model.MangaHistory
import org.koitharu.kotatsu.core.model.MangaSourceInfo
import org.koitharu.kotatsu.core.model.getSummary
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.homeUrl
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.FeedScreenMode
import org.koitharu.kotatsu.core.prefs.TriStateOption
import org.koitharu.kotatsu.core.ui.util.reverseAsync
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.download.ui.worker.DownloadTask
import org.koitharu.kotatsu.download.ui.worker.DownloadWorker
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.SortOrder
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.suggestions.ui.SuggestionsWorker
import org.koitharu.kotatsu.tracker.domain.TrackingRepository
import org.koitharu.kotatsu.tracker.domain.model.TrackingLogItem
import org.koitharu.kotatsu.tracker.work.TrackWorker
import org.nemuri.app.browser.WebViewChallengeAction
import org.nemuri.app.browser.toWebViewChallengeAction
import org.nemuri.app.ui.components.NemuriToastManager
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import kotlin.math.roundToInt
import kotlin.random.Random

enum class HubSection(val key: String, val label: String) {
	CONTINUE_READING("continue_reading", "Continue Reading"),
	UPDATES("updates", "Recent Updates"),
	RECENTLY_ADDED("recently_added", "Recently Added"),
	HOME_SOURCE("home_source", "Pinned Home Source"),
	SUGGESTED_FOR_YOU("suggested_for_you", "Suggested For You"),
}

enum class HubPickNextMode(val label: String, val subtitle: String) {
	QUICK_CATCH_UP("Quick Catch-Up", "In-progress series with 1–3 chapters left"),
	BINGE_READY("Binge Ready", "Titles with 20+ unread chapters ready to dive into"),
	SURPRISE_ME("Surprise Me", "Random unread pick from your library"),
}

enum class DiscoveryVibe(val label: String, val query: String) {
	DARK("Dark", "dark psychological thriller tragedy gritty horror mature"),
	COZY("Cozy", "cozy slice life healing wholesome warm relaxing gentle"),
	HIGH_STAKES("High Stakes", "survival battle action revenge tournament tension danger"),
	MIND_BENDING("Mind-Bending", "mystery psychological time loop detective twist conspiracy"),
	HIDDEN_GEMS("Hidden Gems", "seinen drama craft merchant medical historical slice mature"),
}

enum class FeedSecondaryFilter(val label: String) {
	ALL("All"),
	UNREAD("Unread"),
	DOWNLOADED("Downloaded"),
	NOT_IN_LIBRARY("Not in Library"),
}

@Immutable
data class FeedSourceOption(
	val sourceInfo: MangaSourceInfo,
	val sourceName: String,
	val title: String,
	val summary: String?,
	val homeUrl: String?,
	val isPinned: Boolean,
	val isNovel: Boolean,
)

@Immutable
data class FeedHubCarousel(
	val id: String,
	val title: String,
	val items: List<Manga>,
	val sortOrder: SortOrder? = null,
)

@Immutable
data class FeedEntryItem(
	val logId: Long,
	val logItem: TrackingLogItem,
	val sourceTitle: String,
	val chaptersSummary: String,
	val shortChapterLabel: String,
	val newChaptersCount: Int,
	val timeLabel: String,
	val dateGroup: String,
	val firstChapterId: Long?,
)

@Immutable
data class ContinueReadingItem(
	val manga: Manga,
	val history: MangaHistory,
	val progressPercentLabel: String,
	val progressBarFraction: Float,
	val sourceTitle: String,
	val newChaptersBadgeCount: Int = 0,
	val remainingChapters: Int? = null,
	val daysSinceLastRead: Int = 0,
)

@Immutable
data class FeedUiState(
	val mode: FeedScreenMode = FeedScreenMode.HUB,
	val isUpdatesGridView: Boolean = false,
	val hiddenHubSections: Set<String> = emptySet(),
	val offlineCount: Int = 0,
	val secondaryFilter: FeedSecondaryFilter = FeedSecondaryFilter.ALL,
	val continueReading: List<ContinueReadingItem> = emptyList(),
	val recentlyAdded: List<Manga> = emptyList(),
	val hubUpdates: List<FeedEntryItem> = emptyList(),
	val galleryEntries: List<FeedEntryItem> = emptyList(),
	val groups: Map<String, List<FeedEntryItem>> = emptyMap(),
	val totalCount: Int = 0,
	val unreadCount: Int = 0,
	val readFeedCount: Int = 0,
	val query: String = "",
	val isTrackerRunning: Boolean = false,
	val isLoaded: Boolean = false,
	// Pinned Home Source Hub Carousels (Popular & Latest Updates)
	val enabledSources: List<FeedSourceOption> = emptyList(),
	val homeSource: FeedSourceOption? = null,
	val isHomeSourceExplicitlyPinned: Boolean = false,
	val isHomeSourceLoading: Boolean = false,
	val homeSourceError: String? = null,
	val homeSourceCloudFlare: CloudFlareProtectedException? = null,
	val homeSourceInteractive: InteractiveActionRequiredException? = null,
	val homeSourceBrowserUrl: String? = null,
	val homeCarousels: List<FeedHubCarousel> = emptyList(),
	val libraryMangaIds: Set<Long> = emptySet(),
	val libraryMangaUrls: Set<String> = emptySet(),
	// For You Recommendations & Interactive Taste Profile Filter
	val isDiscoveryLoading: Boolean = false,
	val selectedGenre: String? = null,
	val selectedVibe: DiscoveryVibe? = null,
	val isScoringVibe: Boolean = false,
	val discoveryPreview: List<DiscoveryRecommendation> = emptyList(),
	val discoverySections: List<DiscoverySection> = emptyList(),
	val discoveryGridItems: List<DiscoveryRecommendation> = emptyList(),
	val discoveryGenres: List<String> = emptyList(),
	val availableUpdate: AppVersion? = null,
	val isDownloadingUpdate: Boolean = false,
	val updateDownloadProgress: Float? = null,
	val showSuggestionsOptIn: Boolean = false,
)

private data class FeedPrefsSnapshot(
	val mode: FeedScreenMode,
	val isUpdatesGridView: Boolean,
	val hiddenHubSections: Set<String>,
	val unreadOnlyDefault: Boolean,
	val preferredHomeSourceName: String?,
	val showSuggestionsOptIn: Boolean,
)

private data class FeedUpdateSnapshot(
	val availableUpdate: AppVersion? = null,
	val isDownloading: Boolean = false,
	val progress: Float? = null,
)

private data class HomeSourceRawState(
	val sourceName: String? = null,
	val isLoading: Boolean = false,
	val error: String? = null,
	val cloudFlare: CloudFlareProtectedException? = null,
	val interactive: InteractiveActionRequiredException? = null,
	val browserUrl: String? = null,
	val carousels: List<FeedHubCarousel> = emptyList(),
)

private data class DiscoveryRawState(
	val isLoading: Boolean = false,
	val result: DiscoveryFeedResult = DiscoveryFeedResult(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FeedViewModel @Inject constructor(
	@ApplicationContext private val context: Context,
	private val db: MangaDatabase,
	private val trackingRepository: TrackingRepository,
	private val historyRepository: HistoryRepository,
	private val favouritesRepository: FavouritesRepository,
	private val sourcesRepository: MangaSourcesRepository,
	private val mangaRepositoryFactoryProvider: Provider<MangaRepository.Factory>,
	private val feedDiscoveryUseCase: FeedDiscoveryUseCase,
	private val storyResonanceUseCase: StoryResonanceUseCase,
	private val trackScheduler: TrackWorker.Scheduler,
	private val downloadScheduler: DownloadWorker.Scheduler,
	private val suggestionsScheduler: SuggestionsWorker.Scheduler,
	private val appUpdateRepository: AppUpdateRepository,
	private val settings: AppSettings,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val queryFlow = MutableStateFlow("")
	private val secondaryFilterFlow = MutableStateFlow(
		if (settings.isFeedUnreadOnly) FeedSecondaryFilter.UNREAD else FeedSecondaryFilter.ALL,
	)
	private val selectedGenreFlow = MutableStateFlow<String?>(null)
	private val selectedVibeFlow = MutableStateFlow<DiscoveryVibe?>(null)
	private val vibeScoresFlow = MutableStateFlow<Map<Long, Int>>(emptyMap())
	private val isScoringVibeFlow = MutableStateFlow(false)
	private val homeSourceRawFlow = MutableStateFlow(HomeSourceRawState())
	private val discoveryRawFlow = MutableStateFlow(DiscoveryRawState(isLoading = true))

	@Volatile
	private var loadedHomeSourceName: String? = null
	private var homeSourceJob: Job? = null
	private var discoveryJob: Job? = null
	private var vibeScoreJob: Job? = null

	private val prefsFlow = settings.observeChanges()
		.filter { key ->
			key == null ||
				key == AppSettings.KEY_FEED_MODE ||
				key == AppSettings.KEY_FEED_UPDATES_GRID_VIEW ||
				key == AppSettings.KEY_HIDDEN_HUB_SECTIONS ||
				key == AppSettings.KEY_FEED_HUB_MODE ||
				key == AppSettings.KEY_FEED_UNREAD_ONLY ||
				key == AppSettings.KEY_EXPLORE_HOME_SOURCE ||
				key == AppSettings.KEY_SUGGESTIONS_PROMPT_HANDLED ||
				key == AppSettings.KEY_SUGGESTIONS
		}
		.onStart { emit(null) }
		.map {
			FeedPrefsSnapshot(
				mode = settings.feedMode,
				isUpdatesGridView = settings.isFeedUpdatesGridView,
				hiddenHubSections = settings.hiddenHubSections,
				unreadOnlyDefault = settings.isFeedUnreadOnly,
				preferredHomeSourceName = settings.exploreHomeSource,
				showSuggestionsOptIn = !settings.isSuggestionsPromptHandled,
			)
		}

	private val updateFlow = combine(
		appUpdateRepository.observeAvailableUpdate(),
		appUpdateRepository.observeIsDownloading(),
		appUpdateRepository.observeDownloadProgress(),
	) { version, isDownloading, progress ->
		FeedUpdateSnapshot(
			availableUpdate = version,
			isDownloading = isDownloading,
			progress = progress,
		)
	}

	private val enabledSourceOptionsFlow = sourcesRepository.observeEnabledSources()
		.map { list ->
			list.map { info ->
				FeedSourceOption(
					sourceInfo = info,
					sourceName = info.name,
					title = info.getTitle(context),
					summary = info.getSummary(context),
					homeUrl = info.homeUrl,
					isPinned = info.isPinned,
					isNovel = info.isNovelSource,
				)
			}
		}

	// TrackLogsDao SQL-backed filtering for All / Unread / Downloaded / Not in Library
	private val filteredLogsFlow = secondaryFilterFlow.flatMapLatest { filter ->
		val options: Set<ListFilterOption> = when (filter) {
			FeedSecondaryFilter.ALL -> emptySet()
			FeedSecondaryFilter.UNREAD -> setOf(ListFilterOption.Unread)
			FeedSecondaryFilter.DOWNLOADED -> setOf(ListFilterOption.Downloaded)
			FeedSecondaryFilter.NOT_IN_LIBRARY -> setOf(ListFilterOption.NOT_FAVORITE)
		}
		trackingRepository.observeTrackingLog(limit = 500, filterOptions = options)
	}

	private val readLogsCountFlow = db.getTrackLogsDao().observeReadCount()
		.distinctUntilChanged()

	private val favouriteIdUrlsFlow = db.getFavouritesDao().observeFavouriteIdUrls()
		.shareIn(
			scope = viewModelScope,
			started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(60_000L),
			replay = 1,
		)

	private val continueItemsFlow = secondaryFilterFlow.flatMapLatest { filter ->
		val historyOptions: Set<ListFilterOption> = when (filter) {
			FeedSecondaryFilter.ALL -> emptySet()
			FeedSecondaryFilter.UNREAD -> setOf(ListFilterOption.NOT_COMPLETED)
			FeedSecondaryFilter.DOWNLOADED -> setOf(ListFilterOption.Downloaded)
			FeedSecondaryFilter.NOT_IN_LIBRARY -> setOf(ListFilterOption.NOT_FAVORITE)
		}
		historyRepository.observeAllWithHistory(ListSortOrder.LAST_READ, historyOptions, 16)
			.distinctUntilChanged()
			.mapLatest { historyList ->
				val chaptersDao = db.getChaptersDao()
				val uniqueItems = historyList.distinctBy { it.manga.id }
				val chapterIds = uniqueItems.mapNotNull { it.history.chapterId.takeIf { id -> id != 0L } }.distinct()
				val mangaIds = uniqueItems.map { it.manga.id }.distinct()
				val metaByChapterId = if (chapterIds.isNotEmpty()) {
					runCatching { chaptersDao.findMetaByChapterIds(chapterIds) }
						.getOrDefault(emptyList())
						.associateBy { it.mangaId to it.chapterId }
				} else {
					emptyMap()
				}
				val countByMangaId = if (mangaIds.isNotEmpty()) {
					runCatching { chaptersDao.countByMangaIds(mangaIds) }
						.getOrDefault(emptyList())
						.associate { it.mangaId to it.chaptersCount }
				} else {
					emptyMap()
				}
				val nowMs = System.currentTimeMillis()
				uniqueItems.map { item ->
					val matched = metaByChapterId[item.manga.id to item.history.chapterId]
					val totalCount = countByMangaId[item.manga.id] ?: item.history.chaptersCount
					val (label, barFraction) = resolveMeaningfulReadProgress(
						matchedChapter = matched,
						totalChaptersCount = totalCount,
						history = item.history,
					)
					val remaining = if (matched != null && totalCount > 0) {
						(totalCount - (matched.index + 1)).takeIf { it > 0 }
					} else {
						null
					}
					val daysSince = ((nowMs - item.history.updatedAt.toEpochMilli()) / 86_400_000L)
						.toInt()
						.coerceAtLeast(0)
					ContinueReadingItem(
						manga = item.manga,
						history = item.history,
						progressPercentLabel = label,
						progressBarFraction = barFraction,
						sourceTitle = item.manga.source.getTitle(context),
						remainingChapters = remaining,
						daysSinceLastRead = daysSince,
					)
				}
			}
	}

	private val recentFavsFlow = secondaryFilterFlow.flatMapLatest { filter ->
		val favOptions: Set<ListFilterOption> = when (filter) {
			FeedSecondaryFilter.DOWNLOADED -> setOf(ListFilterOption.Downloaded)
			else -> emptySet()
		}
		if (filter == FeedSecondaryFilter.NOT_IN_LIBRARY) {
			kotlinx.coroutines.flow.flowOf(emptyList())
		} else {
			favouritesRepository.observeAll(ListSortOrder.NEWEST, favOptions, 16)
		}
	}

	private val offlineCountFlow = db.getLocalMangaIndexDao()
		.observeAllMangaIds()
		.map { it.size }
		.distinctUntilChanged()

	private val countersFlow = combine(
		trackingRepository.observeUnreadUpdatesCount(),
		readLogsCountFlow,
		offlineCountFlow,
	) { unreadCount, readCount, offlineCount ->
		Triple(unreadCount, readCount, offlineCount)
	}

	private val localHubDataFlow = combine(
		continueItemsFlow,
		recentFavsFlow,
		favouriteIdUrlsFlow,
		countersFlow,
	) { continueItems, recentFavs, allFavIdUrls, counters ->
		LocalHubSnapshot(
			continueItems = continueItems,
			recentFavs = recentFavs,
			allFavIdUrls = allFavIdUrls,
			unreadCount = counters.first,
			readFeedCount = counters.second,
			offlineCount = counters.third,
		)
	}

	init {
		// Load Pinned Home Source (Popular & Latest Updates) only when Hub mode is active and section visible
		viewModelScope.launch(Dispatchers.IO) {
			combine(enabledSourceOptionsFlow, prefsFlow) { sources, prefs ->
				val hidden = HubSection.HOME_SOURCE.key in prefs.hiddenHubSections
				Triple(prefs.mode, hidden, resolveHomeSourceOption(sources, prefs.preferredHomeSourceName))
			}
				.distinctUntilChanged { a, b -> a.first == b.first && a.second == b.second && a.third?.sourceName == b.third?.sourceName }
				.collect { (mode, isHidden, resolved) ->
					if (mode != FeedScreenMode.HUB || isHidden) return@collect
					if (resolved == null) {
						loadedHomeSourceName = null
						homeSourceJob?.cancel()
						homeSourceRawFlow.value = HomeSourceRawState()
					} else if (resolved.sourceName != loadedHomeSourceName) {
						triggerHomeSourceLoad(resolved)
					}
				}
		}

		// Load For You discovery recommendations only when For You or visible Hub teaser is active
		viewModelScope.launch(Dispatchers.IO) {
			combine(
				enabledSourceOptionsFlow.map { it.size }.distinctUntilChanged(),
				prefsFlow.map { it.mode to (HubSection.SUGGESTED_FOR_YOU.key in it.hiddenHubSections) }.distinctUntilChanged(),
			) { count, modeHidden -> Triple(count, modeHidden.first, modeHidden.second) }
				.collect { (count, mode, hubSuggestionsHidden) ->
					val needForHub = mode == FeedScreenMode.HUB && !hubSuggestionsHidden
					if (mode != FeedScreenMode.FOR_YOU && !needForHub) {
						if (discoveryRawFlow.value.isLoading && discoveryJob?.isActive != true) {
							discoveryRawFlow.value = discoveryRawFlow.value.copy(isLoading = false)
						}
						return@collect
					}
					if (count > 0) {
						if (discoveryRawFlow.value.result.sections.isEmpty()) {
							refreshDiscovery(force = true)
						}
					} else {
						discoveryRawFlow.value = DiscoveryRawState(isLoading = false)
					}
				}
		}
	}

	private val baseFeedFlow = combine(
		localHubDataFlow,
		prefsFlow,
		queryFlow,
		secondaryFilterFlow,
	) { localData, prefs, query, secFilter ->
		BaseFeedInputs(localData, prefs, query, secFilter)
	}

	private val vibeStateFlow = combine(
		selectedVibeFlow,
		vibeScoresFlow,
		isScoringVibeFlow,
	) { vibe, scores, scoring ->
		VibeFilterSnapshot(vibe, scores, scoring)
	}

	private val remoteFeedFlow = combine(
		enabledSourceOptionsFlow,
		homeSourceRawFlow,
		discoveryRawFlow,
		combine(selectedGenreFlow, vibeStateFlow) { genre, vibeSnap -> genre to vibeSnap },
		trackScheduler.observeIsRunning(),
	) { sources, homeRaw, discoveryRaw, genreAndVibe, isTrackerRunning ->
		RemoteFeedInputs(
			sources = sources,
			homeRaw = homeRaw,
			discoveryRaw = discoveryRaw,
			selectedGenre = genreAndVibe.first,
			vibeState = genreAndVibe.second,
			isTrackerRunning = isTrackerRunning,
		)
	}

	private data class MappedLogsResult(
		val entries: List<FeedEntryItem>,
		val groups: Map<String, List<FeedEntryItem>>,
		val hubUpdates: List<FeedEntryItem>,
	)

	private val mappedLogsFlow = combine(
		filteredLogsFlow,
		queryFlow,
		secondaryFilterFlow,
	) { logs, query, secFilter ->
		val trimmed = query.trim()
		val zoneId = ZoneId.systemDefault()
		val today = LocalDate.now(zoneId)
		val yesterday = today.minusDays(1)
		val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())

		val filteredEntries = logs
			.asSequence()
			.filter { item ->
				trimmed.isEmpty() ||
					item.manga.title.contains(trimmed, ignoreCase = true) ||
					item.chapters.any { ch -> ch.name.contains(trimmed, ignoreCase = true) } ||
					item.manga.source.getTitle(context).contains(trimmed, ignoreCase = true)
			}
			.map { item ->
				val date = item.createdAt.atZone(zoneId).toLocalDate()
				val groupLabel = when (date) {
					today -> "Today"
					yesterday -> "Yesterday"
					else -> dateFormatter.format(date)
				}
				val relative = DateUtils.getRelativeTimeSpanString(
					item.createdAt.toEpochMilli(),
					System.currentTimeMillis(),
					DateUtils.MINUTE_IN_MILLIS,
					DateUtils.FORMAT_ABBREV_RELATIVE,
				).toString()
				val firstName = item.chapters.firstOrNull()?.name?.trim().orEmpty()
				val chaptersText = when (item.chapters.size) {
					0 -> "Updated"
					1 -> firstName
					2 -> "${item.chapters[0].name} • ${item.chapters[1].name}"
					else -> "$firstName + ${item.chapters.size - 1} more"
				}
				val shortCh = firstName.ifEmpty { "New chapter" }
				val sourcePrefix = if (item.manga.source.isNovelSource) "Novel" else null
				val sourceName = listOfNotNull(sourcePrefix, item.manga.source.getTitle(context))
					.joinToString(" • ")

				FeedEntryItem(
					logId = item.id,
					logItem = item,
					sourceTitle = sourceName,
					chaptersSummary = chaptersText,
					shortChapterLabel = shortCh,
					newChaptersCount = item.chapters.count { it.isNew }.takeIf { it > 0 } ?: item.chapters.size,
					timeLabel = relative,
					dateGroup = groupLabel,
					firstChapterId = item.chapters.firstOrNull()?.id,
				)
			}
			.toList()
			.distinctBy { it.logId }

		val hubUpdates = if (secFilter == FeedSecondaryFilter.ALL) {
			(filteredEntries.filter { it.logItem.isNew }.ifEmpty { filteredEntries }).take(6)
		} else {
			filteredEntries.take(6)
		}
		MappedLogsResult(
			entries = filteredEntries,
			groups = filteredEntries.groupBy { it.dateGroup },
			hubUpdates = hubUpdates,
		)
	}.distinctUntilChanged().flowOn(Dispatchers.IO)

	val uiState: StateFlow<FeedUiState> = combine(
		baseFeedFlow,
		mappedLogsFlow,
		remoteFeedFlow,
		updateFlow,
	) { base, mappedLogs, remote, upd ->
		val trimmed = base.query.trim()
		val filteredEntries = mappedLogs.entries
		val hubUpdates = mappedLogs.hubUpdates

		val unreadByMangaId = HashMap<Long, Int>()
		for (entry in filteredEntries) {
			if (entry.logItem.isNew) {
				val id = entry.logItem.manga.id
				unreadByMangaId[id] = (unreadByMangaId[id] ?: 0) + entry.newChaptersCount.coerceAtLeast(1)
			}
		}

		val continueItems = base.localData.continueItems
			.filter { item ->
				trimmed.isEmpty() || item.manga.title.contains(trimmed, ignoreCase = true)
			}
			.map { item ->
				val newCount = unreadByMangaId[item.manga.id] ?: 0
				if (newCount > 0) item.copy(newChaptersBadgeCount = newCount) else item
			}

		val recentAddedItems = base.localData.recentFavs.filter { manga ->
			trimmed.isEmpty() || manga.title.contains(trimmed, ignoreCase = true)
		}.distinctBy { it.id }

		val libIds = base.localData.allFavIdUrls.mapTo(HashSet(base.localData.allFavIdUrls.size)) { it.mangaId }
		val libUrls = base.localData.allFavIdUrls.mapTo(HashSet(base.localData.allFavIdUrls.size)) { it.url }

		val resolvedHome = resolveHomeSourceOption(
			sources = remote.sources,
			preferredName = base.prefs.preferredHomeSourceName,
		)
		val isExplicitHome = resolvedHome != null &&
			!base.prefs.preferredHomeSourceName.isNullOrBlank() &&
			resolvedHome.sourceName == base.prefs.preferredHomeSourceName
		val matchingHomeRaw = remote.homeRaw.takeIf {
			resolvedHome != null && it.sourceName == resolvedHome.sourceName
		}

		val filteredCarousels = matchingHomeRaw?.carousels.orEmpty().mapNotNull { carousel ->
			val items = carousel.items.filter { manga ->
				val matchesQuery = trimmed.isEmpty() || manga.title.contains(trimmed, ignoreCase = true)
				val matchesNotInLib = base.secondaryFilter != FeedSecondaryFilter.NOT_IN_LIBRARY ||
					(manga.id !in libIds && manga.url !in libUrls)
				matchesQuery && matchesNotInLib
			}
			if (items.isEmpty()) null else carousel.copy(items = items)
		}

		val availableGenres = remote.discoveryRaw.result.matchedGenres
		val validSelectedGenre = remote.selectedGenre?.takeIf { sel ->
			availableGenres.any { it.equals(sel, ignoreCase = true) }
		}

		fun DiscoveryRecommendation.matchesBaseFilters(): Boolean {
			val matchesQuery = trimmed.isEmpty() ||
				manga.title.contains(trimmed, ignoreCase = true) ||
				reasonLabel.contains(trimmed, ignoreCase = true) ||
				sourceTitle.contains(trimmed, ignoreCase = true)
			val matchesNotInLib = base.secondaryFilter != FeedSecondaryFilter.NOT_IN_LIBRARY || !inLibrary
			return matchesQuery && matchesNotInLib
		}

		fun DiscoveryRecommendation.matchesGenreChip(genre: String): Boolean {
			return matchedGenres.any { it.equals(genre, ignoreCase = true) || it.contains(genre, ignoreCase = true) } ||
				manga.tags.any { it.title.equals(genre, ignoreCase = true) || it.title.contains(genre, ignoreCase = true) } ||
				reasonLabel.contains(genre, ignoreCase = true)
		}

		val activeVibe = remote.vibeState.vibe
		val vibeScores = remote.vibeState.scores
		fun applyVibeFilter(list: List<DiscoveryRecommendation>, fallbackMin: Int = 1): List<DiscoveryRecommendation> {
			if (activeVibe == null || vibeScores.isEmpty()) return list
			val ranked = list.map { rec -> rec to (vibeScores[rec.manga.id] ?: 0) }
			val strong = ranked.filter { it.second >= 20 }.sortedByDescending { it.second }
			val chosen = if (strong.size >= fallbackMin) {
				strong
			} else {
				ranked.filter { it.second > 0 }.sortedByDescending { it.second }.take(12)
			}
			return chosen.map { (rec, score) ->
				rec.copy(reasonLabel = "${activeVibe.label} • ${score}%")
			}
		}

		val discoveryFilteredSections = remote.discoveryRaw.result.sections.mapNotNull { sec ->
			val sectionMatchesGenre = validSelectedGenre != null && sec.title.contains(validSelectedGenre, ignoreCase = true)
			val baseItems = sec.items.filter { rec ->
				rec.matchesBaseFilters() &&
					(validSelectedGenre == null || sectionMatchesGenre || rec.matchesGenreChip(validSelectedGenre))
			}
			val items = if (activeVibe != null && vibeScores.isNotEmpty()) {
				applyVibeFilter(baseItems, fallbackMin = 1)
			} else {
				baseItems
			}
			if (items.isEmpty()) null else sec.copy(items = items)
		}

		val rawFilteredGrid = remote.discoveryRaw.result.discoveryGridItems.filter { rec ->
			rec.matchesBaseFilters() && (validSelectedGenre == null || rec.matchesGenreChip(validSelectedGenre))
		}
		val gridWithGenreBackfill = if (validSelectedGenre != null && rawFilteredGrid.size < 12) {
			(rawFilteredGrid + discoveryFilteredSections.flatMap { it.items })
				.distinctBy { it.manga.id }
				.take(48)
		} else {
			rawFilteredGrid
		}
		val discoveryFilteredGrid = if (activeVibe != null && vibeScores.isNotEmpty()) {
			val pool = (gridWithGenreBackfill + remote.discoveryRaw.result.sections.flatMap { it.items })
				.distinctBy { it.manga.id }
			applyVibeFilter(pool, fallbackMin = 4).take(48)
		} else {
			gridWithGenreBackfill
		}

		val hubPreviewItems = remote.discoveryRaw.result.previewItems
			.ifEmpty {
				(remote.discoveryRaw.result.sections.flatMap { it.items } + remote.discoveryRaw.result.discoveryGridItems)
			}
			.filter { it.matchesBaseFilters() }
			.distinctBy { it.manga.id }
			.take(16)

		FeedUiState(
			mode = base.prefs.mode,
			isUpdatesGridView = base.prefs.isUpdatesGridView,
			hiddenHubSections = base.prefs.hiddenHubSections,
			offlineCount = base.localData.offlineCount,
			secondaryFilter = base.secondaryFilter,
			continueReading = continueItems,
			recentlyAdded = recentAddedItems,
			hubUpdates = hubUpdates,
			galleryEntries = filteredEntries,
			groups = mappedLogs.groups,
			totalCount = filteredEntries.size,
			unreadCount = base.localData.unreadCount,
			readFeedCount = base.localData.readFeedCount,
			query = base.query,
			isTrackerRunning = remote.isTrackerRunning,
			isLoaded = true,
			enabledSources = remote.sources,
			homeSource = resolvedHome,
			isHomeSourceExplicitlyPinned = isExplicitHome,
			isHomeSourceLoading = matchingHomeRaw?.isLoading == true,
			homeSourceError = matchingHomeRaw?.error,
			homeSourceCloudFlare = matchingHomeRaw?.cloudFlare,
			homeSourceInteractive = matchingHomeRaw?.interactive,
			homeSourceBrowserUrl = matchingHomeRaw?.browserUrl,
			homeCarousels = filteredCarousels,
			libraryMangaIds = libIds,
			libraryMangaUrls = libUrls,
			isDiscoveryLoading = remote.discoveryRaw.isLoading,
			selectedGenre = validSelectedGenre,
			selectedVibe = activeVibe,
			isScoringVibe = remote.vibeState.isScoring,
			discoveryPreview = hubPreviewItems,
			discoverySections = discoveryFilteredSections,
			discoveryGridItems = discoveryFilteredGrid,
			discoveryGenres = availableGenres,
			availableUpdate = upd.availableUpdate,
			isDownloadingUpdate = upd.isDownloading,
			updateDownloadProgress = upd.progress,
			showSuggestionsOptIn = base.prefs.showSuggestionsOptIn,
		)
	}
		.flowOn(Dispatchers.IO)
		.stateIn(
			scope = viewModelScope,
			started = SharingStarted.WhileSubscribed(60_000L),
			initialValue = FeedUiState(
				mode = settings.feedMode,
				isUpdatesGridView = settings.isFeedUpdatesGridView,
				hiddenHubSections = settings.hiddenHubSections,
				availableUpdate = appUpdateRepository.observeAvailableUpdate().value,
				isDownloadingUpdate = appUpdateRepository.observeIsDownloading().value,
				updateDownloadProgress = appUpdateRepository.observeDownloadProgress().value,
				showSuggestionsOptIn = !settings.isSuggestionsPromptHandled,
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

	fun enablePersonalizedSuggestions() {
		settings.isSuggestionsEnabled = true
		settings.isSuggestionsPromptHandled = true
		viewModelScope.launch(Dispatchers.IO) {
			runCatching {
				suggestionsScheduler.schedule()
				suggestionsScheduler.startNow()
			}
			toastManager.show("Personalized suggestions enabled")
		}
		refreshDiscovery(force = true)
	}

	fun dismissSuggestionsPrompt() {
		settings.isSuggestionsEnabled = false
		settings.isSuggestionsPromptHandled = true
	}

	private fun resolveMeaningfulReadProgress(
		matchedChapter: org.koitharu.kotatsu.core.db.dao.ChaptersDao.ChapterMetaTuple?,
		totalChaptersCount: Int,
		history: MangaHistory,
	): Pair<String, Float> {
		val chapterLabel: String? = when {
			matchedChapter != null && matchedChapter.number > 0f -> {
				val num = matchedChapter.number
				if (num % 1f == 0f) {
					"Ch. ${num.toInt()}"
				} else {
					val clean = BigDecimal.valueOf(num.toDouble()).stripTrailingZeros().toPlainString()
					"Ch. $clean"
				}
			}
			matchedChapter != null && matchedChapter.index >= 0 -> {
				"Ch. ${matchedChapter.index + 1}"
			}
			history.percent in 0f..1f && totalChaptersCount > 0 -> {
				val estimatedCh = (history.percent * totalChaptersCount).roundToInt().coerceAtLeast(1)
				"Ch. $estimatedCh"
			}
			else -> null
		}

		val validPct = history.percent in 0f..1f
		val roundedPct = if (validPct) (history.percent * 100f).roundToInt() else 0
		val hasInChapterActivity = (validPct && history.percent > 0f) || history.page > 0 || history.scroll > 0

		val label = when {
			chapterLabel != null && validPct && roundedPct >= 1 -> "$chapterLabel • $roundedPct%"
			chapterLabel != null && hasInChapterActivity -> "$chapterLabel • <1%"
			chapterLabel != null -> chapterLabel
			validPct && roundedPct >= 1 -> "${maxOf(1, roundedPct)}%"
			history.page > 0 -> "Page ${history.page + 1}"
			hasInChapterActivity -> "<1%"
			else -> "Page 1"
		}

		val barFraction = when {
			validPct && history.percent > 0f -> history.percent.coerceIn(0.03f, 1f)
			matchedChapter != null && totalChaptersCount > 0 -> {
				((matchedChapter.index + 1f) / totalChaptersCount.toFloat()).coerceIn(0.04f, 1f)
			}
			else -> 0.04f
		}
		return label to barFraction
	}

	private fun resolveHomeSourceOption(
		sources: List<FeedSourceOption>,
		preferredName: String?,
	): FeedSourceOption? {
		if (sources.isEmpty()) return null
		return sources.firstOrNull { it.sourceName == preferredName }
			?: sources.firstOrNull { it.isPinned && !it.isNovel }
			?: sources.firstOrNull { !it.isNovel }
			?: sources.firstOrNull()
	}

	fun setMode(mode: FeedScreenMode) {
		settings.feedMode = mode
		if (mode == FeedScreenMode.FOR_YOU && discoveryRawFlow.value.result.sections.isEmpty() && !discoveryRawFlow.value.isLoading) {
			refreshDiscovery(force = true)
		}
	}

	fun setUpdatesGridView(isGrid: Boolean) {
		settings.isFeedUpdatesGridView = isGrid
	}

	fun toggleUpdatesViewMode() {
		settings.isFeedUpdatesGridView = !settings.isFeedUpdatesGridView
	}

	fun setSecondaryFilter(filter: FeedSecondaryFilter) {
		secondaryFilterFlow.value = filter
		if (filter == FeedSecondaryFilter.UNREAD || filter == FeedSecondaryFilter.ALL) {
			settings.isFeedUnreadOnly = (filter == FeedSecondaryFilter.UNREAD)
		}
	}

	fun setSelectedGenre(genre: String?) {
		selectedGenreFlow.value = if (genre != null && selectedGenreFlow.value.equals(genre, ignoreCase = true)) {
			null
		} else {
			genre
		}
	}

	fun setSelectedVibe(vibe: DiscoveryVibe?) {
		val target = if (vibe != null && selectedVibeFlow.value == vibe) null else vibe
		selectedVibeFlow.value = target
		vibeScoreJob?.cancel()
		vibeScoresFlow.value = emptyMap()
		if (target == null) {
			isScoringVibeFlow.value = false
			return
		}
		rescoreActiveVibe(target, discoveryRawFlow.value.result)
	}

	private fun rescoreActiveVibe(target: DiscoveryVibe, raw: DiscoveryFeedResult) {
		vibeScoreJob?.cancel()
		vibeScoreJob = viewModelScope.launch(Dispatchers.IO) {
			isScoringVibeFlow.value = true
			val candidates = buildList {
				raw.sections.forEach { sec -> sec.items.forEach { add(it.manga) } }
				raw.discoveryGridItems.forEach { add(it.manga) }
			}.distinctBy { it.id }
			val scores = runCatchingCancellable {
				storyResonanceUseCase.scoreCandidatesForVibe(target.query, candidates)
			}.getOrDefault(emptyMap())
			if (selectedVibeFlow.value == target) {
				vibeScoresFlow.value = scores
				isScoringVibeFlow.value = false
			}
		}
	}

	fun toggleHubSection(sectionKey: String) {
		val current = settings.hiddenHubSections.toMutableSet()
		if (!current.add(sectionKey)) {
			current.remove(sectionKey)
		}
		settings.hiddenHubSections = current
	}

	fun pickNextToRead(
		mode: HubPickNextMode? = null,
		onSelected: (Manga, MangaHistory?) -> Unit,
	) {
		viewModelScope.launch(Dispatchers.IO) {
			val historyEntries = runCatchingCancellable {
				historyRepository.observeAllWithHistory(ListSortOrder.LAST_READ, emptySet(), 120).first()
			}.getOrDefault(emptyList())
			val favs = runCatchingCancellable {
				favouritesRepository.getAllManga()
			}.getOrDefault(emptyList())
			val historyById = historyEntries.associateBy { it.manga.id }
			val chaptersDao = db.getChaptersDao()
			val mangaIds = (historyEntries.map { it.manga.id } + favs.map { it.id }).distinct()
			val chapterIds = historyEntries.mapNotNull { it.history.chapterId.takeIf { id -> id != 0L } }.distinct()
			val metaByKey = if (chapterIds.isNotEmpty()) {
				runCatching { chaptersDao.findMetaByChapterIds(chapterIds) }
					.getOrDefault(emptyList())
					.associateBy { it.mangaId to it.chapterId }
			} else {
				emptyMap()
			}
			val countByMangaId = if (mangaIds.isNotEmpty()) {
				runCatching { chaptersDao.countByMangaIds(mangaIds) }
					.getOrDefault(emptyList())
					.associate { it.mangaId to it.chaptersCount }
			} else {
				emptyMap()
			}

			fun remainingFor(mangaId: Long): Int? {
				val total = countByMangaId[mangaId] ?: return null
				val hist = historyById[mangaId]?.history ?: return total.takeIf { it > 0 }
				val meta = metaByKey[mangaId to hist.chapterId] ?: return (total - 1).takeIf { hist.percent < 0.99f && it > 0 }
				return (total - (meta.index + 1)).takeIf { it > 0 }
			}

			val quickPool = historyEntries.filter { entry ->
				val rem = remainingFor(entry.manga.id)
				rem != null && rem in 1..3
			}.map { it.manga to it.history }

			val bingePool = buildList {
				for (entry in historyEntries) {
					val rem = remainingFor(entry.manga.id)
					if (rem != null && rem >= 20) add(entry.manga to entry.history)
				}
				for (m in favs) {
					if (m.id !in historyById && (countByMangaId[m.id] ?: 0) >= 20) {
						add(m to null)
					}
				}
			}

			val surprisePool = buildList {
				for (m in favs) {
					val hist = historyById[m.id]?.history
					if (hist == null || hist.percent < 0.98f) add(m to hist)
				}
				if (isEmpty()) {
					favs.forEach { add(it to historyById[it.id]?.history) }
				}
				if (isEmpty()) {
					historyEntries.forEach { add(it.manga to it.history) }
				}
			}

			val activeInProgress = historyEntries
				.filter { it.history.percent < 0.98f }
				.map { it.manga to it.history }

			val chosen: Pair<Manga, MangaHistory?>? = when (mode) {
				HubPickNextMode.QUICK_CATCH_UP -> quickPool.randomOrNull(Random)
				HubPickNextMode.BINGE_READY -> bingePool.randomOrNull(Random)
				HubPickNextMode.SURPRISE_ME -> surprisePool.randomOrNull(Random)
				null -> quickPool.randomOrNull(Random)
					?: activeInProgress.randomOrNull(Random)
					?: surprisePool.randomOrNull(Random)
			}

			withContext(Dispatchers.Main) {
				if (chosen != null) {
					onSelected(chosen.first, chosen.second)
				} else {
					val msg = when (mode) {
						HubPickNextMode.QUICK_CATCH_UP -> "No series with 1–3 chapters left right now"
						HubPickNextMode.BINGE_READY -> "No titles with 20+ unread chapters yet"
						else -> "Add a title to your library first"
					}
					toastManager.show(msg)
				}
			}
		}
	}

	fun setQuery(query: String) {
		queryFlow.value = query
	}

	fun setHomeSource(sourceName: String?) {
		val normalized = sourceName?.takeIf { it.isNotBlank() }
		settings.exploreHomeSource = normalized
		loadedHomeSourceName = null
		val target = resolveHomeSourceOption(uiState.value.enabledSources, normalized)
		if (target != null) {
			triggerHomeSourceLoad(target)
			toastManager.show(
				if (normalized == null) {
					"Feed Hub source set to Automatic (${target.title})"
				} else {
					"Pinned ${target.title} to Feed Hub"
				},
			)
		} else if (normalized == null) {
			toastManager.show("Feed Hub source set to Automatic")
		}
	}

	fun refreshHomeSource() {
		val current = uiState.value.homeSource ?: return
		loadedHomeSourceName = null
		triggerHomeSourceLoad(current)
	}

	fun refreshDiscovery(force: Boolean = true) {
		if (!force && discoveryJob?.isActive == true) return
		discoveryJob?.cancel()
		discoveryJob = viewModelScope.launch(Dispatchers.IO) {
			discoveryRawFlow.value = discoveryRawFlow.value.copy(isLoading = true)
			val result = runCatchingCancellable {
				feedDiscoveryUseCase.loadDiscoveryFeed(settings.exploreHomeSource)
			}.getOrDefault(DiscoveryFeedResult())
			discoveryRawFlow.value = DiscoveryRawState(
				isLoading = false,
				result = result,
			)
			selectedVibeFlow.value?.let { activeVibe ->
				rescoreActiveVibe(activeVibe, result)
			}
		}
	}

	private fun triggerHomeSourceLoad(option: FeedSourceOption) {
		loadedHomeSourceName = option.sourceName
		homeSourceJob?.cancel()
		homeSourceJob = viewModelScope.launch(Dispatchers.IO) {
			homeSourceRawFlow.value = HomeSourceRawState(sourceName = option.sourceName, isLoading = true)
			var capturedError: Throwable? = null
			val result = runCatchingCancellable {
				val repo = mangaRepositoryFactoryProvider.get().create(option.sourceInfo.mangaSource)
				val sortOrders = repo.sortOrders
				coroutineScope {
					val popOrder = when {
						SortOrder.POPULARITY in sortOrders -> SortOrder.POPULARITY
						SortOrder.RATING in sortOrders -> SortOrder.RATING
						else -> repo.defaultSortOrder
					}
					val popJob = async {
						runCatchingCancellable {
							repo.getList(0, popOrder, MangaListFilter()).distinctBy { it.id }.take(15)
						}
					}

					val latestOrder = when {
						SortOrder.UPDATED in sortOrders -> SortOrder.UPDATED
						SortOrder.NEWEST in sortOrders -> SortOrder.NEWEST
						else -> null
					}
					val latestJob = latestOrder?.takeIf { it != popOrder }?.let { ord ->
						async {
							runCatchingCancellable {
								repo.getList(0, ord, MangaListFilter()).distinctBy { it.id }.take(15)
							}
						}
					}

					val popRes = popJob.await()
					val latestRes = latestJob?.await()
					capturedError = popRes.exceptionOrNull() ?: latestRes?.exceptionOrNull()

					buildList {
						popRes.getOrNull()?.takeIf { it.isNotEmpty() }?.let { items ->
							add(
								FeedHubCarousel(
									id = "popular",
									title = "Popular on ${option.title}",
									items = items,
									sortOrder = popOrder,
								),
							)
						}
						latestRes?.getOrNull()?.takeIf { it.isNotEmpty() }?.let { items ->
							add(
								FeedHubCarousel(
									id = "latest",
									title = "Latest Updates on ${option.title}",
									items = items,
									sortOrder = latestOrder,
								),
							)
						}
					}
				}
			}
			if (loadedHomeSourceName != option.sourceName) return@launch
			result.onSuccess { carousels ->
				val err = if (carousels.isEmpty()) capturedError else null
				val challenge = err?.toWebViewChallengeAction(
					fallbackUrl = option.homeUrl,
					fallbackSource = option.sourceInfo.mangaSource,
					title = option.title,
				)
				homeSourceRawFlow.value = HomeSourceRawState(
					sourceName = option.sourceName,
					isLoading = false,
					error = when {
						carousels.isNotEmpty() -> null
						err != null -> err.getDisplayMessage(context.resources)
						else -> "No feeds returned by ${option.title}"
					},
					cloudFlare = (challenge as? WebViewChallengeAction.CloudFlare)?.exception,
					interactive = (challenge as? WebViewChallengeAction.Interactive)?.exception,
					browserUrl = (challenge as? WebViewChallengeAction.BrowserUrl)?.url,
					carousels = carousels,
				)
			}.onFailure { err ->
				val challenge = err.toWebViewChallengeAction(
					fallbackUrl = option.homeUrl,
					fallbackSource = option.sourceInfo.mangaSource,
					title = option.title,
				)
				homeSourceRawFlow.value = HomeSourceRawState(
					sourceName = option.sourceName,
					isLoading = false,
					error = err.getDisplayMessage(context.resources),
					cloudFlare = (challenge as? WebViewChallengeAction.CloudFlare)?.exception,
					interactive = (challenge as? WebViewChallengeAction.Interactive)?.exception,
					browserUrl = (challenge as? WebViewChallengeAction.BrowserUrl)?.url,
				)
			}
		}
	}

	fun checkForUpdatesNow() {
		viewModelScope.launch(Dispatchers.IO) {
			if (uiState.value.isTrackerRunning) {
				trackScheduler.stopNow()
				toastManager.show("Stopped update check")
			} else {
				trackScheduler.startNow()
				toastManager.show("Checking for new chapters…")
			}
		}
	}

	fun markMangaRead(mangaId: Long) {
		viewModelScope.launch(Dispatchers.IO) {
			val handle = trackingRepository.markLogsRead(mangaId)
			toastManager.show(
				message = "Marked updates read",
				actionLabel = "Undo",
				onAction = { handle.reverseAsync() },
			)
		}
	}

	fun removeLogEntry(logId: Long) {
		viewModelScope.launch(Dispatchers.IO) {
			val handle = trackingRepository.removeLog(logId)
			if (handle != null) {
				toastManager.show(
					message = "Removed feed entry",
					actionLabel = "Undo",
					onAction = { handle.reverseAsync() },
				)
			}
		}
	}

	fun downloadUpdates(entry: FeedEntryItem) {
		viewModelScope.launch(Dispatchers.IO) {
			val manga = entry.logItem.manga
			val chapterIds = entry.logItem.chapters
				.mapNotNull { it.id }
				.toLongArray()
				.takeIf { it.isNotEmpty() }
			val meteredAllowed = settings.allowDownloadOnMeteredNetwork != TriStateOption.DISABLED
			downloadScheduler.schedule(
				listOf(
					manga to DownloadTask(
						mangaId = manga.id,
						isPaused = false,
						isSilent = false,
						chaptersIds = chapterIds,
						destination = null,
						format = null,
						allowMeteredNetwork = meteredAllowed,
					),
				),
			)
			toastManager.show("Queued download for ${manga.title}")
		}
	}

	fun markAllRead() {
		viewModelScope.launch(Dispatchers.IO) {
			val mangaIds = db.getTrackLogsDao().findMangaIds().toList()
			trackingRepository.clearCounters()
			if (mangaIds.isNotEmpty()) {
				trackingRepository.clearUpdates(mangaIds)
			}
			toastManager.show("Marked all updates read")
		}
	}

	fun clearReadFeedEntries() {
		viewModelScope.launch(Dispatchers.IO) {
			val logsDao = db.getTrackLogsDao()
			val readEntries = logsDao.findAllForSync().filter { !it.isUnread }
			if (readEntries.isEmpty()) {
				toastManager.show("No read feed entries to clear")
				return@launch
			}
			for (entry in readEntries) {
				logsDao.delete(entry.id)
			}
			toastManager.show(
				message = "Cleared ${readEntries.size} read ${if (readEntries.size == 1) "entry" else "entries"}",
				actionLabel = "Undo",
				onAction = {
					viewModelScope.launch(Dispatchers.IO) {
						for (entry in readEntries) {
							logsDao.insert(entry)
						}
					}
				},
			)
		}
	}

	fun clearFeedHistory() {
		viewModelScope.launch(Dispatchers.IO) {
			trackingRepository.clearLogs()
			toastManager.show("Cleared updates feed")
		}
	}

	private data class VibeFilterSnapshot(
		val vibe: DiscoveryVibe?,
		val scores: Map<Long, Int>,
		val isScoring: Boolean,
	)

	private data class LocalHubSnapshot(
		val continueItems: List<ContinueReadingItem>,
		val recentFavs: List<Manga>,
		val allFavIdUrls: List<org.koitharu.kotatsu.favourites.data.FavouritesDao.MangaIdUrlTuple>,
		val unreadCount: Int,
		val readFeedCount: Int,
		val offlineCount: Int,
	)

	private data class BaseFeedInputs(
		val localData: LocalHubSnapshot,
		val prefs: FeedPrefsSnapshot,
		val query: String,
		val secondaryFilter: FeedSecondaryFilter,
	)

	private data class RemoteFeedInputs(
		val sources: List<FeedSourceOption>,
		val homeRaw: HomeSourceRawState,
		val discoveryRaw: DiscoveryRawState,
		val selectedGenre: String?,
		val vibeState: VibeFilterSnapshot,
		val isTrackerRunning: Boolean,
	)
}
