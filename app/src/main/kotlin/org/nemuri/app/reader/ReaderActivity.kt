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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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

@AndroidEntryPoint
class ReaderActivity : FragmentActivity() {

	@Inject
	lateinit var toastManager: NemuriToastManager

	private val viewModel: ReaderViewModel by viewModels()
	private var volumeKeyCallback: ((Boolean) -> Unit)? = null
	private var keepSystemBarsVisible: Boolean = false

	private fun applySystemBarsVisibility(visible: Boolean) {
		keepSystemBarsVisible = visible
		val controller = WindowCompat.getInsetsController(window, window.decorView)
		controller.systemBarsBehavior =
			WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
		if (visible) {
			controller.show(WindowInsetsCompat.Type.systemBars())
		} else {
			controller.hide(WindowInsetsCompat.Type.systemBars())
		}
	}

	override fun onWindowFocusChanged(hasFocus: Boolean) {
		super.onWindowFocusChanged(hasFocus)
		if (hasFocus && !keepSystemBarsVisible) {
			applySystemBarsVisibility(false)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			window.attributes = window.attributes.apply {
				layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
					WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
				} else {
					WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
				}
			}
		}
		window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
		applySystemBarsVisibility(false)

		setContent {
			val uiState by viewModel.uiState.collectAsStateWithLifecycle()
			NemuriTheme(
				themeMode = uiState.appThemeMode,
				amoled = uiState.isAppAmoled,
				colorScheme = uiState.appColorScheme,
			) {
				val appLockManager = remember { AppLockManager.from(this@ReaderActivity) }
				val isAppLocked by appLockManager.isLocked.collectAsStateWithLifecycle()
				val isMangaNsfw = remember(uiState.manga) {
					val m = uiState.manga
					m != null && (m.contentRating == org.koitharu.kotatsu.parsers.model.ContentRating.ADULT ||
						m.tags.any { it.title.lowercase() in setOf("18+", "adult", "erotica", "pornographic", "smut", "hentai") })
				}
				var isUpscalePreviewOpen by remember { mutableStateOf(false) }

				ObserveWindowSecurity(
					isSessionIncognito = uiState.isIncognito,
					isNsfwContent = isMangaNsfw,
					isAppLocked = isAppLocked,
					allowScreenshotsOverride = isUpscalePreviewOpen,
				)

				var manualOrientation by rememberSaveable {
					mutableStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
				}
				val isLandscapeNow = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

				LaunchedEffect(manualOrientation) {
					requestedOrientation = manualOrientation
				}

				LaunchedEffect(uiState.keepScreenOn) {
					if (uiState.keepScreenOn) {
						window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
					} else {
						window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
					}
				}

				LaunchedEffect(uiState.screenBrightnessOverride) {
					val targetBrightness = uiState.screenBrightnessOverride
						?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
					window.attributes = window.attributes.apply {
						screenBrightness = targetBrightness
					}
				}

				Box(modifier = Modifier.fillMaxSize()) {
					var readerWantsSystemBars by remember { mutableStateOf(false) }
					LaunchedEffect(readerWantsSystemBars, isAppLocked) {
						applySystemBarsVisibility(readerWantsSystemBars || isAppLocked)
					}
					ReaderRootScreen(
						uiState = uiState,
						toastManager = toastManager,
						viewModel = viewModel,
						isLandscape = isLandscapeNow,
						isOrientationLocked = manualOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
						onToggleManualRotate = {
							manualOrientation = if (isLandscapeNow) {
								ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
							} else {
								ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
							}
						},
						onResetAutoRotate = {
							manualOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
						},
						onSystemBarsVisibilityChange = { readerWantsSystemBars = it },
						onPreviewSheetVisibilityChange = { isUpscalePreviewOpen = it },
						onRegisterVolumeHandler = { volumeKeyCallback = it },
						onBack = { finish() },
					)
					AppLockShieldOverlay(
						isLocked = isAppLocked,
						onUnlocked = appLockManager::unlock,
					)
				}
			}
		}
	}

	override fun onStart() {
		super.onStart()
		CacheQuotaTrimmer.isReaderInForeground = true
	}

	override fun onResume() {
		super.onResume()
		viewModel.triggerFailedPageRetryOnResume()
	}

	override fun onPause() {
		viewModel.onPauseReading()
		super.onPause()
	}

	override fun onStop() {
		CacheQuotaTrimmer.isReaderInForeground = false
		super.onStop()
	}

	override fun onDestroy() {
		if (isFinishing) {
			viewModel.releaseUpscalerOnClose()
		}
		super.onDestroy()
	}

	override fun dispatchKeyEvent(event: KeyEvent): Boolean {
		if (!AppLockManager.from(this).isLocked.value &&
			viewModel.uiState.value.volumeButtonsEnabled &&
			(event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
		) {
			if (event.action == KeyEvent.ACTION_DOWN) {
				volumeKeyCallback?.invoke(event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
			}
			return true
		}
		return super.dispatchKeyEvent(event)
	}

	companion object {

		fun newIntent(
			context: Context,
			manga: Manga,
			chapterId: Long? = null,
			page: Int = 0,
			scroll: Int = 0,
			branch: String? = null,
			incognito: Boolean = false,
		): Intent {
			val state = chapterId?.let { ReaderState(chapterId = it, page = page, scroll = scroll) }
			return ReaderIntent.Builder(context)
				.manga(manga)
				.apply {
					if (branch != null) branch(branch)
					if (state != null) state(state)
					if (incognito) incognito()
				}
				.build()
				.intent
		}

		fun newBookmarkIntent(context: Context, bookmark: Bookmark): Intent =
			ReaderIntent.Builder(context)
				.bookmark(bookmark)
				.build()
				.intent
	}
}

@Composable
private fun ReaderRootScreen(
	uiState: ReaderUiState,
	toastManager: NemuriToastManager,
	viewModel: ReaderViewModel,
	isLandscape: Boolean,
	isOrientationLocked: Boolean,
	onToggleManualRotate: () -> Unit,
	onResetAutoRotate: () -> Unit,
	onSystemBarsVisibilityChange: (Boolean) -> Unit,
	onPreviewSheetVisibilityChange: (Boolean) -> Unit,
	onRegisterVolumeHandler: (((Boolean) -> Unit)?) -> Unit,
	onBack: () -> Unit,
) {
	val context = LocalContext.current
	val haptic = LocalHapticFeedback.current
	val view = LocalView.current
	var showHud by remember { mutableStateOf(false) }
	var showChaptersSheet by remember { mutableStateOf(false) }
	var showEnhanceSheet by remember { mutableStateOf(false) }
	var showToolsSheet by remember { mutableStateOf(false) }
	var showAiPreviewSheet by remember { mutableStateOf(false) }
	var aiPreviewPage by remember { mutableStateOf<ReaderPage?>(null) }
	var quickActionPage by remember { mutableStateOf<ReaderPage?>(null) }
	var zoomCommandToken by remember { mutableStateOf(0) }
	var zoomCommandDelta by remember { mutableStateOf(0) }
	var showWhereWasIDialog by rememberSaveable { mutableStateOf(false) }
	var tempHudHiddenInFullscreen by remember { mutableStateOf(false) }
	var visibleCrossoverTitle by remember { mutableStateOf<String?>(null) }
	var lastObservedTapZone by remember { mutableStateOf(uiState.tapZoneMode) }
	var previewTapZoneMode by remember { mutableStateOf<ReaderTapZoneMode?>(null) }

	LaunchedEffect(uiState.tapZoneMode) {
		if (uiState.tapZoneMode != lastObservedTapZone) {
			lastObservedTapZone = uiState.tapZoneMode
			previewTapZoneMode = uiState.tapZoneMode
			kotlinx.coroutines.delay(1_500L)
			previewTapZoneMode = null
		}
	}

	BackHandler(enabled = uiState.isOcrLensActive || uiState.isFullPageTranslateVisible) {
		viewModel.closeOcrLens()
	}

	LaunchedEffect(showHud) {
		if (showHud) tempHudHiddenInFullscreen = false
	}

	LaunchedEffect(uiState.chapterCrossoverToken) {
		val label = uiState.chapterCrossoverTitle
		if (uiState.chapterCrossoverToken > 0 && !label.isNullOrBlank()) {
			if (uiState.isHapticsEnabled) {
				NemuriHaptics.heavyClick(context, uiState.hapticStrength)
			}
			visibleCrossoverTitle = label
			kotlinx.coroutines.delay(1_800L)
			visibleCrossoverTitle = null
		}
	}

	LaunchedEffect(showHud, showChaptersSheet, showEnhanceSheet, showToolsSheet, showAiPreviewSheet, quickActionPage) {
		onSystemBarsVisibilityChange(
			showHud || showChaptersSheet || showEnhanceSheet || showToolsSheet || showAiPreviewSheet || quickActionPage != null,
		)
	}

	LaunchedEffect(showAiPreviewSheet) {
		onPreviewSheetVisibilityChange(showAiPreviewSheet)
	}

	val cfLauncher = rememberLauncherForActivityResult(CloudFlareActivity.Contract()) { solved ->
		if (solved) {
			viewModel.retry()
			viewModel.triggerFailedPageRetryOnResume()
		}
	}
	val browserLauncher = rememberLauncherForActivityResult(NemuriBrowserActivity.Contract()) { solved ->
		if (solved) {
			viewModel.retry()
			viewModel.triggerFailedPageRetryOnResume()
		}
	}

	val glowPrimary = uiState.coverGradientColors?.first?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
	val glowSecondary = uiState.coverGradientColors?.second?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer
	val rootBackdropModifier = if (uiState.isAmbientGlowEnabled && !uiState.isAmoledNightMode && !uiState.isTextMode) {
		Modifier.background(
			Brush.radialGradient(
				colors = listOf(
					glowPrimary.copy(alpha = 0.30f),
					glowSecondary.copy(alpha = 0.16f),
					Color.Black,
				),
			),
		)
	} else {
		Modifier.background(Color.Black)
	}

	BoxWithConstraints(
		modifier = Modifier
			.fillMaxSize()
			.then(rootBackdropModifier),
	) {
		val screenWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
		val screenHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
		var isDraggingScrubber by remember { mutableStateOf(false) }
		var isTrackScrubbing by remember { mutableStateOf(false) }
		var previewSnapEdge by remember { mutableStateOf<ReaderScrubberEdge?>(null) }

		when {
			uiState.isLoading -> {
				Box(
					modifier = Modifier
						.fillMaxSize()
						.pointerInput(Unit) {
							detectTapGestures(onTap = { showHud = !showHud })
						},
					contentAlignment = Alignment.Center,
				) {
					NemuriLoadingState(message = "Opening reader…")
				}
			}

			uiState.pendingCloudFlare != null -> {
				val cf = uiState.pendingCloudFlare
				Box(
					modifier = Modifier
						.fillMaxSize()
						.pointerInput(Unit) {
							detectTapGestures(onTap = { showHud = !showHud })
						},
				) {
					ReaderChallengeScreen(
						title = "Cloudflare check required",
						message = uiState.errorMessage ?: "Verify in WebView to load this chapter.",
						actionLabel = "Solve in WebView",
						onAction = { cfLauncher.launch(cf) },
						onRetry = viewModel::retry,
						onFindAlternative = uiState.manga?.id?.takeIf { it != 0L }?.let { id ->
							{ openMigrateFromReader(context, id) }
						},
						onBack = onBack,
					)
				}
			}

			uiState.pendingInteractive != null -> {
				val interactive = uiState.pendingInteractive
				Box(
					modifier = Modifier
						.fillMaxSize()
						.pointerInput(Unit) {
							detectTapGestures(onTap = { showHud = !showHud })
						},
				) {
					ReaderChallengeScreen(
						title = "Sign-in required",
						message = uiState.errorMessage ?: "Complete login or action in WebView, then retry.",
						actionLabel = "Solve in WebView",
						onAction = { browserLauncher.launch(interactive) },
						onRetry = viewModel::retry,
						onFindAlternative = uiState.manga?.id?.takeIf { it != 0L }?.let { id ->
							{ openMigrateFromReader(context, id) }
						},
						onBack = onBack,
					)
				}
			}

			uiState.errorMessage != null && !uiState.isChapterLoading &&
				((!uiState.isTextMode && uiState.pages.isEmpty()) || (uiState.isTextMode && uiState.novelBlocks.isEmpty())) -> {
				val challengeUrl = uiState.pendingChallengeUrl
				if (!challengeUrl.isNullOrBlank()) {
					Box(
						modifier = Modifier
							.fillMaxSize()
							.pointerInput(Unit) {
								detectTapGestures(onTap = { showHud = !showHud })
							},
					) {
						ReaderChallengeScreen(
							title = "HTTP 403 / Verification required",
							message = uiState.errorMessage,
							actionLabel = "Solve in WebView",
							onAction = {
								runCatching {
									context.startActivity(
										AppRouter.browserIntent(
											context,
											challengeUrl,
											uiState.manga?.source ?: UnknownMangaSource,
											uiState.title,
										),
									)
								}
							},
							onRetry = viewModel::retry,
							onFindAlternative = uiState.manga?.id?.takeIf { it != 0L }?.let { id ->
								{ openMigrateFromReader(context, id) }
							},
							onBack = onBack,
						)
					}
				} else {
					Box(
						modifier = Modifier
							.fillMaxSize()
							.pointerInput(Unit) {
								detectTapGestures(onTap = { showHud = !showHud })
							}
							.statusBarsPadding(),
					) {
						if (!showHud) {
							IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
								Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NemuriTheme.colors.textPrimary)
							}
						}
						NemuriErrorState(
							message = uiState.errorMessage,
							onRetry = viewModel::retry,
						)
					}
				}
			}

			uiState.isTextMode -> {
				NovelReaderViewport(
					uiState = uiState,
					viewModel = viewModel,
					onRegisterVolumeHandler = onRegisterVolumeHandler,
					onToggleHud = { showHud = !showHud },
					onDismissHud = { if (showHud) showHud = false },
				)
			}

			else -> {
				val latestUiState by rememberUpdatedState(uiState)
				val latestOnLaunchCf by rememberUpdatedState(cfLauncher)
				val latestOnLaunchInteractive by rememberUpdatedState(browserLauncher)
				val onToggleHudStable = remember { { showHud = !showHud } }
				val onDismissHudStable = remember { { if (showHud) showHud = false } }
				val onLongPressPageStable = remember(context) {
					{ page: ReaderPage ->
						if (latestUiState.isHapticsEnabled) {
							NemuriHaptics.heavyClick(context, latestUiState.hapticStrength)
						}
						quickActionPage = page
					}
				}
				val onLaunchCloudFlareStable = remember {
					{ ex: org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException ->
						latestOnLaunchCf.launch(ex)
					}
				}
				val onLaunchInteractiveStable = remember {
					{ ex: org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException ->
						latestOnLaunchInteractive.launch(ex)
					}
				}
				MangaReaderViewport(
					uiState = uiState,
					viewModel = viewModel,
					showHud = showHud,
					isScrubberDragging = isDraggingScrubber || isTrackScrubbing,
					zoomCommandToken = zoomCommandToken,
					zoomCommandDelta = zoomCommandDelta,
					onRegisterVolumeHandler = onRegisterVolumeHandler,
					onToggleHud = onToggleHudStable,
					onDismissHud = onDismissHudStable,
					onLongPressPage = onLongPressPageStable,
					onLaunchCloudFlare = onLaunchCloudFlareStable,
					onLaunchInteractive = onLaunchInteractiveStable,
				)
			}
		}

		// Subtle non-blocking top loading indicator rendered above HUD bars whenever chapter is loading
		if (uiState.isLoading || uiState.isChapterLoading) {
			LinearProgressIndicator(
				color = NemuriTheme.colors.cyan,
				trackColor = Color.Transparent,
				modifier = Modifier
					.fillMaxWidth()
					.height(2.dp)
					.align(Alignment.TopCenter)
					.zIndex(4f),
			)
		}

		// Touch-first OCR Translation & SFX Lens Overlay
		if (!uiState.isTextMode && (uiState.isOcrLensActive || uiState.isFullPageTranslateVisible)) {
			val activePage = uiState.pages.getOrNull(uiState.currentPageIndex)
			ReaderOcrLensOverlay(
				pageKey = activePage?.id ?: uiState.currentPageIndex,
				pageId = activePage?.id,
				isSpotLensActive = uiState.isOcrLensActive,
				isFullPageVisible = uiState.isFullPageTranslateVisible,
				isTranslatingSpot = uiState.isTranslatingSpot,
				isTranslatingFullPage = uiState.isTranslatingFullPage,
				spotTranslation = uiState.spotOcrTranslation,
				fullPageResult = uiState.fullPageOcrResult,
				onSpotRectSelected = { normRect ->
					activePage?.let { viewModel.translateSpotRegion(it, normRect) }
				},
				onToggleFullPageTranslate = {
					activePage?.let { viewModel.toggleFullPageTranslate(it) }
				},
				onClearSpot = viewModel::clearSpotTranslation,
				onCopied = viewModel::showToastMessage,
				onCloseLens = viewModel::closeOcrLens,
			)
		}

		// Edge-Snap Highlight Overlay while long-press dragging the 4-side scrubber
		if (isDraggingScrubber && previewSnapEdge != null) {
			ReaderScrubberEdgeSnapOverlay(targetEdge = previewSnapEdge!!)
		}

		// Isolated clock/battery listener so minute/battery ticks never recompose MangaReaderViewport or SsivPageView
		ReaderClockAndStatusOverlay(
			uiState = uiState,
			showHud = showHud,
			tempHudHiddenInFullscreen = tempHudHiddenInFullscreen,
			onToggleStatusHudPinned = viewModel::toggleStatusHudPinned,
			onShowHud = { showHud = true },
			onTempHideHud = { tempHudHiddenInFullscreen = true },
			modifier = Modifier.align(Alignment.TopCenter),
		)

		// Top Chapter / Source Bar (always obeys showHud immediately, even while loading!)
		AnimatedVisibility(
			visible = showHud,
			enter = fadeIn() + slideInVertically { -it },
			exit = fadeOut() + slideOutVertically { -it },
			modifier = Modifier.align(Alignment.TopCenter),
		) {
			Surface(
				color = NemuriTheme.colors.background.copy(alpha = 0.90f),
				modifier = Modifier.fillMaxWidth(),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.statusBarsPadding()
						.padding(horizontal = 6.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					IconButton(onClick = onBack) {
						Icon(
							imageVector = Icons.AutoMirrored.Filled.ArrowBack,
							contentDescription = "Back",
							tint = NemuriTheme.colors.textPrimary,
						)
					}
					Column(
						modifier = Modifier
							.weight(1f)
							.padding(horizontal = 4.dp),
						verticalArrangement = Arrangement.spacedBy(2.dp),
					) {
						Text(
							text = uiState.title,
							style = MaterialTheme.typography.titleMedium,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.textPrimary,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							val sourceAndChapter = remember(uiState.sourceTitle, uiState.chapterTitle) {
								when {
									uiState.sourceTitle.isNotBlank() && uiState.chapterTitle.isNotBlank() ->
										"${uiState.sourceTitle} • ${uiState.chapterTitle}"
									uiState.chapterTitle.isNotBlank() -> uiState.chapterTitle
									else -> uiState.sourceTitle
								}
							}
							Text(
								text = sourceAndChapter,
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textSecondary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f, fill = false),
							)
							if (uiState.isIncognito) {
								Surface(
									onClick = {
										NemuriHaptics.click(context)
										viewModel.disableGlobalIncognito()
									},
									color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
									shape = NemuriTheme.pillShape(),
									border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
								) {
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(4.dp),
										modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
									) {
										Icon(
											imageVector = Icons.Rounded.VisibilityOff,
											contentDescription = null,
											tint = MaterialTheme.colorScheme.primary,
											modifier = Modifier.size(12.dp),
										)
										Text(
											text = "Incognito Active • Turn Off",
											style = MaterialTheme.typography.labelSmall,
											fontWeight = FontWeight.Bold,
											color = MaterialTheme.colorScheme.onSecondaryContainer,
										)
									}
								}
							}
						}
					}
					if (uiState.isRecapCardEnabled || uiState.isCharacterCodexEnabled) {
						IconButton(
							onClick = {
								showWhereWasIDialog = true
								viewModel.openWhereWasIDialog()
							},
						) {
							Icon(
								imageVector = Icons.Rounded.AutoStories,
								contentDescription = "Where Was I? & Character Codex",
								tint = NemuriTheme.colors.textSecondary,
							)
						}
					}
					if (!uiState.isTextMode && uiState.isOcrLensEnabled) {
						IconButton(
							onClick = {
								showHud = false
								viewModel.setOcrLensActive(!uiState.isOcrLensActive)
							},
						) {
							Icon(
								imageVector = Icons.Default.Translate,
								contentDescription = "OCR & SFX Lens",
								tint = if (uiState.isOcrLensActive || uiState.isFullPageTranslateVisible) {
									NemuriTheme.colors.cyan
								} else {
									NemuriTheme.colors.textSecondary
								},
							)
						}
					}
					IconButton(
						onClick = {
							if (uiState.isHapticsEnabled) {
								NemuriHaptics.click(context, uiState.hapticStrength)
							}
							viewModel.toggleBookmark()
						},
					) {
						Icon(
							imageVector = if (uiState.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
							contentDescription = "Bookmark",
							tint = if (uiState.isBookmarked) NemuriTheme.colors.amber else NemuriTheme.colors.textSecondary,
						)
					}
					val manga = uiState.manga
					if (manga != null && manga.publicUrl.startsWith("http")) {
						IconButton(
							onClick = {
								runCatching {
									context.startActivity(
										AppRouter.browserIntent(context, manga.publicUrl, manga.source, manga.title),
									)
								}
							},
						) {
							Icon(
								imageVector = Icons.Rounded.Public,
								contentDescription = "Open in WebView",
								tint = NemuriTheme.colors.textSecondary,
							)
						}
					}
				}
			}
		}

		// 4-Side Movable Capsule Scrubber (Right | Left | Bottom | Top)
		val scrubberVisible = showHud && !uiState.isLoading && !showChaptersSheet && !showEnhanceSheet && !showToolsSheet
		val scrubberItemCount = if (uiState.isTextMode) {
			uiState.novelBlocks.size.coerceAtLeast(1)
		} else {
			(if (uiState.chapterLogicalCount > 0) uiState.chapterLogicalCount else uiState.pages.size).coerceAtLeast(1)
		}
		val scrubberCurrentIdx = if (uiState.isTextMode) {
			uiState.novelCurrentBlockIndex.coerceIn(0, scrubberItemCount - 1)
		} else {
			(uiState.currentPageIndex - uiState.chapterStartGlobalIndex).coerceIn(0, scrubberItemCount - 1)
		}
		val currentDisplayNum = if (uiState.isTextMode) {
			(scrubberCurrentIdx + 1).coerceAtMost(scrubberItemCount)
		} else {
			uiState.chapterStartPageNumber.coerceAtLeast(1)
		}
		val totalDisplayNum = if (uiState.isTextMode) {
			scrubberItemCount
		} else {
			uiState.chapterTotalPages.coerceAtLeast(1)
		}
		val isScrubberRtl = !uiState.isTextMode && uiState.readerMode == ReaderMode.REVERSED

		val scrubberAlignment = when (uiState.scrubberEdge) {
			ReaderScrubberEdge.RIGHT -> Alignment.CenterEnd
			ReaderScrubberEdge.LEFT -> Alignment.CenterStart
			ReaderScrubberEdge.BOTTOM -> Alignment.BottomCenter
			ReaderScrubberEdge.TOP -> Alignment.TopCenter
		}
		val scrubberEdgeModifier = when (uiState.scrubberEdge) {
			ReaderScrubberEdge.RIGHT -> Modifier
				.align(scrubberAlignment)
				.padding(end = 12.dp, top = 76.dp, bottom = 84.dp)
			ReaderScrubberEdge.LEFT -> Modifier
				.align(scrubberAlignment)
				.padding(start = 12.dp, top = 76.dp, bottom = 84.dp)
			ReaderScrubberEdge.BOTTOM -> Modifier
				.align(scrubberAlignment)
				.navigationBarsPadding()
				.padding(start = 16.dp, end = 16.dp, bottom = 76.dp)
			ReaderScrubberEdge.TOP -> Modifier
				.align(scrubberAlignment)
				.statusBarsPadding()
				.padding(start = 16.dp, end = 16.dp, top = 64.dp)
		}

		AnimatedVisibility(
			visible = scrubberVisible,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = scrubberEdgeModifier,
		) {
			ReaderMovableCapsuleScrubber(
				edge = uiState.scrubberEdge,
				currentIndex = scrubberCurrentIdx,
				itemCount = scrubberItemCount,
				currentDisplayNumber = currentDisplayNum,
				totalDisplayNumber = totalDisplayNum,
				isRtl = isScrubberRtl,
				isHapticsEnabled = uiState.isHapticsEnabled,
				hapticStrength = uiState.hapticStrength,
				canGoPrevChapter = uiState.hasPrevChapter,
				canGoNextChapter = uiState.hasNextChapter,
				screenWidthPx = screenWidthPx,
				screenHeightPx = screenHeightPx,
				onSelectIndex = { idx ->
					if (uiState.isTextMode) {
						viewModel.jumpToNovelBlock(idx)
					} else {
						viewModel.jumpToMangaPage(uiState.chapterStartGlobalIndex + idx)
					}
				},
				onPrevChapter = { viewModel.goToAdjacentChapter(isNext = false) },
				onNextChapter = { viewModel.goToAdjacentChapter(isNext = true) },
				onDragStateChange = { dragging, candidate ->
					isDraggingScrubber = dragging
					previewSnapEdge = candidate
				},
				onTrackScrubStateChange = { active ->
					isTrackScrubbing = active
				},
				onSnapEdge = { newEdge ->
					viewModel.setScrubberEdge(newEdge)
				},
			)
		}

		// Zero-Flash Chapter Crossover Toast Pill (respects Haptics toggle & never opens full HUD)
		val showStatusHud = uiState.isStatusHudEnabled && !uiState.isLoading &&
			(showHud || (uiState.isStatusHudPinned && !tempHudHiddenInFullscreen))
		val showTopMicroBar = uiState.isTopInfoStripEnabled && !showHud && !uiState.isLoading
		val crossoverTopPad = when {
			showTopMicroBar && showStatusHud -> 62.dp
			showTopMicroBar || showStatusHud -> 40.dp
			else -> 14.dp
		}
		AnimatedVisibility(
			visible = visibleCrossoverTitle != null && !showHud,
			enter = fadeIn() + slideInVertically { -it },
			exit = fadeOut() + slideOutVertically { -it },
			modifier = Modifier
				.align(Alignment.TopCenter)
				.statusBarsPadding()
				.padding(top = crossoverTopPad),
		) {
			Surface(
				color = NemuriTheme.colors.dock.copy(alpha = 0.92f),
				shape = NemuriTheme.pillShape(),
				border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
				shadowElevation = 10.dp,
			) {
				Text(
					text = "${visibleCrossoverTitle.orEmpty()} • Zero-Flash",
					style = MaterialTheme.typography.labelMedium,
					fontWeight = FontWeight.SemiBold,
					color = NemuriTheme.colors.cyan,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
				)
			}
		}

		// Floating Auto-Scroll Play / Pause & Adjustable Speed Pill
		AnimatedVisibility(
			visible = uiState.isAutoScrollEnabled,
			enter = fadeIn() + slideInVertically { it },
			exit = fadeOut() + slideOutVertically { it },
			modifier = Modifier
				.align(Alignment.BottomCenter)
				.navigationBarsPadding()
				.padding(
					bottom = if (showHud) {
						if (uiState.scrubberEdge == ReaderScrubberEdge.BOTTOM) 134.dp else 76.dp
					} else {
						14.dp
					},
				),
		) {
			val isContinuousScroll = uiState.isTextMode || uiState.readerMode == ReaderMode.WEBTOON
			val canSlowDown = if (isContinuousScroll) {
				uiState.autoScrollSpeed > 0.055f
			} else {
				uiState.autoScrollPageDelaySec < 10
			}
			val canSpeedUp = if (isContinuousScroll) {
				uiState.autoScrollSpeed < 0.995f
			} else {
				uiState.autoScrollPageDelaySec > 1
			}
			val autoScrollPillShape = NemuriTheme.shapes.pillOrSquare
			val autoScrollBtnShape = NemuriTheme.shapes.pillOrSquare
			Surface(
				color = NemuriTheme.colors.dock.copy(alpha = 0.95f),
				shape = autoScrollPillShape,
				border = BorderStroke(
					1.dp,
					if (uiState.isAutoScrollPaused) NemuriTheme.colors.amber.copy(alpha = 0.6f) else NemuriTheme.colors.cyan.copy(alpha = 0.6f),
				),
				shadowElevation = 12.dp,
			) {
				Row(
					modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Surface(
						color = if (uiState.isAutoScrollPaused) {
							NemuriTheme.colors.amber.copy(alpha = 0.18f)
						} else {
							NemuriTheme.colors.tealContainer
						},
						shape = autoScrollBtnShape,
						modifier = Modifier
							.size(32.dp)
							.clip(autoScrollBtnShape)
							.clickable { viewModel.setAutoScrollPaused(!uiState.isAutoScrollPaused) },
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = if (uiState.isAutoScrollPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
								contentDescription = if (uiState.isAutoScrollPaused) "Resume auto-scroll" else "Pause auto-scroll",
								tint = if (uiState.isAutoScrollPaused) NemuriTheme.colors.amber else NemuriTheme.colors.cyan,
								modifier = Modifier.size(17.dp),
							)
						}
					}
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = autoScrollBtnShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier
							.size(38.dp)
							.clip(autoScrollBtnShape)
							.clickable(enabled = canSlowDown) {
								if (isContinuousScroll) {
									viewModel.setAutoScrollSpeed(uiState.autoScrollSpeed - 0.1f)
								} else {
									viewModel.setAutoScrollPageDelaySec(uiState.autoScrollPageDelaySec + 1)
								}
							},
					) {
						Box(contentAlignment = Alignment.Center) {
							Text(
								text = "−",
								fontSize = 16.sp,
								fontWeight = FontWeight.Bold,
								color = if (canSlowDown) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textDim,
							)
						}
					}
					Text(
						text = if (isContinuousScroll) {
							val mult = (uiState.autoScrollSpeed * 2f).coerceAtLeast(0.1f)
							val speedLabel = String.format(java.util.Locale.US, "%.1fx", mult)
							if (uiState.isAutoScrollPaused) "Paused • $speedLabel" else "Auto $speedLabel"
						} else {
							val delayLabel = "${uiState.autoScrollPageDelaySec}s/p"
							if (uiState.isAutoScrollPaused) "Paused • $delayLabel" else "Auto $delayLabel"
						},
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = if (uiState.isAutoScrollPaused) NemuriTheme.colors.amber else NemuriTheme.colors.cyan,
						modifier = Modifier.padding(horizontal = 4.dp),
					)
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = autoScrollBtnShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier
							.size(38.dp)
							.clip(autoScrollBtnShape)
							.clickable(enabled = canSpeedUp) {
								if (isContinuousScroll) {
									viewModel.setAutoScrollSpeed(uiState.autoScrollSpeed + 0.1f)
								} else {
									viewModel.setAutoScrollPageDelaySec(uiState.autoScrollPageDelaySec - 1)
								}
							},
					) {
						Box(contentAlignment = Alignment.Center) {
							Text(
								text = "+",
								fontSize = 15.sp,
								fontWeight = FontWeight.Bold,
								color = if (canSpeedUp) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textDim,
							)
						}
					}
					IconButton(
						onClick = { viewModel.setAutoScrollEnabled(false) },
						modifier = Modifier.size(38.dp),
					) {
						Icon(
							imageVector = Icons.Default.Close,
							contentDescription = "Stop auto-scroll",
							tint = NemuriTheme.colors.textMuted,
							modifier = Modifier.size(15.dp),
						)
					}
				}
			}
		}

		// Floating Vertical ⊕ | ⊖ Zoom Capsule in lower-right margin (opt-in, default OFF)
		val zoomCapsuleVisible = !uiState.isTextMode &&
			!uiState.isLoading &&
			uiState.pages.isNotEmpty() &&
			uiState.isZoomButtonsEnabled &&
			!showChaptersSheet &&
			!showEnhanceSheet &&
			!showToolsSheet &&
			!showAiPreviewSheet
		val zoomBottomPadding = when {
			showHud && uiState.scrubberEdge == ReaderScrubberEdge.BOTTOM -> 142.dp
			showHud -> 88.dp
			uiState.showPageNumbers -> 48.dp
			else -> 18.dp
		}
		AnimatedVisibility(
			visible = zoomCapsuleVisible,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = Modifier
				.align(Alignment.BottomEnd)
				.navigationBarsPadding()
				.padding(end = 12.dp, bottom = zoomBottomPadding),
		) {
			val zoomCapsuleShape = NemuriTheme.pillShape()
			Surface(
				color = NemuriTheme.colors.dock.copy(alpha = 0.90f),
				shape = zoomCapsuleShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border.copy(alpha = 0.85f)),
				shadowElevation = 10.dp,
			) {
				Column(
					horizontalAlignment = Alignment.CenterHorizontally,
					modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
				) {
					IconButton(
						onClick = {
							zoomCommandDelta = 1
							zoomCommandToken += 1
						},
						modifier = Modifier.size(36.dp),
					) {
						Icon(
							imageVector = Icons.Default.ZoomIn,
							contentDescription = "Zoom in",
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(20.dp),
						)
					}
					Box(
						modifier = Modifier
							.width(22.dp)
							.height(1.dp)
							.background(NemuriTheme.colors.border),
					)
					IconButton(
						onClick = {
							zoomCommandDelta = -1
							zoomCommandToken += 1
						},
						modifier = Modifier.size(36.dp),
					) {
						Icon(
							imageVector = Icons.Default.ZoomOut,
							contentDescription = "Zoom out",
							tint = NemuriTheme.colors.textPrimary,
							modifier = Modifier.size(20.dp),
						)
					}
				}
			}
		}

		// Opposite-edge vertical brightness slide strip (when HUD & overlays are closed in vertical scrubber mode)
		var isDraggingBrightness by remember { mutableStateOf(false) }
		var brightnessPreviewValue by remember { mutableFloatStateOf(0.5f) }
		var lastBrightnessTickStep by remember { mutableIntStateOf(-1) }
		val latestBrightnessOverride by rememberUpdatedState(uiState.screenBrightnessOverride)
		val latestHapticsEnabled by rememberUpdatedState(uiState.isHapticsEnabled)
		val latestHapticStrength by rememberUpdatedState(uiState.hapticStrength)
		val showEdgeBrightnessStrip = !uiState.isLoading &&
			!showHud &&
			!showChaptersSheet &&
			!showEnhanceSheet &&
			!showToolsSheet &&
			!uiState.isOcrLensActive &&
			!uiState.isFullPageTranslateVisible &&
			uiState.scrubberEdge.isVertical

		if (showEdgeBrightnessStrip) {
			DisposableEffect(Unit) {
				onDispose {
					isDraggingBrightness = false
					lastBrightnessTickStep = -1
				}
			}
			val brightnessAlignment = if (uiState.scrubberEdge == ReaderScrubberEdge.RIGHT) {
				Alignment.CenterStart
			} else {
				Alignment.CenterEnd
			}
			Box(
				modifier = Modifier
					.align(brightnessAlignment)
					.width(20.dp)
					.height(196.dp)
					.systemGestureExclusion()
					.pointerInput(Unit) {
						detectVerticalDragGestures(
							onDragStart = {
								isDraggingBrightness = true
								val initial = latestBrightnessOverride?.takeIf { it in 0.01f..1.0f }
									?: (context as? Activity)?.window?.attributes?.screenBrightness?.takeIf { it in 0.01f..1.0f }
									?: runCatching {
										android.provider.Settings.System.getFloat(
											context.contentResolver,
											"screen_brightness_float",
										).takeIf { it in 0.01f..1.0f }
									}.getOrNull()
									?: runCatching {
										val raw = android.provider.Settings.System.getInt(
											context.contentResolver,
											android.provider.Settings.System.SCREEN_BRIGHTNESS,
											128,
										)
										val maxId = context.resources.getIdentifier(
											"config_screenBrightnessSettingMaximum",
											"integer",
											"android",
										)
										val maxVal = if (maxId != 0) context.resources.getInteger(maxId) else 255
										val denom = when {
											raw <= 255 -> 255f
											maxVal >= raw -> maxVal.toFloat()
											raw <= 1023 -> 1023f
											else -> 4095f
										}
										(raw / denom).coerceIn(0.05f, 1.0f)
									}.getOrDefault(0.5f)
								brightnessPreviewValue = initial.coerceIn(0.05f, 1.0f)
								lastBrightnessTickStep = (brightnessPreviewValue * 20f).roundToInt()
							},
							onDragEnd = {
								isDraggingBrightness = false
								lastBrightnessTickStep = -1
							},
							onDragCancel = {
								isDraggingBrightness = false
								lastBrightnessTickStep = -1
							},
							onVerticalDrag = { change, dragAmount ->
								change.consume()
								val delta = -dragAmount / size.height.toFloat().coerceAtLeast(1f)
								val next = (brightnessPreviewValue + delta).coerceIn(0.05f, 1.0f)
								brightnessPreviewValue = next
								viewModel.setScreenBrightnessOverride(next)
								val step = (next * 20f).roundToInt()
								if (step != lastBrightnessTickStep) {
									lastBrightnessTickStep = step
									if (latestHapticsEnabled) {
										NemuriHaptics.tick(context, latestHapticStrength)
									}
								}
							},
						)
					},
			)
		}

		AnimatedVisibility(
			visible = isDraggingBrightness,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = Modifier.align(Alignment.Center),
		) {
			val pct = (brightnessPreviewValue * 100f).roundToInt().coerceIn(5, 100)
			Surface(
				color = NemuriTheme.colors.dock.copy(alpha = 0.94f),
				shape = NemuriTheme.shapes.pillOrSquare,
				border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
				shadowElevation = 10.dp,
			) {
				Row(
					modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Icon(
						imageVector = Icons.Default.Brightness6,
						contentDescription = "Brightness",
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(18.dp),
					)
					Text(
						text = "$pct%",
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.textPrimary,
					)
				}
			}
		}

		// Minimal Bottom HUD Pill (Chapters | Bookmark | Enhance | Tools)
		AnimatedVisibility(
			visible = showHud,
			enter = fadeIn() + slideInVertically { it },
			exit = fadeOut() + slideOutVertically { it },
			modifier = Modifier
				.align(Alignment.BottomCenter)
				.navigationBarsPadding()
				.padding(horizontal = 16.dp, vertical = 12.dp),
		) {
			val isEnhanceActive = !uiState.isTextMode && (
				uiState.shaderConfig.isActive ||
					!uiState.colorFilter.isEmpty ||
					uiState.colorWarmth > 0.01f ||
					(uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel)
				)
			val isUpscaleOrWarmActive = !uiState.isTextMode && (
				uiState.shaderConfig.isActive ||
					(uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel) ||
					uiState.colorFilter.isBookBackground
				)
			val hudPillShape = NemuriTheme.shapes.pillOrSquare
			Surface(
				color = NemuriTheme.colors.dock.copy(alpha = 0.95f),
				shape = hudPillShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				shadowElevation = 14.dp,
			) {
				Row(
					modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = hudPillShape,
						modifier = Modifier
							.clip(hudPillShape)
							.clickable {
								if (uiState.isHapticsEnabled) {
									NemuriHaptics.click(context, uiState.hapticStrength)
								}
								showChaptersSheet = true
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(5.dp),
						) {
							Icon(
								imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
								contentDescription = "Chapters",
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(16.dp),
							)
							Text(
								text = "Ch (${uiState.chapters.size})",
								style = MaterialTheme.typography.labelMedium,
								fontWeight = FontWeight.SemiBold,
								color = NemuriTheme.colors.textPrimary,
								maxLines = 1,
							)
						}
					}

					Surface(
						color = if (uiState.isBookmarked) {
							NemuriTheme.colors.amber.copy(alpha = 0.16f)
						} else {
							NemuriTheme.colors.surfaceElevated
						},
						shape = hudPillShape,
						border = if (uiState.isBookmarked) {
							BorderStroke(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.55f))
						} else {
							null
						},
						modifier = Modifier
							.clip(hudPillShape)
							.clickable {
								if (uiState.isHapticsEnabled) {
									NemuriHaptics.click(context, uiState.hapticStrength)
								}
								viewModel.toggleBookmark()
							},
					) {
						Box(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
							contentAlignment = Alignment.Center,
						) {
							Icon(
								imageVector = if (uiState.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
								contentDescription = "Bookmark",
								tint = if (uiState.isBookmarked) NemuriTheme.colors.amber else NemuriTheme.colors.textSecondary,
								modifier = Modifier.size(16.dp),
							)
						}
					}

					if (!uiState.isTextMode) {
						Surface(
							color = if (showEnhanceSheet) {
								MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
							} else {
								NemuriTheme.colors.surfaceElevated
							},
							shape = hudPillShape,
							border = if (showEnhanceSheet) {
								BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
							} else {
								null
							},
							modifier = Modifier
								.clip(hudPillShape)
								.clickable {
									if (uiState.isHapticsEnabled) {
										NemuriHaptics.click(context, uiState.hapticStrength)
									}
									showEnhanceSheet = true
								},
						) {
							Row(
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(5.dp),
							) {
								Icon(
									imageVector = Icons.Default.AutoAwesome,
									contentDescription = "Enhance",
									tint = if (showEnhanceSheet || isEnhanceActive) {
										MaterialTheme.colorScheme.primary
									} else {
										NemuriTheme.colors.cyan
									},
									modifier = Modifier.size(16.dp),
								)
								Text(
									text = "Enhance",
									style = MaterialTheme.typography.labelMedium,
									fontWeight = FontWeight.SemiBold,
									color = if (showEnhanceSheet) {
										MaterialTheme.colorScheme.primary
									} else {
										NemuriTheme.colors.textPrimary
									},
									maxLines = 1,
								)
								if (isEnhanceActive) {
									Box(
										modifier = Modifier
											.size(6.dp)
											.background(MaterialTheme.colorScheme.primary, NemuriTheme.shapes.pillOrSquare),
									)
								}
							}
						}
					}

					Surface(
						color = if (showToolsSheet) {
							MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
						} else {
							NemuriTheme.colors.surfaceElevated
						},
						shape = hudPillShape,
						border = if (showToolsSheet) {
							BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
						} else {
							null
						},
						modifier = Modifier
							.clip(hudPillShape)
							.clickable {
								if (uiState.isHapticsEnabled) {
									NemuriHaptics.click(context, uiState.hapticStrength)
								}
								showToolsSheet = true
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(5.dp),
						) {
							Icon(
								imageVector = Icons.Default.Tune,
								contentDescription = if (uiState.isTextMode) "Style" else "Tools",
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(16.dp),
							)
							Text(
								text = if (uiState.isTextMode) "Style" else "Tools",
								style = MaterialTheme.typography.labelMedium,
								fontWeight = FontWeight.SemiBold,
								color = NemuriTheme.colors.textPrimary,
								maxLines = 1,
							)
						}
					}
				}
			}
		}

		if (!showHud && !uiState.isLoading && !uiState.isTextMode && uiState.showPageNumbers && uiState.chapterTotalPages > 0) {
			Surface(
				color = Color.Black.copy(alpha = 0.56f),
				shape = NemuriTheme.pillShape(),
				modifier = Modifier
					.align(Alignment.BottomEnd)
					.navigationBarsPadding()
					.padding(end = 14.dp, bottom = 12.dp),
			) {
				val label = if (uiState.chapterEndPageNumber > uiState.chapterStartPageNumber) {
					"${uiState.chapterStartPageNumber}–${uiState.chapterEndPageNumber} / ${uiState.chapterTotalPages}"
				} else {
					"${uiState.chapterStartPageNumber} / ${uiState.chapterTotalPages}"
				}
				Text(
					text = label,
					style = MaterialTheme.typography.labelSmall,
					color = Color.White.copy(alpha = 0.9f),
					modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
				)
			}
		}

		if (previewTapZoneMode != null && !uiState.isTextMode) {
			TapZoneFlashOverlay(
				mode = previewTapZoneMode!!,
				isRtl = uiState.readerMode == ReaderMode.REVERSED,
				isWebtoon = uiState.readerMode == ReaderMode.WEBTOON,
				modifier = Modifier.fillMaxSize(),
			)
		}

		val autoScrollClearance = if (uiState.isAutoScrollEnabled) 64.dp else 0.dp
		NemuriCapsuleToastHost(
			toastManager = toastManager,
			bottomPadding = (if (showHud) {
				if (uiState.scrubberEdge == ReaderScrubberEdge.BOTTOM) 140.dp else 84.dp
			} else {
				24.dp
			}) + autoScrollClearance,
			modifier = Modifier.align(Alignment.BottomCenter),
		)
	}

	if (showChaptersSheet) {
		ReaderNavigatorModalSheet(
			uiState = uiState,
			viewModel = viewModel,
			onDismiss = { showChaptersSheet = false },
		)
	}

	val activeQuickPage = quickActionPage
	if (activeQuickPage != null) {
		ReaderPageQuickSheet(
			page = activeQuickPage,
			uiState = uiState,
			viewModel = viewModel,
			onOpenCompareSplit = {
				quickActionPage = null
				aiPreviewPage = activeQuickPage
				showAiPreviewSheet = true
			},
			onDismiss = { quickActionPage = null },
		)
	}

	if (showAiPreviewSheet) {
		val targetPreviewPage = aiPreviewPage ?: uiState.pages.getOrNull(uiState.currentPageIndex)
		var resolvedRawUri by remember(targetPreviewPage?.id) { mutableStateOf<Uri?>(null) }
		var resolvedEnhancedUri by remember(targetPreviewPage?.id, uiState.neuralRevision) { mutableStateOf<Uri?>(null) }
		LaunchedEffect(targetPreviewPage?.id, uiState.neuralRevision, uiState.isNeuralUpscaleEnabled, uiState.hasReadyNeuralModel) {
			if (targetPreviewPage != null) {
				val raw = viewModel.loadRawPageImage(targetPreviewPage).getOrNull()?.first
				resolvedRawUri = raw
				resolvedEnhancedUri = if (uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel) {
					viewModel.loadPageImage(targetPreviewPage, false).getOrNull()?.first
				} else {
					null
				}
			} else {
				resolvedRawUri = null
				resolvedEnhancedUri = null
			}
		}
		AiUpscalePreviewSheet(
			shaderConfig = uiState.shaderConfig,
			isNeuralUpscaleEnabled = uiState.isNeuralUpscaleEnabled,
			isNeuralUpscaleSupported = uiState.isNeuralUpscaleSupported,
			neuralAccelerator = uiState.neuralAccelerator,
			activeDelegateLabel = uiState.activeNeuralDelegate,
			hasReadyNeuralModel = uiState.hasReadyNeuralModel,
			isWarmBedtimeActive = uiState.colorFilter.isBookBackground || uiState.colorWarmth > 0.05f,
			isAmoledNightMode = uiState.isAmoledNightMode,
			isAmbientGlowEnabled = uiState.isAmbientGlowEnabled,
			previewUri = resolvedRawUri,
			enhancedPreviewUri = resolvedEnhancedUri,
			previewModel = targetPreviewPage?.toMangaPage(),
			onSelectShaderPreset = viewModel::setShaderPreset,
			onSetInkLevels = viewModel::setShaderInkLevels,
			onSetDescreen = viewModel::setShaderDescreen,
			onSetShaderStrength = viewModel::setShaderStrength,
			onSetAmoledNightMode = viewModel::setAmoledNightMode,
			onSetAmbientGlowEnabled = viewModel::setAmbientGlowEnabled,
			onSetNeuralUpscaleEnabled = viewModel::setNeuralUpscaleEnabled,
			onSelectNeuralAccelerator = viewModel::setNeuralAccelerator,
			onApplyBedtimeWarmPreset = viewModel::applyBedtimeWarmPreset,
			onOpenUpscalingSettings = {
				showAiPreviewSheet = false
				aiPreviewPage = null
				showEnhanceSheet = true
			},
			onDismiss = {
				showAiPreviewSheet = false
				aiPreviewPage = null
			},
		)
	}

	if (showEnhanceSheet) {
		ReaderEnhanceSheet(
			uiState = uiState,
			viewModel = viewModel,
			onOpenAiPreview = {
				showEnhanceSheet = false
				aiPreviewPage = uiState.pages.getOrNull(uiState.currentPageIndex)
				showAiPreviewSheet = true
			},
			onDismiss = { showEnhanceSheet = false },
		)
	}

	if (showToolsSheet) {
		ReaderToolsSheet(
			uiState = uiState,
			viewModel = viewModel,
			isLandscape = isLandscape,
			isOrientationLocked = isOrientationLocked,
			onToggleManualRotate = onToggleManualRotate,
			onResetAutoRotate = onResetAutoRotate,
			onAutoScrollStarted = {
				showToolsSheet = false
				showHud = false
			},
			onOpenWhereWasI = {
				showWhereWasIDialog = true
				viewModel.openWhereWasIDialog()
			},
			onOpenOcrLens = {
				showHud = false
				viewModel.setOcrLensActive(true)
			},
			onDismiss = { showToolsSheet = false },
		)
	}

	if (showWhereWasIDialog) {
		org.nemuri.app.ui.details.WhereWasIDialog(
			mangaTitle = uiState.title,
			recap = uiState.aiRecap,
			recapDepth = uiState.recapDepth,
			engineBadgeLabel = uiState.recapEngineBadgeLabel,
			isGeneratingRecap = uiState.isGeneratingRecap,
			codexContext = uiState.codexContext,
			codexAnswer = uiState.codexAnswer,
			isCodexLoading = uiState.isLoadingCodex,
			onSelectDepthAndGenerate = viewModel::generateRecapAndSetDepth,
			onLoadCodexContext = viewModel::openCharacterCodex,
			onAskCodex = viewModel::askCharacterCodex,
			onDismiss = { showWhereWasIDialog = false },
		)
	}
}

