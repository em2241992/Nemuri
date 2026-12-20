package org.nemuri.app.ui.feed

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.filter
import org.koitharu.kotatsu.core.model.MangaHistory
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.prefs.CoverAspectRatio
import org.koitharu.kotatsu.core.prefs.FeedScreenMode
import org.koitharu.kotatsu.core.prefs.GridGutterDensity
import org.koitharu.kotatsu.core.prefs.MangaCardStyle
import org.koitharu.kotatsu.core.prefs.QuickScrollButtonsMode
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.browser.CloudFlareActivity
import org.nemuri.app.browser.NemuriBrowserActivity
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.AppTab
import org.nemuri.app.navigation.LocalTabReselectEvents
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.DismissKeyboardOnScroll
import org.nemuri.app.ui.components.LayoutStudioPrefs
import org.nemuri.app.ui.components.LocalLayoutStudioPrefs
import org.nemuri.app.ui.components.MangaComfortableGridCard
import org.nemuri.app.ui.components.MangaCompactGridCard
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriListNavigationOverlay
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.NemuriSuggestionsOptInCard
import org.nemuri.app.ui.components.NemuriTopSearchHeader
import org.nemuri.app.ui.components.NemuriUpdateBanner
import org.nemuri.app.ui.components.NonWrappingBadgeText
import org.nemuri.app.ui.components.SnappingSwipeRow
import org.nemuri.app.ui.components.cornerSafeBadgeInset
import org.nemuri.app.ui.components.cornerSafeBottomPadding
import org.nemuri.app.ui.components.cornerSafeHorizontalPadding
import org.nemuri.app.ui.components.pinchToStepColumns
import org.nemuri.app.ui.components.rememberAppSettings
import org.nemuri.app.ui.components.rememberNemuriScrollAdapter
import org.nemuri.app.ui.components.rememberRootTabBottomPadding
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriSharedCover
import org.nemuri.app.ui.theme.yorhaTacticalBrackets

