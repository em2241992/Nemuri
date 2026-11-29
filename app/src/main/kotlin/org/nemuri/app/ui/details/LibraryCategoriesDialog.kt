package org.nemuri.app.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.theme.NemuriTheme

/**
 * Centered 2-column Library Categories pop-up dialog with inline Quick-Add toggle and sticky actions.
 */
@Composable
fun LibraryCategoriesDialog(
	title: String,
	categories: List<FavouriteCategory>,
	memberCategoryIds: Set<Long>,
	isInLibrary: Boolean,
	isQuickAddEnabled: Boolean,
	onToggleCategory: (FavouriteCategory) -> Unit,
	onToggleQuickAdd: (Boolean) -> Unit,
	onNewCategory: () -> Unit,
	onRemoveFromLibrary: () -> Unit,
	onDismiss: () -> Unit,
) {
	val primary = MaterialTheme.colorScheme.primary
	val secondary = MaterialTheme.colorScheme.secondary
	val cardShape = NemuriTheme.shape(12.dp)

	NemuriCenteredDialog(
		title = "Library Categories",
		subtitle = title,
		onDismiss = onDismiss,
		footer = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					OutlinedButton(
						onClick = onNewCategory,
						shape = NemuriTheme.shape(10.dp),
						modifier = Modifier.weight(1f),
					) {
						Icon(
							imageVector = Icons.Default.Add,
							contentDescription = null,
							modifier = Modifier.size(16.dp),
						)
						Spacer(modifier = Modifier.width(4.dp))
						Text("New Category", maxLines = 1, overflow = TextOverflow.Ellipsis)
					}
					Button(
						onClick = onDismiss,
						shape = NemuriTheme.shape(10.dp),
						colors = ButtonDefaults.buttonColors(
							containerColor = primary,
							contentColor = MaterialTheme.colorScheme.onPrimary,
						),
						modifier = Modifier.weight(1f),
					) {
						Text("Done", fontWeight = FontWeight.Bold)
					}
				}
				if (isInLibrary) {
					TextButton(
						onClick = onRemoveFromLibrary,
						modifier = Modifier.align(Alignment.CenterHorizontally),
					) {
						Icon(
							imageVector = Icons.Default.DeleteOutline,
							contentDescription = null,
							tint = NemuriTheme.colors.danger,
							modifier = Modifier.size(16.dp),
						)
						Spacer(modifier = Modifier.width(6.dp))
						Text("Remove from Library", color = NemuriTheme.colors.danger)
					}
				}
			}
		},
	) {
		if (categories.isEmpty()) {
			Text(
				text = "No categories yet. Tap \"New Category\" below to create your first shelf.",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.padding(vertical = 8.dp),
			)
		} else {
			LazyVerticalGrid(
				columns = GridCells.Fixed(2),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
				contentPadding = PaddingValues(vertical = 2.dp),
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(max = 260.dp),
			) {
				items(categories, key = { it.id }) { category ->
					val selected = category.id in memberCategoryIds
					Surface(
						color = if (selected) {
							MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
						} else {
							MaterialTheme.colorScheme.surfaceContainer
						},
						shape = cardShape,
						border = BorderStroke(
							width = if (selected) 1.5.dp else 1.dp,
							color = if (selected) secondary else MaterialTheme.colorScheme.outlineVariant,
						),
						modifier = Modifier
							.fillMaxWidth()
							.height(50.dp)
							.clip(cardShape)
							.clickable { onToggleCategory(category) },
					) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 10.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Icon(
								imageVector = if (selected) Icons.Default.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
								contentDescription = null,
								tint = if (selected) secondary else MaterialTheme.colorScheme.onSurfaceVariant,
								modifier = Modifier.size(18.dp),
							)
							Text(
								text = category.title,
								style = MaterialTheme.typography.labelLarge,
								fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
								color = MaterialTheme.colorScheme.onSurface,
								maxLines = 2,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
						}
					}
				}
			}
		}

		Spacer(modifier = Modifier.height(10.dp))
		HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
		Spacer(modifier = Modifier.height(6.dp))

		Row(
			modifier = Modifier
				.fillMaxWidth()
				.clip(NemuriTheme.shape(10.dp))
				.clickable { onToggleQuickAdd(!isQuickAddEnabled) }
				.padding(horizontal = 4.dp, vertical = 4.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.SpaceBetween,
		) {
			Column(
				modifier = Modifier
					.weight(1f)
					.padding(end = 10.dp),
			) {
				Text(
					text = "One-Tap Quick Add",
					style = MaterialTheme.typography.bodyMedium,
					fontWeight = FontWeight.Medium,
					color = MaterialTheme.colorScheme.onSurface,
				)
				Text(
					text = "Tap saves to default category; long-press opens this dialog",
					style = MaterialTheme.typography.labelSmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}
			Switch(
				checked = isQuickAddEnabled,
				onCheckedChange = onToggleQuickAdd,
				colors = SwitchDefaults.colors(
					checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
					checkedTrackColor = primary,
				),
			)
		}
	}
}
