package org.nemuri.app.ui.enhance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.koitharu.kotatsu.alternatives.domain.MigrationOptions
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.rememberSyncedTextField
import org.nemuri.app.ui.settings.SettingsGroupCard
import org.nemuri.app.ui.settings.SettingsScaffold
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
fun MigrateMangaScreen(
	mangaId: Long,
	onMigrated: (Manga) -> Unit,
	onInspectCandidate: (Manga) -> Unit = {},
	onBack: () -> Unit,
	viewModel: MigrateMangaViewModel = viewModel(),
) {
	LaunchedEffect(mangaId) {
		viewModel.bind(mangaId)
	}

	val uiState by viewModel.uiState.collectAsStateWithLifecycle()
	val context = LocalContext.current

	val handleBack: () -> Unit = {
		when {
			uiState.pendingConfirm != null -> viewModel.dismissConfirm()
			uiState.isTargetPickerOpen -> viewModel.closeTargetPicker()
			else -> onBack()
		}
	}

	BackHandler(
		enabled = uiState.pendingConfirm != null || uiState.isTargetPickerOpen,
		onBack = handleBack,
	)

	SettingsScaffold(
		title = "Migrate Source",
		subtitle = uiState.seed?.title,
		onBack = handleBack,
	) { innerPadding ->
		when {
			uiState.isLoadingSeed -> NemuriLoadingState(message = "Loading title details…")

			uiState.seed == null -> NemuriEmptyState(
				icon = Icons.Default.SwapHoriz,
				title = "Title not found",
				subtitle = "Go back and reload the title before migrating.",
			)

			else -> LazyColumn(
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(
					start = 16.dp,
					end = 16.dp,
					top = 12.dp,
					bottom = 24.dp + innerPadding.calculateBottomPadding(),
				),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				item(key = "seed_header") {
					val seed = uiState.seed ?: return@item
					SettingsGroupCard("Current Entry") {
						Row(
							modifier = Modifier.padding(12.dp),
							horizontalArrangement = Arrangement.spacedBy(12.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							MangaCoverImage(
								manga = seed,
								coverUrl = seed.coverUrl,
								targetWidthPx = 160,
								targetHeightPx = 224,
								modifier = Modifier
									.size(width = 52.dp, height = 74.dp)
									.clip(NemuriTheme.shape(8.dp)),
							)
							Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
								Text(
									text = seed.title,
									style = MaterialTheme.typography.titleSmall,
									fontWeight = FontWeight.Bold,
									color = NemuriTheme.colors.textPrimary,
									maxLines = 2,
									overflow = TextOverflow.Ellipsis,
								)
								val chapPart = listOfNotNull(
									uiState.seedSourceTitle,
									"${uiState.seedChaptersCount} ch",
									uiState.seedLatestChapterLabel,
								).joinToString(" • ")
								Text(
									text = chapPart,
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textSecondary,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
								uiState.seedReadProgressLabel?.let { prog ->
									Text(
										text = prog,
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.cyan,
									)
								}
							}
						}
					}
				}

				item(key = "query_and_targets") {
					Surface(
						color = NemuriTheme.colors.card,
						shape = NemuriTheme.shapes.cardShape,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						modifier = Modifier.fillMaxWidth(),
					) {
						Column(
							modifier = Modifier.padding(12.dp),
							verticalArrangement = Arrangement.spacedBy(10.dp),
						) {
							val manualQueryField = rememberSyncedTextField(uiState.manualQuery, viewModel::setManualQuery)
							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.spacedBy(8.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								OutlinedTextField(
									value = manualQueryField.fieldValue,
									onValueChange = manualQueryField::onValueChange,
									label = { Text("Search query") },
									placeholder = { Text(uiState.seed?.title.orEmpty()) },
									singleLine = true,
									keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
									keyboardActions = KeyboardActions(
										onSearch = {
											if (!uiState.isMigrating && uiState.selectedSourceNames.isNotEmpty() && !uiState.isSearching) {
												viewModel.searchAlternatives()
											}
										},
									),
									modifier = Modifier.weight(1f),
								)
								Button(
									onClick = {
										NemuriHaptics.click(context)
										if (uiState.isSearching) viewModel.cancelSearch() else viewModel.searchAlternatives()
									},
									enabled = !uiState.isMigrating && (uiState.isSearching || uiState.selectedSourceNames.isNotEmpty()),
									colors = ButtonDefaults.buttonColors(
										containerColor = if (uiState.isSearching) NemuriTheme.colors.amber else NemuriTheme.colors.cyan,
										contentColor = NemuriTheme.colors.onCyan,
									),
									shape = NemuriTheme.shape(12.dp),
								) {
									if (uiState.isSearching) {
										Icon(Icons.Default.Close, contentDescription = "Stop", modifier = Modifier.size(18.dp))
									} else {
										Icon(Icons.Default.Search, contentDescription = "Search", modifier = Modifier.size(18.dp))
									}
								}
							}

							if (uiState.quickQueries.size > 1) {
								Row(
									modifier = Modifier
										.fillMaxWidth()
										.horizontalScroll(rememberScrollState()),
									horizontalArrangement = Arrangement.spacedBy(6.dp),
								) {
									uiState.quickQueries.forEach { suggestion ->
										val active = uiState.manualQuery.trim().equals(suggestion, ignoreCase = true)
										Surface(
											onClick = {
												NemuriHaptics.click(context)
												viewModel.selectQuickQuery(suggestion)
											},
											shape = NemuriTheme.pillShape(),
											color = if (active) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
											border = BorderStroke(
												1.dp,
												if (active) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
											),
										) {
											Text(
												text = suggestion,
												style = MaterialTheme.typography.labelSmall,
												color = if (active) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
												modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
											)
										}
									}
								}
							}

							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.SpaceBetween,
								verticalAlignment = Alignment.CenterVertically,
							) {
								OutlinedButton(
									onClick = {
										NemuriHaptics.click(context)
										viewModel.openTargetPicker()
									},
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
									Text(
										text = "Targets (${uiState.selectedSourceNames.size}/${uiState.availableSources.size})",
										color = NemuriTheme.colors.cyan,
									)
								}

								if (uiState.isAiEnabled) {
									OutlinedButton(
										onClick = {
											NemuriHaptics.click(context)
											viewModel.runAiFallbackSearch()
										},
										enabled = !uiState.isSearching && !uiState.isRunningAiFallback && !uiState.isMigrating,
										shape = NemuriTheme.pillShape(),
										border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
									) {
										if (uiState.isRunningAiFallback) {
											CircularProgressIndicator(
												color = MaterialTheme.colorScheme.primary,
												strokeWidth = 2.dp,
												modifier = Modifier.size(14.dp),
											)
											Spacer(Modifier.width(6.dp))
											Text("AI Aliases…", color = MaterialTheme.colorScheme.primary)
										} else {
											Icon(
												imageVector = Icons.Default.AutoAwesome,
												contentDescription = null,
												tint = MaterialTheme.colorScheme.primary,
												modifier = Modifier.size(15.dp),
											)
											Spacer(Modifier.width(6.dp))
											Text("AI Aliases", color = MaterialTheme.colorScheme.primary)
										}
									}
								}
							}

							if (uiState.isSearching) {
								Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
									Text(
										text = "Searching (${uiState.searchDone}/${uiState.searchTotal})… ${uiState.candidates.size} match(es) so far",
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.cyan,
									)
									if (uiState.searchTotal > 0) {
										LinearProgressIndicator(
											progress = { (uiState.searchDone.toFloat() / uiState.searchTotal).coerceIn(0f, 1f) },
											color = NemuriTheme.colors.cyan,
											trackColor = NemuriTheme.colors.surfaceElevated,
											modifier = Modifier.fillMaxWidth(),
										)
									} else {
										LinearProgressIndicator(
											color = NemuriTheme.colors.cyan,
											trackColor = NemuriTheme.colors.surfaceElevated,
											modifier = Modifier.fillMaxWidth(),
										)
									}
								}
							}
						}
					}
				}

				if (uiState.aiSuggestedQueries.isNotEmpty()) {
					item(key = "ai_queries") {
						Surface(
							color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
							shape = NemuriTheme.shapes.cardShape,
							border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
							modifier = Modifier.fillMaxWidth(),
						) {
							Text(
								text = "AI queries (${uiState.aiEngineUsed ?: "AI"}): ${uiState.aiSuggestedQueries.joinToString(" • ")}",
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier.padding(10.dp),
							)
						}
					}
				}

				if (uiState.isSearching && uiState.candidates.isEmpty()) {
					item(key = "loading_candidates") {
						NemuriLoadingState(message = "Scanning ${uiState.selectedSourceNames.size} target source(s)…")
					}
				} else if (uiState.hasSearched && !uiState.isSearching && !uiState.isRunningAiFallback && uiState.candidates.isEmpty()) {
					item(key = "empty_candidates") {
						NemuriEmptyState(
							icon = Icons.Default.SearchOff,
							title = "No matching entries found",
							subtitle = if (uiState.isAiEnabled) {
								"Try another query chip above, add more Target sources, or tap AI Aliases."
							} else {
								"Try a shorter search query, enable Loose Match, or select more target sources."
							},
						)
					}
				} else if (uiState.candidates.isNotEmpty()) {
					item(key = "matches_header") {
						Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
							Text(
								text = "MATCHES (${uiState.candidates.size})",
								style = MaterialTheme.typography.labelSmall,
								fontWeight = FontWeight.SemiBold,
								color = NemuriTheme.colors.cyan,
							)
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.horizontalScroll(rememberScrollState()),
								horizontalArrangement = Arrangement.spacedBy(6.dp),
							) {
								MigrationCandidateSort.entries.forEach { sort ->
									val active = uiState.candidateSort == sort
									Surface(
										onClick = { viewModel.setCandidateSort(sort) },
										shape = NemuriTheme.pillShape(),
										color = if (active) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
										border = BorderStroke(
											1.dp,
											if (active) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
										),
									) {
										Text(
											text = sort.label,
											style = MaterialTheme.typography.labelSmall,
											color = if (active) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
											modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
										)
									}
								}
							}
						}
					}
					items(uiState.candidates, key = { "${it.manga.source.name}:${it.manga.id}" }) { candidate ->
						val delta = candidate.chaptersCount - uiState.seedChaptersCount
						val shortOfRead = uiState.seedReadChapterNumber > 0f &&
							candidate.latestChapterNumber >= 0f &&
							candidate.latestChapterNumber < uiState.seedReadChapterNumber
						val cardShape = NemuriTheme.shapes.cardShape
						Surface(
							color = NemuriTheme.colors.card,
							shape = cardShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
							modifier = Modifier
								.fillMaxWidth()
								.clip(cardShape)
								.clickable(enabled = !uiState.isMigrating) {
									NemuriHaptics.click(context)
									viewModel.requestConfirm(candidate)
								},
						) {
							Row(
								modifier = Modifier.padding(12.dp),
								horizontalArrangement = Arrangement.spacedBy(12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								MangaCoverImage(
									manga = candidate.manga,
									coverUrl = candidate.manga.coverUrl,
									targetWidthPx = 160,
									targetHeightPx = 224,
									modifier = Modifier
										.size(width = 50.dp, height = 72.dp)
										.clip(NemuriTheme.shape(8.dp)),
								)
								Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
									Text(
										text = candidate.manga.title,
										style = MaterialTheme.typography.titleSmall,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(6.dp),
									) {
										Text(
											text = listOfNotNull(
												candidate.sourceTitle,
												candidate.localeTag,
												"${candidate.chaptersCount} ch",
												if (candidate.branchCount > 1) "${candidate.branchCount} branches" else null,
												candidate.latestChapterLabel,
											).joinToString(" • "),
											style = MaterialTheme.typography.bodySmall,
											color = NemuriTheme.colors.textMuted,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
											modifier = Modifier.weight(1f, fill = false),
										)
										Surface(
											shape = NemuriTheme.pillShape(),
											color = MaterialTheme.colorScheme.secondaryContainer,
										) {
											Text(
												text = candidate.matchBadge,
												style = MaterialTheme.typography.labelSmall,
												color = MaterialTheme.colorScheme.onSecondaryContainer,
												modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
											)
										}
									}
									if (shortOfRead) {
										Text(
											text = "Only reaches ${candidate.latestChapterLabel ?: "${candidate.chaptersCount} ch"} (behind read progress)",
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.danger,
										)
									} else if (uiState.seedChaptersCount > 0) {
										val deltaLabel = when {
											delta > 0 -> "+$delta chapters vs current"
											delta < 0 -> "$delta chapters vs current"
											else -> "Same chapter count"
										}
										Text(
											text = deltaLabel,
											style = MaterialTheme.typography.labelSmall,
											color = when {
												delta > 0 -> NemuriTheme.colors.healthy
												delta < 0 -> NemuriTheme.colors.amber
												else -> NemuriTheme.colors.textSecondary
											},
										)
									}
								}
								Column(
									horizontalAlignment = Alignment.End,
									verticalArrangement = Arrangement.spacedBy(4.dp),
								) {
									Button(
										onClick = {
											NemuriHaptics.click(context)
											viewModel.requestConfirm(candidate)
										},
										enabled = !uiState.isMigrating,
										colors = ButtonDefaults.buttonColors(
											containerColor = NemuriTheme.colors.tealContainer,
											contentColor = NemuriTheme.colors.cyan,
										),
										shape = NemuriTheme.shape(10.dp),
										contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
									) {
										Text("Migrate")
									}
									TextButton(
										onClick = {
											NemuriHaptics.click(context)
											onInspectCandidate(candidate.manga)
										},
										contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
									) {
										Icon(
											imageVector = Icons.AutoMirrored.Filled.OpenInNew,
											contentDescription = null,
											tint = NemuriTheme.colors.textMuted,
											modifier = Modifier.size(13.dp),
										)
										Spacer(Modifier.width(4.dp))
										Text("Inspect", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.textMuted)
									}
								}
							}
						}
					}
				}
			}
		}
	}

	if (uiState.isTargetPickerOpen) {
		NemuriCenteredDialog(
			title = "Target Sources",
			subtitle = "${uiState.selectedSourceNames.size} of ${uiState.availableSources.size} selected",
			onDismiss = viewModel::closeTargetPicker,
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					TextButton(
						onClick = viewModel::closeTargetPicker,
						modifier = Modifier.weight(0.4f),
					) {
						Text("Cancel", color = NemuriTheme.colors.textMuted)
					}
					Button(
						onClick = {
							NemuriHaptics.click(context)
							viewModel.applyTargetSelectionAndSearch()
						},
						enabled = uiState.selectedSourceNames.isNotEmpty(),
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier.weight(0.6f),
					) {
						Text("Apply & Search (${uiState.selectedSourceNames.size})")
					}
				}
			},
		) {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				val sourceFilterField = rememberSyncedTextField(uiState.sourceQuery, viewModel::setSourceQuery)
				OutlinedTextField(
					value = sourceFilterField.fieldValue,
					onValueChange = sourceFilterField::onValueChange,
					placeholder = { Text("Filter target sources…") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth(),
				)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
						TextButton(onClick = viewModel::selectPinnedSources) {
							Text("Pinned", color = NemuriTheme.colors.cyan)
						}
						TextButton(onClick = viewModel::selectAllSources) {
							Text("All", color = NemuriTheme.colors.cyan)
						}
						TextButton(onClick = viewModel::clearSources) {
							Text("None", color = NemuriTheme.colors.textMuted)
						}
					}
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Text("Loose", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.textSecondary)
						Switch(
							checked = uiState.looseMatch,
							onCheckedChange = viewModel::setLooseMatch,
						)
					}
				}
				val filtered = remember(uiState.availableSources, uiState.sourceQuery) {
					val q = uiState.sourceQuery.trim()
					if (q.isEmpty()) uiState.availableSources else uiState.availableSources.filter { it.title.contains(q, ignoreCase = true) }
				}
				LazyColumn(
					modifier = Modifier
						.fillMaxWidth()
						.weight(1f, fill = false),
					verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					items(filtered, key = { it.name }) { src ->
						val selected = src.name in uiState.selectedSourceNames
						val rowShape = NemuriTheme.shape(12.dp)
						Surface(
							color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = rowShape,
							border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
							modifier = Modifier
								.fillMaxWidth()
								.clip(rowShape)
								.clickable { viewModel.toggleSource(src.name) },
						) {
							Row(
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Checkbox(
									checked = selected,
									onCheckedChange = { viewModel.toggleSource(src.name) },
									colors = CheckboxDefaults.colors(
										checkedColor = NemuriTheme.colors.cyan,
										checkmarkColor = NemuriTheme.colors.onCyan,
									),
								)
								Text(
									text = src.title,
									style = MaterialTheme.typography.bodyMedium,
									color = NemuriTheme.colors.textPrimary,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									modifier = Modifier.weight(1f),
								)
								IconButton(
									onClick = {
										NemuriHaptics.click(context)
										viewModel.pinTargetToTop(src.name)
									},
								) {
									Icon(
										imageVector = Icons.Default.PushPin,
										contentDescription = "Prioritize first",
										tint = NemuriTheme.colors.textMuted,
										modifier = Modifier.size(16.dp),
									)
								}
							}
						}
					}
				}
			}
		}
	}

	uiState.pendingConfirm?.let { candidate ->
		var keepOldEntry by rememberSaveable(candidate.manga.id, candidate.manga.source.name) { mutableStateOf(false) }
		var migrateHistory by rememberSaveable(candidate.manga.id, candidate.manga.source.name) { mutableStateOf(true) }
		var migrateBookmarks by rememberSaveable(candidate.manga.id, candidate.manga.source.name) { mutableStateOf(true) }
		var migrateCategories by rememberSaveable(candidate.manga.id, candidate.manga.source.name) { mutableStateOf(true) }
		var migrateTrackers by rememberSaveable(candidate.manga.id, candidate.manga.source.name) { mutableStateOf(true) }
		var migratePrefs by rememberSaveable(candidate.manga.id, candidate.manga.source.name) { mutableStateOf(true) }

		NemuriCenteredDialog(
			title = if (keepOldEntry) "Copy to New Source" else "Confirm Source Migration",
			subtitle = candidate.manga.title,
			onDismiss = viewModel::dismissConfirm,
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					TextButton(
						onClick = viewModel::dismissConfirm,
						modifier = Modifier.weight(0.4f),
					) {
						Text("Cancel", color = NemuriTheme.colors.textMuted)
					}
					Button(
						onClick = {
							NemuriHaptics.heavyClick(context)
							viewModel.confirmMigration(
								options = MigrationOptions(
									keepOldEntry = keepOldEntry,
									migrateHistory = migrateHistory,
									migrateBookmarks = migrateBookmarks,
									migrateCategories = migrateCategories,
									migrateTrackers = migrateTrackers,
									migratePrefsAndCover = migratePrefs,
								),
								onMigrated = onMigrated,
							)
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier.weight(0.6f),
					) {
						Text(if (keepOldEntry) "Copy Entry" else "Migrate")
					}
				}
			},
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = NemuriTheme.shape(12.dp),
					border = BorderStroke(1.dp, NemuriTheme.colors.border),
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier.padding(10.dp),
						verticalArrangement = Arrangement.spacedBy(4.dp),
					) {
						Text(
							text = "From: ${uiState.seedSourceTitle} (${uiState.seedChaptersCount} ch${uiState.seedLatestChapterLabel?.let { " • $it" }.orEmpty()})",
							style = MaterialTheme.typography.bodySmall,
							color = NemuriTheme.colors.textSecondary,
						)
						Text(
							text = "To: ${candidate.sourceTitle} (${candidate.chaptersCount} ch${candidate.latestChapterLabel?.let { " • $it" }.orEmpty()})",
							style = MaterialTheme.typography.bodySmall,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.cyan,
						)
						if (candidate.chaptersCount == 0) {
							Text(
								text = "Warning: target shows 0 chapters — migration may fail or lose history mapping.",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.danger,
							)
						} else if (uiState.seedReadChapterNumber > 0f && candidate.latestChapterNumber in 0f..<uiState.seedReadChapterNumber) {
							Text(
								text = "Warning: target only reaches ${candidate.latestChapterLabel ?: "${candidate.chaptersCount} ch"}, behind your current read progress.",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.amber,
							)
						}
					}
				}
				MigrationOptionCheckbox("Keep old entry in library (Copy instead of Move)", keepOldEntry) { keepOldEntry = it }
				MigrationOptionCheckbox("Migrate reading history & progress", migrateHistory) { migrateHistory = it }
				MigrationOptionCheckbox("Migrate bookmarks", migrateBookmarks) { migrateBookmarks = it }
				MigrationOptionCheckbox("Migrate library categories", migrateCategories) { migrateCategories = it }
				MigrationOptionCheckbox("Migrate AniList / MAL / Kitsu trackers", migrateTrackers) { migrateTrackers = it }
				MigrationOptionCheckbox("Migrate reader mode, color filter & custom cover", migratePrefs) { migratePrefs = it }
			}
		}
	}
}

@Composable
internal fun MigrationOptionCheckbox(
	label: String,
	checked: Boolean,
	onCheckedChange: (Boolean) -> Unit,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.clip(NemuriTheme.shape(8.dp))
			.clickable { onCheckedChange(!checked) }
			.padding(vertical = 2.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Checkbox(
			checked = checked,
			onCheckedChange = onCheckedChange,
			colors = CheckboxDefaults.colors(
				checkedColor = NemuriTheme.colors.cyan,
				checkmarkColor = NemuriTheme.colors.onCyan,
			),
		)
		Text(
			text = label,
			style = MaterialTheme.typography.bodySmall,
			color = NemuriTheme.colors.textPrimary,
		)
	}
}