private val FEED_MODE_ORDER = listOf(
	FeedScreenMode.HUB,
	FeedScreenMode.UPDATES,
	FeedScreenMode.FOR_YOU,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenChapter: (Manga, Long) -> Unit,
	onOpenSettings: () -> Unit,
	onResumeReading: (Manga, MangaHistory) -> Unit = { manga, history ->
		onOpenChapter(manga, history.chapterId)
	},
	onOpenSourceBrowse: (String) -> Unit = {},
	onOpenExplore: () -> Unit = {},
	onOpenLocalFiles: () -> Unit = {},
	onOpenBrokenSources: () -> Unit = {},
	viewModel: FeedViewModel = viewModel(),
) {
	val context = LocalContext.current
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()
	val layoutPrefs = LocalLayoutStudioPrefs.current
	val appSettings = rememberAppSettings()
	val config = LocalConfiguration.current
	val isLandscape = config.screenWidthDp > config.screenHeightDp
	val libraryCols = layoutPrefs.columnsForOrientation(isLandscape)
	val feedGridColumns = layoutPrefs.feedColumnsForOrientation(isLandscape)

	val baseBottomPadding = rememberRootTabBottomPadding()
	val actionPillBottomPadding = rememberRootTabBottomPadding(extraBottom = 64.dp)

	var showClearDialog by remember { mutableStateOf(false) }
	var showHomeSourcePicker by remember { mutableStateOf(false) }
	var showFeedDisplaySheet by remember { mutableStateOf(false) }
	var showPickNextDialog by remember { mutableStateOf(false) }
	val handlePickNext: (HubPickNextMode?) -> Unit = { mode ->
		viewModel.pickNextToRead(mode) { manga, history ->
			MangaTransferCache.put(manga)
			if (history != null) {
				onResumeReading(manga, history)
			} else {
				onOpenDetails(manga, null)
			}
		}
	}
	val hubListState = rememberLazyListState()
	val updatesListState = rememberLazyListState()
	val galleryGridState = rememberLazyGridState()
	val forYouListState = rememberLazyListState()
	val keyboardController = LocalSoftwareKeyboardController.current
	DismissKeyboardOnScroll {
		hubListState.isScrollInProgress ||
			updatesListState.isScrollInProgress ||
			galleryGridState.isScrollInProgress ||
			forYouListState.isScrollInProgress
	}
	val searchFocusRequester = remember { FocusRequester() }
	val tabReselectEvents = LocalTabReselectEvents.current

	LaunchedEffect(tabReselectEvents, uiState.mode, uiState.isUpdatesGridView) {
		tabReselectEvents.filter { it == AppTab.FEED }.collect {
			when (uiState.mode) {
				FeedScreenMode.HUB -> {
					if (hubListState.firstVisibleItemIndex > 0 || hubListState.firstVisibleItemScrollOffset > 0) {
						if (hubListState.firstVisibleItemIndex > 30) hubListState.scrollToItem(0) else hubListState.animateScrollToItem(0)
					} else {
						runCatching { searchFocusRequester.requestFocus() }
						keyboardController?.show()
					}
				}
				FeedScreenMode.UPDATES -> {
					if (uiState.isUpdatesGridView) {
						if (galleryGridState.firstVisibleItemIndex > 0 || galleryGridState.firstVisibleItemScrollOffset > 0) {
							if (galleryGridState.firstVisibleItemIndex > 30) galleryGridState.scrollToItem(0) else galleryGridState.animateScrollToItem(0)
						} else {
							runCatching { searchFocusRequester.requestFocus() }
							keyboardController?.show()
						}
					} else {
						if (updatesListState.firstVisibleItemIndex > 0 || updatesListState.firstVisibleItemScrollOffset > 0) {
							if (updatesListState.firstVisibleItemIndex > 30) updatesListState.scrollToItem(0) else updatesListState.animateScrollToItem(0)
						} else {
							runCatching { searchFocusRequester.requestFocus() }
							keyboardController?.show()
						}
					}
				}
				FeedScreenMode.FOR_YOU -> {
					if (forYouListState.firstVisibleItemIndex > 0 || forYouListState.firstVisibleItemScrollOffset > 0) {
						if (forYouListState.firstVisibleItemIndex > 30) forYouListState.scrollToItem(0) else forYouListState.animateScrollToItem(0)
					} else {
						runCatching { searchFocusRequester.requestFocus() }
						keyboardController?.show()
					}
				}
			}
		}
	}

	val cfLauncher = rememberLauncherForActivityResult(CloudFlareActivity.Contract()) { solved ->
		if (solved) viewModel.refreshHomeSource()
	}
	val browserLauncher = rememberLauncherForActivityResult(NemuriBrowserActivity.Contract()) { solved ->
		if (solved) viewModel.refreshHomeSource()
	}

	val searchPlaceholder = when (uiState.mode) {
		FeedScreenMode.HUB -> "Search hub, library & updates…"
		FeedScreenMode.UPDATES -> if (uiState.isUpdatesGridView) "Filter update covers…" else "Search chapter updates…"
		FeedScreenMode.FOR_YOU -> "Filter recommendations…"
	}

	val activeTuneCount = (if (layoutPrefs.feedGridColumnsOverride in 2..6) 1 else 0) +
		(if (uiState.mode == FeedScreenMode.FOR_YOU && uiState.selectedGenre != null) 1 else 0)

	Column(modifier = Modifier.fillMaxSize()) {
		NemuriTopSearchHeader(
			query = uiState.query,
			onQueryChange = viewModel::setQuery,
			placeholder = searchPlaceholder,
			activeFilterCount = activeTuneCount,
			onTuneClick = { showFeedDisplaySheet = true },
			onSettingsClick = onOpenSettings,
			searchFocusRequester = searchFocusRequester,
		)

		uiState.availableUpdate?.let { update ->
			NemuriUpdateBanner(
				version = update,
				isDownloading = uiState.isDownloadingUpdate,
				downloadProgress = uiState.updateDownloadProgress,
				onInstall = viewModel::installAvailableUpdate,
				onDismiss = viewModel::dismissAvailableUpdate,
				onOpenDetails = viewModel::openAvailableUpdatePrompt,
			)
		}

		// Row 1: 3 Equal-Width Persisted Mode Tabs (Hub | Updates | For You)
		val feedTabs = remember(uiState.unreadCount) {
			listOf(
				org.nemuri.app.ui.components.NemuriSegmentedTabItem(
					label = "Hub",
					icon = Icons.Default.Dashboard,
				),
				org.nemuri.app.ui.components.NemuriSegmentedTabItem(
					label = "Updates",
					icon = Icons.Default.Bolt,
					badgeCount = uiState.unreadCount,
				),
				org.nemuri.app.ui.components.NemuriSegmentedTabItem(
					label = "For You",
					icon = Icons.Default.AutoAwesome,
				),
			)
		}
		org.nemuri.app.ui.components.NemuriSegmentedTabBar(
			items = feedTabs,
			selectedIndex = FEED_MODE_ORDER.indexOf(uiState.mode).coerceAtLeast(0),
			onSelect = { idx ->
				NemuriHaptics.tick(context)
				viewModel.setMode(FEED_MODE_ORDER[idx])
			},
			modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
		)

		// Row 2: Secondary Filter Chips + persisted List/Grid view toggle on Updates
		if (uiState.mode == FeedScreenMode.UPDATES) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(end = 16.dp, top = 2.dp, bottom = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				LazyRow(
					modifier = Modifier
						.weight(1f)
						.clipToBounds(),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalAlignment = Alignment.CenterVertically,
					contentPadding = PaddingValues(start = 16.dp, end = 4.dp),
				) {
					items(FeedSecondaryFilter.entries, key = { it.name }) { filter ->
						val selected = uiState.secondaryFilter == filter
						val chipLabel = if (filter == FeedSecondaryFilter.UNREAD && uiState.unreadCount > 0) {
							"Unread (${uiState.unreadCount})"
						} else {
							filter.label
						}
						FeedFilterChip(
							label = chipLabel,
							selected = selected,
							onClick = {
								NemuriHaptics.tick(context)
								viewModel.setSecondaryFilter(filter)
							},
						)
					}
				}
				val toggleShape = NemuriTheme.pillShape()
				Surface(
					color = if (uiState.isUpdatesGridView) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = toggleShape,
					border = BorderStroke(
						1.dp,
						if (uiState.isUpdatesGridView) NemuriTheme.colors.cyan.copy(alpha = 0.6f) else NemuriTheme.colors.border.copy(alpha = 0.55f),
					),
					modifier = Modifier
						.height(34.dp)
						.clip(toggleShape)
						.clickable {
							NemuriHaptics.tick(context)
							viewModel.toggleUpdatesViewMode()
						},
				) {
					Row(
						modifier = Modifier.padding(horizontal = 10.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp),
					) {
						Icon(
							imageVector = if (uiState.isUpdatesGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
							contentDescription = if (uiState.isUpdatesGridView) "Switch to list view" else "Switch to grid view",
							tint = if (uiState.isUpdatesGridView) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
							modifier = Modifier.size(16.dp),
						)
						Text(
							text = if (uiState.isUpdatesGridView) "List" else "Grid",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = if (uiState.isUpdatesGridView) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
							maxLines = 1,
							softWrap = false,
						)
					}
				}
			}
		}

		when {
			!uiState.isLoaded -> {
				org.nemuri.app.ui.components.NemuriListSkeleton()
			}

			uiState.mode == FeedScreenMode.HUB -> {
				PullToRefreshBox(
					isRefreshing = uiState.isTrackerRunning,
					onRefresh = viewModel::checkForUpdatesNow,
					modifier = Modifier.fillMaxSize(),
				) {
					FeedHubView(
						uiState = uiState,
						listState = hubListState,
						cornerRadiusDp = layoutPrefs.cardCornerRadiusDp,
						aspectRatio = layoutPrefs.coverAspectRatio.ratio,
						bottomPadding = baseBottomPadding,
						onOpenDetails = onOpenDetails,
						onOpenChapter = onOpenChapter,
						onResumeReading = onResumeReading,
						onOpenSourceBrowse = onOpenSourceBrowse,
						onOpenExplore = onOpenExplore,
						onPickHomeSource = { showHomeSourcePicker = true },
						onRefreshHomeSource = viewModel::refreshHomeSource,
						onSolveChallenge = {
							val home = uiState.homeSource
							val cf = uiState.homeSourceCloudFlare
							val interactive = uiState.homeSourceInteractive
							val browserUrl = uiState.homeSourceBrowserUrl ?: home?.homeUrl
							when {
								cf != null -> cfLauncher.launch(cf)
								interactive != null -> browserLauncher.launch(interactive)
								home != null && !browserUrl.isNullOrBlank() -> runCatching {
									context.startActivity(
										AppRouter.browserIntent(context, browserUrl, home.sourceInfo.mangaSource, home.title),
									)
								}
							}
						},
						onSeeAllUpdates = { viewModel.setMode(FeedScreenMode.UPDATES) },
						onSeeAllForYou = { viewModel.setMode(FeedScreenMode.FOR_YOU) },
						onOpenUnreadUpdates = {
							viewModel.setSecondaryFilter(FeedSecondaryFilter.UNREAD)
							viewModel.setMode(FeedScreenMode.UPDATES)
						},
						onOpenLocalFiles = onOpenLocalFiles,
						onOpenBrokenSources = onOpenBrokenSources,
						onPickNext = { handlePickNext(null) },
						onOpenPickNextModes = { showPickNextDialog = true },
						onCustomizeHub = { showFeedDisplaySheet = true },
						onCheckUpdatesNow = viewModel::checkForUpdatesNow,
						onEnableSuggestions = viewModel::enablePersonalizedSuggestions,
						onDismissSuggestions = viewModel::dismissSuggestionsPrompt,
					)
				}
			}

			uiState.mode == FeedScreenMode.UPDATES -> {
				PullToRefreshBox(
					isRefreshing = uiState.isTrackerRunning,
					onRefresh = viewModel::checkForUpdatesNow,
					modifier = Modifier.fillMaxSize(),
				) {
					if (uiState.isUpdatesGridView) {
						FeedGalleryStreamView(
							uiState = uiState,
							gridState = galleryGridState,
							layoutPrefs = layoutPrefs,
							gridColumns = feedGridColumns,
							bottomPadding = baseBottomPadding,
							onStepColumns = { nextCols -> appSettings.feedGridColumnsOverride = nextCols },
							onOpenDetails = onOpenDetails,
							onOpenChapter = onOpenChapter,
							onCheckNow = viewModel::checkForUpdatesNow,
							onResetFilters = {
								viewModel.setQuery("")
								viewModel.setSecondaryFilter(FeedSecondaryFilter.ALL)
							},
						)
					} else {
						FeedUpdatesListView(
							uiState = uiState,
							listState = updatesListState,
							swipeEnabled = layoutPrefs.isSwipeActionsEnabled,
							bottomPadding = actionPillBottomPadding,
							onOpenDetails = onOpenDetails,
							onOpenChapter = onOpenChapter,
							onCheckNow = viewModel::checkForUpdatesNow,
							onMarkAllRead = viewModel::markAllRead,
							onClearReadEntries = viewModel::clearReadFeedEntries,
							onOpenClearAllDialog = { showClearDialog = true },
							onDownload = viewModel::downloadUpdates,
							onResetFilters = {
								viewModel.setQuery("")
								viewModel.setSecondaryFilter(FeedSecondaryFilter.ALL)
							},
							onMarkOrDismiss = { entry ->
								if (entry.logItem.isNew) {
									viewModel.markMangaRead(entry.logItem.manga.id)
								} else {
									viewModel.removeLogEntry(entry.logId)
								}
							},
						)
					}
				}
			}

			uiState.mode == FeedScreenMode.FOR_YOU -> {
				PullToRefreshBox(
					isRefreshing = uiState.isDiscoveryLoading,
					onRefresh = { viewModel.refreshDiscovery(force = true) },
					modifier = Modifier.fillMaxSize(),
				) {
					FeedForYouView(
						uiState = uiState,
						listState = forYouListState,
						layoutPrefs = layoutPrefs,
						gridColumns = feedGridColumns,
						bottomPadding = baseBottomPadding,
						onStepColumns = { nextCols -> appSettings.feedGridColumnsOverride = nextCols },
						onSelectGenre = viewModel::setSelectedGenre,
						onSelectVibe = viewModel::setSelectedVibe,
						onOpenDetails = onOpenDetails,
						onOpenExplore = onOpenExplore,
						onRefresh = { viewModel.refreshDiscovery(force = true) },
						onEnableSuggestions = viewModel::enablePersonalizedSuggestions,
						onDismissSuggestions = viewModel::dismissSuggestionsPrompt,
					)
				}
			}
		}
	}

	if (showFeedDisplaySheet) {
		val isMatchingLibrary = layoutPrefs.feedGridColumnsOverride !in 2..6
		NemuriModalSheet(
			title = "Feed Grid & Display",
			subtitle = if (isMatchingLibrary) {
				"Synced with Library ($libraryCols cols)"
			} else {
				"Feed override: ${layoutPrefs.feedGridColumnsOverride} cols (Library: $libraryCols cols)"
			},
			onDismiss = { showFeedDisplaySheet = false },
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Text(
					text = "GALLERY & FOR YOU GRID DENSITY",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.cyan,
				)

				val optionTileShape = NemuriTheme.shapes.tileShape
				Surface(
					color = if (isMatchingLibrary) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = optionTileShape,
					border = BorderStroke(
						1.dp,
						if (isMatchingLibrary) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.fillMaxWidth()
						.clip(optionTileShape)
						.clickable { appSettings.feedGridColumnsOverride = 0 },
				) {
					Row(
						modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text(
								text = "Match Library ($libraryCols cols)",
								style = MaterialTheme.typography.titleSmall,
								color = if (isMatchingLibrary) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
							)
							Text(
								text = "Automatically follows portrait & landscape Library column count",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
						}
						if (isMatchingLibrary) {
							Icon(
								imageVector = Icons.Default.Check,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(18.dp),
							)
						}
					}
				}

				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					(2..6).forEach { cols ->
						val selected = layoutPrefs.feedGridColumnsOverride == cols
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = optionTileShape,
							border = BorderStroke(
								width = if (selected) 1.5.dp else 1.dp,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(optionTileShape)
								.clickable { appSettings.feedGridColumnsOverride = cols },
						) {
							Box(
								contentAlignment = Alignment.Center,
								modifier = Modifier.padding(vertical = 10.dp),
							) {
								Text(
									text = "$cols col",
									style = MaterialTheme.typography.labelMedium,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									maxLines = 1,
									softWrap = false,
								)
							}
						}
					}
				}

				Text(
					text = "COVER ASPECT RATIO (SHARED WITH LIBRARY)",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.cyan,
				)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					val pillChipShape = NemuriTheme.shapes.pillOrSquare
					CoverAspectRatio.entries.forEach { ratio ->
						val selected = layoutPrefs.coverAspectRatio == ratio
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = pillChipShape,
							border = BorderStroke(
								1.dp,
								if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(pillChipShape)
								.clickable { appSettings.coverAspectRatio = ratio },
						) {
							Box(
								contentAlignment = Alignment.Center,
								modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
							) {
								Text(
									text = ratio.label,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					}
				}

				Text(
					text = "GUTTER DENSITY",
					style = MaterialTheme.typography.labelMedium,
					fontSize = 12.sp,
					fontWeight = FontWeight.SemiBold,
					letterSpacing = 0.8.sp,
					color = MaterialTheme.colorScheme.primary,
				)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					val densityShape = NemuriTheme.shapes.pillOrSquare
					GridGutterDensity.entries.forEach { density ->
						val selected = layoutPrefs.gutterDensity == density
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = densityShape,
							border = BorderStroke(
								1.dp,
								if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(densityShape)
								.clickable { appSettings.gridGutterDensity = density },
						) {
							Box(
								contentAlignment = Alignment.Center,
								modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
							) {
								Text(
									text = density.label,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									maxLines = 1,
								)
							}
						}
					}
				}

				val quickButtonsEnabled = layoutPrefs.quickScrollButtonsMode != QuickScrollButtonsMode.OFF
				var lastEnabledQuickMode by remember {
					mutableStateOf(
						if (quickButtonsEnabled) layoutPrefs.quickScrollButtonsMode else QuickScrollButtonsMode.LONG_LISTS_ONLY,
					)
				}
				if (quickButtonsEnabled) {
					lastEnabledQuickMode = layoutPrefs.quickScrollButtonsMode
				}
				HorizontalDivider(color = NemuriTheme.colors.border)
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.clip(NemuriTheme.shape(10.dp))
						.clickable {
							appSettings.quickScrollButtonsMode = if (quickButtonsEnabled) {
								QuickScrollButtonsMode.OFF
							} else {
								lastEnabledQuickMode
							}
						}
						.padding(vertical = 2.dp),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
						Text(
							text = "Floating ▲ / ▼ Scroll Buttons",
							style = MaterialTheme.typography.bodyMedium,
							fontWeight = FontWeight.Medium,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = "Show quick jump-to-top / bottom capsule on long lists",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
					Switch(
						checked = quickButtonsEnabled,
						onCheckedChange = { enabled ->
							appSettings.quickScrollButtonsMode = if (enabled) {
								lastEnabledQuickMode
							} else {
								QuickScrollButtonsMode.OFF
							}
						},
						colors = SwitchDefaults.colors(
							checkedThumbColor = NemuriTheme.colors.onCyan,
							checkedTrackColor = NemuriTheme.colors.cyan,
						),
					)
				}

				HorizontalDivider(color = NemuriTheme.colors.border)
				Text(
					text = "HUB DASHBOARD SECTIONS",
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = NemuriTheme.colors.textMuted,
				)
				HubSection.entries.forEach { section ->
					val isVisible = section.key !in uiState.hiddenHubSections
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.clip(NemuriTheme.shape(10.dp))
							.clickable {
								NemuriHaptics.tick(context)
								viewModel.toggleHubSection(section.key)
							}
							.padding(vertical = 2.dp),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = section.label,
							style = MaterialTheme.typography.bodyMedium,
							fontWeight = FontWeight.Medium,
							color = NemuriTheme.colors.textPrimary,
							modifier = Modifier.weight(1f),
						)
						Switch(
							checked = isVisible,
							onCheckedChange = {
								NemuriHaptics.tick(context)
								viewModel.toggleHubSection(section.key)
							},
							colors = SwitchDefaults.colors(
								checkedThumbColor = NemuriTheme.colors.onCyan,
								checkedTrackColor = NemuriTheme.colors.cyan,
							),
						)
					}
				}

				if (uiState.enabledSources.isNotEmpty() || uiState.totalCount > 0) {
					HorizontalDivider(color = NemuriTheme.colors.border)
				}

				val sheetTileShape = NemuriTheme.shapes.tileShape
				if (uiState.enabledSources.isNotEmpty()) {
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = sheetTileShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier
							.fillMaxWidth()
							.clip(sheetTileShape)
							.clickable {
								showFeedDisplaySheet = false
								showHomeSourcePicker = true
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							Icon(Icons.Default.PushPin, contentDescription = null, tint = NemuriTheme.colors.cyan, modifier = Modifier.size(18.dp))
							Text(
								text = "Pin Hub Home Source (${uiState.homeSource?.title ?: "Auto"})",
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.textPrimary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
				}

				if (uiState.totalCount > 0 || uiState.readFeedCount > 0) {
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = sheetTileShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.danger.copy(alpha = 0.45f)),
						modifier = Modifier
							.fillMaxWidth()
							.clip(sheetTileShape)
							.clickable {
								showFeedDisplaySheet = false
								showClearDialog = true
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = NemuriTheme.colors.danger, modifier = Modifier.size(18.dp))
							Text(
								text = "Clear All Feed History…",
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.danger,
							)
						}
					}
				}
			}
		}
	}

	if (showHomeSourcePicker) {
		var pickerQuery by remember { mutableStateOf("") }
		val filteredSources = uiState.enabledSources.filter {
			pickerQuery.isBlank() || it.title.contains(pickerQuery.trim(), ignoreCase = true)
		}
		NemuriModalSheet(
			title = "Pin Hub Home Source",
			subtitle = "Choose which source powers Popular & Latest Updates on your Feed Hub",
			onDismiss = { showHomeSourcePicker = false },
		) {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				OutlinedTextField(
					value = pickerQuery,
					onValueChange = { pickerQuery = it },
					placeholder = { Text("Search enabled sources…") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth(),
				)
				LazyColumn(
					modifier = Modifier
						.fillMaxWidth()
						.height(320.dp),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					if (pickerQuery.isBlank()) {
						item(key = "hub_pick_auto") {
							val autoSelected = !uiState.isHomeSourceExplicitlyPinned
							val pickShape = NemuriTheme.shapes.tileShape
							Surface(
								color = if (autoSelected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = pickShape,
								modifier = Modifier
									.fillMaxWidth()
									.border(
										1.dp,
										if (autoSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
										pickShape,
									)
									.clip(pickShape)
									.clickable {
										viewModel.setHomeSource(null)
										showHomeSourcePicker = false
									},
							) {
								Row(
									modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.SpaceBetween,
								) {
									Column(modifier = Modifier.weight(1f)) {
										Text(
											text = "Automatic (Best Available)",
											style = MaterialTheme.typography.titleSmall,
											color = if (autoSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
										Text(
											text = "Follows your top enabled source automatically",
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.textMuted,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
									}
									if (autoSelected) {
										Icon(
											imageVector = Icons.Default.Check,
											contentDescription = null,
											tint = NemuriTheme.colors.cyan,
											modifier = Modifier.size(18.dp),
										)
									}
								}
							}
						}
					}
					items(filteredSources, key = { "hub_pick:${it.sourceName}" }) { opt ->
						val isSelected = uiState.isHomeSourceExplicitlyPinned && opt.sourceName == uiState.homeSource?.sourceName
						val pickShape = NemuriTheme.shapes.tileShape
						Surface(
							color = if (isSelected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = pickShape,
							modifier = Modifier
								.fillMaxWidth()
								.border(
									1.dp,
									if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									pickShape,
								)
								.clip(pickShape)
								.clickable {
									viewModel.setHomeSource(opt.sourceName)
									showHomeSourcePicker = false
								},
						) {
							Row(
								modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = opt.title,
										style = MaterialTheme.typography.titleSmall,
										color = if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									if (!opt.summary.isNullOrBlank()) {
										Text(
											text = opt.summary,
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.textMuted,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
									}
								}
								if (isSelected) {
									Icon(
										imageVector = Icons.Default.Check,
										contentDescription = null,
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(18.dp),
									)
								}
							}
						}
					}
				}
			}
		}
	}

	if (showPickNextDialog) {
		NemuriCenteredDialog(
			title = "Pick Next to Read",
			subtitle = "Choose a mood for an instant recommendation",
			onDismiss = { showPickNextDialog = false },
		) {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				HubPickNextMode.entries.forEach { mode ->
					val tileShape = NemuriTheme.shape(14.dp)
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = tileShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border.copy(alpha = 0.55f)),
						modifier = Modifier
							.fillMaxWidth()
							.clip(tileShape)
							.clickable {
								NemuriHaptics.click(context)
								showPickNextDialog = false
								handlePickNext(mode)
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(12.dp),
						) {
							Icon(
								imageVector = when (mode) {
									HubPickNextMode.QUICK_CATCH_UP -> Icons.Default.Bolt
									HubPickNextMode.BINGE_READY -> Icons.Default.AutoAwesome
									HubPickNextMode.SURPRISE_ME -> Icons.Default.Casino
								},
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(20.dp),
							)
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = mode.label,
									style = MaterialTheme.typography.titleSmall,
									fontWeight = FontWeight.SemiBold,
									color = NemuriTheme.colors.textPrimary,
								)
								Text(
									text = mode.subtitle,
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
						}
					}
				}
			}
		}
	}

	if (showClearDialog) {
		AlertDialog(
			onDismissRequest = { showClearDialog = false },
			containerColor = NemuriTheme.colors.sheet,
			title = { Text("Clear updates feed", color = NemuriTheme.colors.textPrimary) },
			text = {
				Text(
					"Remove feed entries? Clearing read entries keeps unread drops intact, while Clear All empties the entire log.",
					color = NemuriTheme.colors.textSecondary,
				)
			},
			confirmButton = {
				TextButton(
					onClick = {
						NemuriHaptics.heavyClick(context)
						viewModel.clearFeedHistory()
						showClearDialog = false
					},
					colors = ButtonDefaults.textButtonColors(contentColor = NemuriTheme.colors.danger),
				) {
					Text("Clear All")
				}
			},
			dismissButton = {
				Row {
					if (uiState.readFeedCount > 0) {
						TextButton(
							onClick = {
								viewModel.clearReadFeedEntries()
								showClearDialog = false
							},
						) {
							Text("Read Only (${uiState.readFeedCount})", color = NemuriTheme.colors.cyan)
						}
					}
					TextButton(onClick = { showClearDialog = false }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
				}
			},
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedThumbActionPill(
	isTrackerRunning: Boolean,
	unreadCount: Int,
	readFeedCount: Int,
	showClearWhenAllUnread: Boolean,
	onCheckNow: () -> Unit,
	onMarkAllRead: () -> Unit,
	onClearRead: () -> Unit,
	onOpenClearAllDialog: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val hasClearAction = readFeedCount > 0 || showClearWhenAllUnread
	val capsuleShape = NemuriTheme.pillShape()
	Surface(
		color = NemuriTheme.colors.dock.copy(alpha = 0.95f),
		shape = capsuleShape,
		shadowElevation = 10.dp,
		border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
		modifier = modifier.clip(capsuleShape),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(2.dp),
		) {
			// 1. Check / Syncing
			Row(
				modifier = Modifier
					.clip(capsuleShape)
					.clickable(onClick = onCheckNow)
					.padding(horizontal = 10.dp, vertical = 6.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(5.dp),
			) {
				if (isTrackerRunning) {
					CircularProgressIndicator(
						color = NemuriTheme.colors.cyan,
						strokeWidth = 2.dp,
						modifier = Modifier.size(13.dp),
					)
				} else {
					Icon(
						imageVector = Icons.Default.Refresh,
						contentDescription = "Check updates",
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(15.dp),
					)
				}
				Text(
					text = if (isTrackerRunning) "Syncing" else "Check",
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = if (isTrackerRunning) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
					maxLines = 1,
					softWrap = false,
				)
			}

			// 2. ✓✓ Mark All Read (when unreadCount > 0)
			if (unreadCount > 0) {
				Box(
					modifier = Modifier
						.width(1.dp)
						.height(16.dp)
						.background(NemuriTheme.colors.border),
				)
				Row(
					modifier = Modifier
						.clip(capsuleShape)
						.clickable(onClick = onMarkAllRead)
						.padding(horizontal = 9.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					Icon(
						imageVector = Icons.Default.DoneAll,
						contentDescription = "Mark all read",
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(15.dp),
					)
					Text(
						text = "✓✓",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.ExtraBold,
						color = NemuriTheme.colors.cyan,
						maxLines = 1,
						softWrap = false,
					)
				}
			}

			// 3. Clear Read (or Clear dialog fallback)
			if (hasClearAction) {
				Box(
					modifier = Modifier
						.width(1.dp)
						.height(16.dp)
						.background(NemuriTheme.colors.border),
				)
				Row(
					modifier = Modifier
						.clip(capsuleShape)
						.combinedClickable(
							onClick = {
								if (readFeedCount > 0) onClearRead() else onOpenClearAllDialog()
							},
							onLongClick = onOpenClearAllDialog,
						)
						.padding(horizontal = 9.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					Icon(
						imageVector = Icons.Default.DeleteSweep,
						contentDescription = "Clear read feed entries",
						tint = NemuriTheme.colors.textSecondary,
						modifier = Modifier.size(15.dp),
					)
					Text(
						text = if (readFeedCount > 0) "Clear Read" else "Clear",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.SemiBold,
						color = NemuriTheme.colors.textSecondary,
						maxLines = 1,
						softWrap = false,
					)
				}
			}
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedHubView(
	uiState: FeedUiState,
	cornerRadiusDp: Int,
	aspectRatio: Float,
	bottomPadding: Dp,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenChapter: (Manga, Long) -> Unit,
	onResumeReading: (Manga, MangaHistory) -> Unit,
	onOpenSourceBrowse: (String) -> Unit,
	onOpenExplore: () -> Unit,
	onPickHomeSource: () -> Unit,
	onRefreshHomeSource: () -> Unit,
	onSolveChallenge: () -> Unit,
	onSeeAllUpdates: () -> Unit,
	onSeeAllForYou: () -> Unit,
	onOpenUnreadUpdates: () -> Unit,
	onOpenLocalFiles: () -> Unit,
	onOpenBrokenSources: () -> Unit,
	onPickNext: () -> Unit,
	onOpenPickNextModes: () -> Unit,
	onCustomizeHub: () -> Unit,
	onCheckUpdatesNow: () -> Unit,
	onEnableSuggestions: () -> Unit,
	onDismissSuggestions: () -> Unit,
	listState: LazyListState = rememberLazyListState(),
) {
	val context = LocalContext.current
	val showContinue = HubSection.CONTINUE_READING.key !in uiState.hiddenHubSections
	val showUpdates = HubSection.UPDATES.key !in uiState.hiddenHubSections
	val showRecent = HubSection.RECENTLY_ADDED.key !in uiState.hiddenHubSections
	val showHome = HubSection.HOME_SOURCE.key !in uiState.hiddenHubSections
	val showSuggested = HubSection.SUGGESTED_FOR_YOU.key !in uiState.hiddenHubSections
	val allSectionsHidden = !showContinue && !showUpdates && !showRecent && !showHome && !showSuggested
	val hasSourceIssue = !uiState.homeSourceError.isNullOrBlank() ||
		uiState.homeSourceCloudFlare != null ||
		uiState.homeSourceInteractive != null

	val hasAnyContent = !allSectionsHidden && (
		uiState.showSuggestionsOptIn ||
			(showContinue && uiState.continueReading.isNotEmpty()) ||
			(showUpdates && uiState.hubUpdates.isNotEmpty()) ||
			(showHome && uiState.homeSource != null) ||
			(showSuggested && uiState.discoveryPreview.isNotEmpty()) ||
			(showRecent && uiState.recentlyAdded.isNotEmpty())
		)

	val scrollAdapter = rememberNemuriScrollAdapter(listState)

	Box(modifier = Modifier.fillMaxSize()) {
		if (allSectionsHidden) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(bottom = bottomPadding),
				contentAlignment = Alignment.Center,
			) {
				NemuriEmptyState(
					icon = Icons.Default.Dashboard,
					title = "All Hub sections are hidden",
					subtitle = "Re-enable any dashboard section inside Feed display settings.",
					actionLabel = "Customize Hub",
					onAction = onCustomizeHub,
				)
			}
		} else if (!hasAnyContent) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.verticalScroll(rememberScrollState())
					.padding(bottom = bottomPadding),
				contentAlignment = Alignment.Center,
			) {
				NemuriEmptyState(
					icon = Icons.Default.DynamicFeed,
					title = if (uiState.query.isNotBlank()) "No hub matches" else "Your Reading Hub is ready",
					subtitle = if (uiState.query.isNotBlank()) {
						"No history, updates, or source titles match \"${uiState.query}\"."
					} else {
						"Add sources in Explore or save manga to your library to populate Continue Reading, Suggested For You, and Live Source Carousels."
					},
					actionLabel = if (uiState.enabledSources.isEmpty()) "Browse Sources" else "Check Updates Now",
					onAction = if (uiState.enabledSources.isEmpty()) onOpenExplore else onCheckUpdatesNow,
				)
			}
		} else {
			LazyColumn(
				state = listState,
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding),
				verticalArrangement = Arrangement.spacedBy(18.dp),
			) {
				// 0. Quick-Glance Action Strip (actionable 1-tap pills; source health auto-hides when healthy)
				item(key = "hub_quick_glance_strip", contentType = "quick_glance_strip") {
					val pillShape = NemuriTheme.pillShape()
					LazyRow(
						contentPadding = PaddingValues(horizontal = 16.dp),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						item(key = "qg_updates") {
							val hasNew = uiState.unreadCount > 0
							Surface(
								color = if (hasNew) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = pillShape,
								border = BorderStroke(
									1.dp,
									if (hasNew) NemuriTheme.colors.cyan.copy(alpha = 0.55f) else NemuriTheme.colors.border.copy(alpha = 0.5f),
								),
								modifier = Modifier
									.height(34.dp)
									.clip(pillShape)
									.clickable {
										NemuriHaptics.tick(context)
										if (hasNew) onOpenUnreadUpdates() else onCheckUpdatesNow()
									},
							) {
								Row(
									modifier = Modifier.padding(horizontal = 11.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(5.dp),
								) {
									Icon(
										imageVector = if (hasNew) Icons.Default.Bolt else Icons.Default.Refresh,
										contentDescription = null,
										tint = if (hasNew) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = if (hasNew) "${uiState.unreadCount} New" else "Check Updates",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = if (hasNew) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										maxLines = 1,
										softWrap = false,
									)
								}
							}
						}
						if (uiState.offlineCount > 0) {
							item(key = "qg_offline") {
								Surface(
									color = NemuriTheme.colors.surfaceElevated,
									shape = pillShape,
									border = BorderStroke(1.dp, NemuriTheme.colors.healthy.copy(alpha = 0.45f)),
									modifier = Modifier
										.height(34.dp)
										.clip(pillShape)
										.clickable {
											NemuriHaptics.tick(context)
											onOpenLocalFiles()
										},
								) {
									Row(
										modifier = Modifier.padding(horizontal = 11.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(5.dp),
									) {
										Icon(
											imageVector = Icons.Default.CloudDone,
											contentDescription = null,
											tint = NemuriTheme.colors.healthy,
											modifier = Modifier.size(14.dp),
										)
										Text(
											text = "Offline (${uiState.offlineCount})",
											style = MaterialTheme.typography.labelSmall,
											fontWeight = FontWeight.SemiBold,
											color = NemuriTheme.colors.healthy,
											maxLines = 1,
											softWrap = false,
										)
									}
								}
							}
						}
						item(key = "qg_pick_next") {
							Surface(
								color = NemuriTheme.colors.surfaceElevated,
								shape = pillShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.border.copy(alpha = 0.55f)),
								modifier = Modifier
									.height(34.dp)
									.clip(pillShape)
									.combinedClickable(
										onClick = {
											NemuriHaptics.tick(context)
											onPickNext()
										},
										onLongClick = {
											NemuriHaptics.heavyClick(context)
											onOpenPickNextModes()
										},
									),
							) {
								Row(
									modifier = Modifier.padding(horizontal = 11.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(5.dp),
								) {
									Icon(
										imageVector = Icons.Default.Casino,
										contentDescription = "Pick next series (hold for modes)",
										tint = NemuriTheme.colors.textPrimary,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = "Pick Next",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										softWrap = false,
									)
								}
							}
						}
						if (hasSourceIssue) {
							item(key = "qg_source_health") {
								val canSolve = uiState.homeSourceCloudFlare != null ||
									uiState.homeSourceInteractive != null ||
									!uiState.homeSourceBrowserUrl.isNullOrBlank()
								Surface(
									color = NemuriTheme.colors.amber.copy(alpha = 0.14f),
									shape = pillShape,
									border = BorderStroke(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.55f)),
									modifier = Modifier
										.height(34.dp)
										.clip(pillShape)
										.clickable {
											NemuriHaptics.tick(context)
											if (canSolve) onSolveChallenge() else onOpenBrokenSources()
										},
								) {
									Row(
										modifier = Modifier.padding(horizontal = 11.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(5.dp),
									) {
										Icon(
											imageVector = Icons.Default.WarningAmber,
											contentDescription = "Source needs attention",
											tint = NemuriTheme.colors.amber,
											modifier = Modifier.size(14.dp),
										)
										Text(
											text = if (canSolve) "Fix Source" else "Source Alert",
											style = MaterialTheme.typography.labelSmall,
											fontWeight = FontWeight.SemiBold,
											color = NemuriTheme.colors.amber,
											maxLines = 1,
											softWrap = false,
										)
									}
								}
							}
						}
					}
				}

				// 1. Continue Reading Hero Resume Row (Personal)
				if (showContinue && uiState.continueReading.isNotEmpty()) {
					item(key = "hub_continue_header", contentType = "section_header") {
						HubSectionHeader(
							title = "CONTINUE READING",
							subtitle = "Tap card to resume • Tap cover for details",
						)
					}
					item(key = "hub_continue_row", contentType = "continue_row") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(12.dp),
						) {
							items(uiState.continueReading, key = { "cont:${it.manga.id}" }) { item ->
								val shareKey = "feed-cont-${item.manga.id}"
								ContinueReadingCard(
									item = item,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
									sharedCoverKey = shareKey,
									onResume = {
										MangaTransferCache.put(item.manga)
										onResumeReading(item.manga, item.history)
									},
									onOpenDetails = {
										MangaTransferCache.put(item.manga)
										onOpenDetails(item.manga, shareKey)
									},
								)
							}
						}
					}
				}

				// 2. Compact Updates Horizontal Cover Carousel (Personal — inline refresh + "See all →")
				if (showUpdates && uiState.hubUpdates.isNotEmpty()) {
					item(key = "hub_updates_header", contentType = "section_header") {
						HubSectionHeader(
							title = if (uiState.unreadCount > 0) "UPDATES (${uiState.unreadCount} NEW)" else "RECENT UPDATES",
							onRefreshClick = onCheckUpdatesNow,
							isRefreshing = uiState.isTrackerRunning,
							actionLabel = "See all →",
							onAction = onSeeAllUpdates,
						)
					}
					item(key = "hub_updates_row", contentType = "poster_row") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							items(uiState.hubUpdates, key = { "hub_upd:${it.logId}" }) { entry ->
								val shareKey = "feed-hub-${entry.logId}"
								HubUpdatePosterCard(
									entry = entry,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
									sharedCoverKey = shareKey,
									onOpenDetails = {
										MangaTransferCache.put(entry.logItem.manga)
										onOpenDetails(entry.logItem.manga, shareKey)
									},
									onOpenLatestChapter = {
										val chId = entry.firstChapterId
										MangaTransferCache.put(entry.logItem.manga)
										if (chId != null) onOpenChapter(entry.logItem.manga, chId)
										else onOpenDetails(entry.logItem.manga, shareKey)
									},
								)
							}
						}
					}
				}

				// 3. Recently Added Library Row (Personal — grouped above discovery)
				if (showRecent && uiState.recentlyAdded.isNotEmpty()) {
					item(key = "hub_recent_header", contentType = "section_header") {
						HubSectionHeader(
							title = "RECENTLY ADDED",
							subtitle = "Latest titles saved to your library",
						)
					}
					item(key = "hub_recent_row", contentType = "poster_row") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							items(uiState.recentlyAdded, key = { "rec:${it.id}" }) { manga ->
								val shareKey = "feed-rec-${manga.id}"
								HubDiscoveryPosterCard(
									manga = manga,
									subtitle = null,
									inLibrary = false,
									persistShelfThumb = true,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
									sharedCoverKey = shareKey,
									onClick = {
										MangaTransferCache.put(manga)
										onOpenDetails(manga, shareKey)
									},
								)
							}
						}
					}
				}

				// 4. Pinned Home Source (Popular & Latest Updates) Carousels with inline Source Dropdown + Refresh
				if (showHome && uiState.homeSource != null) {
					val home = uiState.homeSource
					val canSwitchHome = uiState.enabledSources.size > 1
					if (uiState.isHomeSourceLoading && uiState.homeCarousels.isEmpty()) {
						item(key = "hub_home_loading_hdr") {
							HubSectionHeader(
								title = "POPULAR ON ${home.title.uppercase()}",
								showTitleDropdownArrow = canSwitchHome,
								onTitleClick = if (canSwitchHome) onPickHomeSource else null,
								onRefreshClick = onRefreshHomeSource,
								isRefreshing = true,
								actionLabel = "Browse →",
								onAction = { onOpenSourceBrowse(home.sourceName) },
							)
						}
						item(key = "hub_home_loading") {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(vertical = 12.dp),
								horizontalArrangement = Arrangement.Center,
								verticalAlignment = Alignment.CenterVertically,
							) {
								CircularProgressIndicator(
									color = NemuriTheme.colors.cyan,
									strokeWidth = 2.dp,
									modifier = Modifier.size(16.dp),
								)
								Spacer(modifier = Modifier.width(8.dp))
								Text(
									text = "Loading ${home.title} feeds…",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
						}
					} else if (!uiState.homeSourceError.isNullOrBlank() && uiState.homeCarousels.isEmpty()) {
						item(key = "hub_home_error_hdr") {
							HubSectionHeader(
								title = "POPULAR ON ${home.title.uppercase()}",
								showTitleDropdownArrow = canSwitchHome,
								onTitleClick = if (canSwitchHome) onPickHomeSource else null,
								onRefreshClick = onRefreshHomeSource,
								isRefreshing = uiState.isHomeSourceLoading,
							)
						}
						item(key = "hub_home_error") {
							val errCardShape = NemuriTheme.shape(14.dp)
							Surface(
								color = NemuriTheme.colors.card,
								shape = errCardShape,
								modifier = Modifier
									.padding(horizontal = 16.dp)
									.fillMaxWidth()
									.border(1.dp, NemuriTheme.colors.border, errCardShape),
							) {
								Column(
									modifier = Modifier.padding(12.dp),
									verticalArrangement = Arrangement.spacedBy(8.dp),
								) {
									Text(
										text = uiState.homeSourceError,
										style = MaterialTheme.typography.bodySmall,
										color = NemuriTheme.colors.textMuted,
									)
									Row(
										horizontalArrangement = Arrangement.spacedBy(8.dp),
										verticalAlignment = Alignment.CenterVertically,
									) {
										val hasChallenge = uiState.homeSourceCloudFlare != null ||
											uiState.homeSourceInteractive != null ||
											!uiState.homeSourceBrowserUrl.isNullOrBlank() ||
											!home.homeUrl.isNullOrBlank()
										val smallActionShape = NemuriTheme.shape(8.dp)
										if (hasChallenge) {
											Surface(
												color = NemuriTheme.colors.tealContainer,
												shape = smallActionShape,
												modifier = Modifier
													.clip(smallActionShape)
													.clickable(onClick = onSolveChallenge),
											) {
												Text(
													text = "Solve in WebView",
													style = MaterialTheme.typography.labelMedium,
													color = NemuriTheme.colors.cyan,
													modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
												)
											}
										}
										Text(
											text = "Retry",
											style = MaterialTheme.typography.labelMedium,
											color = NemuriTheme.colors.cyan,
											modifier = Modifier
												.clip(smallActionShape)
												.clickable(onClick = onRefreshHomeSource)
												.padding(horizontal = 8.dp, vertical = 5.dp),
										)
										if (uiState.enabledSources.size > 1) {
											Text(
												text = "Switch Source",
												style = MaterialTheme.typography.labelMedium,
												color = NemuriTheme.colors.textSecondary,
												modifier = Modifier
													.clip(smallActionShape)
													.clickable(onClick = onPickHomeSource)
													.padding(horizontal = 8.dp, vertical = 5.dp),
											)
										}
									}
								}
							}
						}
					} else {
						uiState.homeCarousels.forEachIndexed { index, carousel ->
							item(key = "hub_carousel_hdr_${carousel.id}") {
								val isPrimaryHomeHeader = index == 0
								HubSectionHeader(
									title = carousel.title.uppercase(),
									showTitleDropdownArrow = isPrimaryHomeHeader && canSwitchHome,
									onTitleClick = if (isPrimaryHomeHeader && canSwitchHome) onPickHomeSource else null,
									onRefreshClick = if (isPrimaryHomeHeader) onRefreshHomeSource else null,
									isRefreshing = isPrimaryHomeHeader && uiState.isHomeSourceLoading,
									actionLabel = "Browse →",
									onAction = { onOpenSourceBrowse(home.sourceName) },
								)
							}
							item(key = "hub_carousel_row_${carousel.id}") {
								LazyRow(
									contentPadding = PaddingValues(horizontal = 16.dp),
									horizontalArrangement = Arrangement.spacedBy(10.dp),
								) {
									items(carousel.items, key = { "${carousel.id}:${it.id}" }) { manga ->
										val inLib = manga.id in uiState.libraryMangaIds || manga.url in uiState.libraryMangaUrls
										val coverKey = "hub-${carousel.id}-${manga.id}"
										HubDiscoveryPosterCard(
											manga = manga,
											subtitle = null,
											inLibrary = inLib,
											cornerRadiusDp = cornerRadiusDp,
											aspectRatio = aspectRatio,
											sharedCoverKey = coverKey,
											onClick = {
												MangaTransferCache.put(manga)
												onOpenDetails(manga, coverKey)
											},
										)
									}
								}
							}
						}
					}
				}

				// 5. Cold Discovery: Suggestions Opt-In Card + "SUGGESTED FOR YOU" Carousel
				if (showSuggested && uiState.showSuggestionsOptIn) {
					item(key = "hub_suggestions_optin", contentType = "hub_suggestions_opt_in") {
						NemuriSuggestionsOptInCard(
							onEnable = onEnableSuggestions,
							onDismiss = onDismissSuggestions,
							modifier = Modifier.padding(horizontal = 16.dp),
						)
					}
				}
				if (showSuggested && (uiState.discoveryPreview.isNotEmpty() || (uiState.isDiscoveryLoading && uiState.enabledSources.isNotEmpty()))) {
					item(key = "hub_foryou_header", contentType = "hub_section_header") {
						HubSectionHeader(
							title = "SUGGESTED FOR YOU",
							subtitle = if (uiState.discoveryGenres.isNotEmpty()) {
								"Matched to ${uiState.discoveryGenres.take(3).joinToString(", ")}"
							} else {
								"Personalized picks across your enabled sources"
							},
							actionLabel = "See all →",
							onAction = onSeeAllForYou,
						)
					}
					if (uiState.discoveryPreview.isNotEmpty()) {
						item(key = "hub_foryou_row", contentType = "hub_discovery_row") {
							LazyRow(
								contentPadding = PaddingValues(horizontal = 16.dp),
								horizontalArrangement = Arrangement.spacedBy(10.dp),
							) {
								items(uiState.discoveryPreview, key = { "fy_prev:${it.manga.id}" }) { rec ->
									val shareKey = "feed-fy-prev-${rec.manga.id}"
									HubDiscoveryPosterCard(
										manga = rec.manga,
										subtitle = rec.reasonLabel,
										inLibrary = rec.inLibrary,
										cornerRadiusDp = cornerRadiusDp,
										aspectRatio = aspectRatio,
										sharedCoverKey = shareKey,
										onClick = {
											MangaTransferCache.put(rec.manga)
											onOpenDetails(rec.manga, shareKey)
										},
									)
								}
							}
						}
					} else {
						item(key = "hub_foryou_loading", contentType = "hub_discovery_loading") {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 16.dp, vertical = 6.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								CircularProgressIndicator(
									color = NemuriTheme.colors.cyan,
									strokeWidth = 2.dp,
									modifier = Modifier.size(14.dp),
								)
								Text(
									text = "Curating personalized suggestions…",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
						}
					}
				}
			}
		}

		NemuriListNavigationOverlay(
			adapter = scrollAdapter,
			hasBottomDock = true,
		)
	}
}

@Composable
private fun FeedUpdatesListView(
	uiState: FeedUiState,
	swipeEnabled: Boolean,
	bottomPadding: Dp,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenChapter: (Manga, Long) -> Unit,
	onCheckNow: () -> Unit,
	onMarkAllRead: () -> Unit,
	onClearReadEntries: () -> Unit,
	onOpenClearAllDialog: () -> Unit,
	onDownload: (FeedEntryItem) -> Unit,
	onMarkOrDismiss: (FeedEntryItem) -> Unit,
	onResetFilters: () -> Unit = {},
	listState: LazyListState = rememberLazyListState(),
) {
	val scrollAdapter = rememberNemuriScrollAdapter(listState)
	val updatesDateLabels = remember(uiState.groups) {
		buildList {
			uiState.groups.forEach { (dateLabel, entries) ->
				val shortDate = dateLabel.substringBefore(',')
				add(shortDate)
				repeat(entries.size) { add(shortDate) }
			}
		}
	}

	Box(modifier = Modifier.fillMaxSize()) {
		if (uiState.totalCount == 0) {
			val msg = when {
				uiState.query.isNotBlank() -> "No updates match \"${uiState.query}\"."
				uiState.secondaryFilter == FeedSecondaryFilter.UNREAD -> "You're caught up on all unread chapter drops."
				uiState.secondaryFilter != FeedSecondaryFilter.ALL -> "No feed entries match the ${uiState.secondaryFilter.label} filter."
				else -> "New chapters detected for tracked library titles appear here."
			}
			val isFeedFiltered = uiState.query.isNotBlank() || uiState.secondaryFilter != FeedSecondaryFilter.ALL
			Box(
				modifier = Modifier
					.fillMaxSize()
					.verticalScroll(rememberScrollState())
					.padding(bottom = bottomPadding),
				contentAlignment = Alignment.Center,
			) {
				NemuriEmptyState(
					icon = Icons.Default.DynamicFeed,
					title = "No updates found",
					subtitle = msg,
					actionLabel = when {
						isFeedFiltered -> "Reset Filter"
						!uiState.isTrackerRunning -> "Check Now"
						else -> null
					},
					onAction = when {
						isFeedFiltered -> onResetFilters
						!uiState.isTrackerRunning -> onCheckNow
						else -> null
					},
				)
			}
		} else {
			LazyColumn(
				state = listState,
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				uiState.groups.forEach { (dateLabel, entries) ->
					item(key = "feed_header_$dateLabel") {
						Text(
							text = "$dateLabel (${entries.size})",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.cyan,
							modifier = Modifier
								.padding(top = 6.dp, bottom = 2.dp)
								.yorhaTacticalBrackets()
								.padding(horizontal = 4.dp, vertical = 2.dp),
						)
					}

					items(entries, key = { it.logId }, contentType = { "feed_entry_row" }) { entry ->
						val shareKey = "feed-upd-${entry.logId}"
						Box(modifier = Modifier.animateItem()) {
							if (swipeEnabled) {
								SnappingSwipeRow(
									rightLabel = if (entry.logItem.isNew) "Mark Read" else "Dismiss",
									rightIcon = Icons.Default.MarkEmailRead,
									onSwipeRight = { onMarkOrDismiss(entry) },
									leftLabel = "Download",
									onSwipeLeft = { onDownload(entry) },
								) {
									FeedEntryCard(
										entry = entry,
										sharedCoverKey = shareKey,
										onOpenDetails = {
											MangaTransferCache.put(entry.logItem.manga)
											onOpenDetails(entry.logItem.manga, shareKey)
										},
										onOpenLatestChapter = {
											val chId = entry.firstChapterId
											MangaTransferCache.put(entry.logItem.manga)
											if (chId != null) onOpenChapter(entry.logItem.manga, chId)
											else onOpenDetails(entry.logItem.manga, shareKey)
										},
										onDownload = { onDownload(entry) },
										onMarkRead = { onMarkOrDismiss(entry) },
									)
								}
							} else {
								FeedEntryCard(
									entry = entry,
									sharedCoverKey = shareKey,
									onOpenDetails = {
										MangaTransferCache.put(entry.logItem.manga)
										onOpenDetails(entry.logItem.manga, shareKey)
									},
									onOpenLatestChapter = {
										val chId = entry.firstChapterId
										MangaTransferCache.put(entry.logItem.manga)
										if (chId != null) onOpenChapter(entry.logItem.manga, chId)
										else onOpenDetails(entry.logItem.manga, shareKey)
									},
									onDownload = { onDownload(entry) },
									onMarkRead = { onMarkOrDismiss(entry) },
								)
							}
						}
					}
				}
			}
		}

		NemuriListNavigationOverlay(
			adapter = scrollAdapter,
			hasBottomDock = true,
			labelForIndex = { idx -> updatesDateLabels.getOrNull(idx) },
			bottomCenterAccessory = {
				FeedThumbActionPill(
					isTrackerRunning = uiState.isTrackerRunning,
					unreadCount = uiState.unreadCount,
					readFeedCount = uiState.readFeedCount,
					showClearWhenAllUnread = uiState.totalCount > 0,
					onCheckNow = onCheckNow,
					onMarkAllRead = onMarkAllRead,
					onClearRead = onClearReadEntries,
					onOpenClearAllDialog = onOpenClearAllDialog,
				)
			},
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedGalleryStreamView(
	uiState: FeedUiState,
	layoutPrefs: LayoutStudioPrefs,
	gridColumns: Int,
	bottomPadding: Dp,
	onStepColumns: (Int) -> Unit,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenChapter: (Manga, Long) -> Unit,
	onCheckNow: () -> Unit,
	onResetFilters: () -> Unit = {},
	gridState: LazyGridState = rememberLazyGridState(),
) {
	if (uiState.galleryEntries.isEmpty()) {
		val isGalleryFiltered = uiState.query.isNotBlank() || uiState.secondaryFilter != FeedSecondaryFilter.ALL
		val emptyMessage = when {
			uiState.query.isNotBlank() -> "No updates match \"${uiState.query}\"."
			uiState.secondaryFilter != FeedSecondaryFilter.ALL -> "No feed entries match the ${uiState.secondaryFilter.label} filter."
			else -> "Visual cover cards for new chapter releases appear here automatically."
		}
		Box(
			modifier = Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState()),
			contentAlignment = Alignment.Center,
		) {
			NemuriEmptyState(
				icon = Icons.Default.DynamicFeed,
				title = "No chapter drops in Gallery",
				subtitle = emptyMessage,
				actionLabel = when {
					isGalleryFiltered -> "Reset Filter"
					!uiState.isTrackerRunning -> "Check Now"
					else -> null
				},
				onAction = when {
					isGalleryFiltered -> onResetFilters
					!uiState.isTrackerRunning -> onCheckNow
					else -> null
				},
			)
		}
		return
	}

	val safeCorner = if (NemuriTheme.isSharpTacticalGeometry) 0 else layoutPrefs.cardCornerRadiusDp.coerceIn(0, 24)
	val aspectRatio = layoutPrefs.coverAspectRatio.ratio
	val outerPad = layoutPrefs.gutterDensity.outerPaddingDp.dp
	val gridGap = layoutPrefs.gutterDensity.spacingDp.dp
	val cardShape = NemuriTheme.shape(safeCorner.dp)
	val badgeInset = cornerSafeBadgeInset(safeCorner)
	val hInset = cornerSafeHorizontalPadding(safeCorner)
	val bInset = cornerSafeBottomPadding(safeCorner)
	val gridAdapter = rememberNemuriScrollAdapter(gridState)

	Box(modifier = Modifier.fillMaxSize()) {
		LazyVerticalGrid(
			state = gridState,
			columns = GridCells.Fixed(gridColumns),
			modifier = Modifier
				.fillMaxSize()
				.pinchToStepColumns(
					currentColumns = gridColumns,
					minColumns = 2,
					maxColumns = 6,
					onStepColumns = onStepColumns,
				),
			contentPadding = PaddingValues(start = outerPad, end = outerPad, top = 8.dp, bottom = bottomPadding),
			horizontalArrangement = Arrangement.spacedBy(gridGap),
			verticalArrangement = Arrangement.spacedBy(gridGap),
		) {
			items(uiState.galleryEntries, key = { "gal:${it.logId}" }, contentType = { "gallery_card" }) { entry ->
				val manga = entry.logItem.manga
				val isNew = entry.logItem.isNew
				val shareKey = "feed-gal-${entry.logId}"

				Box(
					modifier = Modifier
						.fillMaxWidth()
						.aspectRatio(aspectRatio)
						.clip(cardShape)
						.border(
							1.dp,
							if (isNew) NemuriTheme.colors.cyan.copy(alpha = 0.55f) else NemuriTheme.colors.border,
							cardShape,
						)
						.combinedClickable(
							onClick = {
								val chId = entry.firstChapterId
								MangaTransferCache.put(manga)
								if (chId != null) onOpenChapter(manga, chId)
								else onOpenDetails(manga, shareKey)
							},
							onLongClick = {
								MangaTransferCache.put(manga)
								onOpenDetails(manga, shareKey)
							},
						),
				) {
					MangaCoverImage(
						manga = manga,
						coverUrl = manga.coverUrl,
						modifier = Modifier
							.fillMaxSize()
							.nemuriSharedCover(shareKey, safeCorner.dp),
					)

					// Top-left unread dot + +N new chapters badge
					Row(
						modifier = Modifier
							.align(Alignment.TopStart)
							.padding(badgeInset),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp),
					) {
						val dotShape = NemuriTheme.shapes.pillOrSquare
						if (isNew) {
							Box(
								modifier = Modifier
									.size(8.dp)
									.background(NemuriTheme.colors.cyan, dotShape)
									.border(1.dp, NemuriTheme.colors.dock, dotShape),
							)
						}
						if (entry.newChaptersCount > 0) {
							Surface(
								color = if (isNew) NemuriTheme.colors.cyan else NemuriTheme.colors.dock.copy(alpha = 0.88f),
								shape = NemuriTheme.shape(6.dp),
							) {
								NonWrappingBadgeText(
									text = "+${entry.newChaptersCount}",
									color = if (isNew) NemuriTheme.colors.onCyan else NemuriTheme.colors.textPrimary,
									fontSizeSp = 9.5f,
									modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
								)
							}
						}
					}

					// Bottom chapter + title scrim
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.align(Alignment.BottomCenter)
							.background(
								Brush.verticalGradient(
									colors = listOf(
										Color.Transparent,
										Color.Black.copy(alpha = 0.76f),
										Color.Black.copy(alpha = 0.94f),
									),
								),
							)
							.padding(
								start = hInset,
								end = hInset,
								top = 20.dp,
								bottom = bInset,
							),
						verticalArrangement = Arrangement.spacedBy(1.dp),
					) {
						Text(
							text = entry.shortChapterLabel,
							style = MaterialTheme.typography.labelSmall,
							fontSize = 10.sp,
							fontWeight = FontWeight.Bold,
							color = NemuriTheme.colors.cyan,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = manga.title,
							style = MaterialTheme.typography.labelMedium,
							fontSize = 11.5.sp,
							fontWeight = FontWeight.SemiBold,
							color = Color.White,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}
			}
		}

		NemuriListNavigationOverlay(
			adapter = gridAdapter,
			hasBottomDock = true,
			labelForIndex = { idx -> uiState.galleryEntries.getOrNull(idx)?.dateGroup?.substringBefore(',') },
		)
	}
}

@Composable
private fun FeedForYouView(
	uiState: FeedUiState,
	layoutPrefs: LayoutStudioPrefs,
	gridColumns: Int,
	bottomPadding: Dp,
	onStepColumns: (Int) -> Unit,
	onSelectGenre: (String?) -> Unit,
	onSelectVibe: (DiscoveryVibe?) -> Unit,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenExplore: () -> Unit,
	onRefresh: () -> Unit,
	onEnableSuggestions: () -> Unit,
	onDismissSuggestions: () -> Unit,
	listState: LazyListState = rememberLazyListState(),
) {
	if (uiState.enabledSources.isEmpty()) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState())
				.padding(bottom = bottomPadding),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			if (uiState.showSuggestionsOptIn) {
				NemuriSuggestionsOptInCard(
					onEnable = onEnableSuggestions,
					onDismiss = onDismissSuggestions,
					modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
				)
			}
			NemuriEmptyState(
				icon = Icons.Default.Explore,
				title = "Enable a source to unlock For You",
				subtitle = "Install or enable at least one manga or novel source in Explore to generate personalized recommendations.",
				actionLabel = "Open Explore",
				onAction = onOpenExplore,
			)
		}
		return
	}

	if (uiState.isDiscoveryLoading && uiState.discoverySections.isEmpty() && uiState.discoveryGridItems.isEmpty() && !uiState.showSuggestionsOptIn) {
		NemuriLoadingState(message = "Curating personalized picks across your sources…")
		return
	}

	val hasContent = uiState.discoverySections.isNotEmpty() || uiState.discoveryGridItems.isNotEmpty()
	val cornerRadiusDp = layoutPrefs.cardCornerRadiusDp
	val aspectRatio = layoutPrefs.coverAspectRatio.ratio
	val outerPad = layoutPrefs.gutterDensity.outerPaddingDp.dp
	val gridGap = layoutPrefs.gutterDensity.spacingDp.dp
	val useComfortableGridCard = layoutPrefs.cardStyle == MangaCardStyle.COMFORTABLE

	val gridRows = remember(uiState.discoveryGridItems, gridColumns) {
		uiState.discoveryGridItems.chunked(gridColumns.coerceIn(2, 6))
	}

	val scrollAdapter = rememberNemuriScrollAdapter(listState)
	val forYouCalloutLabels = remember(uiState.showSuggestionsOptIn, uiState.discoveryGenres, uiState.discoverySections, gridRows) {
		buildList {
			if (uiState.showSuggestionsOptIn) {
				add("Suggestions")
			}
			if (uiState.discoveryGenres.isNotEmpty()) {
				add("Taste")
			}
			uiState.discoverySections.forEach { sec ->
				val short = sec.title.take(16)
				add(short)
				add(short)
			}
			if (gridRows.isNotEmpty()) {
				add("Discover")
				repeat(gridRows.size) { rowIdx ->
					val firstTitle = gridRows[rowIdx].firstOrNull()?.manga?.title?.trim().orEmpty()
					val initial = firstTitle.firstOrNull { !it.isWhitespace() }?.uppercaseChar()
					add(if (initial != null && initial.isLetter()) "Discover • $initial" else "Discover")
				}
			}
		}
	}

	Box(modifier = Modifier.fillMaxSize()) {
		LazyColumn(
			state = listState,
			modifier = Modifier
				.fillMaxSize()
				.pinchToStepColumns(
					currentColumns = gridColumns,
					minColumns = 2,
					maxColumns = 6,
					onStepColumns = onStepColumns,
				),
			contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
		) {
			if (uiState.showSuggestionsOptIn) {
				item(key = "fy_suggestions_optin") {
					NemuriSuggestionsOptInCard(
						onEnable = onEnableSuggestions,
						onDismiss = onDismissSuggestions,
						modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
					)
				}
			}
			// Interactive RESONANCE VIBE Mood Chips (semantic tone/trope reranking)
			item(key = "fy_vibe_chips", contentType = "vibe_chips") {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.horizontalScroll(rememberScrollState())
						.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(
						text = "VIBE:",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.textMuted,
					)
					if (uiState.isScoringVibe) {
						CircularProgressIndicator(
							color = NemuriTheme.colors.cyan,
							strokeWidth = 1.8.dp,
							modifier = Modifier.size(12.dp),
						)
					}
					TasteGenreFilterChip(
						label = "Any",
						selected = uiState.selectedVibe == null,
						onClick = { onSelectVibe(null) },
					)
					DiscoveryVibe.entries.forEach { vibe ->
						TasteGenreFilterChip(
							label = vibe.label,
							selected = uiState.selectedVibe == vibe,
							onClick = { onSelectVibe(vibe) },
						)
					}
				}
			}
			// Interactive TASTE PROFILE Genre Filter Row
			if (uiState.discoveryGenres.isNotEmpty()) {
				item(key = "fy_profile_banner") {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState())
							.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = "TASTE PROFILE:",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.Bold,
							color = NemuriTheme.colors.textMuted,
						)

						val isAllSelected = uiState.selectedGenre == null
						TasteGenreFilterChip(
							label = "All",
							selected = isAllSelected,
							onClick = { onSelectGenre(null) },
						)

						uiState.discoveryGenres.forEach { genre ->
							val selected = uiState.selectedGenre.equals(genre, ignoreCase = true)
							TasteGenreFilterChip(
								label = genre,
								selected = selected,
								onClick = { onSelectGenre(genre) },
							)
						}

						val refreshShape = NemuriTheme.shapes.pillOrSquare
						Surface(
							color = NemuriTheme.colors.surfaceElevated,
							shape = refreshShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
							modifier = Modifier
								.clip(refreshShape)
								.clickable(enabled = !uiState.isDiscoveryLoading, onClick = onRefresh),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Icon(
									imageVector = Icons.Default.Refresh,
									contentDescription = "Refresh recommendations",
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(13.dp),
								)
								Text(
									text = "Refresh",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.cyan,
									maxLines = 1,
									softWrap = false,
								)
							}
						}
					}
				}
			}

			if (!hasContent) {
				item(key = "fy_empty_filtered") {
					NemuriEmptyState(
						icon = Icons.Default.AutoAwesome,
						title = if (uiState.selectedGenre != null) {
							"No picks for \"${uiState.selectedGenre}\""
						} else if (uiState.query.isNotBlank()) {
							"No matching recommendations"
						} else {
							"Couldn't reach recommendation sources"
						},
						subtitle = if (uiState.selectedGenre != null) {
							"Tap All in your Taste Profile to view all curated picks."
						} else if (uiState.query.isNotBlank()) {
							"Try clearing your search or filter chip."
						} else {
							"Pull down or tap Refresh to query your enabled catalogs."
						},
						actionLabel = if (uiState.selectedGenre != null) "Show All Genres" else "Refresh Picks",
						onAction = if (uiState.selectedGenre != null) ({ onSelectGenre(null) }) else onRefresh,
					)
				}
			} else {
				// Personalized Carousels ("Top Picks For Your Taste", "Because You Read <Series>", etc.)
				uiState.discoverySections.forEach { section ->
					item(key = "fy_sec_hdr_${section.id}") {
						Box(modifier = Modifier.padding(bottom = 8.dp)) {
							HubSectionHeader(
								title = section.title.uppercase(),
								subtitle = section.subtitle,
							)
						}
					}
					item(key = "fy_sec_row_${section.id}") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
							modifier = Modifier.padding(bottom = 18.dp),
						) {
							items(section.items, key = { "${section.id}:${it.manga.id}" }) { rec ->
								val shareKey = "fy-${section.id}-${rec.manga.id}"
								HubDiscoveryPosterCard(
									manga = rec.manga,
									subtitle = "${rec.sourceTitle} • ${rec.reasonLabel}",
									inLibrary = rec.inLibrary,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
									sharedCoverKey = shareKey,
									onClick = {
										MangaTransferCache.put(rec.manga)
										onOpenDetails(rec.manga, shareKey)
									},
								)
							}
						}
					}
				}

				// Full Multi-Column Vertical Discovery Grid (24-48 deduplicated picks, zero empty space)
				if (gridRows.isNotEmpty()) {
					item(key = "fy_discover_grid_hdr") {
						Box(modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)) {
							HubSectionHeader(
								title = if (uiState.selectedGenre != null) {
									"DISCOVER IN ${uiState.selectedGenre.uppercase()}"
								} else {
									"DISCOVER MORE FOR YOU"
								},
								subtitle = "${uiState.discoveryGridItems.size} fresh picks across sources • $gridColumns cols (pinch to resize)",
							)
						}
					}

					itemsIndexed(
						items = gridRows,
						key = { rowIdx, row -> "fy_grid_row_${rowIdx}_${row.first().manga.id}" },
					) { _, row ->
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(start = outerPad, end = outerPad, bottom = gridGap),
							horizontalArrangement = Arrangement.spacedBy(gridGap),
						) {
							row.forEach { rec ->
								val shareKey = "fy-grid-${rec.manga.id}"
								Box(modifier = Modifier.weight(1f)) {
									if (useComfortableGridCard) {
										MangaComfortableGridCard(
											manga = rec.manga,
											inLibraryBadge = rec.inLibrary,
											sourceBadge = rec.sourceTitle.take(6).uppercase(),
											aspectRatio = aspectRatio,
											cornerRadiusDp = cornerRadiusDp,
											showSourceBadge = true,
											sharedCoverKey = shareKey,
											onClick = {
												MangaTransferCache.put(rec.manga)
												onOpenDetails(rec.manga, shareKey)
											},
										)
									} else {
										MangaCompactGridCard(
											manga = rec.manga,
											inLibraryBadge = rec.inLibrary,
											sourceBadge = rec.sourceTitle.take(6).uppercase(),
											aspectRatio = aspectRatio,
											cornerRadiusDp = cornerRadiusDp,
											showSourceBadge = true,
											sharedCoverKey = shareKey,
											onClick = {
												MangaTransferCache.put(rec.manga)
												onOpenDetails(rec.manga, shareKey)
											},
										)
									}
								}
							}
							repeat((gridColumns - row.size).coerceAtLeast(0)) {
								Spacer(modifier = Modifier.weight(1f))
							}
						}
					}
				}
			}
		}

		NemuriListNavigationOverlay(
			adapter = scrollAdapter,
			hasBottomDock = true,
			labelForIndex = { idx -> forYouCalloutLabels.getOrNull(idx) },
		)
	}
}

