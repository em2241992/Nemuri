package org.nemuri.app.reader

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RenderEffect
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davemorrissey.labs.subscaleview.DefaultOnImageEventListener
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.image.AvifCapableImageDecoder
import org.koitharu.kotatsu.core.image.AvifCapableRegionDecoder
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.isPdfUri
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import org.nemuri.app.browser.WebViewChallengeAction
import org.nemuri.app.browser.toBrowserIntent
import org.nemuri.app.browser.toWebViewChallengeAction
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.theme.NemuriTheme
import kotlin.math.roundToInt

@Composable
internal fun MangaReaderViewport(
	uiState: ReaderUiState,
	viewModel: ReaderViewModel,
	showHud: Boolean,
	isScrubberDragging: Boolean,
	zoomCommandToken: Int,
	zoomCommandDelta: Int,
	onRegisterVolumeHandler: (((Boolean) -> Unit)?) -> Unit,
	onToggleHud: () -> Unit,
	onDismissHud: () -> Unit = {},
	onLongPressPage: (ReaderPage) -> Unit,
	onLaunchCloudFlare: (org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException) -> Unit = {},
	onLaunchInteractive: (org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException) -> Unit = {},
) {
	val pages = uiState.pages
	val latestOnToggleHud by rememberUpdatedState(onToggleHud)
	val latestOnDismissHud by rememberUpdatedState(onDismissHud)
	val latestOnLongPressPage by rememberUpdatedState(onLongPressPage)
	if (pages.isEmpty()) {
		Box(
			modifier = Modifier
				.fillMaxSize()
				.pointerInput(Unit) {
					detectTapGestures(onTap = { latestOnToggleHud() })
				},
			contentAlignment = Alignment.Center,
		) {
			if (uiState.isChapterLoading) {
				NemuriLoadingState(message = "Loading pages…")
			}
		}
		return
	}

	val context = LocalContext.current
	val density = LocalDensity.current
	val coroutineScope = rememberCoroutineScope()
	val migrateAction: (() -> Unit)? = uiState.manga?.id?.takeIf { it != 0L }?.let { id ->
		{ openMigrateFromReader(context, id) }
	}
	val bitmapConfig = if (uiState.is32BitColors) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
	val currentTapZoneMode by rememberUpdatedState(uiState.tapZoneMode)
	val currentSmartZoom by rememberUpdatedState(uiState.isDoubleTapSmartZoom)
	val latestPages by rememberUpdatedState(pages)
	val latestCurrentPageIndex by rememberUpdatedState(uiState.currentPageIndex)
	val latestIsScrubbing by rememberUpdatedState(isScrubberDragging)

	if (uiState.readerMode == ReaderMode.WEBTOON) {
		val listState = rememberLazyListState(
			initialFirstVisibleItemIndex = uiState.currentPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
		)
		var webtoonZoom by remember { mutableFloatStateOf(1f) }
		var webtoonPanX by remember { mutableFloatStateOf(0f) }
		var webtoonPanY by remember { mutableFloatStateOf(0f) }
		var webtoonViewportWidthPx by remember { mutableFloatStateOf(1f) }
		var webtoonViewportHeightPx by remember { mutableFloatStateOf(1f) }
		var isPinchingWebtoon by remember { mutableStateOf(false) }
		val animatedWebtoonZoom by animateFloatAsState(
			targetValue = webtoonZoom,
			animationSpec = if (isPinchingWebtoon) snap() else spring(),
			label = "webtoon_zoom",
		)
		val animatedWebtoonPanX by animateFloatAsState(
			targetValue = webtoonPanX,
			animationSpec = if (isPinchingWebtoon) snap() else spring(),
			label = "webtoon_pan_x",
		)
		val animatedWebtoonPanY by animateFloatAsState(
			targetValue = webtoonPanY,
			animationSpec = if (isPinchingWebtoon) snap() else spring(),
			label = "webtoon_pan_y",
		)

		LaunchedEffect(zoomCommandToken) {
			if (zoomCommandToken > 0 && zoomCommandDelta != 0) {
				val step = if (zoomCommandDelta > 0) 0.35f else -0.35f
				val nextZoom = (webtoonZoom + step).coerceIn(0.65f, 3.5f)
				webtoonZoom = nextZoom
				val maxPanX = ((nextZoom - 1f).coerceAtLeast(0f) * webtoonViewportWidthPx * 0.5f).coerceAtLeast(0f)
				val maxPanY = ((nextZoom - 1f).coerceAtLeast(0f) * webtoonViewportHeightPx * 0.5f).coerceAtLeast(0f)
				webtoonPanX = if (nextZoom <= 1.02f) 0f else webtoonPanX.coerceIn(-maxPanX, maxPanX)
				webtoonPanY = if (nextZoom <= 1.02f) 0f else webtoonPanY.coerceIn(-maxPanY, maxPanY)
			}
		}

		LaunchedEffect(uiState.isAutoScrollEnabled, uiState.isAutoScrollPaused, uiState.autoScrollSpeed) {
			if (!uiState.isAutoScrollEnabled || uiState.isAutoScrollPaused) return@LaunchedEffect
			var prevNanos = withFrameNanos { it }
			while (true) {
				val nowNanos = withFrameNanos { it }
				val dtSec = ((nowNanos - prevNanos).coerceIn(0L, 64_000_000L)) / 1_000_000_000f
				prevNanos = nowNanos
				if (!listState.isScrollInProgress && listState.canScrollForward) {
					val pxPerSec = with(density) { (52f + uiState.autoScrollSpeed * 380f).dp.toPx() }
					listState.dispatchRawDelta(pxPerSec * dtSec)
				}
			}
		}

		LaunchedEffect(viewModel, listState) {
			viewModel.pagerJumpCommand.collect { targetGlobalIndex ->
				if (targetGlobalIndex in latestPages.indices && listState.firstVisibleItemIndex != targetGlobalIndex) {
					listState.scrollToItem(targetGlobalIndex)
				}
			}
		}

		LaunchedEffect(listState) {
			listState.interactionSource.interactions
				.filterIsInstance<DragInteraction.Start>()
				.collect {
					if (!latestIsScrubbing) {
						latestOnDismissHud()
					}
				}
		}

		LaunchedEffect(listState, viewModel) {
			snapshotFlow { Pair(listState.firstVisibleItemIndex, latestIsScrubbing) }
				.distinctUntilChanged()
				.collect { (index, scrubbing) ->
					if (!scrubbing && index in latestPages.indices && index != latestCurrentPageIndex) {
						viewModel.onMangaPageSelected(index)
					}
				}
		}

		LaunchedEffect(listState, pages) {
			onRegisterVolumeHandler { forward ->
				latestOnDismissHud()
				val viewportPx = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }?.toFloat() ?: 900f
				val deltaPx = viewportPx * 0.82f * if (forward) 1f else -1f
				coroutineScope.launch { listState.animateScrollBy(deltaPx) }
			}
		}

		val latestWebtoonChapterLoading by rememberUpdatedState(uiState.isChapterLoading)
		val latestWebtoonTapZoneMode by rememberUpdatedState(currentTapZoneMode)
		val handleWebtoonTapStable: (Float, Float) -> Unit = remember(listState, coroutineScope) {
			{ normX, normY ->
				if (latestWebtoonChapterLoading) {
					latestOnToggleHud()
				} else {
					when (resolveTapZoneAction(normX, normY, latestWebtoonTapZoneMode, isRtl = false, isWebtoon = true)) {
						TapZoneAction.TOGGLE_HUD -> latestOnToggleHud()
						TapZoneAction.PREV -> {
							latestOnDismissHud()
							val viewportPx = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }?.toFloat() ?: 900f
							coroutineScope.launch { listState.animateScrollBy(-viewportPx * 0.82f) }
						}
						TapZoneAction.NEXT -> {
							latestOnDismissHud()
							val viewportPx = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }?.toFloat() ?: 900f
							coroutineScope.launch { listState.animateScrollBy(viewportPx * 0.82f) }
						}
					}
				}
			}
		}
		fun handleWebtoonTap(normX: Float, normY: Float) = handleWebtoonTapStable(normX, normY)

		BoxWithConstraints(
			modifier = Modifier
				.fillMaxSize()
				.onSizeChanged {
					webtoonViewportWidthPx = it.width.toFloat().coerceAtLeast(1f)
					webtoonViewportHeightPx = it.height.toFloat().coerceAtLeast(1f)
				}
				.pointerInput(Unit) {
					awaitEachGesture {
						try {
							do {
								val event = awaitPointerEvent()
								if (event.changes.size >= 2) {
									isPinchingWebtoon = true
									val zoomChange = event.calculateZoom()
									val pan = event.calculatePan()
									val nextZoom = (webtoonZoom * zoomChange).coerceIn(0.65f, 3.5f)
									val maxPanX = ((nextZoom - 1f).coerceAtLeast(0f) * size.width * 0.5f).coerceAtLeast(0f)
									val maxPanY = ((nextZoom - 1f).coerceAtLeast(0f) * size.height * 0.5f).coerceAtLeast(0f)
									webtoonZoom = nextZoom
									webtoonPanX = if (nextZoom <= 1.02f) 0f else (webtoonPanX + pan.x).coerceIn(-maxPanX, maxPanX)
									webtoonPanY = if (nextZoom <= 1.02f) 0f else (webtoonPanY + pan.y).coerceIn(-maxPanY, maxPanY)
									event.changes.forEach { it.consume() }
								} else if (webtoonZoom > 1.04f) {
									val pan = event.calculatePan()
									val maxPanX = ((webtoonZoom - 1f) * size.width * 0.5f).coerceAtLeast(0f)
									val maxPanY = ((webtoonZoom - 1f) * size.height * 0.5f).coerceAtLeast(0f)
									val horizontalDominant = kotlin.math.abs(pan.x) > kotlin.math.abs(pan.y) * 1.15f
									val atTopBound = !listState.canScrollBackward && pan.y > 0f
									val atBottomBound = !listState.canScrollForward && pan.y < 0f
									if (horizontalDominant || atTopBound || atBottomBound) {
										isPinchingWebtoon = true
										if (horizontalDominant) {
											webtoonPanX = (webtoonPanX + pan.x).coerceIn(-maxPanX, maxPanX)
										}
										if (atTopBound || atBottomBound) {
											webtoonPanY = (webtoonPanY + pan.y).coerceIn(-maxPanY, maxPanY)
										}
										event.changes.forEach { it.consume() }
									}
								}
							} while (event.changes.any { it.pressed })
						} finally {
							isPinchingWebtoon = false
						}
					}
				}
				.pointerInput(currentTapZoneMode, currentSmartZoom) {
					detectTapGestures(
						onDoubleTap = if (currentSmartZoom) {
							{ offset ->
								isPinchingWebtoon = false
								if (webtoonZoom > 1.15f) {
									webtoonZoom = 1f
									webtoonPanX = 0f
									webtoonPanY = 0f
								} else {
									val targetZoom = 2.0f
									val maxPanX = ((targetZoom - 1f) * size.width * 0.5f).coerceAtLeast(0f)
									val maxPanY = ((targetZoom - 1f) * size.height * 0.5f).coerceAtLeast(0f)
									val focalPanX = (size.width * 0.5f - offset.x) * (targetZoom - 1f)
									val focalPanY = (size.height * 0.5f - offset.y) * (targetZoom - 1f)
									webtoonZoom = targetZoom
									webtoonPanX = focalPanX.coerceIn(-maxPanX, maxPanX)
									webtoonPanY = focalPanY.coerceIn(-maxPanY, maxPanY)
								}
							}
						} else {
							null
						},
						onLongPress = { offset ->
							val unscaledY = if (webtoonZoom > 1.01f && size.height > 0) {
								(offset.y - webtoonPanY - size.height * 0.5f) / webtoonZoom + size.height * 0.5f
							} else {
								offset.y
							}
							val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
								unscaledY.toInt() in info.offset..(info.offset + info.size)
							}
							val idx = (hit?.index ?: listState.firstVisibleItemIndex)
								.coerceIn(0, (latestPages.size - 1).coerceAtLeast(0))
							latestPages.getOrNull(idx)?.let(latestOnLongPressPage)
						},
						onTap = { offset ->
							val nx = if (size.width > 0) offset.x / size.width.toFloat() else 0.5f
							val ny = if (size.height > 0) offset.y / size.height.toFloat() else 0.5f
							handleWebtoonTap(nx, ny)
						},
					)
				},
		) {
			val zoomInset = maxWidth * (uiState.defaultWebtoonZoomOutPercent.coerceIn(0, 50) / 200f)
			val stripGap = if (uiState.isWebtoonGapsEnabled) 12.dp else 0.dp
			LazyColumn(
				state = listState,
				verticalArrangement = Arrangement.spacedBy(stripGap),
				contentPadding = PaddingValues(horizontal = zoomInset),
				modifier = Modifier
					.fillMaxSize()
					.graphicsLayer {
						val z = if (isPinchingWebtoon) webtoonZoom else animatedWebtoonZoom
						scaleX = z
						scaleY = z
						translationX = if (isPinchingWebtoon) webtoonPanX else animatedWebtoonPanX
						translationY = if (isPinchingWebtoon) webtoonPanY else animatedWebtoonPanY
					},
			) {
				items(
					pages,
					key = { page -> "${page.id}:${page.index}" },
					contentType = { "webtoon_page" },
				) { page ->
					val onLongPressWebtoonPage = remember(page.id) { { latestOnLongPressPage(page) } }
					SsivPageView(
						page = page,
						bitmapConfig = bitmapConfig,
						isWebtoon = true,
						isDoubleTapSmartZoom = currentSmartZoom,
						shaderConfig = uiState.shaderConfig,
						colorFilter = uiState.colorFilter,
						colorWarmth = uiState.colorWarmth,
						isAmoledNightMode = uiState.isAmoledNightMode,
						isAmbientGlowEnabled = uiState.isAmbientGlowEnabled,
						neuralRevision = uiState.neuralRevision,
						pageRetrySignal = uiState.pageRetrySignal,
						isSeamlessStitchEnabled = uiState.isSeamlessStitchEnabled,
						cachedPageSize = viewModel.getCachedPageSize(page.id),
						loadPage = viewModel::loadPageImage,
						loadRawPage = viewModel::loadRawPage,
						peekUpscaledPage = viewModel::peekUpscaledPage,
						upscalePage = viewModel::upscaleResolvedPage,
						onTapNormalized = handleWebtoonTapStable,
						onLongPress = onLongPressWebtoonPage,
						onWebViewChallengeLaunched = viewModel::markPendingWebViewRetry,
						onLaunchCloudFlare = onLaunchCloudFlare,
						onLaunchInteractive = onLaunchInteractive,
						fallbackUrl = uiState.manga?.publicUrl,
						onFindAlternative = migrateAction,
						modifier = Modifier.fillMaxWidth(),
					)
				}

				item(key = "webtoon_footer", contentType = "webtoon_footer") {
					ChapterTransitionFooter(
						hasNext = uiState.hasNextChapter,
						onNext = { viewModel.goToAdjacentChapter(isNext = true) },
					)
				}
			}
		}
	} else {
		val config = LocalConfiguration.current
		val isLandscapeViewport = config.screenWidthDp > config.screenHeightDp
		val minDimDp = minOf(config.screenWidthDp, config.screenHeightDp)
		val maxDimDp = maxOf(config.screenWidthDp, config.screenHeightDp)
		val isFoldableUnfolded = minDimDp >= 580 && (maxDimDp.toFloat() / minDimDp.toFloat().coerceAtLeast(1f)) < 1.65f
		val useDoublePages = (uiState.readerMode == ReaderMode.STANDARD || uiState.readerMode == ReaderMode.REVERSED) &&
			(uiState.isManualDoublePageEnabled || (isLandscapeViewport && uiState.isDoubleOnLandscape) || (isFoldableUnfolded && uiState.isDoubleOnFoldable))

		val isRtl = uiState.readerMode == ReaderMode.REVERSED
		val boundsRevision by viewModel.boundsRevisionFlow.collectAsStateWithLifecycle()
		val spreadSlots = remember(
			pages,
			useDoublePages,
			isRtl,
			uiState.wideSplitMode,
			uiState.manualSplitPageIds,
			uiState.manualWholePageIds,
			boundsRevision,
			uiState.doublePagesSensitivity,
			uiState.isDoublePageShiftCover,
		) {
			ReaderSpreadAndSliverEngine.buildSlots(
				pages = pages,
				useDoublePages = useDoublePages,
				isRtl = isRtl,
				wideSplitMode = uiState.wideSplitMode,
				manualSplitPageIds = uiState.manualSplitPageIds,
				manualWholePageIds = uiState.manualWholePageIds,
				doublePagesSensitivity = uiState.doublePagesSensitivity,
				sizeProvider = viewModel::getCachedPageSize,
				isWebtoon = false,
				shiftCoverPage = uiState.isDoublePageShiftCover,
			)
		}

		val currentSlotIndex = remember(spreadSlots, uiState.currentPageIndex) {
			spreadSlots.indexOfFirst { slot ->
				slot.primaryIndex == uiState.currentPageIndex || slot.secondaryIndex == uiState.currentPageIndex
			}.coerceAtLeast(0).coerceAtMost((spreadSlots.size - 1).coerceAtLeast(0))
		}

		val pagerState = rememberPagerState(
			initialPage = currentSlotIndex,
			pageCount = { spreadSlots.size },
		)
		val latestSpreadSlots by rememberUpdatedState(spreadSlots)
		val latestCurrentSlotIndex by rememberUpdatedState(currentSlotIndex)
		var isResyncingSlots by remember { mutableStateOf(false) }
		var activeJumpJob by remember { mutableStateOf<Job?>(null) }
		var lastScrollEndedAtMs by remember { mutableStateOf(0L) }

		LaunchedEffect(spreadSlots) {
			if (spreadSlots.isEmpty() || pagerState.isScrollInProgress) return@LaunchedEffect
			val target = latestCurrentSlotIndex.coerceIn(0, spreadSlots.lastIndex)
			if (pagerState.currentPage != target) {
				isResyncingSlots = true
				try {
					pagerState.scrollToPage(target)
				} finally {
					isResyncingSlots = false
				}
			}
		}

		LaunchedEffect(viewModel, pagerState) {
			viewModel.pagerJumpCommand.collect { targetGlobalIndex ->
				val slots = latestSpreadSlots
				if (slots.isEmpty()) return@collect
				val target = slots.indexOfFirst { slot ->
					slot.primaryIndex == targetGlobalIndex || slot.secondaryIndex == targetGlobalIndex
				}.coerceIn(0, (slots.size - 1).coerceAtLeast(0))
				if (pagerState.currentPage != target) {
					activeJumpJob?.cancel()
					activeJumpJob = launch {
						pagerState.scrollToPage(target)
					}
				}
			}
		}

		LaunchedEffect(pagerState) {
			var wasScrolling = false
			snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
				if (wasScrolling && !scrolling) {
					lastScrollEndedAtMs = SystemClock.uptimeMillis()
				}
				wasScrolling = scrolling
			}
		}

		LaunchedEffect(pagerState) {
			pagerState.interactionSource.interactions
				.filterIsInstance<DragInteraction.Start>()
				.collect {
					if (!latestIsScrubbing) {
						latestOnDismissHud()
					}
				}
		}

		LaunchedEffect(pagerState, viewModel) {
			snapshotFlow {
				Triple(pagerState.settledPage, pagerState.isScrollInProgress || isResyncingSlots, latestIsScrubbing)
			}
				.collect { (slotIdx, isBusy, scrubbing) ->
					if (isBusy || scrubbing) return@collect
					val slot = latestSpreadSlots.getOrNull(slotIdx) ?: return@collect
					if (slot.primaryIndex in latestPages.indices && slot.primaryIndex != latestCurrentPageIndex) {
						viewModel.onMangaPageSelected(slot.primaryIndex)
					}
				}
		}

		LaunchedEffect(pagerState, spreadSlots) {
			onRegisterVolumeHandler { forward ->
				latestOnDismissHud()
				val delta = if (forward) 1 else -1
				val target = (pagerState.currentPage + delta).coerceIn(0, (spreadSlots.size - 1).coerceAtLeast(0))
				activeJumpJob?.cancel()
				activeJumpJob = coroutineScope.launch { pagerState.animateScrollToPage(target) }
			}
		}

		LaunchedEffect(
			uiState.isAutoScrollEnabled,
			uiState.isAutoScrollPaused,
			uiState.autoScrollPageDelaySec,
			pagerState.currentPage,
			spreadSlots.size,
		) {
			if (!uiState.isAutoScrollEnabled || uiState.isAutoScrollPaused || spreadSlots.isEmpty()) return@LaunchedEffect
			delay(uiState.autoScrollPageDelaySec.coerceIn(1, 10) * 1000L)
			if (!pagerState.isScrollInProgress) {
				val next = pagerState.currentPage + 1
				if (next <= spreadSlots.lastIndex) {
					pagerState.animateScrollToPage(next)
				} else if (uiState.hasNextChapter) {
					viewModel.goToAdjacentChapter(isNext = true)
				} else {
					viewModel.setAutoScrollEnabled(false)
				}
			}
		}

		val latestPagedChapterLoading by rememberUpdatedState(uiState.isChapterLoading)
		val latestPagedTapZoneMode by rememberUpdatedState(currentTapZoneMode)
		val latestPagedIsRtl by rememberUpdatedState(isRtl)
		val latestHasPrevChapter by rememberUpdatedState(uiState.hasPrevChapter)
		val latestHasNextChapter by rememberUpdatedState(uiState.hasNextChapter)
		val latestLastScrollEndedAtMs by rememberUpdatedState(lastScrollEndedAtMs)
		val handlePagedTapStable: (Float, Float) -> Unit = remember(pagerState, coroutineScope, viewModel) {
			{ normX, normY ->
				if (!pagerState.isScrollInProgress && (SystemClock.uptimeMillis() - latestLastScrollEndedAtMs) >= 150L) {
					if (latestPagedChapterLoading) {
						latestOnToggleHud()
					} else {
						when (resolveTapZoneAction(normX, normY, latestPagedTapZoneMode, isRtl = latestPagedIsRtl, isWebtoon = false)) {
							TapZoneAction.TOGGLE_HUD -> latestOnToggleHud()
							TapZoneAction.PREV -> {
								latestOnDismissHud()
								val target = pagerState.currentPage - 1
								if (target >= 0) {
									activeJumpJob?.cancel()
									activeJumpJob = coroutineScope.launch { pagerState.animateScrollToPage(target) }
								} else if (latestHasPrevChapter) {
									viewModel.goToAdjacentChapter(isNext = false)
								} else {
									latestOnToggleHud()
								}
							}
							TapZoneAction.NEXT -> {
								latestOnDismissHud()
								val target = pagerState.currentPage + 1
								if (target <= latestSpreadSlots.lastIndex) {
									activeJumpJob?.cancel()
									activeJumpJob = coroutineScope.launch { pagerState.animateScrollToPage(target) }
								} else if (latestHasNextChapter) {
									viewModel.goToAdjacentChapter(isNext = true)
								} else {
									latestOnToggleHud()
								}
							}
						}
					}
				}
			}
		}
		val handleLeftPagedTapStable: (Float, Float) -> Unit = remember(handlePagedTapStable) {
			{ nx, ny -> handlePagedTapStable(nx * 0.5f, ny) }
		}
		val handleRightPagedTapStable: (Float, Float) -> Unit = remember(handlePagedTapStable) {
			{ nx, ny -> handlePagedTapStable(0.5f + nx * 0.5f, ny) }
		}

		@Composable
		fun RenderSpreadSlot(slotIdx: Int) {
			val slot = spreadSlots.getOrNull(slotIdx) ?: return
			val firstPage = pages.getOrNull(slot.primaryIndex) ?: return
			val secondPage = slot.secondaryIndex?.let { pages.getOrNull(it) }
			val isCurrentSlot = slotIdx == pagerState.currentPage
			if (secondPage == null) {
				val cachedSize = viewModel.getCachedPageSize(firstPage.id)
				val onLongPressFirst = remember(firstPage.id) { { latestOnLongPressPage(firstPage) } }
				Box(modifier = Modifier.fillMaxSize()) {
					SsivPageView(
						page = firstPage,
						bitmapConfig = bitmapConfig,
						isWebtoon = false,
						isActivePage = isCurrentSlot,
						zoomCommandToken = zoomCommandToken,
						zoomCommandDelta = zoomCommandDelta,
						isDoubleTapSmartZoom = currentSmartZoom,
						shaderConfig = uiState.shaderConfig,
						colorFilter = uiState.colorFilter,
						colorWarmth = uiState.colorWarmth,
						isAmoledNightMode = uiState.isAmoledNightMode,
						isAmbientGlowEnabled = uiState.isAmbientGlowEnabled,
						neuralRevision = uiState.neuralRevision,
						pageRetrySignal = uiState.pageRetrySignal,
						isSeamlessStitchEnabled = uiState.isSeamlessStitchEnabled,
						splitHalf = slot.splitHalf,
						cachedPageSize = cachedSize,
						loadPage = viewModel::loadPageImage,
						loadRawPage = viewModel::loadRawPage,
						peekUpscaledPage = viewModel::peekUpscaledPage,
						upscalePage = viewModel::upscaleResolvedPage,
						onTapNormalized = handlePagedTapStable,
						onLongPress = onLongPressFirst,
						onWebViewChallengeLaunched = viewModel::markPendingWebViewRetry,
						onLaunchCloudFlare = onLaunchCloudFlare,
						onLaunchInteractive = onLaunchInteractive,
						fallbackUrl = uiState.manga?.publicUrl,
						onFindAlternative = migrateAction,
						modifier = Modifier.fillMaxSize(),
					)
					if (showHud && slot.isWidePage && uiState.wideSplitMode != WideSplitMode.OFF) {
						val isSplit = slot.splitHalf != null
						val pillShape = NemuriTheme.pillShape()
						Surface(
							color = NemuriTheme.colors.dock.copy(alpha = 0.88f),
							shape = pillShape,
							border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
							modifier = Modifier
								.align(Alignment.BottomCenter)
								.navigationBarsPadding()
								.padding(
									bottom = (if (uiState.scrubberEdge == ReaderScrubberEdge.BOTTOM) 128.dp else 72.dp) +
										if (uiState.isAutoScrollEnabled) 56.dp else 0.dp,
								)
								.clip(pillShape)
								.clickable { viewModel.toggleWidePageSplit(firstPage.id, isSplit) },
						) {
							Row(
								modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(5.dp),
							) {
								Icon(
									imageVector = if (isSplit) Icons.Default.OpenInFull else Icons.Default.CloseFullscreen,
									contentDescription = null,
									tint = MaterialTheme.colorScheme.primary,
									modifier = Modifier.size(14.dp),
								)
								Text(
									text = if (isSplit) "Show Whole Page" else "Split Wide Page",
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.SemiBold,
									color = MaterialTheme.colorScheme.onSurface,
								)
							}
						}
					}
				}
			} else {
				val leftPage = if (isRtl) secondPage else firstPage
				val rightPage = if (isRtl) firstPage else secondPage
				val onLongPressLeft = remember(leftPage.id) { { latestOnLongPressPage(leftPage) } }
				val onLongPressRight = remember(rightPage.id) { { latestOnLongPressPage(rightPage) } }
				Row(
					modifier = Modifier.fillMaxSize(),
					horizontalArrangement = Arrangement.spacedBy(2.dp),
				) {
					SsivPageView(
						page = leftPage,
						bitmapConfig = bitmapConfig,
						isWebtoon = false,
						isActivePage = isCurrentSlot,
						zoomCommandToken = zoomCommandToken,
						zoomCommandDelta = zoomCommandDelta,
						isDoubleTapSmartZoom = currentSmartZoom,
						shaderConfig = uiState.shaderConfig,
						colorFilter = uiState.colorFilter,
						colorWarmth = uiState.colorWarmth,
						isAmoledNightMode = uiState.isAmoledNightMode,
						isAmbientGlowEnabled = uiState.isAmbientGlowEnabled,
						neuralRevision = uiState.neuralRevision,
						pageRetrySignal = uiState.pageRetrySignal,
						isSeamlessStitchEnabled = uiState.isSeamlessStitchEnabled,
						loadPage = viewModel::loadPageImage,
						loadRawPage = viewModel::loadRawPage,
						peekUpscaledPage = viewModel::peekUpscaledPage,
						upscalePage = viewModel::upscaleResolvedPage,
						onTapNormalized = handleLeftPagedTapStable,
						onLongPress = onLongPressLeft,
						onWebViewChallengeLaunched = viewModel::markPendingWebViewRetry,
						onLaunchCloudFlare = onLaunchCloudFlare,
						onLaunchInteractive = onLaunchInteractive,
						fallbackUrl = uiState.manga?.publicUrl,
						onFindAlternative = migrateAction,
						modifier = Modifier
							.weight(1f)
							.fillMaxHeight(),
					)
					SsivPageView(
						page = rightPage,
						bitmapConfig = bitmapConfig,
						isWebtoon = false,
						isActivePage = isCurrentSlot,
						zoomCommandToken = zoomCommandToken,
						zoomCommandDelta = zoomCommandDelta,
						isDoubleTapSmartZoom = currentSmartZoom,
						shaderConfig = uiState.shaderConfig,
						colorFilter = uiState.colorFilter,
						colorWarmth = uiState.colorWarmth,
						isAmoledNightMode = uiState.isAmoledNightMode,
						isAmbientGlowEnabled = uiState.isAmbientGlowEnabled,
						neuralRevision = uiState.neuralRevision,
						pageRetrySignal = uiState.pageRetrySignal,
						isSeamlessStitchEnabled = uiState.isSeamlessStitchEnabled,
						loadPage = viewModel::loadPageImage,
						loadRawPage = viewModel::loadRawPage,
						peekUpscaledPage = viewModel::peekUpscaledPage,
						upscalePage = viewModel::upscaleResolvedPage,
						onTapNormalized = handleRightPagedTapStable,
						onLongPress = onLongPressRight,
						onWebViewChallengeLaunched = viewModel::markPendingWebViewRetry,
						onLaunchCloudFlare = onLaunchCloudFlare,
						onLaunchInteractive = onLaunchInteractive,
						fallbackUrl = uiState.manga?.publicUrl,
						onFindAlternative = migrateAction,
						modifier = Modifier
							.weight(1f)
							.fillMaxHeight(),
					)
				}
			}
		}

		val pagerSlotKey: (Int) -> Any = { slotIdx ->
			val slot = spreadSlots.getOrNull(slotIdx)
			val primary = slot?.let { pages.getOrNull(it.primaryIndex) }
			val secondaryId = slot?.secondaryIndex?.let { pages.getOrNull(it)?.id }
			"${primary?.id ?: slotIdx}:${slot?.splitHalf?.name ?: "W"}:${secondaryId ?: -1}"
		}
		val pagerFling = PagerDefaults.flingBehavior(
			state = pagerState,
			pagerSnapDistance = PagerSnapDistance.atMost(1),
		)

		when (uiState.readerMode) {
			ReaderMode.VERTICAL -> {
				VerticalPager(
					state = pagerState,
					flingBehavior = pagerFling,
					key = pagerSlotKey,
					modifier = Modifier.fillMaxSize(),
				) { slotIdx ->
					RenderSpreadSlot(slotIdx)
				}
			}

			ReaderMode.REVERSED -> {
				HorizontalPager(
					state = pagerState,
					flingBehavior = pagerFling,
					key = pagerSlotKey,
					reverseLayout = true,
					modifier = Modifier.fillMaxSize(),
				) { slotIdx ->
					RenderSpreadSlot(slotIdx)
				}
			}

			else -> {
				HorizontalPager(
					state = pagerState,
					flingBehavior = pagerFling,
					key = pagerSlotKey,
					modifier = Modifier.fillMaxSize(),
				) { slotIdx ->
					RenderSpreadSlot(slotIdx)
				}
			}
		}
	}
}

