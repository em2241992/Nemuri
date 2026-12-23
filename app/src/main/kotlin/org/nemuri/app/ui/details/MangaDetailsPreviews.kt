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

private fun previewMangaDetailsSample(mode: DetailsUiMode): Pair<Manga, MangaDetailsUiState> {
	val sampleChapters = listOf(
		MangaChapter(
			id = 20L,
			title = "Vol.3 Ch.20: Rain at the Station After the Long Autumn Festival Fireworks",
			number = 20f,
			volume = 3,
			url = "/ch/20",
			scanlator = "Sleepy Scans",
			uploadDate = 1_760_000_000_000L,
			branch = null,
			source = LocalMangaSource,
		),
		MangaChapter(
			id = 19L,
			title = "Vol.3 Ch.19: Unspoken Promise",
			number = 19f,
			volume = 3,
			url = "/ch/19",
			scanlator = "Sleepy Scans",
			uploadDate = 1_759_300_000_000L,
			branch = null,
			source = LocalMangaSource,
		),
		MangaChapter(
			id = 18L,
			title = "Vol.3 Ch.18: Infirmary Confession",
			number = 18f,
			volume = 3,
			url = "/ch/18",
			scanlator = "Sleepy Scans",
			uploadDate = 1_758_600_000_000L,
			branch = null,
			source = LocalMangaSource,
		),
		MangaChapter(
			id = 17L,
			title = "Vol.3 Ch.17: After School Rain",
			number = 17f,
			volume = 3,
			url = "/ch/17",
			scanlator = "Sleepy Scans",
			uploadDate = 1_757_900_000_000L,
			branch = null,
			source = LocalMangaSource,
		),
		MangaChapter(
			id = 16L,
			title = "Vol.2 Ch.16: Rooftop Lunchtime Strategy",
			number = 16f,
			volume = 2,
			url = "/ch/16",
			scanlator = "Sleepy Scans",
			uploadDate = 1_757_200_000_000L,
			branch = null,
			source = LocalMangaSource,
		),
		MangaChapter(
			id = 15L,
			title = "Vol.2 Ch.15: Notes Passed Across the Hallway",
			number = 15f,
			volume = 2,
			url = "/ch/15",
			scanlator = "Sleepy Scans",
			uploadDate = 1_756_500_000_000L,
			branch = null,
			source = LocalMangaSource,
		),
	)
	val sampleTags = setOf(
		MangaTag(title = "Drama", key = "drama", source = LocalMangaSource),
		MangaTag(title = "Slice of Life", key = "sol", source = LocalMangaSource),
		MangaTag(title = "Psychological", key = "psych", source = LocalMangaSource),
		MangaTag(title = "School Life", key = "school", source = LocalMangaSource),
		MangaTag(title = "Romance", key = "romance", source = LocalMangaSource),
		MangaTag(title = "Coming of Age", key = "coming_of_age", source = LocalMangaSource),
		MangaTag(title = "Award Winning", key = "award_winning", source = LocalMangaSource),
	)
	val sampleManga = Manga(
		id = 42_001L,
		title = "Asahina Wakaba & Her Chubby-Cheeked Boyfriend: The Complete After-School Chronicles & Deluxe Epilogue Edition",
		altTitles = setOf("Asahina Wakaba to Marumaru na Kareshi • 朝比奈若葉と○○な彼氏"),
		url = "/title/42001",
		publicUrl = "https://example.invalid/title/42001",
		rating = 0.87f,
		contentRating = null,
		coverUrl = null,
		tags = sampleTags,
		state = MangaState.ONGOING,
		authors = setOf("Haruaki Kurosawa", "Hikaru Sakurai"),
		largeCoverUrl = null,
		description = "Tired of playing someone else's role just to keep the peace in her classroom, Wakaba finds an unexpected confidant in Haruto after an impulsive dare leads to an honest conversation behind the gymnasium. What begins as a clumsy fake-dating pact slowly untangles years of unspoken anxiety, quiet bullying, and the courage it takes to choose sincerity over appearances.",
		chapters = sampleChapters,
		source = LocalMangaSource,
	)
	val sampleRows = listOf(
		ChapterRowItem(
			chapter = sampleChapters[0],
			title = "Ch. 20 — Rain at the Station After the Long Autumn Festival Fireworks",
			subtitle = "Sleepy Scans • 2 days ago",
			isDownloaded = false,
			isCurrent = false,
			isRead = false,
			isNew = true,
			isBookmarked = false,
		),
		ChapterRowItem(
			chapter = sampleChapters[1],
			title = "Ch. 19 — Unspoken Promise",
			subtitle = "Sleepy Scans • 5 days ago",
			isDownloaded = true,
			isCurrent = false,
			isRead = false,
			isNew = true,
			isBookmarked = false,
		),
		ChapterRowItem(
			chapter = sampleChapters[2],
			title = "Ch. 18 — Infirmary Confession",
			subtitle = "Sleepy Scans • Reading p. 6",
			isDownloaded = true,
			isCurrent = true,
			isRead = false,
			isNew = false,
			isBookmarked = true,
		),
		ChapterRowItem(
			chapter = sampleChapters[3],
			title = "Ch. 17 — After School Rain",
			subtitle = "Sleepy Scans • Completed",
			isDownloaded = true,
			isCurrent = false,
			isRead = true,
			isNew = false,
			isBookmarked = false,
		),
		ChapterRowItem(
			chapter = sampleChapters[4],
			title = "Ch. 16 — Rooftop Lunchtime Strategy",
			subtitle = "Sleepy Scans • Completed",
			isDownloaded = true,
			isCurrent = false,
			isRead = true,
			isNew = false,
			isBookmarked = false,
		),
		ChapterRowItem(
			chapter = sampleChapters[5],
			title = "Ch. 15 — Notes Passed Across the Hallway",
			subtitle = "Sleepy Scans • Completed",
			isDownloaded = false,
			isCurrent = false,
			isRead = true,
			isNew = false,
			isBookmarked = false,
		),
	)
	val state = MangaDetailsUiState(
		mangaId = sampleManga.id,
		manga = sampleManga,
		title = sampleManga.title,
		altTitle = "Asahina Wakaba to Marumaru na Kareshi • 朝比奈若葉と○○な彼氏",
		sourceTitle = "MangaDex",
		authorsLabel = "Haruaki Kurosawa, Hikaru Sakurai",
		statusLabel = "Ongoing",
		formatBadge = "Manga",
		ratingLabel = "★ 8.7",
		descriptionText = sampleManga.description.orEmpty(),
		publicUrl = sampleManga.publicUrl,
		isLocalOnly = false,
		isInLibrary = true,
		memberCategoryIds = setOf(1L),
		history = MangaHistory(
			createdAt = Instant.EPOCH,
			updatedAt = Instant.EPOCH,
			chapterId = 18L,
			page = 6,
			scroll = 0,
			percent = 0.43f,
			chaptersCount = 42,
		),
		progressPercent = 0.43f,
		primaryActionLabel = "Continue Ch. 18",
		primaryChapterId = 18L,
		primaryChapterShortLabel = "Ch. 18",
		currentChapterPosition = 18,
		totalBranchChapters = 42,
		unreadChaptersCount = 24,
		downloadedCount = 6,
		newChaptersCount = 2,
		chapters = sampleRows,
		isLoading = false,
		aiRecap = MangaAiRecapEntity(
			mangaId = sampleManga.id,
			lastChapterId = 18L,
			chaptersReadCount = 18,
			summaryText = "Wakaba confided in Haruto after the infirmary confrontation, shifting their faux-dating arrangement into genuine trust. Paused at Ch. 18.",
			engineUsed = "Gemini Nano • Brief",
			isAiGenerated = true,
			updatedAt = 0L,
		),
		recapEngineBadgeLabel = "Gemini Nano",
		recapDepth = RecapDepth.BRIEF,
		detailsUiMode = mode,
	)
	return sampleManga to state
}

