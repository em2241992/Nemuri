package org.nemuri.app.ui.enhance

import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.LocalLlmAccelerator
import org.koitharu.kotatsu.ai.domain.LocalLlmRamResidency
import org.koitharu.kotatsu.ai.domain.NanoAvailability
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.WhereWasIPrefetchMode
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsRowDivider
import org.nemuri.app.ui.settings.SettingsScaffold
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(
	onBack: () -> Unit,
	viewModel: AiSettingsViewModel = viewModel(),
) {
	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val context = LocalContext.current

	var remoteUrlDraft by remember { mutableStateOf(state.remoteUrl) }
	var remoteModelDraft by remember { mutableStateOf(state.remoteModel) }
	var openAiKeyDraft by remember { mutableStateOf("") }
	var openAiKeyEdited by remember { mutableStateOf(false) }
	var showOpenAiKey by remember { mutableStateOf(false) }

	var geminiModelDraft by remember { mutableStateOf(state.geminiModel) }
	var geminiKeyDraft by remember { mutableStateOf("") }
	var geminiKeyEdited by remember { mutableStateOf(false) }
	var showGeminiKey by remember { mutableStateOf(false) }

	LaunchedEffect(state.remoteUrl, state.remoteModel, state.geminiModel) {
		remoteUrlDraft = state.remoteUrl
		remoteModelDraft = state.remoteModel
		geminiModelDraft = state.geminiModel
	}

	val importModelLauncher = rememberLauncherForActivityResult(
		contract = ActivityResultContracts.OpenDocument(),
	) { uri ->
		if (uri != null) {
			viewModel.importLocalModelUri(uri)
		}
	}

	val activeAiDelegateLabel = remember(
		state.aiMode,
		state.nanoAvailability,
		state.localAccelerator,
		state.localCatalog,
		state.isLocalModelLoadedInRam,
		state.hasGeminiKey,
		state.geminiModel,
		state.remoteUrl,
		state.remoteModel,
	) {
		when (state.aiMode) {
			AiMode.OFF -> "Idle: AI Disabled"
			AiMode.GEMINI_NANO -> if (state.nanoAvailability == NanoAvailability.AVAILABLE) {
				"Active: Gemini Nano (AICore NPU)"
			} else {
				"Idle: Gemini Nano (${state.nanoAvailability.label})"
			}
			AiMode.LOCAL_MODEL -> {
				val ramSuffix = if (state.isLocalModelLoadedInRam) " • In RAM" else ""
				"Active: Local (${state.localAccelerator.shortLabel}$ramSuffix)"
			}
			AiMode.GEMINI_API -> "Active: Cloud Gemini (${state.geminiModel})"
			AiMode.REMOTE_OPENAI -> {
				val lower = state.remoteUrl.lowercase()
				val endpointKind = if (":11434" in lower || "ollama" in lower) "LAN Ollama" else "Remote OpenAI"
				"Active: $endpointKind (${state.remoteModel})"
			}
			AiMode.AUTO -> when {
				state.nanoAvailability == NanoAvailability.AVAILABLE -> "Active: Gemini Nano (AICore NPU)"
				state.localCatalog.any { it.isSelected && it.isDownloaded } ->
					"Active: Local (${state.localAccelerator.shortLabel})"
				state.hasGeminiKey -> "Active: Cloud Gemini (${state.geminiModel})"
				else -> "Active: Auto AI Router"
			}
		}
	}

	SettingsScaffold(
		title = "AI Engine & Recaps",
		subtitle = "Pluggable on-device, LAN Ollama, or Cloud API",
		onBack = onBack,
	) {
		LazyColumn(
			modifier = Modifier.fillMaxSize(),
			contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			item {
				HardwareTelemetryStrip(
					activeDelegateOverride = activeAiDelegateLabel,
				)
			}

			item {
				SettingsGroupCard("Routing Mode") {
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Text(
							text = when (state.aiMode) {
								AiMode.OFF -> "AI calls and recap badges are disabled cleanly (Reading Trail remains local)."
								AiMode.AUTO -> "Priority: Gemini Nano (AICore NPU) → Local (NPU/GPU/CPU) → Gemini API / Ollama LAN → Local Reading Trail."
								AiMode.GEMINI_NANO -> "Pinned to on-device Gemini Nano via Android AICore NPU."
								AiMode.LOCAL_MODEL -> "Pinned to your downloaded or imported local model on NPU, GPU, or CPU (auto-unloads after 60s idle)."
								AiMode.REMOTE_OPENAI -> "Pinned to your configured Ollama, LM Studio, or OpenAI-compatible endpoint."
								AiMode.GEMINI_API -> "Pinned to Google Gemini REST API using your encrypted key."
							},
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
						val isCloudOrLan = state.aiMode == AiMode.GEMINI_API || state.aiMode == AiMode.REMOTE_OPENAI
						FlowRow(
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							listOf(
								Triple("Auto", state.aiMode == AiMode.AUTO) { viewModel.setAiMode(AiMode.AUTO) },
								Triple("Gemini Nano", state.aiMode == AiMode.GEMINI_NANO) { viewModel.setAiMode(AiMode.GEMINI_NANO) },
								Triple("Local (NPU/GPU/CPU)", state.aiMode == AiMode.LOCAL_MODEL) { viewModel.setAiMode(AiMode.LOCAL_MODEL) },
								Triple("Cloud / LAN", isCloudOrLan) {
									viewModel.setAiMode(if (state.hasGeminiKey) AiMode.GEMINI_API else AiMode.REMOTE_OPENAI)
								},
								Triple("Off", state.aiMode == AiMode.OFF) { viewModel.setAiMode(AiMode.OFF) },
							).forEach { (label, selected, onSelect) ->
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.shapes.pillOrSquare,
									border = BorderStroke(
										1.dp,
										if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.clip(NemuriTheme.shapes.pillOrSquare)
										.clickable(onClick = onSelect),
								) {
									Row(
										modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(4.dp),
									) {
										if (selected) {
											Icon(Icons.Default.Check, contentDescription = null, tint = NemuriTheme.colors.cyan, modifier = Modifier.size(14.dp))
										}
										Text(
											text = label,
											style = MaterialTheme.typography.labelMedium,
											color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										)
									}
								}
							}
						}
						if (isCloudOrLan) {
							Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
								listOf(AiMode.GEMINI_API, AiMode.REMOTE_OPENAI).forEach { cloudMode ->
									val selected = state.aiMode == cloudMode
									Surface(
										color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
										shape = NemuriTheme.shapes.pillOrSquare,
										border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
										modifier = Modifier
											.clip(NemuriTheme.shapes.pillOrSquare)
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
					}
				}
			}

			item {
				SettingsGroupCard("Gemini Nano (On-Device AICore)") {
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = state.nanoAvailability.label,
									style = MaterialTheme.typography.titleSmall,
									color = when (state.nanoAvailability) {
										NanoAvailability.AVAILABLE -> NemuriTheme.colors.healthy
										NanoAvailability.DOWNLOADABLE, NanoAvailability.DOWNLOADING -> NemuriTheme.colors.cyan
										NanoAvailability.AICORE_INSTALLED_RESTRICTED -> NemuriTheme.colors.amber
										NanoAvailability.UNAVAILABLE -> NemuriTheme.colors.textMuted
									},
								)
								Text(
									text = when {
										state.isDownloadingNano -> "Downloading weights (${state.nanoDownloadedMb} MB)…"
										state.nanoDiagnosticMessage.isNotBlank() -> state.nanoDiagnosticMessage
										else -> "Checking AICore readiness…"
									},
									style = MaterialTheme.typography.bodySmall,
									color = when (state.nanoAvailability) {
										NanoAvailability.AICORE_INSTALLED_RESTRICTED -> NemuriTheme.colors.amber
										else -> NemuriTheme.colors.textMuted
									},
								)
							}
							IconButton(
								onClick = { viewModel.refreshNanoStatus(forceRefresh = true) },
								enabled = !state.isCheckingNano && !state.isDownloadingNano,
							) {
								if (state.isCheckingNano) {
									CircularProgressIndicator(color = NemuriTheme.colors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
								} else {
									Icon(Icons.Default.Refresh, contentDescription = "Recheck AICore", tint = NemuriTheme.colors.cyan)
								}
							}
						}
						if ((state.nanoAvailability == NanoAvailability.AICORE_INSTALLED_RESTRICTED ||
								(state.nanoAvailability == NanoAvailability.UNAVAILABLE && state.isLocalRuntimeSupported)) &&
							!state.isCheckingNano
						) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								OutlinedButton(
									onClick = {
										runCatching {
											context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
										}
									},
									border = BorderStroke(
										1.dp,
										if (state.nanoAvailability == NanoAvailability.AICORE_INSTALLED_RESTRICTED) {
											NemuriTheme.colors.amber.copy(alpha = 0.65f)
										} else {
											NemuriTheme.colors.border
										},
									),
									modifier = Modifier.weight(1f),
								) {
									Text(
										text = "Open Developer Options",
										style = MaterialTheme.typography.labelMedium,
										color = if (state.nanoAvailability == NanoAvailability.AICORE_INSTALLED_RESTRICTED) {
											NemuriTheme.colors.amber
										} else {
											NemuriTheme.colors.textSecondary
										},
									)
								}
								OutlinedButton(
									onClick = {
										val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.aicore"))
										val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.aicore"))
										runCatching { context.startActivity(marketIntent) }
											.onFailure { runCatching { context.startActivity(webIntent) } }
									},
									border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
									modifier = Modifier.weight(1f),
								) {
									Text("Update AICore", style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.cyan)
								}
							}
						}
						if (state.nanoAvailability == NanoAvailability.DOWNLOADABLE) {
							Button(
								onClick = viewModel::downloadNanoModel,
								enabled = !state.isDownloadingNano,
								colors = ButtonDefaults.buttonColors(containerColor = NemuriTheme.colors.cyan, contentColor = NemuriTheme.colors.onCyan),
								shape = NemuriTheme.shapes.chipShape,
								modifier = Modifier.fillMaxWidth(),
							) {
								Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
								Spacer(Modifier.width(8.dp))
								Text("Download Gemini Nano Model")
							}
						}
					}
				}
			}

			item {
				SettingsGroupCard("Local (NPU/GPU/CPU)") {
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = if (state.isLocalRuntimeSupported) {
										"On-Device Local LLM Runtime Ready"
									} else {
										"Requires 64-bit GitHub build"
									},
									style = MaterialTheme.typography.titleSmall,
									color = if (state.isLocalRuntimeSupported) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textMuted,
								)
								Text(
									text = "LiteRT (.litertlm/.task) & GGUF weights stay out of APK (${state.localTotalDiskMb} MB on disk) • ${state.localLlmRamResidency.shortLabel}.",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
							if (state.isLocalModelLoadedInRam) {
								Surface(
									color = NemuriTheme.colors.healthy.copy(alpha = 0.16f),
									shape = NemuriTheme.shapes.pillOrSquare,
									modifier = Modifier
										.clip(NemuriTheme.shapes.pillOrSquare)
										.clickable { viewModel.unloadLocalModelFromRam() },
								) {
									Row(
										modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(4.dp),
									) {
										Icon(Icons.Default.Memory, contentDescription = null, tint = NemuriTheme.colors.healthy, modifier = Modifier.size(14.dp))
										Text("In RAM • Unload", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.healthy)
									}
								}
							}
						}

						if (state.isLocalRuntimeSupported) {
							Text("Local LLM Compute Delegate", style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.textSecondary)
							Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
								LocalLlmAccelerator.entries.forEach { accel ->
									val selected = state.localAccelerator == accel
									Surface(
										color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
										shape = NemuriTheme.shapes.chipShape,
										border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
										modifier = Modifier
											.weight(1f)
											.clip(NemuriTheme.shapes.chipShape)
											.clickable { viewModel.setLocalAccelerator(accel) },
									) {
										Text(
											text = accel.shortLabel,
											style = MaterialTheme.typography.labelMedium,
											color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
											textAlign = TextAlign.Center,
											maxLines = 1,
											modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
										)
									}
								}
							}
							if (state.localDelegateStatus.isNotBlank()) {
								Text(
									text = state.localDelegateStatus,
									style = MaterialTheme.typography.bodySmall,
									color = if (state.localDelegateStatus.contains("NPU", ignoreCase = true) ||
										state.localDelegateStatus.contains("bridged", ignoreCase = true)
									) {
										NemuriTheme.colors.cyan
									} else {
										NemuriTheme.colors.textMuted
									},
								)
							}
							Text("Local Text LLM RAM Residency", style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.textSecondary)
							Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
								LocalLlmRamResidency.entries.forEach { residency ->
									val selected = state.localLlmRamResidency == residency
									Surface(
										color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
										shape = NemuriTheme.shapes.chipShape,
										border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
										modifier = Modifier
											.weight(1f)
											.clip(NemuriTheme.shapes.chipShape)
											.clickable { viewModel.setLocalLlmRamResidency(residency) },
									) {
										Text(
											text = residency.shortLabel,
											style = MaterialTheme.typography.labelSmall,
											color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
											textAlign = TextAlign.Center,
											maxLines = 2,
											modifier = Modifier
												.fillMaxWidth()
												.padding(vertical = 8.dp, horizontal = 4.dp),
										)
									}
								}
							}
							Text(
								text = state.localLlmRamResidency.description,
								style = MaterialTheme.typography.bodySmall,
								color = NemuriTheme.colors.textMuted,
							)

							val dl = state.localDownloadState
							OutlinedButton(
								onClick = { importModelLauncher.launch(arrayOf("*/*")) },
								enabled = dl.activeModelId == null,
								border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.65f)),
								shape = NemuriTheme.shapes.tileShape,
								modifier = Modifier.fillMaxWidth(),
							) {
								Icon(
									imageVector = Icons.Default.FolderOpen,
									contentDescription = null,
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(17.dp),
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
												text = if (state.hasHuggingFaceToken) {
													"Saved in encrypted Keystore (used only on huggingface.co)"
												} else {
													"Only needed for gated HuggingFace repositories"
												},
												style = MaterialTheme.typography.bodySmall,
												color = if (state.hasHuggingFaceToken) NemuriTheme.colors.healthy else NemuriTheme.colors.textMuted,
											)
										}
										TextButton(onClick = { showHfTokenEditor = !showHfTokenEditor }) {
											Text(
												text = if (showHfTokenEditor) "Hide" else if (state.hasHuggingFaceToken) "Update" else "Add",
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
											if (state.hasHuggingFaceToken) {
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
							state.localCatalog.forEach { item ->
								val isDownloadingThis = dl.activeModelId == item.id
								Surface(
									color = if (item.isSelected && item.isDownloaded) {
										NemuriTheme.colors.tealContainer.copy(alpha = 0.55f)
									} else {
										NemuriTheme.colors.surfaceElevated
									},
									shape = NemuriTheme.shapes.tileShape,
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
											Column(modifier = Modifier.weight(1f)) {
												Row(
													verticalAlignment = Alignment.CenterVertically,
													horizontalArrangement = Arrangement.spacedBy(6.dp),
												) {
													Text(
														text = item.title,
														style = MaterialTheme.typography.labelLarge,
														color = NemuriTheme.colors.textPrimary,
														modifier = Modifier.weight(1f, fill = false),
														maxLines = 1,
														overflow = TextOverflow.Ellipsis,
													)
													Surface(
														color = if (item.hardwareBadge.contains("NPU")) {
															NemuriTheme.colors.tealContainer
														} else {
															NemuriTheme.colors.card
														},
														shape = NemuriTheme.shapes.pillOrSquare,
														border = BorderStroke(
															1.dp,
															if (item.hardwareBadge.contains("NPU")) NemuriTheme.colors.cyan.copy(alpha = 0.55f) else NemuriTheme.colors.border,
														),
													) {
														Text(
															text = item.hardwareBadge,
															style = MaterialTheme.typography.labelSmall,
															color = if (item.hardwareBadge.contains("NPU")) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
															modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
														)
													}
													if (item.supportsVision) {
														Surface(
															color = NemuriTheme.colors.tealContainer.copy(alpha = 0.7f),
															shape = NemuriTheme.shapes.pillOrSquare,
														) {
															Text(
																text = "VISION",
																style = MaterialTheme.typography.labelSmall,
																color = NemuriTheme.colors.cyan,
																modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
															)
														}
													}
													if (item.isRecommended) {
														Surface(
															color = NemuriTheme.colors.healthy.copy(alpha = 0.16f),
															shape = NemuriTheme.shapes.pillOrSquare,
														) {
															Text(
																text = "Recommended",
																style = MaterialTheme.typography.labelSmall,
																color = NemuriTheme.colors.healthy,
																modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
															)
														}
													}
												}
												Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textMuted)
											}
											if (item.isDownloaded) {
												Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
															)
														}
													}
													IconButton(onClick = { viewModel.deleteLocalModel(item.id) }, modifier = Modifier.size(32.dp)) {
														Icon(Icons.Default.Delete, contentDescription = "Delete model", tint = NemuriTheme.colors.danger, modifier = Modifier.size(18.dp))
													}
												}
											} else if (isDownloadingThis) {
												IconButton(onClick = viewModel::cancelLocalDownload, modifier = Modifier.size(32.dp)) {
													Icon(Icons.Default.Close, contentDescription = "Cancel download", tint = NemuriTheme.colors.amber, modifier = Modifier.size(18.dp))
												}
											} else if (item.isDownloadable) {
												OutlinedButton(
													onClick = { viewModel.downloadLocalModel(item.id) },
													enabled = dl.activeModelId == null,
													border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.6f)),
												) {
													Icon(Icons.Default.Download, contentDescription = null, tint = NemuriTheme.colors.cyan, modifier = Modifier.size(16.dp))
													Spacer(Modifier.width(4.dp))
													Text("${item.sizeMb} MB", color = NemuriTheme.colors.cyan)
												}
											} else {
												OutlinedButton(
													onClick = { importModelLauncher.launch(arrayOf("*/*")) },
													enabled = dl.activeModelId == null,
													border = BorderStroke(1.dp, NemuriTheme.colors.border),
												) {
													Icon(Icons.Default.FolderOpen, contentDescription = null, tint = NemuriTheme.colors.textSecondary, modifier = Modifier.size(16.dp))
													Spacer(Modifier.width(4.dp))
													Text("Import", color = NemuriTheme.colors.textSecondary)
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
											Text(
												text = "Downloading ${dl.downloadedBytes / (1024L * 1024L)} / ${dl.totalBytes / (1024L * 1024L)} MB…",
												style = MaterialTheme.typography.labelSmall,
												color = NemuriTheme.colors.cyan,
											)
										}
									}
								}
							}
						}
					}
				}
			}

			item {
				SettingsGroupCard("Ollama / OpenAI-Compatible Endpoint") {
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.horizontalScroll(rememberScrollState()),
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							listOf(
								Triple("Ollama Local", "http://127.0.0.1:11434/v1", "qwen3:4b"),
								Triple("LM Studio", "http://192.168.1.10:1234/v1", "local-model"),
								Triple("OpenRouter", "https://openrouter.ai/api/v1", "google/gemini-2.5-flash"),
								Triple("OpenAI", "https://api.openai.com/v1", "gpt-4.1-mini"),
								Triple("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
							).forEach { (label, presetUrl, presetModel) ->
								Surface(
									color = NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.shapes.pillOrSquare,
									border = BorderStroke(1.dp, NemuriTheme.colors.border),
									modifier = Modifier
										.clip(NemuriTheme.shapes.pillOrSquare)
										.clickable {
											remoteUrlDraft = presetUrl
											remoteModelDraft = presetModel
										},
								) {
									Text(
										text = label,
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.cyan,
										modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
									)
								}
							}
						}
						OutlinedTextField(
							value = remoteUrlDraft,
							onValueChange = { remoteUrlDraft = it },
							label = { Text("Base URL (HTTP LAN/localhost supported)") },
							singleLine = true,
							modifier = Modifier.fillMaxWidth(),
						)
						OutlinedTextField(
							value = remoteModelDraft,
							onValueChange = { remoteModelDraft = it },
							label = { Text("Model Name") },
							singleLine = true,
							modifier = Modifier.fillMaxWidth(),
						)
						OutlinedTextField(
							value = openAiKeyDraft,
							onValueChange = {
								openAiKeyDraft = it
								openAiKeyEdited = true
							},
							label = {
								Text(if (state.hasOpenAiKey) "Bearer Token (stored encrypted — leave blank to keep)" else "Bearer Token (optional for Ollama)")
							},
							singleLine = true,
							visualTransformation = if (showOpenAiKey) VisualTransformation.None else PasswordVisualTransformation(),
							trailingIcon = {
								IconButton(onClick = { showOpenAiKey = !showOpenAiKey }) {
									Icon(
										if (showOpenAiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
										contentDescription = "Toggle token visibility",
									)
								}
							},
							modifier = Modifier.fillMaxWidth(),
						)
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							if (state.hasOpenAiKey) {
								TextButton(onClick = {
									openAiKeyDraft = ""
									openAiKeyEdited = false
									viewModel.clearOpenAiApiKey()
								}) {
									Text("Clear Key", color = NemuriTheme.colors.danger)
								}
							}
							Spacer(Modifier.weight(1f))
							Button(
								onClick = {
									viewModel.saveRemoteConfig(
										url = remoteUrlDraft,
										model = remoteModelDraft,
										bearerTokenInput = if (openAiKeyEdited) openAiKeyDraft else null,
									)
									openAiKeyDraft = ""
									openAiKeyEdited = false
								},
								colors = ButtonDefaults.buttonColors(containerColor = NemuriTheme.colors.tealContainer, contentColor = NemuriTheme.colors.cyan),
								shape = NemuriTheme.shapes.chipShape,
							) {
								Text("Save Endpoint")
							}
						}
					}
				}
			}

			item {
				SettingsGroupCard("Google Gemini REST API (Encrypted)") {
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.horizontalScroll(rememberScrollState()),
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							listOf(
								"gemini-2.5-flash",
								"gemini-2.5-flash-lite",
								"gemini-2.5-pro",
							).forEach { presetGemini ->
								val selected = geminiModelDraft.equals(presetGemini, ignoreCase = true)
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.shapes.pillOrSquare,
									border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
									modifier = Modifier
										.clip(NemuriTheme.shapes.pillOrSquare)
										.clickable { geminiModelDraft = presetGemini },
								) {
									Text(
										text = presetGemini,
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.cyan,
										modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
									)
								}
							}
						}
						OutlinedTextField(
							value = geminiModelDraft,
							onValueChange = { geminiModelDraft = it },
							label = { Text("Gemini Model ID (e.g. gemini-2.5-flash)") },
							singleLine = true,
							modifier = Modifier.fillMaxWidth(),
						)
						OutlinedTextField(
							value = geminiKeyDraft,
							onValueChange = {
								geminiKeyDraft = it
								geminiKeyEdited = true
							},
							label = {
								Text(if (state.hasGeminiKey) "Gemini API Key (encrypted in Keystore)" else "Gemini API Key (AI Studio)")
							},
							singleLine = true,
							visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
							trailingIcon = {
								IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
									Icon(
										if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
										contentDescription = "Toggle key visibility",
									)
								}
							},
							modifier = Modifier.fillMaxWidth(),
						)
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							if (state.hasGeminiKey) {
								TextButton(onClick = {
									geminiKeyDraft = ""
									geminiKeyEdited = false
									viewModel.clearGeminiApiKey()
								}) {
									Text("Clear Key", color = NemuriTheme.colors.danger)
								}
							}
							Spacer(Modifier.weight(1f))
							Button(
								onClick = {
									viewModel.saveGeminiConfig(
										model = geminiModelDraft,
										apiKeyInput = if (geminiKeyEdited) geminiKeyDraft else null,
									)
									geminiKeyDraft = ""
									geminiKeyEdited = false
								},
								colors = ButtonDefaults.buttonColors(containerColor = NemuriTheme.colors.tealContainer, contentColor = NemuriTheme.colors.cyan),
								shape = NemuriTheme.shapes.chipShape,
							) {
								Text("Save Key")
							}
						}
					}
					SettingsRowDivider()
					SettingsToggleRow(
						title = "Flash Zero-Thinking Fast Mode",
						subtitle = "Injects thinkingBudget = 0 on Gemini Flash / Flash-Lite for lower Text & Vision latency",
						checked = state.geminiZeroThinkingEnabled,
						onCheckedChange = viewModel::setGeminiZeroThinkingEnabled,
					)
				}
			}

			item {
				SettingsGroupCard("Connection Diagnostics") {
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Button(
								onClick = viewModel::testActiveBackend,
								enabled = !state.isTestingConnection,
								colors = ButtonDefaults.buttonColors(containerColor = NemuriTheme.colors.cyan, contentColor = NemuriTheme.colors.onCyan),
								shape = NemuriTheme.shapes.chipShape,
								modifier = Modifier.weight(1f),
							) {
								if (state.isTestingConnection) {
									CircularProgressIndicator(color = NemuriTheme.colors.onCyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
									Spacer(Modifier.width(8.dp))
									Text("Testing (up to 90s cold start)…")
								} else {
									Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
									Spacer(Modifier.width(8.dp))
									Text("Test Active AI Backend")
								}
							}
							if (state.isTestingConnection) {
								OutlinedButton(
									onClick = viewModel::cancelActiveBackendTest,
									border = BorderStroke(1.dp, NemuriTheme.colors.danger.copy(alpha = 0.7f)),
									shape = NemuriTheme.shapes.chipShape,
								) {
									Text("Cancel", color = NemuriTheme.colors.danger)
								}
							}
						}
						state.testResult?.let { res ->
							Surface(
								color = if (res.ok) NemuriTheme.colors.healthy.copy(alpha = 0.14f) else NemuriTheme.colors.danger.copy(alpha = 0.14f),
								shape = NemuriTheme.shapes.chipShape,
								border = BorderStroke(1.dp, if (res.ok) NemuriTheme.colors.healthy.copy(alpha = 0.5f) else NemuriTheme.colors.danger.copy(alpha = 0.5f)),
								modifier = Modifier.fillMaxWidth(),
							) {
								Row(
									modifier = Modifier.padding(10.dp),
									horizontalArrangement = Arrangement.spacedBy(8.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									Icon(
										imageVector = if (res.ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
										contentDescription = null,
										tint = if (res.ok) NemuriTheme.colors.healthy else NemuriTheme.colors.danger,
										modifier = Modifier.size(18.dp),
									)
									Column(modifier = Modifier.weight(1f)) {
										Text(res.engineName, style = MaterialTheme.typography.labelLarge, color = NemuriTheme.colors.textPrimary)
										Text(res.message, style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textSecondary)
									}
								}
							}
						}
					}
				}
			}

			item {
				SettingsGroupCard("Where Was I? & Privacy") {
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Text(
							text = "Default Recap Depth",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = state.recapDepth.description,
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							RecapDepth.entries.forEach { depth ->
								val selected = state.recapDepth == depth
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.shapes.chipShape,
									border = BorderStroke(
										1.dp,
										if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.weight(1f)
										.clip(NemuriTheme.shapes.chipShape)
										.clickable { viewModel.setRecapDepth(depth) },
								) {
									Row(
										modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
										horizontalArrangement = Arrangement.Center,
										verticalAlignment = Alignment.CenterVertically,
									) {
										if (selected) {
											Icon(
												imageVector = Icons.Default.Check,
												contentDescription = null,
												tint = NemuriTheme.colors.cyan,
												modifier = Modifier.size(14.dp),
											)
											Spacer(Modifier.width(4.dp))
										}
										Text(
											text = depth.shortLabel,
											style = MaterialTheme.typography.labelLarge,
											color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										)
									}
								}
							}
						}
					}
					SettingsRowDivider()
					Column(
						modifier = Modifier.padding(14.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Text(
							text = "Smart Stale Auto-Prefetch",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = state.whereWasIPrefetchMode.description,
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
						Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
							WhereWasIPrefetchMode.entries.forEach { policy ->
								val selected = state.whereWasIPrefetchMode == policy
								Surface(
									color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.shapes.chipShape,
									border = BorderStroke(
										1.dp,
										if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
									),
									modifier = Modifier
										.fillMaxWidth()
										.clip(NemuriTheme.shapes.chipShape)
										.clickable { viewModel.setWhereWasIPrefetchMode(policy) },
								) {
									Row(
										modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(6.dp),
									) {
										if (selected) {
											Icon(
												imageVector = Icons.Default.Check,
												contentDescription = null,
												tint = NemuriTheme.colors.cyan,
												modifier = Modifier.size(14.dp),
											)
										}
										Text(
											text = policy.shortLabel,
											style = MaterialTheme.typography.labelLarge,
											color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										)
									}
								}
							}
						}
					}
					SettingsRowDivider()
					SettingsToggleRow(
						title = "Show Recap Card on Details",
						subtitle = "Strictly spoiler-quarantined up to your current read chapter",
						checked = state.showRecapCard,
						onCheckedChange = viewModel::setShowRecapCard,
					)
					SettingsRowDivider()
					SettingsToggleRow(
						title = "Include Read Novel Excerpt",
						subtitle = "Pass a short snippet from your last read chapter for richer novel recaps",
						checked = state.includeNovelExcerpt,
						onCheckedChange = viewModel::setIncludeNovelExcerpt,
					)
					SettingsRowDivider()
					OutlinedButton(
						onClick = viewModel::clearAllCachedRecaps,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier
							.fillMaxWidth()
							.padding(12.dp),
					) {
						Icon(Icons.Default.ClearAll, contentDescription = null, tint = NemuriTheme.colors.textSecondary, modifier = Modifier.size(18.dp))
						Spacer(Modifier.width(8.dp))
						Text("Clear Cached Recaps", color = NemuriTheme.colors.textSecondary)
					}
				}
			}
		}
	}
}