@Composable
private fun TasteGenreFilterChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val chipShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.tealContainer,
		shape = chipShape,
		border = BorderStroke(
			1.dp,
			if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.cyan.copy(alpha = 0.42f),
		),
		modifier = Modifier
			.clip(chipShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			if (selected) {
				Icon(
					imageVector = Icons.Default.Check,
					contentDescription = null,
					tint = NemuriTheme.colors.onCyan,
					modifier = Modifier.size(12.dp),
				)
			}
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
				color = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.cyan,
				maxLines = 1,
				softWrap = false,
			)
		}
	}
}

@Composable
private fun HubSectionHeader(
	title: String,
	subtitle: String? = null,
	showTitleDropdownArrow: Boolean = false,
	onTitleClick: (() -> Unit)? = null,
	onRefreshClick: (() -> Unit)? = null,
	isRefreshing: Boolean = false,
	actionLabel: String? = null,
	onAction: (() -> Unit)? = null,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.SpaceBetween,
	) {
		Column(modifier = Modifier.weight(1f)) {
			Row(
				modifier = Modifier
					.then(
						if (onTitleClick != null) {
							Modifier
								.clip(NemuriTheme.shape(6.dp))
								.clickable(onClick = onTitleClick)
						} else {
							Modifier
						},
					)
					.yorhaTacticalBrackets()
					.padding(horizontal = 3.dp, vertical = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(2.dp),
			) {
				Text(
					text = title.uppercase(),
					style = MaterialTheme.typography.labelMedium,
					fontSize = 12.sp,
					fontWeight = FontWeight.SemiBold,
					letterSpacing = 0.8.sp,
					color = MaterialTheme.colorScheme.primary,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
				if (showTitleDropdownArrow) {
					Icon(
						imageVector = Icons.Default.ArrowDropDown,
						contentDescription = "Choose Home Source",
						tint = MaterialTheme.colorScheme.primary,
						modifier = Modifier.size(16.dp),
					)
				}
			}
			if (!subtitle.isNullOrBlank()) {
				Text(
					text = subtitle,
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textDim,
				)
			}
		}
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			if (onRefreshClick != null) {
				IconButton(
					onClick = onRefreshClick,
					enabled = !isRefreshing,
					modifier = Modifier.size(40.dp),
				) {
					if (isRefreshing) {
						CircularProgressIndicator(
							color = MaterialTheme.colorScheme.primary,
							strokeWidth = 2.dp,
							modifier = Modifier.size(14.dp),
						)
					} else {
						Icon(
							imageVector = Icons.Default.Refresh,
							contentDescription = "Reload Home Source",
							tint = NemuriTheme.colors.textSecondary,
							modifier = Modifier.size(16.dp),
						)
					}
				}
			}
			if (!actionLabel.isNullOrBlank() && onAction != null) {
				Text(
					text = actionLabel,
					style = MaterialTheme.typography.labelMedium,
					color = MaterialTheme.colorScheme.primary,
					modifier = Modifier
						.clip(NemuriTheme.shape(8.dp))
						.clickable(onClick = onAction)
						.padding(horizontal = 6.dp, vertical = 4.dp),
				)
			}
		}
	}
}

