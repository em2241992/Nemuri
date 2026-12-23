package org.nemuri.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.material.color.DynamicColors
import org.koitharu.kotatsu.core.model.ContentWarning
import org.koitharu.kotatsu.core.network.DoHProvider
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.koitharu.kotatsu.core.prefs.CoverAspectRatio
import org.koitharu.kotatsu.core.prefs.DetailsUiMode
import org.koitharu.kotatsu.core.prefs.DownloadFormat
import org.koitharu.kotatsu.core.prefs.GridGutterDensity
import org.koitharu.kotatsu.core.prefs.MangaCardStyle
import org.koitharu.kotatsu.core.prefs.NavLabelVisibility
import org.koitharu.kotatsu.core.prefs.QuickScrollButtonsMode
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.koitharu.kotatsu.core.prefs.ScreenshotsPolicy
import org.koitharu.kotatsu.core.prefs.SelectionMenuStyle
import org.koitharu.kotatsu.core.prefs.TrackerCheckInterval
import org.koitharu.kotatsu.core.prefs.TrackerDownloadStrategy
import org.koitharu.kotatsu.core.prefs.TriStateOption
import org.koitharu.kotatsu.local.data.CacheDir
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.nemuri.app.BuildConfig
import org.nemuri.app.navigation.SettingsSection
import org.nemuri.app.ui.components.AiUpscalePreviewSheet
import org.nemuri.app.ui.components.CornerSafeCoverProgressBar
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.components.NonWrappingBadgeText
import org.nemuri.app.ui.components.cornerSafeBadgeInset
import org.nemuri.app.ui.components.cornerSafeBottomPadding
import org.nemuri.app.ui.components.cornerSafeHorizontalPadding
import org.nemuri.app.ui.components.resolveComputeDelegateCapability
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriSpatialSpring
import org.nemuri.app.ui.theme.paletteDisplayName
import org.nemuri.app.ui.theme.palettePreviewSwatch
import java.net.Proxy
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPaletteSettingsScreen(
	viewModel: SettingsViewModel,
	onBack: () -> Unit,
) {
	val context = LocalContext.current
	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val systemDark = isSystemInDarkTheme()
	val effectiveDark = when (state.themeMode) {
		AppCompatDelegate.MODE_NIGHT_NO -> false
		AppCompatDelegate.MODE_NIGHT_YES -> true
		else -> systemDark
	}
	val signaturePersonas = remember {
		ColorScheme.signaturePersonas.filter {
			it != ColorScheme.EXPRESSIVE || DynamicColors.isDynamicColorAvailable()
		}
	}
	val classicAccents = remember { ColorScheme.classicAccents }

	SettingsLazyPage(
		title = SettingsSection.COLOR_PALETTE.title,
		onBack = onBack,
	) {
		item {
			SettingsGroupCard(
				title = paletteDisplayName(state.colorScheme),
			) {
				AppearanceLivePreview(state = state)
				Text(
					text = org.nemuri.app.ui.theme.paletteTagline(state.colorScheme),
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
					modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
				)
			}
		}

		item {
			SettingsGroupCard("Signature & Persona Themes (${signaturePersonas.size})") {
				FlowRow(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					signaturePersonas.forEach { scheme ->
						val swatch = remember(scheme, effectiveDark, state.isAmoled) {
							palettePreviewSwatch(
								scheme = scheme,
								isDark = effectiveDark,
								amoled = state.isAmoled,
								context = context,
							)
						}
						ThemeSwatchChip(
							label = paletteDisplayName(scheme),
							swatch = swatch,
							selected = state.colorScheme == scheme,
							onClick = { viewModel.setColorScheme(scheme) },
						)
					}
				}
			}
		}

		item {
			SettingsGroupCard("Classic Accent Palettes (${classicAccents.size})") {
				FlowRow(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					classicAccents.forEach { scheme ->
						val swatch = remember(scheme, effectiveDark, state.isAmoled) {
							palettePreviewSwatch(
								scheme = scheme,
								isDark = effectiveDark,
								amoled = state.isAmoled,
								context = context,
							)
						}
						ThemeSwatchChip(
							label = paletteDisplayName(scheme),
							swatch = swatch,
							selected = state.colorScheme == scheme,
							onClick = { viewModel.setColorScheme(scheme) },
						)
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsScreen(
	viewModel: SettingsViewModel,
	onOpenColorPalette: () -> Unit = {},
	onBack: () -> Unit,
) {
	val context = LocalContext.current
	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val systemDark = isSystemInDarkTheme()
	val effectiveDark = when (state.themeMode) {
		AppCompatDelegate.MODE_NIGHT_NO -> false
		AppCompatDelegate.MODE_NIGHT_YES -> true
		else -> systemDark
	}
	val activeSwatch = remember(state.colorScheme, effectiveDark, state.isAmoled) {
		palettePreviewSwatch(
			scheme = state.colorScheme,
			isDark = effectiveDark,
			amoled = state.isAmoled,
			context = context,
		)
	}

	SettingsLazyPage(
		title = SettingsSection.APPEARANCE.title,
		onBack = onBack,
	) {
		item {
			SettingsGroupCard("Theme Mode") {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					val chipShape12 = NemuriTheme.shape(12.dp)
					listOf(
						AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to "System",
						AppCompatDelegate.MODE_NIGHT_NO to "Light",
						AppCompatDelegate.MODE_NIGHT_YES to "Dark",
					).forEach { (mode, label) ->
						val selected = state.themeMode == mode
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = chipShape12,
							border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
							modifier = Modifier
								.weight(1f)
								.clip(chipShape12)
								.clickable { viewModel.setThemeMode(mode) },
						) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelLarge,
								color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
								modifier = Modifier.padding(vertical = 10.dp),
								textAlign = androidx.compose.ui.text.style.TextAlign.Center,
							)
						}
					}
				}
				SettingsRowDivider()
				SettingsToggleRow(
					title = "AMOLED Pure Black",
					subtitle = "Use true #000000 backgrounds in dark mode",
					checked = state.isAmoled,
					onCheckedChange = viewModel::setAmoled,
				)
				SettingsRowDivider()
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.clickable(onClick = onOpenColorPalette)
						.padding(horizontal = 14.dp, vertical = 12.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					val swatchDotShape = NemuriTheme.pillShape()
					Row(
						horizontalArrangement = Arrangement.spacedBy((-4).dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						listOf(activeSwatch.accent, activeSwatch.card, activeSwatch.tertiary).forEach { dot ->
							Box(
								modifier = Modifier
									.size(16.dp)
									.clip(swatchDotShape)
									.background(dot)
									.border(1.dp, NemuriTheme.colors.border, swatchDotShape),
							)
						}
					}
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "Color Palette",
							style = MaterialTheme.typography.titleSmall,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.textPrimary,
						)
						Text(
							text = "${paletteDisplayName(state.colorScheme)} • ${ColorScheme.entries.size} themes",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.cyan,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
					Icon(
						imageVector = Icons.Default.ChevronRight,
						contentDescription = "Open Color Palette",
						tint = NemuriTheme.colors.textMuted,
						modifier = Modifier.size(20.dp),
					)
				}
			}
		}

		item {
			SettingsGroupCard("Live Studio Preview") {
				AppearanceLivePreview(state = state)
			}
		}

		item {
			SettingsGroupCard("Library & Browse Cards") {
				val cardChipShape = NemuriTheme.shape(12.dp)
				val compactChipShape = NemuriTheme.shape(10.dp)
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "Card Style",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						MangaCardStyle.entries.forEach { style ->
							val selected = state.mangaCardStyle == style
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = cardChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(cardChipShape)
									.clickable { viewModel.setMangaCardStyle(style) },
							) {
								Text(
									text = when (style) {
										MangaCardStyle.COMPACT -> "Compact"
										MangaCardStyle.COMFORTABLE -> "Comfortable"
										MangaCardStyle.DETAILED_LIST -> "List Row"
									},
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 10.dp),
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "Manga Details Layout",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						listOf(
							DetailsUiMode.EXPRESSIVE to "Centered Large",
							DetailsUiMode.COMPACT to "Compact",
							DetailsUiMode.ULTRA_COMPACT to "Ultra Compact",
						).forEach { (mode, label) ->
							val selected = state.detailsUiMode == mode
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = cardChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(cardChipShape)
									.clickable { viewModel.setDetailsUiMode(mode) },
							) {
								Text(
									text = label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				SettingsSliderRow(
					title = "Corner Radius",
					subtitle = "Binds corner-safe title padding mathematically to rounded card edges",
					valueLabel = "${state.cardCornerRadiusDp} dp",
					value = state.cardCornerRadiusDp.toFloat(),
					valueRange = 0f..24f,
					steps = 11,
					onValueChange = { viewModel.setCardCornerRadiusDp(it.roundToInt()) },
				)
				SettingsRowDivider()
				SettingsSliderRow(
					title = "Portrait Columns",
					subtitle = "Pinch the Library grid with two fingers anytime to resize live",
					valueLabel = "${state.gridColumnsPortrait} cols",
					value = state.gridColumnsPortrait.toFloat(),
					valueRange = 2f..6f,
					steps = 3,
					onValueChange = { viewModel.setGridColumnsPortrait(it.roundToInt()) },
				)
				SettingsRowDivider()
				SettingsSliderRow(
					title = "Landscape Columns",
					subtitle = "Columns shown in landscape or tablet orientation",
					valueLabel = "${state.gridColumnsLandscape} cols",
					value = state.gridColumnsLandscape.toFloat(),
					valueRange = 4f..9f,
					steps = 4,
					onValueChange = { viewModel.setGridColumnsLandscape(it.roundToInt()) },
				)
				SettingsRowDivider()
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "Grid Spacing & Cover Aspect",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						GridGutterDensity.entries.forEach { density ->
							val selected = state.gridGutterDensity == density
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = compactChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(compactChipShape)
									.clickable { viewModel.setGridGutterDensity(density) },
							) {
								Text(
									text = density.label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 8.dp),
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						CoverAspectRatio.entries.forEach { ratio ->
							val selected = state.coverAspectRatio == ratio
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = compactChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(compactChipShape)
									.clickable { viewModel.setCoverAspectRatio(ratio) },
							) {
								Text(
									text = ratio.label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 8.dp),
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				SettingsSliderRow(
					title = "Interface Density Scale",
					subtitle = "Scales app typography spacing and controls globally",
					valueLabel = "${state.uiScalePercent}%",
					value = state.uiScalePercent.toFloat(),
					valueRange = 85f..115f,
					steps = 5,
					onValueChange = { viewModel.setUiScale(it.roundToInt()) },
				)
			}
		}

		item {
			SettingsGroupCard("Card Badges & Indicators") {
				SettingsToggleRow(
					title = "Show Unread / Caught-Up Badge",
					checked = state.showUnreadBadge,
					onCheckedChange = viewModel::setShowUnreadBadge,
				)
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Show Downloaded Badge",
					checked = state.showDownloadedBadge,
					onCheckedChange = viewModel::setShowDownloadedBadge,
				)
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Show Source Name Badge",
					checked = state.showSourceBadge,
					onCheckedChange = viewModel::setShowSourceBadge,
				)
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Show Reading Progress Bar",
					checked = state.showBottomProgressBar,
					onCheckedChange = viewModel::setShowBottomProgressBar,
				)
			}
		}

		item {
			SettingsGroupCard("Navigation Bar & Gestures") {
				val navChipShape = NemuriTheme.shape(10.dp)
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "Navigation Bar Style",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						listOf(
							false to "Floating Capsule Dock",
							true to "Classic Bottom Bar",
						).forEach { (isLegacy, label) ->
							val selected = state.isLegacyNavigationBar == isLegacy
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = navChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(navChipShape)
									.clickable { viewModel.setLegacyNavigationBar(isLegacy) },
							) {
								Text(
									text = label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Compact Navigation Dock",
					subtitle = "Reduces floating dock pill height for extra vertical screen space",
					checked = state.isNavBarCompact,
					onCheckedChange = viewModel::setNavBarCompact,
				)
				SettingsRowDivider()
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "Visible Navigation Items",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = "Show or hide tabs on the navigation dock, classic bar, and side rail (Library stays pinned).",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
					FlowRow(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						org.nemuri.app.navigation.AppTab.entries.forEach { tab ->
							val isVisible = tab.name in state.visibleNavTabs
							val isPinned = tab == org.nemuri.app.navigation.AppTab.LIBRARY
							Surface(
								color = if (isVisible) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = navChipShape,
								border = BorderStroke(
									1.dp,
									if (isVisible) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.clip(navChipShape)
									.clickable { viewModel.toggleVisibleNavTab(tab.name) },
							) {
								Row(
									modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(6.dp),
								) {
									if (isVisible) {
										Icon(
											imageVector = Icons.Default.Check,
											contentDescription = null,
											tint = NemuriTheme.colors.cyan,
											modifier = Modifier.size(14.dp),
										)
									}
									Text(
										text = if (isPinned) "${tab.label} (Pinned)" else tab.label,
										style = MaterialTheme.typography.labelMedium,
										color = if (isVisible) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									)
								}
							}
						}
					}
				}
				SettingsRowDivider()
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "Navigation Label Visibility",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						NavLabelVisibility.entries.forEach { vis ->
							val selected = state.navLabelVisibility == vis
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = navChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(navChipShape)
									.clickable { viewModel.setNavLabelVisibility(vis) },
							) {
								Text(
									text = vis.label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 8.dp),
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "Selection Menu Style",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						SelectionMenuStyle.entries.forEach { menuStyle ->
							val selected = state.selectionMenuStyle == menuStyle
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = navChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(navChipShape)
									.clickable { viewModel.setSelectionMenuStyle(menuStyle) },
							) {
								Text(
									text = menuStyle.label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Horizontal Row Swipe Actions",
					subtitle = "Swipe Feed entries & Chapter rows right to mark read or left to download",
					checked = state.isSwipeActionsEnabled,
					onCheckedChange = viewModel::setSwipeActionsEnabled,
				)
			}
		}

		item {
			var lastEnabledQuickScrollMode by remember {
				mutableStateOf(
					if (state.quickScrollButtonsMode != QuickScrollButtonsMode.OFF) {
						state.quickScrollButtonsMode
					} else {
						QuickScrollButtonsMode.LONG_LISTS_ONLY
					},
				)
			}
			val quickButtonsEnabled = state.quickScrollButtonsMode != QuickScrollButtonsMode.OFF
			if (quickButtonsEnabled) {
				lastEnabledQuickScrollMode = state.quickScrollButtonsMode
			}
			val listNavChipShape = NemuriTheme.shape(10.dp)
			SettingsGroupCard("List Navigation & One-Hand Controls") {
				SettingsToggleRow(
					title = "Fast-Scroll Thumb & Callout Bubble",
					subtitle = "Draggable edge scrollbar with live A–Z, chapter, or date callout bubble",
					checked = state.isFastScrollEnabled,
					onCheckedChange = viewModel::setFastScrollEnabled,
				)
				SettingsRowDivider()
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = "One-Hand Scroll Edge",
						style = MaterialTheme.typography.labelLarge,
						color = NemuriTheme.colors.textPrimary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						listOf(
							false to "Right Hand",
							true to "Left Hand",
						).forEach { (isLeft, label) ->
							val selected = state.isFastScrollLeftHanded == isLeft
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = listNavChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(listNavChipShape)
									.clickable { viewModel.setFastScrollLeftHanded(isLeft) },
							) {
								Text(
									text = label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Show Floating ▲ / ▼ Buttons",
					subtitle = if (quickButtonsEnabled) {
						state.quickScrollButtonsMode.subtitle
					} else {
						"Optional floating ▲ / ▼ quick-scroll capsule tucked in the corner (Off by default)"
					},
					checked = quickButtonsEnabled,
					onCheckedChange = { enabled ->
						viewModel.setQuickScrollButtonsMode(
							if (enabled) lastEnabledQuickScrollMode else QuickScrollButtonsMode.OFF,
						)
					},
				)
				if (quickButtonsEnabled) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						listOf(
							QuickScrollButtonsMode.LONG_LISTS_ONLY,
							QuickScrollButtonsMode.ALWAYS,
						).forEach { mode ->
							val selected = state.quickScrollButtonsMode == mode
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = listNavChipShape,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.weight(1f)
									.clip(listNavChipShape)
									.clickable { viewModel.setQuickScrollButtonsMode(mode) },
							) {
								Text(
									text = mode.label,
									style = MaterialTheme.typography.labelMedium,
									color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									textAlign = androidx.compose.ui.text.style.TextAlign.Center,
								)
							}
						}
					}
				}
				SettingsRowDivider()
				SettingsToggleRow(
					title = "Smart \"Last Position / Top\" Pill",
					subtitle = "Floating return pill to jump to top or restore your previous scroll position",
					checked = state.isLastPositionPillEnabled,
					onCheckedChange = viewModel::setLastPositionPillEnabled,
				)
			}
		}
	}
}

@Composable
private fun ThemeSwatchChip(
	label: String,
	swatch: org.nemuri.app.ui.theme.PalettePreviewSwatch,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val chipShape = NemuriTheme.shape(12.dp)
	val dotShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = chipShape,
		border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
		modifier = Modifier
			.clip(chipShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(3.dp),
			) {
				listOf(swatch.accent, swatch.card, swatch.tertiary).forEach { dotColor ->
					Box(
						modifier = Modifier
							.size(10.dp)
							.clip(dotShape)
							.background(dotColor)
							.border(0.8.dp, NemuriTheme.colors.border, dotShape),
					)
				}
			}
			Text(
				text = label,
				style = MaterialTheme.typography.labelMedium,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

@Composable
private fun AppearanceLivePreview(state: SettingsUiState) {
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	val corner = if (isSharp) 2 else state.cardCornerRadiusDp.coerceIn(0, 24)
	val shape = NemuriTheme.shape(corner.dp)
	val hInset = cornerSafeHorizontalPadding(corner)
	val bInset = cornerSafeBottomPadding(corner)
	val badgeInset = cornerSafeBadgeInset(corner)

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.padding(16.dp)
			.animateContentSize(nemuriSpatialSpring()),
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Text(
			text = "${state.mangaCardStyle.label} • ${state.gridColumnsPortrait} cols • ${corner}dp corner • ${state.coverAspectRatio.label}",
			style = MaterialTheme.typography.labelSmall,
			color = NemuriTheme.colors.cyan,
		)
		if (state.mangaCardStyle == MangaCardStyle.DETAILED_LIST) {
			val rowCorner = if (isSharp) 2 else corner.coerceIn(8, 18)
			val thumbCorner = if (isSharp) 2 else (corner - 2).coerceIn(4, 14)
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = NemuriTheme.shape(rowCorner.dp),
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier.fillMaxWidth(),
			) {
				Row(
					modifier = Modifier.padding(10.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					Box(
						modifier = Modifier
							.size(width = 50.dp, height = 70.dp)
							.clip(NemuriTheme.shape(thumbCorner.dp))
							.background(
								Brush.linearGradient(
									listOf(
										NemuriTheme.colors.tealContainer,
										NemuriTheme.colors.cyan.copy(alpha = 0.35f),
									),
								),
							),
					)
					Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
						Text(
							text = "A Long Chronicle of the Corner-Safe Library Card",
							style = MaterialTheme.typography.titleSmall,
							color = NemuriTheme.colors.textPrimary,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = "MangaDex • Action, Fantasy",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
						)
						if (state.showBottomProgressBar) {
							LinearProgressIndicator(
								progress = { 0.65f },
								color = NemuriTheme.colors.secondary,
								trackColor = NemuriTheme.colors.border,
								modifier = Modifier.fillMaxWidth().height(3.dp),
							)
						}
					}
					if (state.showDownloadedBadge) {
						Icon(Icons.Default.CloudDone, contentDescription = null, tint = NemuriTheme.colors.healthy, modifier = Modifier.size(16.dp))
					}
					if (state.showUnreadBadge) {
						Surface(color = MaterialTheme.colorScheme.primary, shape = NemuriTheme.shape(8.dp)) {
							NonWrappingBadgeText(
								text = "14",
								color = MaterialTheme.colorScheme.onPrimary,
								modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
							)
						}
					}
				}
			}
		} else {
			val badgeRectShape = NemuriTheme.shape(6.dp)
			val badgeDotShape = NemuriTheme.pillShape()
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.Center,
			) {
				Column(
					modifier = Modifier.width(126.dp),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Box(
						modifier = Modifier
							.fillMaxWidth()
							.aspectRatio(state.coverAspectRatio.ratio)
							.clip(shape)
							.border(1.dp, NemuriTheme.colors.border, shape)
							.background(
								Brush.linearGradient(
									listOf(
										NemuriTheme.colors.surfaceElevated,
										NemuriTheme.colors.tealContainer,
									),
								),
							),
					) {
						Row(
							modifier = Modifier
								.align(Alignment.TopStart)
								.padding(badgeInset),
						) {
							if (state.showUnreadBadge) {
								Surface(color = MaterialTheme.colorScheme.primary, shape = badgeRectShape) {
									NonWrappingBadgeText(
										text = "14",
										color = MaterialTheme.colorScheme.onPrimary,
										modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
									)
								}
							}
						}
						Row(
							modifier = Modifier
								.align(Alignment.TopEnd)
								.padding(badgeInset),
							horizontalArrangement = Arrangement.spacedBy(4.dp),
						) {
							if (state.showDownloadedBadge) {
								Surface(color = Color.Black.copy(alpha = 0.65f), shape = badgeDotShape, modifier = Modifier.size(18.dp)) {
									Box(contentAlignment = Alignment.Center) {
										Icon(Icons.Default.CloudDone, null, tint = NemuriTheme.colors.healthy, modifier = Modifier.size(11.dp))
									}
								}
							}
							if (state.showSourceBadge) {
								Surface(color = Color.Black.copy(alpha = 0.65f), shape = badgeRectShape) {
									NonWrappingBadgeText(
										text = "MD",
										color = NemuriTheme.colors.cyan,
										fontSizeSp = 8.5f,
										modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
									)
								}
							}
						}
						if (state.mangaCardStyle == MangaCardStyle.COMPACT) {
							Box(
								modifier = Modifier
									.fillMaxWidth()
									.align(Alignment.BottomCenter)
									.background(
										Brush.verticalGradient(
											listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
										),
									)
									.padding(
										start = hInset,
										end = hInset,
										top = 18.dp,
										bottom = bInset + if (state.showBottomProgressBar) 4.dp else 0.dp,
									),
							) {
								Text(
									text = "Corner-Safe Manga Title Never Clips",
									style = MaterialTheme.typography.titleSmall,
									fontSize = 11.5.sp,
									fontWeight = FontWeight.Bold,
									color = Color.White,
									maxLines = 2,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
						if (state.showBottomProgressBar) {
							CornerSafeCoverProgressBar(
								progress = 0.65f,
								cornerRadiusDp = corner,
								modifier = Modifier.align(Alignment.BottomCenter),
							)
						}
					}
					if (state.mangaCardStyle == MangaCardStyle.COMFORTABLE) {
						Text(
							text = "Unclipped Two-Line Card Title",
							style = MaterialTheme.typography.titleSmall,
							fontSize = 11.5.sp,
							lineHeight = 15.sp,
							color = NemuriTheme.colors.textPrimary,
							minLines = 2,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.padding(horizontal = 2.dp),
						)
					}
				}
			}
		}
	}
}