@Composable
private fun MangaDetailsPreviewCanvas(
	initialMode: DetailsUiMode,
	modifier: Modifier = Modifier,
) {
	val (manga, baseState) = remember(initialMode) { previewMangaDetailsSample(initialMode) }
	var uiState by remember(initialMode) { mutableStateOf(baseState) }
	var descriptionExpanded by remember(initialMode) { mutableStateOf(false) }
	val listState = rememberLazyListState()
	val chapterIds = remember(uiState.chapters) { uiState.chapters.map { it.chapter.id } }

	var pendingAnchor by remember { mutableStateOf<Pair<Any?, Int>?>(null) }
	var lastMode by remember(initialMode) { mutableStateOf(uiState.detailsUiMode) }
	LaunchedEffect(uiState.detailsUiMode) {
		if (uiState.detailsUiMode != lastMode) {
			val (anchorKey, anchorOffset) = pendingAnchor ?: run {
				val firstVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull()
				firstVisible?.key to listState.firstVisibleItemScrollOffset
			}
			pendingAnchor = null
			val target = resolveDetailsModeSwitchScrollTarget(
				anchorKey = anchorKey,
				anchorOffset = anchorOffset,
				targetMode = uiState.detailsUiMode,
				hasInlineBanner = false,
				hasSynopsisOrTags = true,
				hasAiRecap = true,
				hasBranches = false,
				chapterIds = chapterIds,
				hasRelatedManga = false,
			)
			listState.scrollToItem(target.index, target.scrollOffset)
			lastMode = uiState.detailsUiMode
		}
	}

	val toolbar: @Composable () -> Unit = {
		DetailsTopToolbar(
			uiState = uiState,
			onBack = {},
			onToggleIncognito = { uiState = uiState.copy(isIncognitoActive = !uiState.isIncognitoActive) },
			onRefresh = {},
			onOpenBrowser = {},
			onOpenDownloads = {},
			onOpenStats = {},
			onOpenMigrate = {},
			onOpenDisplayOptions = {
				val nextMode = when (uiState.detailsUiMode) {
					DetailsUiMode.EXPRESSIVE -> DetailsUiMode.COMPACT
					DetailsUiMode.COMPACT -> DetailsUiMode.ULTRA_COMPACT
					DetailsUiMode.ULTRA_COMPACT -> DetailsUiMode.EXPRESSIVE
				}
				val firstVisible = listState.layoutInfo.visibleItemsInfo.firstOrNull()
				pendingAnchor = (firstVisible?.key to listState.firstVisibleItemScrollOffset)
				uiState = uiState.copy(detailsUiMode = nextMode)
			},
		)
	}

	val isContinueFabExpanded = listState.isScrollingUp()
	val chapterShortLabel = uiState.primaryChapterShortLabel?.takeIf { it.isNotBlank() } ?: "Ch. 18"
	val continueFabLabel = if (uiState.isIncognitoActive) {
		"Incognito $chapterShortLabel"
	} else {
		"Continue $chapterShortLabel"
	}

	Box(
		modifier = modifier
			.fillMaxSize()
			.background(NemuriTheme.colors.background),
	) {
		LazyColumn(
			state = listState,
			modifier = Modifier.fillMaxSize(),
			contentPadding = PaddingValues(bottom = 88.dp),
		) {
			item(key = "details_hero", contentType = "hero") {
				when (uiState.detailsUiMode) {
					DetailsUiMode.EXPRESSIVE -> DetailsExpressiveHeader(
						manga = manga,
						uiState = uiState,
						sharedCoverKey = "preview-centered",
						toolbar = toolbar,
						onToggleLibrary = { uiState = uiState.copy(isInLibrary = !uiState.isInLibrary) },
						onOpenCategories = {},
						onOpenMigrate = {},
						onOpenSourceBrowse = {},
					)

					DetailsUiMode.COMPACT -> DetailsCompactHeader(
						manga = manga,
						uiState = uiState,
						sharedCoverKey = "preview-compact",
						toolbar = toolbar,
						onToggleLibrary = { uiState = uiState.copy(isInLibrary = !uiState.isInLibrary) },
						onOpenCategories = {},
						onOpenSourceBrowse = {},
					)

					DetailsUiMode.ULTRA_COMPACT -> DetailsUltraCompactHeader(
						manga = manga,
						uiState = uiState,
						sharedCoverKey = "preview-ultra",
						toolbar = toolbar,
						onToggleLibrary = { uiState = uiState.copy(isInLibrary = !uiState.isInLibrary) },
						onOpenCategories = {},
						onOpenSourceBrowse = {},
					)
				}
			}

			item(key = "details_synopsis", contentType = "synopsis") {
				DetailsSynopsisSection(
					manga = manga,
					uiState = uiState,
					descriptionExpanded = descriptionExpanded,
					onToggleExpanded = { descriptionExpanded = !descriptionExpanded },
					onToggleTranslation = {},
					onOpenSourceBrowse = { _, _ -> },
				)
			}

			item(key = "details_ai_recap", contentType = "ai_recap") {
				DetailsAiActionPillsRow(
					showResonance = true,
					showWhereWasI = true,
					resonanceMatchPercent = 91,
					onOpenResonance = {},
					onOpenWhereWasI = {},
				)
			}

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
								text = "${uiState.totalBranchChapters} Chapter(s)",
								style = MaterialTheme.typography.titleMedium,
								color = NemuriTheme.colors.textPrimary,
							)
							Text(
								text = "${uiState.downloadedCount} downloaded • ${uiState.newChaptersCount} new",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.cyan,
							)
						}
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							Surface(
								color = NemuriTheme.colors.tealContainer,
								shape = pillShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
								modifier = Modifier.height(DETAILS_COMPACT_CONTROL_HEIGHT),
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
							IconButton(
								onClick = {},
								modifier = Modifier.size(DETAILS_COMPACT_CONTROL_HEIGHT),
							) {
								Icon(
									imageVector = Icons.Default.SwapVert,
									contentDescription = "Reverse order",
									tint = NemuriTheme.colors.textSecondary,
								)
							}
							IconButton(
								onClick = {},
								modifier = Modifier.size(DETAILS_COMPACT_CONTROL_HEIGHT),
							) {
								Icon(
									imageVector = Icons.Default.FilterList,
									contentDescription = "Sort and filter chapters",
									tint = NemuriTheme.colors.textSecondary,
								)
							}
						}
					}
				}
			}

			items(
				items = uiState.chapters,
				key = { it.chapter.id },
				contentType = { "chapter_row" },
			) { row ->
				ChapterRowView(
					row = row,
					isSelectionMode = false,
					isSelected = false,
					showDownloadButton = true,
					onClick = {},
					onLongClick = {},
					onDownloadClick = {},
					onDeleteLocalClick = {},
				)
			}
		}

		DetailsContinueSplitButton(
			label = continueFabLabel,
			targetChapterShortLabel = chapterShortLabel,
			isIncognitoActive = uiState.isIncognitoActive,
			expanded = isContinueFabExpanded,
			canStartFromChapterOne = true,
			onPrimaryClick = {},
			onReadInIncognito = {},
			onToggleIncognitoMode = { uiState = uiState.copy(isIncognitoActive = !uiState.isIncognitoActive) },
			onStartFromChapterOne = {},
			modifier = Modifier
				.align(Alignment.BottomEnd)
				.padding(end = 16.dp, bottom = 16.dp),
		)
	}
}

