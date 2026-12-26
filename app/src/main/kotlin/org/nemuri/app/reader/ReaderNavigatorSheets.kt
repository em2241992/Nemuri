package org.nemuri.app.reader

import android.app.Activity
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.ColorDrawable
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RenderEffect
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SliderDefaults
import org.nemuri.app.ui.components.NemuriSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Size as CoilSize
import com.davemorrissey.labs.subscaleview.DefaultOnImageEventListener
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale
import org.koitharu.kotatsu.bookmarks.domain.Bookmark
import org.koitharu.kotatsu.bookmarks.domain.highlightText
import org.koitharu.kotatsu.core.image.AvifCapableImageDecoder
import org.koitharu.kotatsu.core.image.AvifCapableRegionDecoder
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.nav.ReaderIntent
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.koitharu.kotatsu.core.prefs.SelectionMenuStyle
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.isPdfUri
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.koitharu.kotatsu.reader.ui.ReaderState
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import org.nemuri.app.MainActivity
import org.nemuri.app.browser.CloudFlareActivity
import org.nemuri.app.browser.NemuriBrowserActivity
import org.nemuri.app.browser.WebViewChallengeAction
import org.nemuri.app.browser.toBrowserIntent
import org.nemuri.app.browser.toWebViewChallengeAction
import org.nemuri.app.core.cache.CacheQuotaTrimmer
import org.nemuri.app.core.os.HapticStrength
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.EXTRA_OPEN_MIGRATE_MANGA_ID
import org.nemuri.app.reader.sheets.ReaderCompactChoiceRow
import org.nemuri.app.reader.sheets.ReaderEnhanceSheet
import org.nemuri.app.reader.sheets.ReaderModeDiagramCanvas
import org.nemuri.app.reader.sheets.ReaderQuickActionTile
import org.nemuri.app.reader.sheets.ReaderToolsSheet
import org.nemuri.app.ui.components.AiUpscalePreviewSheet
import org.nemuri.app.ui.components.NemuriCapsuleToastHost
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriErrorState
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.NemuriToastManager
import org.nemuri.app.security.AppLockManager
import org.nemuri.app.security.AppLockShieldOverlay
import org.nemuri.app.security.ObserveWindowSecurity
import org.nemuri.app.ui.theme.NemuriTheme
import javax.inject.Inject
import kotlin.math.roundToInt