@Composable
private fun HubUpdatePosterCard(
	entry: FeedEntryItem,
	cornerRadiusDp: Int,
	aspectRatio: Float,
	sharedCoverKey: String,
	onOpenDetails: () -> Unit,
	onOpenLatestChapter: () -> Unit,
) {
	val manga = entry.logItem.manga
	val isNew = entry.logItem.isNew
	val safeCorner = if (NemuriTheme.isSharpTacticalGeometry) 0 else cornerRadiusDp.coerceIn(0, 24)
	val coverShape = NemuriTheme.shape(safeCorner.dp)
	Column(
		modifier = Modifier.width(112.dp),
		verticalArrangement = Arrangement.spacedBy(5.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(aspectRatio)
				.clip(coverShape)
				.border(
					width = if (isNew) 1.2.dp else 1.dp,
					color = if (isNew) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else NemuriTheme.colors.border,
					shape = coverShape,
				)
				.clickable(onClick = onOpenDetails),
		) {
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				modifier = Modifier
					.fillMaxSize()
					.nemuriSharedCover(sharedCoverKey, safeCorner.dp),
			)
			if (isNew || entry.newChaptersCount > 0) {
				Row(
					modifier = Modifier
						.align(Alignment.TopStart)
						.padding(cornerSafeBadgeInset(safeCorner)),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					val dotShape = NemuriTheme.shapes.pillOrSquare
					if (isNew) {
						Box(
							modifier = Modifier
								.size(7.dp)
								.background(MaterialTheme.colorScheme.primary, dotShape)
								.border(1.dp, NemuriTheme.colors.dock, dotShape),
						)
					}
					if (entry.newChaptersCount > 0) {
						Surface(
							color = if (isNew) MaterialTheme.colorScheme.primary else NemuriTheme.colors.dock.copy(alpha = 0.88f),
							shape = NemuriTheme.shape(6.dp),
						) {
							NonWrappingBadgeText(
								text = "+${entry.newChaptersCount}",
								color = if (isNew) MaterialTheme.colorScheme.onPrimary else NemuriTheme.colors.textPrimary,
								fontSizeSp = 9f,
								modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
							)
						}
					}
				}
			}
		}
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.clip(NemuriTheme.shape(6.dp))
				.clickable(onClick = onOpenLatestChapter)
				.padding(horizontal = 2.dp),
			verticalArrangement = Arrangement.spacedBy(2.dp),
		) {
			Text(
				text = manga.title,
				style = MaterialTheme.typography.labelMedium,
				color = NemuriTheme.colors.textPrimary,
				minLines = 2,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				text = entry.shortChapterLabel.ifBlank { entry.sourceTitle },
				style = MaterialTheme.typography.labelSmall,
				color = if (isNew) MaterialTheme.colorScheme.primary else NemuriTheme.colors.textDim,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

@Composable
private fun ContinueReadingCard(
	item: ContinueReadingItem,
	cornerRadiusDp: Int,
	@Suppress("UNUSED_PARAMETER") aspectRatio: Float,
	sharedCoverKey: String,
	onResume: () -> Unit,
	onOpenDetails: () -> Unit,
) {
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	val safeCorner = if (isSharp) 0 else cornerRadiusDp.coerceIn(0, 16)
	val cardShape = NemuriTheme.shape(safeCorner.dp)
	val thumbCorner = if (isSharp) 0 else (safeCorner - 4).coerceIn(4, 12)
	val thumbShape = NemuriTheme.shape(thumbCorner.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = cardShape,
		border = BorderStroke(
			1.dp,
			if (isSharp) NemuriTheme.colors.border else NemuriTheme.colors.border.copy(alpha = 0.42f),
		),
		modifier = Modifier
			.width(248.dp)
			.height(106.dp)
			.clip(cardShape)
			.clickable(onClick = onResume),
	) {
		Row(
			modifier = Modifier
				.fillMaxSize()
				.padding(9.dp),
			horizontalArrangement = Arrangement.spacedBy(11.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			MangaCoverImage(
				manga = item.manga,
				coverUrl = item.manga.coverUrl,
				persistShelfThumb = true,
				modifier = Modifier
					.size(width = 62.dp, height = 88.dp)
					.clip(thumbShape)
					.nemuriSharedCover(sharedCoverKey, thumbCorner.dp)
					.clickable(onClick = onOpenDetails),
			)
			Column(
				modifier = Modifier
					.weight(1f)
					.fillMaxHeight(),
				verticalArrangement = Arrangement.SpaceBetween,
			) {
				Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(
						text = item.manga.title,
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.textPrimary,
						maxLines = 2,
						overflow = TextOverflow.Ellipsis,
					)
					val smartCue: Pair<String, Color>? = when {
						item.newChaptersBadgeCount > 0 -> "+${item.newChaptersBadgeCount} new" to NemuriTheme.colors.cyan
						item.remainingChapters in 1..3 -> "${item.remainingChapters} ch left" to NemuriTheme.colors.healthy
						item.daysSinceLastRead >= 14 -> "Paused ${item.daysSinceLastRead / 7}w ago" to NemuriTheme.colors.amber
						else -> null
					}
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Text(
							text = item.sourceTitle,
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.weight(1f, fill = false),
						)
						if (smartCue != null) {
							Surface(
								color = smartCue.second.copy(alpha = 0.14f),
								shape = NemuriTheme.pillShape(),
							) {
								Text(
									text = smartCue.first,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.SemiBold,
									color = smartCue.second,
									maxLines = 1,
									softWrap = false,
									modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
								)
							}
						}
					}
				}
				Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
					LinearProgressIndicator(
						progress = { item.progressBarFraction.coerceIn(0.04f, 1f) },
						color = NemuriTheme.colors.cyan,
						trackColor = NemuriTheme.colors.surfaceElevated,
						modifier = Modifier
							.fillMaxWidth()
							.height(4.dp)
							.clip(NemuriTheme.pillShape()),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = item.progressPercentLabel,
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.cyan,
							maxLines = 1,
							softWrap = false,
						)
						Surface(
							color = NemuriTheme.colors.tealContainer,
							shape = NemuriTheme.pillShape(),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(2.dp),
							) {
								Icon(
									imageVector = Icons.Default.PlayArrow,
									contentDescription = "Resume",
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(12.dp),
								)
								Text(
									text = "Resume",
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.SemiBold,
									color = NemuriTheme.colors.cyan,
									maxLines = 1,
									softWrap = false,
								)
							}
						}
					}
				}
			}
		}
	}
}

