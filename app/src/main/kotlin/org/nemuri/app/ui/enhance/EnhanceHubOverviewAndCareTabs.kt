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


internal fun LazyListScope.overviewTabContent(
	uiState: EnhanceHubUiState,
	viewModel: EnhanceHubViewModel,
	onJumpToTab: (EnhanceHubTab) -> Unit,
	onOpenStats: () -> Unit,
) {
	item(key = "eh_main_1", contentType = "hub_section") {
		HubHealthHeaderRow(
			title = "HARDWARE & PIPELINE OVERVIEW",
			subtitle = "${uiState.libraryCount} saved titles • ${formatHubDuration(uiState.totalReadingTimeMs)} read",
			isScanning = uiState.isScanningHealth,
			onRefresh = viewModel::refreshDiagnostics,
		)
	}

	item(key = "eh_main_2", contentType = "hub_section") {
		HardwareTelemetryStrip(
			activeDelegateOverride = when {
				uiState.isNeuralUpscaleEnabled && uiState.activeNeuralDelegateLabel.isNotBlank() ->
					uiState.activeNeuralDelegateLabel
				uiState.activeShaderLabel != "Off" ->
					"Active: GPU Shader (${uiState.activeShaderLabel})"
				else -> null
			},
		)
	}

	// Unified Storage & Memory Card
	item(key = "eh_main_3", contentType = "hub_section") {
		SettingsGroupCard("Unified Storage & Memory") {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(
						text = "WebP Upscale Disk Cache",
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "${String.format(Locale.US, "%.1f MB", uiState.neuralCacheBytes / (1024f * 1024f))} / ${NemuriTuningDefaults.WEBP_CACHE_LIMIT_MB} MB",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
				TextButton(
					onClick = viewModel::clearUpscaleCache,
					enabled = uiState.neuralCacheBytes > 0L,
				) {
					Text(
						text = "Clear",
						color = if (uiState.neuralCacheBytes > 0L) NemuriTheme.colors.cyan else NemuriTheme.colors.textDim,
						fontWeight = FontWeight.SemiBold,
					)
				}
			}

			SettingsRowDivider()
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(
						text = "Cover & Art Vault",
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "${String.format(Locale.US, "%.1f MB", uiState.coverShelfBytes / (1024f * 1024f))} Shelf Thumbs (${uiState.coverShelfCount}) • ${String.format(Locale.US, "%.1f MB", uiState.coverHeroBytes / (1024f * 1024f))} / ${NemuriTuningDefaults.COVER_HERO_CACHE_LIMIT_MB} MB Hero LRU",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
				TextButton(
					onClick = viewModel::optimizeAndDedupeCovers,
					enabled = !uiState.isOptimizingCovers,
				) {
					Text(
						text = if (uiState.isOptimizingCovers) "Working…" else "Optimize",
						color = NemuriTheme.colors.cyan,
						fontWeight = FontWeight.SemiBold,
					)
				}
			}

			SettingsRowDivider()
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					modifier = Modifier.weight(1f),
				) {
					Icon(
						imageVector = Icons.Default.Memory,
						contentDescription = null,
						tint = if (uiState.isLocalModelLoadedInRam) NemuriTheme.colors.healthy else NemuriTheme.colors.textDim,
						modifier = Modifier.size(18.dp),
					)
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "Local LLM Memory",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = if (uiState.isLocalModelLoadedInRam) {
								"Resident in RAM/GPU • active session"
							} else {
								"Idle / unloaded (0 MB active weight pressure)"
							},
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}
				if (uiState.isLocalModelLoadedInRam) {
					TextButton(onClick = viewModel::unloadLocalModelFromRam) {
						Text("Unload", color = NemuriTheme.colors.healthy, fontWeight = FontWeight.SemiBold)
					}
				}
			}
		}
	}

	// Active Pipeline Summary Card
	item(key = "eh_main_4", contentType = "hub_section") {
		SettingsGroupCard("Active Pipeline Summary") {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(14.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					InlineStatPill(
						label = "Visual & Shaders",
						value = uiState.activeShaderLabel,
						accent = NemuriTheme.colors.cyan,
						modifier = Modifier
							.weight(1f)
							.clickable { onJumpToTab(EnhanceHubTab.SHADERS_AND_PAGE) },
					)
					InlineStatPill(
						label = "LLM Engine",
						value = uiState.activeAiEngineLabel,
						accent = MaterialTheme.colorScheme.secondary,
						modifier = Modifier
							.weight(1f)
							.clickable { onJumpToTab(EnhanceHubTab.TEXT_AND_VISION_AI) },
					)
				}
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					InlineStatPill(
						label = "Master Crosswalk",
						value = "${uiState.crosswalkMasterCount} works",
						accent = NemuriTheme.colors.healthy,
						modifier = Modifier
							.weight(1f)
							.clickable { onJumpToTab(EnhanceHubTab.LIBRARY_CARE) },
					)
					InlineStatPill(
						label = "Hiatus Guard",
						value = "${uiState.dormantSeriesCount} dormant 90d+",
						accent = if (uiState.hiatusReturns.isNotEmpty()) NemuriTheme.colors.amber else NemuriTheme.colors.textSecondary,
						modifier = Modifier
							.weight(1f)
							.clickable { onJumpToTab(EnhanceHubTab.LIBRARY_CARE) },
					)
				}
			}
		}
	}

	item(key = "eh_main_5", contentType = "hub_section") {
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(10.dp),
		) {
			TelemetryKpiCard(
				label = "Reading Time",
				value = formatHubDuration(uiState.totalReadingTimeMs),
				accent = NemuriTheme.colors.cyan,
				onClick = onOpenStats,
				modifier = Modifier.weight(1f),
			)
			TelemetryKpiCard(
				label = "Current Streak",
				value = if (uiState.currentStreakDays > 0) "${uiState.currentStreakDays} day(s)" else "0 days",
				accent = MaterialTheme.colorScheme.secondary,
				onClick = onOpenStats,
				modifier = Modifier.weight(1f),
			)
		}
	}

	item(key = "eh_main_6", contentType = "hub_section") {
		OnDeviceSafetyBanner()
	}
}

