package org.nemuri.app.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.nemuri.app.core.crosswalk.MangaAltTitleEntity
import org.nemuri.app.core.crosswalk.SmartAliasHelper
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.NonWrappingBadgeText
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
internal fun ManageAltTitlesSheet(
	uiState: MangaDetailsUiState,
	onDismiss: () -> Unit,
	onFetchSmartAliases: () -> Unit,
	onAddCustomAltTitle: (String) -> Unit,
	onRemoveAltTitle: (String) -> Unit,
	onSetPreferredTitle: (String?) -> Unit,
	onSearchAlias: (String) -> Unit,
) {
	val context = LocalContext.current
	var newAliasInput by remember { mutableStateOf("") }

	val mergedItems = remember(uiState.altTitleEntries, uiState.manga?.altTitles, uiState.originalSourceTitle, uiState.title) {
		val bySlug = LinkedHashMap<String, MangaAltTitleItem>()
		for (entry in uiState.altTitleEntries) {
			val key = entry.normalizedSlug.ifBlank { SmartAliasHelper.aliasStorageKey(entry.title) }
			if (key.isNotEmpty() && !bySlug.containsKey(key)) {
				bySlug[key] = entry
			}
		}
		uiState.manga?.altTitles.orEmpty().forEach { raw ->
			val trimmed = raw.trim()
			if (trimmed.isNotEmpty()) {
				val key = SmartAliasHelper.aliasStorageKey(trimmed)
				if (key.isNotEmpty() && !bySlug.containsKey(key)) {
					bySlug[key] = MangaAltTitleItem(
						title = trimmed,
						normalizedSlug = key,
						language = SmartAliasHelper.detectLanguageHint(trimmed),
						origin = MangaAltTitleEntity.ORIGIN_SOURCE,
					)
				}
			}
		}
		val original = uiState.originalSourceTitle.trim()
		if (original.isNotEmpty() && !original.equals(uiState.title, ignoreCase = false)) {
			val origKey = SmartAliasHelper.aliasStorageKey(original)
			if (origKey.isNotEmpty() && !bySlug.containsKey(origKey)) {
				bySlug[origKey] = MangaAltTitleItem(
					title = original,
					normalizedSlug = origKey,
					language = SmartAliasHelper.detectLanguageHint(original),
					origin = MangaAltTitleEntity.ORIGIN_SOURCE,
				)
			}
		}
		bySlug.values.toList()
	}

	NemuriModalSheet(
		title = "Alternative Titles",
		subtitle = "Searchable aliases & display title override",
		onDismiss = onDismiss,
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 16.dp, vertical = 6.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = NemuriTheme.shapes.tileShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 12.dp, vertical = 10.dp),
					verticalArrangement = Arrangement.spacedBy(4.dp),
				) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Text(
							text = "Display Title",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
						)
						if (uiState.hasCustomTitleOverride) {
							TextButton(
								onClick = {
									NemuriHaptics.click(context)
									onSetPreferredTitle(null)
								},
							) {
								Icon(
									imageVector = Icons.Default.Restore,
									contentDescription = null,
									tint = NemuriTheme.colors.amber,
									modifier = Modifier.size(14.dp),
								)
								Spacer(Modifier.width(4.dp))
								Text(
									text = "Reset Default",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.amber,
								)
							}
						}
					}
					Text(
						text = uiState.title,
						style = MaterialTheme.typography.bodyMedium,
						fontWeight = FontWeight.SemiBold,
						color = NemuriTheme.colors.textPrimary,
					)
				}
			}

			OutlinedButton(
				onClick = {
					NemuriHaptics.click(context)
					onFetchSmartAliases()
				},
				enabled = !uiState.isFetchingAliases,
				border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier
					.fillMaxWidth()
					.height(42.dp),
			) {
				if (uiState.isFetchingAliases) {
					CircularProgressIndicator(
						color = NemuriTheme.colors.cyan,
						strokeWidth = 2.dp,
						modifier = Modifier.size(16.dp),
					)
					Spacer(Modifier.width(8.dp))
					Text("Fetching from AniList & MangaDex…", color = NemuriTheme.colors.cyan)
				} else {
					Icon(
						imageVector = Icons.Default.Sync,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(16.dp),
					)
					Spacer(Modifier.width(8.dp))
					Text("Fetch Smart Aliases (AniList & MangaDex)", color = NemuriTheme.colors.cyan)
				}
			}

			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				OutlinedTextField(
					value = newAliasInput,
					onValueChange = { newAliasInput = it },
					placeholder = {
						Text(
							text = "Add custom alias (English, Romaji, JP)…",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textDim,
						)
					},
					singleLine = true,
					colors = OutlinedTextFieldDefaults.colors(
						focusedBorderColor = NemuriTheme.colors.cyan,
						unfocusedBorderColor = NemuriTheme.colors.border,
						focusedTextColor = NemuriTheme.colors.textPrimary,
						unfocusedTextColor = NemuriTheme.colors.textPrimary,
					),
					shape = NemuriTheme.shape(12.dp),
					modifier = Modifier.weight(1f),
				)
				Button(
					onClick = {
						val trimmed = newAliasInput.trim()
						if (trimmed.isNotEmpty()) {
							NemuriHaptics.click(context)
							onAddCustomAltTitle(trimmed)
							newAliasInput = ""
						}
					},
					enabled = newAliasInput.isNotBlank(),
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.cyan,
						contentColor = NemuriTheme.colors.onCyan,
					),
					shape = NemuriTheme.shape(12.dp),
					modifier = Modifier.height(50.dp),
				) {
					Icon(
						imageVector = Icons.Default.Add,
						contentDescription = "Add alias",
						modifier = Modifier.size(18.dp),
					)
				}
			}

			if (mergedItems.isEmpty()) {
				Text(
					text = "No alternative titles saved yet. Fetch from AniList & MangaDex or add one above.",
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textMuted,
					modifier = Modifier.padding(vertical = 12.dp),
				)
			} else {
				LazyColumn(
					modifier = Modifier
						.fillMaxWidth()
						.heightIn(max = 340.dp),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					items(
						items = mergedItems,
						key = { it.normalizedSlug },
						contentType = { "alt_title_item" },
					) { item ->
						val isActiveTitle = item.title == uiState.title
						val badgeText = when (item.origin) {
							MangaAltTitleEntity.ORIGIN_USER -> "CUSTOM"
							MangaAltTitleEntity.ORIGIN_CROSSWALK -> "AUTO"
							else -> "SOURCE"
						}
						val badgeColor = when (item.origin) {
							MangaAltTitleEntity.ORIGIN_USER -> NemuriTheme.colors.cyan
							MangaAltTitleEntity.ORIGIN_CROSSWALK -> NemuriTheme.colors.healthy
							else -> NemuriTheme.colors.textSecondary
						}
						Surface(
							color = if (isActiveTitle) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = NemuriTheme.shapes.tileShape,
							border = BorderStroke(
								1.dp,
								if (isActiveTitle) NemuriTheme.colors.cyan.copy(alpha = 0.6f) else NemuriTheme.colors.border,
							),
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(6.dp),
							) {
								Column(
									modifier = Modifier
										.weight(1f)
										.clip(NemuriTheme.shapes.chipShape)
										.clickable {
											NemuriHaptics.click(context)
											onSetPreferredTitle(
												if (item.title == uiState.originalSourceTitle) null else item.title,
											)
										}
										.padding(vertical = 2.dp),
									verticalArrangement = Arrangement.spacedBy(3.dp),
								) {
									Text(
										text = item.title,
										style = MaterialTheme.typography.bodySmall,
										fontWeight = if (isActiveTitle) FontWeight.Bold else FontWeight.Medium,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(6.dp),
									) {
										Surface(
											color = badgeColor.copy(alpha = 0.16f),
											shape = NemuriTheme.shape(5.dp),
										) {
											NonWrappingBadgeText(
												text = badgeText,
												color = badgeColor,
												fontSizeSp = 8.5f,
												modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
											)
										}
										if (isActiveTitle) {
											Icon(
												imageVector = Icons.Default.Check,
												contentDescription = null,
												tint = NemuriTheme.colors.cyan,
												modifier = Modifier.size(13.dp),
											)
											Text(
												text = "Active title",
												style = MaterialTheme.typography.labelSmall,
												color = NemuriTheme.colors.cyan,
											)
										} else {
											Text(
												text = "Tap to use as title",
												style = MaterialTheme.typography.labelSmall,
												color = NemuriTheme.colors.textDim,
											)
										}
									}
								}
								IconButton(
									onClick = {
										NemuriHaptics.click(context)
										onDismiss()
										onSearchAlias(item.title)
									},
									modifier = Modifier.size(36.dp),
								) {
									Icon(
										imageVector = Icons.Default.Search,
										contentDescription = "Search catalogues for alias",
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(17.dp),
									)
								}
								if (item.origin != MangaAltTitleEntity.ORIGIN_SOURCE) {
									IconButton(
										onClick = {
											NemuriHaptics.click(context)
											onRemoveAltTitle(item.normalizedSlug)
										},
										modifier = Modifier.size(36.dp),
									) {
										Icon(
											imageVector = Icons.Default.Close,
											contentDescription = "Remove alias",
											tint = NemuriTheme.colors.textMuted,
											modifier = Modifier.size(16.dp),
										)
									}
								}
							}
						}
					}
				}
			}
			Spacer(Modifier.height(8.dp))
		}
	}
}
