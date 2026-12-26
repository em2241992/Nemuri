package org.nemuri.app.reader.sheets

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import org.nemuri.app.ui.components.NemuriSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.reader.ReaderUiState
import org.nemuri.app.reader.ReaderViewModel
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.components.InlineAiUpscaleSplitPreview
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.resolveComputeDelegateCapability
import org.nemuri.app.ui.settings.NeuralModelUiItem
import org.nemuri.app.ui.theme.NemuriTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Dedicated Enhance & AI Upscaling modal sheet. Contains strictly visual, shader,
 * NPU super-resolution, color correction, and Live Split Compare controls.
 */
@Composable
fun ReaderEnhanceSheet(
	uiState: ReaderUiState,
	viewModel: ReaderViewModel,
	onOpenAiPreview: () -> Unit,
	onDismiss: () -> Unit,
) {
	val currentPage = uiState.pages.getOrNull(uiState.currentPageIndex)
	val isColorCorrectionActive = !uiState.colorFilter.isEmpty || uiState.colorWarmth > 0.01f
	var showColorFilterControls by rememberSaveable { mutableStateOf(isColorCorrectionActive) }
	var showNeuralModelsList by rememberSaveable { mutableStateOf(uiState.neuralDownloadState.activeModelId != null) }
	var pendingDeleteNeuralModel by remember { mutableStateOf<NeuralModelUiItem?>(null) }

	pendingDeleteNeuralModel?.let { targetModel ->
		NemuriCenteredDialog(
			title = "Delete NPU Model?",
			subtitle = "Device storage",
			onDismiss = { pendingDeleteNeuralModel = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { pendingDeleteNeuralModel = null }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							val id = targetModel.id
							pendingDeleteNeuralModel = null
							viewModel.deleteNeuralModel(id)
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
				text = "Remove \"${targetModel.title}\" (${targetModel.sizeLabel}) from device storage? You can re-download it anytime.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
	}

	val primary = MaterialTheme.colorScheme.primary
	val onPrimary = MaterialTheme.colorScheme.onPrimary
	val primaryContainer = MaterialTheme.colorScheme.primaryContainer
	val chipShape = NemuriTheme.shape(10.dp)
	val cardShape = NemuriTheme.shape(14.dp)
	val isWarmActive = uiState.colorFilter.isBookBackground || uiState.colorWarmth > 0.05f

	NemuriModalSheet(
		title = "Enhance & AI Upscaling",
		subtitle = "Neural NPU 2x • GPU Shaders & Scan Levels",
		onDismiss = onDismiss,
	) {
		Column(
			modifier = Modifier
				.verticalScroll(rememberScrollState())
				.padding(vertical = 4.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			HardwareTelemetryStrip(activeDelegateOverride = uiState.activeNeuralDelegate)

			// CARD 1: Neural NPU Upscaler
			Surface(
				color = MaterialTheme.colorScheme.surfaceContainer,
				shape = cardShape,
				border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(
					modifier = Modifier.padding(12.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
				) {
					val (_, inlineDelegateSubtitle) = remember(
						uiState.neuralAccelerator,
						uiState.activeNeuralDelegate,
						uiState.isNeuralUpscaleSupported,
					) {
						resolveComputeDelegateCapability(
							selected = uiState.neuralAccelerator,
							activeDelegateLabel = uiState.activeNeuralDelegate,
							isNeuralSupported = uiState.isNeuralUpscaleSupported,
						)
					}

					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(6.dp),
							) {
								Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = primary, modifier = Modifier.size(16.dp))
								Text("Neural 2x Super-Resolution", style = MaterialTheme.typography.labelLarge, color = primary)
							}
							Text(
								text = if (!uiState.isNeuralUpscaleSupported) {
									"Available in GitHub builds with native NPU/GPU/ONNX runtimes"
								} else {
									"${uiState.activeNeuralDelegate} • Adaptive 256/512px tiled NPU/GPU/CPU"
								},
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
						}
						Switch(
							checked = uiState.isNeuralUpscaleEnabled,
							onCheckedChange = viewModel::setNeuralUpscaleEnabled,
							enabled = uiState.isNeuralUpscaleSupported,
							colors = SwitchDefaults.colors(
								checkedThumbColor = onPrimary,
								checkedTrackColor = primary,
							),
						)
					}

					if (uiState.isNeuralUpscaleSupported) {
						Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							NeuralAccelerator.entries.forEach { accel ->
								val selected = uiState.neuralAccelerator == accel
								Surface(
									color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
									shape = chipShape,
									modifier = Modifier
										.weight(1f)
										.border(
											1.dp,
											if (selected) primary else NemuriTheme.colors.border,
											chipShape,
										)
										.clip(chipShape)
										.clickable { viewModel.setNeuralAccelerator(accel) },
								) {
									Text(
										text = when (accel) {
											NeuralAccelerator.AUTO -> "Auto"
											NeuralAccelerator.NPU -> "NPU"
											NeuralAccelerator.GPU -> "GPU"
											NeuralAccelerator.CPU -> "CPU"
										},
										style = MaterialTheme.typography.labelSmall,
										color = if (selected) primary else NemuriTheme.colors.textSecondary,
										textAlign = TextAlign.Center,
										maxLines = 1,
										modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
									)
								}
							}
						}
						Text(
							text = inlineDelegateSubtitle,
							style = MaterialTheme.typography.bodySmall,
							fontSize = 11.sp,
							color = NemuriTheme.colors.textMuted,
						)

						ReaderInlineSwitchRow(
							title = "Pre-Upscale Ahead",
							subtitle = "Background-upscale upcoming pages into WebP cache",
							checked = uiState.isNeuralPreloadEnabled,
							enabled = uiState.isNeuralUpscaleEnabled,
							onCheckedChange = viewModel::setNeuralPreloadEnabled,
						)

						val dl = uiState.neuralDownloadState
						val catalogModels = uiState.neuralCatalog.filter { it.isDownloadable || it.isDownloaded }
						val isModelsExpanded = showNeuralModelsList || dl.activeModelId != null
						val tileShape = NemuriTheme.shapes.tileShape
						Surface(
							color = NemuriTheme.colors.surfaceElevated,
							shape = tileShape,
							border = BorderStroke(1.dp, primary.copy(alpha = 0.45f)),
							modifier = Modifier
								.fillMaxWidth()
								.clip(tileShape)
								.clickable { showNeuralModelsList = !showNeuralModelsList },
						) {
							Row(
								modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = "Model Downloader (${catalogModels.size} models)",
										style = MaterialTheme.typography.labelLarge,
										color = NemuriTheme.colors.textPrimary,
									)
									Text(
										text = "Active: ${uiState.activeNeuralModelLabel}",
										style = MaterialTheme.typography.labelSmall,
										color = if (uiState.hasReadyNeuralModel) primary else NemuriTheme.colors.textMuted,
									)
								}
								Icon(
									imageVector = if (isModelsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
									contentDescription = "Toggle neural model catalog",
									tint = primary,
								)
							}
						}

						if (isModelsExpanded) {
							catalogModels.forEach { model ->
								val isDownloadingThis = dl.activeModelId == model.id
								Surface(
									color = if (model.isSelected && model.isDownloaded) {
										primaryContainer.copy(alpha = 0.35f)
									} else {
										NemuriTheme.colors.surfaceElevated
									},
									shape = NemuriTheme.shapes.chipShape,
									border = BorderStroke(
										1.dp,
										if (model.isSelected && model.isDownloaded) primary else NemuriTheme.colors.border,
									),
									modifier = Modifier.fillMaxWidth(),
								) {
									Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
										Row(
											modifier = Modifier.fillMaxWidth(),
											verticalAlignment = Alignment.CenterVertically,
											horizontalArrangement = Arrangement.SpaceBetween,
										) {
											Column(modifier = Modifier.weight(1f)) {
												Text(model.title, style = MaterialTheme.typography.labelMedium, color = NemuriTheme.colors.textPrimary)
												Text(model.subtitle, style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.textMuted)
											}
											if (model.isDownloaded) {
												Row(verticalAlignment = Alignment.CenterVertically) {
													TextButton(onClick = { viewModel.selectNeuralModel(model.id) }) {
														Text(
															text = if (model.isSelected) "Active" else "Use",
															color = if (model.isSelected) NemuriTheme.colors.healthy else primary,
														)
													}
													IconButton(onClick = { pendingDeleteNeuralModel = model }, modifier = Modifier.size(40.dp)) {
														Icon(Icons.Default.Delete, contentDescription = "Delete model", tint = NemuriTheme.colors.danger, modifier = Modifier.size(16.dp))
													}
												}
											} else if (isDownloadingThis) {
												IconButton(onClick = viewModel::cancelNeuralDownload, modifier = Modifier.size(40.dp)) {
													Icon(Icons.Default.Close, contentDescription = "Cancel", tint = NemuriTheme.colors.amber, modifier = Modifier.size(16.dp))
												}
											} else {
												TextButton(
													onClick = { viewModel.downloadNeuralModel(model.id) },
													enabled = dl.activeModelId == null,
												) {
													Icon(Icons.Default.Download, contentDescription = null, tint = primary, modifier = Modifier.size(15.dp))
													Spacer(Modifier.width(4.dp))
													Text(model.sizeLabel, color = primary)
												}
											}
										}
										if (isDownloadingThis) {
											val frac = if (dl.totalBytes > 0L) (dl.downloadedBytes.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
											LinearProgressIndicator(
												progress = { frac },
												color = primary,
												trackColor = NemuriTheme.colors.border,
												modifier = Modifier.fillMaxWidth(),
											)
										}
									}
								}
							}
						}

						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = "WebP cache: ${String.format(Locale.US, "%.1f MB / %.1f MB", uiState.neuralCacheBytes / (1024f * 1024f), NemuriTuningDefaults.WEBP_CACHE_LIMIT_MB.toFloat())}",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
							TextButton(
								onClick = viewModel::clearNeuralCache,
								enabled = uiState.neuralCacheBytes > 0L,
							) {
								Text(
									text = "Clear Upscale Cache",
									color = if (uiState.neuralCacheBytes > 0L) primary else NemuriTheme.colors.textDim,
								)
							}
						}
					}
				}
			}

			// CARD 2: GPU Shaders & Scan Levels
			Surface(
				color = MaterialTheme.colorScheme.surfaceContainer,
				shape = cardShape,
				border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(
					modifier = Modifier.padding(12.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Text(
						text = "Universal GPU Shaders" + if (!UpscaleEffect.isSupported) " (Requires Android 13+)" else "",
						style = MaterialTheme.typography.labelLarge,
						color = primary,
					)
					if (uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel && uiState.shaderConfig.preset != ReaderShaderPreset.OFF) {
						Text(
							text = "Auto-bypassed on NPU 2x pages (applies to raw / >1400px pages only to avoid double-upscaling lag)",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
					Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
						ReaderShaderPreset.entries.chunked(2).forEach { rowPresets ->
							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								rowPresets.forEach { preset ->
									val selected = uiState.shaderConfig.preset == preset
									Surface(
										color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
										shape = chipShape,
										modifier = Modifier
											.weight(1f)
											.border(
												1.dp,
												if (selected) primary else NemuriTheme.colors.border,
												chipShape,
											)
											.clip(chipShape)
											.clickable(enabled = UpscaleEffect.isSupported || preset == ReaderShaderPreset.OFF) {
												viewModel.setShaderPreset(preset)
											},
									) {
										Text(
											text = preset.label,
											style = MaterialTheme.typography.labelSmall,
											color = if (selected) primary else NemuriTheme.colors.textSecondary,
											textAlign = TextAlign.Center,
											maxLines = 1,
											modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
										)
									}
								}
							}
						}
					}

					ReaderInlineSwitchRow(
						title = "Halftone Moiré Descreen",
						subtitle = "Smooths halftone dot noise while keeping ink sharp",
						checked = uiState.shaderConfig.descreen,
						enabled = UpscaleEffect.isSupported,
						onCheckedChange = viewModel::setShaderDescreen,
					)
					ReaderInlineSwitchRow(
						title = "Ink Contrast Levels",
						subtitle = "Deepens faded blacks & cleans muddy scan paper",
						checked = uiState.shaderConfig.inkLevels,
						enabled = UpscaleEffect.isSupported,
						onCheckedChange = viewModel::setShaderInkLevels,
					)
					ReaderInlineSwitchRow(
						title = "Bedtime Warm Contrast",
						subtitle = "Applies soft warm paper tint + glare-free contrast boost",
						checked = isWarmActive,
						onCheckedChange = viewModel::applyBedtimeWarmPreset,
					)
					Text(
						text = "Enhancement Intensity (${(uiState.shaderConfig.strength * 100f).roundToInt()}%)",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textMuted,
					)
					NemuriSlider(
						value = uiState.shaderConfig.strength,
						onValueChange = viewModel::setShaderStrength,
						valueRange = 0.3f..1.0f,
						enabled = UpscaleEffect.isSupported && uiState.shaderConfig.isActive,
						colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
					)
					ReaderInlineSwitchRow(
						title = "True AMOLED Smart Night Mode",
						subtitle = "Pure #000000 backdrop with glare-reduced dark contrast",
						checked = uiState.isAmoledNightMode,
						onCheckedChange = viewModel::setAmoledNightMode,
					)
					ReaderInlineSwitchRow(
						title = "Ambient Canvas Glow",
						subtitle = "Subtle cover-sampled halo behind centered spreads",
						checked = uiState.isAmbientGlowEnabled,
						onCheckedChange = viewModel::setAmbientGlowEnabled,
					)

					HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

					val filterToggleShape = NemuriTheme.shapes.chipShape
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = filterToggleShape,
						border = BorderStroke(
							1.dp,
							if (isColorCorrectionActive || showColorFilterControls) primary else NemuriTheme.colors.border,
						),
						modifier = Modifier
							.fillMaxWidth()
							.clip(filterToggleShape)
							.clickable { showColorFilterControls = !showColorFilterControls },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.SpaceBetween,
						) {
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								Icon(Icons.Default.Palette, contentDescription = null, tint = primary, modifier = Modifier.size(16.dp))
								Column {
									Text(
										text = "Color Correction & Image Filter",
										style = MaterialTheme.typography.labelLarge,
										color = NemuriTheme.colors.textPrimary,
									)
									if (uiState.hasPerMangaColorFilter || isColorCorrectionActive) {
										Text(
											text = if (uiState.hasPerMangaColorFilter) "Saved for this title" else "Global default",
											style = MaterialTheme.typography.labelSmall,
											color = if (uiState.hasPerMangaColorFilter) primary else NemuriTheme.colors.textMuted,
										)
									}
								}
							}
							Icon(
								imageVector = if (showColorFilterControls) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
								contentDescription = "Toggle color filter",
								tint = primary,
							)
						}
					}

					if (showColorFilterControls) {
						val cf = uiState.colorFilter
						if (isColorCorrectionActive) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.End,
							) {
								Text(
									text = "Reset",
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.Bold,
									color = NemuriTheme.colors.amber,
									modifier = Modifier
										.clip(NemuriTheme.shape(6.dp))
										.clickable(onClick = viewModel::resetColorFilter)
										.padding(horizontal = 6.dp, vertical = 2.dp),
								)
							}
						}
						Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
							Text("Brightness", style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textPrimary)
							Text("${(cf.brightness * 100f).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = primary)
						}
						NemuriSlider(
							value = cf.brightness,
							onValueChange = { viewModel.setColorFilter(cf.copy(brightness = it)) },
							valueRange = -0.5f..0.5f,
							colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
						)
						Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
							Text("Contrast", style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textPrimary)
							Text("${(cf.contrast * 100f).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = primary)
						}
						NemuriSlider(
							value = cf.contrast,
							onValueChange = { viewModel.setColorFilter(cf.copy(contrast = it)) },
							valueRange = -0.5f..0.8f,
							colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
						)
						Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
							Text("Warmth / Sepia", style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textPrimary)
							Text("${(uiState.colorWarmth * 100f).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = primary)
						}
						NemuriSlider(
							value = uiState.colorWarmth,
							onValueChange = viewModel::setColorWarmth,
							valueRange = 0f..1f,
							colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
						)
						Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
							listOf(
								Triple("Grayscale", cf.isGrayscale) { viewModel.setColorFilter(cf.copy(isGrayscale = !cf.isGrayscale)) },
								Triple("Invert", cf.isInverted) { viewModel.setColorFilter(cf.copy(isInverted = !cf.isInverted)) },
							).forEach { (label, active, toggle) ->
								val presetShape = NemuriTheme.shapes.chipShape
								Surface(
									color = if (active) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.card,
									shape = presetShape,
									border = BorderStroke(1.dp, if (active) primary else NemuriTheme.colors.border),
									modifier = Modifier
										.weight(1f)
										.clip(presetShape)
										.clickable(onClick = toggle),
								) {
									Text(
										text = label,
										style = MaterialTheme.typography.labelSmall,
										fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
										color = if (active) primary else NemuriTheme.colors.textSecondary,
										textAlign = TextAlign.Center,
										maxLines = 1,
										modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
									)
								}
							}
						}
					}
				}
			}

			// CARD 3: Live Split Compare
			Surface(
				color = MaterialTheme.colorScheme.surfaceContainer,
				shape = cardShape,
				border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(
					modifier = Modifier.padding(12.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Text(
						text = "Live Split Compare",
						style = MaterialTheme.typography.labelLarge,
						color = primary,
					)

					var inlineRawUri by remember(currentPage?.id) { mutableStateOf<Uri?>(null) }
					var inlineEnhancedUri by remember(currentPage?.id, uiState.neuralRevision) { mutableStateOf<Uri?>(null) }
					var isUpscalingPreview by remember(currentPage?.id, uiState.neuralRevision) { mutableStateOf(false) }
					LaunchedEffect(currentPage?.id, uiState.neuralRevision, uiState.isNeuralUpscaleEnabled, uiState.hasReadyNeuralModel) {
						if (currentPage != null) {
							inlineRawUri = viewModel.loadRawPageImage(currentPage).getOrNull()?.first
							if (uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel) {
								isUpscalingPreview = true
								inlineEnhancedUri = try {
									viewModel.loadPageImage(currentPage, false).getOrNull()?.first
								} finally {
									isUpscalingPreview = false
								}
							} else {
								isUpscalingPreview = false
								inlineEnhancedUri = null
							}
						} else {
							isUpscalingPreview = false
							inlineRawUri = null
							inlineEnhancedUri = null
						}
					}
					val (inlineDelegateBadge, _) = remember(
						uiState.neuralAccelerator,
						uiState.activeNeuralDelegate,
						uiState.isNeuralUpscaleSupported,
					) {
						resolveComputeDelegateCapability(
							selected = uiState.neuralAccelerator,
							activeDelegateLabel = uiState.activeNeuralDelegate,
							isNeuralSupported = uiState.isNeuralUpscaleSupported,
						)
					}

					Box(modifier = Modifier.fillMaxWidth()) {
						InlineAiUpscaleSplitPreview(
							shaderConfig = uiState.shaderConfig,
							isNeuralUpscaleEnabled = uiState.isNeuralUpscaleEnabled,
							isWarmBedtimeActive = isWarmActive,
							isAmoledNightMode = uiState.isAmoledNightMode,
							isAmbientGlowEnabled = uiState.isAmbientGlowEnabled,
							activeDelegateBadge = inlineDelegateBadge,
							previewUri = inlineRawUri,
							enhancedPreviewUri = inlineEnhancedUri,
							previewModel = currentPage?.toMangaPage(),
							aspectRatioValue = 1.05f,
							onExpandClick = onOpenAiPreview,
						)
						if (isUpscalingPreview) {
							Surface(
								color = NemuriTheme.colors.dock.copy(alpha = 0.90f),
								shape = NemuriTheme.pillShape(),
								border = BorderStroke(1.dp, primary.copy(alpha = 0.55f)),
								modifier = Modifier
									.align(Alignment.TopEnd)
									.padding(10.dp),
							) {
								Row(
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(6.dp),
								) {
									CircularProgressIndicator(
										color = primary,
										strokeWidth = 2.dp,
										modifier = Modifier.size(12.dp),
									)
									Text(
										text = "Upscaling 2x…",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textPrimary,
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
