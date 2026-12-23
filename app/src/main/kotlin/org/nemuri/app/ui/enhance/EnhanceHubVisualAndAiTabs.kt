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
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.material3.SliderDefaults
import org.nemuri.app.ui.components.NemuriSlider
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
import androidx.compose.ui.graphics.Color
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
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.NpuHiResPolicy
import org.koitharu.kotatsu.reader.domain.NpuRamResidency
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.nemuri.app.core.ai.AiModelRegistry
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.core.os.HapticStrength
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.reader.WideSplitMode
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.components.InlineAiUpscaleSplitPreview
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsRowDivider
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme
import java.util.Locale
import kotlin.math.roundToInt

internal fun LazyListScope.shadersAndPageTabContent(
	uiState: EnhanceHubUiState,
	viewModel: EnhanceHubViewModel,
	onExpandSplitPreview: () -> Unit,
) {
	item(key = "eh_tab_1", contentType = "hub_section") {
		HubSectionOverline("LIVE SHADER & ENHANCE WIPE PREVIEW")
	}

	item(key = "eh_tab_2", contentType = "hub_section") {
		InlineAiUpscaleSplitPreview(
			shaderConfig = ReaderShaderConfig(
				preset = uiState.readerShaderPreset,
				descreen = uiState.isReaderDescreenEnabled,
				inkLevels = uiState.isReaderInkLevelsEnabled,
				strength = uiState.readerShaderStrength,
			),
			isNeuralUpscaleEnabled = uiState.isNeuralUpscaleEnabled,
			isWarmBedtimeActive = uiState.isWarmBedtimePresetActive,
			isAmoledNightMode = uiState.isReaderAmoledNightMode,
			isAmbientGlowEnabled = uiState.isReaderAmbientGlowEnabled,
			activeDelegateBadge = uiState.activeNeuralDelegateLabel.ifBlank { "GPU" },
			previewModel = uiState.sampleCoverUrl,
			aspectRatioValue = 0.92f,
			onExpandClick = onExpandSplitPreview,
		)
	}

	item(key = "eh_tab_3", contentType = "hub_section") {
		HubSectionOverline("GPU SHADERS & VISUAL DEFAULTS")
	}

	item(key = "eh_tab_4", contentType = "hub_section") {
		SettingsGroupCard("Real-Time GPU Shaders & Levels") {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					text = "GPU Upscale Shader",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = if (UpscaleEffect.isSupported) {
						"Active pipeline: ${uiState.activeShaderLabel}"
					} else {
						"AGSL GPU shaders require Android 13+"
					},
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					val presetShape = NemuriTheme.shape(10.dp)
					listOf(
						ReaderShaderPreset.OFF to "Off",
						ReaderShaderPreset.ANIME4K to "Anime4K",
						ReaderShaderPreset.ARTCNN to "ArtCNN",
						ReaderShaderPreset.FSR_1 to "FSR 1.0",
					).forEach { (preset, shortLabel) ->
						val selected = uiState.readerShaderPreset == preset
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = presetShape,
							border = BorderStroke(
								1.dp,
								if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(presetShape)
								.clickable(enabled = UpscaleEffect.isSupported || preset == ReaderShaderPreset.OFF) {
									viewModel.setReaderShaderPreset(preset)
								},
						) {
							Text(
								text = shortLabel,
								style = MaterialTheme.typography.labelMedium,
								fontSize = 11.5.sp,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
							)
						}
					}
				}
			}

			SettingsRowDivider()
			SettingsToggleRow(
				title = "Screentone Descreen",
				subtitle = "Smooths halftone dot grids while keeping crisp manga linework",
				checked = uiState.isReaderDescreenEnabled,
				onCheckedChange = viewModel::setReaderDescreenEnabled,
				enabled = UpscaleEffect.isSupported,
			)
			SettingsRowDivider()
			SettingsToggleRow(
				title = "Crisp Ink & Paper Levels",
				subtitle = "Deepens faded blacks and cleans muddy scan backgrounds",
				checked = uiState.isReaderInkLevelsEnabled,
				onCheckedChange = viewModel::setReaderInkLevelsEnabled,
				enabled = UpscaleEffect.isSupported,
			)
			SettingsRowDivider()
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 10.dp),
			) {
				val shaderFilterActive = uiState.readerShaderPreset != ReaderShaderPreset.OFF ||
					uiState.isReaderDescreenEnabled ||
					uiState.isReaderInkLevelsEnabled
				Text(
					text = "Enhancement Intensity (${(uiState.readerShaderStrength * 100f).roundToInt()}%)",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				NemuriSlider(
					value = uiState.readerShaderStrength.coerceIn(0.3f, 1.0f),
					onValueChange = viewModel::setReaderShaderStrength,
					valueRange = 0.3f..1f,
					enabled = UpscaleEffect.isSupported && shaderFilterActive,
					colors = SliderDefaults.colors(
						thumbColor = NemuriTheme.colors.cyan,
						activeTrackColor = NemuriTheme.colors.cyan,
					),
				)
			}
			SettingsRowDivider()
			SettingsToggleRow(
				title = "True AMOLED Smart Night Mode",
				subtitle = "Pure #000000 backdrop with high-contrast ink protection in dark reading",
				checked = uiState.isReaderAmoledNightMode,
				onCheckedChange = viewModel::setReaderAmoledNightMode,
			)
			SettingsRowDivider()
			SettingsToggleRow(
				title = "Ambient Canvas Glow",
				subtitle = "Subtle edge-sampled halo behind centered manga spreads",
				checked = uiState.isReaderAmbientGlowEnabled,
				onCheckedChange = viewModel::setReaderAmbientGlowEnabled,
			)
		}
	}

	item(key = "eh_tab_5", contentType = "hub_section") {
		SettingsGroupCard("Page Stitching & Wide Spreads") {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					text = "Reader Top Status Bar",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "Chapter, page %, battery & clock display while reading",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
				val barModeShape = NemuriTheme.shape(10.dp)
				val activeBarMode = when {
					uiState.isReaderTopInfoStripEnabled -> 1
					uiState.isReaderStatusHudEnabled -> 2
					else -> 0
				}
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					listOf(
						0 to "Off",
						1 to "Top Strip",
						2 to "Floating Pill",
					).forEach { (mode, label) ->
						val selected = activeBarMode == mode
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = barModeShape,
							border = BorderStroke(
								1.dp,
								if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(barModeShape)
								.clickable { viewModel.setReaderTopBarMode(mode) },
						) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelMedium,
								fontSize = 11.5.sp,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
							)
						}
					}
				}
			}
			SettingsRowDivider()
			SettingsToggleRow(
				title = "Smart Swap",
				subtitle = "Auto-swap sliced chapters with horizontal slivers to seamless Webtoon mode",
				checked = uiState.isReaderSeamlessStitchEnabled,
				onCheckedChange = viewModel::setReaderSeamlessStitchEnabled,
			)
			SettingsRowDivider()
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					text = "Wide Landscape Page Split",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "Split wide double-page landscape scans cleanly in LTR/RTL order",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					val splitShape = NemuriTheme.shape(10.dp)
					listOf(
						WideSplitMode.OFF to "Off",
						WideSplitMode.AUTO to "Auto Split",
						WideSplitMode.MANUAL to "Manual Button",
					).forEach { (mode, label) ->
						val selected = uiState.wideSplitMode == mode
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = splitShape,
							border = BorderStroke(
								1.dp,
								if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(splitShape)
								.clickable { viewModel.setWideSplitMode(mode) },
						) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelMedium,
								fontSize = 11.5.sp,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
							)
						}
					}
				}
			}
		}
	}

	item(key = "eh_tab_6", contentType = "hub_section") {
		SettingsGroupCard("Hardware Haptics") {
			val context = LocalContext.current
			Column(
				modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					text = "Haptic Strength",
					style = MaterialTheme.typography.titleSmall,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "Drive direct hardware actuator pulses across Reader gestures, scrubber ticks, and action taps",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					val pillShape = NemuriTheme.shape(10.dp)
					HapticStrength.entries.forEach { strength ->
						val selected = uiState.hapticStrength == strength
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = pillShape,
							border = BorderStroke(
								1.dp,
								if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(pillShape)
								.clickable {
									viewModel.setHapticStrength(strength)
									NemuriHaptics.click(context, strength)
								},
						) {
							Text(
								text = strength.label,
								style = MaterialTheme.typography.labelMedium,
								fontSize = 11.5.sp,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
							)
						}
					}
				}
			}
		}
	}
}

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

