package org.nemuri.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.ui.theme.NemuriTheme

/**
 * Reusable centered pop-up modal container capped at 65% viewport height with a sticky header
 * and optional sticky footer, keeping action dialogs ergonomic and focused.
 */
@Composable
fun NemuriCenteredDialog(
	title: String,
	subtitle: String? = null,
	onDismiss: () -> Unit,
	footer: (@Composable () -> Unit)? = null,
	content: @Composable ColumnScope.() -> Unit,
) {
	val config = LocalConfiguration.current
	val maxDialogHeight = (config.screenHeightDp * NemuriTuningDefaults.CENTERED_MODAL_MAX_HEIGHT).dp
	val shape = NemuriTheme.shape(20.dp)

	Dialog(
		onDismissRequest = onDismiss,
		properties = DialogProperties(usePlatformDefaultWidth = false),
	) {
		Surface(
			color = NemuriTheme.colors.sheet,
			shape = shape,
			border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
			shadowElevation = 18.dp,
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 18.dp)
				.widthIn(max = 520.dp)
				.heightIn(max = maxDialogHeight),
		) {
			Column(modifier = Modifier.fillMaxWidth()) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Column(
						modifier = Modifier
							.weight(1f)
							.padding(end = 8.dp),
						verticalArrangement = Arrangement.spacedBy(2.dp),
					) {
						Text(
							text = title,
							style = MaterialTheme.typography.titleMedium,
							fontWeight = FontWeight.Bold,
							color = MaterialTheme.colorScheme.onSurface,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						if (!subtitle.isNullOrBlank()) {
							Text(
								text = subtitle,
								style = MaterialTheme.typography.labelSmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
					IconButton(
						onClick = onDismiss,
						modifier = Modifier.size(36.dp),
					) {
						Icon(
							imageVector = Icons.Default.Close,
							contentDescription = "Close dialog",
							tint = MaterialTheme.colorScheme.onSurfaceVariant,
							modifier = Modifier.size(18.dp),
						)
					}
				}

				HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

				Column(
					modifier = Modifier
						.weight(1f, fill = false)
						.fillMaxWidth()
						.padding(horizontal = 16.dp, vertical = 12.dp),
					content = content,
				)

				if (footer != null) {
					HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp, vertical = 10.dp),
					) {
						footer()
					}
				}
			}
		}
	}
}
