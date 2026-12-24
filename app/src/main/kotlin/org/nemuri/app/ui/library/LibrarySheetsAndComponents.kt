package org.nemuri.app.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import org.nemuri.app.core.os.NemuriHaptics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import org.nemuri.app.ui.components.NemuriCenteredDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.prefs.CoverAspectRatio
import org.koitharu.kotatsu.core.prefs.GridGutterDensity
import org.koitharu.kotatsu.core.prefs.MangaCardStyle
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
internal fun ManageCategoriesModalSheet(
	categories: List<FavouriteCategory>,
	categoryCounts: Map<Long, Int>,
	onCreateNew: () -> Unit,
	onRename: (FavouriteCategory, String) -> Unit,
	onMoveUp: (FavouriteCategory) -> Unit,
	onMoveDown: (FavouriteCategory) -> Unit,
	onToggleVisible: (FavouriteCategory, Boolean) -> Unit,
	onToggleTracking: (FavouriteCategory, Boolean) -> Unit,
	onToggleAutoDownload: (FavouriteCategory, Boolean) -> Unit,
	onDelete: (FavouriteCategory) -> Unit,
	onDismiss: () -> Unit,
) {
	var renamingCategory by remember { mutableStateOf<FavouriteCategory?>(null) }
	var renameText by rememberSaveable { mutableStateOf("") }
	var deletingCategory by remember { mutableStateOf<FavouriteCategory?>(null) }

	NemuriCenteredDialog(
		title = "Manage Categories",
		subtitle = "${categories.size} categories configured",
		onDismiss = onDismiss,
		footer = {
			Button(
				onClick = onCreateNew,
				colors = ButtonDefaults.buttonColors(
					containerColor = NemuriTheme.colors.cyan,
					contentColor = NemuriTheme.colors.onCyan,
				),
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
				Spacer(modifier = Modifier.width(6.dp))
				Text("Create New Category", fontWeight = FontWeight.Bold)
			}
		},
	) {
		if (categories.isEmpty()) {
			Text(
				text = "No custom categories yet. Create one below to organize your library.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
				modifier = Modifier.padding(vertical = 12.dp),
			)
		} else {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(max = 420.dp)
					.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				categories.forEachIndexed { index, cat ->
					val cardShape = NemuriTheme.shape(14.dp)
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = cardShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier.fillMaxWidth(),
					) {
						Column(
							modifier = Modifier.padding(10.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = cat.title,
										style = MaterialTheme.typography.titleSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									Text(
										text = "${categoryCounts[cat.id] ?: 0} titles",
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.textSecondary,
									)
								}
								IconButton(
									onClick = { onMoveUp(cat) },
									enabled = index > 0,
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.ArrowUpward,
										contentDescription = "Move up",
										tint = if (index > 0) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textSecondary.copy(alpha = 0.35f),
										modifier = Modifier.size(17.dp),
									)
								}
								IconButton(
									onClick = { onMoveDown(cat) },
									enabled = index < categories.lastIndex,
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.ArrowDownward,
										contentDescription = "Move down",
										tint = if (index < categories.lastIndex) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textSecondary.copy(alpha = 0.35f),
										modifier = Modifier.size(17.dp),
									)
								}
								IconButton(
									onClick = {
										renameText = cat.title
										renamingCategory = cat
									},
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.Edit,
										contentDescription = "Rename",
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(17.dp),
									)
								}
								IconButton(
									onClick = { deletingCategory = cat },
									modifier = Modifier.size(38.dp),
								) {
									Icon(
										imageVector = Icons.Default.DeleteOutline,
										contentDescription = "Delete",
										tint = NemuriTheme.colors.danger,
										modifier = Modifier.size(17.dp),
									)
								}
							}
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.horizontalScroll(rememberScrollState()),
								horizontalArrangement = Arrangement.spacedBy(6.dp),
							) {
								CategoryOptionToggleChip(
									label = "Visible",
									selected = cat.isVisibleInLibrary,
									onClick = { onToggleVisible(cat, !cat.isVisibleInLibrary) },
								)
								CategoryOptionToggleChip(
									label = "Track Updates",
									selected = cat.isTrackingEnabled,
									onClick = { onToggleTracking(cat, !cat.isTrackingEnabled) },
								)
								CategoryOptionToggleChip(
									label = "Auto-Download",
									selected = cat.isNewChaptersDownloadEnabled,
									onClick = { onToggleAutoDownload(cat, !cat.isNewChaptersDownloadEnabled) },
								)
							}
						}
					}
				}
			}
		}
	}

	renamingCategory?.let { target ->
		NemuriCenteredDialog(
			title = "Rename Category",
			subtitle = "Enter a new name for \"${target.title}\"",
			onDismiss = { renamingCategory = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { renamingCategory = null }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							onRename(target, renameText)
							renamingCategory = null
						},
						enabled = renameText.isNotBlank() && renameText.trim() != target.title,
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
					) {
						Text("Save", fontWeight = FontWeight.Bold)
					}
				}
			},
		) {
			OutlinedTextField(
				value = renameText,
				onValueChange = { renameText = it },
				label = { Text("Category name") },
				singleLine = true,
				modifier = Modifier.fillMaxWidth(),
			)
		}
	}

	deletingCategory?.let { target ->
		NemuriCenteredDialog(
			title = "Delete \"${target.title}\"?",
			subtitle = "Library category",
			onDismiss = { deletingCategory = null },
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(onClick = { deletingCategory = null }) {
						Text("Cancel", color = NemuriTheme.colors.textSecondary)
					}
					Button(
						onClick = {
							onDelete(target)
							deletingCategory = null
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
				text = "This removes the category label. Manga inside will stay in your library.",
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textSecondary,
			)
		}
	}
}

