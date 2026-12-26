package org.nemuri.app.ui.enhance

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.LocalLlmAccelerator
import org.koitharu.kotatsu.ai.domain.LocalLlmRamResidency
import org.koitharu.kotatsu.ai.domain.NanoAvailability
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.WhereWasIPrefetchMode
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsRowDivider
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.textAndVisionAiTabContent(
	uiState: EnhanceHubUiState,
	viewModel: EnhanceHubViewModel,
	onOpenRecapDialog: () -> Unit,
	onOpenCloudEndpointsDialog: () -> Unit,
) {
	item(key = "eh_tab_12", contentType = "hub_section") {
		HardwareTelemetryStrip()
	}

	item(key = "eh_tab_13", contentType = "hub_section") {
		HubSectionOverline("ACTIVE LLM ENGINE & VISION SUITE")
	}

	item(key = "eh_tab_14", contentType = "hub_section") {
		SettingsGroupCard("Active LLM Engine Selector") {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(14.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = uiState.activeAiEngineLabel,
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = when (uiState.aiMode) {
								AiMode.AUTO -> "Nano NPU → Local NPU/GPU → Cloud fallback"
								AiMode.GEMINI_NANO -> "System AICore NPU"
								AiMode.LOCAL_MODEL -> "LiteRT .litertlm (NPU/GPU/CPU) & GGUF (GPU/CPU)"
								AiMode.GEMINI_API, AiMode.REMOTE_OPENAI -> "Cloud / LAN (Gemini API / Ollama / OpenAI)"
								AiMode.OFF -> "AI assistants disabled"
							},
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
					Row(
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						OutlinedButton(
							onClick = viewModel::testAiBackend,
							enabled = !uiState.isTestingAi,
							border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.65f)),
							shape = NemuriTheme.shape(10.dp),
							contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
						) {
							if (uiState.isTestingAi) {
								CircularProgressIndicator(
									color = NemuriTheme.colors.cyan,
									strokeWidth = 2.dp,
									modifier = Modifier.size(14.dp),
								)
								Spacer(Modifier.width(6.dp))
								Text("Ping…", style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.cyan)
							} else {
								Icon(
									imageVector = Icons.Default.NetworkCheck,
									contentDescription = null,
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(15.dp),
								)
								Spacer(Modifier.width(5.dp))
								Text("Ping", style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.cyan)
							}
						}
						if (uiState.isTestingAi) {
							OutlinedButton(
								onClick = viewModel::cancelAiBackendTest,
								border = BorderStroke(1.dp, NemuriTheme.colors.danger.copy(alpha = 0.7f)),
								shape = NemuriTheme.shape(10.dp),
								contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
							) {
								Text("Cancel", style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.danger)
							}
						}
					}
				}

				val isCloudOrLan = uiState.aiMode == AiMode.GEMINI_API || uiState.aiMode == AiMode.REMOTE_OPENAI
				val chipShape = NemuriTheme.pillShape()
				FlowRow(
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					listOf(
						Triple("Auto", uiState.aiMode == AiMode.AUTO) { viewModel.setAiMode(AiMode.AUTO) },
						Triple("Gemini Nano", uiState.aiMode == AiMode.GEMINI_NANO) { viewModel.setAiMode(AiMode.GEMINI_NANO) },
						Triple("Local (NPU/GPU/CPU)", uiState.aiMode == AiMode.LOCAL_MODEL) { viewModel.setAiMode(AiMode.LOCAL_MODEL) },
						Triple("Cloud / LAN", isCloudOrLan) { viewModel.setCloudOrLanMode() },
						Triple("Off", uiState.aiMode == AiMode.OFF) { viewModel.setAiMode(AiMode.OFF) },
					).forEach { (chipLabel, selected, onSelect) ->
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = chipShape,
							border = BorderStroke(
								1.dp,
								if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.clip(chipShape)
								.clickable(onClick = onSelect),
						) {
							Text(
								text = chipLabel,
								style = MaterialTheme.typography.labelSmall,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
							)
						}
					}
				}

				if (isCloudOrLan) {
					Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
						listOf(AiMode.GEMINI_API, AiMode.REMOTE_OPENAI).forEach { cloudMode ->
							val selected = uiState.aiMode == cloudMode
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = chipShape,
								border = BorderStroke(
									1.dp,
									if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.clip(chipShape)
									.clickable { viewModel.setAiMode(cloudMode) },
							) {
								Text(
									text = cloudMode.label,
									style = MaterialTheme.typography.labelSmall,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
								)
							}
						}
					}
				}

				uiState.aiTestResult?.let { res ->
					Surface(
						color = if (res.ok) NemuriTheme.colors.healthy.copy(alpha = 0.14f) else NemuriTheme.colors.danger.copy(alpha = 0.14f),
						shape = NemuriTheme.shape(10.dp),
						border = BorderStroke(
							1.dp,
							if (res.ok) NemuriTheme.colors.healthy.copy(alpha = 0.5f) else NemuriTheme.colors.danger.copy(alpha = 0.5f),
						),
						modifier = Modifier.fillMaxWidth(),
					) {
						Row(
							modifier = Modifier.padding(10.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Icon(
								imageVector = if (res.ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
								contentDescription = null,
								tint = if (res.ok) NemuriTheme.colors.healthy else NemuriTheme.colors.danger,
								modifier = Modifier.size(17.dp),
							)
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = "${res.engineName} (${res.latencyMs}ms)",
									style = MaterialTheme.typography.labelLarge,
									color = NemuriTheme.colors.textPrimary,
								)
								Text(
									text = res.message,
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textSecondary,
									maxLines = 2,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					}
				}
			}

			if (uiState.aiMode == AiMode.GEMINI_API || uiState.hasGeminiKey || uiState.aiMode == AiMode.REMOTE_OPENAI) {
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Gemini Flash Zero-Thinking Fast Mode",
					subtitle = "Sets thinkingBudget = 0 on Gemini Flash / Flash-Lite for lower Text & Vision latency",
					checked = uiState.isGeminiZeroThinkingEnabled,
					onCheckedChange = viewModel::setGeminiZeroThinkingEnabled,
				)
			}

			SettingsRowDivider()
			val nanoContext = LocalContext.current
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
					Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
						Text(
							text = "Gemini Nano (On-Device AICore)",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = when {
								uiState.isDownloadingNano -> "Downloading Gemini Nano weights (${uiState.nanoDownloadedMb} MB)…"
								uiState.nanoStatusMessage.isNotBlank() -> uiState.nanoStatusMessage
								else -> uiState.nanoAvailability.label
							},
							style = MaterialTheme.typography.bodySmall,
							color = when (uiState.nanoAvailability) {
								NanoAvailability.AVAILABLE -> NemuriTheme.colors.healthy
								NanoAvailability.DOWNLOADABLE, NanoAvailability.DOWNLOADING -> NemuriTheme.colors.cyan
								NanoAvailability.AICORE_INSTALLED_RESTRICTED -> NemuriTheme.colors.amber
								NanoAvailability.UNAVAILABLE -> NemuriTheme.colors.textMuted
							},
						)
					}
					IconButton(
						onClick = { viewModel.refreshNanoStatus(forceRefresh = true) },
						enabled = !uiState.isCheckingNano && !uiState.isDownloadingNano,
					) {
						if (uiState.isCheckingNano) {
							CircularProgressIndicator(
								color = NemuriTheme.colors.cyan,
								strokeWidth = 2.dp,
								modifier = Modifier.size(18.dp),
							)
						} else {
							Icon(
								imageVector = Icons.Default.Refresh,
								contentDescription = "Recheck AICore",
								tint = NemuriTheme.colors.cyan,
							)
						}
					}
				}
				if (uiState.nanoAvailability == NanoAvailability.DOWNLOADABLE) {
					Button(
						onClick = viewModel::downloadNanoModel,
						enabled = !uiState.isDownloadingNano,
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
						shape = NemuriTheme.shape(10.dp),
						modifier = Modifier.fillMaxWidth(),
					) {
						Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
						Spacer(Modifier.width(6.dp))
						Text("Initialize & Download Nano Weights")
					}
				} else if ((uiState.nanoAvailability == NanoAvailability.AICORE_INSTALLED_RESTRICTED ||
						(uiState.nanoAvailability == NanoAvailability.UNAVAILABLE && uiState.isLocalRuntimeSupported)) &&
					!uiState.isCheckingNano
				) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						OutlinedButton(
							onClick = {
								runCatching {
									nanoContext.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
								}
							},
							border = BorderStroke(
								1.dp,
								if (uiState.nanoAvailability == NanoAvailability.AICORE_INSTALLED_RESTRICTED) {
									NemuriTheme.colors.amber.copy(alpha = 0.65f)
								} else {
									NemuriTheme.colors.border
								},
							),
							shape = NemuriTheme.shape(10.dp),
							modifier = Modifier.weight(1f),
						) {
							Icon(
								imageVector = Icons.Default.Settings,
								contentDescription = null,
								tint = if (uiState.nanoAvailability == NanoAvailability.AICORE_INSTALLED_RESTRICTED) {
									NemuriTheme.colors.amber
								} else {
									NemuriTheme.colors.textSecondary
								},
								modifier = Modifier.size(15.dp),
							)
							Spacer(Modifier.width(5.dp))
							Text(
								text = "Developer Options",
								style = MaterialTheme.typography.labelMedium,
								color = if (uiState.nanoAvailability == NanoAvailability.AICORE_INSTALLED_RESTRICTED) {
									NemuriTheme.colors.amber
								} else {
									NemuriTheme.colors.textSecondary
								},
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
						OutlinedButton(
							onClick = {
								val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.aicore"))
								val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.aicore"))
								runCatching { nanoContext.startActivity(marketIntent) }
									.onFailure { runCatching { nanoContext.startActivity(webIntent) } }
							},
							border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
							shape = NemuriTheme.shape(10.dp),
							modifier = Modifier.weight(1f),
						) {
							Text(
								text = "Update AICore",
								style = MaterialTheme.typography.labelMedium,
								color = NemuriTheme.colors.cyan,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
				}
			}

			SettingsRowDivider()
			val endpointStatus = buildString {
				append(if (uiState.hasGeminiKey) "Gemini: Key saved" else "Gemini: Not set")
				append(" • LAN: ")
				append(uiState.remoteModel.ifBlank { "Ollama" })
			}
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.clickable(onClick = onOpenCloudEndpointsDialog)
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					modifier = Modifier.weight(1f),
				) {
					Icon(
						imageVector = Icons.Default.Settings,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(18.dp),
					)
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "Cloud API Keys & LAN Endpoints",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = endpointStatus,
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}
				Text(
					text = "Edit Keys",
					style = MaterialTheme.typography.labelMedium,
					color = NemuriTheme.colors.cyan,
					fontWeight = FontWeight.SemiBold,
				)
			}
		}
	}

	item(key = "eh_tab_15", contentType = "hub_section") {
		val importLocalModelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
			if (uri != null) {
				viewModel.importLocalModelUri(uri)
			}
		}
		SettingsGroupCard("Local (NPU/GPU/CPU)") {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(14.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
						Text(
							text = if (uiState.isLocalRuntimeSupported) {
								"On-Device Local LLM Runtime Ready"
							} else {
								"Requires 64-bit GitHub build"
							},
							style = MaterialTheme.typography.titleSmall,
							color = if (uiState.isLocalRuntimeSupported) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textMuted,
						)
						Text(
							text = "LiteRT (.litertlm/.task) & GGUF weights (${uiState.localTotalDiskMb} MB on disk) • ${uiState.localLlmRamResidency.shortLabel}",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
					if (uiState.isLocalModelLoadedInRam) {
						Surface(
							color = NemuriTheme.colors.healthy.copy(alpha = 0.16f),
							shape = NemuriTheme.pillShape(),
							modifier = Modifier
								.clip(NemuriTheme.pillShape())
								.clickable { viewModel.unloadLocalModelFromRam() },
						) {
							Row(
								modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Icon(
									imageVector = Icons.Default.Memory,
									contentDescription = null,
									tint = NemuriTheme.colors.healthy,
									modifier = Modifier.size(14.dp),
								)
								Text(
									text = "In RAM • Unload",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.healthy,
								)
							}
						}
					}
				}

				if (uiState.isLocalRuntimeSupported) {
					Text(
						text = "Local LLM Compute Delegate",
						style = MaterialTheme.typography.labelMedium,
						color = NemuriTheme.colors.textSecondary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						val chipShape = NemuriTheme.shape(10.dp)
						LocalLlmAccelerator.entries.forEach { accel ->
							val selected = uiState.localLlmAccelerator == accel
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
									.clickable { viewModel.setLocalLlmAccelerator(accel) },
							) {
								Text(
									text = accel.shortLabel,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									textAlign = TextAlign.Center,
									maxLines = 1,
									modifier = Modifier
										.fillMaxWidth()
										.padding(vertical = 8.dp),
								)
							}
						}
					}
					if (uiState.localDelegateStatus.isNotBlank()) {
						Text(
							text = uiState.localDelegateStatus,
							style = MaterialTheme.typography.bodySmall,
							color = if (uiState.localDelegateStatus.contains("NPU", ignoreCase = true) ||
								uiState.localDelegateStatus.contains("bridged", ignoreCase = true)
							) {
								NemuriTheme.colors.cyan
							} else {
								NemuriTheme.colors.textMuted
							},
						)
					}

					Text(
						text = "Local Text LLM RAM Residency",
						style = MaterialTheme.typography.labelMedium,
						color = NemuriTheme.colors.textSecondary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						val residencyShape = NemuriTheme.shape(10.dp)
						LocalLlmRamResidency.entries.forEach { policy ->
							val selected = uiState.localLlmRamResidency == policy
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = residencyShape,
								border = BorderStroke(
									1.dp,
									if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.weight(1f)
									.clip(residencyShape)
									.clickable { viewModel.setLocalLlmRamResidency(policy) },
							) {
								Text(
									text = policy.shortLabel,
									style = MaterialTheme.typography.labelSmall,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									textAlign = TextAlign.Center,
									maxLines = 2,
									modifier = Modifier
										.fillMaxWidth()
										.padding(horizontal = 4.dp, vertical = 8.dp),
								)
							}
						}
					}
					Text(
						text = uiState.localLlmRamResidency.description,
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)

					val dl = uiState.localDownloadState
					OutlinedButton(
						onClick = { importLocalModelLauncher.launch(arrayOf("*/*")) },
						enabled = dl.activeModelId == null,
						border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.65f)),
						shape = NemuriTheme.shapes.tileShape,
						modifier = Modifier.fillMaxWidth(),
					) {
						Icon(
							imageVector = Icons.Default.FolderOpen,
							contentDescription = null,
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(16.dp),
						)
						Spacer(Modifier.width(8.dp))
						Text(
							text = "Import Local .gguf / .litertlm File",
							style = MaterialTheme.typography.labelLarge,
							color = NemuriTheme.colors.cyan,
						)
					}
					var showHfTokenEditor by rememberSaveable { mutableStateOf(false) }
					var hfTokenInput by rememberSaveable { mutableStateOf("") }
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = NemuriTheme.shapes.tileShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier.fillMaxWidth(),
					) {
						Column(
							modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.clickable { showHfTokenEditor = !showHfTokenEditor },
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = "HuggingFace Token (Optional)",
										style = MaterialTheme.typography.labelLarge,
										color = NemuriTheme.colors.textPrimary,
									)
									Text(
										text = if (uiState.hasHuggingFaceToken) {
											"Saved in encrypted Keystore (huggingface.co only)"
										} else {
											"Only needed for gated HuggingFace repositories"
										},
										style = MaterialTheme.typography.bodySmall,
										color = if (uiState.hasHuggingFaceToken) NemuriTheme.colors.healthy else NemuriTheme.colors.textMuted,
									)
								}
								TextButton(onClick = { showHfTokenEditor = !showHfTokenEditor }) {
									Text(
										text = if (showHfTokenEditor) "Hide" else if (uiState.hasHuggingFaceToken) "Update" else "Add",
										color = NemuriTheme.colors.cyan,
									)
								}
							}
							if (showHfTokenEditor) {
								OutlinedTextField(
									value = hfTokenInput,
									onValueChange = { hfTokenInput = it },
									label = { Text("hf_... Bearer token") },
									singleLine = true,
									visualTransformation = PasswordVisualTransformation(),
									modifier = Modifier.fillMaxWidth(),
								)
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.spacedBy(8.dp),
								) {
									Button(
										onClick = {
											viewModel.setHuggingFaceToken(hfTokenInput)
											hfTokenInput = ""
											showHfTokenEditor = false
										},
										enabled = hfTokenInput.isNotBlank(),
										colors = ButtonDefaults.buttonColors(
											containerColor = NemuriTheme.colors.cyan,
											contentColor = NemuriTheme.colors.onCyan,
										),
										shape = NemuriTheme.shapes.chipShape,
										modifier = Modifier.weight(1f),
									) {
										Text("Save Token")
									}
									if (uiState.hasHuggingFaceToken) {
										OutlinedButton(
											onClick = {
												viewModel.clearHuggingFaceToken()
												hfTokenInput = ""
											},
											shape = NemuriTheme.shapes.chipShape,
										) {
											Text("Clear", color = NemuriTheme.colors.danger)
										}
									}
								}
							}
						}
					}
					dl.error?.takeIf { it.isNotBlank() }?.let { err ->
						Text(
							text = err,
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.danger,
						)
					}
					uiState.localCatalog.forEach { item ->
						val isDownloadingThis = dl.activeModelId == item.id
						val cardShape = NemuriTheme.shape(10.dp)
						Surface(
							color = if (item.isSelected && item.isDownloaded) {
								NemuriTheme.colors.tealContainer.copy(alpha = 0.55f)
							} else {
								NemuriTheme.colors.surfaceElevated
							},
							shape = cardShape,
							border = BorderStroke(
								1.dp,
								if (item.isSelected && item.isDownloaded) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier.fillMaxWidth(),
						) {
							Column(
								modifier = Modifier.padding(11.dp),
								verticalArrangement = Arrangement.spacedBy(6.dp),
							) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.SpaceBetween,
								) {
									Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
										Row(
											verticalAlignment = Alignment.CenterVertically,
											horizontalArrangement = Arrangement.spacedBy(6.dp),
										) {
											Text(
												text = item.title,
												style = MaterialTheme.typography.labelLarge,
												color = NemuriTheme.colors.textPrimary,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
												modifier = Modifier.weight(1f, fill = false),
											)
											Surface(
												color = if (item.hardwareBadge.contains("NPU")) {
													NemuriTheme.colors.tealContainer
												} else {
													NemuriTheme.colors.card
												},
												shape = NemuriTheme.pillShape(),
												border = BorderStroke(
													1.dp,
													if (item.hardwareBadge.contains("NPU")) {
														NemuriTheme.colors.cyan.copy(alpha = 0.55f)
													} else {
														NemuriTheme.colors.border
													},
												),
											) {
												Text(
													text = item.hardwareBadge,
													style = MaterialTheme.typography.labelSmall,
													color = if (item.hardwareBadge.contains("NPU")) {
														NemuriTheme.colors.cyan
													} else {
														NemuriTheme.colors.textSecondary
													},
													modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
												)
											}
											if (item.supportsVision) {
												Surface(
													color = NemuriTheme.colors.tealContainer.copy(alpha = 0.7f),
													shape = NemuriTheme.pillShape(),
												) {
													Text(
														text = "VISION",
														style = MaterialTheme.typography.labelSmall,
														color = NemuriTheme.colors.cyan,
														modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
													)
												}
											}
											if (item.isRecommended) {
												Surface(
													color = NemuriTheme.colors.healthy.copy(alpha = 0.16f),
													shape = NemuriTheme.pillShape(),
												) {
													Text(
														text = "Recommended",
														style = MaterialTheme.typography.labelSmall,
														color = NemuriTheme.colors.healthy,
														modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
													)
												}
											}
										}
										Text(
											text = item.subtitle,
											style = MaterialTheme.typography.bodySmall,
											color = NemuriTheme.colors.textMuted,
											maxLines = 2,
											overflow = TextOverflow.Ellipsis,
										)
									}
									when {
										item.isDownloaded -> {
											Row(
												verticalAlignment = Alignment.CenterVertically,
												horizontalArrangement = Arrangement.spacedBy(2.dp),
											) {
												if (item.isEmbeddingModel) {
													Text(
														text = "Auto",
														style = MaterialTheme.typography.labelMedium,
														color = NemuriTheme.colors.healthy,
														modifier = Modifier.padding(horizontal = 8.dp),
													)
												} else {
													TextButton(onClick = { viewModel.selectLocalModel(item.id) }) {
														Text(
															text = if (item.isSelected) "Active" else "Use",
															color = if (item.isSelected) NemuriTheme.colors.healthy else NemuriTheme.colors.cyan,
															style = MaterialTheme.typography.labelMedium,
														)
													}
												}
												var confirmDeleteLocal by remember(item.id) { mutableStateOf(false) }
												IconButton(
													onClick = { confirmDeleteLocal = true },
													modifier = Modifier.size(32.dp),
												) {
													Icon(
														imageVector = Icons.Default.Delete,
														contentDescription = "Delete model",
														tint = NemuriTheme.colors.danger,
														modifier = Modifier.size(18.dp),
													)
												}
												if (confirmDeleteLocal) {
													NemuriCenteredDialog(
														title = "Delete Local AI Model?",
														subtitle = "${item.sizeMb} MB on disk",
														onDismiss = { confirmDeleteLocal = false },
														footer = {
															Row(
																modifier = Modifier.fillMaxWidth(),
																horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
															) {
																TextButton(onClick = { confirmDeleteLocal = false }) {
																	Text("Cancel", color = NemuriTheme.colors.textMuted)
																}
																Button(
																	onClick = {
																		confirmDeleteLocal = false
																		viewModel.deleteLocalModel(item.id)
																	},
																	colors = ButtonDefaults.buttonColors(
																		containerColor = NemuriTheme.colors.danger,
																		contentColor = MaterialTheme.colorScheme.onError,
																	),
																) {
																	Text("Delete", fontWeight = FontWeight.Bold)
																}
															}
														},
													) {
														Text(
															text = "Remove \"${item.title}\" (${item.sizeMb} MB) from device storage?",
															style = MaterialTheme.typography.bodyMedium,
															color = NemuriTheme.colors.textSecondary,
														)
													}
												}
											}
										}
										isDownloadingThis -> {
											IconButton(
												onClick = viewModel::cancelLocalDownload,
												modifier = Modifier.size(32.dp),
											) {
												Icon(
													imageVector = Icons.Default.Close,
													contentDescription = "Cancel download",
													tint = NemuriTheme.colors.amber,
													modifier = Modifier.size(18.dp),
												)
											}
										}
										item.isDownloadable -> {
											OutlinedButton(
												onClick = { viewModel.downloadLocalModel(item.id) },
												enabled = dl.activeModelId == null,
												border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.6f)),
												shape = cardShape,
												contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
											) {
												Icon(
													imageVector = Icons.Default.Download,
													contentDescription = null,
													tint = NemuriTheme.colors.cyan,
													modifier = Modifier.size(15.dp),
												)
												Spacer(Modifier.width(4.dp))
												Text(
													text = "${item.sizeMb} MB",
													style = MaterialTheme.typography.labelSmall,
													color = NemuriTheme.colors.cyan,
												)
											}
										}
										else -> {
											OutlinedButton(
												onClick = { importLocalModelLauncher.launch(arrayOf("*/*")) },
												enabled = dl.activeModelId == null,
												border = BorderStroke(1.dp, NemuriTheme.colors.border),
												shape = cardShape,
												contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
											) {
												Icon(
													imageVector = Icons.Default.FolderOpen,
													contentDescription = null,
													tint = NemuriTheme.colors.textSecondary,
													modifier = Modifier.size(15.dp),
												)
												Spacer(Modifier.width(4.dp))
												Text(
													text = "Import",
													style = MaterialTheme.typography.labelSmall,
													color = NemuriTheme.colors.textSecondary,
												)
											}
										}
									}
								}
								if (isDownloadingThis) {
									val fraction = if (dl.totalBytes > 0L) {
										(dl.downloadedBytes.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f)
									} else {
										0f
									}
									LinearProgressIndicator(
										progress = { fraction },
										color = NemuriTheme.colors.cyan,
										trackColor = NemuriTheme.colors.border,
										modifier = Modifier.fillMaxWidth(),
									)
								}
							}
						}
					}
				}
			}
		}
	}

	item(key = "eh_tab_16", contentType = "hub_section") {
		SettingsGroupCard("\"Where Was I?\" Recaps") {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.clickable(onClick = onOpenRecapDialog)
					.padding(14.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
					modifier = Modifier.weight(1f),
				) {
					Icon(
						imageVector = Icons.Default.AutoAwesome,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(20.dp),
					)
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "Spoiler-Quarantined Story Recaps",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = "Depth: ${uiState.aiRecapDepth.shortLabel} • ${uiState.whereWasIPrefetchMode.shortLabel}",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}
				Text(
					text = "Customize",
					style = MaterialTheme.typography.labelMedium,
					color = NemuriTheme.colors.cyan,
					fontWeight = FontWeight.SemiBold,
				)
			}
			SettingsRowDivider()
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.clickable(onClick = viewModel::clearAllCachedRecaps)
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = "Clear Cached Recaps",
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "Purge locally stored chapter recaps so new generations start fresh",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
				Text(
					text = "Clear",
					style = MaterialTheme.typography.labelMedium,
					color = NemuriTheme.colors.amber,
					fontWeight = FontWeight.SemiBold,
				)
			}
		}
	}

	item(key = "eh_tab_17", contentType = "hub_section") {
		SettingsGroupCard("Resonance, Codex & Vision Tools") {
			SettingsToggleRow(
				title = "〰️ Resonance",
				subtitle = "Cross-series motif & thematic affinity matching inside your library",
				checked = uiState.isResonanceEnabled,
				onCheckedChange = viewModel::setResonanceEnabled,
			)
			SettingsRowDivider()
			SettingsToggleRow(
				title = "Character Codex",
				subtitle = "Spoiler-safe cast & faction glossary capped strictly to read chapters",
				checked = uiState.isCharacterCodexEnabled,
				onCheckedChange = viewModel::setCharacterCodexEnabled,
			)
			SettingsRowDivider()
			SettingsToggleRow(
				title = "OCR Translation Lens",
				subtitle = "On-device ML Kit text recognition (JP / KR / ZH / Latin) & translation overlay",
				checked = uiState.isOcrLensEnabled,
				onCheckedChange = viewModel::setOcrLensEnabled,
			)
			if (uiState.isOcrLensEnabled) {
				SettingsRowDivider()
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 14.dp, vertical = 12.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
				) {
					val chipShape = NemuriTheme.shape(10.dp)
					Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
						Text(
							text = "OCR Source Script",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = "Select the comic's original script for faster, higher-accuracy offline recognition",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
						FlowRow(
							horizontalArrangement = Arrangement.spacedBy(6.dp),
							verticalArrangement = Arrangement.spacedBy(6.dp),
						) {
							listOf(
								"AUTO" to "Auto (JP/KR/ZH/EN)",
								"JAPANESE" to "Japanese",
								"KOREAN" to "Korean",
								"CHINESE" to "Chinese",
								"LATIN" to "Latin / English",
							).forEach { (key, label) ->
								val selected = uiState.aiOcrSourceScript.equals(key, ignoreCase = true)
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = chipShape,
									border = BorderStroke(
										1.dp,
										if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.clip(chipShape)
										.clickable { viewModel.setAiOcrSourceScript(key) },
								) {
									Text(
										text = label,
										style = MaterialTheme.typography.labelMedium,
										color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
										modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
									)
								}
							}
						}
					}
					Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
						Text(
							text = "Translation Target Language",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						FlowRow(
							horizontalArrangement = Arrangement.spacedBy(6.dp),
							verticalArrangement = Arrangement.spacedBy(6.dp),
						) {
							listOf(
								"English",
								"Spanish",
								"French",
								"German",
								"Portuguese",
								"Indonesian",
								"Japanese",
								"Korean",
							).forEach { lang ->
								val selected = uiState.aiOcrTargetLanguage.equals(lang, ignoreCase = true)
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = chipShape,
									border = BorderStroke(
										1.dp,
										if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.clip(chipShape)
										.clickable { viewModel.setAiOcrTargetLanguage(lang) },
								) {
									Text(
										text = lang,
										style = MaterialTheme.typography.labelMedium,
										color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
										modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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

