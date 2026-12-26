package org.nemuri.app.ui.feed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NonWrappingBadgeText
import org.nemuri.app.ui.components.cornerSafeBadgeInset
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriSharedCover
import org.nemuri.app.ui.theme.yorhaTacticalBrackets

@Composable
internal fun TasteGenreFilterChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val chipShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.tealContainer,
		shape = chipShape,
		border = BorderStroke(
			1.dp,
			if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.cyan.copy(alpha = 0.42f),
		),
		modifier = Modifier
			.clip(chipShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			if (selected) {
				Icon(
					imageVector = Icons.Default.Check,
					contentDescription = null,
					tint = NemuriTheme.colors.onCyan,
					modifier = Modifier.size(12.dp),
				)
			}
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
				color = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.cyan,
				maxLines = 1,
				softWrap = false,
			)
		}
	}
}

@Composable
internal fun HubSectionHeader(
	title: String,
	subtitle: String? = null,
	showTitleDropdownArrow: Boolean = false,
	onTitleClick: (() -> Unit)? = null,
	onRefreshClick: (() -> Unit)? = null,
	isRefreshing: Boolean = false,
	actionLabel: String? = null,
	onAction: (() -> Unit)? = null,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.SpaceBetween,
	) {
		Column(modifier = Modifier.weight(1f)) {
			Row(
				modifier = Modifier
					.then(
						if (onTitleClick != null) {
							Modifier
								.clip(NemuriTheme.shape(6.dp))
								.clickable(onClick = onTitleClick)
						} else {
							Modifier
						},
					)
					.yorhaTacticalBrackets()
					.padding(horizontal = 3.dp, vertical = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(2.dp),
			) {
				Text(
					text = title.uppercase(),
					style = MaterialTheme.typography.labelMedium,
					fontSize = 12.sp,
					fontWeight = FontWeight.SemiBold,
					letterSpacing = 0.8.sp,
					color = MaterialTheme.colorScheme.primary,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
				if (showTitleDropdownArrow) {
					Icon(
						imageVector = Icons.Default.ArrowDropDown,
						contentDescription = "Choose Home Source",
						tint = MaterialTheme.colorScheme.primary,
						modifier = Modifier.size(16.dp),
					)
				}
			}
			if (!subtitle.isNullOrBlank()) {
				Text(
					text = subtitle,
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.textDim,
				)
			}
		}
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			if (onRefreshClick != null) {
				IconButton(
					onClick = onRefreshClick,
					enabled = !isRefreshing,
					modifier = Modifier.size(40.dp),
				) {
					if (isRefreshing) {
						CircularProgressIndicator(
							color = MaterialTheme.colorScheme.primary,
							strokeWidth = 2.dp,
							modifier = Modifier.size(14.dp),
						)
					} else {
						Icon(
							imageVector = Icons.Default.Refresh,
							contentDescription = "Reload Home Source",
							tint = NemuriTheme.colors.textSecondary,
							modifier = Modifier.size(16.dp),
						)
					}
				}
			}
			if (!actionLabel.isNullOrBlank() && onAction != null) {
				Text(
					text = actionLabel,
					style = MaterialTheme.typography.labelMedium,
					color = MaterialTheme.colorScheme.primary,
					modifier = Modifier
						.clip(NemuriTheme.shape(8.dp))
						.clickable(onClick = onAction)
						.padding(horizontal = 6.dp, vertical = 4.dp),
				)
			}
		}
	}
}