@Composable
private fun CategoryOptionToggleChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.card,
		shape = pillShape,
		border = BorderStroke(
			1.dp,
			if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
		),
		modifier = Modifier
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
				fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
			)
		}
	}
}

@Composable
internal fun ContextualBarAction(
	icon: ImageVector,
	label: String,
	tint: Color = NemuriTheme.colors.textPrimary,
	onClick: () -> Unit,
) {
	Column(
		modifier = Modifier
			.clip(NemuriTheme.shape(14.dp))
			.clickable(onClick = onClick)
			.padding(horizontal = 10.dp, vertical = 6.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(2.dp),
	) {
		Icon(
			imageVector = icon,
			contentDescription = label,
			tint = tint,
			modifier = Modifier.size(20.dp),
		)
		Text(
			text = label,
			style = MaterialTheme.typography.labelSmall,
			color = tint,
			maxLines = 1,
			softWrap = false,
		)
	}
}

@Composable
internal fun LibraryCategoryPill(
	label: String,
	count: Int?,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.card,
		shape = pillShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				pillShape,
			)
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(5.dp),
		) {
			Text(
				text = label,
				style = MaterialTheme.typography.labelMedium,
				fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
				color = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.textPrimary,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (count != null) {
				Surface(
					color = if (selected) {
						NemuriTheme.colors.onCyan.copy(alpha = 0.20f)
					} else {
						NemuriTheme.colors.secondaryContainer
					},
					shape = pillShape,
				) {
					Text(
						text = count.toString(),
						style = MaterialTheme.typography.labelSmall,
						fontSize = 10.sp,
						fontWeight = FontWeight.Bold,
						color = if (selected) NemuriTheme.colors.onCyan else NemuriTheme.colors.secondary,
						maxLines = 1,
						modifier = Modifier.padding(horizontal = 5.dp, vertical = 0.5.dp),
					)
				}
			}
		}
	}
}

@Composable
internal fun LibraryStatusChip(
	label: String,
	dotColor: Color?,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val activeTint = dotColor ?: NemuriTheme.colors.cyan
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) activeTint.copy(alpha = 0.16f) else Color.Transparent,
		shape = pillShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) activeTint else NemuriTheme.colors.border.copy(alpha = 0.85f),
				pillShape,
			)
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(5.dp),
		) {
			if (dotColor != null) {
				Box(
					modifier = Modifier
						.size(6.5.dp)
						.background(dotColor, NemuriTheme.shapes.pillOrSquare),
				)
			}
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
				color = if (selected) activeTint else NemuriTheme.colors.textSecondary,
				maxLines = 1,
				softWrap = false,
			)
		}
	}
}