internal fun LazyListScope.libraryCareTabContent(
	uiState: EnhanceHubUiState,
	viewModel: EnhanceHubViewModel,
	onOpenDuplicates: () -> Unit,
	onOpenBrokenSources: () -> Unit,
	onOpenStats: () -> Unit,
	onRequestCompactDb: () -> Unit,
	onOpenBackupSettings: () -> Unit,
) {
	item(key = "eh_main_7", contentType = "hub_section") {
		HubHealthHeaderRow(
			title = "LIBRARY CARE, CROSSWALK & HIATUS",
			subtitle = "Canonical ID indexing, edition-aware merge guard, source recovery & dormant alerts",
			isScanning = uiState.isScanningHealth || uiState.isSyncingCrosswalk,
			onRefresh = viewModel::refreshDiagnostics,
		)
	}

	val crashReport = uiState.lastCrashReport
	if (crashReport != null) {
		item(key = "last_crash_diagnostic") {
			LastCrashDiagnosticBanner(
				report = crashReport,
				hapticStrength = uiState.hapticStrength,
				onCopied = viewModel::onCrashLogCopied,
				onClear = viewModel::clearLastCrashReport,
			)
		}
	}

	// 1. Canonical Crosswalk & Title Normalizer Card
	item(key = "eh_main_8", contentType = "hub_section") {
		val indexedFormatted = remember(uiState.crosswalkMasterCount) {
			NumberFormat.getIntegerInstance(Locale.getDefault()).format(uiState.crosswalkMasterCount)
		}
		val lastSyncText = remember(uiState.crosswalkLastSyncMs) {
			if (uiState.crosswalkLastSyncMs <= 0L) {
				"Not yet matched"
			} else {
				"Last matched ${SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(uiState.crosswalkLastSyncMs))}"
			}
		}

		SettingsGroupCard("Canonical Crosswalk & Title Normalizer") {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(14.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Surface(
						color = NemuriTheme.colors.tealContainer,
						shape = NemuriTheme.shape(10.dp),
						modifier = Modifier.size(38.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = Icons.Default.Hub,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(20.dp),
							)
						}
					}
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "Canonical Series: $indexedFormatted • Linked Library Manga: ${uiState.crosswalkLinkedMangaCount}",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = "$lastSyncText • In-Memory TitleNormalizer & Local Trackers",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}

				val diagnosticsLine = if (uiState.libraryCount == 0) {
					"Your library is currently empty — add manga to link titles"
				} else {
					"Linked ${uiState.crosswalkLinkedMangaCount} of ${uiState.libraryCount} titles • ${uiState.crosswalkCrossSourceGroups} cross-source groups • ${uiState.crosswalkStoredAliasesCount} saved aliases"
				}
				Text(
					text = if ((uiState.isSyncingCrosswalk || uiState.isEnrichingCrosswalkAliases) && uiState.crosswalkStatusMessage.isNotBlank()) {
						uiState.crosswalkStatusMessage
					} else {
						diagnosticsLine
					},
					style = MaterialTheme.typography.bodySmall,
					color = if (uiState.isSyncingCrosswalk || uiState.isEnrichingCrosswalkAliases) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
				)

				SettingsRowDivider()
				SettingsToggleRow(
					title = "Smart Cross-Language Search",
					subtitle = "Auto-resolve English, Romaji, Japanese & (Webcomic) aliases via AniList & MangaDex on search",
					checked = uiState.isSmartSearchAliasesEnabled,
					onCheckedChange = viewModel::setSmartSearchAliasesEnabled,
				)
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Capture Aliases on Add to Library",
					subtitle = "Save source & cross-language titles permanently when adding manga to your library",
					checked = uiState.isAutoCaptureAliasesOnAddEnabled,
					onCheckedChange = viewModel::setAutoCaptureAliasesOnAddEnabled,
				)

				Button(
					onClick = { viewModel.matchAndLinkCrosswalkTitles() },
					enabled = !uiState.isSyncingCrosswalk && !uiState.isEnrichingCrosswalkAliases,
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.cyan,
						contentColor = NemuriTheme.colors.onCyan,
					),
					shape = NemuriTheme.shape(12.dp),
					modifier = Modifier
						.fillMaxWidth()
						.height(44.dp),
				) {
					if (uiState.isSyncingCrosswalk) {
						CircularProgressIndicator(
							color = NemuriTheme.colors.onCyan,
							strokeWidth = 2.dp,
							modifier = Modifier.size(16.dp),
						)
						Spacer(Modifier.width(8.dp))
						Text("Matching Library Titles…", fontWeight = FontWeight.Bold)
					} else {
						Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
						Spacer(Modifier.width(8.dp))
						Text("Match & Link Library Titles", fontWeight = FontWeight.Bold)
					}
				}

				OutlinedButton(
					onClick = { viewModel.enrichLibraryCrosswalkAliases() },
					enabled = !uiState.isSyncingCrosswalk && !uiState.isEnrichingCrosswalkAliases && uiState.libraryCount > 0,
					border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
					shape = NemuriTheme.shape(12.dp),
					modifier = Modifier
						.fillMaxWidth()
						.height(42.dp),
				) {
					if (uiState.isEnrichingCrosswalkAliases) {
						CircularProgressIndicator(
							color = NemuriTheme.colors.cyan,
							strokeWidth = 2.dp,
							modifier = Modifier.size(16.dp),
						)
						Spacer(Modifier.width(8.dp))
						Text("Enriching Missing Aliases…", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.SemiBold)
					} else {
						Icon(Icons.Default.Hub, contentDescription = null, tint = NemuriTheme.colors.cyan, modifier = Modifier.size(17.dp))
						Spacer(Modifier.width(8.dp))
						Text("Enrich Missing Library Aliases", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.SemiBold)
					}
				}
			}
		}
	}

	// 2. Tiered Duplicate & Merge Scanner (retaining secondary/orphaned sources under master work)
	item(key = "eh_main_9", contentType = "hub_section") {
		DuplicateGuardStatusCard(
			exactCount = uiState.duplicatePairsCount,
			variantCount = uiState.editionVariantPairsCount,
			reviewCount = uiState.needsReviewPairsCount,
			isScanning = uiState.isScanningDuplicates,
			onOpenDuplicates = onOpenDuplicates,
		)
	}

	item(key = "eh_main_10", contentType = "hub_section") {
		DuplicateGuardPreferencesCard(
			uiState = uiState,
			onToggleCheckOnAdd = viewModel::setDuplicateCheckOnAdd,
			onToggleMigrateProgress = viewModel::setDuplicateProgressMigrated,
			onSelectWinnerStrategy = viewModel::setDuplicateWinnerStrategy,
			onResetIgnoredPairs = viewModel::resetIgnoredDuplicatePairs,
		)
	}

	// 3. Extension / Source Repair & Metadata Recovery
	item(key = "eh_main_11", contentType = "hub_section") {
		BrokenSourceRepairStatusCard(
			brokenSourcesCount = uiState.brokenSourcesCount,
			brokenTitlesCount = uiState.brokenTitlesCount,
			onOpenBrokenSources = onOpenBrokenSources,
		)
	}

	// 4. 🔥 Back from Hiatus Monitor
	item(key = "eh_main_12", contentType = "hub_section") {
		SettingsGroupCard("🔥 Back from Hiatus Monitor") {
			SettingsToggleRow(
				title = "Priority Return-From-Hiatus Alerts",
				subtitle = "Flag & send priority notifications on new chapters after ${NemuriTuningDefaults.HIATUS_DORMANT_DAYS}+ dormant days or Hiatus → Ongoing",
				checked = uiState.isHiatusMonitorEnabled,
				onCheckedChange = viewModel::setHiatusMonitorEnabled,
			)
			SettingsRowDivider()
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(14.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						modifier = Modifier.weight(1f),
					) {
						Icon(
							imageVector = Icons.Default.Whatshot,
							contentDescription = null,
							tint = NemuriTheme.colors.amber,
							modifier = Modifier.size(18.dp),
						)
						Text(
							text = "${uiState.dormantSeriesCount} dormant (90+ days) • ${uiState.pausedSeriesCount} Hiatus status",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textSecondary,
						)
					}
					OutlinedButton(
						onClick = viewModel::scanDormantSeries,
						shape = NemuriTheme.shape(10.dp),
						border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.6f)),
						contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
					) {
						Text("Scan", style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.cyan)
					}
				}
				if (uiState.hiatusReturns.isNotEmpty()) {
					uiState.hiatusReturns.take(4).forEach { entry ->
						Surface(
							color = NemuriTheme.colors.amber.copy(alpha = 0.12f),
							shape = NemuriTheme.shape(10.dp),
							border = BorderStroke(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.45f)),
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Text(
									text = entry.title,
									style = MaterialTheme.typography.labelMedium,
									color = NemuriTheme.colors.textPrimary,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									modifier = Modifier.weight(1f),
								)
								Text(
									text = if (entry.dormantDays > 0) "+${entry.newChaptersCount} ch • ${entry.dormantDays}d" else "Ongoing • +${entry.newChaptersCount} ch",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.amber,
								)
							}
						}
					}
				}
			}
		}
	}

	// 5. Storage & Cache Quota Reaper
	item(key = "eh_main_13", contentType = "hub_section") {
		StorageQuotaReaperCard(
			uiState = uiState,
			onTrimNow = viewModel::trimCachesNow,
		)
	}

	// 6. Database Health, Integrity & Compact (VACUUM)
	item(key = "eh_main_13b", contentType = "hub_section") {
		DatabaseHealthCompactCard(
			uiState = uiState,
			onToggleBackupBeforeCompact = viewModel::setDbBackupBeforeCompactEnabled,
			onCheckAndCompact = onRequestCompactDb,
			onOpenBackupSettings = onOpenBackupSettings,
		)
	}

	// 7. Pre-Release QA Self-Check
	item(key = "eh_main_13c", contentType = "hub_section") {
		ReleaseQaSelfCheckCard(
			uiState = uiState,
			onRunQaCheck = viewModel::runReleaseQaCheck,
			onReportCopied = viewModel::onQaReportCopied,
		)
	}

	item(key = "eh_main_14", contentType = "hub_section") {
		EnhanceToolCard(
			icon = Icons.Default.BarChart,
			title = "Reading Statistics & Activity",
			subtitle = "${formatHubDuration(uiState.totalReadingTimeMs)} total reading time • ${uiState.currentStreakDays} day streak",
			onClick = onOpenStats,
		)
	}
}