private class ReaderSubsamplingImageView(
	context: Context,
	var isWebtoonMode: Boolean,
) : SubsamplingScaleImageView(context) {
	override fun dispatchTouchEvent(event: MotionEvent): Boolean {
		// Never swallow touches in Webtoon mode (parent Compose viewport owns scroll, zoom, tap, and long-press)
		// or before tiles/header are decoded in Paged mode (outer Compose Box handles instant 0ms tap & long-press).
		if (isWebtoonMode || !isReady) {
			return false
		}
		return super.dispatchTouchEvent(event)
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SsivPageView(
	page: ReaderPage,
	bitmapConfig: Bitmap.Config,
	isWebtoon: Boolean,
	isDoubleTapSmartZoom: Boolean,
	shaderConfig: ReaderShaderConfig,
	colorFilter: ReaderColorFilter = ReaderColorFilter.EMPTY,
	colorWarmth: Float = 0f,
	isAmoledNightMode: Boolean = false,
	isAmbientGlowEnabled: Boolean = false,
	neuralRevision: Int,
	pageRetrySignal: Int = 0,
	isSeamlessStitchEnabled: Boolean = true,
	splitHalf: SplitHalf? = null,
	cachedPageSize: android.util.Size? = null,
	loadPage: suspend (ReaderPage, Boolean) -> Result<Pair<Uri, Rect?>>,
	loadRawPage: (suspend (ReaderPage, Boolean) -> Result<Pair<Uri, Rect?>>)? = null,
	peekUpscaledPage: ((Uri, Rect?) -> Pair<Uri, Rect?>?)? = null,
	upscalePage: (suspend (ReaderPage, Uri, Rect?) -> Result<Pair<Uri, Rect?>>)? = null,
	onTapNormalized: (Float, Float) -> Unit,
	onLongPress: () -> Unit = {},
	onWebViewChallengeLaunched: () -> Unit = {},
	onLaunchCloudFlare: (org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException) -> Unit = {},
	onLaunchInteractive: (org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException) -> Unit = {},
	fallbackUrl: String? = null,
	onFindAlternative: (() -> Unit)? = null,
	isActivePage: Boolean = false,
	zoomCommandToken: Int = 0,
	zoomCommandDelta: Int = 0,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val latestShaderConfig by rememberUpdatedState(shaderConfig)
	val latestColorFilter by rememberUpdatedState(colorFilter)
	val latestColorWarmth by rememberUpdatedState(colorWarmth)
	val latestAmoledNight by rememberUpdatedState(isAmoledNightMode)
	val latestOnTap by rememberUpdatedState(onTapNormalized)
	val latestOnLongPress by rememberUpdatedState(onLongPress)
	val latestSmartZoom by rememberUpdatedState(isDoubleTapSmartZoom)
	val latestPageId by rememberUpdatedState(page.id)
	val stitchKey = remember(page.id, page.index) {
		"${page.id}_${page.index}"
	}
	var retryToken by remember(stitchKey) { mutableStateOf(0) }
	var resolved by remember(stitchKey) { mutableStateOf<Pair<Uri, Rect?>?>(null) }
	var errorText by remember(stitchKey) { mutableStateOf<String?>(null) }
	var errorThrowable by remember(stitchKey) { mutableStateOf<Throwable?>(null) }
	var imageReady by remember(stitchKey) { mutableStateOf(false) }
	var isResolvedNpuUpscaled by remember(stitchKey) { mutableStateOf(false) }

	LaunchedEffect(pageRetrySignal) {
		if (pageRetrySignal > 0 && errorText != null) {
			retryToken++
		}
	}

	LaunchedEffect(stitchKey, retryToken, neuralRevision) {
		errorText = null
		errorThrowable = null
		if (resolved == null) {
			imageReady = false
		}
		if (loadRawPage != null && upscalePage != null) {
			loadRawPage(page, retryToken > 0)
				.onSuccess { rawPair ->
					val preUpscaled = withContext(Dispatchers.IO) {
						peekUpscaledPage?.invoke(rawPair.first, rawPair.second)
					}
					if (preUpscaled != null) {
						isResolvedNpuUpscaled = true
						resolved = preUpscaled
					} else {
						isResolvedNpuUpscaled = false
						resolved = rawPair
						upscalePage(page, rawPair.first, rawPair.second)
							.onSuccess { upscaledPair ->
								if (upscaledPair.first != rawPair.first) {
									isResolvedNpuUpscaled = true
									resolved = upscaledPair
								}
							}
					}
				}
				.onFailure { err ->
					errorThrowable = err
					errorText = err.getDisplayMessage(context.resources)
				}
		} else {
			loadPage(page, retryToken > 0)
				.onSuccess { newPair ->
					if (resolved?.first != newPair.first) {
						imageReady = false
					}
					isResolvedNpuUpscaled = false
					resolved = newPair
				}
				.onFailure { err ->
					errorThrowable = err
					errorText = err.getDisplayMessage(context.resources)
				}
		}
	}

	// Webtoon strips use exact integer pixel heights without aspect clamping so consecutive slices join with 0px seam.
	val boxModifier = if (isWebtoon) {
		modifier
			.fillMaxWidth()
			.layout { measurable, constraints ->
				val w = constraints.maxWidth
				val bounds = resolved?.second
				val h = if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
					((w.toLong() * bounds.height()) / bounds.width()).toInt().coerceAtLeast(1)
				} else if (cachedPageSize != null && cachedPageSize.width > 0 && cachedPageSize.height > 0) {
					((w.toLong() * cachedPageSize.height) / cachedPageSize.width).toInt().coerceAtLeast(1)
				} else {
					(w * 1.42f).roundToInt().coerceAtLeast(1)
				}
				val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
				layout(w, h) { placeable.place(0, 0) }
			}
	} else {
		modifier.fillMaxSize()
	}

	val pair = resolved
	// Forward center-taps and long-presses with 0ms latency whenever fetching, decoding tiles (!imageReady), or failed!
	val useComposeTapFallback = !isWebtoon && (pair == null || !imageReady || errorText != null)
	val fallbackGestureModifier = if (useComposeTapFallback) {
		Modifier.pointerInput(page.id) {
			detectTapGestures(
				onTap = { offset ->
					val nx = if (size.width > 0) (offset.x / size.width.toFloat()).coerceIn(0f, 1f) else 0.5f
					val ny = if (size.height > 0) (offset.y / size.height.toFloat()).coerceIn(0f, 1f) else 0.5f
					latestOnTap(nx, ny)
				},
				onLongPress = { latestOnLongPress() },
			)
		}
	} else {
		Modifier
	}

	Box(
		modifier = boxModifier
			.background(
				if (!isWebtoon && isAmbientGlowEnabled && !isAmoledNightMode) {
					Color.Transparent
				} else {
					Color.Black
				},
			)
			.then(fallbackGestureModifier),
		contentAlignment = Alignment.Center,
	) {
		if (pair != null && errorText == null) {
			val (uri, bounds) = pair
			AndroidView(
				factory = { ctx ->
					val isLowRam = (ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
						?.isLowRamDevice == true
					ReaderSubsamplingImageView(ctx, isWebtoon).apply {
						ssivState(this).lastHandledZoomToken = zoomCommandToken
						isEagerLoadingEnabled = !isLowRam
						panLimit = SubsamplingScaleImageView.PAN_LIMIT_INSIDE
						minimumScaleType = if (isWebtoon) {
							SubsamplingScaleImageView.SCALE_TYPE_CENTER_CROP
						} else {
							SubsamplingScaleImageView.SCALE_TYPE_CENTER_INSIDE
						}
						maxScale = 4f
						isZoomEnabled = !isWebtoon
						isPanEnabled = !isWebtoon
						bitmapDecoderFactory = AvifCapableImageDecoder.Factory(bitmapConfig)
						regionDecoderFactory = AvifCapableRegionDecoder.Factory(bitmapConfig, isLowRam)
						var hadMultiTouch = false
						val tapDetector = GestureDetector(
							ctx,
							object : GestureDetector.SimpleOnGestureListener() {
								override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
									val nx = if (width > 0) (e.x / width.toFloat()).coerceIn(0f, 1f) else 0.5f
									val ny = if (height > 0) (e.y / height.toFloat()).coerceIn(0f, 1f) else 0.5f
									latestOnTap(nx, ny)
									return true
								}

								override fun onLongPress(e: MotionEvent) {
									if (!hadMultiTouch) {
										latestOnLongPress()
									}
								}
							},
						).apply {
							setIsLongpressEnabled(true)
						}
						setOnTouchListener { _, event ->
							when (event.actionMasked) {
								MotionEvent.ACTION_DOWN -> hadMultiTouch = false
								MotionEvent.ACTION_POINTER_DOWN -> {
									hadMultiTouch = true
									val cancelEvent = MotionEvent.obtain(event).apply {
										action = MotionEvent.ACTION_CANCEL
									}
									tapDetector.onTouchEvent(cancelEvent)
									cancelEvent.recycle()
								}
							}
							if (!hadMultiTouch && event.pointerCount == 1) {
								tapDetector.onTouchEvent(event)
							}
							false
						}
						addOnImageEventListener(
							object : DefaultOnImageEventListener {
								override fun onReady() {
									imageReady = true
									val view = this@apply
									val holder = ssivState(view)
									holder.isImageSwapInFlight = false
									holder.displayedIsNpuUpscaled = holder.pendingIsNpuUpscaled
									val pageIdNow = latestPageId
									if (holder.registeredPageId != 0L && holder.registeredPageId != pageIdNow) {
										UpscaleEffect.unregisterView(holder.registeredPageId, view)
									}
									holder.registeredPageId = pageIdNow
									UpscaleEffect.registerView(pageIdNow, view)
									configureSsivScaleAndZoomIfNeeded(view, holder, isWebtoonMode, latestSmartZoom)
									val restore = holder.pendingViewportRestore
									holder.pendingViewportRestore = null
									if (restore != null && !isWebtoonMode && view.width > 0 && view.height > 0 && view.sWidth > 0 && view.sHeight > 0) {
										val newFit = minOf(view.width.toFloat() / view.sWidth.toFloat(), view.height.toFloat() / view.sHeight.toFloat())
										val targetScale = (restore.zoomRatio * newFit).coerceIn(view.minScale, view.maxScale)
										val targetCenter = PointF(
											restore.normCenterX * view.sWidth.toFloat(),
											restore.normCenterY * view.sHeight.toFloat(),
										)
										view.animateScaleAndCenter(targetScale, targetCenter)
											?.withDuration(1L)
											?.withInterruptible(true)
											?.start()
									}
									applyShaderToSsiv(
										view,
										latestShaderConfig,
										latestColorFilter,
										latestColorWarmth,
										latestAmoledNight,
										isNpuUpscaled = holder.displayedIsNpuUpscaled,
										isWebtoon = isWebtoonMode,
									)
								}

								override fun onImageLoadError(e: Throwable) {
									val holder = ssivState(this@apply)
									holder.isImageSwapInFlight = false
									imageReady = false
									errorText = e.localizedMessage ?: "Failed to decode page"
								}
							},
						)
					}
				},
				update = { ssiv ->
					ssiv.isWebtoonMode = isWebtoon
					ssiv.isZoomEnabled = !isWebtoon
					ssiv.isPanEnabled = !isWebtoon
					val holder = ssivState(ssiv)
					val splitRect = if (!isWebtoon && splitHalf != null) {
						val w = bounds?.width() ?: cachedPageSize?.width ?: 0
						val h = bounds?.height() ?: cachedPageSize?.height ?: 0
						if (w > 1 && h > 0) {
							val localSplit = ReaderSpreadAndSliverEngine.computeSplitRegion(w, h, splitHalf)
							if (bounds != null) {
								Rect(
									bounds.left + localSplit.left,
									bounds.top + localSplit.top,
									bounds.left + localSplit.right,
									bounds.top + localSplit.bottom,
								)
							} else {
								localSplit
							}
						} else {
							null
						}
					} else {
						null
					}
					val tagKey = "${stitchKey}_${uri}_${bitmapConfig.name}_${splitHalf?.name}_${splitRect?.flattenToString()}"
					if (holder.imageKey != tagKey) {
						val isFirstLoad = holder.imageKey == null
						holder.imageKey = tagKey
						holder.isImageSwapInFlight = true
						holder.pendingIsNpuUpscaled = isResolvedNpuUpscaled
						holder.scaleConfigKey = null
						if (isFirstLoad) {
							imageReady = false
							holder.pendingViewportRestore = null
						} else if (!isWebtoon && ssiv.isReady && ssiv.width > 0 && ssiv.height > 0 && ssiv.sWidth > 0 && ssiv.sHeight > 0) {
							val prevFit = minOf(ssiv.width.toFloat() / ssiv.sWidth.toFloat(), ssiv.height.toFloat() / ssiv.sHeight.toFloat())
							val center = if (prevFit > 0f && ssiv.scale > prevFit * 1.03f) {
								ssiv.viewToSourceCoord(ssiv.width * 0.5f, ssiv.height * 0.5f)
							} else {
								null
							}
							holder.pendingViewportRestore = if (center != null && prevFit > 0f) {
								SsivViewportRestore(
									zoomRatio = ssiv.scale / prevFit,
									normCenterX = (center.x / ssiv.sWidth.toFloat()).coerceIn(0f, 1f),
									normCenterY = (center.y / ssiv.sHeight.toFloat()).coerceIn(0f, 1f),
								)
							} else {
								null
							}
						} else {
							holder.pendingViewportRestore = null
						}
						val isLowRam = (ssiv.context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
							?.isLowRamDevice == true
						ssiv.bitmapDecoderFactory = AvifCapableImageDecoder.Factory(bitmapConfig)
						ssiv.regionDecoderFactory = AvifCapableRegionDecoder.Factory(bitmapConfig, isLowRam)
						val source = ImageSource.uri(uri).let { src ->
							when {
								splitRect != null -> src.region(splitRect)
								uri.isPdfUri() && bounds != null -> src.region(bounds)
								else -> src
							}
						}
						ssiv.setImage(source)
					}
					if (ssiv.isReady && !holder.isImageSwapInFlight) {
						configureSsivScaleAndZoomIfNeeded(ssiv, holder, isWebtoon, isDoubleTapSmartZoom)
						applyShaderToSsiv(
							ssiv,
							shaderConfig,
							colorFilter,
							colorWarmth,
							isAmoledNightMode,
							isNpuUpscaled = holder.displayedIsNpuUpscaled,
							isWebtoon = isWebtoon,
						)
					}
					if (!isActivePage || isWebtoon) {
						holder.lastHandledZoomToken = zoomCommandToken
					} else if (zoomCommandToken > 0 &&
						zoomCommandDelta != 0 &&
						holder.lastHandledZoomToken != zoomCommandToken &&
						ssiv.isReady
					) {
						holder.lastHandledZoomToken = zoomCommandToken
						val factor = if (zoomCommandDelta > 0) 1.35f else (1f / 1.35f)
						val nextScale = (ssiv.scale * factor).coerceIn(ssiv.minScale, ssiv.maxScale)
						val targetCenter = ssiv.viewToSourceCoord(ssiv.width * 0.5f, ssiv.height * 0.5f)
							?: PointF(ssiv.sWidth * 0.5f, ssiv.sHeight * 0.5f)
						ssiv.animateScaleAndCenter(nextScale, targetCenter)
							?.withDuration(220L)
							?.withInterruptible(true)
							?.start()
					}
				},
				onRelease = {
					val holder = ssivState(it)
					if (holder.registeredPageId != 0L) {
						UpscaleEffect.unregisterView(holder.registeredPageId, it)
						holder.registeredPageId = 0L
					}
					it.recycle()
				},
				modifier = Modifier.fillMaxSize(),
			)
		}

		if (errorText != null) {
			val challenge = errorThrowable?.toWebViewChallengeAction(
				fallbackUrl = page.url.takeIf { it.startsWith("http", ignoreCase = true) } ?: fallbackUrl,
				fallbackSource = page.source,
			)
			val diagnosticLabel = remember(errorThrowable, errorText) {
				classifyPageLoadDiagnostic(errorThrowable, errorText)
			}
			val webViewFallbackUrl = remember(page.url, fallbackUrl) {
				page.url.takeIf { it.startsWith("http", ignoreCase = true) }
					?: fallbackUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
			}
			val recoverShape = NemuriTheme.shapes.cardShape
			Surface(
				color = MaterialTheme.colorScheme.surfaceContainerHigh,
				shape = recoverShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier
					.padding(horizontal = 20.dp, vertical = 16.dp)
					.widthIn(max = 360.dp),
			) {
				Column(
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.spacedBy(10.dp),
					modifier = Modifier.padding(18.dp),
				) {
					Text(
						text = "Page ${page.index + 1} Failed to Load",
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.textPrimary,
					)
					Surface(
						color = NemuriTheme.colors.danger.copy(alpha = 0.14f),
						shape = NemuriTheme.shapes.pillOrSquare,
						border = BorderStroke(1.dp, NemuriTheme.colors.danger.copy(alpha = 0.4f)),
					) {
						Text(
							text = diagnosticLabel,
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.danger,
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
						)
					}
					Text(
						text = errorText.orEmpty(),
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
						textAlign = TextAlign.Center,
						maxLines = 3,
						overflow = TextOverflow.Ellipsis,
					)
					Column(
						modifier = Modifier.fillMaxWidth(),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Button(
							onClick = {
								NemuriHaptics.click(context)
								retryToken++
							},
							shape = NemuriTheme.shapes.tileShape,
							colors = ButtonDefaults.buttonColors(
								containerColor = MaterialTheme.colorScheme.primary,
								contentColor = MaterialTheme.colorScheme.onPrimary,
							),
							modifier = Modifier.fillMaxWidth(),
						) {
							Text("Retry Page (Bypass Cache)", fontWeight = FontWeight.Bold)
						}
						if (challenge != null || webViewFallbackUrl != null) {
							OutlinedButton(
								onClick = {
									NemuriHaptics.click(context)
									onWebViewChallengeLaunched()
									when (challenge) {
										is WebViewChallengeAction.CloudFlare -> onLaunchCloudFlare(challenge.exception)
										is WebViewChallengeAction.Interactive -> onLaunchInteractive(challenge.exception)
										is WebViewChallengeAction.BrowserUrl -> runCatching {
											context.startActivity(challenge.toBrowserIntent(context))
										}
										null -> if (webViewFallbackUrl != null) {
											runCatching {
												context.startActivity(
													AppRouter.browserIntent(context, webViewFallbackUrl, page.source, "Resolve Page ${page.index + 1}"),
												)
											}
										}
									}
								},
								shape = NemuriTheme.shapes.tileShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.6f)),
								modifier = Modifier.fillMaxWidth(),
							) {
								Text("Solve / Open Source in WebView", color = NemuriTheme.colors.cyan)
							}
						}
						if (onFindAlternative != null) {
							TextButton(
								onClick = onFindAlternative,
								modifier = Modifier.align(Alignment.CenterHorizontally),
							) {
								Text("Find Alternative Source", color = NemuriTheme.colors.textSecondary)
							}
						}
					}
				}
			}
		} else if (!imageReady) {
			CircularProgressIndicator(
				color = NemuriTheme.colors.cyan,
				strokeWidth = 2.5.dp,
				modifier = Modifier.size(28.dp),
			)
		}
	}
}