internal enum class ReaderNavigatorTab {
	CHAPTERS,
	PAGES,
	BOOKMARKS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderNavigatorModalSheet(
	uiState: ReaderUiState,
	viewModel: ReaderViewModel,
	onDismiss: () -> Unit,
) {
	val context = LocalContext.current
	var selectedTab by rememberSaveable { mutableStateOf(ReaderNavigatorTab.CHAPTERS) }
	var isExpandedFullscreen by rememberSaveable { mutableStateOf(false) }
	var chapterSearchQuery by rememberSaveable { mutableStateOf("") }

	val chapterPages = remember(uiState.pages, uiState.currentChapterId) {
		uiState.pages.mapIndexedNotNull { globalIdx, page ->
			if (page.chapterId == uiState.currentChapterId) globalIdx to page else null
		}
	}
	val currentPageInChapterIdx = remember(chapterPages, uiState.currentPageIndex) {
		chapterPages.indexOfFirst { (globalIdx, _) -> globalIdx == uiState.currentPageIndex }.coerceAtLeast(0)
	}
	val displayedChapters = remember(uiState.chapters, uiState.isChaptersReversed, chapterSearchQuery) {
		val base = if (uiState.isChaptersReversed) uiState.chapters.asReversed() else uiState.chapters
		val q = chapterSearchQuery.trim()
		if (q.isEmpty()) {
			base
		} else {
			base.filter { it.title.contains(q, ignoreCase = true) }
		}
	}
	val chapterTitleById = remember(uiState.chapters) {
		uiState.chapters.associate { it.chapter.id to it.title }
	}

	NemuriModalSheet(
		title = when (selectedTab) {
			ReaderNavigatorTab.CHAPTERS -> "Chapters"
			ReaderNavigatorTab.PAGES -> if (uiState.isTextMode) "Blocks" else "Pages"
			ReaderNavigatorTab.BOOKMARKS -> "Bookmarks"
		},
		subtitle = uiState.chapterTitle.ifBlank { uiState.title },
		onDismiss = onDismiss,
		headerActions = {
			val iconBtnShape = NemuriTheme.shapes.pillOrSquare
			Surface(
				color = if (isExpandedFullscreen) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
				shape = iconBtnShape,
				border = if (isExpandedFullscreen) BorderStroke(1.dp, NemuriTheme.colors.cyan) else null,
				modifier = Modifier
					.size(44.dp)
					.clip(iconBtnShape)
					.clickable { isExpandedFullscreen = !isExpandedFullscreen },
			) {
				Box(contentAlignment = Alignment.Center) {
					Icon(
						imageVector = if (isExpandedFullscreen) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
						contentDescription = if (isExpandedFullscreen) "Collapse sheet" else "Expand fullscreen",
						tint = if (isExpandedFullscreen) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
						modifier = Modifier.size(18.dp),
					)
				}
			}
		},
	) {
		val adaptiveMaxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.let { mod ->
					if (isExpandedFullscreen) mod.fillMaxHeight(0.88f) else mod.heightIn(max = adaptiveMaxSheetHeight)
				}
				.animateContentSize(),
		) {
			// Top 3 Equal-Width Icon Tabs (☰ Chapters | ⊞ Pages | 🔖 Bookmarks)
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = NemuriTheme.shapes.cardShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 18.dp, vertical = 10.dp),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(3.dp),
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					val tabSpecs = listOf(
						Triple(
							ReaderNavigatorTab.CHAPTERS,
							Icons.AutoMirrored.Filled.FormatListBulleted,
							"Chapters (${uiState.chapters.size})",
						),
						Triple(
							ReaderNavigatorTab.PAGES,
							Icons.Default.GridView,
							if (uiState.isTextMode) "Blocks (${uiState.novelBlocks.size})" else "Pages (${chapterPages.size})",
						),
						Triple(
							ReaderNavigatorTab.BOOKMARKS,
							if (uiState.mangaBookmarks.isNotEmpty()) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
							"Bookmarks (${uiState.mangaBookmarks.size})",
						),
					)
					tabSpecs.forEach { (tab, icon, label) ->
						val selected = selectedTab == tab
						Surface(
							color = if (selected) NemuriTheme.colors.cyan else Color.Transparent,
							shape = NemuriTheme.shape(10.dp),
							modifier = Modifier
								.weight(1f)
								.clip(NemuriTheme.shape(10.dp))
								.clickable { selectedTab = tab },
						) {
							Row(
								modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
								horizontalArrangement = Arrangement.Center,
								verticalAlignment = Alignment.CenterVertically,
							) {
								Icon(
									imageVector = icon,
									contentDescription = label,
									tint = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.size(15.dp),
								)
								Spacer(modifier = Modifier.width(5.dp))
								Text(
									text = label,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.textSecondary,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					}
				}
			}

			when (selectedTab) {
				ReaderNavigatorTab.CHAPTERS -> {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 18.dp, vertical = 2.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						OutlinedTextField(
							value = chapterSearchQuery,
							onValueChange = { chapterSearchQuery = it },
							placeholder = { Text("Search chapters…", style = MaterialTheme.typography.bodySmall) },
							leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
							trailingIcon = {
								if (chapterSearchQuery.isNotEmpty()) {
									IconButton(onClick = { chapterSearchQuery = "" }) {
										Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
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

						Row(
							modifier = Modifier.fillMaxWidth(),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							val chipShape = NemuriTheme.shapes.chipShape
							ReaderChapterSortMode.entries.forEach { sortMode ->
								val selected = uiState.chapterSortMode == sortMode
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = chipShape,
									border = BorderStroke(
										1.dp,
										if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.weight(1f)
										.clip(chipShape)
										.clickable { viewModel.setChapterSortMode(sortMode) },
								) {
									Text(
										text = sortMode.label,
										style = MaterialTheme.typography.labelSmall,
										fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
										color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										textAlign = TextAlign.Center,
										maxLines = 1,
										modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
									)
								}
							}

							Surface(
								color = if (uiState.isChaptersReversed) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = chipShape,
								border = BorderStroke(
									1.dp,
									if (uiState.isChaptersReversed) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.clip(chipShape)
									.clickable(onClick = viewModel::toggleChaptersReversed),
							) {
								Row(
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(4.dp),
								) {
									Icon(
										imageVector = Icons.Default.SwapVert,
										contentDescription = "Reverse chapter order",
										tint = if (uiState.isChaptersReversed) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = "Reverse",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = if (uiState.isChaptersReversed) FontWeight.Bold else FontWeight.Medium,
										color = if (uiState.isChaptersReversed) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										maxLines = 1,
									)
								}
							}
						}
					}

					val currentChapterIdx = remember(displayedChapters) {
						displayedChapters.indexOfFirst { it.isCurrent }.coerceAtLeast(0)
					}
					val chaptersListState = rememberLazyListState(
						initialFirstVisibleItemIndex = (currentChapterIdx - 2).coerceAtLeast(0),
					)
					LaunchedEffect(uiState.chapterSortMode, uiState.isChaptersReversed, uiState.currentChapterId) {
						if (chapterSearchQuery.isBlank()) {
							val idx = displayedChapters.indexOfFirst { it.isCurrent }
							if (idx >= 0) {
								chaptersListState.scrollToItem((idx - 2).coerceAtLeast(0))
							}
						}
					}

					LazyColumn(
						state = chaptersListState,
						modifier = Modifier
							.fillMaxWidth()
							.weight(1f),
						contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						items(displayedChapters, key = { it.chapter.id }) { item ->
							Surface(
								color = if (item.isCurrent) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shape(10.dp),
								modifier = Modifier
									.fillMaxWidth()
									.border(
										1.dp,
										if (item.isCurrent) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
										NemuriTheme.shape(10.dp),
									)
									.clip(NemuriTheme.shape(10.dp))
									.clickable {
										viewModel.selectChapter(item.chapter.id)
										onDismiss()
									},
							) {
								Row(
									modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.SpaceBetween,
								) {
									Text(
										text = item.title,
										style = MaterialTheme.typography.bodyMedium,
										fontWeight = if (item.isCurrent) FontWeight.Bold else FontWeight.Normal,
										color = if (item.isCurrent) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
										modifier = Modifier.weight(1f),
									)
									if (item.isCurrent) {
										Icon(
											imageVector = Icons.Default.Check,
											contentDescription = null,
											tint = NemuriTheme.colors.cyan,
											modifier = Modifier.size(16.dp),
										)
									}
								}
							}
						}
					}
				}

				ReaderNavigatorTab.PAGES -> {
					if (uiState.isTextMode) {
						val blocksListState = rememberLazyListState(
							initialFirstVisibleItemIndex = uiState.novelCurrentBlockIndex.coerceAtLeast(0),
						)
						LazyColumn(
							state = blocksListState,
							modifier = Modifier
								.fillMaxWidth()
								.weight(1f),
							contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
							verticalArrangement = Arrangement.spacedBy(6.dp),
						) {
							items(uiState.novelBlocks.size, key = { "blk_$it" }) { idx ->
								val blk = uiState.novelBlocks[idx]
								val isCurrent = idx == uiState.novelCurrentBlockIndex
								val previewText = when (blk) {
									is NovelBlock.Heading -> blk.text
									is NovelBlock.Paragraph -> blk.text
									is NovelBlock.Divider -> "— Section Divider —"
									is NovelBlock.Image -> "[Illustration]"
								}
								Surface(
									color = if (isCurrent) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.shape(10.dp),
									border = BorderStroke(
										1.dp,
										if (isCurrent) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.fillMaxWidth()
										.clip(NemuriTheme.shape(10.dp))
										.clickable {
											viewModel.jumpToNovelBlock(idx)
											onDismiss()
										},
								) {
									Row(
										modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(10.dp),
									) {
										Text(
											text = "#${idx + 1}",
											style = MaterialTheme.typography.labelSmall,
											fontWeight = FontWeight.Bold,
											color = NemuriTheme.colors.cyan,
										)
										Text(
											text = previewText,
											style = MaterialTheme.typography.bodySmall,
											color = NemuriTheme.colors.textPrimary,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
											modifier = Modifier.weight(1f),
										)
									}
								}
							}
						}
					} else {
						// Sleek Top Horizontal Step Slider (2..6 Columns) scaling thumbnail grid live
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 18.dp, vertical = 2.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							Icon(
								imageVector = Icons.Default.GridView,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(16.dp),
							)
							Text(
								text = "Columns",
								style = MaterialTheme.typography.labelMedium,
								color = NemuriTheme.colors.textSecondary,
							)
							NemuriSlider(
								value = uiState.pagesGridColumns.coerceIn(2, 6).toFloat(),
								onValueChange = { viewModel.setPagesGridColumns(it.roundToInt().coerceIn(2, 6)) },
								valueRange = 2f..6f,
								steps = 3,
								colors = SliderDefaults.colors(
									thumbColor = NemuriTheme.colors.cyan,
									activeTrackColor = NemuriTheme.colors.cyan,
									inactiveTrackColor = NemuriTheme.colors.surfaceElevated,
								),
								modifier = Modifier.weight(1f),
							)
							Surface(
								color = NemuriTheme.colors.tealContainer,
								shape = NemuriTheme.pillShape(),
								border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.5f)),
							) {
								Text(
									text = "${uiState.pagesGridColumns} / row",
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.Bold,
									color = NemuriTheme.colors.cyan,
									modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
								)
							}
						}

						val pagesGridState = rememberLazyGridState(
							initialFirstVisibleItemIndex = currentPageInChapterIdx,
						)
						LaunchedEffect(currentPageInChapterIdx) {
							if (currentPageInChapterIdx in chapterPages.indices) {
								pagesGridState.scrollToItem(currentPageInChapterIdx)
							}
						}

						LazyVerticalGrid(
							state = pagesGridState,
							columns = GridCells.Fixed(uiState.pagesGridColumns.coerceIn(2, 6)),
							modifier = Modifier
								.fillMaxWidth()
								.weight(1f),
							contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							items(chapterPages, key = { (_, page) -> page.id }) { (globalIdx, page) ->
								val isCurrent = globalIdx == uiState.currentPageIndex
								val isPageBookmarked = uiState.mangaBookmarks.any { bm ->
									bm.chapterId == page.chapterId && bm.page in page.index..page.endIndex
								}
								val pageBadge = if (page.endIndex > page.index) {
									"${page.index + 1}–${page.endIndex + 1}"
								} else {
									"${page.index + 1}"
								}
								Box(
									modifier = Modifier
										.fillMaxWidth()
										.aspectRatio(0.70f)
										.clip(NemuriTheme.shape(10.dp))
										.background(NemuriTheme.colors.surfaceElevated)
										.border(
											width = if (isCurrent) 2.dp else 1.dp,
											color = if (isCurrent) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
											shape = NemuriTheme.shape(10.dp),
										)
										.clickable {
											viewModel.jumpToMangaPage(globalIdx)
											onDismiss()
										},
									contentAlignment = Alignment.Center,
								) {
									SubcomposeAsyncImage(
										model = ImageRequest.Builder(context)
											.data(page.toMangaPage())
											.size(CoilSize(320, 460))
											.precision(Precision.INEXACT)
											.build(),
										contentDescription = "Page $pageBadge",
										contentScale = ContentScale.Crop,
										loading = {
											Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
												Text(
													text = pageBadge,
													style = MaterialTheme.typography.labelMedium,
													color = NemuriTheme.colors.textDim,
												)
											}
										},
										error = {
											Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
												Text(
													text = pageBadge,
													style = MaterialTheme.typography.labelMedium,
													color = NemuriTheme.colors.textDim,
												)
											}
										},
										modifier = Modifier.fillMaxSize(),
									)

									if (isPageBookmarked) {
										Icon(
											imageVector = Icons.Default.Bookmark,
											contentDescription = "Bookmarked",
											tint = NemuriTheme.colors.amber,
											modifier = Modifier
												.align(Alignment.TopEnd)
												.padding(5.dp)
												.size(15.dp),
										)
									}

									Surface(
										color = if (isCurrent) NemuriTheme.colors.cyan else Color.Black.copy(alpha = 0.72f),
										shape = NemuriTheme.shapes.pillOrSquare,
										modifier = Modifier
											.align(Alignment.BottomStart)
											.padding(5.dp),
									) {
										Text(
											text = pageBadge,
											style = MaterialTheme.typography.labelSmall,
											fontSize = 10.sp,
											fontWeight = FontWeight.Bold,
											color = if (isCurrent) NemuriTheme.colors.onCyan else Color.White,
											modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
										)
									}
								}
							}
						}
					}
				}

				ReaderNavigatorTab.BOOKMARKS -> {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.weight(1f)
							.padding(horizontal = 18.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						val bookmarkCardShape = NemuriTheme.shapes.tileShape
						Surface(
							color = if (uiState.isBookmarked) NemuriTheme.colors.amber.copy(alpha = 0.16f) else NemuriTheme.colors.tealContainer,
							shape = bookmarkCardShape,
							border = BorderStroke(
								1.dp,
								if (uiState.isBookmarked) NemuriTheme.colors.amber.copy(alpha = 0.6f) else NemuriTheme.colors.cyan.copy(alpha = 0.5f),
							),
							modifier = Modifier
								.fillMaxWidth()
								.clip(bookmarkCardShape)
								.clickable(onClick = viewModel::toggleBookmark),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.Center,
							) {
								Icon(
									imageVector = if (uiState.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
									contentDescription = null,
									tint = if (uiState.isBookmarked) NemuriTheme.colors.amber else NemuriTheme.colors.cyan,
									modifier = Modifier.size(17.dp),
								)
								Spacer(modifier = Modifier.width(6.dp))
								Text(
									text = if (uiState.isBookmarked) {
										"Current Page Bookmarked • Tap to Remove"
									} else {
										"Bookmark Current Page"
									},
									style = MaterialTheme.typography.labelLarge,
									fontWeight = FontWeight.SemiBold,
									color = if (uiState.isBookmarked) NemuriTheme.colors.amber else NemuriTheme.colors.cyan,
								)
							}
						}

						if (uiState.mangaBookmarks.isEmpty()) {
							Box(
								modifier = Modifier
									.fillMaxWidth()
									.weight(1f),
								contentAlignment = Alignment.Center,
							) {
								Column(
									horizontalAlignment = Alignment.CenterHorizontally,
									verticalArrangement = Arrangement.spacedBy(6.dp),
								) {
									Icon(
										imageVector = Icons.Default.BookmarkBorder,
										contentDescription = null,
										tint = NemuriTheme.colors.textDim,
										modifier = Modifier.size(32.dp),
									)
									Text(
										text = "No bookmarked pages yet",
										style = MaterialTheme.typography.titleSmall,
										color = NemuriTheme.colors.textSecondary,
									)
									Text(
										text = "Tap the bookmark icon or long-press any page to save a quick jump marker.",
										style = MaterialTheme.typography.bodySmall,
										color = NemuriTheme.colors.textMuted,
										textAlign = TextAlign.Center,
									)
								}
							}
						} else {
							LazyColumn(
								modifier = Modifier
									.fillMaxWidth()
									.weight(1f),
								contentPadding = PaddingValues(vertical = 4.dp),
								verticalArrangement = Arrangement.spacedBy(8.dp),
							) {
								items(uiState.mangaBookmarks, key = { "${it.chapterId}_${it.pageId}_${it.page}" }) { bm ->
									val chName = chapterTitleById[bm.chapterId] ?: "Chapter"
									val excerpt = bm.highlightText
									Surface(
										color = NemuriTheme.colors.surfaceElevated,
										shape = NemuriTheme.shape(12.dp),
										border = BorderStroke(1.dp, NemuriTheme.colors.border),
										modifier = Modifier
											.fillMaxWidth()
											.clip(NemuriTheme.shape(12.dp))
											.clickable {
												viewModel.jumpToBookmark(bm)
												onDismiss()
											},
									) {
										Row(
											modifier = Modifier.padding(10.dp),
											verticalAlignment = Alignment.CenterVertically,
											horizontalArrangement = Arrangement.spacedBy(12.dp),
										) {
											Box(
												modifier = Modifier
													.size(width = 44.dp, height = 62.dp)
													.clip(NemuriTheme.shape(8.dp))
													.background(NemuriTheme.colors.card),
												contentAlignment = Alignment.Center,
											) {
												SubcomposeAsyncImage(
													model = ImageRequest.Builder(context)
														.data(bm.toMangaPage())
														.size(CoilSize(180, 260))
														.precision(Precision.INEXACT)
														.build(),
													contentDescription = null,
													contentScale = ContentScale.Crop,
													modifier = Modifier.fillMaxSize(),
												)
											}
											Column(
												modifier = Modifier.weight(1f),
												verticalArrangement = Arrangement.spacedBy(2.dp),
											) {
												Text(
													text = "$chName • Page ${bm.page + 1}",
													style = MaterialTheme.typography.titleSmall,
													color = NemuriTheme.colors.textPrimary,
													maxLines = 1,
													overflow = TextOverflow.Ellipsis,
												)
												if (!excerpt.isNullOrBlank()) {
													Text(
														text = "“$excerpt”",
														style = MaterialTheme.typography.bodySmall,
														color = NemuriTheme.colors.textSecondary,
														maxLines = 2,
														overflow = TextOverflow.Ellipsis,
													)
												} else {
													Text(
														text = "Tap to jump straight to this page",
														style = MaterialTheme.typography.labelSmall,
														color = NemuriTheme.colors.cyan,
													)
												}
											}
											IconButton(
												onClick = { viewModel.removeBookmarkItem(bm) },
												modifier = Modifier.size(34.dp),
											) {
												Icon(
													imageVector = Icons.Default.DeleteOutline,
													contentDescription = "Remove bookmark",
													tint = NemuriTheme.colors.danger,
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
			}
		}
	}
}

@Composable
internal fun ReaderPageQuickSheet(
	page: ReaderPage,
	uiState: ReaderUiState,
	viewModel: ReaderViewModel,
	onOpenCompareSplit: () -> Unit,
	onDismiss: () -> Unit,
) {
	val context = LocalContext.current
	val isVisualDiagram = uiState.selectionMenuStyle == SelectionMenuStyle.VISUAL_DIAGRAM
	val isPageSavedBookmark = remember(uiState.mangaBookmarks, page.chapterId, page.index, page.endIndex) {
		uiState.mangaBookmarks.any { bm ->
			bm.chapterId == page.chapterId && bm.page in page.index..page.endIndex
		}
	}
	val pageLabel = if (page.endIndex > page.index) {
		"Pages ${page.index + 1}–${page.endIndex + 1}"
	} else {
		"Page ${page.index + 1}"
	}
	val isNeuralActive = uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel
	val isUpscaleActive = uiState.shaderConfig.isActive || isNeuralActive
	val upscaleStatusLabel = remember(uiState.shaderConfig, isNeuralActive, uiState.activeNeuralModelLabel) {
		when {
			isNeuralActive && uiState.shaderConfig.isActive ->
				"Active: Neural 2x + ${uiState.shaderConfig.summaryLabel()}"
			isNeuralActive ->
				"Active: Neural 2x (${uiState.activeNeuralModelLabel})"
			uiState.shaderConfig.isActive ->
				"Active: ${uiState.shaderConfig.summaryLabel()}"
			uiState.hasReadyNeuralModel && uiState.isNeuralUpscaleSupported ->
				"Off • 1-tap Neural 2x (${uiState.activeNeuralModelLabel})"
			UpscaleEffect.isSupported ->
				"Off • 1-tap Anime4K GPU Shader"
			else ->
				"Off • Configure in Enhance"
		}
	}

	NemuriCenteredDialog(
		title = "$pageLabel Actions",
		subtitle = uiState.chapterTitle.ifBlank { uiState.title },
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.End,
			) {
				TextButton(onClick = onDismiss) {
					Text("Close", color = NemuriTheme.colors.textMuted)
				}
			}
		},
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				ReaderQuickActionTile(
					icon = Icons.Default.Download,
					label = "Save Page",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.savePageToGallery(page)
						onDismiss()
					},
					modifier = Modifier.weight(1f),
				)
				ReaderQuickActionTile(
					icon = Icons.Default.Share,
					label = "Share Page",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.sharePage(page) { chooser ->
							runCatching { context.startActivity(chooser) }
						}
						onDismiss()
					},
					modifier = Modifier.weight(1f),
				)
			}
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				if (uiState.isOcrLensEnabled) {
					ReaderQuickActionTile(
						icon = Icons.Default.Translate,
						label = "Spot OCR",
						onClick = {
							NemuriHaptics.click(context)
							viewModel.setOcrLensActive(true)
							onDismiss()
						},
						modifier = Modifier.weight(1f),
					)
				}
				ReaderQuickActionTile(
					icon = Icons.Default.Image,
					label = "Set Cover",
					onClick = {
						NemuriHaptics.click(context)
						viewModel.setPageAsMangaCover(page)
						onDismiss()
					},
					modifier = Modifier.weight(1f),
				)
			}
			ReaderQuickActionTile(
				icon = if (isPageSavedBookmark) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
				label = if (isPageSavedBookmark) "Bookmarked" else "Bookmark Page",
				highlighted = isPageSavedBookmark,
				highlightTint = NemuriTheme.colors.amber,
				onClick = {
					viewModel.toggleBookmarkForPage(page)
					onDismiss()
				},
				modifier = Modifier.fillMaxWidth(),
			)

			HorizontalDivider(color = NemuriTheme.colors.border)

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = "QUICK READ MODE",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.cyan,
					)
					Text(
						text = "Remembered for this manga",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = NemuriTheme.pillShape(),
					border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
					modifier = Modifier
						.clip(NemuriTheme.pillShape())
						.clickable {
							val next = if (isVisualDiagram) {
								SelectionMenuStyle.COMPACT_LIST
							} else {
								SelectionMenuStyle.VISUAL_DIAGRAM
							}
							viewModel.setSelectionMenuStyle(next)
						},
				) {
					Row(
						modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp),
					) {
						Icon(
							imageVector = if (isVisualDiagram) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
							contentDescription = "Toggle menu style",
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(13.dp),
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

			if (isVisualDiagram) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					listOf(
						ReaderMode.STANDARD to "Standard",
						ReaderMode.REVERSED to "R-to-L",
						ReaderMode.VERTICAL to "Vertical",
						ReaderMode.WEBTOON to "Webtoon",
					).forEach { (mode, label) ->
						val selected = uiState.readerMode == mode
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
								.clickable { viewModel.setReaderMode(mode) },
						) {
							Column(
								modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
								verticalArrangement = Arrangement.spacedBy(5.dp),
							) {
								ReaderModeDiagramCanvas(
									mode = mode,
									selected = selected,
									modifier = Modifier.size(width = 40.dp, height = 30.dp),
								)
								Text(
									text = label,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									textAlign = TextAlign.Center,
									maxLines = 1,
								)
							}
						}
					}
				}
			} else {
				Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
					listOf(
						ReaderMode.STANDARD to "Left to Right (Paged)",
						ReaderMode.REVERSED to "Right to Left (Manga)",
						ReaderMode.VERTICAL to "Vertical (Paged)",
						ReaderMode.WEBTOON to "Webtoon (Continuous)",
					).forEach { (mode, label) ->
						ReaderCompactChoiceRow(
							label = label,
							selected = uiState.readerMode == mode,
							onClick = { viewModel.setReaderMode(mode) },
						)
					}
				}
			}

			if (UpscaleEffect.isSupported || uiState.isNeuralUpscaleSupported) {
				HorizontalDivider(color = NemuriTheme.colors.border)

				val quickTileShape = NemuriTheme.shapes.tileShape
				Surface(
					color = if (isUpscaleActive) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = quickTileShape,
					border = BorderStroke(
						width = if (isUpscaleActive) 1.5.dp else 1.dp,
						color = if (isUpscaleActive) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.fillMaxWidth()
						.clip(quickTileShape)
						.clickable(onClick = viewModel::toggleQuickUpscale),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Row(
							modifier = Modifier.weight(1f).padding(end = 8.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Icon(
								imageVector = Icons.Default.AutoAwesome,
								contentDescription = null,
								tint = if (isUpscaleActive) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								modifier = Modifier.size(18.dp),
							)
							Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
								Text(
									text = "Quick Upscale",
									style = MaterialTheme.typography.labelLarge,
									fontWeight = FontWeight.SemiBold,
									color = if (isUpscaleActive) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
								)
								Text(
									text = upscaleStatusLabel,
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.textMuted,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
						Switch(
							checked = isUpscaleActive,
							onCheckedChange = { viewModel.toggleQuickUpscale() },
							colors = SwitchDefaults.colors(
								checkedThumbColor = NemuriTheme.colors.onCyan,
								checkedTrackColor = NemuriTheme.colors.cyan,
							),
						)
					}
				}

				val compareTileShape = NemuriTheme.shapes.tileShape
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = compareTileShape,
					border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.5f)),
					modifier = Modifier
						.fillMaxWidth()
						.clip(compareTileShape)
						.clickable(onClick = onOpenCompareSplit),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.Center,
					) {
						Icon(
							imageVector = Icons.Default.Compare,
							contentDescription = null,
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(18.dp),
						)
						Spacer(modifier = Modifier.width(8.dp))
						Text(
							text = "Compare Split (Before vs After)",
							style = MaterialTheme.typography.labelMedium,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.cyan,
						)
					}
				}
			}
		}
	}
}

internal fun classifyPageLoadDiagnostic(err: Throwable?, message: String?): String {
	val combined = buildString {
		if (err != null) {
			append(err::class.java.simpleName)
			append(' ')
			append(err.message.orEmpty())
			append(' ')
		}
		append(message.orEmpty())
	}.lowercase()
	return when {
		"cloudflare" in combined || "turnstile" in combined || "403" in combined || "forbidden" in combined ->
			"HTTP 403 • Cloudflare / Anti-Bot Challenge"
		"404" in combined || "not found" in combined ->
			"HTTP 404 • Image Not Found"
		"429" in combined || "rate limit" in combined || "too many requests" in combined ->
			"HTTP 429 • Rate Limited"
		"timeout" in combined || "timed out" in combined ->
			"Network Timeout"
		"decode" in combined || "corrupt" in combined ->
			"Image Decode Error"
		else -> "Connection / Load Error"
	}
}

