package org.nemuri.app.ui.details

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isBroken
import org.koitharu.kotatsu.core.model.isLocal
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.core.prefs.DetailsUiMode
import org.koitharu.kotatsu.core.prefs.DuplicateWinnerStrategy
import org.koitharu.kotatsu.core.prefs.TriStateOption
import org.koitharu.kotatsu.favourites.domain.TitleSignatureParser
import org.koitharu.kotatsu.parsers.model.Manga
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import org.nemuri.app.browser.CloudFlareActivity
import org.nemuri.app.browser.NemuriBrowserActivity
import org.nemuri.app.browser.isLikelyChallengeErrorMessage
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.reader.ReaderActivity
import org.nemuri.app.ui.components.DismissKeyboardOnScroll
import org.nemuri.app.ui.components.LocalLayoutStudioPrefs
import org.nemuri.app.ui.components.MangaCompactGridCard
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriErrorState
import org.nemuri.app.ui.components.NemuriListNavigationOverlay
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.SnappingSwipeRow
import org.nemuri.app.ui.components.listDragRangeSelect
import org.nemuri.app.ui.components.rememberNemuriScrollAdapter
import org.nemuri.app.ui.components.rememberPushScreenBottomPadding
import org.nemuri.app.ui.components.rememberSyncedTextField
import org.nemuri.app.ui.theme.NemuriTheme


