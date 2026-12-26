package org.nemuri.app.reader.sheets

import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import org.nemuri.app.ui.components.NemuriSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.koitharu.kotatsu.core.prefs.SelectionMenuStyle
import org.nemuri.app.core.os.HapticStrength
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.reader.ReaderUiState
import org.nemuri.app.reader.ReaderViewModel
import org.nemuri.app.reader.WideSplitMode
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.theme.NemuriTheme
import kotlin.math.roundToInt

/**
 * Dedicated Tools & Style modal sheet. Owns reading mode, navigation, 3x3 Quick Actions grid,
 * wide-page split / spread controls, and Novel/EPUB typography (only when `isTextMode == true`).
 */
@Composable
fun ReaderToolsSheet(
	uiState: ReaderUiState,
	viewModel: ReaderViewModel,
	isLandscape: Boolean,
	isOrientationLocked: Boolean,
	onToggleManualRotate: () -> Unit,
	onResetAutoRotate: () -> Unit,
	onAutoScrollStarted: () -> Unit,
	onOpenWhereWasI: () -> Unit = {},
	onOpenOcrLens: () -> Unit = {},
	onDismiss: () -> Unit,
) {
	val context = LocalContext.current
	var showAdvancedLayoutControls by rememberSaveable { mutableStateOf(false) }
	val isVisualDiagram = uiState.selectionMenuStyle == SelectionMenuStyle.VISUAL_DIAGRAM
	val currentPage = uiState.pages.getOrNull(uiState.currentPageIndex)
	val primary = MaterialTheme.colorScheme.primary
	val primaryContainer = MaterialTheme.colorScheme.primaryContainer

	NemuriModalSheet(
		title = if (uiState.isTextMode) "Typography & Reader" else "Reader & Tools",
		subtitle = if (uiState.isTextMode) {
			uiState.chapterTitle
		} else {
			"${uiState.readerMode.name.lowercase().replaceFirstChar { it.uppercase() }} • ${uiState.scrubberEdge.label}"
		},
		onDismiss = onDismiss,
	) {
		Column(
			modifier = Modifier
				.verticalScroll(rememberScrollState())
				.padding(vertical = 4.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			if (!uiState.isTextMode) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "READING MODE",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.Bold,
							color = primary,
						)
						Text(
							text = "Remembered for this manga",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
					val pillShape = NemuriTheme.shapes.pillOrSquare
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = pillShape,
						border = BorderStroke(1.dp, primary.copy(alpha = 0.45f)),
						modifier = Modifier
							.clip(pillShape)
							.clickable {
								val next = if (isVisualDiagram) {
									SelectionMenuStyle.COMPACT_LIST
								} else {
									SelectionMenuStyle.VISUAL_DIAGRAM
								}
								viewModel.setSelectionMenuStyle(next)
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(5.dp),
						) {
							Icon(
								imageVector = if (isVisualDiagram) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
								contentDescription = "Toggle menu style",
								tint = primary,
								modifier = Modifier.size(14.dp),
							)
							Text(
								text = if (isVisualDiagram) "Visual ↔ Compact" else "Compact ↔ Visual",
								style = MaterialTheme.typography.labelSmall,
								fontWeight = FontWeight.SemiBold,
								color = primary,
							)
						}
					}
				}

				val modeEntries = listOf(
					ReaderMode.STANDARD to "Standard",
					ReaderMode.REVERSED to "R-to-L",
					ReaderMode.VERTICAL to "Vertical",
					ReaderMode.WEBTOON to "Webtoon",
				)
				if (isVisualDiagram) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						modeEntries.forEach { (mode, label) ->
							val selected = uiState.readerMode == mode
							val modeShape = NemuriTheme.shapes.tileShape
							Surface(
								color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
								shape = modeShape,
								border = BorderStroke(
									width = if (selected) 1.5.dp else 1.dp,
									color = if (selected) primary else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.weight(1f)
									.clip(modeShape)
									.clickable { viewModel.setReaderMode(mode) },
							) {
								Column(
									modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
									horizontalAlignment = Alignment.CenterHorizontally,
									verticalArrangement = Arrangement.spacedBy(6.dp),
								) {
									ReaderModeDiagramCanvas(
										mode = mode,
										selected = selected,
										modifier = Modifier.size(width = 44.dp, height = 34.dp),
									)
									Text(
										text = label,
										style = MaterialTheme.typography.labelSmall,
										fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
										color = if (selected) primary else NemuriTheme.colors.textSecondary,
										maxLines = 1,
									)
								}
							}
						}
					}
				} else {
					Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
						listOf(
							ReaderMode.STANDARD to "Left to Right (Paged)",
							ReaderMode.REVERSED to "Right to Left (Manga)",
							ReaderMode.VERTICAL to "Vertical (Paged)",
							ReaderMode.WEBTOON to "Webtoon (Continuous)",
						).forEach { (mode, label) ->
							ReaderCompactChoiceRow(
								label = label,
								selected = uiState.readerMode == mode,
								onClick = { viewModel.setReaderMode(mode) },
							)
						}
					}
				}
			} else {
				Text("PAPER THEME & TYPOGRAPHY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = primary)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf(
						"system" to "Night",
						"black" to "AMOLED",
						"gray" to "Sepia",
						"white" to "Light",
					).forEach { (key, label) ->
						val selected = uiState.epubTheme == key
						val optionShape = NemuriTheme.shapes.chipShape
						Surface(
							color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
							shape = optionShape,
							modifier = Modifier
								.weight(1f)
								.border(
									1.dp,
									if (selected) primary else NemuriTheme.colors.border,
									optionShape,
								)
								.clip(optionShape)
								.clickable { viewModel.setEpubTheme(key) },
						) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelMedium,
								color = if (selected) primary else NemuriTheme.colors.textSecondary,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 8.dp),
							)
						}
					}
				}
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf(
						"serif" to "Serif",
						"sans-serif" to "Sans",
						"monospace" to "Mono",
					).forEach { (key, label) ->
						val selected = uiState.epubFontFamily == key
						val fontShape = NemuriTheme.shapes.chipShape
						Surface(
							color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
							shape = fontShape,
							modifier = Modifier
								.weight(1f)
								.border(
									1.dp,
									if (selected) primary else NemuriTheme.colors.border,
									fontShape,
								)
								.clip(fontShape)
								.clickable { viewModel.setEpubFontFamily(key) },
						) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelMedium,
								color = if (selected) primary else NemuriTheme.colors.textSecondary,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 8.dp),
							)
						}
					}
				}
				Text("Font Size (${uiState.epubFontSize}%)", style = MaterialTheme.typography.labelLarge, color = NemuriTheme.colors.textMuted)
				NemuriSlider(
					value = uiState.epubFontSize.toFloat(),
					onValueChange = { viewModel.setEpubFontSize(it.roundToInt()) },
					valueRange = 70f..200f,
					colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
				)
				Text("Line Spacing (${uiState.epubLineHeight}%)", style = MaterialTheme.typography.labelLarge, color = NemuriTheme.colors.textMuted)
				NemuriSlider(
					value = uiState.epubLineHeight.toFloat(),
					onValueChange = { viewModel.setEpubLineHeight(it.roundToInt()) },
					valueRange = 110f..230f,
					colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
				)
				Text("Margins (${uiState.epubHorizontalPadding} dp)", style = MaterialTheme.typography.labelLarge, color = NemuriTheme.colors.textMuted)
				NemuriSlider(
					value = uiState.epubHorizontalPadding.toFloat(),
					onValueChange = { viewModel.setEpubHorizontalPadding(it.roundToInt()) },
					valueRange = 8f..56f,
					colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
				)
			}

			HorizontalDivider(color = NemuriTheme.colors.border)

			// Symmetrical 3x3 Quick Actions Grid (9 tiles)
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Text(
					text = "QUICK ACTIONS",
					style = MaterialTheme.typography.labelMedium,
					fontSize = 12.sp,
					fontWeight = FontWeight.SemiBold,
					letterSpacing = 0.8.sp,
					color = primary,
				)
				if (isOrientationLocked) {
					Text(
						text = "Unlock Auto-Rotate",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.amber,
						modifier = Modifier
							.clip(NemuriTheme.shape(6.dp))
							.clickable(onClick = onResetAutoRotate)
							.padding(horizontal = 6.dp, vertical = 2.dp),
					)
				}
			}

			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				// Row 1: Bookmark | Auto-Scroll | Save Page
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					ReaderQuickActionTile(
						icon = if (uiState.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
						label = if (uiState.isBookmarked) "Bookmarked" else "Bookmark",
						subtitle = if (uiState.isBookmarked) "Tap to remove" else "Add marker",
						highlighted = uiState.isBookmarked,
						highlightTint = NemuriTheme.colors.amber,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							viewModel.toggleBookmark()
						},
						modifier = Modifier.weight(1f),
					)
					ReaderQuickActionTile(
						icon = Icons.Default.SlowMotionVideo,
						label = "Auto-Scroll",
						subtitle = if (uiState.isAutoScrollEnabled) "Active" else "Play pill",
						highlighted = uiState.isAutoScrollEnabled,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							val turningOn = !uiState.isAutoScrollEnabled
							viewModel.toggleAutoScroll()
							if (turningOn) onAutoScrollStarted()
						},
						modifier = Modifier.weight(1f),
					)
					ReaderQuickActionTile(
						icon = Icons.Default.Download,
						label = "Save Page",
						subtitle = "To Gallery",
						enabled = !uiState.isTextMode && currentPage != null,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							viewModel.savePageToGallery(currentPage)
							onDismiss()
						},
						modifier = Modifier.weight(1f),
					)
				}
				// Row 2: Share Page | Rotate Screen | Where Was I?
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					ReaderQuickActionTile(
						icon = Icons.Default.Share,
						label = "Share Page",
						subtitle = "Send image",
						enabled = !uiState.isTextMode && currentPage != null,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							viewModel.sharePage(currentPage) { chooser ->
								runCatching { context.startActivity(chooser) }
							}
							onDismiss()
						},
						modifier = Modifier.weight(1f),
					)
					ReaderQuickActionTile(
						icon = Icons.Default.ScreenRotation,
						label = "Rotate Screen",
						subtitle = when {
							isOrientationLocked && isLandscape -> "Locked Landscape"
							isOrientationLocked -> "Locked Portrait"
							isLandscape -> "To Portrait"
							else -> "To Landscape"
						},
						highlighted = isOrientationLocked,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							onToggleManualRotate()
						},
						modifier = Modifier.weight(1f),
					)
					ReaderQuickActionTile(
						icon = Icons.Rounded.Bookmark,
						label = "Where Was I?",
						subtitle = "Recap & Codex",
						enabled = uiState.isRecapCardEnabled || uiState.isCharacterCodexEnabled,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							onOpenWhereWasI()
							onDismiss()
						},
						modifier = Modifier.weight(1f),
					)
				}
				// Row 3: OCR & SFX Lens | Smart Swap | Status HUD
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					ReaderQuickActionTile(
						icon = Icons.Default.Translate,
						label = "OCR & SFX Lens",
						subtitle = if (uiState.isOcrLensActive) "Active" else "Spot & page",
						highlighted = uiState.isOcrLensActive || uiState.isFullPageTranslateVisible,
						enabled = !uiState.isTextMode && uiState.isOcrLensEnabled,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							onOpenOcrLens()
							onDismiss()
						},
						modifier = Modifier.weight(1f),
					)
					ReaderQuickActionTile(
						icon = Icons.Default.AutoFixHigh,
						label = "Smart Swap",
						subtitle = if (uiState.isSeamlessStitchEnabled) "Auto-swap on" else "Off",
						highlighted = uiState.isSeamlessStitchEnabled,
						enabled = !uiState.isTextMode,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							viewModel.setSeamlessStitchEnabled(!uiState.isSeamlessStitchEnabled)
						},
						modifier = Modifier.weight(1f),
					)
					ReaderQuickActionTile(
						icon = Icons.Default.Speed,
						label = "HUD",
						subtitle = when {
							uiState.isTopInfoStripEnabled -> "Top strip"
							uiState.isStatusHudEnabled -> "Floating pill"
							else -> "Off"
						},
						highlighted = uiState.isTopInfoStripEnabled || uiState.isStatusHudEnabled,
						onClick = {
							NemuriHaptics.click(context, uiState.hapticStrength)
							viewModel.cycleTopStatusBarMode()
						},
						modifier = Modifier.weight(1f),
					)
				}
			}

			HorizontalDivider(color = NemuriTheme.colors.border)

			Text(
				text = "QUICK READER TOGGLES",
				style = MaterialTheme.typography.labelSmall,
				fontWeight = FontWeight.Bold,
				color = primary,
			)
			Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text("Screen Brightness", style = MaterialTheme.typography.bodyMedium, color = NemuriTheme.colors.textPrimary)
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						val manualBrightness = uiState.screenBrightnessOverride
						Text(
							text = if (manualBrightness == null) "System Auto" else "${(manualBrightness * 100f).roundToInt()}%",
							style = MaterialTheme.typography.labelLarge,
							color = primary,
						)
						if (manualBrightness != null) {
							val chipShape = NemuriTheme.shapes.chipShape
							Surface(
								color = NemuriTheme.colors.surfaceElevated,
								shape = chipShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.border),
								modifier = Modifier
									.clip(chipShape)
									.clickable { viewModel.setScreenBrightnessOverride(null) },
							) {
								Text(
									text = "Auto",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
								)
							}
						}
					}
				}
				val autoFallbackBrightness = remember(context) {
					val raw = runCatching {
						Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 64)
					}.getOrDefault(64)
					(raw / 255f).coerceIn(0.05f, 1.0f)
				}
				NemuriSlider(
					value = uiState.screenBrightnessOverride ?: autoFallbackBrightness,
					onValueChange = { viewModel.setScreenBrightnessOverride(it) },
					valueRange = 0.02f..1.0f,
					colors = SliderDefaults.colors(
						thumbColor = primary,
						activeTrackColor = primary,
						inactiveTrackColor = NemuriTheme.colors.border,
					),
				)
			}
			ReaderInlineSwitchRow(
				title = "Keep Screen On",
				subtitle = "Prevent device sleep while reading",
				checked = uiState.keepScreenOn,
				onCheckedChange = viewModel::setKeepScreenOn,
			)
			ReaderInlineSwitchRow(
				title = "Volume Keys Navigation",
				subtitle = "Turn pages or scroll using hardware volume buttons",
				checked = uiState.volumeButtonsEnabled,
				onCheckedChange = viewModel::setVolumeButtonsEnabled,
			)
			Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
				Text(
					text = "Haptic Strength",
					style = MaterialTheme.typography.labelLarge,
					color = NemuriTheme.colors.textPrimary,
				)
				Text(
					text = "Hardware tactile pulse on chapter transitions, scrubber ticks, and gestures",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
				)
			}
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(bottom = 4.dp),
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				val strengthShape = NemuriTheme.shape(10.dp)
				HapticStrength.entries.forEach { strength ->
					val selected = uiState.hapticStrength == strength
					Surface(
						color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
						shape = strengthShape,
						border = BorderStroke(
							1.dp,
							if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
						),
						modifier = Modifier
							.weight(1f)
							.clip(strengthShape)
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
							textAlign = TextAlign.Center,
							modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
						)
					}
				}
			}
			if (!uiState.isTextMode) {
				ReaderInlineSwitchRow(
					title = "Show Page Numbers",
					subtitle = "Display subtle corner page indicator when HUD is hidden",
					checked = uiState.showPageNumbers,
					onCheckedChange = viewModel::setShowPageNumbers,
				)
				ReaderInlineSwitchRow(
					title = "Show Zoom Buttons (⊕ / ⊖)",
					subtitle = "Show floating zoom-in and zoom-out capsule in the lower-right margin",
					checked = uiState.isZoomButtonsEnabled,
					onCheckedChange = viewModel::setZoomButtonsEnabled,
				)
			}

			Text(
				text = "4-SIDE SCRUBBER EDGE (LONG-PRESS SCRUBBER TO DRAG)",
				style = MaterialTheme.typography.labelSmall,
				color = primary,
			)
			if (isVisualDiagram && !uiState.isTextMode) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					ReaderScrubberEdge.entries.forEach { edge ->
						val selected = uiState.scrubberEdge == edge
						val shortName = when (edge) {
							ReaderScrubberEdge.RIGHT -> "Right"
							ReaderScrubberEdge.LEFT -> "Left"
							ReaderScrubberEdge.BOTTOM -> "Bottom"
							ReaderScrubberEdge.TOP -> "Top"
						}
						val edgeShape = NemuriTheme.shapes.tileShape
						Surface(
							color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
							shape = edgeShape,
							border = BorderStroke(
								width = if (selected) 1.5.dp else 1.dp,
								color = if (selected) primary else NemuriTheme.colors.border,
							),
							modifier = Modifier
								.weight(1f)
								.clip(edgeShape)
								.clickable { viewModel.setScrubberEdge(edge) },
						) {
							Column(
								modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
								verticalArrangement = Arrangement.spacedBy(5.dp),
							) {
								ScrubberEdgeDiagramCanvas(
									edge = edge,
									selected = selected,
									modifier = Modifier.size(width = 30.dp, height = 34.dp),
								)
								Text(
									text = shortName,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) primary else NemuriTheme.colors.textSecondary,
									maxLines = 1,
								)
							}
						}
					}
				}
			} else {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					ReaderScrubberEdge.entries.forEach { edge ->
						val selected = uiState.scrubberEdge == edge
						val edgePillShape = NemuriTheme.shapes.chipShape
						Surface(
							color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
							shape = edgePillShape,
							border = BorderStroke(1.dp, if (selected) primary else NemuriTheme.colors.border),
							modifier = Modifier
								.weight(1f)
								.clip(edgePillShape)
								.clickable { viewModel.setScrubberEdge(edge) },
						) {
							Text(
								text = edge.name.lowercase().replaceFirstChar { it.uppercase() },
								style = MaterialTheme.typography.labelSmall,
								color = if (selected) primary else NemuriTheme.colors.textSecondary,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 8.dp),
							)
						}
					}
				}
			}

			if (!uiState.isTextMode) {
				val isWebtoonMode = uiState.readerMode == ReaderMode.WEBTOON
				if (!isWebtoonMode) {
					Text(
						text = "FIT WIDE LANDSCAPE PAGES",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = primary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						WideSplitMode.entries.forEach { splitMode ->
							val selected = uiState.wideSplitMode == splitMode
							val shape = NemuriTheme.shape(10.dp)
							Surface(
								color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
								shape = shape,
								border = BorderStroke(1.dp, if (selected) primary else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(shape)
									.clickable { viewModel.setWideSplitMode(splitMode) },
							) {
								Text(
									text = splitMode.label,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
									color = if (selected) primary else NemuriTheme.colors.textSecondary,
									textAlign = TextAlign.Center,
									maxLines = 1,
									modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
								)
							}
						}
					}
				}

				val advancedCardShape = NemuriTheme.shapes.tileShape
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = advancedCardShape,
					border = BorderStroke(1.dp, NemuriTheme.colors.border),
					modifier = Modifier
						.fillMaxWidth()
						.clip(advancedCardShape)
						.clickable { showAdvancedLayoutControls = !showAdvancedLayoutControls },
				) {
					Row(
						modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text(
								text = if (isWebtoonMode) {
									"Tap Zones, Webtoon Margins & Gaps"
								} else {
									"Tap Zones, Smart Zoom & Two-Page Spreads"
								},
								style = MaterialTheme.typography.labelLarge,
								color = NemuriTheme.colors.textPrimary,
							)
							Text(
								text = if (isWebtoonMode) {
									"${uiState.tapZoneMode.label} • Zoom-out ${uiState.defaultWebtoonZoomOutPercent}%"
								} else {
									uiState.tapZoneMode.label
								},
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
						}
						Icon(
							imageVector = if (showAdvancedLayoutControls) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
							contentDescription = "Expand layout options",
							tint = primary,
						)
					}
				}

				if (showAdvancedLayoutControls) {
					Text(
						text = "TAP-ZONE LAYOUT",
						style = MaterialTheme.typography.labelSmall,
						color = primary,
					)
					if (isVisualDiagram) {
						Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
							ReaderTapZoneMode.entries.chunked(2).forEach { rowModes ->
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.spacedBy(8.dp),
								) {
									rowModes.forEach { tz ->
										val selected = uiState.tapZoneMode == tz
										val tzShape = NemuriTheme.shapes.tileShape
										Surface(
											color = if (selected) primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
											shape = tzShape,
											border = BorderStroke(
												width = if (selected) 1.5.dp else 1.dp,
												color = if (selected) primary else NemuriTheme.colors.border,
											),
											modifier = Modifier
												.weight(1f)
												.clip(tzShape)
												.clickable { viewModel.setTapZoneMode(tz) },
										) {
											Row(
												modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
												verticalAlignment = Alignment.CenterVertically,
												horizontalArrangement = Arrangement.spacedBy(10.dp),
											) {
												TapZoneDiagramCanvas(
													mode = tz,
													selected = selected,
													modifier = Modifier.size(width = 30.dp, height = 38.dp),
												)
												Text(
													text = tz.label,
													style = MaterialTheme.typography.labelMedium,
													fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
													color = if (selected) primary else NemuriTheme.colors.textPrimary,
													maxLines = 1,
												)
											}
										}
									}
								}
							}
							Text(
								text = uiState.tapZoneMode.description,
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
						}
					} else {
						Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
							ReaderTapZoneMode.entries.forEach { tz ->
								ReaderCompactChoiceRow(
									label = "${tz.label} — ${tz.description}",
									selected = uiState.tapZoneMode == tz,
									onClick = { viewModel.setTapZoneMode(tz) },
								)
							}
						}
					}

					ReaderInlineSwitchRow(
						title = "Smart Double-Tap Fill Zoom",
						subtitle = "Snaps pillarboxed/stitched pages edge-to-edge or 2x focal zoom",
						checked = uiState.isDoubleTapSmartZoom,
						onCheckedChange = viewModel::setDoubleTapSmartZoom,
					)
					if (isWebtoonMode) {
						Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
							Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
								Text("Default Webtoon Zoom-Out", style = MaterialTheme.typography.bodyMedium, color = NemuriTheme.colors.textPrimary)
								Text("${uiState.defaultWebtoonZoomOutPercent}%", style = MaterialTheme.typography.labelLarge, color = primary)
							}
							NemuriSlider(
								value = uiState.defaultWebtoonZoomOutPercent.toFloat(),
								onValueChange = { viewModel.setDefaultWebtoonZoomOutPercent(it.roundToInt()) },
								valueRange = 0f..50f,
								colors = SliderDefaults.colors(
									thumbColor = primary,
									activeTrackColor = primary,
									inactiveTrackColor = NemuriTheme.colors.border,
								),
							)
						}
						ReaderInlineSwitchRow(
							title = "Webtoon Panel Gaps",
							subtitle = "Add 12dp breathing room between vertical webtoon blocks",
							checked = uiState.isWebtoonGapsEnabled,
							onCheckedChange = viewModel::setWebtoonGapsEnabled,
						)
					} else {
						ReaderInlineSwitchRow(
							title = "Two-Page in Landscape",
							subtitle = "Pair portrait pages into spreads automatically in landscape",
							checked = uiState.isDoubleOnLandscape,
							onCheckedChange = viewModel::setDoubleOnLandscape,
						)
						ReaderInlineSwitchRow(
							title = "Foldable Auto Two-Page",
							subtitle = "Pair portrait pages automatically on unfolded inner screens",
							checked = uiState.isDoubleOnFoldable,
							onCheckedChange = viewModel::setDoubleOnFoldable,
						)
						ReaderInlineSwitchRow(
							title = "Force Two-Page Spread",
							subtitle = "Enable side-by-side spreads regardless of screen orientation",
							checked = uiState.isManualDoublePageEnabled,
							onCheckedChange = viewModel::setManualDoublePageEnabled,
						)
						ReaderInlineSwitchRow(
							title = "Shift Cover Page",
							subtitle = "Keep first chapter page solo so two-page spreads align accurately",
							checked = uiState.isDoublePageShiftCover,
							onCheckedChange = viewModel::setDoublePageShiftCover,
						)
						Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
							Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
								Text("Spread Sensitivity", style = MaterialTheme.typography.bodyMedium, color = NemuriTheme.colors.textPrimary)
								Text("${(uiState.doublePagesSensitivity * 100f).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = primary)
							}
							NemuriSlider(
								value = uiState.doublePagesSensitivity,
								onValueChange = viewModel::setDoublePagesSensitivity,
								valueRange = 0f..1f,
								colors = SliderDefaults.colors(
									thumbColor = primary,
									activeTrackColor = primary,
									inactiveTrackColor = NemuriTheme.colors.border,
								),
							)
						}
					}
				}
			}
		}
	}
}
