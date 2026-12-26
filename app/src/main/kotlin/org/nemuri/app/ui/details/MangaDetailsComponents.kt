package org.nemuri.app.ui.details

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.core.prefs.DetailsUiMode
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaTag
import java.util.concurrent.TimeUnit
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriSpatialSpring

internal fun formatDurationShort(durationMs: Long): String {
	val totalMinutes = TimeUnit.MILLISECONDS.toMinutes(durationMs)
	val hours = totalMinutes / 60
	val mins = totalMinutes % 60
	return when {
		hours > 0 -> "${hours}h ${mins}m"
		totalMinutes > 0 -> "${totalMinutes}m"
		else -> "${TimeUnit.MILLISECONDS.toSeconds(durationMs)}s"
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterRowView(
	row: ChapterRowItem,
	isSelectionMode: Boolean,
	isSelected: Boolean,
	showDownloadButton: Boolean,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
	onDownloadClick: () -> Unit,
	onDeleteLocalClick: () -> Unit,
) {
	val rowShape = NemuriTheme.shapes.tileShape
	Surface(
		color = when {
			isSelected -> NemuriTheme.colors.tealContainer
			row.isCurrent -> NemuriTheme.colors.surfaceElevated
			else -> NemuriTheme.colors.card
		},
		shape = rowShape,
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp, vertical = 3.dp)
			.border(
				width = if (isSelected || row.isCurrent) 1.2.dp else 1.dp,
				color = when {
					isSelected -> NemuriTheme.colors.cyan
					row.isCurrent -> NemuriTheme.colors.cyan.copy(alpha = 0.55f)
					NemuriTheme.isSharpTacticalGeometry -> NemuriTheme.colors.border
					else -> NemuriTheme.colors.border.copy(alpha = 0.35f)
				},
				shape = rowShape,
			)
			.clip(rowShape)
			.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(10.dp),
		) {
			if (isSelectionMode) {
				Icon(
					imageVector = if (isSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
					contentDescription = null,
					tint = if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textMuted,
					modifier = Modifier.size(20.dp),
				)
			} else if (row.isNew) {
				Box(
					modifier = Modifier
						.size(8.dp)
						.background(NemuriTheme.colors.cyan, NemuriTheme.shapes.pillOrSquare),
				)
			}

			Column(
				modifier = Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(2.dp),
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Text(
						text = row.title,
						style = MaterialTheme.typography.titleSmall,
						fontWeight = if (row.isCurrent) FontWeight.Bold else FontWeight.Medium,
						color = when {
							row.isCurrent -> NemuriTheme.colors.cyan
							row.isRead -> NemuriTheme.colors.textDim
							else -> NemuriTheme.colors.textPrimary
						},
						maxLines = 2,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f, fill = false),
					)
					if (row.isBookmarked) {
						Icon(
							imageVector = Icons.Default.Bookmark,
							contentDescription = "Bookmarked",
							tint = NemuriTheme.colors.amber,
							modifier = Modifier.size(14.dp),
						)
					}
				}
				if (row.subtitle.isNotBlank()) {
					Text(
						text = row.subtitle,
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}

			if (!isSelectionMode) {
				when {
					row.isDownloaded -> {
						IconButton(
							onClick = onDeleteLocalClick,
							modifier = Modifier.size(44.dp),
						) {
							Icon(
								imageVector = Icons.Default.CloudDone,
								contentDescription = "Downloaded (tap to remove)",
								tint = NemuriTheme.colors.healthy,
								modifier = Modifier.size(18.dp),
							)
						}
					}

					showDownloadButton -> {
						IconButton(
							onClick = onDownloadClick,
							modifier = Modifier.size(44.dp),
						) {
							Icon(
								imageVector = Icons.Default.Download,
								contentDescription = "Download chapter",
								tint = NemuriTheme.colors.textSecondary,
								modifier = Modifier.size(18.dp),
							)
						}
					}
				}
			}
		}
	}
}

@Composable
internal fun SheetActionRow(
	icon: androidx.compose.ui.graphics.vector.ImageVector,
	label: String,
	tint: Color = NemuriTheme.colors.textPrimary,
	onClick: () -> Unit,
) {
	val actionRowShape = NemuriTheme.shapes.tileShape
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = actionRowShape,
		modifier = Modifier
			.fillMaxWidth()
			.clip(actionRowShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
			Text(text = label, style = MaterialTheme.typography.bodyMedium, color = tint)
		}
	}
}

