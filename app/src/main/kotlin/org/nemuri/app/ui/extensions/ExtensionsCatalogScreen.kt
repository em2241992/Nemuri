package org.nemuri.app.ui.extensions

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.SubcomposeAsyncImage
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreKind
import org.koitharu.kotatsu.settings.sources.catalog.StoreHealth
import org.koitharu.kotatsu.settings.sources.catalog.isKotatsuParserRepoUrl
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.NonWrappingBadgeText
import org.nemuri.app.ui.components.rememberSyncedTextField
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
fun ExtensionsCatalogScreen(
	initialRepoUrl: String? = null,
	onBack: () -> Unit,
	viewModel: ExtensionsCatalogViewModel = viewModel(),
) {
	val context = LocalContext.current
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()

	var showAddStoreDialog by rememberSaveable { mutableStateOf(false) }
	var pendingRepoInput by rememberSaveable { mutableStateOf("") }
	var showLanguageSheet by remember { mutableStateOf(false) }
	var showInstallerSheet by rememberSaveable { mutableStateOf(false) }
	var showFailedExtensions by remember { mutableStateOf(false) }

	// Consume repo deep-link URLs by opening the Add Store dialog prefilled.
	LaunchedEffect(initialRepoUrl) {
		if (!initialRepoUrl.isNullOrBlank()) {
			pendingRepoInput = initialRepoUrl
			showAddStoreDialog = true
		}
	}

	var activeSystemInstall by remember { mutableStateOf<PendingSystemInstall?>(null) }
	var awaitingUnknownSourcesInstall by remember { mutableStateOf<PendingSystemInstall?>(null) }
	var pendingForResume by remember { mutableStateOf<PendingSystemInstall?>(null) }
	var sawPauseForPending by remember { mutableStateOf(false) }
	var lastLauncherCompleted by remember { mutableStateOf<PendingSystemInstall?>(null) }
	val coroutineScope = rememberCoroutineScope()
	val lifecycleOwner = LocalLifecycleOwner.current

	DisposableEffect(lifecycleOwner) {
		val observer = LifecycleEventObserver { _, event ->
			when (event) {
				Lifecycle.Event.ON_PAUSE -> {
					if (pendingForResume != null) {
						sawPauseForPending = true
					}
				}
				Lifecycle.Event.ON_RESUME -> {
					val target = pendingForResume
					if (target != null && sawPauseForPending && activeSystemInstall === target) {
						coroutineScope.launch {
							delay(350L)
							if (activeSystemInstall === target && lastLauncherCompleted !== target) {
								activeSystemInstall = null
								pendingForResume = null
								sawPauseForPending = false
								viewModel.onSystemInstallFinished(target)
							}
						}
					}
				}
				else -> Unit
			}
		}
		lifecycleOwner.lifecycle.addObserver(observer)
		onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
	}

	val systemInstallLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.StartActivityForResult(),
	) {
		val completed = activeSystemInstall ?: return@rememberLauncherForActivityResult
		lastLauncherCompleted = completed
		activeSystemInstall = null
		pendingForResume = null
		sawPauseForPending = false
		viewModel.onSystemInstallFinished(completed)
	}

	@Suppress("DEPRECATION")
	fun launchApkInstaller(pending: PendingSystemInstall) {
		val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.files", pending.apkFile)
		val intent = Intent(Intent.ACTION_INSTALL_PACKAGE)
			.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
			.setDataAndType(apkUri, MIME_APK)
			.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
			.putExtra(Intent.EXTRA_RETURN_RESULT, true)
		val installerTargets = context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
		installerTargets.firstOrNull { info ->
			val pkg = info.activityInfo?.packageName ?: return@firstOrNull false
			pkg.contains("packageinstaller", ignoreCase = true) ||
				pkg.contains("package.installer", ignoreCase = true)
		}?.activityInfo?.packageName?.let(intent::setPackage)
		for (info in installerTargets) {
			val targetPkg = info.activityInfo?.packageName ?: continue
			context.grantUriPermission(targetPkg, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		activeSystemInstall = pending
		pendingForResume = pending
		sawPauseForPending = false
		runCatching {
			systemInstallLauncher.launch(intent)
		}.onFailure {
			val fallback = Intent(Intent.ACTION_VIEW)
				.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
				.setDataAndType(apkUri, MIME_APK)
			runCatching {
				systemInstallLauncher.launch(fallback)
			}.onFailure {
				activeSystemInstall = null
				pendingForResume = null
				sawPauseForPending = false
				viewModel.onSystemInstallFinished(pending)
			}
		}
	}

	val unknownSourcesLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.StartActivityForResult(),
	) {
		val pending = awaitingUnknownSourcesInstall ?: return@rememberLauncherForActivityResult
		awaitingUnknownSourcesInstall = null
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()) {
			launchApkInstaller(pending)
		} else {
			viewModel.onSystemInstallFinished(pending)
		}
	}

	LaunchedEffect(uiState.pendingSystemInstall) {
		val pending = uiState.pendingSystemInstall ?: return@LaunchedEffect
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
			awaitingUnknownSourcesInstall = pending
			val permIntent = Intent(
				Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
				"package:${context.packageName}".toUri(),
			)
			runCatching { unknownSourcesLauncher.launch(permIntent) }.onFailure {
				awaitingUnknownSourcesInstall = null
				viewModel.onSystemInstallFinished(pending)
			}
		} else {
			launchApkInstaller(pending)
		}
	}

	var activeUninstallPackage by remember { mutableStateOf<String?>(null) }
	val systemUninstallLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.StartActivityForResult(),
	) {
		val pkg = activeUninstallPackage ?: return@rememberLauncherForActivityResult
		activeUninstallPackage = null
		viewModel.onSystemUninstallFinished(pkg)
	}

	LaunchedEffect(uiState.pendingSystemUninstall) {
		val pkg = uiState.pendingSystemUninstall ?: return@LaunchedEffect
		activeUninstallPackage = pkg
		val uninstallIntent = Intent(Intent.ACTION_DELETE, "package:$pkg".toUri())
		runCatching {
			systemUninstallLauncher.launch(uninstallIntent)
		}.onFailure {
			activeUninstallPackage = null
			viewModel.onSystemUninstallFinished(pkg)
		}
	}

	Column(
		modifier = Modifier
			.fillMaxSize()
			.background(NemuriTheme.colors.background)
			.statusBarsPadding()
			.navigationBarsPadding(),
	) {
		// Top Bar
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 8.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			IconButton(onClick = onBack) {
				Icon(
					imageVector = Icons.AutoMirrored.Filled.ArrowBack,
					contentDescription = "Back",
					tint = NemuriTheme.colors.textPrimary,
				)
			}
			Column(modifier = Modifier.weight(1f)) {
				Text(
					text = "Extensions",
					style = MaterialTheme.typography.titleLarge,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "${uiState.installedItems.size} installed â€¢ ${uiState.stores.size} stores",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
				)
			}
			IconButton(
				onClick = { showInstallerSheet = true },
			) {
				Icon(
					imageVector = Icons.Default.Tune,
					contentDescription = "Installer & update settings",
					tint = if (uiState.isPrivateMode || uiState.isShizukuEnabled) {
						NemuriTheme.colors.cyan
					} else {
						NemuriTheme.colors.textSecondary
					},
				)
			}
			IconButton(
				onClick = viewModel::refreshStores,
				enabled = !uiState.isRefreshing,
			) {
				if (uiState.isRefreshing) {
					CircularProgressIndicator(
						color = NemuriTheme.colors.cyan,
						strokeWidth = 2.dp,
						modifier = Modifier.size(18.dp),
					)
				} else {
					Icon(
						imageVector = Icons.Default.Refresh,
						contentDescription = "Refresh stores",
						tint = NemuriTheme.colors.textSecondary,
					)
				}
			}
			Surface(
				color = NemuriTheme.colors.cyan,
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier
					.padding(end = 6.dp)
					.clip(NemuriTheme.shape(12.dp))
					.clickable {
						pendingRepoInput = ""
						showAddStoreDialog = true
					},
			) {
				Row(
					modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					Icon(
						imageVector = Icons.Default.Add,
						contentDescription = null,
						tint = NemuriTheme.colors.onCyan,
						modifier = Modifier.size(16.dp),
					)
					Text(
						text = "Store",
						style = MaterialTheme.typography.labelLarge,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.onCyan,
					)
				}
			}
		}

		// Tab Bar
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 12.dp, vertical = 4.dp),
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			ExtensionsTab.entries.forEach { tab ->
				val selected = uiState.activeTab == tab
				val countBadge = when (tab) {
					ExtensionsTab.UPDATES -> uiState.updateItems.size
					ExtensionsTab.STORES -> uiState.stores.size
					else -> 0
				}
				Surface(
					color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = NemuriTheme.shape(12.dp),
					modifier = Modifier
						.weight(1f)
						.border(
							1.dp,
							if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							NemuriTheme.shape(12.dp),
						)
						.clip(NemuriTheme.shape(12.dp))
						.clickable { viewModel.selectTab(tab) },
				) {
					Row(
						modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
						horizontalArrangement = Arrangement.Center,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = tab.label,
							style = MaterialTheme.typography.labelMedium,
							color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
							maxLines = 1,
							softWrap = false,
							overflow = TextOverflow.Ellipsis,
						)
						if (countBadge > 0) {
							Spacer(modifier = Modifier.width(4.dp))
							Surface(
								color = if (tab == ExtensionsTab.UPDATES) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								shape = NemuriTheme.pillShape(),
							) {
								NonWrappingBadgeText(
									text = countBadge.toString(),
									color = if (tab == ExtensionsTab.UPDATES) NemuriTheme.colors.onCyan else NemuriTheme.colors.textPrimary,
									fontSizeSp = 9.5f,
									modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
								)
							}
						}
					}
				}
			}
		}

		// Search & Filter Controls for non-Store tabs
		if (uiState.activeTab != ExtensionsTab.STORES) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 12.dp, vertical = 6.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = NemuriTheme.shape(14.dp),
					modifier = Modifier
						.weight(1f)
						.height(42.dp)
						.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(14.dp)),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Icon(
							imageVector = Icons.Default.Search,
							contentDescription = null,
							tint = NemuriTheme.colors.textMuted,
							modifier = Modifier.size(18.dp),
						)
						val queryField = rememberSyncedTextField(uiState.query, viewModel::setQuery)
						Box(modifier = Modifier.weight(1f)) {
							if (queryField.fieldValue.text.isEmpty()) {
								Text(
									text = "Filter extensions or sourcesâ€¦",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textDim,
								)
							}
							BasicTextField(
								value = queryField.fieldValue,
								onValueChange = queryField::onValueChange,
								singleLine = true,
								textStyle = MaterialTheme.typography.bodySmall.copy(color = NemuriTheme.colors.textPrimary),
								cursorBrush = SolidColor(NemuriTheme.colors.cyan),
								modifier = Modifier.fillMaxWidth(),
							)
						}
						if (queryField.fieldValue.text.isNotEmpty()) {
							Icon(
								imageVector = Icons.Default.Close,
								contentDescription = "Clear",
								tint = NemuriTheme.colors.textMuted,
								modifier = Modifier
									.size(18.dp)
									.clickable { queryField.clear() },
							)
						}
					}
				}

				if (uiState.availableLanguages.isNotEmpty()) {
					val selectedLang = uiState.selectedLangCode
					Surface(
						color = if (selectedLang != null) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier
							.height(42.dp)
							.border(
								1.dp,
								if (selectedLang != null) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								NemuriTheme.shape(12.dp),
							)
							.clip(NemuriTheme.shape(12.dp))
							.clickable { showLanguageSheet = true },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							Icon(
								imageVector = Icons.Default.Language,
								contentDescription = "Language filter",
								tint = if (selectedLang != null) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								modifier = Modifier.size(16.dp),
							)
							Text(
								text = when {
									selectedLang == null -> "Lang"
									selectedLang.equals("all", ignoreCase = true) -> "Multi"
									else -> selectedLang.uppercase()
								},
								style = MaterialTheme.typography.labelMedium,
								color = if (selectedLang != null) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
							)
						}
					}
				}
			}

			// Type + Store filter row
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.horizontalScroll(rememberScrollState())
					.padding(horizontal = 12.dp, vertical = 4.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				ExtensionContentFilter.entries.forEach { filter ->
					val selected = uiState.contentFilter == filter
					FilterPillChip(
						label = filter.label,
						selected = selected,
						onClick = { viewModel.setContentFilter(filter) },
					)
				}
				if (uiState.activeTab == ExtensionsTab.CATALOG && uiState.stores.size > 1) {
					FilterPillChip(
						label = "All stores",
						selected = uiState.selectedStoreId == null,
						onClick = { viewModel.selectStoreFilter(null) },
					)
					uiState.stores.forEach { storeSummary ->
						FilterPillChip(
							label = storeSummary.label,
							selected = uiState.selectedStoreId == storeSummary.state.store.id,
							onClick = { viewModel.selectStoreFilter(storeSummary.state.store.id) },
						)
					}
				}
			}
		}

		HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(top = 4.dp))

		when (uiState.activeTab) {
			ExtensionsTab.INSTALLED -> InstalledExtensionsList(
				items = uiState.installedItems,
				failedCount = uiState.failedExtensions.size,
				showFailedDetails = showFailedExtensions,
				onToggleFailedDetails = { showFailedExtensions = !showFailedExtensions },
				failedMessages = uiState.failedExtensions.map { "${it.pkgName}: ${it.message}" },
				inProgressIds = uiState.inProgressIds,
				onUpdate = { candidate -> viewModel.installOrUpdate(candidate) },
				onToggleHidden = viewModel::toggleHidden,
				onUninstall = viewModel::uninstall,
				onOpenCatalog = { viewModel.selectTab(ExtensionsTab.CATALOG) },
			)
			ExtensionsTab.UPDATES -> UpdatesExtensionsList(
				items = uiState.updateItems,
				inProgressIds = uiState.inProgressIds,
				updateQueue = uiState.updateQueue,
				onUpdateAll = viewModel::updateAll,
				onCancelQueue = viewModel::cancelUpdateQueue,
				onUpdateSingle = { candidate -> viewModel.installOrUpdate(candidate) },
			)
			ExtensionsTab.CATALOG -> CatalogExtensionsList(
				items = uiState.catalogItems,
				hasStores = uiState.stores.isNotEmpty(),
				inProgressIds = uiState.inProgressIds,
				onInstallOrUpdate = viewModel::installOrUpdate,
				onAddStore = {
					pendingRepoInput = ""
					showAddStoreDialog = true
				},
			)
			ExtensionsTab.STORES -> StoresTabList(
				stores = uiState.stores,
				isPrivateMode = uiState.isPrivateMode,
				isShizukuEnabled = uiState.isShizukuEnabled,
				isShizukuInstalled = uiState.isShizukuInstalled,
				isShizukuBinderAlive = uiState.isShizukuBinderAlive,
				isShizukuReady = uiState.isShizukuReady,
				isAutoUpdateEnabled = uiState.isAutoUpdateEnabled,
				onSetPrivateMode = viewModel::setPrivateInstallEnabled,
				onSetShizuku = viewModel::setShizukuEnabled,
				onRequestShizukuPermission = viewModel::requestShizukuPermission,
				onSetAutoUpdate = viewModel::setAutoUpdateEnabled,
				onAddStore = {
					pendingRepoInput = ""
					showAddStoreDialog = true
				},
				onRefresh = viewModel::refreshStores,
				onRemoveStore = viewModel::removeStore,
			)
		}
	}

	if (showInstallerSheet) {
		NemuriModalSheet(
			title = "Installer & Auto-Update",
			subtitle = "Configure Shizuku silent install, App-isolated sandbox, and background updates",
			onDismiss = { showInstallerSheet = false },
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(bottom = 12.dp),
			) {
				ExtensionInstallerSettingsCard(
					isPrivateMode = uiState.isPrivateMode,
					isShizukuEnabled = uiState.isShizukuEnabled,
					isShizukuInstalled = uiState.isShizukuInstalled,
					isShizukuBinderAlive = uiState.isShizukuBinderAlive,
					isShizukuReady = uiState.isShizukuReady,
					isAutoUpdateEnabled = uiState.isAutoUpdateEnabled,
					onSetPrivateMode = viewModel::setPrivateInstallEnabled,
					onSetShizuku = viewModel::setShizukuEnabled,
					onRequestShizukuPermission = viewModel::requestShizukuPermission,
					onSetAutoUpdate = viewModel::setAutoUpdateEnabled,
				)
			}
		}
	}

	if (showAddStoreDialog) {
		AlertDialog(
			onDismissRequest = {
				if (!uiState.isAddingStore) showAddStoreDialog = false
			},
			containerColor = NemuriTheme.colors.sheet,
			titleContentColor = NemuriTheme.colors.textPrimary,
			textContentColor = NemuriTheme.colors.textSecondary,
			title = { Text("Add Extension Repository") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					Text(
						text = "Supports HTTPS Mihon / Tachiyomi extension repos (index.min.json / index.pb), Tsundoku novel repos, and LNReader JS plugin repos.",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
					OutlinedTextField(
						value = pendingRepoInput,
						onValueChange = { pendingRepoInput = it },
						label = { Text("HTTPS index URL") },
						placeholder = { Text("https://example.com/repo/index.min.json") },
						singleLine = true,
						enabled = !uiState.isAddingStore,
						modifier = Modifier.fillMaxWidth(),
					)
					if (isKotatsuParserRepoUrl(pendingRepoInput)) {
						val noticeShape = NemuriTheme.shape(10.dp)
						Surface(
							color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
							shape = noticeShape,
							border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
							modifier = Modifier.fillMaxWidth(),
						) {
							Text(
								text = "Detected a kotatsu-parsers / kotatsu-redo source-code repository. Tap Validate & Add to reveal any language-filtered sources and view repo format details.",
								style = MaterialTheme.typography.bodySmall,
								color = NemuriTheme.colors.textPrimary,
								modifier = Modifier.padding(10.dp),
							)
						}
					}
				}
			},
			confirmButton = {
				Button(
					onClick = {
						viewModel.addStore(pendingRepoInput) { added ->
							if (added) {
								showAddStoreDialog = false
							}
						}
					},
					enabled = !uiState.isAddingStore && pendingRepoInput.isNotBlank(),
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.cyan,
						contentColor = NemuriTheme.colors.onCyan,
					),
				) {
					if (uiState.isAddingStore) {
						CircularProgressIndicator(
							color = NemuriTheme.colors.onCyan,
							strokeWidth = 2.dp,
							modifier = Modifier.size(16.dp),
						)
					} else {
						Text("Validate & Add")
					}
				}
			},
			dismissButton = {
				TextButton(
					onClick = { showAddStoreDialog = false },
					enabled = !uiState.isAddingStore,
				) {
					Text("Cancel", color = NemuriTheme.colors.textSecondary)
				}
			},
		)
	}

	uiState.kotatsuRepoNoticeUrl?.let { enteredUrl ->
		AlertDialog(
			onDismissRequest = viewModel::dismissKotatsuRepoNotice,
			containerColor = NemuriTheme.colors.sheet,
			shape = NemuriTheme.shape(20.dp),
			titleContentColor = NemuriTheme.colors.textPrimary,
			textContentColor = NemuriTheme.colors.textSecondary,
			title = { Text("Kotatsu Parser Repository Detected") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					Text(
						text = "\"$enteredUrl\" is a compiled Kotlin parser library (kotatsu-parsers / kotatsu-parsers-redo), not a Mihon extension store index.",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "Nemuri loads downloadable Mihon / Tachiyomi extension APKs (index.min.json or index.pb) and LNReader JS novel repos. Language filters have been cleared so any installed sources are visible.",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
			},
			confirmButton = {
				Button(
					onClick = viewModel::revealHiddenSourcesAndShowInstalled,
					shape = NemuriTheme.shape(10.dp),
					colors = ButtonDefaults.buttonColors(
						containerColor = MaterialTheme.colorScheme.primary,
						contentColor = MaterialTheme.colorScheme.onPrimary,
					),
				) {
					Text("Reveal Installed Sources")
				}
			},
			dismissButton = {
				TextButton(onClick = viewModel::dismissKotatsuRepoNotice) {
					Text("Close", color = NemuriTheme.colors.textSecondary)
				}
			},
		)
	}

	if (showLanguageSheet) {
		NemuriModalSheet(
			title = "Extension Language",
			subtitle = "Filter by catalog or installed language",
			onDismiss = { showLanguageSheet = false },
		) {
			LazyColumn(
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(max = 420.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
				contentPadding = PaddingValues(bottom = 12.dp),
			) {
				item {
					LanguageRow(
						label = "All Languages",
						countText = null,
						selected = uiState.selectedLangCode == null,
						onClick = {
							viewModel.selectLanguageFilter(null)
							showLanguageSheet = false
						},
					)
				}
				items(uiState.availableLanguages, key = { it.code }) { option ->
					LanguageRow(
						label = option.label,
						countText = option.count.toString(),
						selected = uiState.selectedLangCode.equals(option.code, ignoreCase = true),
						onClick = {
							viewModel.selectLanguageFilter(option.code)
							showLanguageSheet = false
						},
					)
				}
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledExtensionsList(
	items: List<InstalledExtensionItem>,
	failedCount: Int,
	showFailedDetails: Boolean,
	onToggleFailedDetails: () -> Unit,
	failedMessages: List<String>,
	inProgressIds: Set<String>,
	onUpdate: (CatalogExtensionItem) -> Unit,
	onToggleHidden: (InstalledExtensionItem) -> Unit,
	onUninstall: (InstalledExtensionItem) -> Unit,
	onOpenCatalog: () -> Unit,
) {
	if (items.isEmpty() && failedCount == 0) {
		NemuriEmptyState(
			icon = Icons.Default.Extension,
			title = "No extensions installed",
			subtitle = "Add an extension repository in Stores or browse Catalog to install manga & novel sources.",
			actionLabel = "Browse Catalog",
			onAction = onOpenCatalog,
		)
		return
	}

	LazyColumn(
		modifier = Modifier.fillMaxSize(),
		contentPadding = PaddingValues(14.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		if (failedCount > 0) {
			item {
				Surface(
					color = NemuriTheme.colors.card,
					shape = NemuriTheme.shape(14.dp),
					modifier = Modifier
						.fillMaxWidth()
						.border(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.45f), NemuriTheme.shape(14.dp))
						.clickable(onClick = onToggleFailedDetails),
				) {
					Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
						Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							Icon(
								imageVector = Icons.Default.WarningAmber,
								contentDescription = null,
								tint = NemuriTheme.colors.amber,
								modifier = Modifier.size(18.dp),
							)
							Text(
								text = "$failedCount extension(s) failed to load",
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.amber,
							)
						}
						if (showFailedDetails) {
							failedMessages.forEach { msg ->
								Text(
									text = msg,
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
						}
					}
				}
			}
		}

		items(items, key = { it.listKey }) { item ->
			val busy = item.id in inProgressIds
			Surface(
				color = NemuriTheme.colors.card,
				shape = NemuriTheme.shape(16.dp),
				modifier = Modifier
					.fillMaxWidth()
					.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(16.dp)),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					ExtensionIconBox(iconModel = item.iconModel, fallbackName = item.displayName, isNovel = item.isNovel)
					Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
						Text(
							text = item.displayName,
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
						)
						FlowRow(
							horizontalArrangement = Arrangement.spacedBy(6.dp),
							verticalArrangement = Arrangement.spacedBy(4.dp),
							itemVerticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = buildString {
									append(item.langLabel)
									append(" â€¢ v")
									append(item.versionName)
									if (!item.storeLabel.isNullOrBlank()) {
										append(" â€¢ ")
										append(item.storeLabel)
									}
									if (!item.isShared && !item.isLnPlugin) {
										append(" â€¢ Sandbox")
									}
								},
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
							if (item.isNovel) {
								PillBadge(text = if (item.isLnPlugin) "JS NOVEL" else "NOVEL", color = NemuriTheme.colors.cyan)
							}
						}
					}
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(2.dp),
					) {
						if (item.updateCandidate != null) {
							Surface(
								color = NemuriTheme.colors.cyan,
								shape = NemuriTheme.shape(10.dp),
								modifier = Modifier
									.clip(NemuriTheme.shape(10.dp))
									.clickable(enabled = !busy) { onUpdate(item.updateCandidate) },
							) {
								Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
									if (busy) {
										CircularProgressIndicator(
											color = NemuriTheme.colors.onCyan,
											strokeWidth = 2.dp,
											modifier = Modifier.size(16.dp),
										)
									} else {
										Icon(
											imageVector = Icons.Default.SystemUpdateAlt,
											contentDescription = "Update",
											tint = NemuriTheme.colors.onCyan,
											modifier = Modifier.size(16.dp),
										)
									}
								}
							}
						}
						IconButton(
							onClick = { onToggleHidden(item) },
							modifier = Modifier.size(36.dp),
						) {
							Icon(
								imageVector = if (item.isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
								contentDescription = if (item.isHidden) "Show in Explore" else "Hide from Explore",
								tint = if (item.isHidden) NemuriTheme.colors.amber else NemuriTheme.colors.textSecondary,
								modifier = Modifier.size(20.dp),
							)
						}
						IconButton(
							onClick = { onUninstall(item) },
							enabled = !busy,
							modifier = Modifier.size(36.dp),
						) {
							Icon(
								imageVector = Icons.Default.DeleteOutline,
								contentDescription = "Uninstall",
								tint = NemuriTheme.colors.danger,
								modifier = Modifier.size(20.dp),
							)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun UpdatesExtensionsList(
	items: List<InstalledExtensionItem>,
	inProgressIds: Set<String>,
	updateQueue: ExtensionUpdateQueueState,
	onUpdateAll: () -> Unit,
	onCancelQueue: () -> Unit,
	onUpdateSingle: (CatalogExtensionItem) -> Unit,
) {
	if (items.isEmpty() && !updateQueue.isActive) {
		NemuriEmptyState(
			icon = Icons.Default.SystemUpdateAlt,
			title = "All extensions up to date",
			subtitle = "Pull to refresh stores above to check repositories for newer builds.",
		)
		return
	}

	LazyColumn(
		modifier = Modifier.fillMaxSize(),
		contentPadding = PaddingValues(14.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		item {
			val bannerShape = NemuriTheme.shape(16.dp)
			val pillShape = NemuriTheme.pillShape()
			Surface(
				color = NemuriTheme.colors.tealContainer,
				shape = bannerShape,
				modifier = Modifier
					.fillMaxWidth()
					.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), bannerShape),
			) {
				Column(
					modifier = Modifier.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text(
								text = if (updateQueue.isActive) {
									"Updating (${updateQueue.completedCount}/${updateQueue.totalCount})â€¦"
								} else {
									"${items.size} update(s) ready"
								},
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.textPrimary,
							)
							Text(
								text = if (updateQueue.isActive) {
									updateQueue.statusMessage.ifBlank { "Installing queued extensionsâ€¦" }
								} else {
									"Tap Update All to pre-download and install extension builds."
								},
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
						}
						Spacer(modifier = Modifier.width(8.dp))
						if (updateQueue.isActive) {
							Surface(
								color = MaterialTheme.colorScheme.primary,
								shape = pillShape,
								modifier = Modifier
									.clip(pillShape)
									.clickable(onClick = onCancelQueue),
							) {
								Text(
									text = "Cancel Queue (${updateQueue.remainingCount} left)",
									style = MaterialTheme.typography.labelMedium,
									color = MaterialTheme.colorScheme.onPrimary,
									modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
								)
							}
						} else {
							Button(
								onClick = onUpdateAll,
								colors = ButtonDefaults.buttonColors(
									containerColor = MaterialTheme.colorScheme.primary,
									contentColor = MaterialTheme.colorScheme.onPrimary,
								),
								shape = NemuriTheme.shape(12.dp),
							) {
								Text("Update All")
							}
						}
					}
					if (updateQueue.isActive && updateQueue.totalCount > 0) {
						LinearProgressIndicator(
							progress = {
								(updateQueue.completedCount.toFloat() / updateQueue.totalCount.toFloat()).coerceIn(0f, 1f)
							},
							color = MaterialTheme.colorScheme.primary,
							trackColor = NemuriTheme.colors.surfaceElevated,
							modifier = Modifier.fillMaxWidth(),
						)
					}
				}
			}
		}

		items(items, key = { it.listKey }) { item ->
			val candidate = item.updateCandidate ?: return@items
			val busy = item.id in inProgressIds
			CatalogExtensionRow(
				item = candidate,
				busy = busy,
				onClick = { onUpdateSingle(candidate) },
			)
		}
	}
}

@Composable
private fun CatalogExtensionsList(
	items: List<CatalogExtensionItem>,
	hasStores: Boolean,
	inProgressIds: Set<String>,
	onInstallOrUpdate: (CatalogExtensionItem) -> Unit,
	onAddStore: () -> Unit,
) {
	if (!hasStores) {
		NemuriEmptyState(
			icon = Icons.Default.Storefront,
			title = "No extension stores configured",
			subtitle = "Add an HTTPS Mihon, Tachiyomi, Tsundoku, or LNReader repository URL to browse extensions.",
			actionLabel = "Add Store",
			onAction = onAddStore,
		)
		return
	}
	if (items.isEmpty()) {
		NemuriEmptyState(
			icon = Icons.Default.Search,
			title = "No matching extensions",
			subtitle = "Adjust your search query, content filter, or selected repository.",
		)
		return
	}

	LazyColumn(
		modifier = Modifier.fillMaxSize(),
		contentPadding = PaddingValues(14.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		items(items, key = { it.listKey }) { item ->
			CatalogExtensionRow(
				item = item,
				busy = item.packageName in inProgressIds,
				onClick = { onInstallOrUpdate(item) },
			)
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogExtensionRow(
	item: CatalogExtensionItem,
	busy: Boolean,
	onClick: () -> Unit,
) {
	Surface(
		color = NemuriTheme.colors.card,
		shape = NemuriTheme.shape(16.dp),
		modifier = Modifier
			.fillMaxWidth()
			.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(16.dp)),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			ExtensionIconBox(iconModel = item.iconUrl, fallbackName = item.displayName, isNovel = item.isNovel)
			Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				Text(
					text = item.displayName,
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				FlowRow(
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalArrangement = Arrangement.spacedBy(4.dp),
					itemVerticalAlignment = Alignment.CenterVertically,
				) {
					Text(
						text = buildString {
							append(item.langLabel)
							append(" â€¢ v")
							append(item.versionName)
							if (item.hasUpdate && !item.installedVersionName.isNullOrBlank()) {
								append(" (from ")
								append(item.installedVersionName)
								append(")")
							}
							append(" â€¢ ")
							append(item.storeLabel)
						},
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					if (item.isNovel) {
						PillBadge(text = if (item.isLnPlugin) "JS" else "NOVEL", color = NemuriTheme.colors.cyan)
					}
					if (item.contentWarning.name != "SAFE") {
						PillBadge(
							text = if (item.contentWarning.name == "NSFW") "18+" else "MIXED",
							color = NemuriTheme.colors.amber,
						)
					}
				}
			}

			val actionColor = when {
				item.hasUpdate -> NemuriTheme.colors.cyan
				item.isInstalled -> NemuriTheme.colors.healthy
				else -> NemuriTheme.colors.cyan
			}
			OutlinedButton(
				onClick = onClick,
				enabled = !busy && (!item.isInstalled || item.hasUpdate),
				shape = NemuriTheme.shape(12.dp),
				contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp),
			) {
				if (busy) {
					CircularProgressIndicator(
						color = NemuriTheme.colors.cyan,
						strokeWidth = 2.dp,
						modifier = Modifier.size(16.dp),
					)
				} else {
					when {
						item.hasUpdate -> {
							Icon(
								imageVector = Icons.Default.SystemUpdateAlt,
								contentDescription = null,
								tint = actionColor,
								modifier = Modifier.size(15.dp),
							)
							Spacer(modifier = Modifier.width(4.dp))
							Text("Update", color = actionColor, style = MaterialTheme.typography.labelMedium)
						}
						item.isInstalled -> {
							Text("Installed", color = actionColor, style = MaterialTheme.typography.labelMedium)
						}
						else -> {
							Icon(
								imageVector = Icons.Default.Download,
								contentDescription = null,
								tint = actionColor,
								modifier = Modifier.size(15.dp),
							)
							Spacer(modifier = Modifier.width(4.dp))
							Text("Install", color = actionColor, style = MaterialTheme.typography.labelMedium)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun ExtensionInstallerSettingsCard(
	isPrivateMode: Boolean,
	isShizukuEnabled: Boolean,
	isShizukuInstalled: Boolean,
	isShizukuBinderAlive: Boolean,
	isShizukuReady: Boolean,
	isAutoUpdateEnabled: Boolean,
	onSetPrivateMode: (Boolean) -> Unit,
	onSetShizuku: (Boolean) -> Unit,
	onRequestShizukuPermission: () -> Unit,
	onSetAutoUpdate: (Boolean) -> Unit,
) {
	Surface(
		color = NemuriTheme.colors.card,
		shape = NemuriTheme.shape(16.dp),
		modifier = Modifier
			.fillMaxWidth()
			.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(16.dp)),
	) {
		Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Text(
				text = "APK INSTALLER & UPDATES",
				style = MaterialTheme.typography.labelSmall,
				color = NemuriTheme.colors.cyan,
			)
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
					Text(
						text = "App-Isolated Mode (Sandbox)",
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "Installs extension APKs inside Nemuri without OS prompts while keeping existing OS extensions active.",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
				Switch(
					checked = isPrivateMode,
					onCheckedChange = onSetPrivateMode,
					colors = SwitchDefaults.colors(checkedTrackColor = NemuriTheme.colors.cyan),
				)
			}
			HorizontalDivider(color = NemuriTheme.colors.border)
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
					Text(
						text = "Shizuku Silent Installer",
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = when {
							!isShizukuInstalled -> "Shizuku app is not installed."
							isShizukuReady -> "Shizuku binder connected and authorized."
							isShizukuBinderAlive -> "Shizuku service running â€” tap Authorize to grant permission."
							else -> "Shizuku service is stopped â€” start Shizuku to install silently."
						},
						style = MaterialTheme.typography.labelSmall,
						color = if (isShizukuReady) NemuriTheme.colors.healthy else NemuriTheme.colors.textMuted,
					)
					if (isShizukuInstalled && !isShizukuReady) {
						TextButton(
							onClick = onRequestShizukuPermission,
							contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
						) {
							Text(
								text = if (isShizukuBinderAlive) "Authorize Shizuku" else "Retry Connection",
								style = MaterialTheme.typography.labelMedium,
								color = NemuriTheme.colors.cyan,
							)
						}
					}
				}
				Switch(
					checked = isShizukuEnabled,
					onCheckedChange = onSetShizuku,
					enabled = isShizukuInstalled,
					colors = SwitchDefaults.colors(checkedTrackColor = NemuriTheme.colors.cyan),
				)
			}
			HorizontalDivider(color = NemuriTheme.colors.border)
			val canAutoUpdateSilently = isPrivateMode || isShizukuEnabled
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
					Text(
						text = "Auto-Update Extensions",
						style = MaterialTheme.typography.titleSmall,
						color = if (canAutoUpdateSilently) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textMuted,
					)
					Text(
						text = if (canAutoUpdateSilently) {
							"Silently installs background extension updates via ${if (isPrivateMode) "App-Isolated Sandbox" else "Shizuku"}."
						} else {
							"Enable App-Isolated Mode or Shizuku Silent Installer above to allow background APK updates."
						},
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
				Switch(
					checked = isAutoUpdateEnabled && canAutoUpdateSilently,
					onCheckedChange = onSetAutoUpdate,
					enabled = canAutoUpdateSilently,
					colors = SwitchDefaults.colors(checkedTrackColor = NemuriTheme.colors.cyan),
				)
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoresTabList(
	stores: List<StoreSummaryItem>,
	isPrivateMode: Boolean,
	isShizukuEnabled: Boolean,
	isShizukuInstalled: Boolean,
	isShizukuBinderAlive: Boolean,
	isShizukuReady: Boolean,
	isAutoUpdateEnabled: Boolean,
	onSetPrivateMode: (Boolean) -> Unit,
	onSetShizuku: (Boolean) -> Unit,
	onRequestShizukuPermission: () -> Unit,
	onSetAutoUpdate: (Boolean) -> Unit,
	onAddStore: () -> Unit,
	onRefresh: () -> Unit,
	onRemoveStore: (String) -> Unit,
) {
	var pendingRemoveStore by remember { mutableStateOf<Pair<String, String>?>(null) }
	pendingRemoveStore?.let { (storeId, storeLabel) ->
		NemuriCenteredDialog(
			title = "Remove Repository?",
			subtitle = "Remove \"$storeLabel\" from your configured extension stores? Already installed extensions remain untouched.",
			onDismiss = { pendingRemoveStore = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { pendingRemoveStore = null }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							pendingRemoveStore = null
							onRemoveStore(storeId)
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.danger,
							contentColor = MaterialTheme.colorScheme.onError,
						),
					) {
						Text("Remove", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {}
	}

	LazyColumn(
		modifier = Modifier.fillMaxSize(),
		contentPadding = PaddingValues(14.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		item {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Text(
					text = "CONFIGURED REPOSITORIES",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.cyan,
				)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					TextButton(onClick = onRefresh) {
						Text("Refresh", color = NemuriTheme.colors.textSecondary)
					}
					TextButton(onClick = onAddStore) {
						Text("+ Add Store", color = NemuriTheme.colors.cyan)
					}
				}
			}
		}

		if (stores.isEmpty()) {
			item {
				Surface(
					color = NemuriTheme.colors.card,
					shape = NemuriTheme.shape(16.dp),
					modifier = Modifier
						.fillMaxWidth()
						.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(16.dp)),
				) {
					Column(
						modifier = Modifier.padding(20.dp),
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Text(
							text = "No repositories added yet",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = "Tap + Add Store or open a mihon:// / tachiyomi:// / kotatsu:// / lnreader:// repo link.",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}
			}
		} else {
			items(stores, key = { it.state.store.id }) { summary ->
				val st = summary.state
				Surface(
					color = NemuriTheme.colors.card,
					shape = NemuriTheme.shape(16.dp),
					modifier = Modifier
						.fillMaxWidth()
						.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(16.dp)),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
							Text(
								text = summary.label,
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.textPrimary,
								maxLines = 2,
								overflow = TextOverflow.Ellipsis,
							)
							FlowRow(
								horizontalArrangement = Arrangement.spacedBy(6.dp),
								verticalArrangement = Arrangement.spacedBy(4.dp),
								itemVerticalAlignment = Alignment.CenterVertically,
							) {
								val (healthLabel, healthColor) = when (st.health) {
									StoreHealth.AVAILABLE -> "OK" to NemuriTheme.colors.healthy
									StoreHealth.CHECKING -> "SYNCING" to NemuriTheme.colors.amber
									StoreHealth.UNAVAILABLE -> "ERROR" to NemuriTheme.colors.danger
								}
								PillBadge(text = healthLabel, color = healthColor)
								summary.kind?.let { kind ->
									PillBadge(
										text = when (kind) {
											ExtensionStoreKind.MANGA -> "MANGA"
											ExtensionStoreKind.NOVEL -> "NOVEL"
											ExtensionStoreKind.MIXED -> "MIXED"
										},
										color = NemuriTheme.colors.cyan,
									)
								}
								Text(
									text = "${st.catalog.size} extensions",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
							Text(
								text = st.store.indexUrl,
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
							st.error?.localizedMessage?.let { err ->
								Text(
									text = err,
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.danger,
									maxLines = 2,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
						IconButton(onClick = { pendingRemoveStore = st.store.id to summary.label }) {
							Icon(
								imageVector = Icons.Default.DeleteOutline,
								contentDescription = "Remove store",
								tint = NemuriTheme.colors.danger,
							)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun ExtensionIconBox(
	iconModel: Any?,
	fallbackName: String,
	isNovel: Boolean,
) {
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = NemuriTheme.shape(12.dp),
		modifier = Modifier
			.size(44.dp)
			.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(12.dp)),
	) {
		if (iconModel == null) {
			Box(contentAlignment = Alignment.Center) {
				Icon(
					imageVector = if (isNovel) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Extension,
					contentDescription = null,
					tint = NemuriTheme.colors.cyan,
					modifier = Modifier.size(22.dp),
				)
			}
		} else {
			SubcomposeAsyncImage(
				model = iconModel,
				contentDescription = fallbackName,
				contentScale = ContentScale.Crop,
				error = {
					Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
						Icon(
							imageVector = if (isNovel) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Extension,
							contentDescription = null,
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(20.dp),
						)
					}
				},
				modifier = Modifier
					.fillMaxSize()
					.clip(NemuriTheme.shape(12.dp)),
			)
		}
	}
}

@Composable
private fun FilterPillChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = NemuriTheme.pillShape(),
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				NemuriTheme.pillShape(),
			)
			.clip(NemuriTheme.pillShape())
			.clickable(onClick = onClick),
	) {
		Text(
			text = label,
			style = MaterialTheme.typography.labelMedium,
			color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
			maxLines = 1,
			softWrap = false,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
		)
	}
}

@Composable
private fun PillBadge(
	text: String,
	color: Color,
) {
	Surface(
		color = color.copy(alpha = 0.16f),
		shape = NemuriTheme.shape(6.dp),
	) {
		NonWrappingBadgeText(
			text = text,
			color = color,
			fontSizeSp = 9f,
			modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
		)
	}
}

@Composable
private fun LanguageRow(
	label: String,
	countText: String?,
	selected: Boolean,
	onClick: () -> Unit,
) {
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = NemuriTheme.shape(12.dp),
		modifier = Modifier
			.fillMaxWidth()
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				NemuriTheme.shape(12.dp),
			)
			.clip(NemuriTheme.shape(12.dp))
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.SpaceBetween,
		) {
			Text(
				text = label,
				style = MaterialTheme.typography.titleSmall,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
			)
			if (countText != null) {
				Text(
					text = countText,
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
				)
			}
		}
	}
}

private const val MIME_APK = "application/vnd.android.package-archive"
