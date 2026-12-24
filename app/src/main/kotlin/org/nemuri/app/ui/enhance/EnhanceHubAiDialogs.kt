package org.nemuri.app.ui.enhance

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.LocalLlmAccelerator
import org.koitharu.kotatsu.ai.domain.LocalLlmRamResidency
import org.koitharu.kotatsu.ai.domain.NanoAvailability
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.WhereWasIPrefetchMode
import org.nemuri.app.ui.components.HardwareTelemetryStrip
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsRowDivider
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme


@Composable
internal fun WhereWasIConfigDialog(
	uiState: EnhanceHubUiState,
	onSelectDepth: (RecapDepth) -> Unit,
	onSelectPrefetchMode: (WhereWasIPrefetchMode) -> Unit,
	onToggleShowCard: (Boolean) -> Unit,
	onToggleIncludeExcerpt: (Boolean) -> Unit,
	onDismiss: () -> Unit,
) {
	NemuriCenteredDialog(
		title = "\"Where Was I?\" Recaps",
		subtitle = "Spoiler-quarantined strictly up to your last read chapter",
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.End,
			) {
				TextButton(onClick = onDismiss) {
					Text("Done", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.Bold)
				}
			}
		},
	) {
		Text(
			text = "Default Recap Depth",
			style = MaterialTheme.typography.titleSmall,
			color = NemuriTheme.colors.textPrimary,
		)
		Text(
			text = uiState.aiRecapDepth.description,
			style = MaterialTheme.typography.bodySmall,
			color = NemuriTheme.colors.textMuted,
		)
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(top = 4.dp),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			val depthShape = NemuriTheme.shape(10.dp)
			RecapDepth.entries.forEach { depth ->
				val selected = uiState.aiRecapDepth == depth
				Surface(
					color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = depthShape,
					border = BorderStroke(
						1.dp,
						if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.weight(1f)
						.clip(depthShape)
						.clickable { onSelectDepth(depth) },
				) {
					Row(
						modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
						horizontalArrangement = Arrangement.Center,
						verticalAlignment = Alignment.CenterVertically,
					) {
						if (selected) {
							Icon(
								imageVector = Icons.Default.Check,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(14.dp),
							)
							Spacer(Modifier.width(4.dp))
						}
						Text(
							text = depth.shortLabel,
							style = MaterialTheme.typography.labelLarge,
							color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
						)
					}
				}
			}
		}
		HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(vertical = 8.dp))
		SettingsToggleRow(
			title = "Show Recap Card on Details",
			subtitle = "Display recap banner above chapter list",
			checked = uiState.isAiShowRecapCard,
			onCheckedChange = onToggleShowCard,
		)
		SettingsToggleRow(
			title = "Include Read Novel Excerpt",
			subtitle = "Pass a short snippet from your last read EPUB/novel chapter",
			checked = uiState.isAiIncludeNovelExcerpt,
			onCheckedChange = onToggleIncludeExcerpt,
		)
		HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(vertical = 8.dp))
		Text(
			text = "Smart Stale Auto-Prefetch",
			style = MaterialTheme.typography.titleSmall,
			color = NemuriTheme.colors.textPrimary,
		)
		Text(
			text = uiState.whereWasIPrefetchMode.description,
			style = MaterialTheme.typography.bodySmall,
			color = NemuriTheme.colors.textMuted,
		)
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(top = 6.dp),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			val modeShape = NemuriTheme.shape(10.dp)
			WhereWasIPrefetchMode.entries.forEach { policy ->
				val selected = uiState.whereWasIPrefetchMode == policy
				Surface(
					color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = modeShape,
					border = BorderStroke(
						1.dp,
						if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.fillMaxWidth()
						.clip(modeShape)
						.clickable { onSelectPrefetchMode(policy) },
				) {
					Row(
						modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						if (selected) {
							Icon(
								imageVector = Icons.Default.Check,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(14.dp),
							)
						}
						Text(
							text = policy.shortLabel,
							style = MaterialTheme.typography.labelLarge,
							color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
						)
					}
				}
			}
		}
	}
}