@Composable
internal fun HubUpdatePosterCard(
	entry: FeedEntryItem,
	cornerRadiusDp: Int,
	aspectRatio: Float,
	sharedCoverKey: String,
	onOpenDetails: () -> Unit,
	onOpenLatestChapter: () -> Unit,
) {
	val manga = entry.logItem.manga
	val isNew = entry.logItem.isNew
	val safeCorner = if (NemuriTheme.isSharpTacticalGeometry) 0 else cornerRadiusDp.coerceIn(0, 24)
	val coverShape = NemuriTheme.shape(safeCorner.dp)
	Column(
		modifier = Modifier.width(112.dp),
		verticalArrangement = Arrangement.spacedBy(5.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(aspectRatio)
				.clip(coverShape)
				.border(
					width = if (isNew) 1.2.dp else 1.dp,
					color = if (isNew) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else NemuriTheme.colors.border,
					shape = coverShape,
				)
				.clickable(onClick = onOpenDetails),
		) {
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				modifier = Modifier
					.fillMaxSize()
					.nemuriSharedCover(sharedCoverKey, safeCorner.dp),
			)
			if (isNew || entry.newChaptersCount > 0) {
				Row(
					modifier = Modifier
						.align(Alignment.TopStart)
						.padding(cornerSafeBadgeInset(safeCorner)),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					val dotShape = NemuriTheme.shapes.pillOrSquare
					if (isNew) {
						Box(
							modifier = Modifier
								.size(7.dp)
								.background(MaterialTheme.colorScheme.primary, dotShape)
								.border(1.dp, NemuriTheme.colors.dock, dotShape),
						)
					}
					if (entry.newChaptersCount > 0) {
						Surface(
							color = if (isNew) MaterialTheme.colorScheme.primary else NemuriTheme.colors.dock.copy(alpha = 0.88f),
							shape = NemuriTheme.shape(6.dp),
						) {
							NonWrappingBadgeText(
								text = "+${entry.newChaptersCount}",
								color = if (isNew) MaterialTheme.colorScheme.onPrimary else NemuriTheme.colors.textPrimary,
								fontSizeSp = 9f,
								modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
							)
						}
					}
				}
			}
		}
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.clip(NemuriTheme.shape(6.dp))
				.clickable(onClick = onOpenLatestChapter)
				.padding(horizontal = 2.dp),
			verticalArrangement = Arrangement.spacedBy(2.dp),
		) {
			Text(
				text = manga.title,
				style = MaterialTheme.typography.labelMedium,
				color = NemuriTheme.colors.textPrimary,
				minLines = 2,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				text = entry.shortChapterLabel.ifBlank { entry.sourceTitle },
				style = MaterialTheme.typography.labelSmall,
				color = if (isNew) MaterialTheme.colorScheme.primary else NemuriTheme.colors.textDim,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

@Composable
internal fun ContinueReadingCard(
	item: ContinueReadingItem,
	cornerRadiusDp: Int,
	@Suppress("UNUSED_PARAMETER") aspectRatio: Float,
	sharedCoverKey: String,
	onResume: () -> Unit,
	onOpenDetails: () -> Unit,
) {
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	val safeCorner = if (isSharp) 0 else cornerRadiusDp.coerceIn(0, 16)
	val cardShape = NemuriTheme.shape(safeCorner.dp)
	val thumbCorner = if (isSharp) 0 else (safeCorner - 4).coerceIn(4, 12)
	val thumbShape = NemuriTheme.shape(thumbCorner.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = cardShape,
		border = BorderStroke(
			1.dp,
			if (isSharp) NemuriTheme.colors.border else NemuriTheme.colors.border.copy(alpha = 0.42f),
		),
		modifier = Modifier
			.width(248.dp)
			.height(106.dp)
			.clip(cardShape)
			.clickable(onClick = onResume),
	) {
		Row(
			modifier = Modifier
				.fillMaxSize()
				.padding(9.dp),
			horizontalArrangement = Arrangement.spacedBy(11.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			MangaCoverImage(
				manga = item.manga,
				coverUrl = item.manga.coverUrl,
				persistShelfThumb = true,
				modifier = Modifier
					.size(width = 62.dp, height = 88.dp)
					.clip(thumbShape)
					.nemuriSharedCover(sharedCoverKey, thumbCorner.dp)
					.clickable(onClick = onOpenDetails),
			)
			Column(
				modifier = Modifier
					.weight(1f)
					.fillMaxHeight(),
				verticalArrangement = Arrangement.SpaceBetween,
			) {
				Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(
						text = item.manga.title,
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.textPrimary,
						maxLines = 2,
						overflow = TextOverflow.Ellipsis,
					)
					val smartCue: Pair<String, Color>? = when {
						item.newChaptersBadgeCount > 0 -> "+${item.newChaptersBadgeCount} new" to NemuriTheme.colors.cyan
						item.remainingChapters in 1..3 -> "${item.remainingChapters} ch left" to NemuriTheme.colors.healthy
						item.daysSinceLastRead >= 14 -> "Paused ${item.daysSinceLastRead / 7}w ago" to NemuriTheme.colors.amber
						else -> null
					}
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Text(
							text = item.sourceTitle,
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.weight(1f, fill = false),
						)
						if (smartCue != null) {
							Surface(
								color = smartCue.second.copy(alpha = 0.14f),
								shape = NemuriTheme.pillShape(),
							) {
								Text(
									text = smartCue.first,
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.SemiBold,
									color = smartCue.second,
									maxLines = 1,
									softWrap = false,
									modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
								)
							}
						}
					}
				}
				Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
					LinearProgressIndicator(
						progress = { item.progressBarFraction.coerceIn(0.04f, 1f) },
						color = NemuriTheme.colors.cyan,
						trackColor = NemuriTheme.colors.surfaceElevated,
						modifier = Modifier
							.fillMaxWidth()
							.height(4.dp)
							.clip(NemuriTheme.pillShape()),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = item.progressPercentLabel,
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.cyan,
							maxLines = 1,
							softWrap = false,
						)
						Surface(
							color = NemuriTheme.colors.tealContainer,
							shape = NemuriTheme.pillShape(),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(2.dp),
							) {
								Icon(
									imageVector = Icons.Default.PlayArrow,
									contentDescription = "Resume",
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(12.dp),
								)
								Text(
									text = "Resume",
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.SemiBold,
									color = NemuriTheme.colors.cyan,
									maxLines = 1,
									softWrap = false,
								)
							}
						}
					}
				}
			}
		}
	}
}