@Composable
private fun HubHealthHeaderRow(
	title: String,
	subtitle: String,
	isScanning: Boolean,
	onRefresh: () -> Unit,
) {
	Row(
		modifier = Modifier.fillMaxWidth(),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.SpaceBetween,
	) {
		Column(modifier = Modifier.weight(1f)) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					text = title,
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = NemuriTheme.colors.cyan,
				)
				if (BuildConfig.DEBUG || BuildConfig.VERSION_NAME.contains("beta", ignoreCase = true)) {
					Surface(
						color = NemuriTheme.colors.amber.copy(alpha = 0.16f),
						shape = NemuriTheme.pillShape(),
						border = BorderStroke(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.6f)),
					) {
						Text(
							text = "BETA",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.Bold,
							color = NemuriTheme.colors.amber,
							modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
						)
					}
				}
			}
			Text(
				text = subtitle,
				style = MaterialTheme.typography.bodySmall,
				color = NemuriTheme.colors.textMuted,
			)
		}
		IconButton(
			onClick = onRefresh,
			enabled = !isScanning,
			modifier = Modifier.size(34.dp),
		) {
			if (isScanning) {
				CircularProgressIndicator(
					color = NemuriTheme.colors.cyan,
					strokeWidth = 2.dp,
					modifier = Modifier.size(16.dp),
				)
			} else {
				Icon(
					imageVector = Icons.Default.Refresh,
					contentDescription = "Rescan health",
					tint = NemuriTheme.colors.cyan,
					modifier = Modifier.size(18.dp),
				)
			}
		}
	}
}