@Preview(
	name = "Centered — Veri-Lys Light",
	group = "Veri-Lys Details Modes",
	uiMode = Configuration.UI_MODE_NIGHT_NO,
	widthDp = 412,
	heightDp = 892,
	showBackground = true,
	backgroundColor = 0xFFE2EFFB,
)
@Preview(
	name = "Centered — Veri-Lys Dark",
	group = "Veri-Lys Details Modes",
	uiMode = Configuration.UI_MODE_NIGHT_YES,
	widthDp = 412,
	heightDp = 892,
	showBackground = true,
	backgroundColor = 0xFF0E1624,
)
@Composable
private fun MangaDetailsCenteredPreview() {
	NemuriTheme(
		themeMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
		colorScheme = ColorScheme.VERI_LYS_ICY_BLUE,
	) {
		MangaDetailsPreviewCanvas(initialMode = DetailsUiMode.EXPRESSIVE)
	}
}

@Preview(
	name = "Compact — Veri-Lys Light",
	group = "Veri-Lys Details Modes",
	uiMode = Configuration.UI_MODE_NIGHT_NO,
	widthDp = 412,
	heightDp = 892,
	showBackground = true,
	backgroundColor = 0xFFE2EFFB,
)
@Preview(
	name = "Compact — Veri-Lys Dark",
	group = "Veri-Lys Details Modes",
	uiMode = Configuration.UI_MODE_NIGHT_YES,
	widthDp = 412,
	heightDp = 892,
	showBackground = true,
	backgroundColor = 0xFF0E1624,
)
@Composable
private fun MangaDetailsCompactPreview() {
	NemuriTheme(
		themeMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
		colorScheme = ColorScheme.VERI_LYS_ICY_BLUE,
	) {
		MangaDetailsPreviewCanvas(initialMode = DetailsUiMode.COMPACT)
	}
}