@Composable
internal fun DetailsChallengeView(
	title: String,
	message: String,
	actionLabel: String,
	onAction: () -> Unit,
	onRetry: () -> Unit,
	onMigrate: () -> Unit,
) {
	Column(
		modifier = Modifier
			.fillMaxSize()
			.padding(28.dp),
		verticalArrangement = Arrangement.Center,
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(title, style = MaterialTheme.typography.titleMedium, color = NemuriTheme.colors.textPrimary)
		Spacer(modifier = Modifier.height(8.dp))
		Text(message, style = MaterialTheme.typography.bodyMedium, color = NemuriTheme.colors.textMuted)
		Spacer(modifier = Modifier.height(16.dp))
		FlowRow(
			horizontalArrangement = Arrangement.spacedBy(10.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Button(
				onClick = onAction,
				colors = ButtonDefaults.buttonColors(containerColor = NemuriTheme.colors.cyan, contentColor = NemuriTheme.colors.onCyan),
			) {
				Text(actionLabel)
			}
			TextButton(onClick = onRetry) {
				Text("Retry", color = NemuriTheme.colors.cyan)
			}
			TextButton(onClick = onMigrate) {
				Text("Find Alternative", color = NemuriTheme.colors.textSecondary)
			}
		}
	}
}

@Composable
internal fun DetailsInlineChallengeBanner(
	title: String,
	message: String,
	actionLabel: String,
	onAction: () -> Unit,
	onRetry: (() -> Unit)? = null,
	onMigrate: (() -> Unit)? = null,
) {
	val bannerShape = NemuriTheme.shapes.tileShape
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = bannerShape,
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp, vertical = 6.dp)
			.border(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.6f), bannerShape),
	) {
		Column(
			modifier = Modifier.padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Text(title, style = MaterialTheme.typography.titleSmall, color = NemuriTheme.colors.amber)
			Text(message, style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(4.dp),
			) {
				TextButton(onClick = onAction) {
					Text(actionLabel, color = NemuriTheme.colors.cyan)
				}
				if (onRetry != null) {
					TextButton(onClick = onRetry) {
						Text("Retry", color = NemuriTheme.colors.textPrimary)
					}
				}
				if (onMigrate != null) {
					TextButton(onClick = onMigrate) {
						Text("Find Alternative", color = NemuriTheme.colors.textSecondary)
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsSynopsisSection(
	manga: Manga,
	uiState: MangaDetailsUiState,
	descriptionExpanded: Boolean,
	onToggleExpanded: () -> Unit,
	onToggleTranslation: () -> Unit,
	onOpenSourceBrowse: (String, String?) -> Unit,
) {
	val isUltra = uiState.detailsUiMode == DetailsUiMode.ULTRA_COMPACT
	val translated = uiState.translatedSynopsis
	val activeSynopsis = if (uiState.showTranslatedSynopsis && !translated.isNullOrBlank()) {
		translated
	} else {
		uiState.descriptionText
	}
	val tagShape = NemuriTheme.shape(6.dp)
	val pillShape = NemuriTheme.pillShape()

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.animateContentSize(nemuriSpatialSpring())
			.padding(horizontal = 16.dp, vertical = if (isUltra) 3.dp else 6.dp),
		verticalArrangement = Arrangement.spacedBy(if (isUltra) 6.dp else 8.dp),
	) {
		if (isUltra && !descriptionExpanded) {
			val cardShape = NemuriTheme.shape(10.dp)
			val previewText = activeSynopsis.takeIf { it.isNotBlank() }
				?: "Synopsis & ${manga.tags.size} tags"
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = cardShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(min = DETAILS_COMPACT_CONTROL_HEIGHT)
					.clip(cardShape)
					.clickable(onClick = onToggleExpanded),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = previewText,
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textSecondary,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f),
					)
					if (manga.tags.isNotEmpty()) {
						Surface(
							color = NemuriTheme.colors.card,
							shape = pillShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
						) {
							Text(
								text = "${manga.tags.size} tags",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
								modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
							)
						}
					}
					Icon(
						imageVector = Icons.Default.ExpandMore,
						contentDescription = "Expand synopsis and tags",
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(18.dp),
					)
				}
			}
		} else {
			if (uiState.descriptionText.isNotBlank()) {
				val isTranslatedView = uiState.showTranslatedSynopsis && !uiState.translatedSynopsis.isNullOrBlank()
				val translateShape = NemuriTheme.shape(6.dp)
				Column(
					modifier = Modifier.fillMaxWidth(),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = "Description",
							fontSize = 13.sp,
							fontWeight = FontWeight.SemiBold,
							color = MaterialTheme.colorScheme.onSurface,
						)
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							Surface(
								color = if (isTranslatedView) {
									MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
								} else {
									Color.Transparent
								},
								shape = translateShape,
								border = BorderStroke(
									width = 1.dp,
									color = if (isTranslatedView) {
										MaterialTheme.colorScheme.primary
									} else {
										MaterialTheme.colorScheme.outlineVariant
									},
								),
								modifier = Modifier
									.height(32.dp)
									.clip(translateShape)
									.clickable(enabled = !uiState.isTranslatingSynopsis, onClick = onToggleTranslation),
							) {
								Row(
									modifier = Modifier
										.fillMaxHeight()
										.padding(horizontal = 10.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(4.dp),
								) {
									if (uiState.isTranslatingSynopsis) {
										CircularProgressIndicator(
											color = MaterialTheme.colorScheme.primary,
											strokeWidth = 1.6.dp,
											modifier = Modifier.size(11.dp),
										)
									}
									Text(
										text = if (isTranslatedView) "Original" else "Translate",
										fontSize = 11.5.sp,
										fontWeight = FontWeight.SemiBold,
										color = if (isTranslatedView) {
											MaterialTheme.colorScheme.primary
										} else {
											MaterialTheme.colorScheme.onSurfaceVariant
										},
										maxLines = 1,
									)
								}
							}
							Text(
								text = if (descriptionExpanded) "Less ▴" else "More ▾",
								fontSize = 12.5.sp,
								fontWeight = FontWeight.SemiBold,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier
									.clip(NemuriTheme.shape(4.dp))
									.clickable(onClick = onToggleExpanded)
									.padding(horizontal = 2.dp, vertical = 2.dp),
							)
						}
					}
					Text(
						text = activeSynopsis,
						fontSize = 13.sp,
						lineHeight = 18.sp,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier
							.fillMaxWidth()
							.clip(NemuriTheme.shape(8.dp))
							.clickable(onClick = onToggleExpanded),
					)
				}
			}

			if (manga.tags.isNotEmpty()) {
				val renderTagChip: @Composable (MangaTag) -> Unit = { tag ->
					Surface(
						color = MaterialTheme.colorScheme.surfaceContainer,
						shape = tagShape,
						border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
						modifier = Modifier
							.height(26.dp)
							.clip(tagShape)
							.clickable(enabled = !uiState.isLocalOnly) {
								onOpenSourceBrowse(manga.source.name, tag.title)
							},
					) {
						Box(
							contentAlignment = Alignment.Center,
							modifier = Modifier
								.fillMaxHeight()
								.padding(horizontal = 9.dp),
						) {
							Text(
								text = tag.title,
								fontSize = 11.5.sp,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
							)
						}
					}
				}

				if (descriptionExpanded) {
					FlowRow(
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						manga.tags.forEach { tag -> renderTagChip(tag) }
					}
				} else {
					LazyRow(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						items(manga.tags.toList(), key = { it.key }) { tag ->
							renderTagChip(tag)
						}
					}
				}
			}

			if (isUltra && descriptionExpanded && uiState.descriptionText.isBlank() && manga.tags.isNotEmpty()) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.End,
				) {
					Text(
						text = "Less ▴",
						fontSize = 12.5.sp,
						fontWeight = FontWeight.SemiBold,
						color = MaterialTheme.colorScheme.primary,
						modifier = Modifier
							.clip(NemuriTheme.shape(4.dp))
							.clickable(onClick = onToggleExpanded)
							.padding(horizontal = 4.dp, vertical = 2.dp),
					)
				}
			}
		}
	}
}