@Composable
private fun DuplicateGuardPreferencesCard(
	uiState: EnhanceHubUiState,
	onToggleCheckOnAdd: (Boolean) -> Unit,
	onToggleMigrateProgress: (Boolean) -> Unit,
	onSelectWinnerStrategy: (DuplicateWinnerStrategy) -> Unit,
	onResetIgnoredPairs: () -> Unit,
) {
	SettingsGroupCard {
		SettingsToggleRow(
			title = "Check & Swap on Add",
			subtitle = "Warn and offer 1-tap Replace before adding an existing library title",
			checked = uiState.isDuplicateCheckOnAdd,
			onCheckedChange = onToggleCheckOnAdd,
		)
		SettingsRowDivider()
		SettingsToggleRow(
			title = "Carry Progress & Retain Sources on Replace",
			subtitle = "Transfer history & bookmarks while retaining secondary sources under master crosswalk ID",
			checked = uiState.isDuplicateProgressMigrated,
			onCheckedChange = onToggleMigrateProgress,
		)
		SettingsRowDivider()
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 14.dp, vertical = 12.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = "Primary Winner Strategy",
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = uiState.duplicateWinnerStrategy.label,
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
				if (uiState.ignoredDuplicatePairsCount > 0) {
					TextButton(onClick = onResetIgnoredPairs) {
						Text(
							text = "Reset Ignored (${uiState.ignoredDuplicatePairsCount})",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.amber,
						)
					}
				}
			}
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.horizontalScroll(rememberScrollState()),
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				val chipShape = NemuriTheme.pillShape()
				DuplicateWinnerStrategy.entries.forEach { strategy ->
					val selected = uiState.duplicateWinnerStrategy == strategy
					Surface(
						color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
						shape = chipShape,
						border = BorderStroke(
							1.dp,
							if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
						),
						modifier = Modifier
							.clip(chipShape)
							.clickable { onSelectWinnerStrategy(strategy) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(4.dp),
						) {
							if (selected) {
								Icon(
									imageVector = Icons.Default.Check,
									contentDescription = null,
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(13.dp),
								)
							}
							Text(
								text = strategy.shortLabel,
								style = MaterialTheme.typography.labelSmall,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
							)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun DuplicateGuardStatusCard(
	exactCount: Int,
	variantCount: Int,
	reviewCount: Int,
	isScanning: Boolean = false,
	onOpenDuplicates: () -> Unit,
) {
	val cardShape = NemuriTheme.shape(16.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = cardShape,
		border = BorderStroke(1.dp, NemuriTheme.colors.border),
		modifier = Modifier
			.fillMaxWidth()
			.clip(cardShape)
			.clickable(onClick = onOpenDuplicates),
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
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
					modifier = Modifier.weight(1f),
				) {
					Surface(
						color = NemuriTheme.colors.tealContainer,
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier.size(40.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = Icons.Default.ContentCopy,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(20.dp),
							)
						}
					}
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "Duplicate Guard & Merge Scanner",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = buildString {
								append("Retains secondary & orphaned sources in Master Crosswalk")
								if (reviewCount > 0) append(" • $reviewCount review")
							},
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}
				TextButton(onClick = onOpenDuplicates) {
					Text("Scan", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.SemiBold)
					Icon(
						imageVector = Icons.Default.ChevronRight,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(16.dp),
					)
				}
			}

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				InlineStatPill(
					label = "Exact Duplicates",
					value = when {
						isScanning && exactCount == 0 -> "Scanning…"
						exactCount == 0 -> "0 (Clean)"
						else -> "$exactCount pair(s)"
					},
					accent = if (!isScanning && exactCount == 0) NemuriTheme.colors.healthy else NemuriTheme.colors.cyan,
					modifier = Modifier.weight(1f),
				)
				InlineStatPill(
					label = "Edition Variants",
					value = if (isScanning && variantCount == 0) "Scanning…" else if (variantCount == 0) "0" else "$variantCount variant(s)",
					accent = if (variantCount == 0) NemuriTheme.colors.textSecondary else MaterialTheme.colorScheme.secondary,
					modifier = Modifier.weight(1f),
				)
			}
		}
	}
}

