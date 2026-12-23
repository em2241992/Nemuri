package org.nemuri.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.ui.components.DismissKeyboardOnScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderDefaults
import org.nemuri.app.ui.components.NemuriSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import org.nemuri.app.ui.components.NemuriCenteredDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.prefs.CoverAspectRatio
import org.koitharu.kotatsu.core.prefs.GridGutterDensity
import org.koitharu.kotatsu.core.prefs.ListMode
import org.koitharu.kotatsu.core.prefs.MangaCardStyle
import org.koitharu.kotatsu.core.prefs.QuickScrollButtonsMode
import org.koitharu.kotatsu.core.prefs.SelectionMenuStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.navigation.AppTab
import org.nemuri.app.navigation.LocalTabReselectEvents
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.LocalLayoutStudioPrefs
import org.nemuri.app.ui.components.MangaComfortableGridCard
import org.nemuri.app.ui.components.MangaCompactGridCard
import org.nemuri.app.ui.components.MangaListRow
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriGridSkeleton
import org.nemuri.app.ui.components.NemuriListNavigationOverlay
import org.nemuri.app.ui.components.NemuriListSkeleton
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.NemuriTopSearchHeader
import org.nemuri.app.ui.components.NemuriUpdateBanner
import org.nemuri.app.ui.components.gridDragRangeSelect
import org.nemuri.app.ui.components.listDragRangeSelect
import org.nemuri.app.ui.components.pinchToStepColumns
import org.nemuri.app.ui.components.rememberAppSettings
import org.nemuri.app.ui.components.rememberNemuriScrollAdapter
import org.nemuri.app.ui.components.rememberRootTabBottomPadding
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.horizontalFadingEdge
import org.nemuri.app.ui.theme.nemuriEffectsSpring
import org.nemuri.app.ui.theme.nemuriSpatialSpring

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenGlobalSearch: (String) -> Unit = {},
	onOpenExplore: () -> Unit,
	onOpenSettings: () -> Unit,
	onOpenMigrate: (Long) -> Unit = {},
	onOpenBatchMigrate: (List<Long>) -> Unit = {},
	viewModel: LibraryViewModel = viewModel(),
) {
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()
	val context = LocalContext.current
	val keyboardController = LocalSoftwareKeyboardController.current
	val layoutPrefs = LocalLayoutStudioPrefs.current
	val appSettings = rememberAppSettings()
	val config = LocalConfiguration.current
	val isLandscape = config.screenWidthDp > config.screenHeightDp
	val gridColumns = layoutPrefs.columnsForOrientation(isLandscape)

	var showDisplaySheet by remember { mutableStateOf(false) }
	var showCategoryPickerSheet by remember { mutableStateOf(false) }
	var showManageCategoriesSheet by remember { mutableStateOf(false) }
	var showCreateCategoryDialog by rememberSaveable { mutableStateOf(false) }
	var newCategoryName by rememberSaveable { mutableStateOf("") }
	var showConfirmMarkUnreadDialog by rememberSaveable { mutableStateOf(false) }
	var showConfirmDeleteCategoryDialog by rememberSaveable { mutableStateOf(false) }

	val isSelectionMode = uiState.selectedIds.isNotEmpty()
	val bottomClearance = rememberRootTabBottomPadding(extraBottom = if (isSelectionMode) 96.dp else 16.dp)
	BackHandler(enabled = isSelectionMode) {
		viewModel.clearSelection()
	}

	val effectiveCardStyle = when {
		layoutPrefs.cardStyle == MangaCardStyle.DETAILED_LIST ||
			uiState.listMode == ListMode.LIST ||
			uiState.listMode == ListMode.DETAILED_LIST -> MangaCardStyle.DETAILED_LIST
		layoutPrefs.cardStyle == MangaCardStyle.COMFORTABLE -> MangaCardStyle.COMFORTABLE
		else -> MangaCardStyle.COMPACT
	}
	val listStatesByCategory = remember { mutableStateMapOf<Long, LazyListState>() }
	val gridStatesByCategory = remember { mutableStateMapOf<Long, LazyGridState>() }
	val activeListState = remember(uiState.selectedCategoryId) {
		listStatesByCategory.getOrPut(uiState.selectedCategoryId) { LazyListState() }
	}
	val activeGridState = remember(uiState.selectedCategoryId) {
		gridStatesByCategory.getOrPut(uiState.selectedCategoryId) { LazyGridState() }
	}
	val categoryScrollState = rememberScrollState()
	DismissKeyboardOnScroll { activeListState.isScrollInProgress || activeGridState.isScrollInProgress }
	val searchFocusRequester = remember { FocusRequester() }
	val tabReselectEvents = LocalTabReselectEvents.current
	LaunchedEffect(tabReselectEvents, effectiveCardStyle, activeListState, activeGridState) {
		tabReselectEvents.filter { it == AppTab.LIBRARY }.collect {
			val isList = effectiveCardStyle == MangaCardStyle.DETAILED_LIST
			val scrolledDown = if (isList) {
				activeListState.firstVisibleItemIndex > 0 || activeListState.firstVisibleItemScrollOffset > 0
			} else {
				activeGridState.firstVisibleItemIndex > 0 || activeGridState.firstVisibleItemScrollOffset > 0
			}
			if (scrolledDown) {
				if (isList) {
					if (activeListState.firstVisibleItemIndex > 30) activeListState.scrollToItem(0) else activeListState.animateScrollToItem(0)
				} else {
					if (activeGridState.firstVisibleItemIndex > 30) activeGridState.scrollToItem(0) else activeGridState.animateScrollToItem(0)
				}
			} else {
				runCatching { searchFocusRequester.requestFocus() }
				keyboardController?.show()
			}
		}
	}

	val pagerCategoryIds = remember(uiState.showAllCategoryTab, uiState.categories) {
		buildList {
			if (uiState.showAllCategoryTab || uiState.categories.isEmpty()) {
				add(LibraryViewModel.ALL_CATEGORIES_ID)
			}
			uiState.categories.forEach { add(it.id) }
		}
	}
	val selectedCategoryPageIdx = pagerCategoryIds.indexOf(uiState.selectedCategoryId).coerceAtLeast(0)
	val categoryPagerState = rememberPagerState(
		initialPage = selectedCategoryPageIdx,
		pageCount = { pagerCategoryIds.size.coerceAtLeast(1) },
	)
	val latestPagerCategoryIds by rememberUpdatedState(pagerCategoryIds)
	val latestSelectedCategoryId by rememberUpdatedState(uiState.selectedCategoryId)
	val latestIsLoaded by rememberUpdatedState(uiState.isLoaded)

	LaunchedEffect(selectedCategoryPageIdx, pagerCategoryIds.size) {
		if (categoryPagerState.currentPage != selectedCategoryPageIdx) {
			if (!uiState.isLoaded || abs(categoryPagerState.currentPage - selectedCategoryPageIdx) > 3) {
				categoryPagerState.scrollToPage(selectedCategoryPageIdx)
			} else {
				categoryPagerState.animateScrollToPage(selectedCategoryPageIdx)
			}
		}
		if (categoryScrollState.maxValue > 0 && pagerCategoryIds.size > 1) {
			val targetPx = (selectedCategoryPageIdx.toFloat() / (pagerCategoryIds.size - 1).toFloat() * categoryScrollState.maxValue).toInt()
			categoryScrollState.animateScrollTo(targetPx)
		}
	}
	LaunchedEffect(categoryPagerState) {
		snapshotFlow { categoryPagerState.settledPage }
			.distinctUntilChanged()
			.drop(1)
			.collect { settledIdx ->
				if (!latestIsLoaded || latestPagerCategoryIds.size <= 1) return@collect
				val targetId = latestPagerCategoryIds.getOrNull(settledIdx) ?: return@collect
				if (targetId != latestSelectedCategoryId) {
					NemuriHaptics.tick(context)
					viewModel.selectCategory(targetId)
				}
			}
	}
	val onToggleSelection = remember(viewModel) { viewModel::toggleSelection }
	val onSetSelection = remember(viewModel) { viewModel::setSelection }

	val orderedIds = remember(uiState.items) { uiState.items.map { it.manga.id } }
	val libraryCalloutForIndex: (Int) -> String? = remember(uiState.items, uiState.sortOrder) {
		{ idx ->
			val item = uiState.items.getOrNull(idx)
			when {
				item == null -> null
				uiState.sortOrder == ListSortOrder.ALPHABETIC ||
					uiState.sortOrder == ListSortOrder.ALPHABETIC_REVERSE -> {
					val firstChar = item.manga.title.trim().firstOrNull { !it.isWhitespace() }?.uppercaseChar()
					when {
						firstChar != null && firstChar.isLetter() -> firstChar.toString()
						item.manga.title.isNotBlank() -> "#"
						else -> null
					}
				}
				uiState.sortOrder == ListSortOrder.PROGRESS -> {
					"${(item.progress * 100f).roundToInt().coerceIn(0, 100)}%"
				}
				uiState.sortOrder == ListSortOrder.NEW_CHAPTERS -> {
					"${item.unreadCount} new"
				}
				else -> "#${idx + 1}"
			}
		}
	}

	Box(modifier = Modifier.fillMaxSize()) {
		Column(modifier = Modifier.fillMaxSize()) {
			if (isSelectionMode) {
				Surface(
					color = NemuriTheme.colors.surface,
					modifier = Modifier.fillMaxWidth(),
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.statusBarsPadding()
							.padding(horizontal = 8.dp, vertical = 10.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						IconButton(onClick = viewModel::clearSelection) {
							Icon(
								imageVector = Icons.Default.Close,
								contentDescription = "Clear selection",
								tint = NemuriTheme.colors.textPrimary,
							)
						}
						Text(
							text = "${uiState.selectedIds.size} selected",
							style = MaterialTheme.typography.titleMedium,
							color = NemuriTheme.colors.cyan,
							modifier = Modifier.weight(1f),
						)
						IconButton(onClick = viewModel::selectAll) {
							Icon(
								imageVector = Icons.Default.SelectAll,
								contentDescription = "Select all",
								tint = NemuriTheme.colors.textSecondary,
							)
						}
						TextButton(onClick = viewModel::invertSelection) {
							Text("Invert", color = NemuriTheme.colors.cyan)
						}
					}
				}
			} else {
				val trimmedLibraryQuery = uiState.query.trim()
					val localContext = androidx.compose.ui.platform.LocalContext.current
					NemuriTopSearchHeader(
					query = uiState.query,
					onQueryChange = viewModel::setQuery,
					placeholder = "Search titles, tags, or ask by Resonance…",
					onSearchSubmit = {
						if (trimmedLibraryQuery.isNotEmpty()) {
							org.nemuri.app.core.os.NemuriHaptics.click(localContext)
							onOpenGlobalSearch(trimmedLibraryQuery)
						}
					},
					queryActionIcon = Icons.Rounded.Public,
					queryActionContentDescription = "Search in Online Catalogues",
					onQueryActionClick = {
						if (trimmedLibraryQuery.isNotEmpty()) {
							org.nemuri.app.core.os.NemuriHaptics.click(localContext)
							onOpenGlobalSearch(trimmedLibraryQuery)
						}
					},
					pillTrailingIcon = Icons.Default.Refresh,
					pillTrailingContentDescription = if (uiState.isTrackerRunning) "Stop check" else "Check updates",
					onPillTrailingClick = viewModel::checkForUpdatesNow,
					onTuneClick = { showDisplaySheet = true },
					onSettingsClick = onOpenSettings,
					searchFocusRequester = searchFocusRequester,
				)
			}

			uiState.availableUpdate?.let { update ->
				if (!isSelectionMode) {
					NemuriUpdateBanner(
						version = update,
						isDownloading = uiState.isDownloadingUpdate,
						downloadProgress = uiState.updateDownloadProgress,
						onInstall = viewModel::installAvailableUpdate,
						onDismiss = viewModel::dismissAvailableUpdate,
						onOpenDetails = viewModel::openAvailableUpdatePrompt,
					)
				}
			}

			// Row 1: Categories Row inside subtle tonal container track with Folder icon badge
			if (uiState.categories.isNotEmpty() || uiState.items.isNotEmpty() || uiState.totalLibraryCount > 0) {
				val trackShape = NemuriTheme.shape(16.dp)
				val badgeShape = NemuriTheme.shape(10.dp)
				val pillShape = NemuriTheme.pillShape()
				Surface(
					color = NemuriTheme.colors.surfaceElevated.copy(alpha = 0.72f),
					shape = trackShape,
					border = BorderStroke(
						1.dp,
						if (NemuriTheme.isSharpTacticalGeometry) NemuriTheme.colors.border else NemuriTheme.colors.border.copy(alpha = 0.45f),
					),
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 16.dp, vertical = 3.dp),
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 8.dp, vertical = 6.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Surface(
							color = NemuriTheme.colors.tealContainer,
							shape = badgeShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
							modifier = Modifier
								.size(30.dp)
								.clip(badgeShape)
								.clickable { showManageCategoriesSheet = true },
						) {
							Box(contentAlignment = Alignment.Center) {
								Icon(
									imageVector = Icons.Rounded.Folder,
									contentDescription = "Manage Categories",
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(16.dp),
								)
							}
						}

						Row(
							modifier = Modifier
								.weight(1f)
								.horizontalFadingEdge(
									scrollState = categoryScrollState,
									fadeColor = NemuriTheme.colors.surfaceElevated,
								)
								.horizontalScroll(categoryScrollState),
							horizontalArrangement = Arrangement.spacedBy(6.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							if (uiState.showAllCategoryTab || uiState.categories.isEmpty()) {
								val isAllSelected = uiState.selectedCategoryId == LibraryViewModel.ALL_CATEGORIES_ID
								val allCount = if (isAllSelected && uiState.query.isBlank() && uiState.quickFilter == LibraryQuickFilter.ALL) {
									uiState.items.size.takeIf { it > 0 } ?: uiState.totalLibraryCount
								} else {
									uiState.totalLibraryCount
								}
								LibraryCategoryPill(
									label = "All",
									count = allCount.takeIf { it > 0 },
									selected = isAllSelected,
									onClick = {
										NemuriHaptics.tick(context)
										viewModel.selectCategory(LibraryViewModel.ALL_CATEGORIES_ID)
									},
								)
							}
							uiState.categories.forEach { cat ->
								val selected = uiState.selectedCategoryId == cat.id
								val catCount = if (selected && uiState.query.isBlank() && uiState.quickFilter == LibraryQuickFilter.ALL) {
									uiState.items.size
								} else {
									uiState.categoryCounts[cat.id] ?: 0
								}
								LibraryCategoryPill(
									label = cat.title,
									count = catCount,
									selected = selected,
									onClick = {
										NemuriHaptics.tick(context)
										viewModel.selectCategory(cat.id)
									},
								)
							}
							Surface(
								color = NemuriTheme.colors.card,
								shape = pillShape,
								modifier = Modifier
									.border(1.dp, NemuriTheme.colors.border, pillShape)
									.clip(pillShape)
									.clickable {
										newCategoryName = ""
										showCreateCategoryDialog = true
									},
							) {
								Row(
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(3.dp),
								) {
									Icon(
										imageVector = Icons.Default.Add,
										contentDescription = "New category",
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = "Category",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.cyan,
									)
								}
							}
						}
					}
				}
			}

			// Row 2: Status Filters inside matching tonal container track with Veri-Lys secondary accent badge
			val statusTrackShape = NemuriTheme.shape(16.dp)
			val statusBadgeShape = NemuriTheme.shape(10.dp)
			Surface(
				color = NemuriTheme.colors.surfaceElevated.copy(alpha = 0.72f),
				shape = statusTrackShape,
				border = BorderStroke(
					1.dp,
					if (NemuriTheme.isSharpTacticalGeometry) NemuriTheme.colors.border else NemuriTheme.colors.border.copy(alpha = 0.45f),
				),
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 3.dp),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 8.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Surface(
						color = NemuriTheme.colors.secondaryContainer,
						shape = statusBadgeShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.secondary.copy(alpha = 0.45f)),
						modifier = Modifier.size(30.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = Icons.Default.FilterList,
								contentDescription = "Status filters",
								tint = NemuriTheme.colors.secondary,
								modifier = Modifier.size(16.dp),
							)
						}
					}

					val statusScrollState = rememberScrollState()
					Row(
						modifier = Modifier
							.weight(1f)
							.horizontalFadingEdge(
								scrollState = statusScrollState,
								fadeColor = NemuriTheme.colors.surfaceElevated,
							)
							.horizontalScroll(statusScrollState),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						LibraryQuickFilter.entries.forEach { filter ->
							val dotColor: Color? = when (filter) {
								LibraryQuickFilter.ALL -> null
								LibraryQuickFilter.UNREAD -> NemuriTheme.colors.cyan
								LibraryQuickFilter.DOWNLOADED -> NemuriTheme.colors.healthy
								LibraryQuickFilter.NEW_CHAPTERS -> NemuriTheme.colors.amber
								LibraryQuickFilter.ONGOING -> if (NemuriTheme.colors.isDark) Color(0xFF60A5FA) else Color(0xFF1D4ED8)
								LibraryQuickFilter.COMPLETED -> NemuriTheme.colors.secondary
							}
							LibraryStatusChip(
								label = filter.label,
								dotColor = dotColor,
								selected = uiState.quickFilter == filter,
								onClick = {
									NemuriHaptics.tick(context)
									viewModel.setQuickFilter(filter)
								},
							)
						}
					}
				}
			}

			if (uiState.isResonanceSearchActive && uiState.items.isNotEmpty()) {
				Surface(
					color = NemuriTheme.colors.tealContainer,
					shape = NemuriTheme.pillShape(),
					border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
					modifier = Modifier
						.padding(horizontal = 16.dp, vertical = 4.dp),
				) {
					Text(
						text = "〰️ Resonance Matches (${uiState.items.size})",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.cyan,
						modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
					)
				}
			}

			PullToRefreshBox(
				isRefreshing = uiState.isTrackerRunning,
				onRefresh = viewModel::checkForUpdatesNow,
				modifier = Modifier
					.weight(1f)
					.fillMaxWidth(),
			) {
			HorizontalPager(
				state = categoryPagerState,
				userScrollEnabled = !isSelectionMode && pagerCategoryIds.size > 1,
				key = { pagerCategoryIds.getOrElse(it) { it.toLong() } },
				modifier = Modifier.fillMaxSize(),
			) { page ->
				val pageCatId = pagerCategoryIds.getOrElse(page) { LibraryViewModel.ALL_CATEGORIES_ID }
				val isCurrentPage = page == selectedCategoryPageIdx
				val pageItems = if (isCurrentPage) {
					if (uiState.isLoaded) uiState.items else null
				} else {
					uiState.itemsByCategory[pageCatId]
				}
				val pageListState = remember(pageCatId) {
					listStatesByCategory.getOrPut(pageCatId) { LazyListState() }
				}
				val pageGridState = remember(pageCatId) {
					gridStatesByCategory.getOrPut(pageCatId) { LazyGridState() }
				}
				when {
					pageItems == null -> {
						if (effectiveCardStyle == MangaCardStyle.DETAILED_LIST) {
							NemuriListSkeleton(animated = isCurrentPage)
						} else {
							NemuriGridSkeleton(columns = gridColumns, animated = isCurrentPage)
						}
					}

					pageItems.isEmpty() -> {
						val trimmedQuery = uiState.query.trim()
						val isFiltered = trimmedQuery.isNotEmpty() || uiState.quickFilter != LibraryQuickFilter.ALL
						NemuriEmptyState(
							icon = Icons.Default.LocalLibrary,
							title = if (isFiltered) "No matching titles" else if (isCurrentPage) "Your library is empty" else "No titles in category",
							subtitle = if (trimmedQuery.isNotEmpty()) {
								"No local matches for \"$trimmedQuery\". Search online catalogues or reset filters?"
							} else if (isFiltered) {
								"Adjust your search query or quick filter."
							} else {
								"Explore extensions or import local CBZ/EPUB/PDF files to build your shelf."
							},
							actionLabel = when {
								trimmedQuery.isNotEmpty() -> "Search \"$trimmedQuery\" across all installed catalogues"
								isFiltered -> "Reset Filter"
								else -> "Open Explore"
							},
							onAction = when {
								trimmedQuery.isNotEmpty() -> { { onOpenGlobalSearch(trimmedQuery) } }
								isFiltered -> { { viewModel.setQuickFilter(LibraryQuickFilter.ALL) } }
								else -> onOpenExplore
							},
							secondaryActionLabel = if (trimmedQuery.isNotEmpty()) "Reset Search & Filter" else null,
							onSecondaryAction = if (trimmedQuery.isNotEmpty()) {
								{
									viewModel.setQuery("")
									if (uiState.quickFilter != LibraryQuickFilter.ALL) {
										viewModel.setQuickFilter(LibraryQuickFilter.ALL)
									}
								}
							} else {
								null
							},
						)
					}

					effectiveCardStyle == MangaCardStyle.DETAILED_LIST -> {
						val listAdapter = if (isCurrentPage) rememberNemuriScrollAdapter(pageListState) else null
						Box(modifier = Modifier.fillMaxSize()) {
							LazyColumn(
								state = pageListState,
								modifier = if (isCurrentPage) {
									Modifier
										.fillMaxSize()
										.listDragRangeSelect(
											listState = pageListState,
											orderedIds = orderedIds,
											selectedIds = uiState.selectedIds,
											onSelectionChange = onSetSelection,
										)
								} else {
									Modifier.fillMaxSize()
								},
								contentPadding = PaddingValues(
									start = layoutPrefs.gutterDensity.outerPaddingDp.dp,
									end = layoutPrefs.gutterDensity.outerPaddingDp.dp,
									top = 8.dp,
									bottom = bottomClearance,
								),
								verticalArrangement = Arrangement.spacedBy(layoutPrefs.gutterDensity.spacingDp.dp),
							) {
								items(
									items = pageItems,
									key = { it.manga.id },
									contentType = { "library_list_item" },
								) { item ->
									val selected = isCurrentPage && item.manga.id in uiState.selectedIds
									val shareKey = "lib-${pageCatId}-${item.manga.id}"
									MangaListRow(
										manga = item.manga,
										subtitle = item.sourceTitle,
										unreadCount = item.unreadCount,
										progress = item.progress,
										isSelected = selected,
										isDownloaded = item.isDownloaded,
										persistShelfThumb = true,
										tagsSummary = item.tagsSummary,
										sharedCoverKey = shareKey,
										onClick = {
											if (isCurrentPage && isSelectionMode) {
												onToggleSelection(item.manga.id)
											} else {
												MangaTransferCache.put(item.manga)
												onOpenDetails(item.manga, shareKey)
											}
										},
										onLongClick = {
											if (isCurrentPage) {
												NemuriHaptics.heavyClick(context)
												onToggleSelection(item.manga.id)
											}
										},
									)
								}
								val footerQuery = uiState.query.trim()
								if (isCurrentPage && footerQuery.isNotEmpty()) {
									item(
										key = "library_global_search_footer",
										contentType = "global_search_footer",
									) {
										LibraryGlobalSearchFooterPill(
											query = footerQuery,
											onClick = { onOpenGlobalSearch(footerQuery) },
										)
									}
								}
							}

							if (listAdapter != null) {
								NemuriListNavigationOverlay(
									adapter = listAdapter,
									hasBottomDock = true,
									visibleOverride = !isSelectionMode,
									labelForIndex = libraryCalloutForIndex,
								)
							}
						}
					}

					else -> {
						val gridAdapter = if (isCurrentPage) rememberNemuriScrollAdapter(pageGridState) else null
						Box(modifier = Modifier.fillMaxSize()) {
							LazyVerticalGrid(
								state = pageGridState,
								columns = GridCells.Fixed(gridColumns),
								modifier = if (isCurrentPage) {
									Modifier
										.fillMaxSize()
										.pinchToStepColumns(
											currentColumns = gridColumns,
											minColumns = if (isLandscape) 4 else 2,
											maxColumns = if (isLandscape) 9 else 6,
											onStepColumns = { next ->
												if (isLandscape) {
													viewModel.setLandscapeColumns(next)
												} else {
													viewModel.setPortraitColumns(next)
												}
											},
										)
										.gridDragRangeSelect(
											gridState = pageGridState,
											orderedIds = orderedIds,
											selectedIds = uiState.selectedIds,
											onSelectionChange = onSetSelection,
										)
								} else {
									Modifier.fillMaxSize()
								},
								contentPadding = PaddingValues(
									start = layoutPrefs.gutterDensity.outerPaddingDp.dp,
									end = layoutPrefs.gutterDensity.outerPaddingDp.dp,
									top = 8.dp,
									bottom = bottomClearance,
								),
								horizontalArrangement = Arrangement.spacedBy(layoutPrefs.gutterDensity.spacingDp.dp),
								verticalArrangement = Arrangement.spacedBy(layoutPrefs.gutterDensity.spacingDp.dp),
							) {
								items(
									items = pageItems,
									key = { it.manga.id },
									contentType = {
										if (effectiveCardStyle == MangaCardStyle.COMFORTABLE) "library_comfortable_card" else "library_compact_card"
									},
								) { item ->
									val selected = isCurrentPage && item.manga.id in uiState.selectedIds
									val shareKey = "lib-${pageCatId}-${item.manga.id}"
									val sourceBadgeText = remember(item.sourceTitle) { item.sourceTitle.take(6).uppercase() }
									if (effectiveCardStyle == MangaCardStyle.COMFORTABLE) {
										MangaComfortableGridCard(
											manga = item.manga,
											unreadCount = item.unreadCount,
											isCaughtUp = item.isCaughtUp,
											isDownloaded = item.isDownloaded,
											sourceBadge = sourceBadgeText,
											progress = item.progress,
											isSelected = selected,
											persistShelfThumb = true,
											sharedCoverKey = shareKey,
											onClick = {
												if (isCurrentPage && isSelectionMode) {
													onToggleSelection(item.manga.id)
												} else {
													MangaTransferCache.put(item.manga)
													onOpenDetails(item.manga, shareKey)
												}
											},
											onLongClick = {
												if (isCurrentPage) {
													NemuriHaptics.heavyClick(context)
													onToggleSelection(item.manga.id)
												}
											},
										)
									} else {
										MangaCompactGridCard(
											manga = item.manga,
											unreadCount = item.unreadCount,
											isCaughtUp = item.isCaughtUp,
											isDownloaded = item.isDownloaded,
											sourceBadge = sourceBadgeText,
											progress = item.progress,
											isSelected = selected,
											persistShelfThumb = true,
											sharedCoverKey = shareKey,
											onClick = {
												if (isCurrentPage && isSelectionMode) {
													onToggleSelection(item.manga.id)
												} else {
													MangaTransferCache.put(item.manga)
													onOpenDetails(item.manga, shareKey)
												}
											},
											onLongClick = {
												if (isCurrentPage) {
													NemuriHaptics.heavyClick(context)
													onToggleSelection(item.manga.id)
												}
											},
										)
									}
								}
								val gridFooterQuery = uiState.query.trim()
								if (isCurrentPage && gridFooterQuery.isNotEmpty()) {
									item(
										key = "library_global_search_footer_grid",
										span = { GridItemSpan(maxLineSpan) },
										contentType = "global_search_footer",
									) {
										LibraryGlobalSearchFooterPill(
											query = gridFooterQuery,
											onClick = { onOpenGlobalSearch(gridFooterQuery) },
										)
									}
								}
							}

							if (gridAdapter != null) {
								NemuriListNavigationOverlay(
									adapter = gridAdapter,
									hasBottomDock = true,
									visibleOverride = !isSelectionMode,
									labelForIndex = libraryCalloutForIndex,
								)
							}
						}
					}
				}
			}
			}
		}

		// Floating M3 Expressive Contextual Action Bar above Navigation Dock
		val isWideLayout = LocalConfiguration.current.screenWidthDp >= 700
		val selectionBarBottom = if (isWideLayout) {
			16.dp
		} else {
			rememberRootTabBottomPadding(
				hasBottomDock = true,
				extraBottom = if (layoutPrefs.isClassicBottomBar) 54.dp else 4.dp,
			)
		}
		AnimatedVisibility(
			visible = isSelectionMode,
			enter = slideInVertically(nemuriSpatialSpring()) { it / 2 } + fadeIn(nemuriEffectsSpring()),
			exit = slideOutVertically(nemuriSpatialSpring()) { it / 2 } + fadeOut(nemuriEffectsSpring()),
			modifier = Modifier
				.align(Alignment.BottomCenter)
				.padding(
					start = 14.dp,
					end = 14.dp,
					bottom = selectionBarBottom,
				),
		) {
			Surface(
				color = NemuriTheme.colors.sheet,
				shape = NemuriTheme.shape(24.dp),
				shadowElevation = 14.dp,
				modifier = Modifier
					.fillMaxWidth()
					.border(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f), NemuriTheme.shape(24.dp)),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.horizontalScroll(rememberScrollState())
						.padding(horizontal = 10.dp, vertical = 8.dp),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					ContextualBarAction(
						icon = Icons.Default.CreateNewFolder,
						label = "Category",
						onClick = { showCategoryPickerSheet = true },
					)
					ContextualBarAction(
						icon = Icons.Default.DoneAll,
						label = "Mark Read",
						onClick = viewModel::markSelectedUpdatesRead,
					)
					ContextualBarAction(
						icon = Icons.AutoMirrored.Filled.Undo,
						label = "Unread",
						onClick = { showConfirmMarkUnreadDialog = true },
					)
					ContextualBarAction(
						icon = Icons.Default.Download,
						label = "Download",
						onClick = viewModel::downloadSelected,
					)
					if (uiState.selectedIds.isNotEmpty()) {
						val selectedSnapshot = uiState.selectedIds.toList()
						ContextualBarAction(
							icon = Icons.Default.SwapHoriz,
							label = if (selectedSnapshot.size == 1) "Migrate" else "Batch Migrate",
							onClick = {
								viewModel.clearSelection()
								if (selectedSnapshot.size == 1) {
									onOpenMigrate(selectedSnapshot.first())
								} else {
									onOpenBatchMigrate(selectedSnapshot)
								}
							},
						)
					}
					ContextualBarAction(
						icon = Icons.Default.DeleteOutline,
						label = "Remove",
						tint = NemuriTheme.colors.danger,
						onClick = viewModel::removeSelectedFromLibrary,
					)
				}
			}
		}
	}

	if (showDisplaySheet) {
		val isVisualDiagram = layoutPrefs.selectionMenuStyle == SelectionMenuStyle.VISUAL_DIAGRAM
		NemuriModalSheet(
			title = "Library Display",
			subtitle = "${uiState.items.size} title(s) • ${effectiveCardStyle.label}",
			onDismiss = { showDisplaySheet = false },
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(14.dp),
			) {
				// Header Visual <-> Compact Menu Style Toggle
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(
						text = "CARD STYLE",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.cyan,
					)
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = NemuriTheme.pillShape(),
						border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
						modifier = Modifier
							.clip(NemuriTheme.pillShape())
							.clickable {
								appSettings.selectionMenuStyle = if (isVisualDiagram) {
									SelectionMenuStyle.COMPACT_LIST
								} else {
									SelectionMenuStyle.VISUAL_DIAGRAM
								}
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(5.dp),
						) {
							Icon(
								imageVector = if (isVisualDiagram) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
								contentDescription = "Menu style",
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(14.dp),
							)
							Text(
								text = if (isVisualDiagram) "Visual ↔ Compact" else "Compact ↔ Visual",
								style = MaterialTheme.typography.labelSmall,
								fontWeight = FontWeight.SemiBold,
								color = NemuriTheme.colors.cyan,
							)
						}
					}
				}

				val cardStyleEntries = listOf(
					Triple(MangaCardStyle.COMPACT, ListMode.GRID, "Compact") to "Corner-Safe Overlay",
					Triple(MangaCardStyle.COMFORTABLE, ListMode.GRID, "Comfortable") to "Title Below Cover",
					Triple(MangaCardStyle.DETAILED_LIST, ListMode.LIST, "Detailed") to "Full List Row",
				)
				if (isVisualDiagram) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						cardStyleEntries.forEach { (triple, sub) ->
							val (style, listMode, shortLabel) = triple
							val selected = effectiveCardStyle == style
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shape(14.dp),
								border = BorderStroke(
									width = if (selected) 1.5.dp else 1.dp,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.weight(1f)
									.clip(NemuriTheme.shape(14.dp))
									.clickable {
										appSettings.mangaCardStyle = style
										appSettings.isTitleOverCover = style != MangaCardStyle.COMFORTABLE
										viewModel.setListMode(listMode)
									},
							) {
								Column(
									modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
									horizontalAlignment = Alignment.CenterHorizontally,
									verticalArrangement = Arrangement.spacedBy(6.dp),
								) {
									CardStyleDiagramCanvas(
										style = style,
										selected = selected,
										modifier = Modifier.size(width = 46.dp, height = 42.dp),
									)
									Text(
										text = shortLabel,
										style = MaterialTheme.typography.labelMedium,
										fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
										color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
										maxLines = 1,
									)
									Text(
										text = sub,
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.textMuted,
										textAlign = TextAlign.Center,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
								}
							}
						}
					}
				} else {
					Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
						cardStyleEntries.forEach { (triple, sub) ->
							val (style, listMode, shortLabel) = triple
							val selected = effectiveCardStyle == style
							LibrarySheetCompactRow(
								label = "$shortLabel — $sub",
								selected = selected,
								onClick = {
									appSettings.mangaCardStyle = style
									appSettings.isTitleOverCover = style != MangaCardStyle.COMFORTABLE
									viewModel.setListMode(listMode)
								},
							)
						}
					}
				}

				if (effectiveCardStyle != MangaCardStyle.DETAILED_LIST) {
					Text(
						text = "COVER ASPECT RATIO",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.cyan,
					)
					if (isVisualDiagram) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							CoverAspectRatio.entries.forEach { ratio ->
								val selected = layoutPrefs.coverAspectRatio == ratio
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.shape(12.dp),
									border = BorderStroke(
										width = if (selected) 1.5.dp else 1.dp,
										color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.weight(1f)
										.clip(NemuriTheme.shape(12.dp))
										.clickable { appSettings.coverAspectRatio = ratio },
								) {
									Row(
										modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(10.dp),
									) {
										AspectRatioDiagramCanvas(
											ratio = ratio,
											selected = selected,
											modifier = Modifier.size(width = 28.dp, height = 34.dp),
										)
										Text(
											text = ratio.label,
											style = MaterialTheme.typography.labelMedium,
											fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
											color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
											maxLines = 1,
										)
									}
								}
							}
						}
					} else {
						Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							CoverAspectRatio.entries.forEach { ratio ->
								LibraryChip(
									label = ratio.label,
									selected = layoutPrefs.coverAspectRatio == ratio,
									onClick = { appSettings.coverAspectRatio = ratio },
								)
							}
						}
					}
				}

				Text(
					text = "GRID GUTTER DENSITY",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.cyan,
				)
				if (isVisualDiagram) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						GridGutterDensity.entries.forEach { density ->
							val selected = layoutPrefs.gutterDensity == density
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shape(12.dp),
								border = BorderStroke(
									width = if (selected) 1.5.dp else 1.dp,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.weight(1f)
									.clip(NemuriTheme.shape(12.dp))
									.clickable { appSettings.gridGutterDensity = density },
							) {
								Column(
									modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
									horizontalAlignment = Alignment.CenterHorizontally,
									verticalArrangement = Arrangement.spacedBy(6.dp),
								) {
									GutterDensityDiagramCanvas(
										density = density,
										selected = selected,
										modifier = Modifier.size(34.dp),
									)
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
				} else {
					Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						GridGutterDensity.entries.forEach { density ->
							LibraryChip(
								label = "${density.label} (${density.spacingDp}dp)",
								selected = layoutPrefs.gutterDensity == density,
								onClick = { appSettings.gridGutterDensity = density },
							)
						}
					}
				}

				if (effectiveCardStyle != MangaCardStyle.DETAILED_LIST) {
					val minCols = if (isLandscape) 4 else 2
					val maxCols = if (isLandscape) 9 else 6
					Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = if (isLandscape) "LANDSCAPE COLUMNS / CARD SIZE" else "PORTRAIT COLUMNS / CARD SIZE",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.cyan,
							)
							Text(
								text = "$gridColumns cols",
								style = MaterialTheme.typography.labelLarge,
								color = NemuriTheme.colors.cyan,
							)
						}
						NemuriSlider(
							value = gridColumns.coerceIn(minCols, maxCols).toFloat(),
							onValueChange = { raw ->
								val cols = raw.roundToInt().coerceIn(minCols, maxCols)
								if (isLandscape) {
									viewModel.setLandscapeColumns(cols)
								} else {
									viewModel.setPortraitColumns(cols)
								}
							},
							valueRange = minCols.toFloat()..maxCols.toFloat(),
							steps = (maxCols - minCols - 1).coerceAtLeast(0),
							colors = SliderDefaults.colors(
								thumbColor = NemuriTheme.colors.cyan,
								activeTrackColor = NemuriTheme.colors.cyan,
								inactiveTrackColor = NemuriTheme.colors.surfaceElevated,
							),
						)
					}
				}

				Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text(
								text = "CORNER RADIUS",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.cyan,
							)
							Text(
								text = "Automatically adjusts corner-safe title & badge insets",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
						}
						Text(
							text = "${layoutPrefs.cardCornerRadiusDp} dp",
							style = MaterialTheme.typography.labelLarge,
							color = NemuriTheme.colors.cyan,
						)
					}
					NemuriSlider(
						value = layoutPrefs.cardCornerRadiusDp.coerceIn(0, 24).toFloat(),
						onValueChange = { appSettings.cardCornerRadiusDp = it.roundToInt().coerceIn(0, 24) },
						valueRange = 0f..24f,
						steps = 11,
						colors = SliderDefaults.colors(
							thumbColor = NemuriTheme.colors.cyan,
							activeTrackColor = NemuriTheme.colors.cyan,
							inactiveTrackColor = NemuriTheme.colors.surfaceElevated,
						),
					)
				}

				HorizontalDivider(color = NemuriTheme.colors.border)

				Text(
					text = "CARD BADGES & OVERLAYS",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.cyan,
				)
				LibraryBadgeToggleRow(
					title = "Unread Count",
					subtitle = "Show unread chapter pill / caught-up indicator",
					checked = layoutPrefs.showUnreadBadge,
					onCheckedChange = { appSettings.showUnreadBadge = it },
				)
				LibraryBadgeToggleRow(
					title = "Downloaded",
					subtitle = "Show offline saved badge on library covers",
					checked = layoutPrefs.showDownloadedBadge,
					onCheckedChange = { appSettings.showDownloadedBadge = it },
				)
				LibraryBadgeToggleRow(
					title = "Source Badge",
					subtitle = "Show compact source monogram on top-right of covers",
					checked = layoutPrefs.showSourceBadge,
					onCheckedChange = { appSettings.showSourceBadge = it },
				)
				LibraryBadgeToggleRow(
					title = "Bottom Reading Progress Bar",
					subtitle = "Show subtle progress bar along bottom edge of cards",
					checked = layoutPrefs.showBottomProgressBar,
					onCheckedChange = { appSettings.showBottomProgressBar = it },
				)
				var lastEnabledQuickMode by remember {
					mutableStateOf(
						if (layoutPrefs.quickScrollButtonsMode != QuickScrollButtonsMode.OFF) {
							layoutPrefs.quickScrollButtonsMode
						} else {
							QuickScrollButtonsMode.LONG_LISTS_ONLY
						},
					)
				}
				if (layoutPrefs.quickScrollButtonsMode != QuickScrollButtonsMode.OFF) {
					lastEnabledQuickMode = layoutPrefs.quickScrollButtonsMode
				}
				LibraryBadgeToggleRow(
					title = "Floating ▲ / ▼ Scroll Buttons",
					subtitle = "Show quick jump-to-top / bottom capsule on long lists",
					checked = layoutPrefs.quickScrollButtonsMode != QuickScrollButtonsMode.OFF,
					onCheckedChange = { enabled ->
						appSettings.quickScrollButtonsMode = if (enabled) {
							lastEnabledQuickMode
						} else {
							QuickScrollButtonsMode.OFF
						}
					},
				)

				HorizontalDivider(color = NemuriTheme.colors.border)

				Text(
					text = "SORT BY",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.cyan,
				)
				val sortChoices = listOf(
					ListSortOrder.NEWEST to "Date Added",
					ListSortOrder.ALPHABETIC to "Alphabetical A–Z",
					ListSortOrder.LAST_READ to "Last Read",
					ListSortOrder.NEW_CHAPTERS to "Unread / New Chapters",
					ListSortOrder.LATEST_CHAPTER to "Latest Chapter",
					ListSortOrder.PROGRESS to "Reading Progress",
					ListSortOrder.TOTAL_CHAPTERS to "Total Chapters",
				)
				sortChoices.forEach { (order, label) ->
					LibrarySheetCompactRow(
						label = label,
						selected = uiState.sortOrder == order,
						onClick = { viewModel.setSortOrder(order) },
					)
				}

				if (uiState.selectedCategoryId != LibraryViewModel.ALL_CATEGORIES_ID) {
					HorizontalDivider(color = NemuriTheme.colors.border)
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier
							.fillMaxWidth()
							.border(1.dp, NemuriTheme.colors.danger.copy(alpha = 0.45f), NemuriTheme.shape(12.dp))
							.clip(NemuriTheme.shape(12.dp))
							.clickable {
								showDisplaySheet = false
								showConfirmDeleteCategoryDialog = true
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							Icon(Icons.Default.DeleteOutline, null, tint = NemuriTheme.colors.danger)
							Text(
								text = "Delete Current Category",
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.danger,
							)
						}
					}
				}
			}
		}
	}

	if (showCategoryPickerSheet) {
		val checkedCategories = remember(uiState.categories, uiState.selectedCategoryId) {
			mutableStateMapOf<Long, Boolean>().apply {
				if (uiState.selectedCategoryId != LibraryViewModel.ALL_CATEGORIES_ID) {
					put(uiState.selectedCategoryId, true)
				}
			}
		}
		NemuriCenteredDialog(
			title = "Add to Category",
			subtitle = "${uiState.selectedIds.size} title(s) selected",
			onDismiss = { showCategoryPickerSheet = false },
			footer = {
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					val chosenCategoryIds = checkedCategories.filterValues { it }.keys.toSet()
					if (chosenCategoryIds.isNotEmpty()) {
						Button(
							onClick = {
								viewModel.addSelectedToCategories(chosenCategoryIds)
								showCategoryPickerSheet = false
							},
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.cyan,
								contentColor = NemuriTheme.colors.onCyan,
							),
							shape = NemuriTheme.shape(12.dp),
							modifier = Modifier.fillMaxWidth(),
						) {
							Text("Add to ${chosenCategoryIds.size} Category(ies)", fontWeight = FontWeight.Bold)
						}
					}
					Button(
						onClick = {
							showCategoryPickerSheet = false
							newCategoryName = ""
							showCreateCategoryDialog = true
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = if (chosenCategoryIds.isEmpty()) NemuriTheme.colors.cyan else NemuriTheme.colors.surfaceElevated,
							contentColor = if (chosenCategoryIds.isEmpty()) NemuriTheme.colors.onCyan else NemuriTheme.colors.textPrimary,
						),
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier.fillMaxWidth(),
					) {
						Text("+ Create New Category")
					}
				}
			},
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(max = 320.dp)
					.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				uiState.categories.forEach { cat ->
					val isChecked = checkedCategories[cat.id] == true
					Surface(
						color = if (isChecked) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier
							.fillMaxWidth()
							.border(
								1.dp,
								if (isChecked) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								NemuriTheme.shape(12.dp),
							)
							.clip(NemuriTheme.shape(12.dp))
							.clickable {
								checkedCategories[cat.id] = !isChecked
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Checkbox(
								checked = isChecked,
								onCheckedChange = { checked -> checkedCategories[cat.id] = checked },
								colors = CheckboxDefaults.colors(
									checkedColor = NemuriTheme.colors.cyan,
									checkmarkColor = NemuriTheme.colors.onCyan,
								),
							)
							Text(
								text = cat.title,
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.textPrimary,
							)
						}
					}
				}
			}
		}
	}

	if (showCreateCategoryDialog) {
		NemuriCenteredDialog(
			title = "New Library Category",
			subtitle = "Create a folder to organize titles",
			onDismiss = { showCreateCategoryDialog = false },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { showCreateCategoryDialog = false }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							viewModel.createCategory(newCategoryName)
							showCreateCategoryDialog = false
						},
						enabled = newCategoryName.isNotBlank(),
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
					) {
						Text("Create", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {
			OutlinedTextField(
				value = newCategoryName,
				onValueChange = { newCategoryName = it },
				label = { Text("Category name") },
				singleLine = true,
				modifier = Modifier.fillMaxWidth(),
			)
		}
	}

	if (showConfirmMarkUnreadDialog) {
		val count = uiState.selectedIds.size
		NemuriCenteredDialog(
			title = "Reset Reading Progress?",
			subtitle = "$count selected title(s)",
			onDismiss = { showConfirmMarkUnreadDialog = false },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { showConfirmMarkUnreadDialog = false }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							showConfirmMarkUnreadDialog = false
							viewModel.markSelectedUnread()
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.danger,
							contentColor = MaterialTheme.colorScheme.onError,
						),
					) {
						Text("Reset Progress", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {
			Text(
				text = "This marks $count selected title(s) unread and clears their history entry. You can undo right after from the toast.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
	}

	if (showConfirmDeleteCategoryDialog) {
		NemuriCenteredDialog(
			title = "Delete Category?",
			subtitle = "Library category",
			onDismiss = { showConfirmDeleteCategoryDialog = false },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { showConfirmDeleteCategoryDialog = false }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							showConfirmDeleteCategoryDialog = false
							viewModel.deleteSelectedCategory()
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.danger,
							contentColor = MaterialTheme.colorScheme.onError,
						),
					) {
						Text("Delete", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {
			Text(
				text = "This removes the category label. Manga inside will remain in your library.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
	}

	if (showManageCategoriesSheet) {
		ManageCategoriesModalSheet(
			categories = uiState.categories,
			categoryCounts = uiState.categoryCounts,
			onCreateNew = {
				showManageCategoriesSheet = false
				newCategoryName = ""
				showCreateCategoryDialog = true
			},
			onRename = viewModel::renameCategory,
			onMoveUp = { cat -> viewModel.moveCategory(cat.id, -1) },
			onMoveDown = { cat -> viewModel.moveCategory(cat.id, 1) },
			onToggleVisible = { cat, visible -> viewModel.setCategoryVisibleInLibrary(cat.id, visible) },
			onToggleTracking = { cat, enabled -> viewModel.setCategoryTracking(cat.id, enabled) },
			onToggleAutoDownload = viewModel::setCategoryAutoDownload,
			onDelete = { cat -> viewModel.deleteCategory(cat.id) },
			onDismiss = { showManageCategoriesSheet = false },
		)
	}
}

@Composable
private fun ManageCategoriesModalSheet(
	categories: List<FavouriteCategory>,
	categoryCounts: Map<Long, Int>,
	onCreateNew: () -> Unit,
	onRename: (FavouriteCategory, String) -> Unit,
	onMoveUp: (FavouriteCategory) -> Unit,
	onMoveDown: (FavouriteCategory) -> Unit,
	onToggleVisible: (FavouriteCategory, Boolean) -> Unit,
	onToggleTracking: (FavouriteCategory, Boolean) -> Unit,
	onToggleAutoDownload: (FavouriteCategory, Boolean) -> Unit,
	onDelete: (FavouriteCategory) -> Unit,
	onDismiss: () -> Unit,
) {
	var renamingCategory by remember { mutableStateOf<FavouriteCategory?>(null) }
	var renameText by rememberSaveable { mutableStateOf("") }
	var deletingCategory by remember { mutableStateOf<FavouriteCategory?>(null) }

	NemuriCenteredDialog(
		title = "Manage Categories",
		subtitle = "${categories.size} categories configured",
		onDismiss = onDismiss,
		footer = {
			Button(
				onClick = onCreateNew,
				colors = ButtonDefaults.buttonColors(
					containerColor = NemuriTheme.colors.cyan,
					contentColor = NemuriTheme.colors.onCyan,
				),
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
				Spacer(modifier = Modifier.width(6.dp))
				Text("Create New Category", fontWeight = FontWeight.Bold)
			}
		},
	) {
		if (categories.isEmpty()) {
			Text(
				text = "No custom categories yet. Create one below to organize your library.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
				modifier = Modifier.padding(vertical = 12.dp),
			)
		} else {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(max = 420.dp)
					.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				categories.forEachIndexed { index, cat ->
					val cardShape = NemuriTheme.shape(14.dp)
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = cardShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier.fillMaxWidth(),
					) {
						Column(
							modifier = Modifier.padding(10.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = cat.title,
										style = MaterialTheme.typography.titleSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									Text(
										text = "${categoryCounts[cat.id] ?: 0} titles",
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.textSecondary,
									)
								}
								IconButton(
									onClick = { onMoveUp(cat) },
									enabled = index > 0,
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.ArrowUpward,
										contentDescription = "Move up",
										tint = if (index > 0) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textSecondary.copy(alpha = 0.35f),
										modifier = Modifier.size(17.dp),
									)
								}
								IconButton(
									onClick = { onMoveDown(cat) },
									enabled = index < categories.lastIndex,
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.ArrowDownward,
										contentDescription = "Move down",
										tint = if (index < categories.lastIndex) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textSecondary.copy(alpha = 0.35f),
										modifier = Modifier.size(17.dp),
									)
								}
								IconButton(
									onClick = {
										renameText = cat.title
										renamingCategory = cat
									},
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.Edit,
										contentDescription = "Rename",
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(17.dp),
									)
								}
								IconButton(
									onClick = { deletingCategory = cat },
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.DeleteOutline,
										contentDescription = "Delete",
										tint = NemuriTheme.colors.danger,
										modifier = Modifier.size(17.dp),
									)
								}
							}
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.horizontalScroll(rememberScrollState()),
								horizontalArrangement = Arrangement.spacedBy(6.dp),
							) {
								CategoryOptionToggleChip(
									label = "Visible",
									selected = cat.isVisibleInLibrary,
									onClick = { onToggleVisible(cat, !cat.isVisibleInLibrary) },
								)
								CategoryOptionToggleChip(
									label = "Track Updates",
									selected = cat.isTrackingEnabled,
									onClick = { onToggleTracking(cat, !cat.isTrackingEnabled) },
								)
								CategoryOptionToggleChip(
									label = "Auto-Download",
									selected = cat.isNewChaptersDownloadEnabled,
									onClick = { onToggleAutoDownload(cat, !cat.isNewChaptersDownloadEnabled) },
								)
							}
						}
					}
				}
			}
		}
	}

	renamingCategory?.let { target ->
		NemuriCenteredDialog(
			title = "Rename Category",
			subtitle = "Enter a new name for \"${target.title}\"",
			onDismiss = { renamingCategory = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { renamingCategory = null }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							onRename(target, renameText)
							renamingCategory = null
						},
						enabled = renameText.isNotBlank() && renameText.trim() != target.title,
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
					) {
						Text("Save", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {
			OutlinedTextField(
				value = renameText,
				onValueChange = { renameText = it },
				label = { Text("Category name") },
				singleLine = true,
				modifier = Modifier.fillMaxWidth(),
			)
		}
	}

	deletingCategory?.let { target ->
		NemuriCenteredDialog(
			title = "Delete \"${target.title}\"?",
			subtitle = "Library category",
			onDismiss = { deletingCategory = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { deletingCategory = null }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							onDelete(target)
							deletingCategory = null
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.danger,
							contentColor = MaterialTheme.colorScheme.onError,
						),
					) {
						Text("Delete", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {
			Text(
				text = "This removes the category label. Manga inside will stay in your library.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
	}
}

@Composable
private fun CategoryOptionToggleChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.card,
		shape = pillShape,
		border = BorderStroke(
			1.dp,
			if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
		),
		modifier = Modifier
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
				fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
			)
		}
	}
}

@Composable
private fun ContextualBarAction(
	icon: ImageVector,
	label: String,
	tint: Color = NemuriTheme.colors.textPrimary,
	onClick: () -> Unit,
) {
	Column(
		modifier = Modifier
			.clip(NemuriTheme.shape(14.dp))
			.clickable(onClick = onClick)
			.padding(horizontal = 10.dp, vertical = 6.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(2.dp),
	) {
		Icon(
			imageVector = icon,
			contentDescription = label,
			tint = tint,
			modifier = Modifier.size(20.dp),
		)
		Text(
			text = label,
			style = MaterialTheme.typography.labelSmall,
			color = tint,
			maxLines = 1,
			softWrap = false,
		)
	}
}

@Composable
private fun LibraryCategoryPill(
	label: String,
	count: Int?,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.card,
		shape = pillShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				pillShape,
			)
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(5.dp),
		) {
			Text(
				text = label,
				style = MaterialTheme.typography.labelMedium,
				fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
				color = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.textPrimary,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (count != null) {
				Surface(
					color = if (selected) {
						NemuriTheme.colors.onCyan.copy(alpha = 0.20f)
					} else {
						NemuriTheme.colors.secondaryContainer
					},
					shape = pillShape,
				) {
					Text(
						text = count.toString(),
						style = MaterialTheme.typography.labelSmall,
						fontSize = 10.sp,
						fontWeight = FontWeight.Bold,
						color = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.secondary,
						maxLines = 1,
						modifier = Modifier.padding(horizontal = 5.dp, vertical = 0.5.dp),
					)
				}
			}
		}
	}
}