@Composable
private fun HubDiscoveryPosterCard(
	manga: Manga,
	subtitle: String?,
	inLibrary: Boolean,
	cornerRadiusDp: Int,
	aspectRatio: Float,
	sharedCoverKey: String,
	persistShelfThumb: Boolean = false,
	onClick: () -> Unit,
) {
	val safeCorner = if (NemuriTheme.isSharpTacticalGeometry) 0 else cornerRadiusDp.coerceIn(0, 24)
	val coverShape = NemuriTheme.shape(safeCorner.dp)
	Column(
		modifier = Modifier
			.width(114.dp)
			.clickable(onClick = onClick),
		verticalArrangement = Arrangement.spacedBy(5.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(aspectRatio)
				.clip(coverShape)
				.border(
					1.dp,
					if (inLibrary) NemuriTheme.colors.healthy.copy(alpha = 0.65f) else NemuriTheme.colors.border,
					coverShape,
				),
		) {
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				persistShelfThumb = persistShelfThumb,
				modifier = Modifier
					.fillMaxSize()
					.nemuriSharedCover(sharedCoverKey, safeCorner.dp),
			)
			if (inLibrary) {
				Surface(
					color = NemuriTheme.colors.healthy.copy(alpha = 0.92f),
					shape = NemuriTheme.shape(6.dp),
					modifier = Modifier
						.align(Alignment.TopEnd)
						.padding(cornerSafeBadgeInset(safeCorner)),
				) {
					NonWrappingBadgeText(
						text = "SAVED",
						color = NemuriTheme.colors.onCyan,
						fontSizeSp = 8.5f,
						modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
					)
				}
			}
		}
		Text(
			text = manga.title,
			style = MaterialTheme.typography.labelMedium,
			color = NemuriTheme.colors.textPrimary,
			minLines = 2,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.padding(horizontal = 2.dp),
		)
		if (!subtitle.isNullOrBlank()) {
			Text(
				text = subtitle,
				style = MaterialTheme.typography.labelSmall,
				fontSize = 10.sp,
				color = NemuriTheme.colors.textDim,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.padding(horizontal = 2.dp),
			)
		}
	}
}