@Composable
private fun rememberReaderClockAndBattery(
	listenForBroadcasts: Boolean,
): Pair<String, Int?> {
	val context = LocalContext.current

	fun resolveBatteryPct(intent: Intent?): Int? {
		if (intent != null) {
			val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
			val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
			if (level >= 0) {
				return ((level * 100) / scale).coerceIn(0, 100)
			}
		}
		val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
		return manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
	}

	var timeText by remember(context) {
		mutableStateOf(DateFormat.getTimeFormat(context).format(Date()))
	}
	var batteryPercent by remember(context) {
		mutableStateOf(resolveBatteryPct(null))
	}

	// Only register broadcast updates when needed (zero frame/timer activity during idle static page reading).
	DisposableEffect(context, listenForBroadcasts) {
		timeText = DateFormat.getTimeFormat(context).format(Date())
		batteryPercent = resolveBatteryPct(null)
		if (!listenForBroadcasts) {
			onDispose { }
		} else {
			val receiver = object : BroadcastReceiver() {
				override fun onReceive(ctx: Context?, intent: Intent?) {
					val action = intent?.action ?: return
					when (action) {
						Intent.ACTION_BATTERY_CHANGED -> {
							resolveBatteryPct(intent)?.let { batteryPercent = it }
						}
						Intent.ACTION_TIME_TICK,
						Intent.ACTION_TIME_CHANGED,
						Intent.ACTION_TIMEZONE_CHANGED -> {
							timeText = DateFormat.getTimeFormat(context).format(Date())
						}
					}
				}
			}
			val filter = IntentFilter().apply {
				addAction(Intent.ACTION_BATTERY_CHANGED)
				addAction(Intent.ACTION_TIME_TICK)
				addAction(Intent.ACTION_TIME_CHANGED)
				addAction(Intent.ACTION_TIMEZONE_CHANGED)
			}
			runCatching {
				ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
			}
			onDispose {
				runCatching { context.unregisterReceiver(receiver) }
			}
		}
	}

	return timeText to batteryPercent
}