@Composable
private fun LibraryStatusChip(
	label: String,
	dotColor: Color?,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val activeTint = dotColor ?: NemuriTheme.colors.cyan
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) activeTint.copy(alpha = 0.16f) else Color.Transparent,
		shape = pillShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) activeTint else NemuriTheme.colors.border.copy(alpha = 0.85f),
				pillShape,
			)
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(5.dp),
		) {
			if (dotColor != null) {
				Box(
					modifier = Modifier
						.size(6.5.dp)
						.background(dotColor, NemuriTheme.shapes.pillOrSquare),
				)
			}
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
				color = if (selected) activeTint else NemuriTheme.colors.textSecondary,
				maxLines = 1,
				softWrap = false,
			)
		}
	}
}

@Composable
private fun LibraryChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = pillShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				pillShape,
			)
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Text(
			text = label,
			style = MaterialTheme.typography.labelMedium,
			color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
		)
	}
}

@Composable
private fun LibrarySheetCompactRow(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val rowShape = NemuriTheme.shape(12.dp)
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = rowShape,
		modifier = Modifier
			.fillMaxWidth()
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				rowShape,
			)
			.clip(rowShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.SpaceBetween,
		) {
			Text(
				text = label,
				style = MaterialTheme.typography.titleSmall,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
			)
			if (selected) {
				Icon(Icons.Default.Check, null, tint = NemuriTheme.colors.cyan, modifier = Modifier.size(18.dp))
			}
		}
	}
}

