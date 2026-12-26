package org.nemuri.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Public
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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


import org.koitharu.kotatsu.core.prefs.AppSettings
import org.nemuri.app.ui.components.LayoutStudioPrefs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryModalsAndSheets(
	uiState: LibraryUiState,
	effectiveCardStyle: MangaCardStyle,
	isLandscape: Boolean,
	gridColumns: Int,
	layoutPrefs: LayoutStudioPrefs,
	appSettings: AppSettings,
	viewModel: LibraryViewModel,
	showDisplaySheet: Boolean,
	onDismissDisplaySheet: () -> Unit,
	showCategoryPickerSheet: Boolean,
	onDismissCategoryPickerSheet: () -> Unit,
	showManageCategoriesSheet: Boolean,
	onDismissManageCategoriesSheet: () -> Unit,
	showCreateCategoryDialog: Boolean,
	onShowCreateCategoryDialog: () -> Unit,
	onDismissCreateCategoryDialog: () -> Unit,
	newCategoryName: String,
	onNewCategoryNameChange: (String) -> Unit,
	showConfirmMarkUnreadDialog: Boolean,
	onDismissConfirmMarkUnreadDialog: () -> Unit,
	showConfirmDeleteCategoryDialog: Boolean,
	onShowConfirmDeleteCategoryDialog: () -> Unit,
	onDismissConfirmDeleteCategoryDialog: () -> Unit,
) {
	if (showDisplaySheet) {
		val isVisualDiagram = layoutPrefs.selectionMenuStyle == SelectionMenuStyle.VISUAL_DIAGRAM
		NemuriModalSheet(
			title = "Library Display",
			subtitle = "${uiState.items.size} title(s) • ${effectiveCardStyle.label}",
			onDismiss = { onDismissDisplaySheet() },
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
								onDismissDisplaySheet()
								onShowConfirmDeleteCategoryDialog()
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
			onDismiss = { onDismissCategoryPickerSheet() },
			footer = {
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					val chosenCategoryIds = checkedCategories.filterValues { it }.keys.toSet()
					if (chosenCategoryIds.isNotEmpty()) {
						Button(
							onClick = {
								viewModel.addSelectedToCategories(chosenCategoryIds)
								onDismissCategoryPickerSheet()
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
							onDismissCategoryPickerSheet()
							onNewCategoryNameChange("")
							onShowCreateCategoryDialog()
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
			onDismiss = { onDismissCreateCategoryDialog() },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { onDismissCreateCategoryDialog() }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							viewModel.createCategory(newCategoryName)
							onDismissCreateCategoryDialog()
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
				onValueChange = onNewCategoryNameChange,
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
			onDismiss = { onDismissConfirmMarkUnreadDialog() },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { onDismissConfirmMarkUnreadDialog() }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							onDismissConfirmMarkUnreadDialog()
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
			onDismiss = { onDismissConfirmDeleteCategoryDialog() },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { onDismissConfirmDeleteCategoryDialog() }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							onDismissConfirmDeleteCategoryDialog()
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
				onDismissManageCategoriesSheet()
				onNewCategoryNameChange("")
				onShowCreateCategoryDialog()
			},
			onRename = viewModel::renameCategory,
			onMoveUp = { cat -> viewModel.moveCategory(cat.id, -1) },
			onMoveDown = { cat -> viewModel.moveCategory(cat.id, 1) },
			onToggleVisible = { cat, visible -> viewModel.setCategoryVisibleInLibrary(cat.id, visible) },
			onToggleTracking = { cat, enabled -> viewModel.setCategoryTracking(cat.id, enabled) },
			onToggleAutoDownload = viewModel::setCategoryAutoDownload,
			onDelete = { cat -> viewModel.deleteCategory(cat.id) },
			onDismiss = { onDismissManageCategoriesSheet() },
		)
	}

}
