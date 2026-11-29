package org.nemuri.app.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.ai.domain.CharacterCodexAnswer
import org.koitharu.kotatsu.ai.domain.CodexContextSlice
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.theme.NemuriTheme

/**
 * Centered Pop-Up Spoiler-Safe `"Who Is This Again?"` Character & Term Codex dialog
 * shared by Details Screen and Reader.
 */
@Composable
fun CharacterCodexDialog(
	mangaTitle: String,
	codexContext: CodexContextSlice?,
	codexAnswer: CharacterCodexAnswer?,
	isLoading: Boolean,
	onAskEntity: (String) -> Unit,
	onDismiss: () -> Unit,
) {
	var query by rememberSaveable { mutableStateOf("") }
	val pillShape = NemuriTheme.pillShape()
	val inputShape = NemuriTheme.shape(12.dp)
	val cardShape = NemuriTheme.shape(14.dp)

	val quarantineLabel = codexAnswer?.quarantinedChapterLabel
		?: codexContext?.quarantinedChapterLabel
		?: "Synopsis Only"

	NemuriCenteredDialog(
		title = "Who Is This Again?",
		subtitle = mangaTitle,
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.End,
			) {
				TextButton(onClick = onDismiss) {
					Text("Close", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.Bold)
				}
			}
		},
	) {
		// Spoiler-Safe Quarantine Badge
		Surface(
			color = NemuriTheme.colors.healthy.copy(alpha = 0.14f),
			shape = pillShape,
			border = BorderStroke(1.dp, NemuriTheme.colors.healthy.copy(alpha = 0.5f)),
		) {
			Row(
				modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(5.dp),
			) {
				Icon(
					imageVector = Icons.Default.Shield,
					contentDescription = null,
					tint = NemuriTheme.colors.healthy,
					modifier = Modifier.size(14.dp),
				)
				Text(
					text = "Spoiler-Safe: Quarantined to $quarantineLabel",
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = NemuriTheme.colors.healthy,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}

		// Search Input Bar
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = inputShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier
					.weight(1f)
					.height(42.dp),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 11.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(7.dp),
				) {
					Icon(
						imageVector = Icons.Default.Search,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(17.dp),
					)
					Box(modifier = Modifier.weight(1f)) {
						if (query.isEmpty()) {
							Text(
								text = "Ask about a character, faction, or term…",
								style = MaterialTheme.typography.bodySmall,
								color = NemuriTheme.colors.textDim,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
						BasicTextField(
							value = query,
							onValueChange = { query = it },
							singleLine = true,
							textStyle = MaterialTheme.typography.bodyMedium.copy(color = NemuriTheme.colors.textPrimary),
							cursorBrush = SolidColor(NemuriTheme.colors.cyan),
							keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
							keyboardActions = KeyboardActions(
								onSearch = {
									if (query.isNotBlank() && !isLoading) {
										onAskEntity(query.trim())
									}
								},
							),
							modifier = Modifier.fillMaxWidth(),
						)
					}
				}
			}

			Surface(
				color = NemuriTheme.colors.cyan,
				shape = inputShape,
				modifier = Modifier
					.height(42.dp)
					.clip(inputShape)
					.clickable(enabled = query.isNotBlank() && !isLoading) {
						onAskEntity(query.trim())
					},
			) {
				Box(
					modifier = Modifier.padding(horizontal = 13.dp),
					contentAlignment = Alignment.Center,
				) {
					Text(
						text = "Ask",
						style = MaterialTheme.typography.labelLarge,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.onCyan,
					)
				}
			}
		}

		// Suggested Entity Chips (extracted strictly <= currentReadChapter)
		val suggested = codexContext?.suggestedEntities.orEmpty()
		if (suggested.isNotEmpty()) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.horizontalScroll(rememberScrollState()),
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				suggested.forEach { entity ->
					Surface(
						color = NemuriTheme.colors.surfaceElevated,
						shape = pillShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier
							.clip(pillShape)
							.clickable(enabled = !isLoading) {
								query = entity
								onAskEntity(entity)
							},
					) {
						Text(
							text = entity,
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textSecondary,
							maxLines = 1,
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
						)
					}
				}
			}
		}

		when {
			isLoading -> {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(vertical = 16.dp),
					horizontalArrangement = Arrangement.Center,
					verticalAlignment = Alignment.CenterVertically,
				) {
					CircularProgressIndicator(
						color = NemuriTheme.colors.cyan,
						strokeWidth = 2.dp,
						modifier = Modifier.size(22.dp),
					)
					Spacer(Modifier.width(10.dp))
					Text(
						text = "Checking read chapters up to $quarantineLabel…",
						style = MaterialTheme.typography.bodySmall,
						color = NemuriTheme.colors.textMuted,
					)
				}
			}

			codexAnswer != null -> {
				Surface(
					color = NemuriTheme.colors.card,
					shape = cardShape,
					border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier.padding(12.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = codexAnswer.query,
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.cyan,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
							Text(
								text = codexAnswer.engineUsed,
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textMuted,
							)
						}
						Text(
							text = codexAnswer.answerText,
							style = MaterialTheme.typography.bodyMedium,
							color = NemuriTheme.colors.textPrimary,
						)
					}
				}
			}

			else -> {
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = cardShape,
					border = BorderStroke(1.dp, NemuriTheme.colors.border),
					modifier = Modifier.fillMaxWidth(),
				) {
					Row(
						modifier = Modifier.padding(12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Icon(
							imageVector = Icons.AutoMirrored.Filled.MenuBook,
							contentDescription = null,
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(20.dp),
						)
						Text(
							text = "Tap a suggested chip or type any character, faction, or ability name for a 2-sentence spoiler-safe reminder.",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}
			}
		}
	}
}