@Composable
internal fun WhereWasIConfigDialog(
	uiState: EnhanceHubUiState,
	onSelectDepth: (RecapDepth) -> Unit,
	onSelectPrefetchMode: (WhereWasIPrefetchMode) -> Unit,
	onToggleShowCard: (Boolean) -> Unit,
	onToggleIncludeExcerpt: (Boolean) -> Unit,
	onDismiss: () -> Unit,
) {
	NemuriCenteredDialog(
		title = "\"Where Was I?\" Recaps",
		subtitle = "Spoiler-quarantined strictly up to your last read chapter",
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.End,
			) {
				TextButton(onClick = onDismiss) {
					Text("Done", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.Bold)
				}
			}
		},
	) {
		Text(
			text = "Default Recap Depth",
			style = MaterialTheme.typography.titleSmall,
			color = NemuriTheme.colors.textPrimary,
		)
		Text(
			text = uiState.aiRecapDepth.description,
			style = MaterialTheme.typography.bodySmall,
			color = NemuriTheme.colors.textMuted,
		)
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(top = 4.dp),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			val depthShape = NemuriTheme.shape(10.dp)
			RecapDepth.entries.forEach { depth ->
				val selected = uiState.aiRecapDepth == depth
				Surface(
					color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = depthShape,
					border = BorderStroke(
						1.dp,
						if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.weight(1f)
						.clip(depthShape)
						.clickable { onSelectDepth(depth) },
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
		HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(vertical = 8.dp))
		SettingsToggleRow(
			title = "Show Recap Card on Details",
			subtitle = "Display recap banner above chapter list",
			checked = uiState.isAiShowRecapCard,
			onCheckedChange = onToggleShowCard,
		)
		SettingsToggleRow(
			title = "Include Read Novel Excerpt",
			subtitle = "Pass a short snippet from your last read EPUB/novel chapter",
			checked = uiState.isAiIncludeNovelExcerpt,
			onCheckedChange = onToggleIncludeExcerpt,
		)
		HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(vertical = 8.dp))
		Text(
			text = "Smart Stale Auto-Prefetch",
			style = MaterialTheme.typography.titleSmall,
			color = NemuriTheme.colors.textPrimary,
		)
		Text(
			text = uiState.whereWasIPrefetchMode.description,
			style = MaterialTheme.typography.bodySmall,
			color = NemuriTheme.colors.textMuted,
		)
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(top = 6.dp),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			val modeShape = NemuriTheme.shape(10.dp)
			WhereWasIPrefetchMode.entries.forEach { policy ->
				val selected = uiState.whereWasIPrefetchMode == policy
				Surface(
					color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = modeShape,
					border = BorderStroke(
						1.dp,
						if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.fillMaxWidth()
						.clip(modeShape)
						.clickable { onSelectPrefetchMode(policy) },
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
}

@Composable
private fun <T> HubLabeledChipRow(
	title: String,
	subtitle: String,
	options: List<Pair<T, String>>,
	selected: T,
	enabled: Boolean = true,
	onSelect: (T) -> Unit,
) {
	Column(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 14.dp, vertical = 12.dp),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		Text(
			text = title,
			style = MaterialTheme.typography.titleSmall,
			color = NemuriTheme.colors.textPrimary,
		)
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			val chipShape = NemuriTheme.shape(10.dp)
			options.forEach { (value, label) ->
				val isSelected = value == selected
				Surface(
					color = if (isSelected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = chipShape,
					border = BorderStroke(
						1.dp,
						if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.weight(1f)
						.clip(chipShape)
						.clickable(enabled = enabled) { onSelect(value) },
				) {
					Text(
						text = label,
						style = MaterialTheme.typography.labelSmall,
						color = if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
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
			text = subtitle,
			style = MaterialTheme.typography.bodySmall,
			color = NemuriTheme.colors.textMuted,
		)
	}
}

@Composable
internal fun HubSectionOverline(text: String) {
	Text(
		text = text,
		style = MaterialTheme.typography.labelMedium,
		fontSize = 12.sp,
		fontWeight = FontWeight.SemiBold,
		letterSpacing = 0.8.sp,
		color = MaterialTheme.colorScheme.primary,
		modifier = Modifier.padding(top = 2.dp),
	)
}

@Composable
internal fun CloudAiEndpointsDialog(
	uiState: EnhanceHubUiState,
	onSaveGemini: (model: String, apiKeyInput: String?) -> Unit,
	onClearGeminiKey: () -> Unit,
	onSaveRemote: (url: String, model: String, bearerTokenInput: String?) -> Unit,
	onClearOpenAiKey: () -> Unit,
	onDismiss: () -> Unit,
) {
	var geminiModelDraft by rememberSaveable(uiState.geminiModel) { mutableStateOf(uiState.geminiModel) }
	var geminiKeyDraft by rememberSaveable { mutableStateOf("") }
	var geminiKeyEdited by rememberSaveable { mutableStateOf(false) }
	var showGeminiKey by rememberSaveable { mutableStateOf(false) }

	var remoteUrlDraft by rememberSaveable(uiState.remoteUrl) { mutableStateOf(uiState.remoteUrl) }
	var remoteModelDraft by rememberSaveable(uiState.remoteModel) { mutableStateOf(uiState.remoteModel) }
	var openAiKeyDraft by rememberSaveable { mutableStateOf("") }
	var openAiKeyEdited by rememberSaveable { mutableStateOf(false) }
	var showOpenAiKey by rememberSaveable { mutableStateOf(false) }

	NemuriCenteredDialog(
		title = "Cloud API & LAN Endpoints",
		subtitle = "Keys stored in Android Keystore • Zero duplication",
		onDismiss = onDismiss,
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.heightIn(max = 460.dp)
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			SettingsGroupCard("Google Gemini REST API") {
				Column(
					modifier = Modifier.padding(12.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState()),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro").forEach { preset ->
							val selected = geminiModelDraft.equals(preset, ignoreCase = true)
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shapes.pillOrSquare,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.clip(NemuriTheme.shapes.pillOrSquare)
									.clickable { geminiModelDraft = preset },
							) {
								Text(
									text = preset,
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
						label = { Text("Gemini Model ID") },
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
							Text(if (uiState.hasGeminiKey) "Gemini API Key (saved — leave blank to keep)" else "Gemini API Key (AI Studio)")
						},
						singleLine = true,
						visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
						trailingIcon = {
							IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
								Icon(
									imageVector = if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
									contentDescription = "Toggle key visibility",
								)
							}
						},
						modifier = Modifier.fillMaxWidth(),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						if (uiState.hasGeminiKey) {
							TextButton(onClick = {
								geminiKeyDraft = ""
								geminiKeyEdited = false
								onClearGeminiKey()
							}) {
								Text("Clear Key", color = NemuriTheme.colors.danger)
							}
						}
						Spacer(Modifier.weight(1f))
						Button(
							onClick = {
								onSaveGemini(geminiModelDraft, if (geminiKeyEdited) geminiKeyDraft else null)
								geminiKeyDraft = ""
								geminiKeyEdited = false
							},
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.tealContainer,
								contentColor = NemuriTheme.colors.cyan,
							),
							shape = NemuriTheme.shapes.chipShape,
						) {
							Text("Save Gemini")
						}
					}
				}
			}

			SettingsGroupCard("Ollama / OpenAI-Compatible Endpoint") {
				Column(
					modifier = Modifier.padding(12.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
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
						label = { Text("Base URL") },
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
							Text(if (uiState.hasOpenAiKey) "Bearer Token (saved — leave blank to keep)" else "Bearer Token (optional)")
						},
						singleLine = true,
						visualTransformation = if (showOpenAiKey) VisualTransformation.None else PasswordVisualTransformation(),
						trailingIcon = {
							IconButton(onClick = { showOpenAiKey = !showOpenAiKey }) {
								Icon(
									imageVector = if (showOpenAiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
									contentDescription = "Toggle token visibility",
								)
							}
						},
						modifier = Modifier.fillMaxWidth(),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						if (uiState.hasOpenAiKey) {
							TextButton(onClick = {
								openAiKeyDraft = ""
								openAiKeyEdited = false
								onClearOpenAiKey()
							}) {
								Text("Clear Key", color = NemuriTheme.colors.danger)
							}
						}
						Spacer(Modifier.weight(1f))
						Button(
							onClick = {
								onSaveRemote(
									remoteUrlDraft,
									remoteModelDraft,
									if (openAiKeyEdited) openAiKeyDraft else null,
								)
								openAiKeyDraft = ""
								openAiKeyEdited = false
							},
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.tealContainer,
								contentColor = NemuriTheme.colors.cyan,
							),
							shape = NemuriTheme.shapes.chipShape,
						) {
							Text("Save Endpoint")
						}
					}
				}
			}
		}
	}
}