@Composable
private fun ReaderClockAndStatusOverlay(
	uiState: ReaderUiState,
	showHud: Boolean,
	tempHudHiddenInFullscreen: Boolean,
	onToggleStatusHudPinned: () -> Unit,
	onShowHud: () -> Unit,
	onTempHideHud: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val showStatusHud = uiState.isStatusHudEnabled && !uiState.isLoading &&
		(showHud || (uiState.isStatusHudPinned && !tempHudHiddenInFullscreen))
	val showTopMicroBar = uiState.isTopInfoStripEnabled && !showHud && !uiState.isLoading
	val (hudClockText, hudBatteryPercent) = rememberReaderClockAndBattery(
		listenForBroadcasts = showTopMicroBar || showHud || showStatusHud,
	)

	Box(modifier = modifier.fillMaxWidth()) {
		AnimatedVisibility(
			visible = showTopMicroBar,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = Modifier.align(Alignment.TopCenter),
		) {
			TopMicroInfoBar(
				uiState = uiState,
				timeText = hudClockText,
				batteryPercent = hudBatteryPercent,
			)
		}

		AnimatedVisibility(
			visible = showStatusHud,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = Modifier
				.align(Alignment.TopCenter)
				.statusBarsPadding(),
		) {
			val hudTopOffset by animateDpAsState(
				targetValue = when {
					showHud && uiState.scrubberEdge == ReaderScrubberEdge.TOP -> 124.dp
					showHud -> 68.dp
					uiState.isTopInfoStripEnabled -> 26.dp
					else -> 6.dp
				},
				label = "minimal_status_hud_offset",
			)
			ReaderMinimalStatusHud(
				uiState = uiState,
				controlsVisible = showHud,
				clockText = hudClockText,
				batteryPct = hudBatteryPercent,
				onClick = {
					if (showHud) {
						onToggleStatusHudPinned()
					} else {
						onShowHud()
					}
				},
				onLongClick = {
					if (!showHud) {
						onTempHideHud()
					}
				},
				modifier = Modifier
					.graphicsLayer { translationY = hudTopOffset.toPx() }
					.padding(horizontal = 16.dp),
			)
		}
	}
}

