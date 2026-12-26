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

internal fun resolveSnapEdge(normX: Float, normY: Float): ReaderScrubberEdge = when {
	normY < 0.22f -> ReaderScrubberEdge.TOP
	normY > 0.78f -> ReaderScrubberEdge.BOTTOM
	normX < 0.5f -> ReaderScrubberEdge.LEFT
	else -> ReaderScrubberEdge.RIGHT
}

@Composable
internal fun ReaderScrubberEdgeSnapOverlay(targetEdge: ReaderScrubberEdge) {
	val cyan = NemuriTheme.colors.cyan
	Box(modifier = Modifier.fillMaxSize()) {
		val barModifier = when (targetEdge) {
			ReaderScrubberEdge.TOP -> Modifier
				.align(Alignment.TopCenter)
				.statusBarsPadding()
				.padding(horizontal = 24.dp, vertical = 56.dp)
				.fillMaxWidth()
				.height(8.dp)
			ReaderScrubberEdge.BOTTOM -> Modifier
				.align(Alignment.BottomCenter)
				.navigationBarsPadding()
				.padding(horizontal = 24.dp, vertical = 72.dp)
				.fillMaxWidth()
				.height(8.dp)
			ReaderScrubberEdge.LEFT -> Modifier
				.align(Alignment.CenterStart)
				.padding(start = 10.dp)
				.width(8.dp)
				.height(210.dp)
			ReaderScrubberEdge.RIGHT -> Modifier
				.align(Alignment.CenterEnd)
				.padding(end = 10.dp)
				.width(8.dp)
				.height(210.dp)
		}
		Box(
			modifier = barModifier
				.clip(NemuriTheme.pillShape())
				.background(cyan.copy(alpha = 0.72f)),
		)
		Surface(
			color = NemuriTheme.colors.dock.copy(alpha = 0.92f),
			shape = NemuriTheme.pillShape(),
			border = BorderStroke(1.dp, cyan.copy(alpha = 0.65f)),
			modifier = Modifier.align(Alignment.Center),
		) {
			Text(
				text = "Snap Scrubber: ${targetEdge.label}",
				style = MaterialTheme.typography.labelMedium,
				fontWeight = FontWeight.Bold,
				color = cyan,
				modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
			)
		}
	}
}

internal fun Modifier.scrubberTrackGestures(
	key: Any?,
	resolveIndex: (Offset) -> Int,
	onTapCommit: (Int) -> Unit,
	onScrubStart: (Int) -> Unit,
	onScrubMove: (Int) -> Unit,
	onScrubEnd: () -> Unit,
	onScrubCancel: () -> Unit,
): Modifier = this
	.pointerInput(key) {
		detectTapGestures { offset -> onTapCommit(resolveIndex(offset)) }
	}
	.pointerInput(key) {
		detectDragGestures(
			onDragStart = { offset -> onScrubStart(resolveIndex(offset)) },
			onDrag = { change, _ ->
				change.consume()
				onScrubMove(resolveIndex(change.position))
			},
			onDragEnd = onScrubEnd,
			onDragCancel = onScrubCancel,
		)
	}