@Composable
private fun LibraryBadgeToggleRow(
	title: String,
	subtitle: String,
	checked: Boolean,
	onCheckedChange: (Boolean) -> Unit,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.clip(NemuriTheme.shape(10.dp))
			.clickable { onCheckedChange(!checked) }
			.padding(vertical = 2.dp),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
			Text(
				text = title,
				style = MaterialTheme.typography.bodyMedium,
				fontWeight = FontWeight.Medium,
				color = NemuriTheme.colors.textPrimary,
			)
			Text(
				text = subtitle,
				style = MaterialTheme.typography.labelSmall,
				color = NemuriTheme.colors.textMuted,
			)
		}
		Switch(
			checked = checked,
			onCheckedChange = onCheckedChange,
			colors = SwitchDefaults.colors(
				checkedThumbColor = NemuriTheme.colors.onCyan,
				checkedTrackColor = NemuriTheme.colors.cyan,
			),
		)
	}
}

@Composable
private fun CardStyleDiagramCanvas(
	style: MangaCardStyle,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val accent = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary
	val frame = if (selected) NemuriTheme.colors.cyan.copy(alpha = 0.55f) else NemuriTheme.colors.border
	Canvas(modifier = modifier) {
		val stroke = Stroke(width = 1.4.dp.toPx())
		when (style) {
			MangaCardStyle.COMPACT -> {
				val w = size.width * 0.62f
				val h = size.height * 0.90f
				val left = (size.width - w) * 0.5f
				val top = (size.height - h) * 0.5f
				drawRoundRect(frame, Offset(left, top), Size(w, h), CornerRadius(4.dp.toPx()), stroke)
				drawRoundRect(
					color = accent.copy(alpha = 0.45f),
					topLeft = Offset(left + 3.dp.toPx(), top + h * 0.68f),
					size = Size(w - 6.dp.toPx(), h * 0.22f),
					cornerRadius = CornerRadius(2.dp.toPx()),
				)
			}
			MangaCardStyle.COMFORTABLE -> {
				val w = size.width * 0.60f
				val coverH = size.height * 0.68f
				val left = (size.width - w) * 0.5f
				drawRoundRect(frame, Offset(left, size.height * 0.04f), Size(w, coverH), CornerRadius(4.dp.toPx()), stroke)
				drawRoundRect(
					color = accent,
					topLeft = Offset(left, size.height * 0.80f),
					size = Size(w * 0.90f, 3.dp.toPx()),
					cornerRadius = CornerRadius(1.5.dp.toPx()),
				)
				drawRoundRect(
					color = accent.copy(alpha = 0.55f),
					topLeft = Offset(left, size.height * 0.90f),
					size = Size(w * 0.62f, 2.5.dp.toPx()),
					cornerRadius = CornerRadius(1.5.dp.toPx()),
				)
			}
			MangaCardStyle.DETAILED_LIST -> {
				val rowH = size.height * 0.40f
				listOf(size.height * 0.06f, size.height * 0.54f).forEach { y ->
					drawRoundRect(frame, Offset(0f, y), Size(size.width, rowH), CornerRadius(3.dp.toPx()), stroke)
					val thumbW = rowH * 0.68f
					drawRoundRect(
						color = accent.copy(alpha = 0.45f),
						topLeft = Offset(3.dp.toPx(), y + 2.5.dp.toPx()),
						size = Size(thumbW, rowH - 5.dp.toPx()),
						cornerRadius = CornerRadius(2.dp.toPx()),
					)
					drawRoundRect(
						color = accent,
						topLeft = Offset(thumbW + 7.dp.toPx(), y + rowH * 0.30f),
						size = Size(size.width - thumbW - 11.dp.toPx(), 2.5.dp.toPx()),
						cornerRadius = CornerRadius(1.2.dp.toPx()),
					)
				}
			}
		}
	}
}

