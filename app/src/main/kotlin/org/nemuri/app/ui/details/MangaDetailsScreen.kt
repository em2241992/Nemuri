package org.nemuri.app.ui.details

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Bookmark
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
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.SubcomposeAsyncImage
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.core.model.LocalMangaSource
import org.koitharu.kotatsu.core.model.MangaHistory
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isBroken
import org.koitharu.kotatsu.core.model.isLocal
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.parser.favicon.faviconUri
import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.koitharu.kotatsu.core.prefs.DetailsUiMode
import org.koitharu.kotatsu.core.prefs.DuplicateWinnerStrategy
import org.koitharu.kotatsu.core.prefs.TriStateOption
import org.koitharu.kotatsu.favourites.domain.TitleSignatureParser
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import java.util.concurrent.TimeUnit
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
import org.nemuri.app.ui.theme.nemuriSharedCover
import org.nemuri.app.ui.theme.nemuriSpatialSpring

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MangaDetailsScreen(
	mangaId: Long,
	sourceName: String?,
	onBack: () -> Unit,
	onStartReader: (Manga, Long?, String?) -> Unit,
	onOpenDetails: (Manga) -> Unit,
	onOpenSourceBrowse: (String, String?) -> Unit,
	onOpenMigrate: (Long) -> Unit = {},
	onOpenAiSettings: () -> Unit = {},
	onOpenTrackerSettings: () -> Unit = {},
	onOpenGlobalSearch: (String) -> Unit = {},
	sharedCoverKey: String? = null,
	viewModel: MangaDetailsViewModel = viewModel(key = "details:$mangaId:${sourceName.orEmpty()}"),
) {
	val context = LocalContext.current
	val coroutineScope = rememberCoroutineScope()
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()
	val resonanceUiState by viewModel.resonanceUiState.collectAsStateWithLifecycle()
	val codexUiState by viewModel.codexUiState.collectAsStateWithLifecycle()

	LaunchedEffect(mangaId, sourceName) {
		viewModel.bind(mangaId, sourceName)
	}

	val cfLauncher = rememberLauncherForActivityResult(CloudFlareActivity.Contract()) { solved ->
		if (solved) viewModel.retry(force = true)
	}
	val browserLauncher = rememberLauncherForActivityResult(NemuriBrowserActivity.Contract()) { completed ->
		if (completed) viewModel.retry(force = true)
	}

	var descriptionExpanded by rememberSaveable { mutableStateOf(false) }
	var showCategorySheet by remember { mutableStateOf(false) }
	var showTrackerDialog by remember { mutableStateOf(false) }
	var showCoverLightbox by remember { mutableStateOf(false) }
	var showResonanceDialog by remember { mutableStateOf(false) }
	var showWhereWasIDialog by rememberSaveable { mutableStateOf(false) }
	var showTitleActionsDialog by rememberSaveable { mutableStateOf(false) }
	var showDownloadSheet by remember { mutableStateOf(false) }
	var showConfirmDeleteAllDownloads by remember { mutableStateOf(false) }
	var showChaptersFilterSheet by remember { mutableStateOf(false) }
	var showDisplayOptionsSheet by remember { mutableStateOf(false) }
	var showStatsSheet by remember { mutableStateOf(false) }
	var showCreateCategoryDialog by rememberSaveable { mutableStateOf(false) }
	var newCategoryName by rememberSaveable { mutableStateOf("") }
	var chapterMenuTarget by remember { mutableStateOf<ChapterRowItem?>(null) }
	var pendingDeleteDownloadChapter by remember { mutableStateOf<ChapterRowItem?>(null) }
	var pendingNsfwLaunch by remember { mutableStateOf<PendingNsfwLaunch?>(null) }

	fun copyTextWithFeedback(label: String, text: String, toastMessage: String) {
		if (text.isBlank()) return
		val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
		clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
		NemuriHaptics.heavyClick(context)
		viewModel.showToast(toastMessage)
	}

	fun launchReaderSession(targetManga: Manga, chapterId: Long?, incognito: Boolean) {
		runCatching {
			viewModel.prepareForReaderLaunch(targetManga, chapterId)
			MangaTransferCache.put(targetManga)
			if (incognito) {
				context.startActivity(
					ReaderActivity.newIntent(
						context = context,
						manga = targetManga,
						chapterId = chapterId,
						branch = uiState.selectedBranch,
						incognito = true,
					),
				)
			} else {
				onStartReader(targetManga, chapterId, uiState.selectedBranch)
			}
		}
	}

	fun requestOpenReader(targetManga: Manga, chapterId: Long?) {
		when {
			uiState.isIncognitoActive -> launchReaderSession(targetManga, chapterId, incognito = true)
			uiState.isAdultTitle -> when (uiState.incognitoForNsfw) {
				TriStateOption.ENABLED -> launchReaderSession(targetManga, chapterId, incognito = true)
				TriStateOption.DISABLED -> launchReaderSession(targetManga, chapterId, incognito = false)
				TriStateOption.ASK -> pendingNsfwLaunch = PendingNsfwLaunch(chapterId)
			}
			else -> launchReaderSession(targetManga, chapterId, incognito = false)
		}
	}

	val isSelectionMode = uiState.selectedChapterIds.isNotEmpty()
	val chapterListState = rememberLazyListState()
	DismissKeyboardOnScroll { chapterListState.isScrollInProgress }
	var pendingModeSwitchAnchor by remember { mutableStateOf<Pair<Any?, Int>?>(null) }
	val handleDetailsUiModeChange: (DetailsUiMode) -> Unit = { targetMode ->
		if (targetMode != uiState.detailsUiMode) {
			val firstVisible = chapterListState.layoutInfo.visibleItemsInfo.firstOrNull()
			pendingModeSwitchAnchor = (firstVisible?.key to chapterListState.firstVisibleItemScrollOffset)
			viewModel.setDetailsUiMode(targetMode)
		}
	}
	BackHandler(enabled = isSelectionMode) {
		viewModel.clearChapterSelection()
	}

	val loadedManga = uiState.manga
	val pendingCf = uiState.pendingCloudFlare
	val pendingInteractive = uiState.pendingInteractive
	Box(modifier = Modifier.fillMaxSize()) {
		when {
			uiState.isLoading -> {
				Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
					Row(modifier = Modifier.padding(6.dp)) {
						IconButton(onClick = onBack) {
							Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NemuriTheme.colors.textPrimary)
						}
					}
					NemuriLoadingState(message = "Loading details…")
				}
			}

			loadedManga == null && pendingCf != null -> {
				val cf = pendingCf
				Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
					Row(modifier = Modifier.padding(6.dp)) {
						IconButton(onClick = onBack) {
							Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NemuriTheme.colors.textPrimary)
						}
					}
					DetailsChallengeView(
						title = "Cloudflare verification required",
						message = uiState.errorMessage ?: "Verify in WebView to load this title.",
						actionLabel = "Solve in WebView",
						onAction = { cfLauncher.launch(cf) },
						onRetry = { viewModel.retry(force = true) },
						onMigrate = { onOpenMigrate(mangaId) },
					)
				}
			}

			loadedManga == null && pendingInteractive != null -> {
				val interactive = pendingInteractive
				Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
					Row(modifier = Modifier.padding(6.dp)) {
						IconButton(onClick = onBack) {
							Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NemuriTheme.colors.textPrimary)
						}
					}
					DetailsChallengeView(
						title = "Source action required",
						message = uiState.errorMessage ?: "Complete login or prompt in WebView, then retry.",
						actionLabel = "Solve in WebView",
						onAction = { browserLauncher.launch(interactive) },
						onRetry = { viewModel.retry(force = true) },
						onMigrate = { onOpenMigrate(mangaId) },
					)
				}
			}

			loadedManga == null -> {
				val challengeUrl = uiState.publicUrl.takeIf {
					it.isNotBlank() && uiState.errorMessage.isLikelyChallengeErrorMessage()
				}
				Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
					Row(modifier = Modifier.padding(6.dp)) {
						IconButton(onClick = onBack) {
							Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NemuriTheme.colors.textPrimary)
						}
					}
					if (challengeUrl != null) {
						DetailsChallengeView(
							title = "Access blocked or verification required",
							message = uiState.errorMessage ?: "Solve verification in WebView, retry, or migrate.",
							actionLabel = "Solve in WebView",
							onAction = {
								context.startActivity(AppRouter.browserIntent(context, challengeUrl, null, uiState.title))
							},
							onRetry = { viewModel.retry(force = true) },
							onMigrate = { onOpenMigrate(mangaId) },
						)
					} else {
						NemuriErrorState(
							message = uiState.errorMessage ?: "Title unavailable.",
							onRetry = { viewModel.retry(force = true) },
						)
					}
				}
			}

			else -> {
				val manga = loadedManga
				val layoutPrefs = LocalLayoutStudioPrefs.current
				val chapterScrollAdapter = rememberNemuriScrollAdapter(chapterListState)
				val chapterIds = remember(uiState.chapters) { uiState.chapters.map { it.chapter.id } }
				val detailsBottomPadding = rememberPushScreenBottomPadding(if (isSelectionMode) 108.dp else 88.dp)

				val hasInlineBanner = uiState.pendingCloudFlare != null ||
					uiState.pendingInteractive != null ||
					uiState.errorMessage != null
				val hasSynopsisOrTags = uiState.descriptionText.isNotBlank() || manga.tags.isNotEmpty()
				val hasAiRecap = uiState.isResonanceEnabled ||
					(uiState.isRecapCardEnabled && uiState.history != null) ||
					uiState.isCharacterCodexEnabled
				val chaptersHeaderIndex = 1 +
					(if (hasInlineBanner) 1 else 0) +
					(if (hasSynopsisOrTags) 1 else 0) +
					(if (hasAiRecap) 1 else 0)

				var lastRenderedDetailsUiMode by remember(manga.id) { mutableStateOf(uiState.detailsUiMode) }
				LaunchedEffect(uiState.detailsUiMode, manga.id) {
					if (uiState.detailsUiMode != lastRenderedDetailsUiMode) {
						val (anchorKey, anchorOffset) = pendingModeSwitchAnchor ?: run {
							val firstVisible = chapterListState.layoutInfo.visibleItemsInfo.firstOrNull()
							firstVisible?.key to chapterListState.firstVisibleItemScrollOffset
						}
						pendingModeSwitchAnchor = null
						val target = resolveDetailsModeSwitchScrollTarget(
							anchorKey = anchorKey,
							anchorOffset = anchorOffset,
							targetMode = uiState.detailsUiMode,
							hasInlineBanner = hasInlineBanner,
							hasSynopsisOrTags = hasSynopsisOrTags,
							hasAiRecap = hasAiRecap,
							hasBranches = false,
							chapterIds = chapterIds,
							hasRelatedManga = uiState.relatedManga.isNotEmpty(),
						)
						chapterListState.scrollToItem(target.index, target.scrollOffset)
						lastRenderedDetailsUiMode = uiState.detailsUiMode
					} else {
						pendingModeSwitchAnchor = null
					}
				}

				val isContinueFabExpanded = chapterListState.isScrollingUp()
				val locateCurrentChapter: () -> Unit = {
					val targetIdx = uiState.chapters.indexOfFirst { it.isCurrent }.takeIf { it >= 0 }
						?: if (uiState.isReversed) {
							uiState.chapters.indexOfLast { !it.isRead }
						} else {
							uiState.chapters.indexOfFirst { !it.isRead }
						}
					if (targetIdx >= 0) {
						NemuriHaptics.tick(context)
						val targetListIdx = chaptersHeaderIndex + 1 + targetIdx
						coroutineScope.launch {
							if (kotlin.math.abs(chapterListState.firstVisibleItemIndex - targetListIdx) > 30) {
								chapterListState.scrollToItem(targetListIdx)
							} else {
								chapterListState.animateScrollToItem(targetListIdx)
							}
						}
					}
				}

				Box(modifier = Modifier.fillMaxSize()) {
					PullToRefreshBox(
						isRefreshing = uiState.isRefreshing,
						onRefresh = { if (!isSelectionMode) viewModel.retry(force = true) },
						modifier = Modifier.fillMaxSize(),
					) {
					LazyColumn(
						state = chapterListState,
						modifier = Modifier
							.fillMaxSize()
							.listDragRangeSelect(
								listState = chapterListState,
								orderedIds = chapterIds,
								selectedIds = uiState.selectedChapterIds,
								enabled = true,
								keyMapper = { it as? Long },
								onSelectionChange = viewModel::selectChapterRange,
							),
						contentPadding = PaddingValues(bottom = detailsBottomPadding),
					) {
					// Top Hero Header (adapts across Centered Large / Compact / Ultra Compact)
					item(key = "details_hero", contentType = "hero") {
						val coverKey = sharedCoverKey ?: "details-${manga.id}"
						val toolbar: @Composable () -> Unit = {
							DetailsTopToolbar(
								uiState = uiState,
								onBack = onBack,
								onToggleIncognito = viewModel::toggleHeaderIncognito,
								onRefresh = { viewModel.retry(force = true) },
								onOpenBrowser = {
									runCatching {
										context.startActivity(
											AppRouter.browserIntent(
												context = context,
												url = uiState.publicUrl,
												source = manga.source,
												title = manga.title,
											),
										)
									}
								},
								onOpenDownloads = { showDownloadSheet = true },
								onOpenStats = {
									viewModel.loadMangaStats()
									showStatsSheet = true
								},
								onOpenMigrate = { onOpenMigrate(uiState.mangaId) },
								onOpenTrackers = { showTrackerDialog = true },
								onOpenDisplayOptions = { showDisplayOptionsSheet = true },
							)
						}

						val handleFavoriteTap: () -> Unit = {
							NemuriHaptics.click(context)
							if (!uiState.isInLibrary && uiState.isFavouritesQuickAddEnabled) {
								viewModel.quickToggleLibrary()
							} else {
								showCategorySheet = true
							}
						}

						when (uiState.detailsUiMode) {
							DetailsUiMode.EXPRESSIVE -> DetailsExpressiveHeader(
								manga = manga,
								uiState = uiState,
								sharedCoverKey = coverKey,
								toolbar = toolbar,
								onToggleLibrary = handleFavoriteTap,
								onOpenCategories = { showCategorySheet = true },
								onOpenMigrate = { onOpenMigrate(uiState.mangaId) },
								onOpenSourceBrowse = { onOpenSourceBrowse(manga.source.name, null) },
								onCoverClick = { showCoverLightbox = true },
								onTitleClick = {
									NemuriHaptics.click(context)
									showTitleActionsDialog = true
								},
								onTitleLongClick = {
									copyTextWithFeedback("Manga title", uiState.title, "Copied title to clipboard")
								},
								onAuthorClick = {
									NemuriHaptics.click(context)
									onOpenGlobalSearch(uiState.authorsLabel)
								},
								onAuthorLongClick = {
									copyTextWithFeedback("Manga author", uiState.authorsLabel, "Copied author to clipboard")
								},
							)

							DetailsUiMode.COMPACT -> DetailsCompactHeader(
								manga = manga,
								uiState = uiState,
								sharedCoverKey = coverKey,
								toolbar = toolbar,
								onToggleLibrary = handleFavoriteTap,
								onOpenCategories = { showCategorySheet = true },
								onOpenSourceBrowse = { onOpenSourceBrowse(manga.source.name, null) },
								onCoverClick = { showCoverLightbox = true },
								onTitleClick = {
									NemuriHaptics.click(context)
									showTitleActionsDialog = true
								},
								onTitleLongClick = {
									copyTextWithFeedback("Manga title", uiState.title, "Copied title to clipboard")
								},
								onAuthorClick = {
									NemuriHaptics.click(context)
									onOpenGlobalSearch(uiState.authorsLabel)
								},
								onAuthorLongClick = {
									copyTextWithFeedback("Manga author", uiState.authorsLabel, "Copied author to clipboard")
								},
							)

							DetailsUiMode.ULTRA_COMPACT -> DetailsUltraCompactHeader(
								manga = manga,
								uiState = uiState,
								sharedCoverKey = coverKey,
								toolbar = toolbar,
								onToggleLibrary = handleFavoriteTap,
								onOpenCategories = { showCategorySheet = true },
								onOpenSourceBrowse = { onOpenSourceBrowse(manga.source.name, null) },
								onCoverClick = { showCoverLightbox = true },
								onTitleClick = {
									NemuriHaptics.click(context)
									showTitleActionsDialog = true
								},
								onTitleLongClick = {
									copyTextWithFeedback("Manga title", uiState.title, "Copied title to clipboard")
								},
								onAuthorClick = {
									NemuriHaptics.click(context)
									onOpenGlobalSearch(uiState.authorsLabel)
								},
								onAuthorLongClick = {
									copyTextWithFeedback("Manga author", uiState.authorsLabel, "Copied author to clipboard")
								},
							)
						}
					}

					// Challenge / Error inline banner if details loaded partially from cache
					if (uiState.pendingCloudFlare != null) {
						item(key = "details_cf_banner", contentType = "banner") {
							val cf = uiState.pendingCloudFlare!!
							DetailsInlineChallengeBanner(
								title = "Cloudflare protection active",
								message = uiState.errorMessage ?: "Solve verification in WebView to refresh chapters.",
								actionLabel = "Solve in WebView",
								onAction = { cfLauncher.launch(cf) },
								onRetry = { viewModel.retry(force = true) },
								onMigrate = { onOpenMigrate(manga.id) },
							)
						}
					} else if (uiState.pendingInteractive != null) {
						val interactive = uiState.pendingInteractive!!
						item(key = "details_interactive_banner", contentType = "banner") {
							DetailsInlineChallengeBanner(
								title = "Sign-in required",
								message = uiState.errorMessage ?: "Complete verification in WebView and refresh.",
								actionLabel = "Solve in WebView",
								onAction = { browserLauncher.launch(interactive) },
								onRetry = { viewModel.retry(force = true) },
								onMigrate = { onOpenMigrate(manga.id) },
							)
						}
					} else if (uiState.errorMessage != null) {
						val challengeUrl = uiState.publicUrl.takeIf {
							it.isNotBlank() && uiState.errorMessage.isLikelyChallengeErrorMessage()
						}
						item(key = "details_err_banner", contentType = "banner") {
							DetailsInlineChallengeBanner(
								title = if (challengeUrl != null) "HTTP 403 / Verification required" else "Refresh failed",
								message = uiState.errorMessage!!,
								actionLabel = if (challengeUrl != null) "Solve in WebView" else "Retry",
								onAction = {
									if (challengeUrl != null) {
										context.startActivity(AppRouter.browserIntent(context, challengeUrl, manga.source, manga.title))
									} else {
										viewModel.retry(force = true)
									}
								},
								onRetry = if (challengeUrl != null) ({ viewModel.retry(force = true) }) else null,
								onMigrate = { onOpenMigrate(manga.id) },
							)
						}
					}

					// Description & Tags
					if (uiState.descriptionText.isNotBlank() || manga.tags.isNotEmpty()) {
						item(key = "details_synopsis", contentType = "synopsis") {
							DetailsSynopsisSection(
								manga = manga,
								uiState = uiState,
								descriptionExpanded = descriptionExpanded,
								onToggleExpanded = { descriptionExpanded = !descriptionExpanded },
								onToggleTranslation = viewModel::toggleSynopsisTranslation,
								onOpenSourceBrowse = onOpenSourceBrowse,
							)
						}
					}

					// Unified 2-pill AI Strip: Resonance | Where Was I?
					val showWhereWasI = (uiState.isRecapCardEnabled && uiState.history != null) || uiState.isCharacterCodexEnabled
					if (uiState.isResonanceEnabled || showWhereWasI) {
						item(key = "details_ai_recap", contentType = "ai_recap") {
							DetailsAiActionPillsRow(
								showResonance = uiState.isResonanceEnabled,
								showWhereWasI = showWhereWasI,
								resonanceMatchPercent = resonanceUiState.result?.matchPercent,
								isWhereWasIReady = uiState.isRecapReady,
								onOpenResonance = {
									showResonanceDialog = true
									viewModel.loadStoryResonance()
								},
								onOpenWhereWasI = {
									showWhereWasIDialog = true
									viewModel.openWhereWasIDialog()
								},
							)
						}
					}

					// Chapters Header + Search
					item(key = "details_chapters_header", contentType = "chapters_header") {
						val pillShape = NemuriTheme.pillShape()
						Column(
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 16.dp, vertical = 8.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							HorizontalDivider(color = NemuriTheme.colors.border)
							Row(
								modifier = Modifier.fillMaxWidth(),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = "${uiState.chapters.size} Chapter(s)",
										style = MaterialTheme.typography.titleMedium,
										color = NemuriTheme.colors.textPrimary,
									)
									val metaLine = buildList {
										if (uiState.downloadedCount > 0) add("${uiState.downloadedCount} downloaded")
										if (uiState.newChaptersCount > 0) add("${uiState.newChaptersCount} new")
									}.joinToString(" • ")
									if (metaLine.isNotEmpty()) {
										Text(
											text = metaLine,
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.cyan,
										)
									}
								}

								Row(
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(6.dp),
								) {
									if (uiState.newChaptersCount > 0) {
										Surface(
											color = NemuriTheme.colors.tealContainer,
											shape = pillShape,
											border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
											modifier = Modifier
												.height(DETAILS_COMPACT_CONTROL_HEIGHT)
												.clip(pillShape)
												.clickable(onClick = viewModel::clearNewChapterBadges),
										) {
											Box(
												contentAlignment = Alignment.Center,
												modifier = Modifier
													.fillMaxHeight()
													.padding(horizontal = 10.dp),
											) {
												Text(
													text = "Clear New",
													style = MaterialTheme.typography.labelMedium,
													fontWeight = FontWeight.SemiBold,
													color = NemuriTheme.colors.cyan,
													maxLines = 1,
												)
											}
										}
									}
									if (uiState.chapters.size > 10) {
										IconButton(
											onClick = locateCurrentChapter,
											modifier = Modifier.size(DETAILS_COMPACT_CONTROL_HEIGHT),
										) {
											Icon(
												imageVector = Icons.Default.MyLocation,
												contentDescription = "Locate current chapter",
												tint = NemuriTheme.colors.cyan,
											)
										}
									}
									IconButton(
										onClick = {
											NemuriHaptics.tick(context)
											viewModel.toggleChaptersReversed()
										},
										modifier = Modifier.size(DETAILS_COMPACT_CONTROL_HEIGHT),
									) {
										Icon(
											imageVector = Icons.Default.SwapVert,
											contentDescription = "Reverse order",
											tint = if (uiState.isReversed) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										)
									}
									val hasBranchFilter = uiState.branches.size > 1
									val hasFilterActive = uiState.downloadedOnly ||
										uiState.chaptersSortOrder != ChaptersSortOrder.SOURCE ||
										hasBranchFilter
									IconButton(
										onClick = {
											NemuriHaptics.tick(context)
											showChaptersFilterSheet = true
										},
										modifier = Modifier.size(DETAILS_COMPACT_CONTROL_HEIGHT),
									) {
										Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
											Icon(
												imageVector = Icons.Default.FilterList,
												contentDescription = "Sort and filter chapters",
												tint = if (hasFilterActive) {
													NemuriTheme.colors.cyan
												} else {
													NemuriTheme.colors.textSecondary
												},
											)
											if (hasBranchFilter) {
												Box(
													modifier = Modifier
														.align(Alignment.TopEnd)
														.size(7.dp)
														.clip(pillShape)
														.background(MaterialTheme.colorScheme.primary),
												)
											}
										}
									}
								}
							}

							if (uiState.totalBranchChapters > 12 || uiState.chapterQuery.isNotEmpty()) {
								val chapterQueryField = rememberSyncedTextField(uiState.chapterQuery, viewModel::setChapterQuery)
								OutlinedTextField(
									value = chapterQueryField.fieldValue,
									onValueChange = chapterQueryField::onValueChange,
									placeholder = { Text("Filter chapters…") },
									leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
									trailingIcon = {
										if (chapterQueryField.fieldValue.text.isNotEmpty()) {
											IconButton(onClick = { chapterQueryField.clear() }) {
												Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
											}
										}
									},
									singleLine = true,
									shape = NemuriTheme.shapes.tileShape,
									colors = OutlinedTextFieldDefaults.colors(
										focusedBorderColor = NemuriTheme.colors.cyan,
										unfocusedBorderColor = NemuriTheme.colors.border,
										focusedContainerColor = NemuriTheme.colors.surfaceElevated,
										unfocusedContainerColor = NemuriTheme.colors.surfaceElevated,
									),
									modifier = Modifier.fillMaxWidth(),
								)
							}
						}
					}

					if (uiState.chapters.isEmpty()) {
						item(key = "details_chapters_empty", contentType = "empty_state") {
							val isFilteredEmpty = uiState.chapterQuery.isNotBlank() || uiState.downloadedOnly
							Column(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 20.dp, vertical = 24.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
								verticalArrangement = Arrangement.spacedBy(8.dp),
							) {
								Text(
									text = if (isFilteredEmpty) {
										"No chapters match the current filter."
									} else {
										"No chapters found."
									},
									style = MaterialTheme.typography.bodyMedium,
									color = NemuriTheme.colors.textMuted,
								)
								if (isFilteredEmpty) {
									TextButton(
										onClick = {
											viewModel.setChapterQuery("")
											if (uiState.downloadedOnly) viewModel.toggleDownloadedOnly()
										},
									) {
										Text("Reset Filter", color = NemuriTheme.colors.cyan)
									}
								}
							}
						}
					} else {
						items(
							items = uiState.chapters,
							key = { it.chapter.id },
							contentType = { "chapter_row" },
						) { row ->
							val isSelected = row.chapter.id in uiState.selectedChapterIds
							SnappingSwipeRow(
								modifier = Modifier.animateItem(),
								enabled = !isSelectionMode && layoutPrefs.isSwipeActionsEnabled,
								rightLabel = if (row.isRead || row.isCurrent) "Unread" else "Read",
								rightIcon = if (row.isRead || row.isCurrent) Icons.AutoMirrored.Filled.Undo else Icons.Default.DoneAll,
								onSwipeRight = { viewModel.toggleChapterRead(row) },
								leftLabel = if (row.isDownloaded) "Delete" else "Download",
								leftIcon = if (row.isDownloaded) Icons.Default.DeleteOutline else Icons.Default.Download,
								leftTint = if (row.isDownloaded) NemuriTheme.colors.danger else NemuriTheme.colors.healthy,
								onSwipeLeft = if (uiState.isLocalOnly && !row.isDownloaded) {
									null
								} else {
									{
										if (row.isDownloaded) {
											viewModel.deleteDownloadedChapters(setOf(row.chapter.id))
										} else {
											viewModel.downloadChapters(listOf(row.chapter.id))
										}
									}
								},
							) {
								ChapterRowView(
									row = row,
									isSelectionMode = isSelectionMode,
									isSelected = isSelected,
									showDownloadButton = !uiState.isLocalOnly,
									onClick = {
										if (isSelectionMode) {
											viewModel.toggleChapterSelection(row.chapter.id)
										} else {
											requestOpenReader(manga, row.chapter.id)
										}
									},
									onLongClick = {
										NemuriHaptics.heavyClick(context)
										if (isSelectionMode) {
											viewModel.toggleChapterSelection(row.chapter.id)
										} else {
											chapterMenuTarget = row
										}
									},
									onDownloadClick = { viewModel.downloadChapters(listOf(row.chapter.id)) },
									onDeleteLocalClick = { pendingDeleteDownloadChapter = row },
								)
							}
						}
					}

					// Related Manga
					if (uiState.relatedManga.isNotEmpty()) {
						item(key = "details_related", contentType = "related_strip") {
							Column(
								modifier = Modifier
									.fillMaxWidth()
									.padding(top = 18.dp),
								verticalArrangement = Arrangement.spacedBy(10.dp),
							) {
								Text(
									text = "RELATED TITLES",
									style = MaterialTheme.typography.labelMedium,
									fontSize = 12.sp,
									fontWeight = FontWeight.SemiBold,
									letterSpacing = 0.8.sp,
									color = MaterialTheme.colorScheme.primary,
									modifier = Modifier.padding(horizontal = 16.dp),
								)
								LazyRow(
									contentPadding = PaddingValues(horizontal = 16.dp),
									horizontalArrangement = Arrangement.spacedBy(10.dp),
								) {
									items(
										items = uiState.relatedManga,
										key = { it.id },
										contentType = { "related_card" },
									) { related ->
										MangaCompactGridCard(
											manga = related,
											onClick = {
												MangaTransferCache.put(related)
												onOpenDetails(related)
											},
											modifier = Modifier.width(114.dp),
										)
									}
								}
							}
						}
					}
					}
					}

					val chapterCalloutForIndex: (Int) -> String? = remember(uiState.chapters, chaptersHeaderIndex) {
						{ idx ->
							val firstChapterIdx = chaptersHeaderIndex + 1
							when {
								uiState.chapters.isEmpty() -> null
								idx < chaptersHeaderIndex -> "Top"
								idx == chaptersHeaderIndex -> "Chapters"
								idx in firstChapterIdx until (firstChapterIdx + uiState.chapters.size) -> {
									val row = uiState.chapters[idx - firstChapterIdx]
									val num = row.chapter.number
									when {
										num > 0f && num % 1f == 0f -> "Ch. ${num.toInt()}"
										num > 0f -> "Ch. ${num.toBigDecimal().stripTrailingZeros().toPlainString()}"
										else -> row.title.take(14)
									}
								}
								else -> "Related"
							}
						}
					}

					val targetContinueChapterId = uiState.primaryChapterId
						?.takeIf { uiState.chapters.isNotEmpty() && uiState.totalBranchChapters > 0 }
					val showContinueFab = !isSelectionMode && targetContinueChapterId != null

					NemuriListNavigationOverlay(
						adapter = chapterScrollAdapter,
						hasBottomDock = false,
						visibleOverride = !isSelectionMode,
						extraQuickButtonsBottomOffset = if (!layoutPrefs.isFastScrollLeftHanded && showContinueFab) 72.dp else 0.dp,
						topTrackPadding = 64.dp,
						labelForIndex = chapterCalloutForIndex,
					)

					val showStickyTopBar by remember(chapterListState) {
						derivedStateOf {
							chapterListState.firstVisibleItemIndex > 0 ||
								chapterListState.firstVisibleItemScrollOffset > 120
						}
					}
					AnimatedVisibility(
						visible = showStickyTopBar && !isSelectionMode,
						enter = fadeIn() + slideInVertically { -it },
						exit = fadeOut() + slideOutVertically { -it },
						modifier = Modifier.align(Alignment.TopCenter),
					) {
						Surface(
							color = NemuriTheme.colors.sheet.copy(alpha = 0.96f),
							shadowElevation = 4.dp,
							modifier = Modifier.fillMaxWidth(),
						) {
							Column(modifier = Modifier.fillMaxWidth()) {
								Row(
									modifier = Modifier
										.fillMaxWidth()
										.statusBarsPadding()
										.padding(horizontal = 6.dp, vertical = 4.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
										Icon(
											imageVector = Icons.AutoMirrored.Filled.ArrowBack,
											contentDescription = "Back",
											tint = NemuriTheme.colors.textPrimary,
										)
									}
									Text(
										text = uiState.title,
										style = MaterialTheme.typography.titleMedium,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
										modifier = Modifier
											.weight(1f)
											.padding(horizontal = 4.dp),
									)
									IconButton(
										onClick = {
											if (!uiState.isInLibrary && uiState.isFavouritesQuickAddEnabled) {
												viewModel.quickToggleLibrary()
											} else {
												showCategorySheet = true
											}
										},
										modifier = Modifier.size(40.dp),
									) {
										Icon(
											imageVector = if (uiState.isInLibrary) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
											contentDescription = if (uiState.isInLibrary) "In library" else "Add to library",
											tint = if (uiState.isInLibrary) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
											modifier = Modifier.size(20.dp),
										)
									}
									if (uiState.isRefreshing) {
										Box(
											contentAlignment = Alignment.Center,
											modifier = Modifier.size(40.dp),
										) {
											CircularProgressIndicator(
												color = NemuriTheme.colors.cyan,
												strokeWidth = 2.dp,
												modifier = Modifier.size(18.dp),
											)
										}
									} else {
										IconButton(
											onClick = { viewModel.retry(force = true) },
											modifier = Modifier.size(40.dp),
										) {
											Icon(
												imageVector = Icons.Default.Refresh,
												contentDescription = "Refresh",
												tint = NemuriTheme.colors.textSecondary,
												modifier = Modifier.size(20.dp),
											)
										}
									}
								}
								HorizontalDivider(color = NemuriTheme.colors.border)
							}
						}
					}

					val firstChapterId = remember(uiState.details, uiState.selectedBranch, uiState.chapters, uiState.isReversed) {
						val branchChapters = uiState.details?.chapters?.get(uiState.selectedBranch)
							?: uiState.details?.allChapters
						branchChapters?.firstOrNull()?.id
							?: (if (uiState.isReversed) uiState.chapters.lastOrNull() else uiState.chapters.firstOrNull())?.chapter?.id
					}
					val chapterShortLabel = uiState.primaryChapterShortLabel?.takeIf { it.isNotBlank() } ?: "Ch. 1"
					val continueFabLabel = when {
						uiState.isIncognitoActive -> "Incognito $chapterShortLabel"
						uiState.history == null -> {
							val firstLabel = uiState.primaryChapterShortLabel
								?.takeIf { it.isNotBlank() && it.startsWith("Ch.", ignoreCase = true) }
								?: "Ch. 1"
							"Start $firstLabel"
						}
						uiState.unreadChaptersCount == 0 && uiState.progressPercent >= 0.99f -> "Re-read $chapterShortLabel"
						else -> {
							val targetLabel = uiState.primaryChapterShortLabel?.takeIf { it.isNotBlank() } ?: "Reading"
							"Continue $targetLabel"
						}
					}
					AnimatedVisibility(
						visible = showContinueFab,
						enter = fadeIn() + slideInVertically { it / 2 },
						exit = fadeOut() + slideOutVertically { it / 2 },
						modifier = Modifier
							.align(Alignment.BottomEnd)
							.navigationBarsPadding()
							.padding(end = 16.dp, bottom = 16.dp),
					) {
						DetailsContinueSplitButton(
							label = continueFabLabel,
							targetChapterShortLabel = chapterShortLabel,
							isIncognitoActive = uiState.isIncognitoActive,
							expanded = isContinueFabExpanded,
							canStartFromChapterOne = firstChapterId != null,
							onPrimaryClick = {
								NemuriHaptics.click(context)
								val chapterId = targetContinueChapterId ?: return@DetailsContinueSplitButton
								requestOpenReader(manga, chapterId)
							},
							onReadInIncognito = {
								NemuriHaptics.click(context)
								val chapterId = targetContinueChapterId ?: return@DetailsContinueSplitButton
								launchReaderSession(manga, chapterId, incognito = true)
							},
							onToggleIncognitoMode = viewModel::toggleHeaderIncognito,
							onStartFromChapterOne = {
								NemuriHaptics.click(context)
								val chapterId = firstChapterId ?: return@DetailsContinueSplitButton
								requestOpenReader(manga, chapterId)
							},
							onLocateCurrentChapter = if (uiState.chapters.isNotEmpty()) locateCurrentChapter else null,
						)
					}
				}
			}
		}

		// Multi-select Chapter Bottom Bar
		if (isSelectionMode) {
			val selectionBarShape = NemuriTheme.shapes.sheetShape
			Surface(
				color = NemuriTheme.colors.sheet,
				shape = selectionBarShape,
				modifier = Modifier
					.align(Alignment.BottomCenter)
					.fillMaxWidth()
					.border(1.dp, NemuriTheme.colors.border, selectionBarShape)
					.navigationBarsPadding(),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 12.dp, vertical = 10.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Row(verticalAlignment = Alignment.CenterVertically) {
						IconButton(onClick = viewModel::clearChapterSelection) {
							Icon(Icons.Default.Close, contentDescription = "Cancel selection", tint = NemuriTheme.colors.textPrimary)
						}
						Text(
							text = "${uiState.selectedChapterIds.size} selected",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
					}
					Row(
						modifier = Modifier.horizontalScroll(rememberScrollState()),
						verticalAlignment = Alignment.CenterVertically,
					) {
						IconButton(onClick = viewModel::selectAllChapters) {
							Icon(Icons.Default.SelectAll, contentDescription = "Select all", tint = NemuriTheme.colors.textSecondary)
						}
						TextButton(onClick = viewModel::invertChapterSelection) {
							Text("Invert", color = NemuriTheme.colors.textSecondary)
						}
						IconButton(onClick = viewModel::selectChaptersBelow) {
							Icon(Icons.Default.VerticalAlignBottom, contentDescription = "Select below", tint = NemuriTheme.colors.textSecondary)
						}
						TextButton(onClick = viewModel::selectUnreadChapters) {
							Text("Unread", color = NemuriTheme.colors.cyan)
						}
						IconButton(onClick = { viewModel.markSelectedChaptersRead(true) }) {
							Icon(Icons.Default.DoneAll, contentDescription = "Mark selected as read", tint = NemuriTheme.colors.cyan)
						}
						IconButton(onClick = { viewModel.markSelectedChaptersRead(false) }) {
							Icon(Icons.Default.RadioButtonUnchecked, contentDescription = "Mark selected as unread", tint = NemuriTheme.colors.textSecondary)
						}
						if (!uiState.isLocalOnly) {
							IconButton(onClick = { viewModel.downloadChapters(uiState.selectedChapterIds) }) {
								Icon(Icons.Default.Download, contentDescription = "Download selected", tint = NemuriTheme.colors.cyan)
							}
						}
						val selectedDownloaded = uiState.chapters
							.filter { it.chapter.id in uiState.selectedChapterIds && it.isDownloaded }
							.mapTo(HashSet()) { it.chapter.id }
						if (selectedDownloaded.isNotEmpty()) {
							IconButton(onClick = { viewModel.deleteDownloadedChapters(selectedDownloaded) }) {
								Icon(Icons.Default.DeleteOutline, contentDescription = "Delete selected", tint = NemuriTheme.colors.danger)
							}
						}
					}
				}
			}
		}
	}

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
			onDismiss = { chapterMenuTarget = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.End,
				) {
					TextButton(onClick = { chapterMenuTarget = null }) {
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
						chapterMenuTarget = null
					},
				)
				SheetActionRow(
					icon = Icons.Default.RadioButtonUnchecked,
					label = "Mark This & All Previous as Unread ($previousAndCurrentCount)",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.markChapterAndPrevious(menuChapter.chapter, markAsRead = false)
						chapterMenuTarget = null
					},
				)
				SheetActionRow(
					icon = if (isSingleMarkedRead) Icons.Default.VisibilityOff else Icons.Default.Visibility,
					label = if (isSingleMarkedRead) "Mark Single Chapter Unread" else "Mark Single Chapter Read",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.toggleChapterRead(menuChapter)
						chapterMenuTarget = null
					},
				)
				if (!uiState.isLocalOnly && !menuChapter.isDownloaded) {
					SheetActionRow(
						icon = Icons.Default.Download,
						label = "Download Chapter",
						onClick = {
							NemuriHaptics.click(context)
							viewModel.downloadChapters(listOf(menuChapter.chapter.id))
							chapterMenuTarget = null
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
							chapterMenuTarget = null
						},
					)
				}
				SheetActionRow(
					icon = Icons.Default.SelectAll,
					label = "Select Multiple Chapters",
					onClick = {
						viewModel.toggleChapterSelection(menuChapter.chapter.id)
						chapterMenuTarget = null
					},
				)
				if (!uiState.isLocalOnly && uiState.manga != null) {
					SheetActionRow(
						icon = Icons.Rounded.Public,
						label = "Open in WebView",
						onClick = {
							val target = menuChapter.chapter
							val m = uiState.manga
							chapterMenuTarget = null
							if (m != null) {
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
				newCategoryName = ""
				showCreateCategoryDialog = true
			},
			onRemoveFromLibrary = {
				viewModel.quickToggleLibrary()
				showCategorySheet = false
			},
			onDismiss = { showCategorySheet = false },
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
				showTrackerDialog = false
				onOpenTrackerSettings()
			},
			onDismiss = { showTrackerDialog = false },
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
			onDismiss = { showCoverLightbox = false },
		)
	}

	if (showResonanceDialog) {
		StoryResonanceDialog(
			mangaTitle = uiState.title,
			resonance = resonanceUiState.result,
			isLoading = resonanceUiState.isLoading,
			onRefresh = { viewModel.loadStoryResonance(forceRefresh = true) },
			onOpenParallel = { parallelManga ->
				showResonanceDialog = false
				onOpenDetails(parallelManga)
			},
			onDismiss = { showResonanceDialog = false },
		)
	}

	if (showTitleActionsDialog) {
		val rowShape = NemuriTheme.shapes.tileShape
		NemuriCenteredDialog(
			title = "Title Actions",
			subtitle = uiState.title,
			onDismiss = { showTitleActionsDialog = false },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.End,
				) {
					TextButton(onClick = { showTitleActionsDialog = false }) {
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
							showTitleActionsDialog = false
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
							showTitleActionsDialog = false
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
							showTitleActionsDialog = false
							copyTextWithFeedback("Manga title", uiState.title, "Copied title to clipboard")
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
								showTitleActionsDialog = false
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
				showWhereWasIDialog = false
				onOpenAiSettings()
			},
			onDismiss = { showWhereWasIDialog = false },
		)
	}

	if (showConfirmDeleteAllDownloads) {
		NemuriCenteredDialog(
			title = "Delete Downloaded Chapters?",
			subtitle = "${uiState.downloadedCount} offline chapter(s)",
			onDismiss = { showConfirmDeleteAllDownloads = false },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { showConfirmDeleteAllDownloads = false }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							NemuriHaptics.heavyClick(context)
							val allDlIds = uiState.chapters
								.filter { it.isDownloaded }
								.mapTo(HashSet()) { it.chapter.id }
							viewModel.deleteDownloadedChapters(allDlIds)
							showConfirmDeleteAllDownloads = false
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
			onDismiss = { showDownloadSheet = false },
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
						showDownloadSheet = false
					},
				)
				SheetActionRow(
					icon = Icons.Default.Download,
					label = "Download next 5 chapters",
					onClick = {
						viewModel.downloadNextChapters(5)
						showDownloadSheet = false
					},
				)
				SheetActionRow(
					icon = Icons.Default.DoneAll,
					label = "Download all unread chapters",
					onClick = {
						viewModel.downloadUnreadChapters()
						showDownloadSheet = false
					},
				)
				SheetActionRow(
					icon = Icons.Default.Download,
					label = "Download all chapters",
					onClick = {
						viewModel.downloadChapters(null)
						showDownloadSheet = false
					},
				)
				if (uiState.downloadedCount > 0) {
					HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(vertical = 4.dp))
					SheetActionRow(
						icon = Icons.Default.DeleteOutline,
						label = "Delete all downloaded chapters (${uiState.downloadedCount})",
						tint = NemuriTheme.colors.danger,
						onClick = {
							showDownloadSheet = false
							showConfirmDeleteAllDownloads = true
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
			onDismiss = { showChaptersFilterSheet = false },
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
								showChaptersFilterSheet = false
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
			onDismiss = { pendingDeleteDownloadChapter = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { pendingDeleteDownloadChapter = null }) {
						Text("Cancel", color = NemuriTheme.colors.textMuted)
					}
					Button(
						onClick = {
							val chId = targetRow.chapter.id
							pendingDeleteDownloadChapter = null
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
							viewModel.createAndAddCategory(newCategoryName)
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
			onDismiss = { pendingNsfwLaunch = null },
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
						pendingNsfwLaunch = null
						launchReaderSession(nsfwManga, chId, incognito = true)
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
						pendingNsfwLaunch = null
						launchReaderSession(nsfwManga, chId, incognito = false)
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
							pendingNsfwLaunch = null
							launchReaderSession(nsfwManga, chId, incognito = true)
						},
					) {
						Text("Always enable for 18+", color = NemuriTheme.colors.cyan)
					}
					TextButton(
						onClick = {
							val chId = activeNsfwLaunch.chapterId
							viewModel.setIncognitoForNsfw(TriStateOption.DISABLED)
							pendingNsfwLaunch = null
							launchReaderSession(nsfwManga, chId, incognito = false)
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
			onDismiss = { showDisplayOptionsSheet = false },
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
							.clickable { handleDetailsUiModeChange(mode) },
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
			onDismiss = { showStatsSheet = false },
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

private data class PendingNsfwLaunch(val chapterId: Long?)

internal fun formatDurationShort(durationMs: Long): String {
	val totalMinutes = TimeUnit.MILLISECONDS.toMinutes(durationMs)
	val hours = totalMinutes / 60
	val mins = totalMinutes % 60
	return when {
		hours > 0 -> "${hours}h ${mins}m"
		totalMinutes > 0 -> "${totalMinutes}m"
		else -> "${TimeUnit.MILLISECONDS.toSeconds(durationMs)}s"
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterRowView(
	row: ChapterRowItem,
	isSelectionMode: Boolean,
	isSelected: Boolean,
	showDownloadButton: Boolean,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
	onDownloadClick: () -> Unit,
	onDeleteLocalClick: () -> Unit,
) {
	val rowShape = NemuriTheme.shapes.tileShape
	Surface(
		color = when {
			isSelected -> NemuriTheme.colors.tealContainer
			row.isCurrent -> NemuriTheme.colors.surfaceElevated
			else -> NemuriTheme.colors.card
		},
		shape = rowShape,
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp, vertical = 3.dp)
			.border(
				width = if (isSelected || row.isCurrent) 1.2.dp else 1.dp,
				color = when {
					isSelected -> NemuriTheme.colors.cyan
					row.isCurrent -> NemuriTheme.colors.cyan.copy(alpha = 0.55f)
					NemuriTheme.isSharpTacticalGeometry -> NemuriTheme.colors.border
					else -> NemuriTheme.colors.border.copy(alpha = 0.35f)
				},
				shape = rowShape,
			)
			.clip(rowShape)
			.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(10.dp),
		) {
			if (isSelectionMode) {
				Icon(
					imageVector = if (isSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
					contentDescription = null,
					tint = if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textMuted,
					modifier = Modifier.size(20.dp),
				)
			} else if (row.isNew) {
				Box(
					modifier = Modifier
						.size(8.dp)
						.background(NemuriTheme.colors.cyan, NemuriTheme.shapes.pillOrSquare),
				)
			}

			Column(
				modifier = Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(2.dp),
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Text(
						text = row.title,
						style = MaterialTheme.typography.titleSmall,
						fontWeight = if (row.isCurrent) FontWeight.Bold else FontWeight.Medium,
						color = when {
							row.isCurrent -> NemuriTheme.colors.cyan
							row.isRead -> NemuriTheme.colors.textDim
							else -> NemuriTheme.colors.textPrimary
						},
						maxLines = 2,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f, fill = false),
					)
					if (row.isBookmarked) {
						Icon(
							imageVector = Icons.Default.Bookmark,
							contentDescription = "Bookmarked",
							tint = NemuriTheme.colors.amber,
							modifier = Modifier.size(14.dp),
						)
					}
				}
				if (row.subtitle.isNotBlank()) {
					Text(
						text = row.subtitle,
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}

			if (!isSelectionMode) {
				when {
					row.isDownloaded -> {
						IconButton(
							onClick = onDeleteLocalClick,
							modifier = Modifier.size(44.dp),
						) {
							Icon(
								imageVector = Icons.Default.CloudDone,
								contentDescription = "Downloaded (tap to remove)",
								tint = NemuriTheme.colors.healthy,
								modifier = Modifier.size(18.dp),
							)
						}
					}

					showDownloadButton -> {
						IconButton(
							onClick = onDownloadClick,
							modifier = Modifier.size(44.dp),
						) {
							Icon(
								imageVector = Icons.Default.Download,
								contentDescription = "Download chapter",
								tint = NemuriTheme.colors.textSecondary,
								modifier = Modifier.size(18.dp),
							)
						}
					}
				}
			}
		}
	}
}

@Composable
internal fun SheetActionRow(
	icon: androidx.compose.ui.graphics.vector.ImageVector,
	label: String,
	tint: Color = NemuriTheme.colors.textPrimary,
	onClick: () -> Unit,
) {
	val actionRowShape = NemuriTheme.shapes.tileShape
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = actionRowShape,
		modifier = Modifier
			.fillMaxWidth()
			.clip(actionRowShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
			Text(text = label, style = MaterialTheme.typography.bodyMedium, color = tint)
		}
	}
}

@Composable
internal fun DetailsChallengeView(
	title: String,
	message: String,
	actionLabel: String,
	onAction: () -> Unit,
	onRetry: () -> Unit,
	onMigrate: () -> Unit,
) {
	Column(
		modifier = Modifier
			.fillMaxSize()
			.padding(28.dp),
		verticalArrangement = Arrangement.Center,
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(title, style = MaterialTheme.typography.titleMedium, color = NemuriTheme.colors.textPrimary)
		Spacer(modifier = Modifier.height(8.dp))
		Text(message, style = MaterialTheme.typography.bodyMedium, color = NemuriTheme.colors.textMuted)
		Spacer(modifier = Modifier.height(16.dp))
		FlowRow(
			horizontalArrangement = Arrangement.spacedBy(10.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Button(
				onClick = onAction,
				colors = ButtonDefaults.buttonColors(containerColor = NemuriTheme.colors.cyan, contentColor = NemuriTheme.colors.onCyan),
			) {
				Text(actionLabel)
			}
			TextButton(onClick = onRetry) {
				Text("Retry", color = NemuriTheme.colors.cyan)
			}
			TextButton(onClick = onMigrate) {
				Text("Find Alternative", color = NemuriTheme.colors.textSecondary)
			}
		}
	}
}

@Composable
internal fun DetailsInlineChallengeBanner(
	title: String,
	message: String,
	actionLabel: String,
	onAction: () -> Unit,
	onRetry: (() -> Unit)? = null,
	onMigrate: (() -> Unit)? = null,
) {
	val bannerShape = NemuriTheme.shapes.tileShape
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = bannerShape,
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp, vertical = 6.dp)
			.border(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.6f), bannerShape),
	) {
		Column(
			modifier = Modifier.padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Text(title, style = MaterialTheme.typography.titleSmall, color = NemuriTheme.colors.amber)
			Text(message, style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(4.dp),
			) {
				TextButton(onClick = onAction) {
					Text(actionLabel, color = NemuriTheme.colors.cyan)
				}
				if (onRetry != null) {
					TextButton(onClick = onRetry) {
						Text("Retry", color = NemuriTheme.colors.textPrimary)
					}
				}
				if (onMigrate != null) {
					TextButton(onClick = onMigrate) {
						Text("Find Alternative", color = NemuriTheme.colors.textSecondary)
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsSynopsisSection(
	manga: Manga,
	uiState: MangaDetailsUiState,
	descriptionExpanded: Boolean,
	onToggleExpanded: () -> Unit,
	onToggleTranslation: () -> Unit,
	onOpenSourceBrowse: (String, String?) -> Unit,
) {
	val isUltra = uiState.detailsUiMode == DetailsUiMode.ULTRA_COMPACT
	val translated = uiState.translatedSynopsis
	val activeSynopsis = if (uiState.showTranslatedSynopsis && !translated.isNullOrBlank()) {
		translated
	} else {
		uiState.descriptionText
	}
	val tagShape = NemuriTheme.shape(6.dp)
	val pillShape = NemuriTheme.pillShape()

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.animateContentSize(nemuriSpatialSpring())
			.padding(horizontal = 16.dp, vertical = if (isUltra) 3.dp else 6.dp),
		verticalArrangement = Arrangement.spacedBy(if (isUltra) 6.dp else 8.dp),
	) {
		if (isUltra && !descriptionExpanded) {
			val cardShape = NemuriTheme.shape(10.dp)
			val previewText = activeSynopsis.takeIf { it.isNotBlank() }
				?: "Synopsis & ${manga.tags.size} tags"
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = cardShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(min = DETAILS_COMPACT_CONTROL_HEIGHT)
					.clip(cardShape)
					.clickable(onClick = onToggleExpanded),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = previewText,
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textSecondary,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f),
					)
					if (manga.tags.isNotEmpty()) {
						Surface(
							color = NemuriTheme.colors.card,
							shape = pillShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
						) {
							Text(
								text = "${manga.tags.size} tags",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
								modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
							)
						}
					}
					Icon(
						imageVector = Icons.Default.ExpandMore,
						contentDescription = "Expand synopsis and tags",
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(18.dp),
					)
				}
			}
		} else {
			if (uiState.descriptionText.isNotBlank()) {
				val isTranslatedView = uiState.showTranslatedSynopsis && !uiState.translatedSynopsis.isNullOrBlank()
				val translateShape = NemuriTheme.shape(6.dp)
				Column(
					modifier = Modifier.fillMaxWidth(),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = "Description",
							fontSize = 13.sp,
							fontWeight = FontWeight.SemiBold,
							color = MaterialTheme.colorScheme.onSurface,
						)
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							Surface(
								color = if (isTranslatedView) {
									MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
								} else {
									Color.Transparent
								},
								shape = translateShape,
								border = BorderStroke(
									width = 1.dp,
									color = if (isTranslatedView) {
										MaterialTheme.colorScheme.primary
									} else {
										MaterialTheme.colorScheme.outlineVariant
									},
								),
								modifier = Modifier
									.height(32.dp)
									.clip(translateShape)
									.clickable(enabled = !uiState.isTranslatingSynopsis, onClick = onToggleTranslation),
							) {
								Row(
									modifier = Modifier
										.fillMaxHeight()
										.padding(horizontal = 10.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(4.dp),
								) {
									if (uiState.isTranslatingSynopsis) {
										CircularProgressIndicator(
											color = MaterialTheme.colorScheme.primary,
											strokeWidth = 1.6.dp,
											modifier = Modifier.size(11.dp),
										)
									}
									Text(
										text = if (isTranslatedView) "Original" else "Translate",
										fontSize = 11.5.sp,
										fontWeight = FontWeight.SemiBold,
										color = if (isTranslatedView) {
											MaterialTheme.colorScheme.primary
										} else {
											MaterialTheme.colorScheme.onSurfaceVariant
										},
										maxLines = 1,
									)
								}
							}
							Text(
								text = if (descriptionExpanded) "Less ▴" else "More ▾",
								fontSize = 12.5.sp,
								fontWeight = FontWeight.SemiBold,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier
									.clip(NemuriTheme.shape(4.dp))
									.clickable(onClick = onToggleExpanded)
									.padding(horizontal = 2.dp, vertical = 2.dp),
							)
						}
					}
					Text(
						text = activeSynopsis,
						fontSize = 13.sp,
						lineHeight = 18.sp,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier
							.fillMaxWidth()
							.clip(NemuriTheme.shape(8.dp))
							.clickable(onClick = onToggleExpanded),
					)
				}
			}

			if (manga.tags.isNotEmpty()) {
				val renderTagChip: @Composable (MangaTag) -> Unit = { tag ->
					Surface(
						color = MaterialTheme.colorScheme.surfaceContainer,
						shape = tagShape,
						border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
						modifier = Modifier
							.height(26.dp)
							.clip(tagShape)
							.clickable(enabled = !uiState.isLocalOnly) {
								onOpenSourceBrowse(manga.source.name, tag.title)
							},
					) {
						Box(
							contentAlignment = Alignment.Center,
							modifier = Modifier
								.fillMaxHeight()
								.padding(horizontal = 9.dp),
						) {
							Text(
								text = tag.title,
								fontSize = 11.5.sp,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
							)
						}
					}
				}

				if (descriptionExpanded) {
					FlowRow(
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						manga.tags.forEach { tag -> renderTagChip(tag) }
					}
				} else {
					LazyRow(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						items(manga.tags.toList(), key = { it.key }) { tag ->
							renderTagChip(tag)
						}
					}
				}
			}

			if (isUltra && descriptionExpanded && uiState.descriptionText.isBlank() && manga.tags.isNotEmpty()) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.End,
				) {
					Text(
						text = "Less ▴",
						fontSize = 12.5.sp,
						fontWeight = FontWeight.SemiBold,
						color = MaterialTheme.colorScheme.primary,
						modifier = Modifier
							.clip(NemuriTheme.shape(4.dp))
							.clickable(onClick = onToggleExpanded)
							.padding(horizontal = 4.dp, vertical = 2.dp),
					)
				}
			}
		}
	}
}