@Composable
private fun BrokenSourceRepairStatusCard(
	brokenSourcesCount: Int,
	brokenTitlesCount: Int,
	onOpenBrokenSources: () -> Unit,
) {
	val healthy = brokenSourcesCount == 0
	SettingsGroupCard("ReSource • Mass Source Swap") {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(14.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Surface(
					color = if (healthy) NemuriTheme.colors.tealContainer else NemuriTheme.colors.amber.copy(alpha = 0.16f),
					shape = NemuriTheme.shape(10.dp),
					modifier = Modifier.size(38.dp),
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							imageVector = Icons.Default.Build,
							contentDescription = null,
							tint = if (healthy) NemuriTheme.colors.healthy else NemuriTheme.colors.amber,
							modifier = Modifier.size(20.dp),
						)
					}
				}
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = if (healthy) {
							"All extensions active • Ready for batch swap"
						} else {
							"$brokenSourcesCount unavailable source(s) affecting $brokenTitlesCount title(s)"
						},
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "Scan dead, slow, or obsolete sources and batch-swap library titles to healthy catalogues",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
			}
			Button(
				onClick = onOpenBrokenSources,
				colors = ButtonDefaults.buttonColors(
					containerColor = NemuriTheme.colors.cyan,
					contentColor = NemuriTheme.colors.onCyan,
				),
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier
					.fillMaxWidth()
					.height(44.dp),
			) {
				Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
				Spacer(Modifier.width(8.dp))
				Text("Launch ReSource", fontWeight = FontWeight.Bold)
			}
		}
	}
}

