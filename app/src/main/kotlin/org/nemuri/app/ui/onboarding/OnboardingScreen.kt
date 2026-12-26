package org.nemuri.app.ui.onboarding

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.nemuri.app.ui.components.NemuriBrandLogo
import org.nemuri.app.ui.settings.BackupSettingsUiState
import org.nemuri.app.ui.settings.BackupSettingsViewModel
import org.nemuri.app.ui.settings.MihonImportOptionsDialog
import org.nemuri.app.ui.settings.NemuriRestoreSectionsDialog
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.PalettePreviewSwatch
import org.nemuri.app.ui.theme.paletteDisplayName
import org.nemuri.app.ui.theme.palettePreviewSwatch
import org.nemuri.app.ui.theme.paletteTagline
import org.nemuri.app.ui.theme.yorhaTacticalBrackets

private const val STEP_COUNT = 4

@Immutable
internal data class WizardPermissionsSnapshot(
	val canInstallUnknownApps: Boolean,
	val hasPostNotifications: Boolean,
	val isIgnoringBatteryOptimizations: Boolean,
) {
	val grantedCount: Int
		get() = listOf(
			canInstallUnknownApps,
			hasPostNotifications,
			isIgnoringBatteryOptimizations,
		).count { it }
}

private fun readPermissionsSnapshot(context: Context): WizardPermissionsSnapshot {
	val canInstall = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
		runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
	} else {
		true
	}
	val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
		ContextCompat.checkSelfPermission(
			context,
			Manifest.permission.POST_NOTIFICATIONS,
		) == PackageManager.PERMISSION_GRANTED
	} else {
		true
	}
	val pm = context.getSystemService(PowerManager::class.java)
	val hasBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
	return WizardPermissionsSnapshot(
		canInstallUnknownApps = canInstall,
		hasPostNotifications = hasNotif,
		isIgnoringBatteryOptimizations = hasBattery,
	)
}