internal data class DetailsScrollTarget(
	val index: Int,
	val scrollOffset: Int,
)

internal fun resolveDetailsModeSwitchScrollTarget(
	anchorKey: Any?,
	anchorOffset: Int,
	targetMode: DetailsUiMode,
	hasInlineBanner: Boolean,
	hasSynopsisOrTags: Boolean,
	hasAiRecap: Boolean,
	hasBranches: Boolean,
	chapterIds: List<Long>,
	hasRelatedManga: Boolean,
): DetailsScrollTarget {
	if (anchorKey == null || anchorKey == "details_hero" || anchorKey == "details_actions") {
		return DetailsScrollTarget(index = 0, scrollOffset = 0)
	}
	val clampedOffset = anchorOffset.coerceAtLeast(0)
	var idx = 1
	if (hasInlineBanner) {
		if (anchorKey == "details_cf_banner" || anchorKey == "details_interactive_banner" || anchorKey == "details_err_banner") {
			return DetailsScrollTarget(idx, clampedOffset)
		}
		idx++
	}
	if (hasSynopsisOrTags) {
		if (anchorKey == "details_synopsis") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	}
	if (hasAiRecap) {
		if (anchorKey == "details_ai_recap") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	}
	if (hasBranches) {
		if (anchorKey == "details_branches") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	}
	if (anchorKey == "details_chapters_header") {
		return DetailsScrollTarget(idx, clampedOffset)
	}
	idx++
	if (chapterIds.isEmpty()) {
		if (anchorKey == "details_chapters_empty") return DetailsScrollTarget(idx, clampedOffset)
		idx++
	} else {
		if (anchorKey is Long) {
			val chIdx = chapterIds.indexOf(anchorKey)
			if (chIdx >= 0) return DetailsScrollTarget(idx + chIdx, clampedOffset)
		}
		idx += chapterIds.size
	}
	if (hasRelatedManga && anchorKey == "details_related") {
		return DetailsScrollTarget(idx, clampedOffset)
	}
	return DetailsScrollTarget(index = 0, scrollOffset = 0)
}

private class DetailsScrollDirectionTracker(
	var previousIndex: Int,
	var previousScrollOffset: Int,
)

@Composable
internal fun LazyListState.isScrollingUp(): Boolean {
	var scrollingUp by remember(this) { mutableStateOf(true) }
	LaunchedEffect(this) {
		var prevIndex = firstVisibleItemIndex
		var prevOffset = firstVisibleItemScrollOffset
		snapshotFlow { firstVisibleItemIndex to firstVisibleItemScrollOffset }
			.collect { (curIndex, curOffset) ->
				val up = when {
					curIndex == 0 && curOffset == 0 -> true
					prevIndex != curIndex -> prevIndex > curIndex
					else -> prevOffset >= curOffset
				}
				prevIndex = curIndex
				prevOffset = curOffset
				scrollingUp = up
			}
	}
	return scrollingUp
}