@Composable
private fun InlineStatPill(
	label: String,
	value: String,
	accent: Color,
	modifier: Modifier = Modifier,
) {
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = NemuriTheme.shape(12.dp),
		border = BorderStroke(1.dp, NemuriTheme.colors.border),
		modifier = modifier,
	) {
		Column(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
			verticalArrangement = Arrangement.spacedBy(2.dp),
		) {
			Text(
				text = value,
				style = MaterialTheme.typography.labelLarge,
				fontWeight = FontWeight.Bold,
				color = accent,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				color = NemuriTheme.colors.textMuted,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

@Composable
private fun OnDeviceSafetyBanner() {
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = NemuriTheme.shape(16.dp),
		border = BorderStroke(1.dp, NemuriTheme.colors.border),
		modifier = Modifier.fillMaxWidth(),
	) {
		Row(
			modifier = Modifier.padding(14.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Icon(
				imageVector = Icons.Default.AutoAwesome,
				contentDescription = null,
				tint = MaterialTheme.colorScheme.secondary,
				modifier = Modifier.size(24.dp),
			)
			Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
				Text(
					text = "On-Device Safety & Battery Guard",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "API keys stay Keystore-encrypted, local LLM weights auto-unload when launching the Reader, and Neural/GPU upscalers pause under Battery Saver.",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
			}
		}
	}
}

@Composable
private fun TelemetryKpiCard(
	label: String,
	value: String,
	accent: Color,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val kpiShape = NemuriTheme.shape(14.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = kpiShape,
		modifier = modifier
			.border(1.dp, NemuriTheme.colors.border, kpiShape)
			.clip(kpiShape)
			.clickable(onClick = onClick),
	) {
		Column(
			modifier = Modifier.padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(3.dp),
		) {
			Text(
				text = value,
				style = MaterialTheme.typography.titleMedium,
				color = accent,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				color = NemuriTheme.colors.textMuted,
				maxLines = 1,
			)
		}
	}
}

@Composable
private fun StorageQuotaReaperCard(
	uiState: EnhanceHubUiState,
	onTrimNow: () -> Unit,
) {
	val context = LocalContext.current
	val cardShape = NemuriTheme.shapes.cardShape
	val usage = uiState.cacheUsage
	Surface(
		color = NemuriTheme.colors.card,
		shape = cardShape,
		border = BorderStroke(1.dp, NemuriTheme.colors.border),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(14.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
				Text(
					text = "Storage & Cache Quota • ${formatStorageMb(usage.totalBytes)} Active",
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.SemiBold,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "NPU Cache: ${formatStorageMb(usage.npuBytes)} / 250 MB • Page Cache: ${formatStorageMb(usage.pageBytes)} / 400 MB • Covers: ${formatStorageMb(usage.coverBytes)}",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
			}
			Button(
				onClick = {
					NemuriHaptics.click(context, uiState.hapticStrength)
					onTrimNow()
				},
				enabled = !uiState.isTrimmingCaches,
				colors = ButtonDefaults.buttonColors(
					containerColor = MaterialTheme.colorScheme.primary,
					contentColor = MaterialTheme.colorScheme.onPrimary,
				),
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier
					.fillMaxWidth()
					.height(42.dp),
			) {
				if (uiState.isTrimmingCaches) {
					CircularProgressIndicator(
						color = MaterialTheme.colorScheme.onPrimary,
						strokeWidth = 2.dp,
						modifier = Modifier.size(16.dp),
					)
					Spacer(Modifier.width(8.dp))
					Text("Trimming Caches…", fontWeight = FontWeight.Bold)
				} else {
					Text("Trim Caches Now", fontWeight = FontWeight.Bold)
				}
			}
		}
	}
}

@Composable
private fun DatabaseHealthCompactCard(
	uiState: EnhanceHubUiState,
	onToggleBackupBeforeCompact: (Boolean) -> Unit,
	onCheckAndCompact: () -> Unit,
	onOpenBackupSettings: () -> Unit,
) {
	val context = LocalContext.current
	val db = uiState.dbHealth
	val requiredBytes = db.requiredStorageBytes(uiState.isDbBackupBeforeCompactEnabled)
	val hasEnoughStorage = db.hasEnoughStorage(uiState.isDbBackupBeforeCompactEnabled)
	val hasConflictingTask = uiState.isSyncingCrosswalk ||
		uiState.isEnrichingCrosswalkAliases ||
		uiState.isOptimizingCovers ||
		uiState.isTrimmingCaches ||
		uiState.isScanningDuplicates
	Surface(
		color = NemuriTheme.colors.card,
		shape = NemuriTheme.shapes.cardShape,
		border = BorderStroke(1.dp, NemuriTheme.colors.border),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(14.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
				Text(
					text = "Database Health & Compact • ${formatStorageMb(db.totalBytes)}",
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.SemiBold,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "DB: ${formatStorageMb(db.dbFileBytes)} • WAL: ${formatStorageMb(db.walFileBytes)} • Reclaimable: ${formatStorageMb(db.reclaimableBytes)}",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
				if (db.isStorageMeasured) {
					Text(
						text = "Free storage: ${formatStorageMb(db.availableStorageBytes)} • Needs: ${formatStorageMb(requiredBytes)}",
						style = MaterialTheme.typography.bodySmall,
						color = if (!hasEnoughStorage) MaterialTheme.colorScheme.error else NemuriTheme.colors.textMuted,
					)
				}
				if (uiState.dbStatusMessage.isNotBlank()) {
					Text(
						text = uiState.dbStatusMessage,
						style = MaterialTheme.typography.bodySmall,
						color = when {
							uiState.dbStatusIsWarning -> MaterialTheme.colorScheme.error
							uiState.isCompactingDb -> NemuriTheme.colors.cyan
							else -> NemuriTheme.colors.healthy
						},
					)
				}
			}
			if (uiState.dbStatusIsWarning) {
				OutlinedButton(
					onClick = {
						NemuriHaptics.click(context, uiState.hapticStrength)
						onOpenBackupSettings()
					},
					enabled = !uiState.isCompactingDb,
					shape = NemuriTheme.shape(10.dp),
					border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						text = "Open Backup & Safety Vault",
						color = MaterialTheme.colorScheme.error,
						fontWeight = FontWeight.SemiBold,
					)
				}
			}
			SettingsRowDivider()
			SettingsToggleRow(
				title = "Auto-Backup Before Compact",
				subtitle = "Save a safety .bk.zip snapshot before running SQLite VACUUM",
				checked = uiState.isDbBackupBeforeCompactEnabled,
				enabled = !uiState.isCompactingDb,
				onCheckedChange = onToggleBackupBeforeCompact,
			)
			if (db.isStorageMeasured && !hasEnoughStorage) {
				Surface(
					color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f),
					shape = NemuriTheme.shape(12.dp),
					border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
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
							modifier = Modifier.size(18.dp),
						)
						Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
							Text(
								text = "Compaction Unavailable — Insufficient Free Storage",
								style = MaterialTheme.typography.labelMedium,
								fontWeight = FontWeight.Bold,
								color = MaterialTheme.colorScheme.error,
							)
							Text(
								text = "Requires at least ${formatStorageMb(requiredBytes)} free internal storage, but only ${formatStorageMb(db.availableStorageBytes)} is available. SQLite VACUUM temporarily duplicates the database while rebuilding (plus a safety backup if enabled). Free up space or trim caches above to enable compaction.",
								style = MaterialTheme.typography.bodySmall,
								color = NemuriTheme.colors.textPrimary,
							)
						}
					}
				}
			} else if (hasConflictingTask) {
				Text(
					text = "Wait for active library/cache maintenance tasks to finish before compacting.",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.amber,
				)
			} else {
				Text(
					text = "Locks all app functions until complete. Do not close Nemuri while compaction runs.",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
			}
			Button(
				onClick = {
					NemuriHaptics.click(context, uiState.hapticStrength)
					onCheckAndCompact()
				},
				enabled = !uiState.isCompactingDb && db.isStorageMeasured && hasEnoughStorage && !hasConflictingTask,
				colors = ButtonDefaults.buttonColors(
					containerColor = NemuriTheme.colors.cyan,
					contentColor = NemuriTheme.colors.onCyan,
				),
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier
					.fillMaxWidth()
					.height(42.dp),
			) {
				when {
					uiState.isCompactingDb -> {
						CircularProgressIndicator(
							color = NemuriTheme.colors.onCyan,
							strokeWidth = 2.dp,
							modifier = Modifier.size(16.dp),
						)
						Spacer(Modifier.width(8.dp))
						Text("Checking & Compacting…", fontWeight = FontWeight.Bold)
					}
					!db.isStorageMeasured -> Text("Checking Storage & Health…", fontWeight = FontWeight.Bold)
					!hasEnoughStorage -> Text("Insufficient Storage to Compact", fontWeight = FontWeight.Bold)
					hasConflictingTask -> Text("Wait for Active Tasks…", fontWeight = FontWeight.Bold)
					else -> Text("Check Integrity & Compact DB", fontWeight = FontWeight.Bold)
				}
			}
		}
	}
}