@Composable
internal fun LibraryChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = pillShape,
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				pillShape,
			)
			.clip(pillShape)
			.clickable(onClick = onClick),
	) {
		Text(
			text = label,
			style = MaterialTheme.typography.labelMedium,
			color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
		)
	}
}

@Composable
internal fun LibrarySheetCompactRow(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val rowShape = NemuriTheme.shape(12.dp)
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = rowShape,
		modifier = Modifier
			.fillMaxWidth()
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				rowShape,
			)
			.clip(rowShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.SpaceBetween,
		) {
			Text(
				text = label,
				style = MaterialTheme.typography.titleSmall,
				color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
			)
			if (selected) {
				Icon(Icons.Default.Check, null, tint = NemuriTheme.colors.cyan, modifier = Modifier.size(18.dp))
			}
		}
	}
}

@Composable
internal fun LibraryBadgeToggleRow(
	title: String,
	subtitle: String,
	checked: Boolean,
	onCheckedChange: (Boolean) -> Unit,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.clip(NemuriTheme.shape(10.dp))
			.clickable { onCheckedChange(!checked) }
			.padding(vertical = 2.dp),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
			Text(
				text = title,
				style = MaterialTheme.typography.bodyMedium,
				fontWeight = FontWeight.Medium,
				color = NemuriTheme.colors.textPrimary,
			)
			Text(
				text = subtitle,
				style = MaterialTheme.typography.labelSmall,
				color = NemuriTheme.colors.textMuted,
			)
		}
		Switch(
			checked = checked,
			onCheckedChange = onCheckedChange,
			colors = SwitchDefaults.colors(
				checkedThumbColor = NemuriTheme.colors.onCyan,
				checkedTrackColor = NemuriTheme.colors.cyan,
			),
		)
	}
}

@Composable
internal fun CardStyleDiagramCanvas(
	style: MangaCardStyle,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val accent = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary
	val frame = if (selected) NemuriTheme.colors.cyan.copy(alpha = 0.55f) else NemuriTheme.colors.border
	Canvas(modifier = modifier) {
		val stroke = Stroke(width = 1.4.dp.toPx())
		when (style) {
			MangaCardStyle.COMPACT -> {
				val w = size.width * 0.62f
				val h = size.height * 0.90f
				val left = (size.width - w) * 0.5f
				val top = (size.height - h) * 0.5f
				drawRoundRect(frame, Offset(left, top), Size(w, h), CornerRadius(4.dp.toPx()), stroke)
				drawRoundRect(
					color = accent.copy(alpha = 0.45f),
					topLeft = Offset(left + 3.dp.toPx(), top + h * 0.68f),
					size = Size(w - 6.dp.toPx(), h * 0.22f),
					cornerRadius = CornerRadius(2.dp.toPx()),
				)
			}
			MangaCardStyle.COMFORTABLE -> {
				val w = size.width * 0.60f
				val coverH = size.height * 0.68f
				val left = (size.width - w) * 0.5f
				drawRoundRect(frame, Offset(left, size.height * 0.04f), Size(w, coverH), CornerRadius(4.dp.toPx()), stroke)
				drawRoundRect(
					color = accent,
					topLeft = Offset(left, size.height * 0.80f),
					size = Size(w * 0.90f, 3.dp.toPx()),
					cornerRadius = CornerRadius(1.5.dp.toPx()),
				)
				drawRoundRect(
					color = accent.copy(alpha = 0.55f),
					topLeft = Offset(left, size.height * 0.90f),
					size = Size(w * 0.62f, 2.5.dp.toPx()),
					cornerRadius = CornerRadius(1.5.dp.toPx()),
				)
			}
			MangaCardStyle.DETAILED_LIST -> {
				val rowH = size.height * 0.40f
				listOf(size.height * 0.06f, size.height * 0.54f).forEach { y ->
					drawRoundRect(frame, Offset(0f, y), Size(size.width, rowH), CornerRadius(3.dp.toPx()), stroke)
					val thumbW = rowH * 0.68f
					drawRoundRect(
						color = accent.copy(alpha = 0.45f),
						topLeft = Offset(3.dp.toPx(), y + 2.5.dp.toPx()),
						size = Size(thumbW, rowH - 5.dp.toPx()),
						cornerRadius = CornerRadius(2.dp.toPx()),
					)
					drawRoundRect(
						color = accent,
						topLeft = Offset(thumbW + 7.dp.toPx(), y + rowH * 0.30f),
						size = Size(size.width - thumbW - 11.dp.toPx(), 2.5.dp.toPx()),
						cornerRadius = CornerRadius(1.2.dp.toPx()),
					)
				}
			}
		}
	}
}

