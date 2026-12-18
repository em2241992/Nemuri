package org.nemuri.app.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.CharacterCodexAnswer
import org.koitharu.kotatsu.ai.domain.CodexContextSlice
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.theme.NemuriTheme

enum class WhereWasIMode(val label: String) {
	BRIEF("Brief"),
	DETAILED("Detailed"),
	WHO_IS_THIS("Who Is This?"),
}

/**
 * Unified centered pop-up `"Where Was I?"` story recap & spoiler-safe Character Codex dialog
 * shared by [MangaDetailsScreen] and Reader controls / quick-actions.
 */
@Composable
fun WhereWasIDialog(
	mangaTitle: String,
	recap: MangaAiRecapEntity?,
	recapDepth: RecapDepth,
	engineBadgeLabel: String,
	isGeneratingRecap: Boolean,
	codexContext: CodexContextSlice?,
	codexAnswer: CharacterCodexAnswer?,
	isCodexLoading: Boolean,
	isCachedInstant: Boolean = false,
	onSelectDepthAndGenerate: (depth: RecapDepth, quarantineLocked: Boolean, focusQuery: String, forceRefresh: Boolean) -> Unit,
	onLoadCodexContext: (quarantineLocked: Boolean) -> Unit,
	onAskCodex: (query: String, quarantineLocked: Boolean) -> Unit,
	onOpenAiSettings: (() -> Unit)? = null,
	onDismiss: () -> Unit,
) {
	var mode by rememberSaveable {
		mutableStateOf(
			if (recapDepth == RecapDepth.DETAILED) WhereWasIMode.DETAILED else WhereWasIMode.BRIEF,
		)
	}
	var quarantineLocked by rememberSaveable { mutableStateOf(true) }
	var focusOrEntityQuery by rememberSaveable { mutableStateOf("") }

	val pillShape = NemuriTheme.shapes.pillOrSquare
	val cardShape = NemuriTheme.shapes.cardShape
	val chipShape = NemuriTheme.shapes.chipShape
	val tileShape = NemuriTheme.shapes.tileShape

	val checkpointLabel = codexContext?.quarantinedChapterLabel
		?: codexAnswer?.quarantinedChapterLabel
		?: "Current Checkpoint"

	fun triggerCatchMeUp() {
		when (mode) {
			WhereWasIMode.BRIEF -> onSelectDepthAndGenerate(
				RecapDepth.BRIEF,
				quarantineLocked,
				focusOrEntityQuery.trim(),
				true,
			)
			WhereWasIMode.DETAILED -> onSelectDepthAndGenerate(
				RecapDepth.DETAILED,
				quarantineLocked,
				focusOrEntityQuery.trim(),
				true,
			)
			WhereWasIMode.WHO_IS_THIS -> {
				val trimmed = focusOrEntityQuery.trim()
				if (trimmed.isNotEmpty()) {
					onAskCodex(trimmed, quarantineLocked)
				} else {
					onLoadCodexContext(quarantineLocked)
				}
			}
		}
	}

	NemuriCenteredDialog(
		title = "Where Was I?",
		subtitle = mangaTitle,
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
					TextButton(onClick = onDismiss) {
						Text("Close", color = NemuriTheme.colors.textMuted)
					}
					if (onOpenAiSettings != null) {
						TextButton(onClick = onOpenAiSettings) {
							Text("AI Settings", color = NemuriTheme.colors.textSecondary)
						}
					}
				}
				val busy = if (mode == WhereWasIMode.WHO_IS_THIS) isCodexLoading else isGeneratingRecap
				Button(
					onClick = { triggerCatchMeUp() },
					enabled = !busy,
					shape = pillShape,
					colors = ButtonDefaults.buttonColors(
						containerColor = MaterialTheme.colorScheme.primary,
						contentColor = MaterialTheme.colorScheme.onPrimary,
					),
				) {
					Icon(
						imageVector = Icons.Default.Refresh,
						contentDescription = null,
						modifier = Modifier.size(16.dp),
					)
					Spacer(Modifier.width(6.dp))
					Text(
						text = if (mode == WhereWasIMode.WHO_IS_THIS) "Look Up" else "Catch Me Up",
						fontWeight = FontWeight.Bold,
					)
				}
			}
		},
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
		// 3-Segment Mode Bar: Brief | Detailed | Who Is This?
		Surface(
			color = NemuriTheme.colors.surfaceElevated,
			shape = pillShape,
			border = BorderStroke(1.dp, NemuriTheme.colors.border),
			modifier = Modifier.fillMaxWidth(),
		) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(3.dp),
				horizontalArrangement = Arrangement.spacedBy(3.dp),
			) {
				WhereWasIMode.entries.forEach { tab ->
					val selected = mode == tab
					Box(
						modifier = Modifier
							.weight(1f)
							.clip(pillShape)
							.background(
								if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
							)
							.clickable {
								mode = tab
								when (tab) {
									WhereWasIMode.BRIEF -> onSelectDepthAndGenerate(
										RecapDepth.BRIEF,
										quarantineLocked,
										focusOrEntityQuery.trim(),
										false,
									)
									WhereWasIMode.DETAILED -> onSelectDepthAndGenerate(
										RecapDepth.DETAILED,
										quarantineLocked,
										focusOrEntityQuery.trim(),
										false,
									)
									WhereWasIMode.WHO_IS_THIS -> onLoadCodexContext(quarantineLocked)
								}
							}
							.padding(vertical = 8.dp, horizontal = 6.dp),
						contentAlignment = Alignment.Center,
					) {
						Text(
							text = tab.label,
							style = MaterialTheme.typography.labelMedium,
							fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
							color = if (selected) MaterialTheme.colorScheme.onPrimary else NemuriTheme.colors.textSecondary,
							maxLines = 1,
							softWrap = false,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}
			}
		}

		// Spoiler-Safe Lock Toggle Row
		val lockColor = if (quarantineLocked) NemuriTheme.colors.healthy else NemuriTheme.colors.amber
		Surface(
			color = lockColor.copy(alpha = 0.12f),
			shape = cardShape,
			border = BorderStroke(1.dp, lockColor.copy(alpha = 0.45f)),
			modifier = Modifier.fillMaxWidth(),
		) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 12.dp, vertical = 8.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Icon(
					imageVector = if (quarantineLocked) Icons.Default.Lock else Icons.Default.LockOpen,
					contentDescription = null,
					tint = lockColor,
					modifier = Modifier.size(18.dp),
				)
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = "Spoiler-Safe Lock",
						style = MaterialTheme.typography.labelLarge,
						fontWeight = FontWeight.SemiBold,
						color = NemuriTheme.colors.textPrimary,
					)
					Text(
						text = if (quarantineLocked) {
							"Quarantined up to $checkpointLabel"
						} else {
							"Full Series Context / Spoilers Allowed"
						},
						style = MaterialTheme.typography.labelSmall,
						color = lockColor,
						maxLines = 2,
						overflow = TextOverflow.Ellipsis,
					)
				}
				Switch(
					checked = quarantineLocked,
					onCheckedChange = { locked ->
						quarantineLocked = locked
						onLoadCodexContext(locked)
						when (mode) {
							WhereWasIMode.BRIEF -> onSelectDepthAndGenerate(
								RecapDepth.BRIEF,
								locked,
								focusOrEntityQuery.trim(),
								true,
							)
							WhereWasIMode.DETAILED -> onSelectDepthAndGenerate(
								RecapDepth.DETAILED,
								locked,
								focusOrEntityQuery.trim(),
								true,
							)
							WhereWasIMode.WHO_IS_THIS -> {
								val trimmed = focusOrEntityQuery.trim()
								if (trimmed.isNotEmpty()) onAskCodex(trimmed, locked)
							}
						}
					},
					colors = SwitchDefaults.colors(
						checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
						checkedTrackColor = MaterialTheme.colorScheme.primary,
					),
				)
			}
		}

		// Optional Focus / Character Entity Input
		Surface(
			color = NemuriTheme.colors.surfaceElevated,
			shape = tileShape,
			border = BorderStroke(1.dp, NemuriTheme.colors.border),
			modifier = Modifier.fillMaxWidth(),
		) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 12.dp, vertical = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(
					imageVector = Icons.Default.Search,
					contentDescription = null,
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(18.dp),
				)
				Spacer(Modifier.width(8.dp))
				Box(modifier = Modifier.weight(1f)) {
					if (focusOrEntityQuery.isEmpty()) {
						Text(
							text = if (mode == WhereWasIMode.WHO_IS_THIS) {
								"Enter character, faction, or ability…"
							} else {
								"Optional focus (character, arc, mystery)…"
							},
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textDim,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
					BasicTextField(
						value = focusOrEntityQuery,
						onValueChange = { focusOrEntityQuery = it },
						singleLine = true,
						textStyle = MaterialTheme.typography.bodyMedium.copy(color = NemuriTheme.colors.textPrimary),
						cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
						keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
						keyboardActions = KeyboardActions(onSearch = { triggerCatchMeUp() }),
						modifier = Modifier.fillMaxWidth(),
					)
				}
				if (focusOrEntityQuery.isNotBlank()) {
					IconButton(
						onClick = { focusOrEntityQuery = "" },
						modifier = Modifier.size(28.dp),
					) {
						Icon(
							imageVector = Icons.Default.Close,
							contentDescription = "Clear query",
							tint = NemuriTheme.colors.textMuted,
							modifier = Modifier.size(16.dp),
						)
					}
					Spacer(Modifier.width(4.dp))
					Surface(
						color = NemuriTheme.colors.tealContainer,
						shape = pillShape,
						modifier = Modifier
							.clip(pillShape)
							.clickable { triggerCatchMeUp() },
					) {
						Text(
							text = "Ask",
							style = MaterialTheme.typography.labelMedium,
							fontWeight = FontWeight.Bold,
							color = MaterialTheme.colorScheme.primary,
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
						)
					}
				}
			}
		}

		// Quick Entity / Focus Chips
		val suggestions = codexContext?.suggestedEntities.orEmpty()
		if (suggestions.isNotEmpty()) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.horizontalScroll(rememberScrollState()),
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				suggestions.forEach { entity ->
					val selected = focusOrEntityQuery.equals(entity, ignoreCase = true)
					Surface(
						color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
						shape = chipShape,
						border = BorderStroke(
							1.dp,
							if (selected) MaterialTheme.colorScheme.primary else NemuriTheme.colors.border,
						),
						modifier = Modifier
							.clip(chipShape)
							.clickable {
								focusOrEntityQuery = entity
								if (mode == WhereWasIMode.WHO_IS_THIS) {
									onAskCodex(entity, quarantineLocked)
								} else {
									onSelectDepthAndGenerate(
										if (mode == WhereWasIMode.DETAILED) RecapDepth.DETAILED else RecapDepth.BRIEF,
										quarantineLocked,
										entity,
										true,
									)
								}
							},
					) {
						Text(
							text = entity,
							style = MaterialTheme.typography.labelMedium,
							color = if (selected) MaterialTheme.colorScheme.primary else NemuriTheme.colors.textSecondary,
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
						)
					}
				}
			}
		}

		// Scrollable AI Output Area
		Surface(
			color = NemuriTheme.colors.card,
			shape = cardShape,
			border = BorderStroke(1.dp, NemuriTheme.colors.border),
			modifier = Modifier
				.fillMaxWidth()
				.heightIn(min = 110.dp, max = 260.dp),
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState())
					.padding(14.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				val isLoading = if (mode == WhereWasIMode.WHO_IS_THIS) isCodexLoading else isGeneratingRecap
				if (isLoading) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						CircularProgressIndicator(
							modifier = Modifier.size(18.dp),
							strokeWidth = 2.dp,
							color = MaterialTheme.colorScheme.primary,
						)
						Text(
							text = if (mode == WhereWasIMode.WHO_IS_THIS) {
								"Checking \"$focusOrEntityQuery\"…"
							} else {
								"Synthesizing ${mode.label.lowercase()} recap via $engineBadgeLabel…"
							},
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				} else if (mode == WhereWasIMode.WHO_IS_THIS) {
					val answer = codexAnswer
					if (answer != null) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = answer.query,
								style = MaterialTheme.typography.titleSmall,
								fontWeight = FontWeight.Bold,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier.weight(1f),
							)
							Text(
								text = answer.engineUsed,
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textDim,
							)
						}
						Text(
							text = answer.answerText,
							style = MaterialTheme.typography.bodyMedium,
							color = NemuriTheme.colors.textPrimary,
						)
					} else {
						Text(
							text = "Tap any character or concept chip above, or type a name to get an instant reminder.",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				} else {
					val activeRecap = recap
					if (activeRecap != null) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							Icon(
								imageVector = Icons.Rounded.Bookmark,
								contentDescription = null,
								tint = MaterialTheme.colorScheme.primary,
								modifier = Modifier.size(14.dp),
							)
							Text(
								text = activeRecap.displayEngineLabel().ifBlank { engineBadgeLabel },
								style = MaterialTheme.typography.labelSmall,
								fontWeight = FontWeight.SemiBold,
								color = MaterialTheme.colorScheme.primary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f, fill = false),
							)
							if (isCachedInstant) {
								Surface(
									color = NemuriTheme.colors.tealContainer,
									shape = pillShape,
									border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.55f)),
								) {
									Text(
										text = "⚡ Instant Cached",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.cyan,
										modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
									)
								}
							}
							Spacer(Modifier.weight(1f))
							if (!isGeneratingRecap) {
								val refreshDepth = if (mode == WhereWasIMode.DETAILED) RecapDepth.DETAILED else RecapDepth.BRIEF
								Surface(
									color = NemuriTheme.colors.surfaceElevated,
									shape = pillShape,
									border = BorderStroke(1.dp, NemuriTheme.colors.border),
									modifier = Modifier
										.clip(pillShape)
										.clickable {
											onSelectDepthAndGenerate(
												refreshDepth,
												quarantineLocked,
												focusOrEntityQuery.trim(),
												true,
											)
										},
								) {
									Text(
										text = "🔄 Regenerate",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textSecondary,
										modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
									)
								}
							}
						}
						Text(
							text = activeRecap.summaryText,
							style = MaterialTheme.typography.bodyMedium,
							color = NemuriTheme.colors.textPrimary,
						)
					} else {
						Text(
							text = "Tap Catch Me Up to generate a ${mode.label.lowercase()} story refresher without spoilers beyond your checkpoint.",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}
			}
		}
		}
	}
}