@Preview(
	name = "Ultra Compact — Veri-Lys Light",
	group = "Veri-Lys Details Modes",
	uiMode = Configuration.UI_MODE_NIGHT_NO,
	widthDp = 412,
	heightDp = 892,
	showBackground = true,
	backgroundColor = 0xFFE2EFFB,
)
@Preview(
	name = "Ultra Compact — Veri-Lys Dark",
	group = "Veri-Lys Details Modes",
	uiMode = Configuration.UI_MODE_NIGHT_YES,
	widthDp = 412,
	heightDp = 892,
	showBackground = true,
	backgroundColor = 0xFF0E1624,
)
@Composable
private fun MangaDetailsUltraCompactPreview() {
	NemuriTheme(
		themeMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
		colorScheme = ColorScheme.VERI_LYS_ICY_BLUE,
	) {
		MangaDetailsPreviewCanvas(initialMode = DetailsUiMode.ULTRA_COMPACT)
	}
}

@Composable
private fun MangaDetailsThreeModeComparisonContent(colorScheme: ColorScheme) {
	NemuriTheme(
		themeMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
		colorScheme = colorScheme,
	) {
		val frameShape = NemuriTheme.shape(18.dp)
		val canvasBackground = if (NemuriTheme.colors.isDark) Color(0xFF080D16) else Color(0xFFD2E4F7)
		Row(
			modifier = Modifier
				.fillMaxSize()
				.background(canvasBackground)
				.padding(16.dp),
			horizontalArrangement = Arrangement.spacedBy(16.dp),
		) {
			listOf(
				DetailsUiMode.EXPRESSIVE to "Centered",
				DetailsUiMode.COMPACT to "Compact",
				DetailsUiMode.ULTRA_COMPACT to "Ultra Compact",
			).forEach { (mode, label) ->
				Column(
					modifier = Modifier
						.weight(1f)
						.fillMaxHeight(),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Surface(
						color = NemuriTheme.colors.tealContainer,
						shape = NemuriTheme.pillShape(),
						border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
					) {
						Text(
							text = label.uppercase(),
							style = MaterialTheme.typography.labelMedium,
							fontWeight = FontWeight.Bold,
							color = NemuriTheme.colors.cyan,
							modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
						)
					}
					Surface(
						color = NemuriTheme.colors.background,
						shape = frameShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier
							.weight(1f)
							.fillMaxWidth()
							.clip(frameShape),
					) {
						MangaDetailsPreviewCanvas(initialMode = mode)
					}
				}
			}
		}
	}
}

