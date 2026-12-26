package org.nemuri.app.ui.enhance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import org.nemuri.app.ui.components.NemuriSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.nemuri.app.core.os.HapticStrength
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.reader.WideSplitMode
import org.nemuri.app.ui.components.InlineAiUpscaleSplitPreview
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsRowDivider
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme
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
				Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
					val presetShape = NemuriTheme.shape(10.dp)
					val presetRows = listOf(
						listOf(
							ReaderShaderPreset.OFF to "Off",
							ReaderShaderPreset.ANIME4K to "Anime4K",
							ReaderShaderPreset.ARTCNN to "ArtCNN",
						),
						listOf(
							ReaderShaderPreset.FSR_1 to "AMD FSR 1.0",
							ReaderShaderPreset.SGSR_1 to "Qualcomm SGSR 1.0",
						),
					)
					presetRows.forEach { rowItems ->
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							rowItems.forEach { (preset, shortLabel) ->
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
			SettingsRowDivider()
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.clickable(onClick = viewModel::resetVisualDefaults)
					.padding(horizontal = 14.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.Center,
			) {
				Text(
					text = "Reset Visual Defaults",
					style = MaterialTheme.typography.labelLarge,
					color = NemuriTheme.colors.cyan,
				)
			}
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
