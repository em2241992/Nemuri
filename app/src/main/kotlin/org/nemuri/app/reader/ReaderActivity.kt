package org.nemuri.app.reader

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import org.koitharu.kotatsu.bookmarks.domain.Bookmark
import org.koitharu.kotatsu.core.db.DatabaseMaintenanceManager
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.nav.ReaderIntent
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.reader.ui.ReaderState
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import org.nemuri.app.browser.CloudFlareActivity
import org.nemuri.app.browser.NemuriBrowserActivity
import org.nemuri.app.core.cache.CacheQuotaTrimmer
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.reader.sheets.ReaderEnhanceSheet
import org.nemuri.app.reader.sheets.ReaderToolsSheet
import org.nemuri.app.ui.components.AiUpscalePreviewSheet
import org.nemuri.app.ui.components.DatabaseMaintenanceLockOverlay
import org.nemuri.app.ui.components.NemuriCapsuleToastHost
import org.nemuri.app.ui.components.NemuriErrorState
import org.nemuri.app.ui.components.NemuriLoadingState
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

	@Inject
	lateinit var databaseMaintenanceManager: DatabaseMaintenanceManager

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
				val dbMaintenanceRunState by databaseMaintenanceManager.runState.collectAsStateWithLifecycle()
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

				LaunchedEffect(uiState.keepScreenOn, dbMaintenanceRunState.isRunning) {
					if (uiState.keepScreenOn || dbMaintenanceRunState.isRunning) {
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
					LaunchedEffect(readerWantsSystemBars, isAppLocked, dbMaintenanceRunState.isRunning) {
						applySystemBarsVisibility(readerWantsSystemBars || isAppLocked || dbMaintenanceRunState.isRunning)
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
					DatabaseMaintenanceLockOverlay(
						runState = dbMaintenanceRunState,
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
		org.nemuri.app.security.AppLockManager.from(this).onActivityResumed()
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
			!databaseMaintenanceManager.runState.value.isRunning &&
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
		if (isDraggingScrubber) {
			previewSnapEdge?.let { edge ->
				ReaderScrubberEdgeSnapOverlay(targetEdge = edge)
			}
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

		if (!uiState.isTextMode) {
			previewTapZoneMode?.let { mode ->
				TapZoneFlashOverlay(
					mode = mode,
					isRtl = uiState.readerMode == ReaderMode.REVERSED,
					isWebtoon = uiState.readerMode == ReaderMode.WEBTOON,
					modifier = Modifier.fillMaxSize(),
				)
			}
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