private fun configureSsivScaleAndZoomIfNeeded(
	ssiv: SubsamplingScaleImageView,
	holder: SsivHolderState,
	isWebtoon: Boolean,
	smartDoubleTapFill: Boolean,
) {
	if (ssiv.width <= 0 || ssiv.height <= 0 || ssiv.sWidth <= 0 || ssiv.sHeight <= 0) return
	val key = SsivScaleConfigKey(
		viewW = ssiv.width,
		viewH = ssiv.height,
		srcW = ssiv.sWidth,
		srcH = ssiv.sHeight,
		isWebtoon = isWebtoon,
		smartDoubleTapFill = smartDoubleTapFill,
	)
	if (holder.scaleConfigKey == key) return
	holder.scaleConfigKey = key
	configureSsivScaleAndZoom(ssiv, isWebtoon, smartDoubleTapFill)
}

private fun configureSsivScaleAndZoom(
	ssiv: SubsamplingScaleImageView,
	isWebtoon: Boolean,
	smartDoubleTapFill: Boolean,
) {
	val vW = ssiv.width.toFloat()
	val vH = ssiv.height.toFloat()
	val sW = ssiv.sWidth.toFloat()
	val sH = ssiv.sHeight.toFloat()
	if (vW <= 0f || vH <= 0f || sW <= 0f || sH <= 0f) return

	val fitScale = minOf(vW / sW, vH / sH)
	val fillScale = maxOf(vW / sW, vH / sH)
	if (isWebtoon) {
		ssiv.minimumScaleType = SubsamplingScaleImageView.SCALE_TYPE_CUSTOM
		ssiv.minScale = fillScale
		ssiv.maxScale = fillScale
	} else {
		ssiv.minimumScaleType = SubsamplingScaleImageView.SCALE_TYPE_CENTER_INSIDE
		ssiv.maxScale = maxOf(fillScale * 2.5f, fitScale * 4.0f, 4.0f)
		val targetDoubleTap = if (smartDoubleTapFill && fillScale > fitScale * 1.12f) {
			fillScale
		} else {
			fitScale * 2.0f
		}
		ssiv.doubleTapZoomScale = targetDoubleTap
		ssiv.doubleTapZoomStyle = SubsamplingScaleImageView.ZOOM_FOCUS_FIXED
	}
}