@Composable
internal fun HubDiscoveryPosterCard(
	manga: Manga,
	subtitle: String?,
	inLibrary: Boolean,
	cornerRadiusDp: Int,
	aspectRatio: Float,
	sharedCoverKey: String,
	persistShelfThumb: Boolean = false,
	onClick: () -> Unit,
) {
	val safeCorner = if (NemuriTheme.isSharpTacticalGeometry) 0 else cornerRadiusDp.coerceIn(0, 24)
	val coverShape = NemuriTheme.shape(safeCorner.dp)
	Column(
		modifier = Modifier
			.width(114.dp)
			.clickable(onClick = onClick),
		verticalArrangement = Arrangement.spacedBy(5.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(aspectRatio)
				.clip(coverShape)
				.border(
					1.dp,
					if (inLibrary) NemuriTheme.colors.healthy.copy(alpha = 0.65f) else NemuriTheme.colors.border,
					coverShape,
				),
		) {
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				persistShelfThumb = persistShelfThumb,
				modifier = Modifier
					.fillMaxSize()
					.nemuriSharedCover(sharedCoverKey, safeCorner.dp),
			)
			if (inLibrary) {
				Surface(
					color = NemuriTheme.colors.healthy.copy(alpha = 0.92f),
					shape = NemuriTheme.shape(6.dp),
					modifier = Modifier
						.align(Alignment.TopEnd)
						.padding(cornerSafeBadgeInset(safeCorner)),
				) {
					NonWrappingBadgeText(
						text = "SAVED",
						color = NemuriTheme.colors.onCyan,
						fontSizeSp = 8.5f,
						modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
					)
				}
			}
		}
		Text(
			text = manga.title,
			style = MaterialTheme.typography.labelMedium,
			color = NemuriTheme.colors.textPrimary,
			minLines = 2,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.padding(horizontal = 2.dp),
		)
		if (!subtitle.isNullOrBlank()) {
			Text(
				text = subtitle,
				style = MaterialTheme.typography.labelSmall,
				fontSize = 10.sp,
				color = NemuriTheme.colors.textDim,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.padding(horizontal = 2.dp),
			)
		}
	}
}

