package org.nemuri.app.ui.enhance

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.filter
import org.koitharu.kotatsu.core.prefs.DuplicateWinnerStrategy
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.nemuri.app.BuildConfig
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.AppTab
import org.nemuri.app.navigation.LocalTabReselectEvents
import org.nemuri.app.ui.components.AiUpscalePreviewSheet
import org.nemuri.app.ui.components.DismissKeyboardOnScroll
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriSegmentedTabBar
import org.nemuri.app.ui.components.NemuriSegmentedTabItem
import org.nemuri.app.ui.components.NemuriTopSearchHeader
import org.nemuri.app.ui.components.rememberRootTabBottomPadding
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsRowDivider
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class EnhanceHubTab(
	val label: String,
	val icon: ImageVector,
) {
	OVERVIEW("Overview", Icons.Default.Dashboard),
	LIBRARY_CARE("Care", Icons.Default.HealthAndSafety),
	SHADERS_AND_PAGE("Shaders", Icons.Default.AutoFixHigh),
	NPU_UPSCALER("Upscaler", Icons.Default.Memory),
	TEXT_AND_VISION_AI("AI", Icons.Default.Psychology),
}

@Composable
fun EnhanceHubScreen(
	onOpenBrokenSources: () -> Unit,
	onOpenDuplicates: () -> Unit,
	onOpenStats: () -> Unit,
	onOpenReadingSettings: () -> Unit,
	onOpenSettings: () -> Unit,
	onOpenBackupSettings: () -> Unit = {},
	pendingTab: EnhanceHubTab? = null,
	onPendingTabConsumed: () -> Unit = {},
	viewModel: EnhanceHubViewModel = viewModel(),
) {
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()
	val context = LocalContext.current
	val bottomPadding = rememberRootTabBottomPadding()
	var selectedTab by rememberSaveable { mutableStateOf(EnhanceHubTab.OVERVIEW) }
	LaunchedEffect(pendingTab) {
		if (pendingTab != null) {
			selectedTab = pendingTab
			onPendingTabConsumed()
		}
	}
	var hubSearchQuery by rememberSaveable { mutableStateOf("") }
	var showAiPreviewSheet by rememberSaveable { mutableStateOf(false) }
	var showRecapDialog by rememberSaveable { mutableStateOf(false) }
	var showCloudEndpointsDialog by rememberSaveable { mutableStateOf(false) }
	var showCompactDbConfirmDialog by rememberSaveable { mutableStateOf(false) }
	val tabListStates = remember { EnhanceHubTab.entries.associateWith { LazyListState() } }
	val listState = tabListStates.getValue(selectedTab)
	val keyboardController = LocalSoftwareKeyboardController.current
	DismissKeyboardOnScroll { listState.isScrollInProgress }
	val searchFocusRequester = remember { FocusRequester() }
	val tabReselectEvents = LocalTabReselectEvents.current
	LaunchedEffect(tabReselectEvents, listState) {
		tabReselectEvents.filter { it == AppTab.ENHANCE }.collect {
			val scrolledDown = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
			if (scrolledDown) {
				if (listState.firstVisibleItemIndex > 30) listState.scrollToItem(0) else listState.animateScrollToItem(0)
			} else {
				runCatching { searchFocusRequester.requestFocus() }
				keyboardController?.show()
			}
		}
	}

	val quickJumpEntries = remember(onOpenBrokenSources, onOpenDuplicates, onOpenStats) {
		listOf(
			EnhanceHubJumpEntry("ReSource • Mass Source Swap", "Care • Batch swap dead or slow sources", EnhanceHubTab.LIBRARY_CARE, onOpenBrokenSources),
			EnhanceHubJumpEntry("Duplicate Scanner", "Care • Merge exact duplicates & editions", EnhanceHubTab.LIBRARY_CARE, onOpenDuplicates),
			EnhanceHubJumpEntry("Crosswalk & Smart Aliases", "Care • Title normalization, alias capture & enrichment", EnhanceHubTab.LIBRARY_CARE),
			EnhanceHubJumpEntry("Hiatus Monitor", "Care • Dormant series & return alerts", EnhanceHubTab.LIBRARY_CARE),
			EnhanceHubJumpEntry("Storage & Cache Quota", "Care • Trim NPU, Page & Cover caches", EnhanceHubTab.LIBRARY_CARE),
			EnhanceHubJumpEntry("Database Health & Compact", "Care • Integrity check, safety backup & VACUUM", EnhanceHubTab.LIBRARY_CARE),
			EnhanceHubJumpEntry("Pre-Release QA Self-Check", "Care • Signing key, storage, backup & crash checks", EnhanceHubTab.LIBRARY_CARE),
			EnhanceHubJumpEntry("Reading Stats & Streaks", "Overview • Session history & page telemetry", EnhanceHubTab.OVERVIEW, onOpenStats),
			EnhanceHubJumpEntry("Cover Vault", "Overview • Optimize & dedupe shelf thumbnails", EnhanceHubTab.OVERVIEW),
			EnhanceHubJumpEntry("GPU Shaders & Descreen", "Shaders • Anime4K, ArtCNN, FSR, SGSR & Crisp Ink", EnhanceHubTab.SHADERS_AND_PAGE),
			EnhanceHubJumpEntry("Smart Swap & Page Layout", "Shaders • Auto-Webtoon & Wide Split", EnhanceHubTab.SHADERS_AND_PAGE),
			EnhanceHubJumpEntry("AMOLED Night & Ambient Glow", "Shaders • Pure black backdrop & edge halo", EnhanceHubTab.SHADERS_AND_PAGE),
			EnhanceHubJumpEntry("Haptic Strength", "Shaders • Hardware vibration intensity", EnhanceHubTab.SHADERS_AND_PAGE),
			EnhanceHubJumpEntry("NPU 2x Upscaler Studio", "Upscaler • Neural catalog & QNN/ORT accelerator", EnhanceHubTab.NPU_UPSCALER),
			EnhanceHubJumpEntry("Where Was I? Recap", "AI • Spoiler-quarantined brief & depth", EnhanceHubTab.TEXT_AND_VISION_AI),
			EnhanceHubJumpEntry("AI Engines & Gemini Nano", "AI • Local LLM, Gemini & OCR Lens", EnhanceHubTab.TEXT_AND_VISION_AI),
		)
	}
	val matchingJumps = remember(hubSearchQuery, quickJumpEntries) {
		val q = hubSearchQuery.trim()
		if (q.isEmpty()) {
			emptyList()
		} else {
			quickJumpEntries.filter {
				it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
			}.take(6)
		}
	}

	Column(modifier = Modifier.fillMaxSize()) {
		NemuriTopSearchHeader(
			query = hubSearchQuery,
			onQueryChange = { hubSearchQuery = it },
			onSearchSubmit = {
				matchingJumps.firstOrNull()?.let { target ->
					NemuriHaptics.click(context)
					selectedTab = target.tab
					hubSearchQuery = ""
					target.directAction?.invoke()
				}
			},
			placeholder = "Jump to Care, ReSource, Shaders, NPU or AI…",
			onTuneClick = null,
			onSettingsClick = onOpenSettings,
			searchFocusRequester = searchFocusRequester,
		)

		if (hubSearchQuery.isNotBlank()) {
			Surface(
				color = NemuriTheme.colors.card,
				shape = NemuriTheme.shapes.cardShape,
				border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 4.dp),
			) {
				Column(modifier = Modifier.padding(vertical = 4.dp)) {
					if (matchingJumps.isEmpty()) {
						Text(
							text = "No matching EnhanceHub section",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
						)
					} else {
						matchingJumps.forEach { entry ->
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.clickable {
										NemuriHaptics.click(context)
										selectedTab = entry.tab
										hubSearchQuery = ""
										entry.directAction?.invoke()
									}
									.padding(horizontal = 14.dp, vertical = 9.dp),
								horizontalArrangement = Arrangement.SpaceBetween,
								verticalAlignment = Alignment.CenterVertically,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = entry.title,
										style = MaterialTheme.typography.bodyMedium,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									Text(
										text = entry.subtitle,
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.textMuted,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
								}
								Icon(
									imageVector = Icons.Default.ChevronRight,
									contentDescription = null,
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(18.dp),
								)
							}
						}
					}
				}
			}
		}

		// 5 zero-overlap flat Configure tabs (single-track non-scrolling)
		val hubTabs = EnhanceHubTab.entries
		val hubTabItems = remember {
			hubTabs.map { tab ->
				NemuriSegmentedTabItem(
					label = tab.label,
					icon = tab.icon,
				)
			}
		}
		NemuriSegmentedTabBar(
			items = hubTabItems,
			selectedIndex = hubTabs.indexOf(selectedTab).coerceAtLeast(0),
			onSelect = { idx -> selectedTab = hubTabs[idx] },
			modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
		)

		LazyColumn(
			state = listState,
			modifier = Modifier.fillMaxSize(),
			contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			when (selectedTab) {
				EnhanceHubTab.OVERVIEW -> overviewTabContent(
					uiState = uiState,
					viewModel = viewModel,
					onJumpToTab = { selectedTab = it },
					onOpenStats = onOpenStats,
				)

				EnhanceHubTab.LIBRARY_CARE -> libraryCareTabContent(
					uiState = uiState,
					viewModel = viewModel,
					onOpenDuplicates = onOpenDuplicates,
					onOpenBrokenSources = onOpenBrokenSources,
					onOpenStats = onOpenStats,
					onRequestCompactDb = {
						viewModel.refreshDbHealth()
						showCompactDbConfirmDialog = true
					},
					onOpenBackupSettings = onOpenBackupSettings,
				)

				EnhanceHubTab.SHADERS_AND_PAGE -> shadersAndPageTabContent(
					uiState = uiState,
					viewModel = viewModel,
					onExpandSplitPreview = { showAiPreviewSheet = true },
				)

				EnhanceHubTab.NPU_UPSCALER -> npuUpscalerTabContent(
					uiState = uiState,
					viewModel = viewModel,
				)

				EnhanceHubTab.TEXT_AND_VISION_AI -> textAndVisionAiTabContent(
					uiState = uiState,
					viewModel = viewModel,
					onOpenRecapDialog = { showRecapDialog = true },
					onOpenCloudEndpointsDialog = { showCloudEndpointsDialog = true },
				)
			}
		}
	}

	if (showAiPreviewSheet) {
		AiUpscalePreviewSheet(
			shaderConfig = ReaderShaderConfig(
				preset = uiState.readerShaderPreset,
				descreen = uiState.isReaderDescreenEnabled,
				inkLevels = uiState.isReaderInkLevelsEnabled,
				strength = uiState.readerShaderStrength,
			),
			isNeuralUpscaleEnabled = uiState.isNeuralUpscaleEnabled,
			isNeuralUpscaleSupported = uiState.isNeuralUpscaleSupported,
			neuralAccelerator = uiState.neuralAccelerator,
			activeDelegateLabel = uiState.activeNeuralDelegateLabel,
			hasReadyNeuralModel = uiState.hasReadyNeuralModel,
			isWarmBedtimeActive = uiState.isWarmBedtimePresetActive,
			isAmoledNightMode = uiState.isReaderAmoledNightMode,
			isAmbientGlowEnabled = uiState.isReaderAmbientGlowEnabled,
			previewModel = uiState.sampleCoverUrl,
			onSelectShaderPreset = viewModel::setReaderShaderPreset,
			onSetInkLevels = viewModel::setReaderInkLevelsEnabled,
			onSetDescreen = viewModel::setReaderDescreenEnabled,
			onSetShaderStrength = viewModel::setReaderShaderStrength,
			onSetAmoledNightMode = viewModel::setReaderAmoledNightMode,
			onSetAmbientGlowEnabled = viewModel::setReaderAmbientGlowEnabled,
			onSetNeuralUpscaleEnabled = viewModel::setNeuralUpscaleEnabled,
			onSelectNeuralAccelerator = viewModel::setNeuralAccelerator,
			onApplyBedtimeWarmPreset = viewModel::applyBedtimeWarmPreset,
			onOpenUpscalingSettings = {
				showAiPreviewSheet = false
				selectedTab = EnhanceHubTab.NPU_UPSCALER
			},
			onDismiss = { showAiPreviewSheet = false },
		)
	}

	if (showRecapDialog) {
		WhereWasIConfigDialog(
			uiState = uiState,
			onSelectDepth = viewModel::setAiRecapDepth,
			onSelectPrefetchMode = viewModel::setWhereWasIPrefetchMode,
			onToggleShowCard = viewModel::setAiShowRecapCard,
			onToggleIncludeExcerpt = viewModel::setAiIncludeNovelExcerpt,
			onDismiss = { showRecapDialog = false },
		)
	}

	if (showCloudEndpointsDialog) {
		CloudAiEndpointsDialog(
			uiState = uiState,
			onSaveGemini = viewModel::saveGeminiConfig,
			onClearGeminiKey = viewModel::clearGeminiApiKey,
			onSaveRemote = viewModel::saveRemoteConfig,
			onClearOpenAiKey = viewModel::clearOpenAiApiKey,
			onDismiss = { showCloudEndpointsDialog = false },
		)
	}

	if (showCompactDbConfirmDialog && !uiState.isCompactingDb) {
		val db = uiState.dbHealth
		val requiredBytes = db.requiredStorageBytes(uiState.isDbBackupBeforeCompactEnabled)
		val hasEnoughStorage = db.isStorageMeasured && db.hasEnoughStorage(uiState.isDbBackupBeforeCompactEnabled)
		NemuriCenteredDialog(
			title = "Compact Database?",
			subtitle = "Locks app functions until complete",
			onDismiss = { showCompactDbConfirmDialog = false },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					OutlinedButton(
						onClick = { showCompactDbConfirmDialog = false },
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier.weight(1f),
					) {
						Text("Cancel")
					}
					Button(
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							showCompactDbConfirmDialog = false
							viewModel.checkAndCompactDatabase()
						},
						enabled = hasEnoughStorage && !uiState.isCompactingDb,
						colors = ButtonDefaults.buttonColors(
							containerColor = MaterialTheme.colorScheme.error,
							contentColor = MaterialTheme.colorScheme.onError,
						),
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier.weight(1.25f),
					) {
						Text("Lock App & Compact DB", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
					}
				}
			},
		) {
			Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
				Surface(
					color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
					shape = NemuriTheme.shape(12.dp),
					border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
					modifier = Modifier.fillMaxWidth(),
				) {
					Row(
						modifier = Modifier.padding(12.dp),
						horizontalArrangement = Arrangement.spacedBy(10.dp),
						verticalAlignment = Alignment.Top,
					) {
						Icon(
							imageVector = Icons.Default.Warning,
							contentDescription = null,
							tint = MaterialTheme.colorScheme.error,
							modifier = Modifier.size(20.dp),
						)
						Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
							Text(
								text = "App Lock Warning",
								style = MaterialTheme.typography.labelLarge,
								fontWeight = FontWeight.Bold,
								color = MaterialTheme.colorScheme.error,
							)
							Text(
								text = "All app functions, navigation, and back gestures will be completely locked while integrity check, safety backup, and compaction run.",
								style = MaterialTheme.typography.bodySmall,
								color = NemuriTheme.colors.textPrimary,
							)
							Text(
								text = "Permanent Corruption Warning",
								style = MaterialTheme.typography.labelLarge,
								fontWeight = FontWeight.Bold,
								color = MaterialTheme.colorScheme.error,
							)
							Text(
								text = "Do NOT close, swipe away from Recents, restart your device, or force-stop Nemuri while this runs. Interrupting SQLite VACUUM could permanently corrupt your database.",
								style = MaterialTheme.typography.bodySmall,
								color = NemuriTheme.colors.textPrimary,
							)
						}
					}
				}

				Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
					Text(
						text = "Database size: ${formatStorageMb(db.totalBytes)} (${formatStorageMb(db.reclaimableBytes)} reclaimable)",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textSecondary,
					)
					Text(
						text = if (db.isStorageMeasured) {
							"Free storage: ${formatStorageMb(db.availableStorageBytes)} • Required: ${formatStorageMb(requiredBytes)}"
						} else {
							"Checking available internal storage…"
						},
						style = MaterialTheme.typography.bodySmall,
						color = if (db.isStorageMeasured && !hasEnoughStorage) MaterialTheme.colorScheme.error else NemuriTheme.colors.textSecondary,
					)
					Text(
						text = "Pre-compact .bk.zip backup: ${if (uiState.isDbBackupBeforeCompactEnabled) "Enabled" else "Disabled (not recommended)"}",
						style = MaterialTheme.typography.bodySmall,
						color = if (uiState.isDbBackupBeforeCompactEnabled) NemuriTheme.colors.healthy else NemuriTheme.colors.amber,
					)
				}

				if (db.isStorageMeasured && !hasEnoughStorage) {
					Text(
						text = "Insufficient free storage to run compaction safely. SQLite VACUUM temporarily duplicates the database while rebuilding.",
						style = MaterialTheme.typography.bodySmall,
						fontWeight = FontWeight.SemiBold,
						color = MaterialTheme.colorScheme.error,
					)
				}
			}
		}
	}
}