private data class AppliedShaderState(
	val shaderKey: Pair<ReaderShaderConfig, Int>?,
	val antiMoireDownscaleRatio: Float = 1f,
	val colorFilter: ReaderColorFilter = ReaderColorFilter.EMPTY,
	val quantizedWarmth: Int = 0,
	val isAmoledNightMode: Boolean = false,
	val preferSinglePass: Boolean = false,
	val skipAllRenderEffects: Boolean = false,
)

private data class SsivScaleConfigKey(
	val viewW: Int,
	val viewH: Int,
	val srcW: Int,
	val srcH: Int,
	val isWebtoon: Boolean,
	val smartDoubleTapFill: Boolean,
)

private data class SsivViewportRestore(
	val zoomRatio: Float,
	val normCenterX: Float,
	val normCenterY: Float,
)

private class SsivHolderState(
	var imageKey: String? = null,
	var shaderState: AppliedShaderState? = null,
	var lastHandledZoomToken: Int = 0,
	var pendingViewportRestore: SsivViewportRestore? = null,
	var isImageSwapInFlight: Boolean = false,
	var displayedIsNpuUpscaled: Boolean = false,
	var pendingIsNpuUpscaled: Boolean = false,
	var scaleConfigKey: SsivScaleConfigKey? = null,
	var registeredPageId: Long = 0L,
)