@Composable
fun OnboardingScreen(
	onOpenLibrary: () -> Unit,
	onBrowseExtensions: () -> Unit,
	canDismiss: Boolean = false,
	onDismiss: () -> Unit = onOpenLibrary,
	viewModel: OnboardingViewModel = viewModel(),
	backupViewModel: BackupSettingsViewModel = viewModel(),
) {
	val context = LocalContext.current
	val lifecycleOwner = LocalLifecycleOwner.current
	val scope = rememberCoroutineScope()

	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val backupState by backupViewModel.uiState.collectAsStateWithLifecycle()

	var permissions by remember { mutableStateOf(readPermissionsSnapshot(context)) }
	val refreshPermissions = remember(context) {
		{
			permissions = readPermissionsSnapshot(context)
			viewModel.refreshStorageSummary()
			viewModel.refreshSyncStatus()
		}
	}

	DisposableEffect(lifecycleOwner) {
		val observer = LifecycleEventObserver { _, event ->
			if (event == Lifecycle.Event.ON_RESUME) {
				refreshPermissions()
			}
		}
		lifecycleOwner.lifecycle.addObserver(observer)
		onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
	}

	// Launchers for Step 2 (SAF + 3 Permissions)
	val folderTreeLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.OpenDocumentTree(),
	) { uri ->
		if (uri != null) {
			viewModel.selectStorageDirectory(uri)
		}
	}

	val installPermLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.StartActivityForResult(),
	) { refreshPermissions() }

	val batteryPermLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.StartActivityForResult(),
	) { refreshPermissions() }

	val notificationPermLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.RequestPermission(),
	) { granted ->
		refreshPermissions()
		if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			runCatching {
				context.startActivity(
					Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
						putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
					},
				)
			}
		}
	}

	// Launchers for Step 3 (Backups + Google Drive Sync)
	val openNemuriRestoreLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.OpenDocument(),
	) { uri -> uri?.let(backupViewModel::beginNemuriRestore) }

	val openMihonImportLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.OpenDocument(),
	) { uri -> uri?.let(backupViewModel::analyzeMihonBackup) }

	val googleSignInLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.StartIntentSenderForResult(),
	) { result ->
		viewModel.handleGoogleSignInResult(result.resultCode, result.data)
	}

	val pagerState = rememberPagerState(pageCount = { STEP_COUNT })
	val isLastStep by remember { derivedStateOf { pagerState.currentPage == STEP_COUNT - 1 } }
	val canStepBack by remember { derivedStateOf { pagerState.currentPage > 0 || canDismiss } }

	var backProgress by remember { mutableFloatStateOf(0f) }
	var isBackFromLeft by remember { mutableStateOf(true) }
	val animatedBackProgress by animateFloatAsState(
		targetValue = backProgress,
		animationSpec = spring(stiffness = Spring.StiffnessHigh),
		label = "onboardingBackPreview",
	)

	PredictiveBackHandler(enabled = canStepBack) { events ->
		try {
			events.collect { ev ->
				isBackFromLeft = ev.swipeEdge == BackEventCompat.EDGE_LEFT
				backProgress = ev.progress.coerceIn(0f, 1f)
			}
			backProgress = 0f
			if (pagerState.currentPage > 0) {
				pagerState.animateScrollToPage(pagerState.currentPage - 1)
			} else if (canDismiss) {
				onDismiss()
			}
		} catch (_: CancellationException) {
			backProgress = 0f
		}
	}

	Box(
		modifier = Modifier
			.fillMaxSize()
			.graphicsLayer {
				val p = animatedBackProgress
				if (p > 0f) {
					val s = 1f - 0.08f * p
					scaleX = s
					scaleY = s
					translationX = (if (isBackFromLeft) 1f else -1f) * 10.dp.toPx() * p
					transformOrigin = TransformOrigin(if (isBackFromLeft) 1f else 0f, 0.5f)
				}
			},
	) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.windowInsetsPadding(WindowInsets.statusBars),
		) {
			// Top utility row: step badge + skip/close
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 8.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = NemuriTheme.pillShape(),
					border = BorderStroke(1.dp, NemuriTheme.colors.border),
					modifier = Modifier.yorhaTacticalBrackets(),
				) {
					Text(
						text = "STEP ${pagerState.currentPage + 1} OF $STEP_COUNT",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.cyan,
						modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
					)
				}

				if (canDismiss) {
					IconButton(onClick = onDismiss) {
						Icon(
							imageVector = Icons.Default.Close,
							contentDescription = "Close setup wizard",
							tint = NemuriTheme.colors.textMuted,
						)
					}
				} else if (!isLastStep) {
					TextButton(
						onClick = {
							scope.launch { pagerState.animateScrollToPage(STEP_COUNT - 1) }
						},
					) {
						Text(
							text = "Skip to Finish",
							style = MaterialTheme.typography.labelLarge,
							color = NemuriTheme.colors.textMuted,
						)
					}
				} else {
					Spacer(modifier = Modifier.height(36.dp))
				}
			}

			HorizontalPager(
				state = pagerState,
				modifier = Modifier
					.weight(1f)
					.fillMaxWidth(),
			) { page ->
				Column(
					modifier = Modifier
						.fillMaxSize()
						.verticalScroll(rememberScrollState())
						.padding(horizontal = 20.dp, vertical = 8.dp),
					horizontalAlignment = Alignment.CenterHorizontally,
				) {
					when (page) {
						0 -> Step1ThemeStudio(
							state = state,
							onThemeModeChange = viewModel::setThemeMode,
							onColorSchemeChange = viewModel::setColorScheme,
							onAmoledChange = viewModel::setAmoled,
						)

						1 -> Step2StorageAndPermissions(
							storageSummary = state.storageSummary,
							isCustomStorageSelected = state.isCustomStorageSelected,
							permissions = permissions,
							onPickStorageFolder = { folderTreeLauncher.launch(null) },
							onRequestInstallUnknown = {
								if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
									runCatching {
										installPermLauncher.launch(
											Intent(
												Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
												Uri.parse("package:${context.packageName}"),
											),
										)
									}
								}
							},
							onRequestNotifications = {
								if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
									notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
								}
							},
							onRequestBatteryUnrestricted = {
								runCatching {
									batteryPermLauncher.launch(
										Intent(
											Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
											Uri.parse("package:${context.packageName}"),
										),
									)
								}.onFailure {
									runCatching {
										batteryPermLauncher.launch(
											Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
										)
									}
								}
							},
						)

						2 -> Step3SyncAndBackup(
							state = state,
							backupState = backupState,
							onRestoreNemuri = {
								openNemuriRestoreLauncher.launch(
									arrayOf("application/zip", "application/octet-stream", "*/*"),
								)
							},
							onImportMihon = {
								openMihonImportLauncher.launch(arrayOf("*/*"))
							},
							onGoogleSignIn = {
								viewModel.beginGoogleSignIn { req ->
									googleSignInLauncher.launch(req)
								}
							},
							onSyncNow = viewModel::triggerSyncNow,
						)

						else -> Step4ReadyToRead(
							state = state,
							permissions = permissions,
							onBrowseExtensions = {
								viewModel.completeOnboarding()
								onBrowseExtensions()
							},
							onOpenLibrary = {
								viewModel.completeOnboarding()
								onOpenLibrary()
							},
						)
					}
					Spacer(modifier = Modifier.height(20.dp))
				}
			}

			// Bottom navigation bar: back button + animated pill dots + Next/Finish CTA
			Surface(
				color = NemuriTheme.colors.surface.copy(alpha = 0.94f),
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(modifier = Modifier.fillMaxWidth()) {
					HorizontalDivider(color = NemuriTheme.colors.border)
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.windowInsetsPadding(WindowInsets.navigationBars)
							.padding(horizontal = 20.dp, vertical = 12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							if (pagerState.currentPage > 0) {
								OutlinedButton(
									onClick = {
										scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
									},
									shape = NemuriTheme.shape(14.dp),
									border = BorderStroke(1.dp, NemuriTheme.colors.border),
								) {
									Icon(
										imageVector = Icons.AutoMirrored.Filled.ArrowBack,
										contentDescription = "Previous step",
										tint = NemuriTheme.colors.textPrimary,
										modifier = Modifier.size(16.dp),
									)
								}
							}

							Row(
								horizontalArrangement = Arrangement.spacedBy(7.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								repeat(STEP_COUNT) { idx ->
									val active = idx == pagerState.currentPage
									val dotWidth by animateDpAsState(
										targetValue = if (active) 24.dp else 8.dp,
										animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
										label = "wizardDotWidth_$idx",
									)
									val dotColor by animateColorAsState(
										targetValue = if (active) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
										label = "wizardDotColor_$idx",
									)
									val dotShape = NemuriTheme.shapes.pillOrSquare
									Box(
										modifier = Modifier
											.height(36.dp)
											.clip(dotShape)
											.clickable {
												scope.launch { pagerState.animateScrollToPage(idx) }
											}
											.padding(horizontal = 3.dp),
										contentAlignment = Alignment.Center,
									) {
										Box(
											modifier = Modifier
												.size(width = dotWidth, height = 8.dp)
												.clip(dotShape)
												.background(dotColor),
										)
									}
								}
							}
						}

						Button(
							onClick = {
								if (isLastStep) {
									viewModel.completeOnboarding()
									onOpenLibrary()
								} else {
									scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
								}
							},
							shape = NemuriTheme.shape(16.dp),
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.cyan,
								contentColor = NemuriTheme.colors.onCyan,
							),
						) {
							Text(
								text = if (isLastStep) "Finish Setup" else "Continue",
								fontWeight = FontWeight.Bold,
							)
							Spacer(modifier = Modifier.width(6.dp))
							Icon(
								imageVector = if (isLastStep) Icons.Default.Check else Icons.AutoMirrored.Filled.ArrowForward,
								contentDescription = null,
								modifier = Modifier.size(18.dp),
							)
						}
					}
				}
			}
		}
	}

	if (backupState.pendingNemuriRestoreUri != null) {
		NemuriRestoreSectionsDialog(
			onConfirm = backupViewModel::confirmNemuriRestore,
			onDismiss = backupViewModel::cancelNemuriRestore,
		)
	}

	backupState.pendingMihonPreview?.let { preview ->
		MihonImportOptionsDialog(
			preview = preview,
			onConfirm = backupViewModel::confirmMihonImport,
			onDismiss = backupViewModel::cancelMihonImport,
		)
	}
}