@Composable
internal fun AspectRatioDiagramCanvas(
	ratio: CoverAspectRatio,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val accent = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary
	Canvas(modifier = modifier) {
		val h = size.height * 0.90f
		val w = (h * ratio.ratio).coerceAtMost(size.width * 0.94f)
		val left = (size.width - w) * 0.5f
		val top = (size.height - h) * 0.5f
		drawRoundRect(
			color = accent.copy(alpha = 0.22f),
			topLeft = Offset(left, top),
			size = Size(w, h),
			cornerRadius = CornerRadius(3.dp.toPx()),
		)
		drawRoundRect(
			color = accent,
			topLeft = Offset(left, top),
			size = Size(w, h),
			cornerRadius = CornerRadius(3.dp.toPx()),
			style = Stroke(width = 1.4.dp.toPx()),
		)
	}
}

@Composable
internal fun GutterDensityDiagramCanvas(
	density: GridGutterDensity,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val accent = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary
	Canvas(modifier = modifier) {
		val gap = when (density) {
			GridGutterDensity.COMPACT -> 2.dp.toPx()
			GridGutterDensity.STANDARD -> 4.5.dp.toPx()
			GridGutterDensity.RELAXED -> 7.dp.toPx()
		}
		val pad = gap * 0.7f
		val cellW = (size.width - pad * 2f - gap) * 0.5f
		val cellH = (size.height - pad * 2f - gap) * 0.5f
		for (r in 0..1) {
			for (c in 0..1) {
				val x = pad + c * (cellW + gap)
				val y = pad + r * (cellH + gap)
				drawRoundRect(
					color = accent.copy(alpha = if (selected) 0.45f else 0.25f),
					topLeft = Offset(x, y),
					size = Size(cellW, cellH),
					cornerRadius = CornerRadius(2.dp.toPx()),
				)
				drawRoundRect(
					color = accent,
					topLeft = Offset(x, y),
					size = Size(cellW, cellH),
					cornerRadius = CornerRadius(2.dp.toPx()),
					style = Stroke(width = 1.1.dp.toPx()),
				)
			}
		}
	}
}

@Composable
internal fun LibraryGlobalSearchFooterPill(
	query: String,
	onClick: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	val accent = MaterialTheme.colorScheme.primary
	Box(
		modifier = Modifier
			.fillMaxWidth()
			.padding(top = 6.dp, bottom = 4.dp),
		contentAlignment = Alignment.Center,
	) {
			val hapticsContext = androidx.compose.ui.platform.LocalContext.current
			Surface(
			color = accent.copy(alpha = 0.14f),
			shape = pillShape,
			border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
			modifier = Modifier
				.clip(pillShape)
				.clickable {
					org.nemuri.app.core.os.NemuriHaptics.click(hapticsContext)
					onClick()
				},
		) {
			Row(
				modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Icon(
					imageVector = Icons.Rounded.Public,
					contentDescription = null,
					tint = accent,
					modifier = Modifier.size(18.dp),
				)
				Text(
					text = "Search \"$query\" across all installed catalogues",
					style = MaterialTheme.typography.labelLarge,
					color = accent,
					maxLines = 1,
					overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
					modifier = Modifier.weight(1f, fill = false),
				)
				Icon(
					imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
					contentDescription = null,
					tint = accent,
					modifier = Modifier.size(16.dp),
				)
			}
		}
	}
}