@Composable
private fun ReleaseQaSelfCheckCard(
	uiState: EnhanceHubUiState,
	onRunQaCheck: () -> Unit,
	onReportCopied: () -> Unit,
) {
	val context = LocalContext.current
	val report = uiState.qaReport
	Surface(
		color = NemuriTheme.colors.card,
		shape = NemuriTheme.shapes.cardShape,
		border = BorderStroke(1.dp, NemuriTheme.colors.border),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(14.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
				Text(
					text = "Pre-Release QA Self-Check",
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.SemiBold,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = if (report != null) {
						"${report.passCount} pass • ${report.warnCount} warn • ${report.failCount} fail"
					} else {
						"Verify signing key, DB storage headroom, backup vault, sources & crash logs on-device"
					},
					style = MaterialTheme.typography.bodySmall,
					color = if (report != null && report.failCount > 0) {
						MaterialTheme.colorScheme.error
					} else {
						NemuriTheme.colors.textMuted
					},
				)
			}

			if (report != null) {
				Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
					report.items.forEach { item ->
						val badgeColor = when (item.status) {
							org.nemuri.app.core.diagnostics.QaCheckStatus.PASS -> NemuriTheme.colors.healthy
							org.nemuri.app.core.diagnostics.QaCheckStatus.WARN -> NemuriTheme.colors.amber
							org.nemuri.app.core.diagnostics.QaCheckStatus.FAIL -> MaterialTheme.colorScheme.error
						}
						Surface(
							color = badgeColor.copy(alpha = 0.08f),
							shape = NemuriTheme.shape(10.dp),
							border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
							modifier = Modifier.fillMaxWidth(),
						) {
							Column(
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
								verticalArrangement = Arrangement.spacedBy(2.dp),
							) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
									verticalAlignment = Alignment.CenterVertically,
								) {
									Text(
										text = item.label,
										style = MaterialTheme.typography.labelMedium,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textPrimary,
										modifier = Modifier.weight(1f),
									)
									Text(
										text = item.status.name,
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.Bold,
										color = badgeColor,
									)
								}
								Text(
									text = item.detail,
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textSecondary,
								)
							}
						}
					}
				}
			}

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Button(
					onClick = {
						NemuriHaptics.click(context, uiState.hapticStrength)
						onRunQaCheck()
					},
					enabled = !uiState.isRunningQaCheck && !uiState.isCompactingDb,
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.cyan,
						contentColor = NemuriTheme.colors.onCyan,
					),
					shape = NemuriTheme.shape(10.dp),
					modifier = Modifier.weight(1f),
				) {
					if (uiState.isRunningQaCheck) {
						CircularProgressIndicator(
							color = NemuriTheme.colors.onCyan,
							strokeWidth = 2.dp,
							modifier = Modifier.size(16.dp),
						)
						Spacer(Modifier.width(8.dp))
						Text("Checking…", fontWeight = FontWeight.Bold)
					} else {
						Text(if (report == null) "Run QA Check" else "Re-Run QA Check", fontWeight = FontWeight.Bold)
					}
				}
				if (report != null) {
					OutlinedButton(
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
							clipboard?.setPrimaryClip(ClipData.newPlainText("Nemuri QA Report", report.toCopyableText()))
							onReportCopied()
						},
						shape = NemuriTheme.shape(10.dp),
					) {
						Icon(
							imageVector = Icons.Default.ContentCopy,
							contentDescription = "Copy QA report",
							modifier = Modifier.size(16.dp),
						)
						Spacer(Modifier.width(6.dp))
						Text("Copy")
					}
				}
			}
		}
	}
}

