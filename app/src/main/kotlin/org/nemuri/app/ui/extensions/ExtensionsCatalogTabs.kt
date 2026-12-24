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


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstalledExtensionsList(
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
									append(" • v")
									append(item.versionName)
									if (!item.storeLabel.isNullOrBlank()) {
										append(" • ")
										append(item.storeLabel)
									}
									if (!item.isShared && !item.isLnPlugin) {
										append(" • Sandbox")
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
internal fun UpdatesExtensionsList(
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
									"Updating (${updateQueue.completedCount}/${updateQueue.totalCount})…"
								} else {
									"${items.size} update(s) ready"
								},
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.textPrimary,
							)
							Text(
								text = if (updateQueue.isActive) {
									updateQueue.statusMessage.ifBlank { "Installing queued extensions…" }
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
internal fun CatalogExtensionsList(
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
							append(" • v")
							append(item.versionName)
							if (item.hasUpdate && !item.installedVersionName.isNullOrBlank()) {
								append(" (from ")
								append(item.installedVersionName)
								append(")")
							}
							append(" • ")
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
internal fun ExtensionInstallerSettingsCard(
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
							isShizukuBinderAlive -> "Shizuku service running — tap Authorize to grant permission."
							else -> "Shizuku service is stopped — start Shizuku to install silently."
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
internal fun StoresTabList(
	stores: List<StoreSummaryItem>,
	onAddStore: () -> Unit,
	onRefresh: () -> Unit,
	onRemoveStore: (String) -> Unit,
) {
	var pendingRemoveStore by remember { mutableStateOf<Pair<String, String>?>(null) }
	pendingRemoveStore?.let { (storeId, storeLabel) ->
		NemuriCenteredDialog(
			title = "Remove Repository?",
			subtitle = "Extension store",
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
		) {
			Text(
				text = "Remove \"$storeLabel\" from your configured extension stores? Already installed extensions remain untouched.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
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
internal fun ExtensionIconBox(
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
internal fun FilterPillChip(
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
internal fun PillBadge(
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
internal fun LanguageRow(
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

internal const val MIME_APK = "application/vnd.android.package-archive"
