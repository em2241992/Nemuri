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
	var showAltTitlesSheet by rememberSaveable { mutableStateOf(false) }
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
					val pendingCf = uiState.pendingCloudFlare
					val pendingInteractive = uiState.pendingInteractive
					val errMessage = uiState.errorMessage
					if (pendingCf != null) {
						item(key = "details_cf_banner", contentType = "banner") {
							DetailsInlineChallengeBanner(
								title = "Cloudflare protection active",
								message = errMessage ?: "Solve verification in WebView to refresh chapters.",
								actionLabel = "Solve in WebView",
								onAction = { cfLauncher.launch(pendingCf) },
								onRetry = { viewModel.retry(force = true) },
								onMigrate = { onOpenMigrate(manga.id) },
							)
						}
					} else if (pendingInteractive != null) {
						item(key = "details_interactive_banner", contentType = "banner") {
							DetailsInlineChallengeBanner(
								title = "Sign-in required",
								message = errMessage ?: "Complete verification in WebView and refresh.",
								actionLabel = "Solve in WebView",
								onAction = { browserLauncher.launch(pendingInteractive) },
								onRetry = { viewModel.retry(force = true) },
								onMigrate = { onOpenMigrate(manga.id) },
							)
						}
					} else if (errMessage != null) {
						val challengeUrl = uiState.publicUrl.takeIf {
							it.isNotBlank() && errMessage.isLikelyChallengeErrorMessage()
						}
						item(key = "details_err_banner", contentType = "banner") {
							DetailsInlineChallengeBanner(
								title = if (challengeUrl != null) "HTTP 403 / Verification required" else "Refresh failed",
								message = errMessage,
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

	MangaDetailsModalsAndSheets(
		uiState = uiState,
		resonanceUiState = resonanceUiState,
		codexUiState = codexUiState,
		loadedManga = loadedManga,
		viewModel = viewModel,
		chapterMenuTarget = chapterMenuTarget,
		onDismissChapterMenu = { chapterMenuTarget = null },
		pendingDeleteDownloadChapter = pendingDeleteDownloadChapter,
		onDismissPendingDeleteDownload = { pendingDeleteDownloadChapter = null },
		showCategorySheet = showCategorySheet,
		onDismissCategorySheet = { showCategorySheet = false },
		onShowCreateCategoryDialog = { showCreateCategoryDialog = true },
		showTrackerDialog = showTrackerDialog,
		onDismissTrackerDialog = { showTrackerDialog = false },
		showCoverLightbox = showCoverLightbox,
		onDismissCoverLightbox = { showCoverLightbox = false },
		showResonanceDialog = showResonanceDialog,
		onDismissResonanceDialog = { showResonanceDialog = false },
		showTitleActionsDialog = showTitleActionsDialog,
		onDismissTitleActionsDialog = { showTitleActionsDialog = false },
		showAltTitlesSheet = showAltTitlesSheet,
		onShowAltTitlesSheet = { showAltTitlesSheet = true },
		onDismissAltTitlesSheet = { showAltTitlesSheet = false },
		showWhereWasIDialog = showWhereWasIDialog,
		onDismissWhereWasIDialog = { showWhereWasIDialog = false },
		showDownloadSheet = showDownloadSheet,
		onDismissDownloadSheet = { showDownloadSheet = false },
		onShowConfirmDeleteAllDownloads = { showConfirmDeleteAllDownloads = true },
		showConfirmDeleteAllDownloads = showConfirmDeleteAllDownloads,
		onDismissConfirmDeleteAllDownloads = { showConfirmDeleteAllDownloads = false },
		showChaptersFilterSheet = showChaptersFilterSheet,
		onDismissChaptersFilterSheet = { showChaptersFilterSheet = false },
		showDisplayOptionsSheet = showDisplayOptionsSheet,
		onDismissDisplayOptionsSheet = { showDisplayOptionsSheet = false },
		showStatsSheet = showStatsSheet,
		onDismissStatsSheet = { showStatsSheet = false },
		showCreateCategoryDialog = showCreateCategoryDialog,
		onDismissCreateCategoryDialog = { showCreateCategoryDialog = false },
		newCategoryName = newCategoryName,
		onNewCategoryNameChange = { newCategoryName = it },
		pendingNsfwLaunch = pendingNsfwLaunch,
		onDismissPendingNsfwLaunch = { pendingNsfwLaunch = null },
		onCopyTextWithFeedback = ::copyTextWithFeedback,
		onLaunchReaderSession = ::launchReaderSession,
		onOpenDetails = onOpenDetails,
		onOpenGlobalSearch = onOpenGlobalSearch,
		onOpenMigrate = onOpenMigrate,
		onOpenTrackerSettings = onOpenTrackerSettings,
		onOpenAiSettings = onOpenAiSettings,
		onDetailsUiModeChange = handleDetailsUiModeChange,
	)
}