@Composable
internal fun ReaderMovableCapsuleScrubber(
	edge: ReaderScrubberEdge,
	currentIndex: Int,
	itemCount: Int,
	currentDisplayNumber: Int,
	totalDisplayNumber: Int,
	isRtl: Boolean,
	isHapticsEnabled: Boolean = true,
	hapticStrength: HapticStrength = HapticStrength.STRONG,
	canGoPrevChapter: Boolean,
	canGoNextChapter: Boolean,
	screenWidthPx: Float,
	screenHeightPx: Float,
	onSelectIndex: (Int) -> Unit,
	onPrevChapter: () -> Unit,
	onNextChapter: () -> Unit,
	onDragStateChange: (Boolean, ReaderScrubberEdge?) -> Unit,
	onTrackScrubStateChange: (Boolean) -> Unit = {},
	onSnapEdge: (ReaderScrubberEdge) -> Unit,
) {
	val context = LocalContext.current
	val capsuleBg = NemuriTheme.colors.dock.copy(alpha = 0.90f)
	val capsuleBorder = BorderStroke(1.dp, NemuriTheme.colors.border.copy(alpha = 0.85f))
	val accentColor = NemuriTheme.colors.cyan

	var rootTopLeft by remember { mutableStateOf(Offset.Zero) }
	var dragDelta by remember { mutableStateOf(Offset.Zero) }
	var dragFingerRoot by remember { mutableStateOf(Offset.Zero) }
	var lastSnapCandidate by remember { mutableStateOf<ReaderScrubberEdge?>(null) }

	val maxIdx = (itemCount - 1).coerceAtLeast(0)
	var isTrackScrubbing by remember { mutableStateOf(false) }
	var trackScrubIdx by remember(itemCount) { mutableIntStateOf(currentIndex.coerceIn(0, maxIdx)) }
	LaunchedEffect(currentIndex, itemCount) {
		if (!isTrackScrubbing) {
			trackScrubIdx = currentIndex.coerceIn(0, maxIdx)
		}
	}
	LaunchedEffect(isTrackScrubbing) {
		onTrackScrubStateChange(isTrackScrubbing)
	}
	DisposableEffect(Unit) {
		onDispose { onTrackScrubStateChange(false) }
	}

	val displayedIndex = if (isTrackScrubbing) trackScrubIdx.coerceIn(0, maxIdx) else currentIndex.coerceIn(0, maxIdx)
	val progress = if (itemCount > 1) {
		(displayedIndex.toFloat() / maxIdx.toFloat()).coerceIn(0f, 1f)
	} else {
		0f
	}
	val shownDisplayNumber = if (isTrackScrubbing) {
		if (totalDisplayNumber <= 1) 1 else ((progress * (totalDisplayNumber - 1)).roundToInt() + 1).coerceIn(1, totalDisplayNumber)
	} else {
		currentDisplayNumber
	}

	fun idxFromFraction(rawFraction: Float, reverse: Boolean): Int {
		if (itemCount <= 1) return 0
		val clamped = rawFraction.coerceIn(0f, 1f)
		val effective = if (reverse) 1f - clamped else clamped
		return (effective * maxIdx).roundToInt().coerceIn(0, maxIdx)
	}

	fun updateScrubPreview(targetIdx: Int) {
		if (targetIdx != trackScrubIdx) {
			trackScrubIdx = targetIdx
			if (isHapticsEnabled) {
				NemuriHaptics.tick(context, hapticStrength)
			}
		}
	}

	val dragSnapModifier = Modifier
		.onGloballyPositioned { coords -> rootTopLeft = coords.positionInRoot() }
		.graphicsLayer {
			translationX = dragDelta.x
			translationY = dragDelta.y
			if (lastSnapCandidate != null) {
				scaleX = 1.05f
				scaleY = 1.05f
			}
		}
		.pointerInput(edge, screenWidthPx, screenHeightPx) {
			detectDragGesturesAfterLongPress(
				onDragStart = { startLocal ->
					if (isHapticsEnabled) {
						NemuriHaptics.heavyClick(context, hapticStrength)
					}
					dragDelta = Offset.Zero
					dragFingerRoot = rootTopLeft + startLocal
					val nx = (dragFingerRoot.x / screenWidthPx).coerceIn(0f, 1f)
					val ny = (dragFingerRoot.y / screenHeightPx).coerceIn(0f, 1f)
					val candidate = resolveSnapEdge(nx, ny)
					lastSnapCandidate = candidate
					onDragStateChange(true, candidate)
				},
				onDrag = { change, amount ->
					change.consume()
					dragDelta += amount
					dragFingerRoot += amount
					val nx = (dragFingerRoot.x / screenWidthPx).coerceIn(0f, 1f)
					val ny = (dragFingerRoot.y / screenHeightPx).coerceIn(0f, 1f)
					val candidate = resolveSnapEdge(nx, ny)
					if (candidate != lastSnapCandidate) {
						if (isHapticsEnabled) {
							NemuriHaptics.tick(context, hapticStrength)
						}
						lastSnapCandidate = candidate
						onDragStateChange(true, candidate)
					}
				},
				onDragEnd = {
					val snapped = lastSnapCandidate
					dragDelta = Offset.Zero
					lastSnapCandidate = null
					onDragStateChange(false, null)
					if (snapped != null && snapped != edge) {
						onSnapEdge(snapped)
					}
				},
				onDragCancel = {
					dragDelta = Offset.Zero
					lastSnapCandidate = null
					onDragStateChange(false, null)
				},
			)
		}

	val navButtonShape = NemuriTheme.shape(16.dp)
	val verticalCapsuleShape = NemuriTheme.shape(24.dp)
	val horizontalNavShape = NemuriTheme.shape(15.dp)
	val horizontalCapsuleShape = NemuriTheme.shape(25.dp)
	val previewPct = (progress * 100f).roundToInt().coerceIn(0, 100)

	@Composable
	fun ScrubberPreviewBadge() {
		if (!isTrackScrubbing) return
		Surface(
			color = NemuriTheme.colors.dock.copy(alpha = 0.96f),
			shape = NemuriTheme.shapes.pillOrSquare,
			border = BorderStroke(1.dp, accentColor.copy(alpha = 0.72f)),
			shadowElevation = 8.dp,
		) {
			Text(
				text = "Page $shownDisplayNumber / $totalDisplayNumber • $previewPct%",
				style = MaterialTheme.typography.labelMedium,
				fontWeight = FontWeight.Bold,
				color = accentColor,
				maxLines = 1,
				modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
			)
		}
	}

	@Composable
	fun VerticalScrubberColumn() {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Surface(
				color = capsuleBg,
				shape = navButtonShape,
				border = capsuleBorder,
				modifier = Modifier.size(46.dp),
			) {
				IconButton(
					onClick = {
						if (isHapticsEnabled) {
							NemuriHaptics.click(context, hapticStrength)
						}
						onPrevChapter()
					},
					enabled = canGoPrevChapter,
					modifier = Modifier.fillMaxSize(),
				) {
					Icon(
						imageVector = Icons.Default.SkipPrevious,
						contentDescription = "Previous chapter",
						tint = if (canGoPrevChapter) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textDim,
						modifier = Modifier
							.size(22.dp)
							.rotate(90f),
					)
				}
			}

			Surface(
				color = capsuleBg,
				shape = verticalCapsuleShape,
				border = capsuleBorder,
				modifier = Modifier
					.width(48.dp)
					.height(264.dp),
			) {
				Column(
					modifier = Modifier
						.fillMaxSize()
						.padding(vertical = 10.dp),
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.SpaceBetween,
				) {
					Text(
						text = "$shownDisplayNumber",
						style = MaterialTheme.typography.labelMedium,
						fontWeight = FontWeight.Bold,
						color = accentColor,
					)

					var trackHeightPx by remember { mutableStateOf(1f) }
					val idxForY: (Float) -> Int = { yPx ->
						idxFromFraction(yPx / trackHeightPx.coerceAtLeast(1f), reverse = false)
					}

					Box(
						modifier = Modifier
							.weight(1f)
							.fillMaxWidth()
							.padding(vertical = 8.dp)
							.onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
							.scrubberTrackGestures(
								key = itemCount,
								resolveIndex = { offset -> idxForY(offset.y) },
								onTapCommit = { targetIdx ->
									trackScrubIdx = targetIdx
									onSelectIndex(targetIdx)
								},
								onScrubStart = { targetIdx ->
									isTrackScrubbing = true
									updateScrubPreview(targetIdx)
								},
								onScrubMove = ::updateScrubPreview,
								onScrubEnd = {
									val committed = trackScrubIdx
									isTrackScrubbing = false
									onSelectIndex(committed)
								},
								onScrubCancel = { isTrackScrubbing = false },
							),
						contentAlignment = Alignment.Center,
					) {
						val verticalInactiveTrackColor = NemuriTheme.colors.textMuted.copy(alpha = 0.30f)
						Canvas(modifier = Modifier.fillMaxSize()) {
							val centerX = size.width / 2f
							val trackTop = 4.dp.toPx()
							val trackBottom = (size.height - 4.dp.toPx()).coerceAtLeast(trackTop + 1f)
							val thumbY = trackTop + (trackBottom - trackTop) * progress

							drawLine(
								color = verticalInactiveTrackColor,
								start = Offset(centerX, trackTop),
								end = Offset(centerX, trackBottom),
								strokeWidth = 4.5.dp.toPx(),
								cap = StrokeCap.Round,
							)
							drawLine(
								color = accentColor,
								start = Offset(centerX, trackTop),
								end = Offset(centerX, thumbY),
								strokeWidth = 5.dp.toPx(),
								cap = StrokeCap.Round,
							)
							val halfThumbW = 12.dp.toPx()
							drawLine(
								color = accentColor,
								start = Offset(centerX - halfThumbW, thumbY),
								end = Offset(centerX + halfThumbW, thumbY),
								strokeWidth = 5.dp.toPx(),
								cap = StrokeCap.Round,
							)
						}
					}

					Text(
						text = "$totalDisplayNumber",
						style = MaterialTheme.typography.labelMedium,
						color = NemuriTheme.colors.textSecondary,
					)
				}
			}

			Surface(
				color = capsuleBg,
				shape = navButtonShape,
				border = capsuleBorder,
				modifier = Modifier.size(46.dp),
			) {
				IconButton(
					onClick = {
						if (isHapticsEnabled) {
							NemuriHaptics.click(context, hapticStrength)
						}
						onNextChapter()
					},
					enabled = canGoNextChapter,
					modifier = Modifier.fillMaxSize(),
				) {
					Icon(
						imageVector = Icons.Default.SkipNext,
						contentDescription = "Next chapter",
						tint = if (canGoNextChapter) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textDim,
						modifier = Modifier
							.size(22.dp)
							.rotate(90f),
					)
				}
			}
		}
	}

	@Composable
	fun HorizontalScrubberRow() {
		Row(
			modifier = Modifier.fillMaxWidth(),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			val leftEnabled = if (isRtl) canGoNextChapter else canGoPrevChapter
			val rightEnabled = if (isRtl) canGoPrevChapter else canGoNextChapter
			Surface(
				color = capsuleBg,
				shape = horizontalNavShape,
				border = capsuleBorder,
				modifier = Modifier.size(48.dp),
			) {
				IconButton(
					onClick = {
						if (isHapticsEnabled) {
							NemuriHaptics.click(context, hapticStrength)
						}
						if (isRtl) onNextChapter() else onPrevChapter()
					},
					enabled = leftEnabled,
					modifier = Modifier.fillMaxSize(),
				) {
					Icon(
						imageVector = Icons.Default.SkipPrevious,
						contentDescription = if (isRtl) "Next chapter" else "Previous chapter",
						tint = if (leftEnabled) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textDim,
						modifier = Modifier.size(22.dp),
					)
				}
			}

			Surface(
				color = capsuleBg,
				shape = horizontalCapsuleShape,
				border = capsuleBorder,
				modifier = Modifier
					.weight(1f)
					.height(50.dp),
			) {
				Row(
					modifier = Modifier
						.fillMaxSize()
						.padding(horizontal = 14.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					val leftLabel = if (isRtl) "$totalDisplayNumber" else "$shownDisplayNumber"
					val rightLabel = if (isRtl) "$shownDisplayNumber" else "$totalDisplayNumber"

					Text(
						text = leftLabel,
						style = MaterialTheme.typography.labelMedium,
						fontWeight = if (!isRtl) FontWeight.Bold else FontWeight.Normal,
						color = if (!isRtl) accentColor else NemuriTheme.colors.textSecondary,
					)

					var trackWidthPx by remember { mutableStateOf(1f) }
					val visualFrac = if (isRtl) 1f - progress else progress
					val idxForX: (Float) -> Int = { xPx ->
						idxFromFraction(xPx / trackWidthPx.coerceAtLeast(1f), reverse = isRtl)
					}

					Box(
						modifier = Modifier
							.weight(1f)
							.fillMaxHeight()
							.onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
							.scrubberTrackGestures(
								key = itemCount to isRtl,
								resolveIndex = { offset -> idxForX(offset.x) },
								onTapCommit = { targetIdx ->
									trackScrubIdx = targetIdx
									onSelectIndex(targetIdx)
								},
								onScrubStart = { targetIdx ->
									isTrackScrubbing = true
									updateScrubPreview(targetIdx)
								},
								onScrubMove = ::updateScrubPreview,
								onScrubEnd = {
									val committed = trackScrubIdx
									isTrackScrubbing = false
									onSelectIndex(committed)
								},
								onScrubCancel = { isTrackScrubbing = false },
							),
						contentAlignment = Alignment.Center,
					) {
						val horizontalInactiveTrackColor = NemuriTheme.colors.textMuted.copy(alpha = 0.30f)
						Canvas(modifier = Modifier.fillMaxSize()) {
							val centerY = size.height / 2f
							val trackLeft = 4.dp.toPx()
							val trackRight = (size.width - 4.dp.toPx()).coerceAtLeast(trackLeft + 1f)
							val thumbX = trackLeft + (trackRight - trackLeft) * visualFrac

							drawLine(
								color = horizontalInactiveTrackColor,
								start = Offset(trackLeft, centerY),
								end = Offset(trackRight, centerY),
								strokeWidth = 4.5.dp.toPx(),
								cap = StrokeCap.Round,
							)
							if (isRtl) {
								drawLine(
									color = accentColor,
									start = Offset(thumbX, centerY),
									end = Offset(trackRight, centerY),
									strokeWidth = 5.dp.toPx(),
									cap = StrokeCap.Round,
								)
							} else {
								drawLine(
									color = accentColor,
									start = Offset(trackLeft, centerY),
									end = Offset(thumbX, centerY),
									strokeWidth = 5.dp.toPx(),
									cap = StrokeCap.Round,
								)
							}
							val halfThumbH = 11.dp.toPx()
							drawLine(
								color = accentColor,
								start = Offset(thumbX, centerY - halfThumbH),
								end = Offset(thumbX, centerY + halfThumbH),
								strokeWidth = 5.dp.toPx(),
								cap = StrokeCap.Round,
							)
						}
					}

					Text(
						text = rightLabel,
						style = MaterialTheme.typography.labelMedium,
						fontWeight = if (isRtl) FontWeight.Bold else FontWeight.Normal,
						color = if (isRtl) accentColor else NemuriTheme.colors.textSecondary,
					)
				}
			}

			Surface(
				color = capsuleBg,
				shape = horizontalNavShape,
				border = capsuleBorder,
				modifier = Modifier.size(48.dp),
			) {
				IconButton(
					onClick = {
						if (isHapticsEnabled) {
							NemuriHaptics.click(context, hapticStrength)
						}
						if (isRtl) onPrevChapter() else onNextChapter()
					},
					enabled = rightEnabled,
					modifier = Modifier.fillMaxSize(),
				) {
					Icon(
						imageVector = Icons.Default.SkipNext,
						contentDescription = if (isRtl) "Previous chapter" else "Next chapter",
						tint = if (rightEnabled) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textDim,
						modifier = Modifier.size(22.dp),
					)
				}
			}
		}
	}

	if (edge.isVertical) {
		Row(
			modifier = dragSnapModifier.systemGestureExclusion(),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(10.dp),
		) {
			if (edge == ReaderScrubberEdge.RIGHT) {
				ScrubberPreviewBadge()
				VerticalScrubberColumn()
			} else {
				VerticalScrubberColumn()
				ScrubberPreviewBadge()
			}
		}
	} else {
		Column(
			modifier = dragSnapModifier.fillMaxWidth(),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			if (edge == ReaderScrubberEdge.BOTTOM) {
				ScrubberPreviewBadge()
				HorizontalScrubberRow()
			} else {
				HorizontalScrubberRow()
				ScrubberPreviewBadge()
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderChallengeScreen(
	title: String,
	message: String,
	actionLabel: String,
	onAction: () -> Unit,
	onRetry: () -> Unit,
	onFindAlternative: (() -> Unit)? = null,
	onBack: () -> Unit,
) {
	Column(
		modifier = Modifier
			.fillMaxSize()
			.statusBarsPadding()
			.padding(24.dp),
		verticalArrangement = Arrangement.Center,
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(title, style = MaterialTheme.typography.titleMedium, color = NemuriTheme.colors.textPrimary)
		Spacer(modifier = Modifier.height(8.dp))
		Text(message, style = MaterialTheme.typography.bodyMedium, color = NemuriTheme.colors.textMuted, textAlign = TextAlign.Center)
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
			TextButton(onClick = onRetry) { Text("Retry", color = NemuriTheme.colors.cyan) }
			if (onFindAlternative != null) {
				TextButton(onClick = onFindAlternative) {
					Text("Find Alternative", color = NemuriTheme.colors.textPrimary)
				}
			}
			TextButton(onClick = onBack) { Text("Close", color = NemuriTheme.colors.textSecondary) }
		}
	}
}

internal fun openMigrateFromReader(context: Context, mangaId: Long) {
	if (mangaId == 0L) return
	val intent = Intent(context, MainActivity::class.java)
		.putExtra(EXTRA_OPEN_MIGRATE_MANGA_ID, mangaId)
		.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
	context.startActivity(intent)
	(context as? android.app.Activity)?.finish()
}