@Composable
private fun AspectRatioDiagramCanvas(
	ratio: CoverAspectRatio,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val accent = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary
	Canvas(modifier = modifier) {
		val h = size.height * 0.90f
		val w = (h * ratio.ratio).coerceAtMost(size.width * 0.94f)
		val left = (size.width - w) * 0.5f
		val top = (size.height - h) * 0.5f
		drawRoundRect(
			color = accent.copy(alpha = 0.22f),
			topLeft = Offset(left, top),
			size = Size(w, h),
			cornerRadius = CornerRadius(3.dp.toPx()),
		)
		drawRoundRect(
			color = accent,
			topLeft = Offset(left, top),
			size = Size(w, h),
			cornerRadius = CornerRadius(3.dp.toPx()),
			style = Stroke(width = 1.4.dp.toPx()),
		)
	}
}

@Composable
private fun GutterDensityDiagramCanvas(
	density: GridGutterDensity,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val accent = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary
	Canvas(modifier = modifier) {
		val gap = when (density) {
			GridGutterDensity.COMPACT -> 2.dp.toPx()
			GridGutterDensity.STANDARD -> 4.5.dp.toPx()
			GridGutterDensity.RELAXED -> 7.dp.toPx()
		}
		val pad = gap * 0.7f
		val cellW = (size.width - pad * 2f - gap) * 0.5f
		val cellH = (size.height - pad * 2f - gap) * 0.5f
		for (r in 0..1) {
			for (c in 0..1) {
				val x = pad + c * (cellW + gap)
				val y = pad + r * (cellH + gap)
				drawRoundRect(
					color = accent.copy(alpha = if (selected) 0.45f else 0.25f),
					topLeft = Offset(x, y),
					size = Size(cellW, cellH),
					cornerRadius = CornerRadius(2.dp.toPx()),
				)
				drawRoundRect(
					color = accent,
					topLeft = Offset(x, y),
					size = Size(cellW, cellH),
					cornerRadius = CornerRadius(2.dp.toPx()),
					style = Stroke(width = 1.1.dp.toPx()),
				)
			}
		}
	}
}

@Composable
private fun LibraryGlobalSearchFooterPill(
	query: String,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	val accent = MaterialTheme.colorScheme.primary
	Box(
		modifier = Modifier
			.fillMaxWidth()
			.padding(top = 6.dp, bottom = 4.dp),
		contentAlignment = Alignment.Center,
	) {
			val hapticsContext = androidx.compose.ui.platform.LocalContext.current
			Surface(
			color = accent.copy(alpha = 0.14f),
			shape = pillShape,
			border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
			modifier = Modifier
				.clip(pillShape)
				.clickable {
					org.nemuri.app.core.os.NemuriHaptics.click(hapticsContext)
					onClick()
				},
		) {
			Row(
				modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Icon(
					imageVector = Icons.Rounded.Public,
					contentDescription = null,
					tint = accent,
					modifier = Modifier.size(18.dp),
				)
				Text(
					text = "Search \"$query\" across all installed catalogues",
					style = MaterialTheme.typography.labelLarge,
					color = accent,
					maxLines = 1,
					overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
					modifier = Modifier.weight(1f, fill = false),
				)
				Icon(
					imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
					contentDescription = null,
					tint = accent,
					modifier = Modifier.size(16.dp),
				)
			}
		}
	}
}