@Composable
private fun FeedFilterChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val chipShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.card,
		shape = chipShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan.copy(alpha = 0.7f) else NemuriTheme.colors.border,
				chipShape,
			)
			.clip(chipShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			if (selected) {
				Icon(
					imageVector = Icons.Default.Check,
					contentDescription = null,
					tint = NemuriTheme.colors.cyan,
					modifier = Modifier.size(12.dp),
				)
			}
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textMuted,
				maxLines = 1,
				softWrap = false,
			)
		}
	}
}

@Composable
private fun FeedEntryCard(
	entry: FeedEntryItem,
	sharedCoverKey: String,
	onOpenDetails: () -> Unit,
	onOpenLatestChapter: () -> Unit,
	onDownload: () -> Unit,
	onMarkRead: () -> Unit,
) {
	val manga = entry.logItem.manga
	val isNew = entry.logItem.isNew
	val cardShape = NemuriTheme.shape(14.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = cardShape,
		modifier = Modifier
			.fillMaxWidth()
			.border(
				1.dp,
				when {
					isNew -> NemuriTheme.colors.cyan.copy(alpha = 0.45f)
					NemuriTheme.isSharpTacticalGeometry -> NemuriTheme.colors.border
					else -> NemuriTheme.colors.border.copy(alpha = 0.42f)
				},
				cardShape,
			)
			.clip(cardShape)
			.clickable(onClick = onOpenLatestChapter),
	) {
		Row(
			modifier = Modifier.padding(10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			val thumbRadius = if (NemuriTheme.isSharpTacticalGeometry) 0.dp else 10.dp
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				modifier = Modifier
					.size(width = 52.dp, height = 74.dp)
					.clip(NemuriTheme.shape(thumbRadius))
					.nemuriSharedCover(sharedCoverKey, thumbRadius)
					.clickable(onClick = onOpenDetails),
			)

			Column(
				modifier = Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(3.dp),
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Text(
						text = manga.title,
						style = MaterialTheme.typography.titleMedium,
						color = NemuriTheme.colors.textPrimary,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f, fill = false),
					)
					if (isNew && entry.newChaptersCount > 0) {
						Surface(
							color = NemuriTheme.colors.cyan,
							shape = NemuriTheme.shape(6.dp),
						) {
							NonWrappingBadgeText(
								text = "+${entry.newChaptersCount}",
								color = NemuriTheme.colors.onCyan,
								modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
							)
						}
					}
				}
				Text(
					text = entry.chaptersSummary,
					style = MaterialTheme.typography.bodySmall,
					color = if (isNew) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textSecondary,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				Text(
					text = "${entry.sourceTitle} • ${entry.timeLabel}",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}

			Column(
				horizontalAlignment = Alignment.End,
				verticalArrangement = Arrangement.spacedBy(2.dp),
			) {
				IconButton(
					onClick = onDownload,
					modifier = Modifier.size(32.dp),
				) {
					Icon(
						imageVector = Icons.Default.Download,
						contentDescription = "Download chapters",
						tint = NemuriTheme.colors.textSecondary,
						modifier = Modifier.size(18.dp),
					)
				}
				IconButton(
					onClick = onMarkRead,
					modifier = Modifier.size(32.dp),
				) {
					Icon(
						imageVector = Icons.Default.Check,
						contentDescription = if (isNew) "Mark read" else "Remove from feed",
						tint = if (isNew) NemuriTheme.colors.cyan else NemuriTheme.colors.textDim,
						modifier = Modifier.size(18.dp),
					)
				}
			}
		}
	}
}
