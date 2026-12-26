package org.nemuri.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.koitharu.kotatsu.core.db.DatabaseMaintenanceRunState
import org.nemuri.app.ui.theme.NemuriTheme

/**
 * Full-screen, non-dismissible blocking overlay displayed whenever SQLite database
 * maintenance/compaction (`VACUUM`) holds the maintenance lock.
 */
@Composable
fun DatabaseMaintenanceLockOverlay(
	runState: DatabaseMaintenanceRunState,
) {
	if (!runState.isRunning) return

	BackHandler(enabled = true) {
		// Block hardware/gesture back while database compaction runs.
	}

	Dialog(
		onDismissRequest = {},
		properties = DialogProperties(
			dismissOnBackPress = false,
			dismissOnClickOutside = false,
			usePlatformDefaultWidth = false,
			decorFitsSystemWindows = false,
		),
	) {
		val view = LocalView.current
		DisposableEffect(view) {
			val prevKeepScreenOn = view.keepScreenOn
			view.keepScreenOn = true
			onDispose {
				view.keepScreenOn = prevKeepScreenOn
			}
		}

		Box(
			modifier = Modifier
				.fillMaxSize()
				.background(Color.Black.copy(alpha = 0.92f))
				.clickable(
					indication = null,
					interactionSource = remember { MutableInteractionSource() },
				) {},
			contentAlignment = Alignment.Center,
		) {
			Surface(
				color = NemuriTheme.colors.sheet,
				shape = NemuriTheme.shape(20.dp),
				border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
				shadowElevation = 24.dp,
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 24.dp)
					.widthIn(max = 460.dp),
			) {
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.padding(22.dp),
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.spacedBy(14.dp),
				) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Icon(
							imageVector = Icons.Default.Lock,
							contentDescription = null,
							tint = MaterialTheme.colorScheme.error,
							modifier = Modifier.size(22.dp),
						)
						Text(
							text = "Database Compaction Running",
							style = MaterialTheme.typography.titleMedium,
							fontWeight = FontWeight.Bold,
							color = NemuriTheme.colors.textPrimary,
						)
					}

					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.Center,
						modifier = Modifier.fillMaxWidth(),
					) {
						CircularProgressIndicator(
							color = NemuriTheme.colors.cyan,
							strokeWidth = 3.dp,
							modifier = Modifier.size(24.dp),
						)
						Spacer(Modifier.width(12.dp))
						Text(
							text = runState.statusMessage.ifBlank { "Checking & compacting database…" },
							style = MaterialTheme.typography.bodyMedium,
							color = NemuriTheme.colors.textSecondary,
						)
					}

					Surface(
						color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
						shape = NemuriTheme.shape(14.dp),
						border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
						modifier = Modifier.fillMaxWidth(),
					) {
						Column(
							modifier = Modifier.padding(14.dp),
							verticalArrangement = Arrangement.spacedBy(6.dp),
						) {
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								Icon(
									imageVector = Icons.Default.Warning,
									contentDescription = null,
									tint = MaterialTheme.colorScheme.error,
									modifier = Modifier.size(18.dp),
								)
								Text(
									text = "All App Activity Locked",
									style = MaterialTheme.typography.labelLarge,
									fontWeight = FontWeight.Bold,
									color = MaterialTheme.colorScheme.error,
								)
							}
							Text(
								text = "Do NOT close, swipe away, restart, or force-stop Nemuri until compaction finishes. Interrupting SQLite VACUUM could permanently corrupt your database.",
								style = MaterialTheme.typography.bodySmall,
								color = NemuriTheme.colors.textPrimary,
							)
						}
					}

					Text(
						text = "Screen will stay awake automatically. Normal app controls will resume as soon as compaction completes.",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
						textAlign = TextAlign.Center,
					)
				}
			}
		}
	}
}