@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun MangaDetailsModalsAndSheets(
	uiState: MangaDetailsUiState,
	resonanceUiState: DetailsResonanceModalState,
	codexUiState: DetailsCodexModalState,
	loadedManga: Manga?,
	viewModel: MangaDetailsViewModel,
	chapterMenuTarget: ChapterRowItem?,
	onDismissChapterMenu: () -> Unit,
	pendingDeleteDownloadChapter: ChapterRowItem?,
	onDismissPendingDeleteDownload: () -> Unit,
	showCategorySheet: Boolean,
	onDismissCategorySheet: () -> Unit,
	onShowCreateCategoryDialog: () -> Unit,
	showTrackerDialog: Boolean,
	onDismissTrackerDialog: () -> Unit,
	showCoverLightbox: Boolean,
	onDismissCoverLightbox: () -> Unit,
	showResonanceDialog: Boolean,
	onDismissResonanceDialog: () -> Unit,
	showTitleActionsDialog: Boolean,
	onDismissTitleActionsDialog: () -> Unit,
	showAltTitlesSheet: Boolean,
	onShowAltTitlesSheet: () -> Unit,
	onDismissAltTitlesSheet: () -> Unit,
	showWhereWasIDialog: Boolean,
	onDismissWhereWasIDialog: () -> Unit,
	showDownloadSheet: Boolean,
	onDismissDownloadSheet: () -> Unit,
	onShowConfirmDeleteAllDownloads: () -> Unit,
	showConfirmDeleteAllDownloads: Boolean,
	onDismissConfirmDeleteAllDownloads: () -> Unit,
	showChaptersFilterSheet: Boolean,
	onDismissChaptersFilterSheet: () -> Unit,
	showDisplayOptionsSheet: Boolean,
	onDismissDisplayOptionsSheet: () -> Unit,
	showStatsSheet: Boolean,
	onDismissStatsSheet: () -> Unit,
	showCreateCategoryDialog: Boolean,
	onDismissCreateCategoryDialog: () -> Unit,
	newCategoryName: String,
	onNewCategoryNameChange: (String) -> Unit,
	pendingNsfwLaunch: PendingNsfwLaunch?,
	onDismissPendingNsfwLaunch: () -> Unit,
	onCopyTextWithFeedback: (String, String, String) -> Unit,
	onLaunchReaderSession: (Manga, Long?, Boolean) -> Unit,
	onOpenDetails: (Manga) -> Unit,
	onOpenGlobalSearch: (String) -> Unit,
	onOpenMigrate: (Long) -> Unit,
	onOpenTrackerSettings: () -> Unit,
	onOpenAiSettings: () -> Unit,
	onDetailsUiModeChange: (DetailsUiMode) -> Unit,
) {
	val context = LocalContext.current
	val coroutineScope = rememberCoroutineScope()
	// Centered Chapter Context Menu Dialog
	val menuChapter = chapterMenuTarget
	if (menuChapter != null) {
		val chapterNumLabel = menuChapter.chapter.number.takeIf { it >= 0f }?.let { num ->
			if (num % 1f == 0f) num.toInt().toString() else num.toString()
		} ?: menuChapter.title
		val previousAndCurrentCount = remember(menuChapter.chapter.id, uiState.chapters) {
			viewModel.countChapterAndPrevious(menuChapter.chapter)
		}
		val isSingleMarkedRead = menuChapter.isRead || menuChapter.isCurrent
		NemuriCenteredDialog(
			title = "Chapter $chapterNumLabel Actions",
			subtitle = menuChapter.title.takeUnless { it == "Chapter $chapterNumLabel" } ?: menuChapter.subtitle.ifBlank { null },
			onDismiss = { onDismissChapterMenu() },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.End,
				) {
					TextButton(onClick = { onDismissChapterMenu() }) {
						Text("Close", color = NemuriTheme.colors.textMuted)
					}
				}
			},
		) {
			Column(
				modifier = Modifier.fillMaxWidth(),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				SheetActionRow(
					icon = Icons.Default.DoneAll,
					label = "Mark This & All Previous as Read ($previousAndCurrentCount)",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.markChapterAndPrevious(menuChapter.chapter, markAsRead = true)
						onDismissChapterMenu()
					},
				)
				SheetActionRow(
					icon = Icons.Default.RadioButtonUnchecked,
					label = "Mark This & All Previous as Unread ($previousAndCurrentCount)",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.markChapterAndPrevious(menuChapter.chapter, markAsRead = false)
						onDismissChapterMenu()
					},
				)
				SheetActionRow(
					icon = if (isSingleMarkedRead) Icons.Default.VisibilityOff else Icons.Default.Visibility,
					label = if (isSingleMarkedRead) "Mark Single Chapter Unread" else "Mark Single Chapter Read",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.toggleChapterRead(menuChapter)
						onDismissChapterMenu()
					},
				)
				if (!uiState.isLocalOnly && !menuChapter.isDownloaded) {
					SheetActionRow(
						icon = Icons.Default.Download,
						label = "Download Chapter",
						onClick = {
							NemuriHaptics.click(context)
							viewModel.downloadChapters(listOf(menuChapter.chapter.id))
							onDismissChapterMenu()
						},
					)
				}
				if (menuChapter.isDownloaded) {
					SheetActionRow(
						icon = Icons.Default.DeleteOutline,
						label = "Delete Downloaded Chapter",
						tint = NemuriTheme.colors.danger,
						onClick = {
							NemuriHaptics.heavyClick(context)
							viewModel.deleteDownloadedChapters(setOf(menuChapter.chapter.id))
							onDismissChapterMenu()
						},
					)
				}
				SheetActionRow(
					icon = Icons.Default.SelectAll,
					label = "Select Multiple Chapters",
					onClick = {
						viewModel.toggleChapterSelection(menuChapter.chapter.id)
						onDismissChapterMenu()
					},
				)
				if (!uiState.isLocalOnly && uiState.manga != null) {
					SheetActionRow(
						icon = Icons.Rounded.Public,
						label = "Open in WebView",
						onClick = {
							val target = menuChapter.chapter
							val m = uiState.manga
							onDismissChapterMenu()
							coroutineScope.launch {
								val url = viewModel.resolveChapterBrowserUrl(target)
								if (!url.isNullOrBlank()) {
									runCatching {
										context.startActivity(
											AppRouter.browserIntent(context, url, m.source, menuChapter.title),
										)
									}
								}
							}
						},
					)
				}
			}
		}
	}

	// Centered Library Categories Dialog
	if (showCategorySheet) {
		LibraryCategoriesDialog(
			title = uiState.title,
			categories = uiState.allCategories,
			memberCategoryIds = uiState.memberCategoryIds,
			isInLibrary = uiState.isInLibrary,
			isQuickAddEnabled = uiState.isFavouritesQuickAddEnabled,
			onToggleCategory = viewModel::toggleCategoryMembership,
			onToggleQuickAdd = viewModel::setFavouritesQuickAddEnabled,
			onNewCategory = {
				onNewCategoryNameChange("")
				onShowCreateCategoryDialog()
			},
			onRemoveFromLibrary = {
				viewModel.quickToggleLibrary()
				onDismissCategorySheet()
			},
			onDismiss = { onDismissCategorySheet() },
		)
	}

	// Centered Tracker & Reverse-Sync Dialog
	if (showTrackerDialog) {
		TrackerManageDialog(
			mangaTitle = uiState.title,
			connectedTrackers = uiState.connectedTrackers,
			linkedTrackers = uiState.linkedTrackers,
			isSyncing = uiState.isSyncingTrackers,
			onSyncProgressFromTrackers = viewModel::syncProgressFromTrackers,
			onUpdateProgress = viewModel::updateTrackerProgress,
			onUnlink = viewModel::unlinkTracker,
			onSearchTracker = viewModel::searchTracker,
			onLinkTracker = viewModel::linkTracker,
			onOpenTrackerSettings = {
				onDismissTrackerDialog()
				onOpenTrackerSettings()
			},
			onDismiss = { onDismissTrackerDialog() },
		)
	}

	if (showCoverLightbox && (!uiState.coverUrl.isNullOrBlank() || !uiState.backdropUrl.isNullOrBlank())) {
		CoverLightboxDialog(
			title = uiState.title,
			coverUrl = uiState.coverUrl,
			backdropUrl = uiState.backdropUrl,
			loadHeroCover = viewModel::loadHeroCover,
			onRestore2x = viewModel::restoreCover2x,
			onSaveToGallery = viewModel::saveCoverToGallery,
			onSetAsLibraryCover = viewModel::setCoverAsLibraryCover,
			onDismiss = { onDismissCoverLightbox() },
		)
	}

	if (showResonanceDialog) {
		StoryResonanceDialog(
			mangaTitle = uiState.title,
			resonance = resonanceUiState.result,
			isLoading = resonanceUiState.isLoading,
			onRefresh = { viewModel.loadStoryResonance(forceRefresh = true) },
			onOpenParallel = { parallelManga ->
				onDismissResonanceDialog()
				onOpenDetails(parallelManga)
			},
			onDismiss = { onDismissResonanceDialog() },
		)
	}

	if (showTitleActionsDialog) {
		val rowShape = NemuriTheme.shapes.tileShape
		NemuriCenteredDialog(
			title = "Title Actions",
			subtitle = uiState.title,
			onDismiss = { onDismissTitleActionsDialog() },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.End,
				) {
					TextButton(onClick = { onDismissTitleActionsDialog() }) {
						Text("Close", color = NemuriTheme.colors.textMuted)
					}
				}
			},
		) {
			Column(
				modifier = Modifier.fillMaxWidth(),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = rowShape,
					modifier = Modifier
						.fillMaxWidth()
						.clip(rowShape)
						.clickable {
							NemuriHaptics.click(context)
							onDismissTitleActionsDialog()
							onOpenGlobalSearch(uiState.title)
						},
				) {
					Row(
						modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						Icon(
							imageVector = Icons.Default.Search,
							contentDescription = null,
							tint = MaterialTheme.colorScheme.primary,
							modifier = Modifier.size(18.dp),
						)
						Text(
							text = "Search Across All Catalogues",
							style = MaterialTheme.typography.bodyMedium,
							fontWeight = FontWeight.Medium,
							color = NemuriTheme.colors.textPrimary,
						)
					}
				}
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = rowShape,
					modifier = Modifier
						.fillMaxWidth()
						.clip(rowShape)
						.clickable {
							NemuriHaptics.click(context)
							onDismissTitleActionsDialog()
							onOpenMigrate(uiState.mangaId)
						},
				) {
					Row(
						modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						Icon(
							imageVector = Icons.Default.SwapHoriz,
							contentDescription = null,
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(18.dp),
						)
						Text(
							text = "ReSource / Compare Sources",
							style = MaterialTheme.typography.bodyMedium,
							fontWeight = FontWeight.Medium,
							color = NemuriTheme.colors.textPrimary,
						)
					}
				}
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = rowShape,
					modifier = Modifier
						.fillMaxWidth()
						.clip(rowShape)
						.clickable {
							NemuriHaptics.click(context)
							onDismissTitleActionsDialog()
							onShowAltTitlesSheet()
						},
				) {
					Row(
						modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						Icon(
							imageVector = Icons.Default.SwapVert,
							contentDescription = null,
							tint = NemuriTheme.colors.healthy,
							modifier = Modifier.size(18.dp),
						)
						Text(
							text = "Alternative Titles & Display Name",
							style = MaterialTheme.typography.bodyMedium,
							fontWeight = FontWeight.Medium,
							color = NemuriTheme.colors.textPrimary,
						)
					}
				}
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = rowShape,
					modifier = Modifier
						.fillMaxWidth()
						.clip(rowShape)
						.clickable {
							onDismissTitleActionsDialog()
							onCopyTextWithFeedback("Manga title", uiState.title, "Copied title to clipboard")
						},
				) {
					Row(
						modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						Icon(
							imageVector = Icons.Default.ContentCopy,
							contentDescription = null,
							tint = NemuriTheme.colors.textSecondary,
							modifier = Modifier.size(18.dp),
						)
						Text(
							text = "Copy Title to Clipboard",
							style = MaterialTheme.typography.bodyMedium,
							fontWeight = FontWeight.Medium,
							color = NemuriTheme.colors.textPrimary,
						)
					}
				}
				if (uiState.hasCustomCoverOverride) {
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = rowShape,
						modifier = Modifier
							.fillMaxWidth()
							.clip(rowShape)
							.clickable {
								NemuriHaptics.click(context)
								onDismissTitleActionsDialog()
								viewModel.resetCustomCoverOverride()
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(12.dp),
						) {
							Icon(
								imageVector = Icons.Default.Restore,
								contentDescription = null,
								tint = NemuriTheme.colors.amber,
								modifier = Modifier.size(18.dp),
							)
							Text(
								text = "Reset Custom Cover to Default",
								style = MaterialTheme.typography.bodyMedium,
								fontWeight = FontWeight.Medium,
								color = NemuriTheme.colors.textPrimary,
							)
						}
					}
				}
			}
		}
	}

	if (showAltTitlesSheet) {
		ManageAltTitlesSheet(
			uiState = uiState,
			onDismiss = onDismissAltTitlesSheet,
			onFetchSmartAliases = viewModel::fetchSmartAliasesNow,
			onAddCustomAltTitle = viewModel::addCustomAltTitle,
			onRemoveAltTitle = viewModel::removeAltTitle,
			onSetPreferredTitle = viewModel::setPreferredDisplayTitle,
			onSearchAlias = onOpenGlobalSearch,
		)
	}

	if (showWhereWasIDialog) {
		WhereWasIDialog(
			mangaTitle = uiState.title,
			recap = uiState.aiRecap,
			recapDepth = uiState.recapDepth,
			engineBadgeLabel = uiState.recapEngineBadgeLabel,
			isGeneratingRecap = uiState.isGeneratingRecap,
			codexContext = codexUiState.context,
			codexAnswer = codexUiState.answer,
			isCodexLoading = codexUiState.isLoading,
			isCachedInstant = uiState.isRecapCachedInstant,
			onSelectDepthAndGenerate = { depth, quarantineLocked, focusQuery, forceRefresh ->
				viewModel.setRecapDepth(
					depth = depth,
					quarantineLocked = quarantineLocked,
					focusQuery = focusQuery,
					forceRefresh = forceRefresh,
				)
			},
			onLoadCodexContext = { quarantineLocked ->
				viewModel.openCharacterCodex(quarantineLocked = quarantineLocked)
			},
			onAskCodex = { query, quarantineLocked ->
				viewModel.askCharacterCodex(query = query, quarantineLocked = quarantineLocked)
			},
			onOpenAiSettings = {
				onDismissWhereWasIDialog()
				onOpenAiSettings()
			},
			onDismiss = { onDismissWhereWasIDialog() },
		)
	}

	if (showConfirmDeleteAllDownloads) {
		NemuriCenteredDialog(
			title = "Delete Downloaded Chapters?",
			subtitle = "${uiState.downloadedCount} offline chapter(s)",
			onDismiss = { onDismissConfirmDeleteAllDownloads() },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { onDismissConfirmDeleteAllDownloads() }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							NemuriHaptics.heavyClick(context)
							val allDlIds = uiState.chapters
								.filter { it.isDownloaded }
								.mapTo(HashSet()) { it.chapter.id }
							viewModel.deleteDownloadedChapters(allDlIds)
							onDismissConfirmDeleteAllDownloads()
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.danger,
							contentColor = MaterialTheme.colorScheme.onError,
						),
					) {
						Text("Delete All", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {
			Text(
				text = "Remove all ${uiState.downloadedCount} offline chapter(s) from local storage? Your reading progress and library entry remain intact.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
	}

	// Download Sheet
	if (showDownloadSheet) {
		NemuriModalSheet(
			title = "Download Chapters",
			subtitle = "${uiState.totalBranchChapters} in current list",
			onDismiss = { onDismissDownloadSheet() },
		) {
			Column(
				modifier = Modifier.padding(vertical = 8.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				SheetActionRow(
					icon = Icons.Default.Download,
					label = "Download next unread chapter",
					onClick = {
						viewModel.downloadNextChapters(1)
						onDismissDownloadSheet()
					},
				)
				SheetActionRow(
					icon = Icons.Default.Download,
					label = "Download next 5 chapters",
					onClick = {
						viewModel.downloadNextChapters(5)
						onDismissDownloadSheet()
					},
				)
				SheetActionRow(
					icon = Icons.Default.DoneAll,
					label = "Download all unread chapters",
					onClick = {
						viewModel.downloadUnreadChapters()
						onDismissDownloadSheet()
					},
				)
				SheetActionRow(
					icon = Icons.Default.Download,
					label = "Download all chapters",
					onClick = {
						viewModel.downloadChapters(null)
						onDismissDownloadSheet()
					},
				)
				if (uiState.downloadedCount > 0) {
					HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(vertical = 4.dp))
					SheetActionRow(
						icon = Icons.Default.DeleteOutline,
						label = "Delete all downloaded chapters (${uiState.downloadedCount})",
						tint = NemuriTheme.colors.danger,
						onClick = {
							onDismissDownloadSheet()
							onShowConfirmDeleteAllDownloads()
						},
					)
				}
			}
		}
	}

	// Sort & Filter Chapters Sheet
	if (showChaptersFilterSheet) {
		NemuriModalSheet(
			title = "Chapters Display",
			onDismiss = { onDismissChaptersFilterSheet() },
		) {
			val tileShape = NemuriTheme.shapes.tileShape
			val pillShape = NemuriTheme.shapes.pillOrSquare
			Column(
				modifier = Modifier
					.verticalScroll(rememberScrollState())
					.padding(vertical = 8.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Text("Reverse chapter order", style = MaterialTheme.typography.bodyLarge, color = NemuriTheme.colors.textPrimary)
					Switch(
						checked = uiState.isReversed,
						onCheckedChange = { viewModel.toggleChaptersReversed() },
						colors = SwitchDefaults.colors(checkedThumbColor = NemuriTheme.colors.onCyan, checkedTrackColor = NemuriTheme.colors.cyan),
					)
				}
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Text("Downloaded chapters only", style = MaterialTheme.typography.bodyLarge, color = NemuriTheme.colors.textPrimary)
					Switch(
						checked = uiState.downloadedOnly,
						onCheckedChange = { viewModel.toggleDownloadedOnly() },
						colors = SwitchDefaults.colors(checkedThumbColor = NemuriTheme.colors.onCyan, checkedTrackColor = NemuriTheme.colors.cyan),
					)
				}
				if (uiState.branches.size > 1) {
					HorizontalDivider(color = NemuriTheme.colors.border)
					Text(
						text = "SCANLATOR / GROUP",
						style = MaterialTheme.typography.labelMedium,
						fontSize = 12.sp,
						fontWeight = FontWeight.SemiBold,
						letterSpacing = 0.8.sp,
						color = MaterialTheme.colorScheme.primary,
					)
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState()),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						uiState.branches.forEach { option ->
							val selected = option.branch == uiState.selectedBranch
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = pillShape,
								border = BorderStroke(
									1.dp,
									if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.height(36.dp)
									.clip(pillShape)
									.clickable { viewModel.selectBranch(option.branch) },
							) {
								Box(
									contentAlignment = Alignment.Center,
									modifier = Modifier
										.fillMaxHeight()
										.padding(horizontal = 12.dp),
								) {
									Text(
										text = "${option.label} (${option.chaptersCount})",
										style = MaterialTheme.typography.labelMedium,
										color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										maxLines = 1,
									)
								}
							}
						}
					}
				}
				HorizontalDivider(color = NemuriTheme.colors.border)
				Text(
					text = "SORT BY",
					style = MaterialTheme.typography.labelMedium,
					fontSize = 12.sp,
					fontWeight = FontWeight.SemiBold,
					letterSpacing = 0.8.sp,
					color = MaterialTheme.colorScheme.primary,
				)
				listOf(
					ChaptersSortOrder.SOURCE to "Source order",
					ChaptersSortOrder.NAME to "Chapter name",
					ChaptersSortOrder.DATE to "Upload date",
				).forEach { (order, label) ->
					val selected = uiState.chaptersSortOrder == order
					Surface(
						color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
						shape = tileShape,
						modifier = Modifier
							.fillMaxWidth()
							.clip(tileShape)
							.clickable {
								viewModel.setChaptersSortOrder(order)
								onDismissChaptersFilterSheet()
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.SpaceBetween,
						) {
							Text(label, style = MaterialTheme.typography.bodyMedium, color = NemuriTheme.colors.textPrimary)
							if (selected) {
								Icon(Icons.Default.Check, contentDescription = null, tint = NemuriTheme.colors.cyan, modifier = Modifier.size(18.dp))
							}
						}
					}
				}
			}
		}
	}

	pendingDeleteDownloadChapter?.let { targetRow ->
		NemuriCenteredDialog(
			title = "Remove Downloaded Chapter?",
			subtitle = "Offline storage",
			onDismiss = { onDismissPendingDeleteDownload() },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { onDismissPendingDeleteDownload() }) {
						Text("Cancel", color = NemuriTheme.colors.textMuted)
					}
					Button(
						onClick = {
							val chId = targetRow.chapter.id
							onDismissPendingDeleteDownload()
							viewModel.deleteDownloadedChapters(setOf(chId))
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
				text = "Delete offline files for \"${targetRow.title}\" from device storage?",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
	}

	if (showCreateCategoryDialog) {
		NemuriCenteredDialog(
			title = "New Category",
			subtitle = "Organize library entries",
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
							viewModel.createAndAddCategory(newCategoryName)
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
				placeholder = { Text("Category name") },
				singleLine = true,
				modifier = Modifier.fillMaxWidth(),
			)
		}
	}

	val activeNsfwLaunch = pendingNsfwLaunch
	val nsfwManga = uiState.manga
	if (activeNsfwLaunch != null && nsfwManga != null) {
		NemuriModalSheet(
			title = "18+ Reading Privacy",
			subtitle = "Open \"${uiState.title}\" in Incognito mode?",
			onDismiss = { onDismissPendingNsfwLaunch() },
		) {
			Column(
				modifier = Modifier.padding(vertical = 4.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Text(
					text = "Incognito pauses reading history, streaks, and external tracker sync for this session.",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
				Button(
					onClick = {
						val chId = activeNsfwLaunch.chapterId
						onDismissPendingNsfwLaunch()
						onLaunchReaderSession(nsfwManga, chId, true)
					},
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.cyan,
						contentColor = NemuriTheme.colors.onCyan,
					),
					shape = NemuriTheme.shapes.tileShape,
					modifier = Modifier.fillMaxWidth(),
				) {
					Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(17.dp))
					Spacer(Modifier.width(8.dp))
					Text("Read in Incognito", fontWeight = FontWeight.Bold)
				}
				Button(
					onClick = {
						val chId = activeNsfwLaunch.chapterId
						onDismissPendingNsfwLaunch()
						onLaunchReaderSession(nsfwManga, chId, false)
					},
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.surfaceElevated,
						contentColor = NemuriTheme.colors.textPrimary,
					),
					shape = NemuriTheme.shapes.tileShape,
					modifier = Modifier
						.fillMaxWidth()
						.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shapes.tileShape),
				) {
					Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
					Spacer(Modifier.width(6.dp))
					Text("Read Normally")
				}
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					TextButton(
						onClick = {
							val chId = activeNsfwLaunch.chapterId
							viewModel.setIncognitoForNsfw(TriStateOption.ENABLED)
							onDismissPendingNsfwLaunch()
							onLaunchReaderSession(nsfwManga, chId, true)
						},
					) {
						Text("Always enable for 18+", color = NemuriTheme.colors.cyan)
					}
					TextButton(
						onClick = {
							val chId = activeNsfwLaunch.chapterId
							viewModel.setIncognitoForNsfw(TriStateOption.DISABLED)
							onDismissPendingNsfwLaunch()
							onLaunchReaderSession(nsfwManga, chId, false)
						},
					) {
						Text("Don't ask again", color = NemuriTheme.colors.textMuted)
					}
				}
			}
		}
	}

	uiState.pendingDuplicatePrompt?.let { prompt ->
		val incomingSig = remember(prompt.incoming.id, prompt.incoming.title, prompt.incoming.tags) {
			TitleSignatureParser.parse(prompt.incoming.title, prompt.incoming.tags.map { it.title })
		}
		val strategy = uiState.duplicateWinnerStrategy
		NemuriModalSheet(
			title = "Check & Swap: Duplicate Detected",
			subtitle = "Compare editions & winner strategy (${strategy.shortLabel})",
			onDismiss = viewModel::dismissDuplicatePrompt,
		) {
			Column(
				modifier = Modifier
					.verticalScroll(rememberScrollState())
					.padding(vertical = 4.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Surface(
					color = NemuriTheme.colors.tealContainer.copy(alpha = 0.45f),
					shape = NemuriTheme.shapes.tileShape,
					border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier.padding(12.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Text(
							text = "INCOMING ENTRY",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.cyan,
						)
						Text(
							text = prompt.incoming.title,
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = "${prompt.incoming.source.getTitle(context)}" +
								(prompt.incomingChaptersCount?.let { " • $it ch" } ?: ""),
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textSecondary,
						)
						if (incomingSig.editionFlags.isNotEmpty()) {
							FlowRow(
								horizontalArrangement = Arrangement.spacedBy(6.dp),
								verticalArrangement = Arrangement.spacedBy(4.dp),
							) {
								incomingSig.editionFlags.forEach { flag ->
									Surface(
										color = NemuriTheme.colors.surfaceElevated,
										shape = NemuriTheme.shape(6.dp),
										border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
									) {
										Text(
											text = flag.badgeText,
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.cyan,
											modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
										)
									}
								}
							}
						}
					}
				}

				prompt.duplicates.forEach { dup ->
					val dupSig = remember(dup.manga.id, dup.manga.title, dup.manga.tags) {
						TitleSignatureParser.parse(dup.manga.title, dup.manga.tags.map { it.title })
					}
					val hasEditionDiff = TitleSignatureParser.hasEditionDifference(incomingSig, dupSig)
					val incomingCh = prompt.incomingChaptersCount ?: 0
					val incomingWins = when (strategy) {
						DuplicateWinnerStrategy.MOST_CHAPTERS -> when {
							prompt.incoming.source.isBroken && dup.isSourceHealthy -> false
							!prompt.incoming.source.isBroken && !dup.isSourceHealthy -> true
							else -> incomingCh > dup.chaptersCount
						}
						DuplicateWinnerStrategy.FURTHEST_READ -> dup.progress <= 0f && incomingCh >= dup.chaptersCount
						DuplicateWinnerStrategy.HEALTHY_SOURCE -> !prompt.incoming.source.isLocal &&
							!prompt.incoming.source.isBroken &&
							(!dup.isSourceHealthy || incomingCh >= dup.chaptersCount)
						DuplicateWinnerStrategy.HIGHEST_RATING -> (prompt.incoming.rating.takeIf { it > 0f } ?: -1f) >
							(dup.manga.rating.takeIf { it > 0f } ?: -1f)
					}
					val chDelta = incomingCh - dup.chaptersCount

					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = NemuriTheme.shapes.cardShape,
						modifier = Modifier
							.fillMaxWidth()
							.border(
								1.dp,
								if (incomingWins) NemuriTheme.colors.cyan.copy(alpha = 0.6f) else NemuriTheme.colors.border,
								NemuriTheme.shapes.cardShape,
							),
					) {
						Column(
							modifier = Modifier.padding(12.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Row(
								horizontalArrangement = Arrangement.spacedBy(10.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								MangaCoverImage(
									manga = dup.manga,
									coverUrl = dup.manga.coverUrl,
									modifier = Modifier
										.size(width = 48.dp, height = 68.dp)
										.clip(NemuriTheme.shape(8.dp)),
								)
								Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(6.dp),
									) {
										Surface(
											color = if (incomingWins) {
												NemuriTheme.colors.cyan.copy(alpha = 0.16f)
											} else {
												NemuriTheme.colors.healthy.copy(alpha = 0.16f)
											},
											shape = NemuriTheme.shape(6.dp),
										) {
											Text(
												text = if (incomingWins) {
													"★ Incoming Wins (${strategy.shortLabel})"
												} else {
													"★ Existing Wins (${strategy.shortLabel})"
												},
												style = MaterialTheme.typography.labelSmall,
												color = if (incomingWins) NemuriTheme.colors.cyan else NemuriTheme.colors.healthy,
												modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
											)
										}
									}
									Text(
										text = dup.manga.title,
										style = MaterialTheme.typography.titleSmall,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
									val deltaText = when {
										prompt.incomingChaptersCount == null -> ""
										chDelta > 0 -> " (Incoming +$chDelta ch)"
										chDelta < 0 -> " (Existing +${-chDelta} ch)"
										else -> " (Same ch count)"
									}
									Text(
										text = "${dup.manga.source.getTitle(context)} • ${dup.chaptersCount} ch$deltaText",
										style = MaterialTheme.typography.bodySmall,
										color = NemuriTheme.colors.textMuted,
									)
									if (dupSig.editionFlags.isNotEmpty() || hasEditionDiff) {
										FlowRow(
											horizontalArrangement = Arrangement.spacedBy(6.dp),
											verticalArrangement = Arrangement.spacedBy(4.dp),
										) {
											dupSig.editionFlags.forEach { flag ->
												Surface(
													color = NemuriTheme.colors.card,
													shape = NemuriTheme.shape(6.dp),
													border = BorderStroke(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.5f)),
												) {
													Text(
														text = flag.badgeText,
														style = MaterialTheme.typography.labelSmall,
														color = NemuriTheme.colors.amber,
														modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
													)
												}
											}
											if (hasEditionDiff) {
												Surface(
													color = NemuriTheme.colors.amber.copy(alpha = 0.15f),
													shape = NemuriTheme.shape(6.dp),
												) {
													Text(
														text = "Edition Variant",
														style = MaterialTheme.typography.labelSmall,
														color = NemuriTheme.colors.amber,
														modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
													)
												}
											}
										}
									}
									if (dup.categories.isNotEmpty()) {
										Text(
											text = "Categories: ${dup.categories.joinToString()}",
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.textDim,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
									}
									if (dup.progress >= 0f) {
										Text(
											text = "Progress: ${(dup.progress * 100f).roundToInt().coerceIn(0, 100)}%",
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.healthy,
										)
									}
								}
							}
							if (dup.canReplace) {
								Button(
									onClick = { viewModel.replaceDuplicate(dup) },
									colors = ButtonDefaults.buttonColors(
										containerColor = NemuriTheme.colors.cyan,
										contentColor = NemuriTheme.colors.onCyan,
									),
									shape = NemuriTheme.shapes.chipShape,
									modifier = Modifier.fillMaxWidth(),
								) {
									Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(17.dp))
									Spacer(Modifier.width(6.dp))
									Text(
										text = if (prompt.migrateProgressOnReplace) {
											"Swap & Migrate (Carry Progress)"
										} else {
											"Swap & Migrate"
										},
										fontWeight = FontWeight.Bold,
									)
								}
							}
						}
					}
				}
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					TextButton(
						onClick = viewModel::dismissDuplicatePrompt,
						modifier = Modifier.weight(0.8f),
					) {
						Text("Cancel", color = NemuriTheme.colors.textMuted)
					}
					Button(
						onClick = viewModel::keepBothAndIgnoreDuplicates,
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.surfaceElevated,
							contentColor = NemuriTheme.colors.textPrimary,
						),
						shape = NemuriTheme.shapes.chipShape,
						modifier = Modifier
							.weight(1.4f)
							.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shapes.chipShape),
					) {
						Text("Keep Both (Ignore Pair)")
					}
				}
			}
		}
	}

	if (showDisplayOptionsSheet) {
		val optionShape = NemuriTheme.shape(12.dp)
		NemuriModalSheet(
			title = "Details Display",
			subtitle = "Header layout & quick-scroll controls",
			onDismiss = { onDismissDisplayOptionsSheet() },
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 4.dp, vertical = 4.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Text(
					text = "DETAILS LAYOUT",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.cyan,
				)
				listOf(
					Triple(
						DetailsUiMode.EXPRESSIVE,
						"Centered",
						"Atmospheric blurred cover, centered metadata & unified Continue / Library row",
					),
					Triple(
						DetailsUiMode.COMPACT,
						"Compact",
						"Side-by-side cover, chapter summary chip & balanced Continue / Library row",
					),
					Triple(
						DetailsUiMode.ULTRA_COMPACT,
						"Ultra Compact",
						"Condensed summary header & collapsible synopsis so chapters start immediately",
					),
				).forEach { (mode, title, subtitle) ->
					val selected = uiState.detailsUiMode == mode
					Surface(
						color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
						shape = optionShape,
						border = BorderStroke(
							width = if (selected) 1.5.dp else 1.dp,
							color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
						),
						modifier = Modifier
							.fillMaxWidth()
							.clip(optionShape)
							.clickable { onDetailsUiModeChange(mode) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.SpaceBetween,
						) {
							Column(
								modifier = Modifier
									.weight(1f)
									.padding(end = 10.dp),
								verticalArrangement = Arrangement.spacedBy(2.dp),
							) {
								Text(
									text = title,
									style = MaterialTheme.typography.titleSmall,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
								)
								Text(
									text = subtitle,
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
							if (selected) {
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

				HorizontalDivider(color = NemuriTheme.colors.border)

				Row(
					modifier = Modifier
						.fillMaxWidth()
						.clip(optionShape)
						.clickable { viewModel.setQuickScrollButtonsEnabled(!uiState.quickScrollButtonsEnabled) }
						.padding(vertical = 2.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Column(
						modifier = Modifier
							.weight(1f)
							.padding(end = 12.dp),
						verticalArrangement = Arrangement.spacedBy(2.dp),
					) {
						Text(
							text = "Show Floating ▲ / ▼ Scroll Buttons",
							style = MaterialTheme.typography.bodyMedium,
							fontWeight = FontWeight.Medium,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = "Display quick jump-to-top / bottom capsule on long chapter lists",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
					Switch(
						checked = uiState.quickScrollButtonsEnabled,
						onCheckedChange = viewModel::setQuickScrollButtonsEnabled,
						colors = SwitchDefaults.colors(
							checkedThumbColor = NemuriTheme.colors.onCyan,
							checkedTrackColor = NemuriTheme.colors.cyan,
						),
					)
				}
			}
		}
	}

	if (showStatsSheet) {
		val stats = uiState.titleStats
		NemuriModalSheet(
			title = "Title Reading Stats",
			subtitle = uiState.title,
			onDismiss = { onDismissStatsSheet() },
		) {
			if (stats.isLoading) {
				NemuriLoadingState(message = "Loading reading history…")
			} else if (stats.totalDurationMs == 0L && stats.totalPages == 0) {
				Column(
					modifier = Modifier.padding(horizontal = 4.dp, vertical = 18.dp),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Text("No reading sessions recorded yet", style = MaterialTheme.typography.titleSmall, color = NemuriTheme.colors.textPrimary)
					Text("Sessions are tracked automatically while reading with Statistics enabled.", style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textMuted)
				}
			} else {
				Column(
					modifier = Modifier.padding(vertical = 8.dp),
					verticalArrangement = Arrangement.spacedBy(12.dp),
				) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						MiniStatBox("Time Read", formatDurationShort(stats.totalDurationMs), Modifier.weight(1f))
						MiniStatBox("Chapters", "${stats.totalChapters}", Modifier.weight(1f))
					}
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						MiniStatBox("Pages", "${stats.totalPages}", Modifier.weight(1f))
						MiniStatBox("Active Days", "${stats.activeDays}", Modifier.weight(1f))
					}
					if (stats.firstReadAt > 0L) {
						Text(
							text = "First read: ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(stats.firstReadAt))}",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
					if (stats.recentDailyPages.isNotEmpty()) {
						val maxPages = stats.recentDailyPages.maxOf { it.second }.coerceAtLeast(1)
						Text("Recent Daily Activity (Pages)", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.cyan)
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.height(64.dp),
							horizontalArrangement = Arrangement.spacedBy(4.dp),
							verticalAlignment = Alignment.Bottom,
						) {
							stats.recentDailyPages.forEach { (_, count) ->
								val frac = (count.toFloat() / maxPages).coerceIn(0.12f, 1f)
								Box(
									modifier = Modifier
										.weight(1f)
										.height((56 * frac).dp)
										.clip(NemuriTheme.shape(4.dp))
										.background(NemuriTheme.colors.cyan),
								)
							}
						}
					}
				}
			}
		}
	}

}

internal data class PendingNsfwLaunch(val chapterId: Long?)