@Composable
private fun TopMicroInfoBar(
	uiState: ReaderUiState,
	timeText: String,
	batteryPercent: Int?,
	modifier: Modifier = Modifier,
) {

	val chapterTotal = uiState.chapters.size.coerceAtLeast(1)
	val chapterIdx = remember(uiState.chapters, uiState.currentChapterId) {
		uiState.chapters.indexOfFirst { it.chapter.id == uiState.currentChapterId }
	}
	val chapterCurrent = (if (chapterIdx >= 0) chapterIdx + 1 else 1).coerceIn(1, chapterTotal)

	val pageTotal = if (uiState.isTextMode) {
		uiState.novelBlocks.size.coerceAtLeast(1)
	} else {
		(if (uiState.chapterLogicalCount > 0) uiState.chapterLogicalCount else uiState.chapterTotalPages)
			.coerceAtLeast(1)
	}
	val pageCurrent = if (uiState.isTextMode) {
		(uiState.novelCurrentBlockIndex + 1).coerceIn(1, pageTotal)
	} else {
		((uiState.currentPageIndex - uiState.chapterStartGlobalIndex) + 1).coerceIn(1, pageTotal)
	}
	val progressPercent = ((pageCurrent.toFloat() / pageTotal.toFloat()) * 100f)
		.toInt()
		.coerceIn(0, 100)

	val leftLabel = "Ch. $chapterCurrent/$chapterTotal  Pg. $pageCurrent/$pageTotal  $progressPercent%"
	val rightLabel = if (batteryPercent != null) "$batteryPercent%  $timeText" else timeText
	val stripTextStyle = remember {
		TextStyle(
			fontSize = 11.sp,
			fontWeight = FontWeight.Medium,
			color = Color.White.copy(alpha = 0.90f),
			shadow = Shadow(color = Color.Black.copy(alpha = 0.85f), blurRadius = 3f),
		)
	}

	Row(
		modifier = modifier
			.fillMaxWidth()
			.background(Color.Black.copy(alpha = 0.45f))
			.statusBarsPadding()
			.padding(horizontal = 10.dp, vertical = 2.dp),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(
			text = leftLabel,
			style = stripTextStyle,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f, fill = false),
		)
		Spacer(modifier = Modifier.width(8.dp))
		Text(
			text = rightLabel,
			style = stripTextStyle,
			maxLines = 1,
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderMinimalStatusHud(
	uiState: ReaderUiState,
	controlsVisible: Boolean,
	clockText: String,
	batteryPct: Int?,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
	modifier: Modifier = Modifier,
) {

	val pageLabel = remember(
		uiState.isTextMode,
		uiState.novelCurrentBlockIndex,
		uiState.novelBlocks.size,
		uiState.currentPageIndex,
		uiState.chapterStartGlobalIndex,
		uiState.chapterTotalPages,
		uiState.pages.size,
	) {
		if (uiState.isTextMode) {
			val total = uiState.novelBlocks.size.coerceAtLeast(1)
			val cur = (uiState.novelCurrentBlockIndex + 1).coerceIn(1, total)
			"$cur/$total"
		} else if (uiState.chapterTotalPages > 0) {
			val localPage = (uiState.currentPageIndex - uiState.chapterStartGlobalIndex + 1)
				.coerceIn(1, uiState.chapterTotalPages)
			"Page $localPage / ${uiState.chapterTotalPages}"
		} else if (uiState.pages.isNotEmpty()) {
			"Page ${uiState.currentPageIndex + 1} / ${uiState.pages.size}"
		} else {
			""
		}
	}

	val engineBadge = remember(
		uiState.isTextMode,
		uiState.isNeuralUpscaleEnabled,
		uiState.hasReadyNeuralModel,
		uiState.shaderConfig,
		uiState.colorWarmth,
		uiState.colorFilter.isBookBackground,
	) {
		when {
			uiState.isTextMode -> null
			uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel -> "NPU 2x"
			uiState.shaderConfig.isActive -> uiState.shaderConfig.preset.label
			uiState.colorWarmth > 0.05f || uiState.colorFilter.isBookBackground -> "Warm"
			else -> null
		}
	}

	val pillShape = NemuriTheme.shapes.pillOrSquare
	val parts = buildList {
		if (clockText.isNotEmpty()) add(clockText)
		if (batteryPct != null) add("$batteryPct%")
		if (pageLabel.isNotEmpty()) add(pageLabel)
	}
	Surface(
		color = NemuriTheme.colors.dock.copy(alpha = 0.78f),
		shape = pillShape,
		border = BorderStroke(
			1.dp,
			if (uiState.isStatusHudPinned && controlsVisible) {
				MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
			} else {
				NemuriTheme.colors.border.copy(alpha = 0.7f)
			},
		),
		modifier = modifier
			.height(26.dp)
			.clip(pillShape)
			.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Text(
				text = parts.joinToString(" • "),
				style = MaterialTheme.typography.labelSmall,
				fontWeight = FontWeight.Medium,
				color = NemuriTheme.colors.textPrimary,
				maxLines = 1,
			)
			if (engineBadge != null) {
				Text(
					text = engineBadge,
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = MaterialTheme.colorScheme.primary,
					maxLines = 1,
				)
			}
			if (controlsVisible && uiState.isStatusHudPinned) {
				Icon(
					imageVector = Icons.Default.PushPin,
					contentDescription = "Pinned",
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(12.dp),
				)
			}
		}
	}
}

private enum class TapZoneAction {
	PREV,
	NEXT,
	TOGGLE_HUD,
}

@Composable
private fun TapZoneFlashOverlay(
	mode: ReaderTapZoneMode,
	isRtl: Boolean,
	isWebtoon: Boolean,
	modifier: Modifier = Modifier,
) {
	val flip = isRtl && !isWebtoon
	val leftLabel = if (flip) "NEXT" else "PREV"
	val rightLabel = if (flip) "PREV" else "NEXT"
	val prevColor = NemuriTheme.colors.cyan
	val nextColor = MaterialTheme.colorScheme.primary
	val menuColor = NemuriTheme.colors.surfaceElevated
	val leftColor = if (flip) nextColor else prevColor
	val rightColor = if (flip) prevColor else nextColor

	Box(modifier = modifier) {
		androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
			val w = size.width
			val h = size.height
			when (mode) {
				ReaderTapZoneMode.DEFAULT -> {
					drawRect(leftColor.copy(alpha = 0.24f), Offset.Zero, androidx.compose.ui.geometry.Size(w * 0.33f, h))
					drawRect(menuColor.copy(alpha = 0.26f), Offset(w * 0.33f, 0f), androidx.compose.ui.geometry.Size(w * 0.34f, h))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(w * 0.67f, 0f), androidx.compose.ui.geometry.Size(w * 0.33f, h))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.33f, 0f), Offset(w * 0.33f, h), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.67f, 0f), Offset(w * 0.67f, h), 2f)
				}
				ReaderTapZoneMode.L_SHAPED -> {
					drawRect(leftColor.copy(alpha = 0.24f), Offset.Zero, androidx.compose.ui.geometry.Size(w, h * 0.25f))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(0f, h * 0.75f), androidx.compose.ui.geometry.Size(w, h * 0.25f))
					drawRect(leftColor.copy(alpha = 0.20f), Offset(0f, h * 0.25f), androidx.compose.ui.geometry.Size(w * 0.33f, h * 0.50f))
					drawRect(menuColor.copy(alpha = 0.26f), Offset(w * 0.33f, h * 0.25f), androidx.compose.ui.geometry.Size(w * 0.34f, h * 0.50f))
					drawRect(rightColor.copy(alpha = 0.20f), Offset(w * 0.67f, h * 0.25f), androidx.compose.ui.geometry.Size(w * 0.33f, h * 0.50f))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.33f, h * 0.25f), Offset(w * 0.33f, h * 0.75f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.67f, h * 0.25f), Offset(w * 0.67f, h * 0.75f), 2f)
				}
				ReaderTapZoneMode.KINDLE -> {
					drawRect(menuColor.copy(alpha = 0.28f), Offset.Zero, androidx.compose.ui.geometry.Size(w, h * 0.18f))
					drawRect(leftColor.copy(alpha = 0.24f), Offset(0f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.24f, h * 0.82f))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(w * 0.24f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.82f))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, h * 0.18f), Offset(w, h * 0.18f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.24f, h * 0.18f), Offset(w * 0.24f, h), 2f)
				}
				ReaderTapZoneMode.EDGE_ONLY -> {
					drawRect(leftColor.copy(alpha = 0.24f), Offset.Zero, androidx.compose.ui.geometry.Size(w * 0.16f, h))
					drawRect(menuColor.copy(alpha = 0.24f), Offset(w * 0.16f, 0f), androidx.compose.ui.geometry.Size(w * 0.68f, h))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(w * 0.84f, 0f), androidx.compose.ui.geometry.Size(w * 0.16f, h))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.16f, 0f), Offset(w * 0.16f, h), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.84f, 0f), Offset(w * 0.84f, h), 2f)
				}
			}
		}

		Surface(
			color = NemuriTheme.colors.dock.copy(alpha = 0.90f),
			shape = NemuriTheme.pillShape(),
			border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.65f)),
			modifier = Modifier
				.align(Alignment.Center)
				.padding(horizontal = 20.dp),
		) {
			Text(
				text = "${mode.label.uppercase()} • $leftLabel  |  MENU  |  $rightLabel",
				style = MaterialTheme.typography.labelLarge,
				fontWeight = FontWeight.Bold,
				color = NemuriTheme.colors.textPrimary,
				modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
			)
		}
	}
}

