package org.nemuri.app

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import java.io.File
import org.koitharu.kotatsu.core.github.AppVersion
import org.koitharu.kotatsu.core.nav.ReaderIntent
import org.koitharu.kotatsu.reader.ui.ReaderState
import org.nemuri.app.core.cache.CacheQuotaTrimmer
import org.nemuri.app.core.cache.MangaSeedCache
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.AppDestination
import org.nemuri.app.navigation.AppTab
import org.nemuri.app.navigation.ExternalIntentOutcome
import org.nemuri.app.navigation.ExternalIntentRouter
import org.nemuri.app.navigation.LocalTabReselectEvents
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.navigation.NemuriLauncherShortcuts
import org.nemuri.app.navigation.NemuriNavController
import org.nemuri.app.navigation.NemuriShellUiState
import org.nemuri.app.navigation.NemuriShellViewModel
import org.nemuri.app.navigation.PendingBackupRestore
import org.nemuri.app.navigation.SettingsSection
import org.nemuri.app.reader.ReaderActivity
import org.nemuri.app.security.AppLockManager
import org.nemuri.app.security.AppLockShieldOverlay
import org.nemuri.app.security.ObserveWindowSecurity
import org.nemuri.app.ui.bookmarks.BookmarksScreen
import org.nemuri.app.ui.components.CoverVaultEntryPoint
import org.nemuri.app.ui.components.DatabaseMaintenanceLockOverlay
import org.nemuri.app.ui.components.LocalCoverVaultManager
import org.nemuri.app.ui.components.LocalLayoutStudioPrefs
import org.nemuri.app.ui.components.NemuriCapsuleToastHost
import org.nemuri.app.ui.components.NemuriClassicBottomBar
import org.nemuri.app.ui.components.NemuriFloatingDockBar
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.NemuriNavigationRail
import org.nemuri.app.ui.components.NemuriUpdatePromptDialog
import org.nemuri.app.ui.components.rememberObservedLayoutStudioPrefs
import org.nemuri.app.ui.components.rememberRootTabBottomPadding
import org.nemuri.app.ui.details.MangaDetailsScreen
import org.nemuri.app.ui.downloads.DownloadsScreen
import org.nemuri.app.ui.enhance.AiSettingsScreen
import org.nemuri.app.ui.enhance.BrokenSourcesScreen
import org.nemuri.app.ui.enhance.DuplicateScannerScreen
import org.nemuri.app.ui.enhance.EnhanceHubScreen
import org.nemuri.app.ui.enhance.EnhanceHubTab
import org.nemuri.app.ui.enhance.MigrateMangaScreen
import org.nemuri.app.ui.enhance.ReadingStatsScreen
import org.nemuri.app.ui.explore.ExploreScreen
import org.nemuri.app.ui.explore.GlobalSearchScreen
import org.nemuri.app.ui.explore.SourceBrowseScreen
import org.nemuri.app.ui.extensions.ExtensionsCatalogScreen
import org.nemuri.app.ui.feed.FeedScreen
import org.nemuri.app.ui.history.HistoryScreen
import org.nemuri.app.ui.library.LibraryScreen
import org.nemuri.app.ui.local.LocalStorageScreen
import org.nemuri.app.ui.onboarding.OnboardingScreen
import org.nemuri.app.ui.settings.SettingsRouterScreen
import org.nemuri.app.ui.theme.LocalNavAnimatedVisibilityScope
import org.nemuri.app.ui.theme.LocalReducedMotion
import org.nemuri.app.ui.theme.LocalSharedTransitionScope
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.YorhaVisorHudBackground
import org.nemuri.app.ui.theme.nemuriEffectsSpring
import org.nemuri.app.ui.theme.nemuriSpatialSpring

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

	private var latestIntent by mutableStateOf<Intent?>(null)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		if (savedInstanceState == null) {
			latestIntent = intent
		}
		setContent {
			val shellViewModel: NemuriShellViewModel = viewModel()
			val shellState by shellViewModel.uiState.collectAsStateWithLifecycle()
			val navController = shellViewModel.navController
			val appLockManager = remember { AppLockManager.from(this@MainActivity) }
			val isAppLocked by appLockManager.isLocked.collectAsStateWithLifecycle()
			val dbMaintenanceRunState by shellViewModel.dbMaintenanceRunState.collectAsStateWithLifecycle()
			var isResolvingExternalLink by remember { mutableStateOf(false) }

			DisposableEffect(dbMaintenanceRunState.isRunning) {
				if (dbMaintenanceRunState.isRunning) {
					window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
				}
				onDispose {
					if (dbMaintenanceRunState.isRunning) {
						window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
					}
				}
			}

			LaunchedEffect(Unit) {
				withFrameNanos { }
				(applicationContext as? NemuriApp)?.ensureExtensionsInitialized()
			}

			DisposableEffect(shellViewModel) {
				var skippedInitialStart = false
				val observer = LifecycleEventObserver { _, event ->
					if (event == Lifecycle.Event.ON_START) {
						if (skippedInitialStart) {
							shellViewModel.checkAppUpdateIfDue()
						} else {
							skippedInitialStart = true
						}
					}
				}
				lifecycle.addObserver(observer)
				onDispose {
					lifecycle.removeObserver(observer)
				}
			}

			LaunchedEffect(latestIntent, dbMaintenanceRunState.isRunning) {
				if (dbMaintenanceRunState.isRunning) return@LaunchedEffect
				val incoming = latestIntent ?: return@LaunchedEffect
				latestIntent = null
				if (incoming.action == NemuriLauncherShortcuts.ACTION_OPEN_SHORTCUT) {
					val shortcutMangaId = incoming.getLongExtra(NemuriLauncherShortcuts.EXTRA_MANGA_ID, 0L)
					val shortcutSourceName = incoming.getStringExtra(NemuriLauncherShortcuts.EXTRA_SOURCE_NAME).orEmpty()
					val resolvedManga = shellViewModel.resolveShortcutManga(shortcutMangaId)
					if (resolvedManga != null) {
						MangaTransferCache.put(resolvedManga)
						MangaSeedCache.put(resolvedManga)
						startActivity(
							ReaderActivity.newIntent(
								context = this@MainActivity,
								manga = resolvedManga,
							),
						)
					} else if (shortcutMangaId != 0L && shortcutSourceName.isNotBlank()) {
						navController.navigate(
							AppDestination.MangaDetails(shortcutMangaId, shortcutSourceName),
						)
					}
				} else if (ExternalIntentRouter.isExternalFileOrWebDeepLink(incoming)) {
					isResolvingExternalLink = true
					try {
						(applicationContext as? NemuriApp)?.ensureExtensionsInitialized()
						when (val outcome = ExternalIntentRouter.resolveExternalViewIntent(this@MainActivity, incoming)) {
							is ExternalIntentOutcome.OpenBackupRestore -> {
								PendingBackupRestore.post(outcome.request)
								navController.navigate(AppDestination.Settings(SettingsSection.BACKUP_RESTORE))
							}
							is ExternalIntentOutcome.OpenReader -> {
								MangaTransferCache.put(outcome.manga)
								startActivity(
									ReaderActivity.newIntent(
										context = this@MainActivity,
										manga = outcome.manga,
										chapterId = outcome.chapterId,
									),
								)
							}
							is ExternalIntentOutcome.OpenDetails -> {
								MangaTransferCache.put(outcome.manga)
								navController.navigate(
									AppDestination.MangaDetails(outcome.manga.id, outcome.manga.source.name),
								)
							}
							is ExternalIntentOutcome.FallbackSearch -> {
								shellViewModel.showToast("Searching installed sources for \"${outcome.query}\"…")
								navController.navigate(AppDestination.GlobalSearch(outcome.query))
							}
							is ExternalIntentOutcome.Error -> {
								shellViewModel.showToast(outcome.message)
							}
							ExternalIntentOutcome.NotHandled -> {
								navController.consumeIntent(incoming)
							}
						}
					} finally {
						isResolvingExternalLink = false
					}
				} else {
					navController.consumeIntent(incoming)
				}
			}

			NemuriTheme(
				themeMode = shellState.themeMode,
				amoled = shellState.isAmoled,
				colorScheme = shellState.colorScheme,
			) {
				ObserveWindowSecurity(isAppLocked = isAppLocked)
				Box(modifier = Modifier.fillMaxSize()) {
					NemuriAppRoot(
						navController = navController,
						shellState = shellState,
						shellViewModel = shellViewModel,
						isAppLocked = isAppLocked,
						isDbMaintenanceRunning = dbMaintenanceRunState.isRunning,
					)
					if (isResolvingExternalLink && !isAppLocked && !dbMaintenanceRunState.isRunning) {
						Box(
							modifier = Modifier
								.fillMaxSize()
								.background(NemuriTheme.colors.background.copy(alpha = 0.72f)),
							contentAlignment = Alignment.Center,
						) {
							NemuriLoadingState(message = "Opening in Nemuri…")
						}
					}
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

	override fun onResume() {
		super.onResume()
		org.nemuri.app.security.AppLockManager.from(this).onActivityResumed()
	}

	override fun onStop() {
		super.onStop()
		CacheQuotaTrimmer.trimIfNeededAsync(applicationContext)
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		latestIntent = intent
	}
}

private class DestinationViewModelStoreOwner(
	override val viewModelStore: androidx.lifecycle.ViewModelStore,
	private val parent: androidx.lifecycle.ViewModelStoreOwner,
) : androidx.lifecycle.ViewModelStoreOwner, androidx.lifecycle.HasDefaultViewModelProviderFactory {
	override val defaultViewModelProviderFactory: androidx.lifecycle.ViewModelProvider.Factory
		get() = (parent as androidx.lifecycle.HasDefaultViewModelProviderFactory).defaultViewModelProviderFactory
	override val defaultViewModelCreationExtras: androidx.lifecycle.viewmodel.CreationExtras
		get() = (parent as androidx.lifecycle.HasDefaultViewModelProviderFactory).defaultViewModelCreationExtras
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun NemuriAppRoot(
	navController: NemuriNavController,
	shellState: NemuriShellUiState,
	shellViewModel: NemuriShellViewModel,
	isAppLocked: Boolean,
	isDbMaintenanceRunning: Boolean,
) {
	val context = LocalContext.current
	val isWideLayout = LocalConfiguration.current.screenWidthDp >= 700
	val updatePromptVersion by shellViewModel.updatePromptVersion.collectAsStateWithLifecycle()
	val isDownloadingAppUpdate by shellViewModel.isDownloadingAppUpdate.collectAsStateWithLifecycle()
	val appUpdateDownloadProgress by shellViewModel.appUpdateDownloadProgress.collectAsStateWithLifecycle()
	val appUpdateDownloadedBytes by shellViewModel.appUpdateDownloadedBytes.collectAsStateWithLifecycle()
	val pendingAppInstall by shellViewModel.pendingAppInstall.collectAsStateWithLifecycle()
	var awaitingUnknownSourcesApk by remember { mutableStateOf<Pair<AppVersion, File>?>(null) }
	var canInstallUnknownApps by remember {
		mutableStateOf(
			Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
				runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true),
		)
	}
	LaunchedEffect(updatePromptVersion?.id) {
		canInstallUnknownApps = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
			runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
	}

	@Suppress("DEPRECATION")
	fun launchAppUpdateInstaller(apkFile: File) {
		val mimeApk = "application/vnd.android.package-archive"
		val apkUri = runCatching {
			FileProvider.getUriForFile(context, "${context.packageName}.files", apkFile)
		}.getOrElse { err ->
			shellViewModel.showToast(err.localizedMessage ?: "Unable to prepare update APK")
			return
		}
		val intent = Intent(Intent.ACTION_INSTALL_PACKAGE)
			.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
			.setDataAndType(apkUri, mimeApk)
			.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
		val installerTargets = context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
		installerTargets.firstOrNull { info ->
			val pkg = info.activityInfo?.packageName ?: return@firstOrNull false
			pkg.contains("packageinstaller", ignoreCase = true) ||
				pkg.contains("package.installer", ignoreCase = true)
		}?.activityInfo?.packageName?.let(intent::setPackage)
		for (info in installerTargets) {
			val targetPkg = info.activityInfo?.packageName ?: continue
			runCatching { context.grantUriPermission(targetPkg, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
		}
		runCatching {
			context.startActivity(intent)
		}.onFailure {
			val fallback = Intent(Intent.ACTION_VIEW)
				.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
				.setDataAndType(apkUri, mimeApk)
			val fallbackTargets = context.packageManager.queryIntentActivities(fallback, PackageManager.MATCH_DEFAULT_ONLY)
			for (info in fallbackTargets) {
				val targetPkg = info.activityInfo?.packageName ?: continue
				runCatching { context.grantUriPermission(targetPkg, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
			}
			runCatching {
				context.startActivity(fallback)
			}.onFailure { fallbackErr ->
				shellViewModel.showToast(fallbackErr.localizedMessage ?: "Unable to open Android package installer")
			}
		}
	}

	val unknownSourcesLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.StartActivityForResult(),
	) {
		val pending = awaitingUnknownSourcesApk ?: return@rememberLauncherForActivityResult
		awaitingUnknownSourcesApk = null
		val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
			runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
		canInstallUnknownApps = granted
		if (granted) {
			launchAppUpdateInstaller(pending.second)
		} else {
			shellViewModel.showToast("Allow 'Install unknown apps' for Nemuri to finish updating")
		}
	}

	LaunchedEffect(pendingAppInstall) {
		val pending = pendingAppInstall ?: return@LaunchedEffect
		shellViewModel.consumePendingAppInstall()
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
			awaitingUnknownSourcesApk = pending
			shellViewModel.showToast("Allow 'Install unknown apps' for Nemuri to install the update")
			val permIntent = Intent(
				Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
				"package:${context.packageName}".toUri(),
			)
			runCatching { unknownSourcesLauncher.launch(permIntent) }.onFailure {
				awaitingUnknownSourcesApk = null
				shellViewModel.showToast("Unable to open unknown app sources settings")
			}
		} else {
			launchAppUpdateInstaller(pending.second)
		}
	}
	val rawDestination = navController.currentDestination
	val effectiveDestination = if (!shellState.isOnboardingCompleted) {
		AppDestination.Onboarding
	} else {
		rawDestination
	}
	val isOnboardingActive = effectiveDestination is AppDestination.Onboarding
	val showRootNavChrome = !isOnboardingActive && navController.showBottomDock

	val layoutPrefs = rememberObservedLayoutStudioPrefs()
	val baseDensity = LocalDensity.current
	val scaleFactor = (layoutPrefs.uiScalePercent / 100f).coerceIn(0.75f, 1.25f)
	val scaledDensity = remember(baseDensity, scaleFactor) {
		Density(
			density = baseDensity.density * scaleFactor,
			fontScale = baseDensity.fontScale,
		)
	}
	val reduceMotion = LocalReducedMotion.current
	val saveableStateHolder = rememberSaveableStateHolder()
	var backGestureProgress by remember { mutableFloatStateOf(0f) }
	val animatedBackProgress by animateFloatAsState(
		targetValue = if (reduceMotion) 0f else backGestureProgress,
		animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
		label = "backGestureProgress",
	)
	var backGestureSign by remember { mutableFloatStateOf(1f) }
	var pendingEnhanceTab by rememberSaveable { mutableStateOf<EnhanceHubTab?>(null) }
	val tabReselectFlow = remember { MutableSharedFlow<AppTab>(extraBufferCapacity = 4) }
	val handleSelectTab: (AppTab) -> Unit = remember(navController, context, tabReselectFlow) {
		{ clickedTab ->
			if (navController.currentDestination is AppDestination.TabRoot &&
				navController.currentTab == clickedTab
			) {
				NemuriHaptics.tick(context)
				tabReselectFlow.tryEmit(clickedTab)
			} else {
				NemuriHaptics.tick(context)
				navController.selectTab(clickedTab)
			}
		}
	}

	PredictiveBackHandler(
		enabled = !isDbMaintenanceRunning &&
			!isOnboardingActive &&
			(navController.backStack.size > 1 || navController.currentTab != AppTab.LIBRARY),
	) { progressFlow ->
		try {
			progressFlow.collect { backEvent ->
				if (!reduceMotion) {
					backGestureSign = if (backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
					backGestureProgress = backEvent.progress.coerceIn(0f, 1f)
				}
			}
			backGestureProgress = 0f
			navController.popBackStack()
		} catch (_: CancellationException) {
			backGestureProgress = 0f
		}
	}

	val handleContinueReading: (org.koitharu.kotatsu.parsers.model.Manga?) -> Unit = remember(context, shellViewModel) {
		{ manga ->
			if (manga != null) {
				MangaTransferCache.put(manga)
				context.startActivity(ReaderActivity.newIntent(context, manga))
			} else {
				shellViewModel.showToast("No reading history yet")
			}
		}
	}

	val openDetails: (org.koitharu.kotatsu.parsers.model.Manga, String?) -> Unit = remember(navController) {
		{ manga, sharedKey ->
			MangaTransferCache.put(manga)
			navController.navigate(
				AppDestination.MangaDetails(manga.id, manga.source.name, sharedKey),
			)
		}
	}
	val openSettings: () -> Unit = remember(navController) {
		{ navController.navigate(AppDestination.Settings()) }
	}
	val openExplore: () -> Unit = remember(navController) {
		{ navController.selectTab(AppTab.EXPLORE) }
	}
	val openLocalFiles: () -> Unit = remember(navController) {
		{ navController.navigate(AppDestination.LocalStorage) }
	}
	val openBrokenSources: () -> Unit = remember(navController) {
		{ navController.navigate(AppDestination.BrokenSourcesWizard()) }
	}
	val openSourceBrowse: (String) -> Unit = remember(navController) {
		{ sourceName -> navController.navigate(AppDestination.SourceBrowse(sourceName)) }
	}
	val openGlobalSearch: (String) -> Unit = remember(navController) {
		{ query ->
			val trimmed = query.trim()
			if (trimmed.isNotEmpty()) {
				navController.navigate(AppDestination.GlobalSearch(trimmed))
			}
		}
	}
	val openChapter: (org.koitharu.kotatsu.parsers.model.Manga, Long) -> Unit = remember(context) {
		{ manga, chapterId ->
			MangaTransferCache.put(manga)
			context.startActivity(
				ReaderActivity.newIntent(context, manga = manga, chapterId = chapterId),
			)
		}
	}
	val resumeReading: (org.koitharu.kotatsu.parsers.model.Manga, org.koitharu.kotatsu.core.model.MangaHistory) -> Unit = remember(context) {
		{ manga, history ->
			MangaTransferCache.put(manga)
			context.startActivity(
				ReaderActivity.newIntent(
					context = context,
					manga = manga,
					chapterId = history.chapterId,
					page = history.page,
					scroll = history.scroll,
				),
			)
		}
	}

	val coverVault = remember(context) {
		runCatching {
			EntryPointAccessors.fromApplication(
				context.applicationContext,
				CoverVaultEntryPoint::class.java,
			).coverVaultManager()
		}.getOrNull()
	}

	SharedTransitionLayout {
		CompositionLocalProvider(
			LocalSharedTransitionScope provides this,
			LocalLayoutStudioPrefs provides layoutPrefs,
			LocalDensity provides scaledDensity,
			LocalTabReselectEvents provides tabReselectFlow,
			LocalCoverVaultManager provides coverVault,
		) {
			val dockToastBottom = if (!isWideLayout && showRootNavChrome) {
				rememberRootTabBottomPadding(hasBottomDock = true, extraBottom = 4.dp)
			} else {
				20.dp
			}

			YorhaVisorHudBackground(
				modifier = Modifier
					.fillMaxSize()
					.background(NemuriTheme.colors.background),
			) {
				Row(modifier = Modifier.fillMaxSize()) {
					if (isWideLayout && showRootNavChrome) {
						NemuriNavigationRail(
							currentTab = navController.currentTab,
							unreadFeedCount = shellState.unreadFeedCount,
							hasExtensionUpdates = shellState.hasExtensionUpdates,
							isIncognito = shellState.isIncognito,
							recentReads = shellState.recentReads,
							onSelectTab = handleSelectTab,
							onContinueReading = handleContinueReading,
							onToggleIncognito = shellViewModel::toggleIncognito,
							modifier = Modifier.fillMaxHeight(),
						)
					}

					Box(
						modifier = Modifier
							.weight(1f)
							.fillMaxHeight()
							.graphicsLayer {
								val progress = animatedBackProgress
								if (progress > 0f) {
									val s = 1f - progress * 0.06f
									scaleX = s
									scaleY = s
									translationX = progress * backGestureSign * 42.dp.toPx()
									alpha = 1f - progress * 0.12f
								}
							},
					) {
						val backStackSnapshot = navController.backStack.toList()
						val seenNonRootStateKeys = remember { mutableSetOf<String>() }
						LaunchedEffect(backStackSnapshot) {
							kotlinx.coroutines.delay(250L)
							val activeStateKeys = HashSet<String>()
							val activeStoreKeys = HashSet<String>()
							for (dest in backStackSnapshot) {
								if (dest is AppDestination.TabRoot) continue
								val sKey = "dest-${dest.hashCode()}"
								activeStateKeys += sKey
								activeStoreKeys += when (dest) {
									is AppDestination.Settings -> "dest-settings-flow"
									else -> sKey
								}
							}
							shellViewModel.pruneDestinationStores(activeStoreKeys)
							val staleStateKeys = seenNonRootStateKeys - activeStateKeys
							staleStateKeys.forEach { staleKey ->
								saveableStateHolder.removeState(staleKey)
							}
							seenNonRootStateKeys.removeAll(staleStateKeys)
							seenNonRootStateKeys.addAll(activeStateKeys)
						}
						AnimatedContent(
							targetState = effectiveDestination,
							transitionSpec = {
								val contentTransform = when {
									reduceMotion -> {
										fadeIn(tween(0)) togetherWith fadeOut(tween(0))
									}

									initialState is AppDestination.TabRoot && targetState is AppDestination.TabRoot -> {
										fadeIn(tween(75, easing = FastOutSlowInEasing)) togetherWith
											ExitTransition.None
									}

									navController.lastTransitionWasPop ||
										(initialState !is AppDestination.TabRoot && targetState is AppDestination.TabRoot) -> {
										fadeIn(tween(120, easing = FastOutSlowInEasing)) togetherWith
											(slideOutHorizontally(tween(140, easing = FastOutSlowInEasing)) { it / 8 } +
												fadeOut(tween(110, easing = FastOutSlowInEasing)))
									}

									else -> {
										(slideInHorizontally(tween(140, easing = FastOutSlowInEasing)) { it / 8 } +
											fadeIn(tween(120, easing = FastOutSlowInEasing))) togetherWith
											fadeOut(tween(110, easing = FastOutSlowInEasing))
									}
								}
								contentTransform using null
							},
							label = "nemuriNavTransition",
						) { targetDest ->
							val stateKey = remember(targetDest) {
								if (targetDest is AppDestination.TabRoot) {
									"tab-${targetDest.tab.name}"
								} else {
									"dest-${targetDest.hashCode()}"
								}
							}
							val storeKey = remember(targetDest) {
								when (targetDest) {
									is AppDestination.Settings -> "dest-settings-flow"
									else -> stateKey
								}
							}
							val parentOwner = androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current
							val destOwner = remember(storeKey, parentOwner, targetDest is AppDestination.TabRoot) {
								if (targetDest !is AppDestination.TabRoot && parentOwner != null) {
									DestinationViewModelStoreOwner(
										shellViewModel.getOrCreateDestinationStore(storeKey),
										parentOwner,
									)
								} else {
									null
								}
							}
							if (targetDest !is AppDestination.TabRoot) {
								DisposableEffect(stateKey, storeKey) {
									onDispose {
										if (targetDest !in navController.backStack) {
											saveableStateHolder.removeState(stateKey)
											seenNonRootStateKeys.remove(stateKey)
											if (storeKey == "dest-settings-flow") {
												if (navController.backStack.none { it is AppDestination.Settings }) {
													shellViewModel.clearDestinationStore(storeKey)
												}
											} else {
												shellViewModel.clearDestinationStore(storeKey)
											}
										}
									}
								}
							}
							val renderDestination: @Composable () -> Unit = {
								saveableStateHolder.SaveableStateProvider(stateKey) {
									when (targetDest) {
										is AppDestination.Onboarding -> OnboardingScreen(
											canDismiss = navController.backStack.size > 1,
											onDismiss = {
												shellViewModel.completeOnboarding()
												if (navController.currentDestination is AppDestination.Onboarding) {
													navController.popBackStack()
												}
											},
											onOpenLibrary = {
												shellViewModel.completeOnboarding()
												navController.selectTab(AppTab.LIBRARY)
											},
											onBrowseExtensions = {
												shellViewModel.completeOnboarding()
												navController.selectTab(AppTab.EXPLORE)
												navController.navigate(AppDestination.ExtensionsCatalog())
											},
										)

										is AppDestination.TabRoot -> when (targetDest.tab) {
											AppTab.LIBRARY -> LibraryScreen(
												onOpenDetails = openDetails,
												onOpenGlobalSearch = openGlobalSearch,
												onOpenMigrate = { mangaId ->
													navController.navigate(AppDestination.MigrateManga(mangaId))
												},
												onOpenBatchMigrate = { ids ->
													navController.navigate(AppDestination.BrokenSourcesWizard(ids))
												},
												onOpenExplore = openExplore,
												onOpenSettings = openSettings,
											)

											AppTab.FEED -> FeedScreen(
												onOpenDetails = openDetails,
												onOpenChapter = openChapter,
												onResumeReading = resumeReading,
												onOpenSourceBrowse = openSourceBrowse,
												onOpenExplore = openExplore,
												onOpenLocalFiles = openLocalFiles,
												onOpenBrokenSources = openBrokenSources,
												onOpenSettings = openSettings,
											)

											AppTab.HISTORY -> HistoryScreen(
												onOpenDetails = openDetails,
												onResumeReading = resumeReading,
												onOpenSettings = openSettings,
											)

											AppTab.EXPLORE -> ExploreScreen(
												onOpenExtensions = { navController.navigate(AppDestination.ExtensionsCatalog()) },
												onOpenLocalFiles = { navController.navigate(AppDestination.LocalStorage) },
												onOpenBookmarks = { navController.navigate(AppDestination.Bookmarks) },
												onOpenDownloads = { navController.navigate(AppDestination.Downloads) },
												onOpenSourceBrowse = openSourceBrowse,
												onOpenGlobalSearch = openGlobalSearch,
												onOpenDetails = openDetails,
												onOpenSettings = openSettings,
											)

											AppTab.ENHANCE -> EnhanceHubScreen(
												onOpenBrokenSources = { navController.navigate(AppDestination.BrokenSourcesWizard()) },
												onOpenDuplicates = { navController.navigate(AppDestination.DuplicateScanner) },
												onOpenStats = { navController.navigate(AppDestination.ReadingStats) },
												onOpenReadingSettings = {
													navController.navigate(AppDestination.Settings(SettingsSection.READING))
												},
												onOpenBackupSettings = {
													navController.navigate(AppDestination.Settings(SettingsSection.BACKUP_RESTORE))
												},
												onOpenSettings = openSettings,
												pendingTab = pendingEnhanceTab,
												onPendingTabConsumed = { pendingEnhanceTab = null },
											)
										}

										is AppDestination.ExtensionsCatalog -> ExtensionsCatalogScreen(
											initialRepoUrl = targetDest.initialRepoUrl,
											onBack = { navController.popBackStack() },
										)

										is AppDestination.SourceBrowse -> SourceBrowseScreen(
											sourceName = targetDest.sourceName,
											initialQuery = targetDest.initialQuery,
											onBack = { navController.popBackStack() },
											onOpenDetails = { manga ->
												MangaTransferCache.put(manga)
												navController.navigate(
													AppDestination.MangaDetails(manga.id, manga.source.name, "browse-${manga.id}"),
												)
											},
											onFindAlternative = { query ->
												navController.navigate(AppDestination.GlobalSearch(query))
											},
										)

										is AppDestination.GlobalSearch -> GlobalSearchScreen(
											initialQuery = targetDest.initialQuery,
											onBack = { navController.popBackStack() },
											onOpenDetails = { manga ->
												MangaTransferCache.put(manga)
												navController.navigate(
													AppDestination.MangaDetails(manga.id, manga.source.name, "search-${manga.id}"),
												)
											},
											onOpenSourceBrowse = { sourceName, query ->
												navController.navigate(AppDestination.SourceBrowse(sourceName, query))
											},
										)

										is AppDestination.LocalStorage -> LocalStorageScreen(
											onBack = { navController.popBackStack() },
											onOpenDetails = { manga ->
												MangaTransferCache.put(manga)
												navController.navigate(
													AppDestination.MangaDetails(manga.id, manga.source.name, "local-${manga.id}"),
												)
											},
										)

										is AppDestination.Bookmarks -> BookmarksScreen(
											onBack = { navController.popBackStack() },
											onOpenDetails = { manga ->
												MangaTransferCache.put(manga)
												navController.navigate(
													AppDestination.MangaDetails(manga.id, manga.source.name, "bookmark-${manga.id}"),
												)
											},
											onOpenBookmark = { bookmark ->
												MangaTransferCache.put(bookmark.manga)
												context.startActivity(ReaderActivity.newBookmarkIntent(context, bookmark))
											},
										)

										is AppDestination.Downloads -> DownloadsScreen(
											onBack = { navController.popBackStack() },
											onOpenDetails = { manga ->
												MangaTransferCache.put(manga)
												navController.navigate(
													AppDestination.MangaDetails(manga.id, manga.source.name, "dl-${manga.id}"),
												)
											},
										)

										is AppDestination.ReadingStats -> ReadingStatsScreen(
											onOpenDetails = { manga ->
												MangaTransferCache.put(manga)
												navController.navigate(
													AppDestination.MangaDetails(manga.id, manga.source.name, "stats-${manga.id}"),
												)
											},
											onBack = { navController.popBackStack() },
										)

										is AppDestination.DuplicateScanner -> DuplicateScannerScreen(
											onOpenDetails = { manga ->
												MangaTransferCache.put(manga)
												navController.navigate(
													AppDestination.MangaDetails(manga.id, manga.source.name, "dup-${manga.id}"),
												)
											},
											onBack = { navController.popBackStack() },
										)

										is AppDestination.BrokenSourcesWizard -> BrokenSourcesScreen(
											preselectedMangaIds = targetDest.preselectedMangaIds,
											onBack = { navController.popBackStack() },
										)

										is AppDestination.AiSettings -> AiSettingsScreen(
											onBack = { navController.popBackStack() },
										)

										is AppDestination.MigrateManga -> MigrateMangaScreen(
											mangaId = targetDest.mangaId,
											onMigrated = { migrated ->
												MangaTransferCache.put(migrated)
												navController.completeMigration(
													oldMangaId = targetDest.mangaId,
													migratedMangaId = migrated.id,
													migratedSourceName = migrated.source.name,
												)
											},
											onInspectCandidate = { candidate ->
												MangaTransferCache.put(candidate)
												navController.navigate(
													AppDestination.MangaDetails(
														candidate.id,
														candidate.source.name,
														"migrate-inspect-${candidate.id}",
													),
												)
											},
											onBack = { navController.popBackStack() },
										)

										is AppDestination.MangaDetails -> MangaDetailsScreen(
											mangaId = targetDest.mangaId,
											sourceName = targetDest.sourceName,
											sharedCoverKey = targetDest.sharedCoverKey,
											onBack = { navController.popBackStack() },
											onStartReader = { manga, chapterId, branch ->
												MangaTransferCache.put(manga)
												context.startActivity(
													ReaderActivity.newIntent(
														context = context,
														manga = manga,
														chapterId = chapterId,
														branch = branch,
													),
												)
											},
											onOpenDetails = { relatedManga ->
												MangaTransferCache.put(relatedManga)
												navController.navigate(
													AppDestination.MangaDetails(
														relatedManga.id,
														relatedManga.source.name,
														"related-${relatedManga.id}",
													),
												)
											},
											onOpenSourceBrowse = { sourceName, query ->
												navController.navigate(AppDestination.SourceBrowse(sourceName, query))
											},
											onOpenMigrate = { id ->
												navController.navigate(AppDestination.MigrateManga(id))
											},
											onOpenAiSettings = {
												navController.navigate(AppDestination.AiSettings)
											},
											onOpenTrackerSettings = {
												navController.navigate(AppDestination.Settings(SettingsSection.TRACKERS))
											},
											onOpenGlobalSearch = { query ->
												navController.navigate(AppDestination.GlobalSearch(query))
											},
										)

										is AppDestination.Reader -> {
											LaunchedEffect(targetDest.mangaId, targetDest.chapterId) {
												val cached = MangaTransferCache.get(targetDest.mangaId)
												val intent = ReaderIntent.Builder(context)
													.apply {
														if (cached != null) manga(cached) else mangaId(targetDest.mangaId)
														targetDest.chapterId?.let { chId ->
															state(ReaderState(chapterId = chId, page = 0, scroll = 0))
														}
													}
													.build()
													.intent
												context.startActivity(intent)
												navController.popBackStack()
											}
											NemuriLoadingState(message = "Opening reader…")
										}

										is AppDestination.Settings -> SettingsRouterScreen(
											section = targetDest.section,
											onNavigateSection = { targetSection ->
												navController.navigate(AppDestination.Settings(targetSection))
											},
											onOpenExtensionsCatalog = {
												navController.navigate(AppDestination.ExtensionsCatalog())
											},
											onOpenOnboarding = {
												if (navController.currentDestination !is AppDestination.Onboarding) {
													navController.navigate(AppDestination.Onboarding)
												}
											},
											onOpenEnhanceHub = {
												pendingEnhanceTab = EnhanceHubTab.SHADERS_AND_PAGE
												navController.selectTab(AppTab.ENHANCE)
											},
											onOpenAiSettings = {
												navController.navigate(AppDestination.AiSettings)
											},
											onBack = { navController.popBackStack() },
										)
									}
								}
							}
							if (destOwner != null) {
								CompositionLocalProvider(
									LocalNavAnimatedVisibilityScope provides this@AnimatedContent,
									androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides destOwner,
								) {
									renderDestination()
								}
							} else {
								CompositionLocalProvider(
									LocalNavAnimatedVisibilityScope provides this@AnimatedContent,
								) {
									renderDestination()
								}
							}
						}
					}
				}

				AnimatedVisibility(
					visible = shellState.isIncognito && !isOnboardingActive,
					enter = slideInVertically(nemuriSpatialSpring()) { it } + fadeIn(nemuriEffectsSpring()),
					exit = slideOutVertically(nemuriSpatialSpring()) { it } + fadeOut(nemuriEffectsSpring()),
					modifier = Modifier
						.align(if (isWideLayout) Alignment.BottomEnd else Alignment.BottomCenter)
						.padding(
							bottom = if (isWideLayout) 18.dp else dockToastBottom + 8.dp,
							end = if (isWideLayout) 20.dp else 0.dp,
						),
				) {
					Surface(
						onClick = {
							NemuriHaptics.click(context)
							shellViewModel.toggleIncognito()
						},
						shape = NemuriTheme.pillShape(),
						color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f),
						border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
						shadowElevation = 4.dp,
					) {
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(5.dp),
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
						) {
							Icon(
								imageVector = Icons.Rounded.VisibilityOff,
								contentDescription = null,
								tint = MaterialTheme.colorScheme.primary,
								modifier = Modifier.size(13.dp),
							)
							Text(
								text = "Incognito Active • Turn Off",
								style = MaterialTheme.typography.labelSmall,
								fontWeight = FontWeight.SemiBold,
								color = MaterialTheme.colorScheme.onSecondaryContainer,
							)
						}
					}
				}

				AnimatedVisibility(
					visible = !isWideLayout && showRootNavChrome,
					enter = slideInVertically(nemuriSpatialSpring()) { it / 2 } + fadeIn(nemuriEffectsSpring()),
					exit = slideOutVertically(nemuriSpatialSpring()) { it / 2 } + fadeOut(nemuriEffectsSpring()),
					modifier = Modifier.align(Alignment.BottomCenter),
				) {
					if (layoutPrefs.isClassicBottomBar) {
						NemuriClassicBottomBar(
							currentTab = navController.currentTab,
							unreadFeedCount = shellState.unreadFeedCount,
							hasExtensionUpdates = shellState.hasExtensionUpdates,
							isIncognito = shellState.isIncognito,
							recentReads = shellState.recentReads,
							isCompactHeight = layoutPrefs.isNavBarCompact,
							labelVisibility = layoutPrefs.navLabelVisibility,
							onSelectTab = handleSelectTab,
							onContinueReading = handleContinueReading,
							onToggleIncognito = shellViewModel::toggleIncognito,
						)
					} else {
						NemuriFloatingDockBar(
							currentTab = navController.currentTab,
							unreadFeedCount = shellState.unreadFeedCount,
							hasExtensionUpdates = shellState.hasExtensionUpdates,
							isIncognito = shellState.isIncognito,
							recentReads = shellState.recentReads,
							isCompactHeight = layoutPrefs.isNavBarCompact,
							labelVisibility = layoutPrefs.navLabelVisibility,
							onSelectTab = handleSelectTab,
							onContinueReading = handleContinueReading,
							onToggleIncognito = shellViewModel::toggleIncognito,
						)
					}
				}

				val toastBottom = if (shellState.isIncognito && !isOnboardingActive && !isWideLayout) {
					dockToastBottom + 44.dp
				} else {
					dockToastBottom
				}
				NemuriCapsuleToastHost(
					toastManager = shellViewModel.toastManager,
					bottomPadding = toastBottom,
					applyNavBarPadding = false,
					modifier = Modifier.align(Alignment.BottomCenter),
				)

				val promptVersion = updatePromptVersion
				if (promptVersion != null && !isOnboardingActive && !isAppLocked) {
					val needsInstallPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !canInstallUnknownApps
					val isApkReady by produceState(
						initialValue = false,
						key1 = promptVersion.id,
						key2 = isDownloadingAppUpdate,
					) {
						value = withContext(Dispatchers.IO) {
							shellViewModel.isUpdateApkCached(promptVersion)
						}
					}
					NemuriUpdatePromptDialog(
						version = promptVersion,
						installedVersionName = BuildConfig.VERSION_NAME,
						isDebugBuild = BuildConfig.DEBUG || context.packageName.endsWith(".debug"),
						isApkReady = isApkReady,
						needsInstallPermission = needsInstallPerm,
						isDownloading = isDownloadingAppUpdate,
						downloadProgress = appUpdateDownloadProgress,
						downloadedBytes = appUpdateDownloadedBytes,
						onDownloadAndInstall = { shellViewModel.startAppUpdateInstall(promptVersion) },
						onCancelDownload = shellViewModel::cancelAppUpdateDownload,
						onLater = shellViewModel::snoozeAppUpdatePrompt,
						onSkipVersion = { shellViewModel.skipAppUpdateVersion(promptVersion) },
					)
				}
			}
		}
	}
}