private fun ssivState(ssiv: SubsamplingScaleImageView): SsivHolderState =
	(ssiv.tag as? SsivHolderState) ?: SsivHolderState().also { ssiv.tag = it }

private fun buildEffectiveColorFilter(
	colorFilter: ReaderColorFilter,
	warmth: Float,
	isAmoledNightMode: Boolean = false,
): ColorMatrixColorFilter? {
	val w = warmth.coerceIn(0f, 1f)
	val effectiveWarmth = when {
		w > 0.01f -> w
		colorFilter.isBookBackground -> 0.45f
		else -> 0f
	}
	if (!colorFilter.isGrayscale &&
		!colorFilter.isInverted &&
		colorFilter.brightness == 0f &&
		colorFilter.contrast == 0f &&
		effectiveWarmth <= 0f &&
		!isAmoledNightMode
	) {
		return null
	}
	val cm = ColorMatrix()
	if (colorFilter.isGrayscale) {
		cm.setSaturation(0f)
	}
	if (colorFilter.isInverted) {
		cm.postConcat(
			ColorMatrix(
				floatArrayOf(
					-1f, 0f, 0f, 0f, 255f,
					0f, -1f, 0f, 0f, 255f,
					0f, 0f, -1f, 0f, 255f,
					0f, 0f, 0f, 1f, 0f,
				),
			),
		)
	}
	if (colorFilter.brightness != 0f) {
		val bScale = (colorFilter.brightness + 1f).coerceAtLeast(0.05f)
		cm.postConcat(ColorMatrix().apply { setScale(bScale, bScale, bScale, 1f) })
	}
	if (colorFilter.contrast != 0f) {
		val cScale = (colorFilter.contrast + 1f).coerceAtLeast(0.05f)
		val translate = (-0.5f * cScale + 0.5f) * 255f
		cm.postConcat(
			ColorMatrix(
				floatArrayOf(
					cScale, 0f, 0f, 0f, translate,
					0f, cScale, 0f, 0f, translate,
					0f, 0f, cScale, 0f, translate,
					0f, 0f, 0f, 1f, 0f,
				),
			),
		)
	}
	if (effectiveWarmth > 0f) {
		val gScale = 1f - (0.09f * effectiveWarmth)
		val bScale = 1f - (0.28f * effectiveWarmth)
		cm.postConcat(
			ColorMatrix(
				floatArrayOf(
					1f, 0f, 0f, 0f, 0f,
					0f, gScale, 0f, 0f, 0f,
					0f, 0f, bScale, 0f, 0f,
					0f, 0f, 0f, 1f, 0f,
				),
			),
		)
	}
	if (isAmoledNightMode && !colorFilter.isInverted) {
		// Crushes muddy grey ink toward true OLED #000000 while softening bright paper highlights.
		cm.postConcat(
			ColorMatrix(
				floatArrayOf(
					0.94f, 0f, 0f, 0f, -8f,
					0f, 0.94f, 0f, 0f, -8f,
					0f, 0f, 0.94f, 0f, -8f,
					0f, 0f, 0f, 1f, 0f,
				),
			),
		)
	}
	return ColorMatrixColorFilter(cm)
}