private fun resolveTapZoneAction(
	normX: Float,
	normY: Float,
	mode: ReaderTapZoneMode,
	isRtl: Boolean,
	isWebtoon: Boolean,
): TapZoneAction {
	val horizontalAction = when (mode) {
		ReaderTapZoneMode.DEFAULT -> when {
			normX < 0.33f -> -1
			normX > 0.67f -> 1
			else -> 0
		}

		ReaderTapZoneMode.L_SHAPED -> when {
			normY < 0.25f -> -1
			normY > 0.75f -> 1
			normX < 0.33f -> -1
			normX > 0.67f -> 1
			else -> 0
		}

		ReaderTapZoneMode.KINDLE -> when {
			normY < 0.18f -> 0
			normX < 0.24f -> -1
			else -> 1
		}

		ReaderTapZoneMode.EDGE_ONLY -> when {
			normX < 0.16f -> -1
			normX > 0.84f -> 1
			else -> 0
		}
	}
	if (horizontalAction == 0) return TapZoneAction.TOGGLE_HUD
	val flip = isRtl && !isWebtoon
	val effective = if (flip) -horizontalAction else horizontalAction
	return if (effective < 0) TapZoneAction.PREV else TapZoneAction.NEXT
}

@Composable
private fun MangaReaderViewport(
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
private fun SsivPageView(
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
						text = errorText!!,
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

@Composable
private fun NovelReaderViewport(
	uiState: ReaderUiState,
	viewModel: ReaderViewModel,
	onRegisterVolumeHandler: (((Boolean) -> Unit)?) -> Unit,
	onToggleHud: () -> Unit,
	onDismissHud: () -> Unit = {},
) {
	val context = LocalContext.current
	val density = LocalDensity.current
	val listState = rememberLazyListState()
	val coroutineScope = rememberCoroutineScope()
	val latestOnDismissHud by rememberUpdatedState(onDismissHud)

	LaunchedEffect(uiState.isAutoScrollEnabled, uiState.isAutoScrollPaused, uiState.autoScrollSpeed) {
		if (!uiState.isAutoScrollEnabled || uiState.isAutoScrollPaused) return@LaunchedEffect
		var prevNanos = withFrameNanos { it }
		while (true) {
			val nowNanos = withFrameNanos { it }
			val dtSec = ((nowNanos - prevNanos).coerceIn(0L, 64_000_000L)) / 1_000_000_000f
			prevNanos = nowNanos
			if (!listState.isScrollInProgress && listState.canScrollForward) {
				val pxPerSec = with(density) { (42f + uiState.autoScrollSpeed * 280f).dp.toPx() }
				listState.dispatchRawDelta(pxPerSec * dtSec)
			}
		}
	}

	val (bgColor, textColor, accentColor) = if (uiState.isAmoledNightMode) {
		Triple(Color(0xFF000000), Color(0xFFE0E4EC), NemuriTheme.colors.cyan)
	} else {
		when (uiState.epubTheme) {
			"white" -> Triple(Color(0xFFFAF8F4), Color(0xFF1D1F24), Color(0xFF00778F))
			"gray" -> Triple(Color(0xFFECE5D8), Color(0xFF2B2620), Color(0xFF006D82))
			"black" -> Triple(Color(0xFF000000), Color(0xFFE0E4EC), NemuriTheme.colors.cyan)
			else -> Triple(NemuriTheme.colors.background, NemuriTheme.colors.textPrimary, NemuriTheme.colors.cyan)
		}
	}

	val fontFamily = when (uiState.epubFontFamily) {
		"sans-serif" -> FontFamily.SansSerif
		"monospace" -> FontFamily.Monospace
		else -> FontFamily.Serif
	}
	val fontSizeSp = (17f * (uiState.epubFontSize / 100f)).sp
	val lineHeightSp = (17f * (uiState.epubFontSize / 100f) * (uiState.epubLineHeight / 100f)).sp

	LaunchedEffect(uiState.novelScrollToken) {
		if (uiState.novelBlocks.isNotEmpty()) {
			val target = uiState.novelInitialBlockIndex.coerceIn(0, uiState.novelBlocks.lastIndex)
			// Index 0 in LazyColumn is the chapter header item; blocks begin at index 1.
			listState.scrollToItem(target + 1)
		}
	}

	LaunchedEffect(listState) {
		listState.interactionSource.interactions
			.filterIsInstance<DragInteraction.Start>()
			.collect {
				latestOnDismissHud()
			}
	}

	LaunchedEffect(listState, uiState.novelBlocks) {
		snapshotFlow { (listState.firstVisibleItemIndex - 1).coerceAtLeast(0) }
			.distinctUntilChanged()
			.collect { idx ->
				if (uiState.novelBlocks.isNotEmpty()) {
					viewModel.onNovelScrollChanged(idx.coerceIn(0, uiState.novelBlocks.lastIndex))
				}
			}
	}

	LaunchedEffect(listState, uiState.novelBlocks) {
		onRegisterVolumeHandler { forward ->
			latestOnDismissHud()
			val viewportPx = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }?.toFloat() ?: 900f
			val deltaPx = viewportPx * 0.82f * if (forward) 1f else -1f
			coroutineScope.launch { listState.animateScrollBy(deltaPx) }
		}
	}

	val currentTapZoneMode by rememberUpdatedState(uiState.tapZoneMode)
	val latestBlocksSize by rememberUpdatedState(uiState.novelBlocks.size)
	val latestOnToggleHud by rememberUpdatedState(onToggleHud)
	val latestIsChapterLoading by rememberUpdatedState(uiState.isChapterLoading)

	if (uiState.novelBlocks.isEmpty()) {
		Box(
			modifier = Modifier
				.fillMaxSize()
				.background(bgColor)
				.pointerInput(Unit) {
					detectTapGestures(onTap = { latestOnToggleHud() })
				},
			contentAlignment = Alignment.Center,
		) {
			if (uiState.isChapterLoading) {
				NemuriLoadingState(message = "Loading chapter…")
			}
		}
		return
	}

	SelectionContainer {
		LazyColumn(
			state = listState,
			contentPadding = PaddingValues(
				start = uiState.epubHorizontalPadding.dp,
				end = uiState.epubHorizontalPadding.dp,
				top = 72.dp,
				bottom = 96.dp,
			),
			verticalArrangement = Arrangement.spacedBy(14.dp),
			modifier = Modifier
				.fillMaxSize()
				.background(bgColor)
				.pointerInput(Unit) {
					detectTapGestures(
						onTap = { offset ->
							if (latestIsChapterLoading) {
								latestOnToggleHud()
								return@detectTapGestures
							}
							val nx = if (size.width > 0) offset.x / size.width.toFloat() else 0.5f
							val ny = if (size.height > 0) offset.y / size.height.toFloat() else 0.5f
							when (resolveTapZoneAction(nx, ny, currentTapZoneMode, isRtl = false, isWebtoon = true)) {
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
						},
					)
				}
				.statusBarsPadding(),
		) {
			item(key = "novel_chapter_header", contentType = "novel_header") {
				Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Icon(
							imageVector = Icons.AutoMirrored.Filled.MenuBook,
							contentDescription = null,
							tint = accentColor,
							modifier = Modifier.size(16.dp),
						)
						Text(
							text = uiState.title,
							style = MaterialTheme.typography.labelMedium,
							color = accentColor,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
					Text(
						text = uiState.chapterTitle,
						style = MaterialTheme.typography.headlineSmall.copy(fontFamily = fontFamily),
						color = textColor,
						fontWeight = FontWeight.Bold,
					)
					HorizontalDivider(color = textColor.copy(alpha = 0.14f), modifier = Modifier.padding(top = 6.dp))
				}
			}

			items(
				uiState.novelBlocks,
				key = { it.id },
				contentType = { it::class.simpleName },
			) { block ->
				when (block) {
					is NovelBlock.Heading -> {
						Text(
							text = block.text,
							fontFamily = fontFamily,
							fontSize = ((20 - (block.level - 1) * 1.5f).coerceAtLeast(15f) * (uiState.epubFontSize / 100f)).sp,
							lineHeight = (lineHeightSp.value * 1.1f).sp,
							fontWeight = FontWeight.Bold,
							color = textColor,
							modifier = Modifier.padding(top = 6.dp),
						)
					}

					is NovelBlock.Paragraph -> {
						Text(
							text = block.text,
							fontFamily = fontFamily,
							fontSize = fontSizeSp,
							lineHeight = lineHeightSp,
							color = textColor,
						)
					}

					is NovelBlock.Divider -> {
						HorizontalDivider(
							color = textColor.copy(alpha = 0.2f),
							modifier = Modifier.padding(vertical = 8.dp),
						)
					}

					is NovelBlock.Image -> {
						AsyncImage(
							model = ImageRequest.Builder(context)
								.data(block.url)
								.build(),
							contentDescription = null,
							contentScale = ContentScale.FillWidth,
							modifier = Modifier
								.fillMaxWidth()
								.clip(NemuriTheme.shape(8.dp)),
						)
					}
				}
			}

			item(key = "novel_footer_nav", contentType = "novel_footer") {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(top = 20.dp),
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					val navBtnShape = NemuriTheme.shapes.tileShape
					if (uiState.hasPrevChapter) {
						Surface(
							color = textColor.copy(alpha = 0.08f),
							shape = navBtnShape,
							modifier = Modifier
								.weight(1f)
								.clip(navBtnShape)
								.clickable { viewModel.goToAdjacentChapter(isNext = false) },
						) {
							Text(
								text = "Previous Chapter",
								style = MaterialTheme.typography.labelLarge,
								color = textColor,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 12.dp),
							)
						}
					}
					if (uiState.hasNextChapter) {
						Surface(
							color = accentColor,
							shape = navBtnShape,
							modifier = Modifier
								.weight(1f)
								.clip(navBtnShape)
								.clickable { viewModel.goToAdjacentChapter(isNext = true) },
						) {
							Text(
								text = "Next Chapter",
								style = MaterialTheme.typography.labelLarge,
								color = if (uiState.epubTheme == "white" || uiState.epubTheme == "gray") Color.White else NemuriTheme.colors.onCyan,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 12.dp),
							)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun ChapterTransitionFooter(
	hasNext: Boolean,
	onNext: () -> Unit,
) {
	if (!hasNext) return
	Box(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 20.dp, vertical = 28.dp),
		contentAlignment = Alignment.Center,
	) {
		Button(
			onClick = onNext,
			colors = ButtonDefaults.buttonColors(
				containerColor = NemuriTheme.colors.cyan,
				contentColor = NemuriTheme.colors.onCyan,
			),
			shape = NemuriTheme.shapes.tileShape,
			modifier = Modifier.fillMaxWidth(),
		) {
			Text("Continue to Next Chapter")
		}
	}
}

private enum class ReaderNavigatorTab {
	CHAPTERS,
	PAGES,
	BOOKMARKS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderNavigatorModalSheet(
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
							Slider(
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
private fun ReaderPageQuickSheet(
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

private fun classifyPageLoadDiagnostic(err: Throwable?, message: String?): String {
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

private fun resolveSnapEdge(normX: Float, normY: Float): ReaderScrubberEdge = when {
	normY < 0.22f -> ReaderScrubberEdge.TOP
	normY > 0.78f -> ReaderScrubberEdge.BOTTOM
	normX < 0.5f -> ReaderScrubberEdge.LEFT
	else -> ReaderScrubberEdge.RIGHT
}

@Composable
private fun ReaderScrubberEdgeSnapOverlay(targetEdge: ReaderScrubberEdge) {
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

private fun Modifier.scrubberTrackGestures(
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
private fun ReaderMovableCapsuleScrubber(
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
private fun ReaderChallengeScreen(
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

private fun openMigrateFromReader(context: Context, mangaId: Long) {
	if (mangaId == 0L) return
	val intent = Intent(context, MainActivity::class.java)
		.putExtra(EXTRA_OPEN_MIGRATE_MANGA_ID, mangaId)
		.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
	context.startActivity(intent)
	(context as? android.app.Activity)?.finish()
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