@Composable
private fun LastCrashDiagnosticBanner(
	report: org.nemuri.app.core.diagnostics.NemuriCrashLogger.CrashReportSummary,
	hapticStrength: org.nemuri.app.core.os.HapticStrength,
	onCopied: () -> Unit,
	onClear: () -> Unit,
) {
	val context = LocalContext.current
	val timeLabel = remember(report.timestampMs) {
		if (report.timestampMs <= 0L) {
			"Recent session"
		} else {
			SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(report.timestampMs))
		}
	}
	Surface(
		color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.24f),
		shape = NemuriTheme.shapes.cardShape,
		border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(14.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Surface(
					color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
					shape = NemuriTheme.shape(10.dp),
					modifier = Modifier.size(34.dp),
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							imageVector = Icons.Default.Warning,
							contentDescription = null,
							tint = MaterialTheme.colorScheme.error,
							modifier = Modifier.size(18.dp),
						)
					}
				}
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = "Last Crash Diagnostic",
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "$timeLabel • ${report.versionLabel} • ${report.threadName} • ${report.freeHeapMb} MB free",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}
			Text(
				text = report.summaryLine,
				style = MaterialTheme.typography.bodySmall,
				color = NemuriTheme.colors.textSecondary,
				maxLines = 3,
				overflow = TextOverflow.Ellipsis,
			)
			Row(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				OutlinedButton(
					onClick = {
						NemuriHaptics.click(context, hapticStrength)
						val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
						clipboard?.setPrimaryClip(
							ClipData.newPlainText("Nemuri Crash Log", report.fullReport),
						)
						onCopied()
					},
					shape = NemuriTheme.shape(10.dp),
					border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
					modifier = Modifier.weight(1f),
				) {
					Icon(
						imageVector = Icons.Default.ContentCopy,
						contentDescription = null,
						tint = MaterialTheme.colorScheme.error,
						modifier = Modifier.size(16.dp),
					)
					Spacer(Modifier.width(6.dp))
					Text(
						text = "Copy Crash Log",
						color = MaterialTheme.colorScheme.error,
						fontWeight = FontWeight.SemiBold,
					)
				}
				TextButton(
					onClick = {
						NemuriHaptics.click(context, hapticStrength)
						onClear()
					},
					shape = NemuriTheme.shape(10.dp),
				) {
					Text(
						text = "Clear",
						color = NemuriTheme.colors.textMuted,
						fontWeight = FontWeight.SemiBold,
					)
				}
			}
		}
	}
}

internal fun formatStorageMb(bytes: Long): String {
	if (bytes <= 0L) return "0 MB"
	val mb = bytes.toFloat() / (1024f * 1024f)
	return when {
		mb >= 1024f -> String.format(Locale.US, "%.1f GB", mb / 1024f)
		mb >= 10f -> "${mb.toInt()} MB"
		else -> String.format(Locale.US, "%.1f MB", mb)
	}
}

@Composable
private fun EnhanceToolCard(
	icon: ImageVector,
	title: String,
	subtitle: String,
	badge: String? = null,
	badgeTint: Color = NemuriTheme.colors.cyan,
	onClick: () -> Unit,
) {
	val toolCardShape = NemuriTheme.shape(16.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = toolCardShape,
		modifier = Modifier
			.fillMaxWidth()
			.border(1.dp, NemuriTheme.colors.border, toolCardShape)
			.clip(toolCardShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(14.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Surface(
				color = NemuriTheme.colors.tealContainer,
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier.size(42.dp),
			) {
				Box(contentAlignment = Alignment.Center) {
					Icon(
						imageVector = icon,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(22.dp),
					)
				}
			}
			Spacer(Modifier.width(12.dp))
			Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = title,
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
						modifier = Modifier.weight(1f, fill = false),
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					if (!badge.isNullOrBlank()) {
						Surface(
							color = badgeTint.copy(alpha = 0.16f),
							shape = NemuriTheme.pillShape(),
						) {
							Text(
								text = badge,
								style = MaterialTheme.typography.labelSmall,
								color = badgeTint,
								modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
							)
						}
					}
				}
				Text(
					text = subtitle,
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
			}
			Spacer(Modifier.width(6.dp))
			Icon(
				imageVector = Icons.Default.ChevronRight,
				contentDescription = null,
				tint = NemuriTheme.colors.textDim,
			)
		}
	}
}

internal data class EnhanceHubJumpEntry(
	val title: String,
	val subtitle: String,
	val tab: EnhanceHubTab,
	val directAction: (() -> Unit)? = null,
)

internal fun formatHubDuration(durationMs: Long): String {
	if (durationMs <= 0L) return "0m"
	val mins = TimeUnit.MILLISECONDS.toMinutes(durationMs)
	val hours = mins / 60
	val remMins = mins % 60
	return if (hours > 0) "${hours}h ${remMins}m" else "${mins}m"
}
