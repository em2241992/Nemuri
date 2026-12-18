package org.nemuri.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
fun BatchLibrarySelectionBar(
	selectedCount: Int,
	onSelectAll: () -> Unit,
	onClear: () -> Unit,
	onAddSelectedToLibrary: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val barShape = NemuriTheme.shapes.cardShape
	Surface(
		color = NemuriTheme.colors.card,
		shape = barShape,
		border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
		shadowElevation = 6.dp,
		modifier = modifier
			.fillMaxWidth()
			.padding(horizontal = 12.dp, vertical = 6.dp),
	) {
		Column(
			modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Text(
					text = "$selectedCount Selected",
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.Bold,
					color = MaterialTheme.colorScheme.primary,
				)
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					TextButton(
						onClick = {
							NemuriHaptics.click(context)
							onSelectAll()
						},
						contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
					) {
						Icon(
							imageVector = Icons.Default.SelectAll,
							contentDescription = null,
							tint = NemuriTheme.colors.textSecondary,
							modifier = Modifier.size(16.dp),
						)
						Text(
							text = " Select All",
							style = MaterialTheme.typography.labelMedium,
							color = NemuriTheme.colors.textSecondary,
						)
					}
					IconButton(
						onClick = {
							NemuriHaptics.click(context)
							onClear()
						},
						modifier = Modifier.size(32.dp),
					) {
						Icon(
							imageVector = Icons.Default.Close,
							contentDescription = "Clear selection",
							tint = NemuriTheme.colors.textMuted,
							modifier = Modifier.size(18.dp),
						)
					}
				}
			}
			Button(
				onClick = {
					NemuriHaptics.click(context)
					onAddSelectedToLibrary()
				},
				shape = NemuriTheme.shapes.tileShape,
				colors = ButtonDefaults.buttonColors(
					containerColor = MaterialTheme.colorScheme.primary,
					contentColor = MaterialTheme.colorScheme.onPrimary,
				),
				modifier = Modifier
					.fillMaxWidth()
					.height(40.dp),
			) {
				Icon(
					imageVector = Icons.Default.LibraryAdd,
					contentDescription = null,
					modifier = Modifier.size(17.dp),
				)
				Text(
					text = "  Add Selected ($selectedCount) to Library",
					style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.Bold,
				)
			}
		}
	}
}

@Composable
fun BatchCategoryPickerDialog(
	selectedCount: Int,
	categories: List<FavouriteCategory>,
	defaultCategoryId: Long = 0L,
	onConfirm: (Set<Long>) -> Unit,
	onDismiss: () -> Unit,
) {
	val context = LocalContext.current
	val checkedMap = remember(categories, defaultCategoryId) {
		mutableStateMapOf<Long, Boolean>().apply {
			val initial = categories.firstOrNull { it.id == defaultCategoryId } ?: categories.firstOrNull()
			if (initial != null) {
				put(initial.id, true)
			}
		}
	}
	val tileShape = NemuriTheme.shapes.tileShape
	NemuriCenteredDialog(
		title = "Add $selectedCount Series to Library",
		subtitle = if (categories.isEmpty()) {
			"Will be added to your default Reading category"
		} else {
			"Select one or more categories"
		},
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				verticalAlignment = Alignment.CenterVertically,
			) {
				TextButton(onClick = onDismiss) {
					Text("Cancel", color = NemuriTheme.colors.textMuted)
				}
				Button(
					onClick = {
						NemuriHaptics.heavyClick(context)
						val chosen = checkedMap.filterValues { it }.keys.toSet()
						onConfirm(chosen)
					},
					shape = tileShape,
					colors = ButtonDefaults.buttonColors(
						containerColor = MaterialTheme.colorScheme.primary,
						contentColor = MaterialTheme.colorScheme.onPrimary,
					),
				) {
					Text("Confirm Add", fontWeight = FontWeight.Bold)
				}
			}
		},
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			if (categories.isEmpty()) {
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = tileShape,
					border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						text = "Default Shelf • Reading",
						style = MaterialTheme.typography.bodyMedium,
						fontWeight = FontWeight.Medium,
						color = NemuriTheme.colors.textPrimary,
						modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
					)
				}
			} else {
				categories.forEach { cat ->
					val isChecked = checkedMap[cat.id] == true
					Surface(
						color = if (isChecked) {
							MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
						} else {
							NemuriTheme.colors.surfaceElevated
						},
						shape = tileShape,
						border = BorderStroke(
							1.dp,
							if (isChecked) MaterialTheme.colorScheme.primary else NemuriTheme.colors.border,
						),
						modifier = Modifier
							.fillMaxWidth()
							.clip(tileShape)
							.clickable {
								NemuriHaptics.click(context)
								checkedMap[cat.id] = !isChecked
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Checkbox(
								checked = isChecked,
								onCheckedChange = { checked ->
									NemuriHaptics.click(context)
									checkedMap[cat.id] = checked
								},
								colors = CheckboxDefaults.colors(
									checkedColor = MaterialTheme.colorScheme.primary,
									checkmarkColor = MaterialTheme.colorScheme.onPrimary,
								),
							)
							Text(
								text = cat.title,
								style = MaterialTheme.typography.bodyMedium,
								fontWeight = FontWeight.Medium,
								color = NemuriTheme.colors.textPrimary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
						}
					}
				}
			}
		}
	}
}