@Composable
internal fun <T> HubLabeledChipRow(
	title: String,
	subtitle: String,
	options: List<Pair<T, String>>,
	selected: T,
	enabled: Boolean = true,
	onSelect: (T) -> Unit,
) {
	Column(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 14.dp, vertical = 12.dp),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		Text(
			text = title,
			style = MaterialTheme.typography.titleSmall,
			color = NemuriTheme.colors.textPrimary,
		)
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			val chipShape = NemuriTheme.shape(10.dp)
			options.forEach { (value, label) ->
				val isSelected = value == selected
				Surface(
					color = if (isSelected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
					shape = chipShape,
					border = BorderStroke(
						1.dp,
						if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					modifier = Modifier
						.weight(1f)
						.clip(chipShape)
						.clickable(enabled = enabled) { onSelect(value) },
				) {
					Text(
						text = label,
						style = MaterialTheme.typography.labelSmall,
						color = if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
						textAlign = TextAlign.Center,
						maxLines = 2,
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 4.dp, vertical = 8.dp),
					)
				}
			}
		}
		Text(
			text = subtitle,
			style = MaterialTheme.typography.bodySmall,
			color = NemuriTheme.colors.textMuted,
		)
	}
}

@Composable
internal fun HubSectionOverline(text: String) {
	Text(
		text = text,
		style = MaterialTheme.typography.labelMedium,
		fontSize = 12.sp,
		fontWeight = FontWeight.SemiBold,
		letterSpacing = 0.8.sp,
		color = MaterialTheme.colorScheme.primary,
		modifier = Modifier.padding(top = 2.dp),
	)
}