@Composable
internal fun FeedFilterChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val chipShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.card,
		shape = chipShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan.copy(alpha = 0.7f) else NemuriTheme.colors.border,
				chipShape,
			)
			.clip(chipShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			if (selected) {
				Icon(
					imageVector = Icons.Default.Check,
					contentDescription = null,
					tint = NemuriTheme.colors.cyan,
					modifier = Modifier.size(12.dp),
				)
			}
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textMuted,
				maxLines = 1,
				softWrap = false,
			)
		}
	}
}

@Composable
internal fun FeedEntryCard(
	entry: FeedEntryItem,
	sharedCoverKey: String,
	onOpenDetails: () -> Unit,
	onOpenLatestChapter: () -> Unit,
	onDownload: () -> Unit,
	onMarkRead: () -> Unit,
) {
	val manga = entry.logItem.manga
	val isNew = entry.logItem.isNew
	val cardShape = NemuriTheme.shape(14.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = cardShape,
		modifier = Modifier
			.fillMaxWidth()
			.border(
				1.dp,
				when {
					isNew -> NemuriTheme.colors.cyan.copy(alpha = 0.45f)
					NemuriTheme.isSharpTacticalGeometry -> NemuriTheme.colors.border
					else -> NemuriTheme.colors.border.copy(alpha = 0.42f)
				},
				cardShape,
			)
			.clip(cardShape)
			.clickable(onClick = onOpenLatestChapter),
	) {
		Row(
			modifier = Modifier.padding(10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			val thumbRadius = if (NemuriTheme.isSharpTacticalGeometry) 0.dp else 10.dp
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				modifier = Modifier
					.size(width = 52.dp, height = 74.dp)
					.clip(NemuriTheme.shape(thumbRadius))
					.nemuriSharedCover(sharedCoverKey, thumbRadius)
					.clickable(onClick = onOpenDetails),
			)

			Column(
				modifier = Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(3.dp),
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Text(
						text = manga.title,
						style = MaterialTheme.typography.titleMedium,
						color = NemuriTheme.colors.textPrimary,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f, fill = false),
					)
					if (isNew && entry.newChaptersCount > 0) {
						Surface(
							color = NemuriTheme.colors.cyan,
							shape = NemuriTheme.shape(6.dp),
						) {
							NonWrappingBadgeText(
								text = "+${entry.newChaptersCount}",
								color = NemuriTheme.colors.onCyan,
								modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
							)
						}
					}
				}
				Text(
					text = entry.chaptersSummary,
					style = MaterialTheme.typography.bodySmall,
					color = if (isNew) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textSecondary,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				Text(
					text = "${entry.sourceTitle} • ${entry.timeLabel}",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}

			Column(
				horizontalAlignment = Alignment.End,
				verticalArrangement = Arrangement.spacedBy(2.dp),
			) {
				IconButton(
					onClick = onDownload,
					modifier = Modifier.size(32.dp),
				) {
					Icon(
						imageVector = Icons.Default.Download,
						contentDescription = "Download chapters",
						tint = NemuriTheme.colors.textSecondary,
						modifier = Modifier.size(18.dp),
					)
				}
				IconButton(
					onClick = onMarkRead,
					modifier = Modifier.size(32.dp),
				) {
					Icon(
						imageVector = Icons.Default.Check,
						contentDescription = if (isNew) "Mark read" else "Remove from feed",
						tint = if (isNew) NemuriTheme.colors.cyan else NemuriTheme.colors.textDim,
						modifier = Modifier.size(18.dp),
					)
				}
			}
		}
	}
}