private fun applyShaderToSsiv(
	ssiv: SubsamplingScaleImageView,
	config: ReaderShaderConfig,
	colorFilter: ReaderColorFilter = ReaderColorFilter.EMPTY,
	colorWarmth: Float = 0f,
	isAmoledNightMode: Boolean = false,
	isNpuUpscaled: Boolean = false,
	isWebtoon: Boolean = false,
) {
	if (!ssiv.isReady || ssiv.sWidth <= 0 || ssiv.width <= 0 || ssiv.height <= 0) return
	val rawFitScale = (ssiv.width.toFloat() / ssiv.sWidth.toFloat()).coerceAtLeast(UpscaleEffect.MIN_SCALE)
	val quantizedFitScaleTenths = (rawFitScale * 10f).roundToInt().coerceAtLeast((UpscaleEffect.MIN_SCALE * 10f).roundToInt())
	val fitScale = quantizedFitScaleTenths / 10f
	val viewPixels = ssiv.width.toLong() * ssiv.height.toLong()
	val skipAllRenderEffects = isWebtoon && (ssiv.height > 6144 || viewPixels > 12_000_000L)
	var effectiveConfig = if (isNpuUpscaled && config.preset != ReaderShaderPreset.OFF) {
		// Prevent double-upscaling lag (NPU 2x already reconstructed pixels; preserve Ink+ / Descreen only).
		config.copy(preset = ReaderShaderPreset.OFF)
	} else {
		config
	}
	if (isWebtoon && (ssiv.height > 2800 || viewPixels > 5_500_000L)) {
		// Tall Webtoon strips allocate huge chained HWUI offscreen FBOs every frame if multi-tap AGSL is active.
		effectiveConfig = effectiveConfig.copy(preset = ReaderShaderPreset.OFF, descreen = false)
	}
	val isPowerSave = if (!skipAllRenderEffects && effectiveConfig.isActive) {
		(ssiv.context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
	} else {
		false
	}
	val preferSinglePass = isWebtoon
	// SSIV already enables hardware mipmaps (setHasMipMap(true)) on decoded tiles; applying a
	// screen-space blur after rasterization softens crisp text and 2x neural output.
	val effectiveAntiMoire = 1f
	val quantizedWarmth = (colorWarmth.coerceIn(0f, 1f) * 100f).roundToInt()
	val desired = AppliedShaderState(
		shaderKey = if (!skipAllRenderEffects && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && effectiveConfig.isActive && !isPowerSave) {
			effectiveConfig to quantizedFitScaleTenths
		} else {
			null
		},
		antiMoireDownscaleRatio = effectiveAntiMoire,
		colorFilter = colorFilter,
		quantizedWarmth = quantizedWarmth,
		isAmoledNightMode = isAmoledNightMode,
		preferSinglePass = preferSinglePass,
		skipAllRenderEffects = skipAllRenderEffects,
	)
	val holder = ssivState(ssiv)
	if (holder.shaderState == desired) return
	holder.shaderState = desired

	if (skipAllRenderEffects) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			ssiv.setRenderEffect(null)
		} else {
			ssiv.setLayerType(View.LAYER_TYPE_NONE, null)
		}
		return
	}

	val matrixFilter = buildEffectiveColorFilter(colorFilter, quantizedWarmth / 100f, isAmoledNightMode)
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
		val cfEffect = matrixFilter?.let { RenderEffect.createColorFilterEffect(it) }
		val upscaleEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
			(desired.shaderKey != null || effectiveAntiMoire > 1.15f)
		) {
			UpscaleEffect.create(
				fitScale,
				effectiveConfig,
				antiMoireDownscaleRatio = effectiveAntiMoire,
				preferSinglePass = preferSinglePass,
			)
		} else {
			null
		}
		val combined = when {
			cfEffect != null && upscaleEffect != null -> RenderEffect.createChainEffect(cfEffect, upscaleEffect)
			cfEffect != null -> cfEffect
			upscaleEffect != null -> upscaleEffect
			else -> null
		}
		ssiv.setRenderEffect(combined)
	} else {
		if (matrixFilter != null) {
			ssiv.setLayerType(
				View.LAYER_TYPE_HARDWARE,
				Paint().apply { this.colorFilter = matrixFilter },
			)
		} else {
			ssiv.setLayerType(View.LAYER_TYPE_NONE, null)
		}
	}
}
