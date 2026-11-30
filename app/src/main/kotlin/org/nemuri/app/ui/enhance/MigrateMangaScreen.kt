package org.nemuri.app.ui.enhance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.rememberSyncedTextField
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsScaffold
import org.nemuri.app.ui.settings.SettingsToggleRow
import org.nemuri.app.ui.theme.NemuriTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MigrateMangaScreen(
	mangaId: Long,
	onMigrated: (Manga) -> Unit,
	onBack: () -> Unit,
	viewModel: MigrateMangaViewModel = viewModel(),
) {
	LaunchedEffect(mangaId) {
		viewModel.bind(mangaId)
	}

	val uiState by viewModel.uiState.collectAsStateWithLifecycle()

	val handleBack: () -> Unit = {
		when {
			uiState.pendingConfirm != null -> viewModel.dismissConfirm()
			uiState.step == MigrateStep.SETUP && uiState.hasSearched -> viewModel.returnToCandidatesStep()
			else -> onBack()
		}
	}

	BackHandler(
		enabled = uiState.pendingConfirm != null || (uiState.step == MigrateStep.SETUP && uiState.hasSearched),
		onBack = handleBack,
	)

	SettingsScaffold(
		title = "Migrate Source",
		subtitle = uiState.seed?.title,
		onBack = handleBack,
	) {
		when {
			uiState.isLoadingSeed -> NemuriLoadingState(message = "Loading title details…")

			uiState.seed == null -> NemuriEmptyState(
				icon = Icons.Default.SwapHoriz,
				title = "Title not found",
				subtitle = "Go back and reload the title before migrating.",
			)

			else -> LazyColumn(
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
				verticalArrangement = Arrangement.spacedBy(14.dp),
			) {
				item {
					SettingsGroupCard("Current Entry") {
						Row(
							modifier = Modifier.padding(12.dp),
							horizontalArrangement = Arrangement.spacedBy(12.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							MangaCoverImage(
								manga = uiState.seed!!,
								coverUrl = uiState.seed!!.coverUrl,
								modifier = Modifier
									.size(width = 48.dp, height = 68.dp)
									.clip(NemuriTheme.shape(8.dp)),
							)
							Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
								Text(
									text = uiState.seed!!.title,
									style = MaterialTheme.typography.titleSmall,
									color = NemuriTheme.colors.textPrimary,
								)
								Text(
									text = "${uiState.seedSourceTitle} • ${uiState.seedChaptersCount} ch",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
						}
					}
				}

				if (uiState.step == MigrateStep.SETUP) {
					item {
						SettingsGroupCard("Search Title Override") {
							Column(
								modifier = Modifier.padding(14.dp),
								verticalArrangement = Arrangement.spacedBy(8.dp),
							) {
								val manualQueryField = rememberSyncedTextField(uiState.manualQuery, viewModel::setManualQuery)
								OutlinedTextField(
									value = manualQueryField.fieldValue,
									onValueChange = manualQueryField::onValueChange,
									label = { Text("Search query") },
									placeholder = { Text(uiState.seed?.title.orEmpty()) },
									singleLine = true,
									modifier = Modifier.fillMaxWidth(),
								)
							}
						}
					}

					item {
						SettingsGroupCard("Target Sources (${uiState.selectedSourceNames.size}/${uiState.availableSources.size})") {
							Column(
								modifier = Modifier.padding(14.dp),
								verticalArrangement = Arrangement.spacedBy(10.dp),
							) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
									verticalAlignment = Alignment.CenterVertically,
								) {
									val sourceQueryField = rememberSyncedTextField(uiState.sourceQuery, viewModel::setSourceQuery)
									OutlinedTextField(
										value = sourceQueryField.fieldValue,
										onValueChange = sourceQueryField::onValueChange,
										placeholder = { Text("Filter target sources…") },
										singleLine = true,
										modifier = Modifier.weight(1f),
									)
									Spacer(Modifier.width(8.dp))
									Column {
										TextButton(onClick = viewModel::selectAllSources) {
											Text("All", color = NemuriTheme.colors.cyan)
										}
										TextButton(onClick = viewModel::clearSources) {
											Text("None", color = NemuriTheme.colors.textMuted)
										}
									}
								}

								val filteredSources = uiState.availableSources.filter {
									uiState.sourceQuery.isBlank() ||
										it.title.contains(uiState.sourceQuery.trim(), ignoreCase = true)
								}
								FlowRow(
									horizontalArrangement = Arrangement.spacedBy(6.dp),
									verticalArrangement = Arrangement.spacedBy(6.dp),
								) {
									filteredSources.forEach { src ->
										val selected = src.name in uiState.selectedSourceNames
										val chipShape = NemuriTheme.pillShape()
										Surface(
											color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
											shape = chipShape,
											border = BorderStroke(
												1.dp,
												if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
											),
											modifier = Modifier
												.clip(chipShape)
												.clickable { viewModel.toggleSource(src.name) },
										) {
											Text(
												text = src.title,
												style = MaterialTheme.typography.labelSmall,
												color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
												modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
											)
										}
									}
								}
							}
						}
					}

					item {
						SettingsGroupCard {
							SettingsToggleRow(
								title = "Loose Title Match",
								subtitle = "Include subtitle/sequel variants when searching target sources",
								checked = uiState.looseMatch,
								onCheckedChange = viewModel::setLooseMatch,
							)
						}
					}

					item {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							if (uiState.hasSearched) {
								OutlinedButton(
									onClick = viewModel::returnToCandidatesStep,
									enabled = !uiState.isSearching && !uiState.isMigrating,
									shape = NemuriTheme.shape(12.dp),
									border = BorderStroke(1.dp, NemuriTheme.colors.border),
									modifier = Modifier.weight(0.45f),
								) {
									Text("Matches (${uiState.candidates.size})", color = NemuriTheme.colors.textPrimary)
								}
							}
							Button(
								onClick = viewModel::searchAlternatives,
								enabled = !uiState.isSearching && !uiState.isMigrating && uiState.selectedSourceNames.isNotEmpty(),
								colors = ButtonDefaults.buttonColors(
									containerColor = NemuriTheme.colors.cyan,
									contentColor = NemuriTheme.colors.onCyan,
								),
								shape = NemuriTheme.shape(12.dp),
								modifier = Modifier.weight(if (uiState.hasSearched) 0.55f else 1f),
							) {
								if (uiState.isSearching) {
									CircularProgressIndicator(
										color = NemuriTheme.colors.onCyan,
										strokeWidth = 2.dp,
										modifier = Modifier.size(18.dp),
									)
									Spacer(Modifier.width(8.dp))
									Text("Searching ${uiState.selectedSourceNames.size} source(s)…")
								} else {
									Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
									Spacer(Modifier.width(8.dp))
									Text("Search Selected Sources")
								}
							}
						}
					}
				} else {
					item {
						val barShape = NemuriTheme.shape(12.dp)
						Surface(
							color = NemuriTheme.colors.surfaceElevated,
							shape = barShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 12.dp, vertical = 10.dp),
								horizontalArrangement = Arrangement.SpaceBetween,
								verticalAlignment = Alignment.CenterVertically,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = if (uiState.isSearching) {
											"Searching ${uiState.selectedSourceNames.size} source(s)…"
										} else {
											"Query: \"${uiState.manualQuery.ifBlank { uiState.seed?.title.orEmpty() }}\""
										},
										style = MaterialTheme.typography.bodySmall,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									Text(
										text = "${uiState.selectedSourceNames.size} target source(s) selected",
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.textMuted,
									)
								}
								Spacer(Modifier.width(8.dp))
								OutlinedButton(
									onClick = viewModel::openSourceSetupStep,
									enabled = !uiState.isMigrating,
									shape = NemuriTheme.pillShape(),
									border = BorderStroke(1.dp, NemuriTheme.colors.border),
								) {
									Icon(
										imageVector = Icons.Default.Tune,
										contentDescription = null,
										tint = NemuriTheme.colors.cyan,
										modifier = Modifier.size(15.dp),
									)
									Spacer(Modifier.width(6.dp))
									Text("Sources / Query", color = NemuriTheme.colors.cyan)
								}
							}
						}
					}
				}

				if (uiState.step == MigrateStep.CANDIDATES && uiState.isSearching && uiState.candidates.isEmpty()) {
					item {
						NemuriLoadingState(message = "Searching ${uiState.selectedSourceNames.size} target source(s)…")
					}
				} else if (uiState.step == MigrateStep.CANDIDATES && uiState.hasSearched && !uiState.isSearching && uiState.candidates.isEmpty()) {
					item {
						Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
							NemuriEmptyState(
								icon = Icons.Default.SearchOff,
								title = "No matching entries found",
								subtitle = if (uiState.aiSuggestedQueries.isNotEmpty()) {
									"Tried AI aliases (${uiState.aiSuggestedQueries.joinToString()}) via ${uiState.aiEngineUsed ?: "AI"}."
								} else if (uiState.isAiEnabled) {
									"Try editing Sources / Query, enabling Loose Match, or running AI alias discovery."
								} else {
									"Try editing Sources / Query or selecting additional target sources."
								},
							)
							if (uiState.isAiEnabled) {
								val aiBtnShape = NemuriTheme.shape(12.dp)
								Button(
									onClick = viewModel::runAiFallbackSearch,
									enabled = !uiState.isRunningAiFallback && !uiState.isMigrating,
									colors = ButtonDefaults.buttonColors(
										containerColor = MaterialTheme.colorScheme.primaryContainer,
										contentColor = MaterialTheme.colorScheme.primary,
									),
									shape = aiBtnShape,
									modifier = Modifier
										.fillMaxWidth()
										.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), aiBtnShape),
								) {
									if (uiState.isRunningAiFallback) {
										CircularProgressIndicator(
											color = MaterialTheme.colorScheme.primary,
											strokeWidth = 2.dp,
											modifier = Modifier.size(18.dp),
										)
										Spacer(Modifier.width(8.dp))
										Text("Finding alternate titles with AI…")
									} else {
										Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
										Spacer(Modifier.width(8.dp))
										Text("Ask AI for Alternate Titles (1 Title)")
									}
								}
							}
						}
					}
				} else if (uiState.step == MigrateStep.CANDIDATES && uiState.candidates.isNotEmpty()) {
					if (uiState.aiSuggestedQueries.isNotEmpty()) {
						item {
							Surface(
								color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
								shape = NemuriTheme.shape(12.dp),
								border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
								modifier = Modifier.fillMaxWidth(),
							) {
								Text(
									text = "Matched via ${uiState.aiEngineUsed ?: "AI"} queries: ${uiState.aiSuggestedQueries.joinToString(" • ")}",
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.primary,
									modifier = Modifier.padding(10.dp),
								)
							}
						}
					}
					item {
						Text(
							text = "MATCHES (${uiState.candidates.size})",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.cyan,
						)
					}
					items(uiState.candidates, key = { "${it.manga.source.name}:${it.manga.id}" }) { candidate ->
						val delta = candidate.chaptersCount - uiState.seedChaptersCount
						val cardShape = NemuriTheme.shape(14.dp)
						Surface(
							color = NemuriTheme.colors.card,
							shape = cardShape,
							modifier = Modifier
								.fillMaxWidth()
								.border(1.dp, NemuriTheme.colors.border, cardShape)
								.clip(cardShape)
								.clickable(enabled = !uiState.isMigrating) { viewModel.requestConfirm(candidate) },
						) {
							Row(
								modifier = Modifier.padding(12.dp),
								horizontalArrangement = Arrangement.spacedBy(12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								MangaCoverImage(
									manga = candidate.manga,
									coverUrl = candidate.manga.coverUrl,
									modifier = Modifier
										.size(width = 48.dp, height = 68.dp)
										.clip(NemuriTheme.shape(8.dp)),
								)
								Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
									Text(
										text = candidate.manga.title,
										style = MaterialTheme.typography.titleSmall,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
									Text(
										text = "${candidate.sourceTitle} • ${candidate.chaptersCount} ch",
										style = MaterialTheme.typography.bodySmall,
										color = NemuriTheme.colors.textMuted,
									)
									if (uiState.seedChaptersCount > 0) {
										val deltaLabel = when {
											delta > 0 -> "+$delta chapters vs current"
											delta < 0 -> "$delta chapters vs current"
											else -> "Same chapter count"
										}
										Text(
											text = deltaLabel,
											style = MaterialTheme.typography.labelSmall,
											color = if (delta >= 0) NemuriTheme.colors.healthy else NemuriTheme.colors.amber,
										)
									}
								}
								Button(
									onClick = { viewModel.requestConfirm(candidate) },
									enabled = !uiState.isMigrating,
									colors = ButtonDefaults.buttonColors(
										containerColor = NemuriTheme.colors.tealContainer,
										contentColor = NemuriTheme.colors.cyan,
									),
									shape = NemuriTheme.shape(10.dp),
								) {
									Text("Migrate")
								}
							}
						}
					}
				}
			}
		}
	}

	uiState.pendingConfirm?.let { candidate ->
		var carryProgress by remember(candidate) { mutableStateOf(true) }
		AlertDialog(
			onDismissRequest = viewModel::dismissConfirm,
			containerColor = NemuriTheme.colors.sheet,
			titleContentColor = NemuriTheme.colors.textPrimary,
			title = { Text("Confirm Source Migration") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					Text(
						text = "From: ${uiState.seedSourceTitle} (${uiState.seedChaptersCount} ch)\nTo: ${candidate.sourceTitle} (${candidate.chaptersCount} ch)",
						style = MaterialTheme.typography.bodyMedium,
						color = NemuriTheme.colors.textSecondary,
					)
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.clickable { carryProgress = !carryProgress },
						verticalAlignment = Alignment.CenterVertically,
					) {
						Checkbox(
							checked = carryProgress,
							onCheckedChange = { carryProgress = it },
							colors = CheckboxDefaults.colors(
								checkedColor = NemuriTheme.colors.cyan,
								checkmarkColor = NemuriTheme.colors.onCyan,
							),
						)
						Text(
							text = "Migrate reading history, bookmarks & tracker links",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textPrimary,
						)
					}
				}
			},
			confirmButton = {
				Button(
					onClick = { viewModel.confirmMigration(carryProgress, onMigrated) },
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.cyan,
						contentColor = NemuriTheme.colors.onCyan,
					),
				) { Text("Confirm") }
			},
			dismissButton = {
				TextButton(onClick = viewModel::dismissConfirm) {
					Text("Cancel", color = NemuriTheme.colors.textMuted)
				}
			},
		)
	}
}
