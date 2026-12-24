package org.nemuri.app.ui.enhance

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.NpuHiResPolicy
import org.koitharu.kotatsu.reader.domain.NpuRamResidency
import org.nemuri.app.core.ai.AiModelRegistry
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsRowDivider
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.npuUpscalerTabContent(
	uiState: EnhanceHubUiState,
	viewModel: EnhanceHubViewModel,
) {
	item(key = "eh_tab_7", contentType = "hub_section") {
		val builtInUpscalerCount = AiModelRegistry.upscalerModels.count { it.downloadUrl != null }
		HubSectionOverline("NEURAL 2X SUPER-RESOLUTION & $builtInUpscalerCount-MODEL STUDIO")
	}

	item(key = "eh_tab_8", contentType = "hub_section") {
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

	item(key = "eh_tab_9", contentType = "hub_section") {
		SettingsGroupCard("Neural Upscaler Engine") {
			SettingsToggleRow(
				title = "Neural 2x Super-Resolution",
				subtitle = if (uiState.isNeuralUpscaleSupported) {
					"Tiled NPU / GPU / CPU ONNX & LiteRT 2x pipeline; pauses on Battery Saver"
				} else {
					"Requires 64-bit native runtime (F-Droid build uses GPU Shaders)"
				},
				checked = uiState.isNeuralUpscaleEnabled,
				enabled = uiState.isNeuralUpscaleSupported,
				onCheckedChange = viewModel::setNeuralUpscaleEnabled,
			)
			SettingsRowDivider()
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					text = "Compute Delegate",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					val chipShape = NemuriTheme.shape(10.dp)
					NeuralAccelerator.entries.forEach { accel ->
						val selected = uiState.neuralAccelerator == accel
						val shortLabel = when (accel) {
							NeuralAccelerator.AUTO -> "Auto"
							NeuralAccelerator.NPU -> "NPU"
							NeuralAccelerator.GPU -> "GPU"
							NeuralAccelerator.CPU -> "CPU"
						}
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
								.clickable(enabled = uiState.isNeuralUpscaleSupported) {
									viewModel.setNeuralAccelerator(accel)
								},
						) {
							Text(
								text = shortLabel,
								style = MaterialTheme.typography.labelMedium,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								textAlign = TextAlign.Center,
								maxLines = 1,
								modifier = Modifier.padding(vertical = 8.dp),
							)
						}
					}
				}
			}

			SettingsRowDivider()
			SettingsToggleRow(
				title = "Pre-Upscale Ahead",
				subtitle = "Silently upscale upcoming pages into 250 MB WebP cache while reading",
				checked = uiState.isNeuralPreloadEnabled,
				enabled = uiState.isNeuralUpscaleSupported,
				onCheckedChange = viewModel::setNeuralPreloadEnabled,
			)
			if (uiState.isNeuralPreloadEnabled) {
				SettingsRowDivider()
				HubLabeledChipRow(
					title = "Look-Ahead Queue",
					subtitle = "Rolling buffer pages prioritized below active page",
					options = listOf(0 to "Off", 1 to "1 pg (Default)", 2 to "2 pgs", 3 to "3 pgs"),
					selected = uiState.npuLookaheadPages,
					enabled = uiState.isNeuralUpscaleSupported,
					onSelect = viewModel::setNpuLookaheadPages,
				)
			}

			SettingsRowDivider()
			HubLabeledChipRow(
				title = "High-Res Input Policy",
				subtitle = uiState.npuHiResPolicy.description,
				options = NpuHiResPolicy.entries.map { it to it.shortLabel },
				selected = uiState.npuHiResPolicy,
				enabled = uiState.isNeuralUpscaleSupported,
				onSelect = viewModel::setNpuHiResPolicy,
			)

			SettingsRowDivider()
			HubLabeledChipRow(
				title = "Upscaler RAM Residency",
				subtitle = uiState.npuRamResidency.description,
				options = NpuRamResidency.entries.map { it to it.shortLabel },
				selected = uiState.npuRamResidency,
				enabled = uiState.isNeuralUpscaleSupported,
				onSelect = viewModel::setNpuRamResidency,
			)

			SettingsRowDivider()
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					text = "Default Model Routing (Manga vs. Color Webtoon)",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "B&W Manga Default",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
				)
				FlowRow(
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					listOf(
						"real_cugan_2x_conservative" to "Real-CUGAN 2x",
						"swin_unet_art_scan_2x" to "Swin-UNet Scan",
						"waifu2x_cunet_art_2x" to "Waifu2x CUNet",
						"span_2x_manga" to "SPAN 2x",
					).forEach { (id, label) ->
						val selected = uiState.neuralMangaDefaultModelId == id
						val shape = NemuriTheme.pillShape()
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = shape,
							border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
							modifier = Modifier
								.clip(shape)
								.clickable { viewModel.setNeuralMangaDefaultModelId(id) },
						) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelSmall,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
							)
						}
					}
				}

				Text(
					text = "Color Webtoon Default",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
					modifier = Modifier.padding(top = 4.dp),
				)
				FlowRow(
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					listOf(
						"span_2x_manga" to "SPAN 2x Color",
						"real_cugan_2x_conservative" to "Real-CUGAN 2x",
						"waifu2x_cunet_art_2x" to "Waifu2x CUNet",
					).forEach { (id, label) ->
						val selected = uiState.neuralWebtoonDefaultModelId == id
						val shape = NemuriTheme.pillShape()
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = shape,
							border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
							modifier = Modifier
								.clip(shape)
								.clickable { viewModel.setNeuralWebtoonDefaultModelId(id) },
						) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelSmall,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
							)
						}
					}
				}
			}
		}
	}

	item(key = "eh_tab_10", contentType = "hub_section") {
		val importModelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
			if (uri != null) {
				viewModel.importCustomNeuralModel(uri)
			}
		}
		val builtInCount = AiModelRegistry.upscalerModels.count { it.downloadUrl != null }
		SettingsGroupCard("Neural Upscaler Catalog ($builtInCount Built-In + Custom)") {
			val dlState = uiState.neuralDownloadState
			dlState.error?.takeIf { it.isNotBlank() }?.let { dlError ->
				Text(
					text = dlError,
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.danger,
					modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
				)
			}
			uiState.neuralCatalog.forEachIndexed { idx, item ->
				if (idx > 0) SettingsRowDivider()
				val isDownloadingThis = dlState.activeModelId == item.id
				val cardShape = NemuriTheme.shape(10.dp)
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.clickable(enabled = item.isDownloaded) {
							viewModel.selectNeuralModel(item.id)
						}
						.padding(horizontal = 14.dp, vertical = 11.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							Text(
								text = item.title,
								style = MaterialTheme.typography.titleSmall,
								color = if (item.isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f, fill = false),
							)
							if (item.isSelected && item.isDownloaded) {
								Surface(
									color = NemuriTheme.colors.tealContainer,
									shape = NemuriTheme.pillShape(),
								) {
									Text(
										text = "Active",
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.cyan,
										modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
									)
								}
							} else if (item.isRecommended) {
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
							text = "${item.sizeLabel} • ${item.subtitle}",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
						)
						if (isDownloadingThis) {
							val progress = if (dlState.totalBytes > 0L) {
								(dlState.downloadedBytes.toFloat() / dlState.totalBytes.toFloat()).coerceIn(0f, 1f)
							} else {
								null
							}
							Spacer(Modifier.size(4.dp))
							if (progress != null) {
								LinearProgressIndicator(
									progress = { progress },
									color = NemuriTheme.colors.cyan,
									trackColor = NemuriTheme.colors.border,
									modifier = Modifier.fillMaxWidth(),
								)
							} else {
								LinearProgressIndicator(
									color = NemuriTheme.colors.cyan,
									trackColor = NemuriTheme.colors.border,
									modifier = Modifier.fillMaxWidth(),
								)
							}
						}
					}

					when {
						isDownloadingThis -> {
							IconButton(onClick = viewModel::cancelNeuralDownload) {
								Icon(
									imageVector = Icons.Default.Close,
									contentDescription = "Cancel download",
									tint = NemuriTheme.colors.amber,
								)
							}
						}
						item.isDownloaded -> {
							var confirmDeleteNeural by remember(item.id) { mutableStateOf(false) }
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(2.dp),
							) {
								if (!item.isSelected) {
									TextButton(onClick = { viewModel.selectNeuralModel(item.id) }) {
										Text("Use", color = NemuriTheme.colors.cyan, style = MaterialTheme.typography.labelMedium)
									}
								} else {
									Icon(
										imageVector = Icons.Default.CheckCircle,
										contentDescription = "Active model",
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(18.dp),
									)
								}
								IconButton(onClick = { confirmDeleteNeural = true }) {
									Icon(
										imageVector = Icons.Default.Delete,
										contentDescription = "Delete model",
										tint = NemuriTheme.colors.danger,
										modifier = Modifier.size(18.dp),
									)
								}
							}
							if (confirmDeleteNeural) {
								NemuriCenteredDialog(
									title = "Delete NPU Model?",
									subtitle = "${item.sizeLabel} on disk",
									onDismiss = { confirmDeleteNeural = false },
									footer = {
										Row(
											modifier = Modifier.fillMaxWidth(),
											horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
										) {
											TextButton(onClick = { confirmDeleteNeural = false }) {
												Text("Cancel", color = NemuriTheme.colors.textMuted)
											}
											Button(
												onClick = {
													confirmDeleteNeural = false
													viewModel.deleteNeuralModel(item.id)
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
										text = "Remove \"${item.title}\" (${item.sizeLabel}) from device storage? You can re-download it anytime.",
										style = MaterialTheme.typography.bodyMedium,
										color = NemuriTheme.colors.textSecondary,
									)
								}
							}
						}
						item.isDownloadable -> {
							Surface(
								color = NemuriTheme.colors.tealContainer,
								shape = cardShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.6f)),
								modifier = Modifier
									.clip(cardShape)
									.clickable(enabled = dlState.activeModelId == null) {
										viewModel.downloadNeuralModel(item.id)
									},
							) {
								Row(
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(4.dp),
								) {
									Icon(
										imageVector = Icons.Default.Download,
										contentDescription = null,
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = "Get",
										style = MaterialTheme.typography.labelMedium,
										color = NemuriTheme.colors.cyan,
									)
								}
							}
						}
						else -> {
							Surface(
								color = NemuriTheme.colors.surfaceElevated,
								shape = cardShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.border),
								modifier = Modifier
									.clip(cardShape)
									.clickable(enabled = dlState.activeModelId == null) {
										importModelLauncher.launch(arrayOf("*/*"))
									},
							) {
								Row(
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(4.dp),
								) {
									Icon(
										imageVector = Icons.Default.FolderOpen,
										contentDescription = null,
										tint = NemuriTheme.colors.textSecondary,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = "Import",
										style = MaterialTheme.typography.labelMedium,
										color = NemuriTheme.colors.textSecondary,
									)
								}
							}
						}
					}
				}
			}
		}
	}

	item(key = "eh_tab_11", contentType = "hub_section") {
		SettingsGroupCard("WebP Disk Cache (${NemuriTuningDefaults.WEBP_CACHE_LIMIT_MB} MB Cap)") {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = "${String.format(Locale.US, "%.1f MB", uiState.neuralCacheBytes / (1024f * 1024f))} / ${NemuriTuningDefaults.WEBP_CACHE_LIMIT_MB}.0 MB",
						style = MaterialTheme.typography.titleSmall,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "Pre-upscaled WebP tiles & chapter crossover cache",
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
		}
	}
}