@Composable
internal fun CloudAiEndpointsDialog(
	uiState: EnhanceHubUiState,
	onSaveGemini: (model: String, apiKeyInput: String?) -> Unit,
	onClearGeminiKey: () -> Unit,
	onSaveRemote: (url: String, model: String, bearerTokenInput: String?) -> Unit,
	onClearOpenAiKey: () -> Unit,
	onDismiss: () -> Unit,
) {
	var geminiModelDraft by rememberSaveable(uiState.geminiModel) { mutableStateOf(uiState.geminiModel) }
	var geminiKeyDraft by rememberSaveable { mutableStateOf("") }
	var geminiKeyEdited by rememberSaveable { mutableStateOf(false) }
	var showGeminiKey by rememberSaveable { mutableStateOf(false) }

	var remoteUrlDraft by rememberSaveable(uiState.remoteUrl) { mutableStateOf(uiState.remoteUrl) }
	var remoteModelDraft by rememberSaveable(uiState.remoteModel) { mutableStateOf(uiState.remoteModel) }
	var openAiKeyDraft by rememberSaveable { mutableStateOf("") }
	var openAiKeyEdited by rememberSaveable { mutableStateOf(false) }
	var showOpenAiKey by rememberSaveable { mutableStateOf(false) }

	NemuriCenteredDialog(
		title = "Cloud API & LAN Endpoints",
		subtitle = "Keys stored in Android Keystore • Zero duplication",
		onDismiss = onDismiss,
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.heightIn(max = 460.dp)
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			SettingsGroupCard("Google Gemini REST API") {
				Column(
					modifier = Modifier.padding(12.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState()),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro").forEach { preset ->
							val selected = geminiModelDraft.equals(preset, ignoreCase = true)
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shapes.pillOrSquare,
								border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
								modifier = Modifier
									.clip(NemuriTheme.shapes.pillOrSquare)
									.clickable { geminiModelDraft = preset },
							) {
								Text(
									text = preset,
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.cyan,
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
								)
							}
						}
					}
					OutlinedTextField(
						value = geminiModelDraft,
						onValueChange = { geminiModelDraft = it },
						label = { Text("Gemini Model ID") },
						singleLine = true,
						modifier = Modifier.fillMaxWidth(),
					)
					OutlinedTextField(
						value = geminiKeyDraft,
						onValueChange = {
							geminiKeyDraft = it
							geminiKeyEdited = true
						},
						label = {
							Text(if (uiState.hasGeminiKey) "Gemini API Key (saved — leave blank to keep)" else "Gemini API Key (AI Studio)")
						},
						singleLine = true,
						visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
						trailingIcon = {
							IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
								Icon(
									imageVector = if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
									contentDescription = "Toggle key visibility",
								)
							}
						},
						modifier = Modifier.fillMaxWidth(),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						if (uiState.hasGeminiKey) {
							TextButton(onClick = {
								geminiKeyDraft = ""
								geminiKeyEdited = false
								onClearGeminiKey()
							}) {
								Text("Clear Key", color = NemuriTheme.colors.danger)
							}
						}
						Spacer(Modifier.weight(1f))
						Button(
							onClick = {
								onSaveGemini(geminiModelDraft, if (geminiKeyEdited) geminiKeyDraft else null)
								geminiKeyDraft = ""
								geminiKeyEdited = false
							},
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.tealContainer,
								contentColor = NemuriTheme.colors.cyan,
							),
							shape = NemuriTheme.shapes.chipShape,
						) {
							Text("Save Gemini")
						}
					}
				}
			}

			SettingsGroupCard("Ollama / OpenAI-Compatible Endpoint") {
				Column(
					modifier = Modifier.padding(12.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState()),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						listOf(
							Triple("Ollama Local", "http://127.0.0.1:11434/v1", "qwen3:4b"),
							Triple("LM Studio", "http://192.168.1.10:1234/v1", "local-model"),
							Triple("OpenRouter", "https://openrouter.ai/api/v1", "google/gemini-2.5-flash"),
							Triple("OpenAI", "https://api.openai.com/v1", "gpt-4.1-mini"),
							Triple("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
						).forEach { (label, presetUrl, presetModel) ->
							Surface(
								color = NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shapes.pillOrSquare,
								border = BorderStroke(1.dp, NemuriTheme.colors.border),
								modifier = Modifier
									.clip(NemuriTheme.shapes.pillOrSquare)
									.clickable {
										remoteUrlDraft = presetUrl
										remoteModelDraft = presetModel
									},
							) {
								Text(
									text = label,
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.cyan,
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
								)
							}
						}
					}
					OutlinedTextField(
						value = remoteUrlDraft,
						onValueChange = { remoteUrlDraft = it },
						label = { Text("Base URL") },
						singleLine = true,
						modifier = Modifier.fillMaxWidth(),
					)
					OutlinedTextField(
						value = remoteModelDraft,
						onValueChange = { remoteModelDraft = it },
						label = { Text("Model Name") },
						singleLine = true,
						modifier = Modifier.fillMaxWidth(),
					)
					OutlinedTextField(
						value = openAiKeyDraft,
						onValueChange = {
							openAiKeyDraft = it
							openAiKeyEdited = true
						},
						label = {
							Text(if (uiState.hasOpenAiKey) "Bearer Token (saved — leave blank to keep)" else "Bearer Token (optional)")
						},
						singleLine = true,
						visualTransformation = if (showOpenAiKey) VisualTransformation.None else PasswordVisualTransformation(),
						trailingIcon = {
							IconButton(onClick = { showOpenAiKey = !showOpenAiKey }) {
								Icon(
									imageVector = if (showOpenAiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
									contentDescription = "Toggle token visibility",
								)
							}
						},
						modifier = Modifier.fillMaxWidth(),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						if (uiState.hasOpenAiKey) {
							TextButton(onClick = {
								openAiKeyDraft = ""
								openAiKeyEdited = false
								onClearOpenAiKey()
							}) {
								Text("Clear Key", color = NemuriTheme.colors.danger)
							}
						}
						Spacer(Modifier.weight(1f))
						Button(
							onClick = {
								onSaveRemote(
									remoteUrlDraft,
									remoteModelDraft,
									if (openAiKeyEdited) openAiKeyDraft else null,
								)
								openAiKeyDraft = ""
								openAiKeyEdited = false
							},
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.tealContainer,
								contentColor = NemuriTheme.colors.cyan,
							),
							shape = NemuriTheme.shapes.chipShape,
						) {
							Text("Save Endpoint")
						}
					}
				}
			}
		}
	}
}
