package org.nemuri.app.ui.feed

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import org.koitharu.kotatsu.core.prefs.QuickScrollButtonsMode
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.browser.CloudFlareActivity
import org.nemuri.app.browser.NemuriBrowserActivity
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.AppTab
import org.nemuri.app.navigation.LocalTabReselectEvents
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.DismissKeyboardOnScroll
import org.nemuri.app.ui.components.LocalLayoutStudioPrefs
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.NemuriTopSearchHeader
import org.nemuri.app.ui.components.NemuriUpdateBanner
import org.nemuri.app.ui.components.rememberAppSettings
import org.nemuri.app.ui.components.rememberRootTabBottomPadding
import org.nemuri.app.ui.theme.NemuriTheme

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
internal fun FeedThumbActionPill(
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