internal data class DetailsScrollTarget(
	val index: Int,
	val scrollOffset: Int,
)

internal fun resolveDetailsModeSwitchScrollTarget(
	anchorKey: Any?,
	anchorOffset: Int,
	targetMode: DetailsUiMode,
	hasInlineBanner: Boolean,
	hasSynopsisOrTags: Boolean,
	hasAiRecap: Boolean,
	hasBranches: Boolean,
	chapterIds: List<Long>,
	hasRelatedManga: Boolean,
): DetailsScrollTarget {
	if (anchorKey == null || anchorKey == "details_hero" || anchorKey == "details_actions") {
		return DetailsScrollTarget(index = 0, scrollOffset = 0)
	}
	val clampedOffset = anchorOffset.coerceAtLeast(0)
	var idx = 1
	if (hasInlineBanner) {
		if (anchorKey == "details_cf_banner" || anchorKey == "details_interactive_banner" || anchorKey == "details_err_banner") {
			return DetailsScrollTarget(idx, clampedOffset)
		}
		idx++
	}
	if (hasSynopsisOrTags) {
		if (anchorKey == "details_synopsis") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	}
	if (hasAiRecap) {
		if (anchorKey == "details_ai_recap") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	}
	if (hasBranches) {
		if (anchorKey == "details_branches") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	}
	if (anchorKey == "details_chapters_header") {
		return DetailsScrollTarget(idx, clampedOffset)
	}
	idx++
	if (chapterIds.isEmpty()) {
		if (anchorKey == "details_chapters_empty") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	} else {
		if (anchorKey is Long) {
			val chIdx = chapterIds.indexOf(anchorKey)
			if (chIdx >= 0) return DetailsScrollTarget(idx + chIdx, clampedOffset)
		}
		idx += chapterIds.size
	}
	if (hasRelatedManga && anchorKey == "details_related") {
		return DetailsScrollTarget(idx, clampedOffset)
	}
	return DetailsScrollTarget(index = 0, scrollOffset = 0)
}

private class DetailsScrollDirectionTracker(
	var previousIndex: Int,
	var previousScrollOffset: Int,
)

@Composable
internal fun LazyListState.isScrollingUp(): Boolean {
	var scrollingUp by remember(this) { mutableStateOf(true) }
	LaunchedEffect(this) {
		var prevIndex = firstVisibleItemIndex
		var prevOffset = firstVisibleItemScrollOffset
		snapshotFlow { firstVisibleItemIndex to firstVisibleItemScrollOffset }
			.collect { (curIndex, curOffset) ->
				val up = when {
					curIndex == 0 && curOffset == 0 -> true
					prevIndex != curIndex -> prevIndex > curIndex
					else -> prevOffset >= curOffset
				}
				prevIndex = curIndex
				prevOffset = curOffset
				scrollingUp = up
			}
	}
	return scrollingUp
}