@Preview(
	name = "Icy Blue 3-Mode —  Light",
	group = "Side-by-Side Comparison",
	uiMode = Configuration.UI_MODE_NIGHT_NO,
	widthDp = 1280,
	heightDp = 900,
	showBackground = true,
	backgroundColor = 0xFFD2E4F7,
)
@Preview(
	name = "Icy Blue 3-Mode —  Dark",
	group = "Side-by-Side Comparison",
	uiMode = Configuration.UI_MODE_NIGHT_YES,
	widthDp = 1280,
	heightDp = 900,
	showBackground = true,
	backgroundColor = 0xFF080D16,
)
@Composable
private fun MangaDetailsVeriLysIcyBlueComparisonPreview() {
	MangaDetailsThreeModeComparisonContent(colorScheme = ColorScheme.VERI_LYS_ICY_BLUE)
}

@Preview(
	name = "Wisteria Mist 3-Mode — Light",
	group = "Side-by-Side Comparison",
	uiMode = Configuration.UI_MODE_NIGHT_NO,
	widthDp = 1280,
	heightDp = 900,
	showBackground = true,
	backgroundColor = 0xFFD2E4F7,
)
@Preview(
	name = "Wisteria Mist 3-Mode — Dark",
	group = "Side-by-Side Comparison",
	uiMode = Configuration.UI_MODE_NIGHT_YES,
	widthDp = 1280,
	heightDp = 900,
	showBackground = true,
	backgroundColor = 0xFF080D16,
)
@Composable
private fun MangaDetailsVeriLysWisteriaComparisonPreview() {
	MangaDetailsThreeModeComparisonContent(colorScheme = ColorScheme.VERI_LYS_WISTERIA_MIST)
}
