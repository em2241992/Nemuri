package org.nemuri.app.ui.enhance

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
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
import org.koitharu.kotatsu.core.model.chaptersCount
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriSegmentedTabBar
import org.nemuri.app.ui.components.NemuriSegmentedTabItem
import org.nemuri.app.ui.components.rememberSyncedTextField
import org.nemuri.app.ui.settings.SettingsScaffold
import org.nemuri.app.ui.theme.NemuriTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrokenSourcesScreen(
	preselectedMangaIds: List<Long> = emptyList(),
	onBack: () -> Unit,
	viewModel: BrokenSourcesViewModel = viewModel(),
) {
	LaunchedEffect(preselectedMangaIds) {
		if (preselectedMangaIds.isNotEmpty()) {
			viewModel.bindPreselectedManga(preselectedMangaIds)
		}
	}

	val uiState by viewModel.uiState.collectAsStateWithLifecycle()
	val context = LocalContext.current
	var pendingSingleSwap by remember { mutableStateOf<SmartReplaceProposal?>(null) }

	val handleStepBack: () -> Unit = {
		when {
			uiState.showBatchConfirmDialog -> viewModel.dismissBatchConfirmDialog()
			uiState.candidatePickerSeedId != null -> viewModel.dismissCandidatePicker()
			uiState.step == BrokenWizardStep.MANUAL_PICK -> viewModel.closeManualPicker()
			uiState.step == BrokenWizardStep.REVIEW -> viewModel.goToTargets()
			uiState.step == BrokenWizardStep.TARGETS && preselectedMangaIds.isNotEmpty() -> onBack()
			uiState.step == BrokenWizardStep.TARGETS -> viewModel.goToSources()
			else -> onBack()
		}
	}

	BackHandler(
		enabled = uiState.showBatchConfirmDialog ||
			uiState.candidatePickerSeedId != null ||
			uiState.step == BrokenWizardStep.MANUAL_PICK ||
			uiState.step == BrokenWizardStep.REVIEW ||
			(uiState.step == BrokenWizardStep.TARGETS && preselectedMangaIds.isEmpty()),
		onBack = handleStepBack,
	)

	val stepTitle = when (uiState.step) {
		BrokenWizardStep.SOURCES -> "1. Select Sources or Categories"
		BrokenWizardStep.TARGETS -> "2. Target Priority & Strategy"
		BrokenWizardStep.REVIEW -> "3. Review & Confirm Swap"
		BrokenWizardStep.MANUAL_PICK -> "Manual Match: ${uiState.manualPickSeed?.title ?: "Select"}"
	}

	SettingsScaffold(
		title = "ReSource • Mass Source Swap",
		subtitle = stepTitle,
		onBack = handleStepBack,
	) { innerPadding ->
		when (uiState.step) {
			BrokenWizardStep.SOURCES -> {
				Column(modifier = Modifier.fillMaxSize()) {
					val scopeTabs = ReSourceScopeMode.entries
					NemuriSegmentedTabBar(
						items = listOf(
							NemuriSegmentedTabItem(
								label = "By Source (${uiState.selectedSourceNames.size})",
								icon = Icons.Default.Build,
							),
							NemuriSegmentedTabItem(
								label = "By Category (${uiState.selectedCategoryIds.size})",
								icon = Icons.Default.Bookmarks,
							),
						),
						selectedIndex = scopeTabs.indexOf(uiState.scopeMode).coerceAtLeast(0),
						onSelect = { idx ->
							NemuriHaptics.click(context)
							viewModel.setScopeMode(scopeTabs[idx])
						},
						modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
					)

					LazyColumn(
						modifier = Modifier.weight(1f),
						contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						if (uiState.scopeMode == ReSourceScopeMode.BY_SOURCE) {
							item(key = "source_hint") {
								Text(
									text = "Broken/uninstalled sources are pre-selected. Tap the expand arrow on any source to exclude individual titles.",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
							if (uiState.librarySources.isEmpty()) {
								item(key = "empty_sources") {
									NemuriEmptyState(
										icon = Icons.Default.Build,
										title = "No external sources in library",
										subtitle = "Add titles from installed sources to monitor source health.",
									)
								}
							} else {
								uiState.librarySources.forEach { item ->
									val selected = item.sourceName in uiState.selectedSourceNames
									val expanded = uiState.expandedSourceName == item.sourceName
									val loadedTitles = uiState.titlesBySource[item.sourceName]
									val includedCount = loadedTitles?.count { it.id !in uiState.excludedMangaIds } ?: item.mangaCount
									item(key = "src_${item.sourceName}") {
										val cardShape = NemuriTheme.shapes.cardShape
										Surface(
											color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.card,
											shape = cardShape,
											border = BorderStroke(
												1.dp,
												if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
											),
											modifier = Modifier.fillMaxWidth(),
										) {
											Row(
												modifier = Modifier
													.fillMaxWidth()
													.clip(cardShape)
													.clickable {
														NemuriHaptics.click(context)
														viewModel.toggleSourceSelection(item.sourceName)
													}
													.padding(horizontal = 10.dp, vertical = 8.dp),
												verticalAlignment = Alignment.CenterVertically,
											) {
												Checkbox(
													checked = selected,
													onCheckedChange = {
														NemuriHaptics.click(context)
														viewModel.toggleSourceSelection(item.sourceName)
													},
													colors = CheckboxDefaults.colors(
														checkedColor = NemuriTheme.colors.cyan,
														checkmarkColor = NemuriTheme.colors.onCyan,
													),
												)
												Column(modifier = Modifier.weight(1f)) {
													Text(
														text = item.displayTitle,
														style = MaterialTheme.typography.titleSmall,
														color = NemuriTheme.colors.textPrimary,
													)
													Text(
														text = if (loadedTitles != null && includedCount != item.mangaCount) {
															"$includedCount of ${item.mangaCount} title(s) selected"
														} else {
															"${item.mangaCount} title(s)"
														},
														style = MaterialTheme.typography.bodySmall,
														color = NemuriTheme.colors.textMuted,
													)
												}
												Surface(
													color = if (item.isUnavailable) {
														NemuriTheme.colors.danger.copy(alpha = 0.16f)
													} else {
														NemuriTheme.colors.healthy.copy(alpha = 0.16f)
													},
													shape = NemuriTheme.pillShape(),
												) {
													Text(
														text = if (item.isUnavailable) "Unavailable" else "Installed",
														style = MaterialTheme.typography.labelSmall,
														color = if (item.isUnavailable) NemuriTheme.colors.danger else NemuriTheme.colors.healthy,
														modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
													)
												}
												IconButton(
													onClick = {
														NemuriHaptics.click(context)
														viewModel.toggleExpandSource(item.sourceName)
													},
												) {
													Icon(
														imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
														contentDescription = "Inspect titles",
														tint = NemuriTheme.colors.textSecondary,
													)
												}
											}
										}
									}
									if (expanded) {
										if (loadedTitles == null) {
											item(key = "src_loading_${item.sourceName}") {
												Row(
													modifier = Modifier
														.fillMaxWidth()
														.padding(horizontal = 18.dp, vertical = 8.dp),
													horizontalArrangement = Arrangement.spacedBy(8.dp),
													verticalAlignment = Alignment.CenterVertically,
												) {
													CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
													Text("Loading titles…", style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textMuted)
												}
											}
										} else {
											items(loadedTitles, key = { "src_title_${item.sourceName}_${it.id}" }) { titleManga ->
												val titleIncluded = titleManga.id !in uiState.excludedMangaIds
												Row(
													modifier = Modifier
														.fillMaxWidth()
														.padding(start = 18.dp, end = 12.dp)
														.clip(NemuriTheme.shape(8.dp))
														.clickable { viewModel.toggleMangaIncluded(titleManga.id) }
														.padding(vertical = 2.dp),
													verticalAlignment = Alignment.CenterVertically,
												) {
													Checkbox(
														checked = titleIncluded,
														onCheckedChange = { viewModel.toggleMangaIncluded(titleManga.id) },
														colors = CheckboxDefaults.colors(
															checkedColor = NemuriTheme.colors.cyan,
															checkmarkColor = NemuriTheme.colors.onCyan,
														),
													)
													Text(
														text = titleManga.title,
														style = MaterialTheme.typography.bodySmall,
														color = if (titleIncluded) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textMuted,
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
						} else {
							item(key = "cat_hint") {
								Text(
									text = "Pick one or more library shelves to batch-swap onto healthier sources, and optionally uncheck individual titles below.",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
							item(key = "cat_chips") {
								FlowRow(
									horizontalArrangement = Arrangement.spacedBy(8.dp),
									verticalArrangement = Arrangement.spacedBy(8.dp),
								) {
									uiState.categories.forEach { cat ->
										val selected = cat.id in uiState.selectedCategoryIds
										Surface(
											onClick = {
												NemuriHaptics.click(context)
												viewModel.toggleCategorySelection(cat.id)
											},
											shape = NemuriTheme.pillShape(),
											color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
											border = BorderStroke(
												1.dp,
												if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
											),
										) {
											Text(
												text = cat.title,
												style = MaterialTheme.typography.labelMedium,
												color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
												modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
											)
										}
									}
								}
							}
							if (uiState.categoryManga.isNotEmpty()) {
								items(uiState.categoryManga, key = { it.id }) { m ->
									val included = m.id !in uiState.excludedMangaIds
									val rowShape = NemuriTheme.shape(12.dp)
									Surface(
										color = if (included) NemuriTheme.colors.card else NemuriTheme.colors.surfaceElevated,
										shape = rowShape,
										border = BorderStroke(1.dp, NemuriTheme.colors.border),
										modifier = Modifier
											.fillMaxWidth()
											.clip(rowShape)
											.clickable { viewModel.toggleMangaIncluded(m.id) },
									) {
										Row(
											modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											Checkbox(
												checked = included,
												onCheckedChange = { viewModel.toggleMangaIncluded(m.id) },
												colors = CheckboxDefaults.colors(
													checkedColor = NemuriTheme.colors.cyan,
													checkmarkColor = NemuriTheme.colors.onCyan,
												),
											)
											Column(modifier = Modifier.weight(1f)) {
												Text(
													text = m.title,
													style = MaterialTheme.typography.bodyMedium,
													color = NemuriTheme.colors.textPrimary,
													maxLines = 1,
													overflow = TextOverflow.Ellipsis,
												)
												Text(
													text = m.source.getTitle(context),
													style = MaterialTheme.typography.labelSmall,
													color = NemuriTheme.colors.textMuted,
												)
											}
										}
									}
								}
							}
						}
					}

					Surface(color = NemuriTheme.colors.surface, tonalElevation = 4.dp) {
						Button(
							onClick = {
								NemuriHaptics.click(context)
								viewModel.goToTargets()
							},
							enabled = uiState.selectedTitleCount > 0,
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.cyan,
								contentColor = NemuriTheme.colors.onCyan,
							),
							shape = NemuriTheme.shape(12.dp),
							modifier = Modifier
								.fillMaxWidth()
								.navigationBarsPadding()
								.padding(16.dp),
						) {
							Text("Next: Pick Target Sources (${uiState.selectedTitleCount} title(s))")
						}
					}
				}
			}

			BrokenWizardStep.TARGETS -> {
				val filteredTargets = remember(uiState.orderedTargets, uiState.targetFilterQuery) {
					val q = uiState.targetFilterQuery.trim()
					uiState.orderedTargets.withIndex().filter { (_, t) ->
						q.isEmpty() || t.title.contains(q, ignoreCase = true)
					}
				}
				Column(modifier = Modifier.fillMaxSize()) {
					LazyColumn(
						modifier = Modifier.weight(1f),
						contentPadding = PaddingValues(16.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						item(key = "target_controls") {
							Surface(
								color = NemuriTheme.colors.card,
								shape = NemuriTheme.shapes.cardShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.border),
								modifier = Modifier.fillMaxWidth(),
							) {
								Column(
									modifier = Modifier.padding(12.dp),
									verticalArrangement = Arrangement.spacedBy(8.dp),
								) {
									val filterField = rememberSyncedTextField(uiState.targetFilterQuery, viewModel::setTargetFilterQuery)
									OutlinedTextField(
										value = filterField.fieldValue,
										onValueChange = filterField::onValueChange,
										placeholder = { Text("Filter target sources…") },
										singleLine = true,
										modifier = Modifier.fillMaxWidth(),
									)
									Row(
										modifier = Modifier.fillMaxWidth(),
										horizontalArrangement = Arrangement.SpaceBetween,
										verticalAlignment = Alignment.CenterVertically,
									) {
										Text(
											text = "${uiState.selectedTargetNames.size} of ${uiState.orderedTargets.size} selected",
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.cyan,
										)
										Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
											TextButton(onClick = viewModel::selectPinnedTargets) {
												Text("Pinned", color = NemuriTheme.colors.cyan)
											}
											TextButton(onClick = { viewModel.selectAllTargets(filteredTargets.map { it.value.name }) }) {
												Text("All", color = NemuriTheme.colors.cyan)
											}
											TextButton(onClick = viewModel::clearTargets) {
												Text("None", color = NemuriTheme.colors.textMuted)
											}
										}
									}
									Row(
										modifier = Modifier.fillMaxWidth(),
										horizontalArrangement = Arrangement.SpaceBetween,
										verticalAlignment = Alignment.CenterVertically,
									) {
										Column(modifier = Modifier.weight(1f)) {
											Text("Prefer Most Chapters", style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textPrimary)
											Text(
												text = if (uiState.preferMostChapters) "Pick match with highest chapter count" else "Strict priority list order (#1, #2…)",
												style = MaterialTheme.typography.labelSmall,
												color = NemuriTheme.colors.textMuted,
											)
										}
										Switch(
											checked = uiState.preferMostChapters,
											onCheckedChange = viewModel::setPreferMostChapters,
										)
									}
									Row(
										modifier = Modifier.fillMaxWidth(),
										horizontalArrangement = Arrangement.SpaceBetween,
										verticalAlignment = Alignment.CenterVertically,
									) {
										Column(modifier = Modifier.weight(1f)) {
											Text("Verify Chapters Serve Pages", style = MaterialTheme.typography.bodySmall, color = NemuriTheme.colors.textPrimary)
											Text(
												text = if (uiState.verifyPagesOnScan) "Tests first chapter image URL (slower, safer)" else "Skip page-load test (much faster scan)",
												style = MaterialTheme.typography.labelSmall,
												color = NemuriTheme.colors.textMuted,
											)
										}
										Switch(
											checked = uiState.verifyPagesOnScan,
											onCheckedChange = viewModel::setVerifyPagesOnScan,
										)
									}
								}
							}
						}

						itemsIndexed(filteredTargets, key = { _, item -> item.value.name }) { visIdx, indexed ->
							val idx = indexed.index
							val target = indexed.value
							val selected = target.name in uiState.selectedTargetNames
							val cardShape = NemuriTheme.shapes.cardShape
							val prevVisible = filteredTargets.getOrNull(visIdx - 1)?.value?.name
							val nextVisible = filteredTargets.getOrNull(visIdx + 1)?.value?.name
							Surface(
								color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.card,
								shape = cardShape,
								border = BorderStroke(
									1.dp,
									if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
								),
								modifier = Modifier
									.fillMaxWidth()
									.clip(cardShape)
									.clickable { viewModel.toggleTarget(target.name) },
							) {
								Row(
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									Checkbox(
										checked = selected,
										onCheckedChange = { viewModel.toggleTarget(target.name) },
										colors = CheckboxDefaults.colors(
											checkedColor = NemuriTheme.colors.cyan,
											checkmarkColor = NemuriTheme.colors.onCyan,
										),
									)
									Surface(
										shape = NemuriTheme.pillShape(),
										color = MaterialTheme.colorScheme.secondaryContainer,
									) {
										Text(
											text = "#${idx + 1}",
											style = MaterialTheme.typography.labelSmall,
											color = MaterialTheme.colorScheme.onSecondaryContainer,
											modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
										)
									}
									Spacer(Modifier.width(8.dp))
									Column(modifier = Modifier.weight(1f)) {
										Text(
											text = target.title,
											style = MaterialTheme.typography.titleSmall,
											color = NemuriTheme.colors.textPrimary,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
										Text(
											text = listOfNotNull(
												if (target.isNovel) "Novel" else "Manga",
												target.language,
											).joinToString(" • "),
											style = MaterialTheme.typography.labelSmall,
											color = NemuriTheme.colors.textMuted,
										)
									}
									IconButton(
										onClick = { viewModel.moveTargetToTop(target.name) },
										enabled = idx > 0,
									) {
										Icon(Icons.Default.PushPin, contentDescription = "Move to top", tint = NemuriTheme.colors.textSecondary, modifier = Modifier.size(16.dp))
									}
									IconButton(
										onClick = { prevVisible?.let { viewModel.moveTargetByName(target.name, it) } },
										enabled = prevVisible != null,
									) {
										Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", tint = NemuriTheme.colors.textSecondary)
									}
									IconButton(
										onClick = { nextVisible?.let { viewModel.moveTargetByName(target.name, it) } },
										enabled = nextVisible != null,
									) {
										Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", tint = NemuriTheme.colors.textSecondary)
									}
								}
							}
						}
					}

					Surface(color = NemuriTheme.colors.surface, tonalElevation = 4.dp) {
						Button(
							onClick = {
								NemuriHaptics.click(context)
								viewModel.startSmartReplaceScan()
							},
							enabled = uiState.selectedTargetNames.isNotEmpty(),
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.cyan,
								contentColor = NemuriTheme.colors.onCyan,
							),
							shape = NemuriTheme.shape(12.dp),
							modifier = Modifier
								.fillMaxWidth()
								.navigationBarsPadding()
								.padding(16.dp),
						) {
							Text("Scan ${uiState.selectedTitleCount} Title(s) Across ${uiState.selectedTargetNames.size} Source(s)")
						}
					}
				}
			}

			BrokenWizardStep.REVIEW -> {
				val counts = remember(uiState.proposals) {
					var sel = 0
					var ready = 0
					var downgrade = 0
					var noMatch = 0
					var failed = 0
					var applied = 0
					for (p in uiState.proposals) {
						if (p.isApplied) {
							applied++
						} else {
							if (p.errorMessage != null) failed++
							if (p.workingReplacement != null) {
								ready++
								if (p.isSelected) sel++
								if (p.isDowngrade) downgrade++
							} else {
								noMatch++
							}
						}
					}
					intArrayOf(sel, ready, downgrade, noMatch, failed, applied)
				}
				val readySelectedCount = counts[0]
				val readyCount = counts[1]
				val downgradeCount = counts[2]
				val noMatchCount = counts[3]
				val failedCount = counts[4]
				val appliedCount = counts[5]

				val filteredProposals = remember(uiState.proposals, uiState.reviewFilter) {
					when (uiState.reviewFilter) {
						ReSourceReviewFilter.ALL -> uiState.proposals
						ReSourceReviewFilter.READY -> uiState.proposals.filter { !it.isApplied && it.workingReplacement != null }
						ReSourceReviewFilter.DOWNGRADE -> uiState.proposals.filter { !it.isApplied && it.isDowngrade }
						ReSourceReviewFilter.NO_MATCH -> uiState.proposals.filter { !it.isApplied && it.workingReplacement == null }
						ReSourceReviewFilter.FAILED -> uiState.proposals.filter { !it.isApplied && it.errorMessage != null }
						ReSourceReviewFilter.APPLIED -> uiState.proposals.filter { it.isApplied }
					}
				}

				Column(modifier = Modifier.fillMaxSize()) {
					if (uiState.isScanning || uiState.isApplying) {
						Surface(
							color = NemuriTheme.colors.tealContainer,
							modifier = Modifier.fillMaxWidth(),
						) {
							Column(
								modifier = Modifier.padding(14.dp),
								verticalArrangement = Arrangement.spacedBy(8.dp),
							) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
									verticalAlignment = Alignment.CenterVertically,
								) {
									Column(modifier = Modifier.weight(1f)) {
										Text(
											text = if (uiState.isApplying) {
												"Migrating (${uiState.applyDone}/${uiState.applyTotal})…"
											} else {
												"Scanning replacements (${uiState.scanDone}/${uiState.scanTotal})…"
											},
											style = MaterialTheme.typography.labelLarge,
											color = NemuriTheme.colors.cyan,
										)
										if (uiState.currentScanTitle.isNotBlank()) {
											Text(
												text = uiState.currentScanTitle,
												style = MaterialTheme.typography.labelSmall,
												color = NemuriTheme.colors.textSecondary,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
										}
									}
									if (uiState.isScanning) {
										TextButton(onClick = viewModel::cancelScan) {
											Text("Stop", color = NemuriTheme.colors.amber)
										}
									} else if (uiState.isApplying) {
										TextButton(onClick = viewModel::stopApply) {
											Text("Stop", color = NemuriTheme.colors.danger)
										}
									}
								}
								val frac = if (uiState.isApplying && uiState.applyTotal > 0) {
									uiState.applyDone.toFloat() / uiState.applyTotal
								} else if (uiState.scanTotal > 0) {
									uiState.scanDone.toFloat() / uiState.scanTotal
								} else {
									0f
								}
								LinearProgressIndicator(
									progress = { frac },
									color = NemuriTheme.colors.cyan,
									trackColor = NemuriTheme.colors.surfaceElevated,
									modifier = Modifier.fillMaxWidth(),
								)
							}
						}
					}

					if (uiState.rateLimitedSources.isNotEmpty()) {
						Surface(
							color = NemuriTheme.colors.amber.copy(alpha = 0.14f),
							border = BorderStroke(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.45f)),
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 16.dp, vertical = 4.dp),
							shape = NemuriTheme.shape(10.dp),
						) {
							Text(
								text = "Paused throttled sources: ${uiState.rateLimitedSources.values.distinct().joinToString()}",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.amber,
								modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
							)
						}
					}

					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState())
							.padding(horizontal = 16.dp, vertical = 8.dp),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						ReSourceReviewFilter.entries.forEach { filter ->
							val count = when (filter) {
								ReSourceReviewFilter.ALL -> uiState.proposals.size
								ReSourceReviewFilter.READY -> readyCount
								ReSourceReviewFilter.DOWNGRADE -> downgradeCount
								ReSourceReviewFilter.NO_MATCH -> noMatchCount
								ReSourceReviewFilter.FAILED -> failedCount
								ReSourceReviewFilter.APPLIED -> appliedCount
							}
							val active = uiState.reviewFilter == filter
							Surface(
								onClick = { viewModel.setReviewFilter(filter) },
								shape = NemuriTheme.pillShape(),
								color = if (active) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								border = BorderStroke(1.dp, if (active) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
							) {
								Text(
									text = "${filter.label} ($count)",
									style = MaterialTheme.typography.labelSmall,
									color = if (active) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
								)
							}
						}
					}

					if (readyCount > 0 || (failedCount > 0 && !uiState.isApplying)) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							if (readyCount > 0) {
								TextButton(onClick = viewModel::selectAllReady, contentPadding = PaddingValues(horizontal = 8.dp)) {
									Text("Select All Ready", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.cyan)
								}
								if (downgradeCount > 0) {
									TextButton(onClick = viewModel::deselectDowngrades, contentPadding = PaddingValues(horizontal = 8.dp)) {
										Text("Skip Downgrades", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.amber)
									}
								}
								if (readySelectedCount > 0) {
									TextButton(onClick = viewModel::deselectAllReady, contentPadding = PaddingValues(horizontal = 8.dp)) {
										Text("Clear", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.textMuted)
									}
								}
							}
							if (failedCount > 0 && !uiState.isApplying) {
								TextButton(onClick = { viewModel.retryFailedProposals() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
									Text("Retry Failed", style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.danger)
								}
							}
						}
					}

					LazyColumn(
						modifier = Modifier.weight(1f),
						contentPadding = PaddingValues(
							start = 16.dp,
							end = 16.dp,
							top = 16.dp,
							bottom = 16.dp + innerPadding.calculateBottomPadding(),
						),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						items(filteredProposals, key = { it.seed.id }) { proposal ->
							SmartReplaceProposalCard(
								proposal = proposal,
								enabled = !uiState.isApplying,
								onToggleSelected = { viewModel.toggleProposalSelected(proposal.seed.id) },
								onOpenCandidatePicker = { viewModel.openCandidatePicker(proposal.seed.id) },
								onConfirmOne = { pendingSingleSwap = proposal },
								onManualMigrate = { viewModel.openManualPicker(proposal.seed) },
							)
						}
					}

					val anyApplied = appliedCount > 0
					if (readySelectedCount > 0 || anyApplied) {
						Surface(color = NemuriTheme.colors.surface, tonalElevation = 4.dp) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(16.dp),
								horizontalArrangement = Arrangement.spacedBy(10.dp),
							) {
								if (anyApplied) {
									OutlinedButton(
										onClick = onBack,
										enabled = !uiState.isApplying,
										shape = NemuriTheme.shape(12.dp),
										border = BorderStroke(1.dp, NemuriTheme.colors.border),
										modifier = Modifier.weight(if (readySelectedCount > 0) 0.42f else 1f),
									) {
										Text("Done & Exit", color = NemuriTheme.colors.textPrimary)
									}
								}
								if (readySelectedCount > 0) {
									Button(
										onClick = {
											NemuriHaptics.click(context)
											viewModel.openBatchConfirmDialog()
										},
										enabled = !uiState.isApplying,
										colors = ButtonDefaults.buttonColors(
											containerColor = NemuriTheme.colors.cyan,
											contentColor = NemuriTheme.colors.onCyan,
										),
										shape = NemuriTheme.shape(12.dp),
										modifier = Modifier.weight(if (anyApplied) 0.58f else 1f),
									) {
										Text("Confirm Selected ($readySelectedCount)")
									}
								}
							}
						}
					}
				}
			}

			BrokenWizardStep.MANUAL_PICK -> {
				val seed = uiState.manualPickSeed
				Column(modifier = Modifier.fillMaxSize()) {
					LazyColumn(
						modifier = Modifier.weight(1f),
						contentPadding = PaddingValues(16.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						item(key = "manual_query") {
							val queryField = rememberSyncedTextField(uiState.manualQuery, viewModel::setManualQuery)
							OutlinedTextField(
								value = queryField.fieldValue,
								onValueChange = queryField::onValueChange,
								label = { Text("Search query for ${seed?.title ?: "title"}") },
								singleLine = true,
								keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
								keyboardActions = KeyboardActions(
									onSearch = {
										if (!uiState.manualIsSearching && uiState.manualSelectedSourceNames.isNotEmpty()) {
											viewModel.searchManualCandidates()
										}
									},
								),
								modifier = Modifier.fillMaxWidth(),
							)
						}
						item(key = "manual_sources") {
							Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
									verticalAlignment = Alignment.CenterVertically,
								) {
									Text(
										text = "TARGET SOURCES (${uiState.manualSelectedSourceNames.size}/${uiState.manualAvailableSources.size})",
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.cyan,
									)
									Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
										TextButton(onClick = viewModel::selectAllManualSources) {
											Text("All", color = NemuriTheme.colors.cyan)
										}
										TextButton(onClick = viewModel::clearManualSources) {
											Text("None", color = NemuriTheme.colors.textMuted)
										}
									}
								}
								Row(
									modifier = Modifier
										.fillMaxWidth()
										.horizontalScroll(rememberScrollState()),
									horizontalArrangement = Arrangement.spacedBy(6.dp),
								) {
									uiState.manualAvailableSources.forEach { src ->
										val selected = src.name in uiState.manualSelectedSourceNames
										val chipShape = NemuriTheme.pillShape()
										Surface(
											color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
											shape = chipShape,
											border = BorderStroke(1.dp, if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
											modifier = Modifier
												.clip(chipShape)
												.clickable { viewModel.toggleManualSource(src.name) },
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
						item(key = "manual_actions") {
							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								Button(
									onClick = {
										NemuriHaptics.click(context)
										viewModel.searchManualCandidates()
									},
									enabled = !uiState.manualIsSearching && !uiState.manualIsRunningAi && uiState.manualSelectedSourceNames.isNotEmpty(),
									colors = ButtonDefaults.buttonColors(
										containerColor = NemuriTheme.colors.cyan,
										contentColor = NemuriTheme.colors.onCyan,
									),
									shape = NemuriTheme.shape(12.dp),
									modifier = Modifier.weight(1f),
								) {
									if (uiState.manualIsSearching) {
										CircularProgressIndicator(
											color = NemuriTheme.colors.onCyan,
											strokeWidth = 2.dp,
											modifier = Modifier.size(18.dp),
										)
										Spacer(Modifier.width(8.dp))
										Text("Searching…")
									} else {
										Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
										Spacer(Modifier.width(8.dp))
										Text("Search Sources")
									}
								}
								if (uiState.isAiEnabled) {
									OutlinedButton(
										onClick = {
											NemuriHaptics.click(context)
											viewModel.runManualAiFallback()
										},
										enabled = !uiState.manualIsSearching && !uiState.manualIsRunningAi && uiState.manualSelectedSourceNames.isNotEmpty(),
										shape = NemuriTheme.shape(12.dp),
										border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
									) {
										if (uiState.manualIsRunningAi) {
											CircularProgressIndicator(
												color = MaterialTheme.colorScheme.primary,
												strokeWidth = 2.dp,
												modifier = Modifier.size(16.dp),
											)
										} else {
											Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
											Spacer(Modifier.width(4.dp))
											Text("AI Aliases", color = MaterialTheme.colorScheme.primary)
										}
									}
								}
							}
						}
						if (uiState.manualAiQueries.isNotEmpty()) {
							item(key = "manual_ai_queries") {
								Text(
									text = "AI tried: ${uiState.manualAiQueries.joinToString(" • ")}",
									style = MaterialTheme.typography.labelSmall,
									color = MaterialTheme.colorScheme.primary,
								)
							}
						}
						if (uiState.manualHasSearched && !uiState.manualIsSearching && !uiState.manualIsRunningAi && uiState.manualCandidates.isEmpty()) {
							item(key = "manual_empty") {
								NemuriEmptyState(
									icon = Icons.Default.Search,
									title = "No matches found",
									subtitle = "Adjust the search query, select more target sources, or try AI Aliases.",
								)
							}
						} else if (uiState.manualCandidates.isNotEmpty()) {
							items(uiState.manualCandidates, key = { "${it.manga.source.name}:${it.manga.id}" }) { cand ->
								val cardShape = NemuriTheme.shapes.cardShape
								Surface(
									color = NemuriTheme.colors.card,
									shape = cardShape,
									border = BorderStroke(1.dp, NemuriTheme.colors.border),
									modifier = Modifier
										.fillMaxWidth()
										.clip(cardShape)
										.clickable { viewModel.stageManualCandidate(cand.manga) },
								) {
									Row(
										modifier = Modifier.padding(12.dp),
										horizontalArrangement = Arrangement.spacedBy(12.dp),
										verticalAlignment = Alignment.CenterVertically,
									) {
										MangaCoverImage(
											manga = cand.manga,
											coverUrl = cand.manga.coverUrl,
											targetWidthPx = 160,
											targetHeightPx = 224,
											modifier = Modifier
												.size(width = 46.dp, height = 66.dp)
												.clip(NemuriTheme.shape(8.dp)),
										)
										Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
											Text(
												text = cand.manga.title,
												style = MaterialTheme.typography.titleSmall,
												color = NemuriTheme.colors.textPrimary,
												maxLines = 2,
												overflow = TextOverflow.Ellipsis,
											)
											Text(
												text = listOfNotNull(
													cand.sourceTitle,
													"${cand.chaptersCount} ch",
													cand.latestChapterLabel,
												).joinToString(" • "),
												style = MaterialTheme.typography.bodySmall,
												color = NemuriTheme.colors.textMuted,
											)
										}
										Button(
											onClick = { viewModel.stageManualCandidate(cand.manga) },
											colors = ButtonDefaults.buttonColors(
												containerColor = NemuriTheme.colors.tealContainer,
												contentColor = NemuriTheme.colors.cyan,
											),
											shape = NemuriTheme.shape(10.dp),
										) {
											Text("Stage")
										}
									}
								}
							}
						}
					}
				}
			}
		}
	}

	pendingSingleSwap?.let { proposal ->
		val target = proposal.workingReplacement
		if (target != null) {
			AlertDialog(
				onDismissRequest = { pendingSingleSwap = null },
				containerColor = NemuriTheme.colors.sheet,
				title = {
					Text(
						text = if (proposal.isDowngrade) "Confirm Swap (Chapter Loss Warning)" else "Confirm Source Swap",
						color = NemuriTheme.colors.textPrimary,
					)
				},
				text = {
					Text(
						text = buildString {
							append("Replace \"${proposal.seed.title}\" (${proposal.seed.source.getTitle(context)}, ${proposal.seedChaptersCount} ch) ")
							append("with ${target.source.getTitle(context)} (${target.chaptersCount()} ch) and remove the old entry?")
							if (proposal.isDowngrade) {
								append("\n\nWarning: The replacement has fewer chapters than the current source.")
							}
						},
						style = MaterialTheme.typography.bodyMedium,
						color = if (proposal.isDowngrade) NemuriTheme.colors.amber else NemuriTheme.colors.textSecondary,
					)
				},
				confirmButton = {
					Button(
						onClick = {
							val toSwap = proposal
							pendingSingleSwap = null
							viewModel.confirmSingleProposal(toSwap)
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = if (proposal.isDowngrade) NemuriTheme.colors.amber else NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
					) {
						Text("Swap Now")
					}
				},
				dismissButton = {
					TextButton(onClick = { pendingSingleSwap = null }) {
						Text("Cancel", color = NemuriTheme.colors.textMuted)
					}
				},
			)
		}
	}

	uiState.candidatePickerSeedId?.let { pickerSeedId ->
		val proposal = uiState.proposals.firstOrNull { it.seed.id == pickerSeedId }
		if (proposal != null) {
			NemuriCenteredDialog(
				title = "Choose Replacement",
				subtitle = proposal.seed.title,
				onDismiss = viewModel::dismissCandidatePicker,
			) {
				LazyColumn(
					modifier = Modifier.fillMaxWidth(),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					items(proposal.alternateCandidates, key = { "${it.source.name}:${it.id}" }) { cand ->
						val isCurrent = proposal.workingReplacement?.id == cand.id &&
							proposal.workingReplacement.source.name == cand.source.name
						val candCount = cand.chaptersCount()
						val delta = candCount - proposal.seedChaptersCount
						val rowShape = NemuriTheme.shape(12.dp)
						Surface(
							color = if (isCurrent) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
							shape = rowShape,
							border = BorderStroke(1.dp, if (isCurrent) NemuriTheme.colors.cyan else NemuriTheme.colors.border),
							modifier = Modifier
								.fillMaxWidth()
								.clip(rowShape)
								.clickable {
									NemuriHaptics.click(context)
									viewModel.selectCandidateForProposal(proposal.seed.id, cand)
								},
						) {
							Row(
								modifier = Modifier.padding(10.dp),
								horizontalArrangement = Arrangement.spacedBy(10.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								MangaCoverImage(
									manga = cand,
									coverUrl = cand.coverUrl,
									targetWidthPx = 144,
									targetHeightPx = 200,
									modifier = Modifier
										.size(width = 40.dp, height = 56.dp)
										.clip(NemuriTheme.shape(6.dp)),
								)
								Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
									Text(
										text = cand.source.getTitle(context),
										style = MaterialTheme.typography.titleSmall,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									val latestLbl = formatLatestChapterLabel(cand.chapters)
									Text(
										text = listOfNotNull("${candCount} ch", latestLbl).joinToString(" • "),
										style = MaterialTheme.typography.bodySmall,
										color = NemuriTheme.colors.textMuted,
									)
									if (proposal.seedChaptersCount > 0) {
										Text(
											text = when {
												delta > 0 -> "+$delta ch vs current"
												delta < 0 -> "$delta ch vs current"
												else -> "Same count"
											},
											style = MaterialTheme.typography.labelSmall,
											color = if (delta >= 0) NemuriTheme.colors.healthy else NemuriTheme.colors.amber,
										)
									}
								}
							}
						}
					}
				}
			}
		}
	}

	if (uiState.showBatchConfirmDialog) {
		val count = uiState.proposals.count { it.isSelected && !it.isApplied && it.workingReplacement != null }
		var keepOldEntry by rememberSaveable { mutableStateOf(false) }
		var migrateHistory by rememberSaveable { mutableStateOf(true) }
		var migrateBookmarks by rememberSaveable { mutableStateOf(true) }
		var migrateCategories by rememberSaveable { mutableStateOf(true) }
		var migrateTrackers by rememberSaveable { mutableStateOf(true) }
		var migratePrefs by rememberSaveable { mutableStateOf(true) }

		NemuriCenteredDialog(
			title = "Confirm ReSource Swap",
			subtitle = "$count selected title(s)",
			onDismiss = viewModel::dismissBatchConfirmDialog,
			footer = {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					TextButton(
						onClick = viewModel::dismissBatchConfirmDialog,
						modifier = Modifier.weight(0.4f),
					) {
						Text("Cancel", color = NemuriTheme.colors.textMuted)
					}
					Button(
						onClick = {
							NemuriHaptics.heavyClick(context)
							viewModel.confirmBatchMigration(
								MigrationOptions(
									keepOldEntry = keepOldEntry,
									migrateHistory = migrateHistory,
									migrateBookmarks = migrateBookmarks,
									migrateCategories = migrateCategories,
									migrateTrackers = migrateTrackers,
									migratePrefsAndCover = migratePrefs,
								),
							)
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = NemuriTheme.colors.cyan,
							contentColor = NemuriTheme.colors.onCyan,
						),
						shape = NemuriTheme.shape(12.dp),
						modifier = Modifier.weight(0.6f),
					) {
						Text("ReSource ($count)")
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
				MigrationOptionCheckbox("Keep old entries in library (Copy instead of Move)", keepOldEntry) { keepOldEntry = it }
				MigrationOptionCheckbox("Migrate reading history & progress", migrateHistory) { migrateHistory = it }
				MigrationOptionCheckbox("Migrate bookmarks", migrateBookmarks) { migrateBookmarks = it }
				MigrationOptionCheckbox("Migrate library categories", migrateCategories) { migrateCategories = it }
				MigrationOptionCheckbox("Migrate AniList / MAL / Kitsu trackers", migrateTrackers) { migrateTrackers = it }
				MigrationOptionCheckbox("Migrate reader settings & custom covers", migratePrefs) { migratePrefs = it }
			}
		}
	}
}

@Composable
private fun SmartReplaceProposalCard(
	proposal: SmartReplaceProposal,
	enabled: Boolean,
	onToggleSelected: () -> Unit,
	onOpenCandidatePicker: () -> Unit,
	onConfirmOne: () -> Unit,
	onManualMigrate: () -> Unit,
) {
	val context = LocalContext.current
	val cardShape = NemuriTheme.shapes.cardShape

	Surface(
		color = NemuriTheme.colors.card,
		shape = cardShape,
		border = BorderStroke(
			1.dp,
			when {
				proposal.isApplied -> NemuriTheme.colors.healthy.copy(alpha = 0.6f)
				proposal.isDowngrade && proposal.isSelected -> NemuriTheme.colors.amber.copy(alpha = 0.7f)
				proposal.isSelected -> NemuriTheme.colors.cyan.copy(alpha = 0.55f)
				else -> NemuriTheme.colors.border
			},
		),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier.padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				if (proposal.workingReplacement != null && !proposal.isApplied) {
					Checkbox(
						checked = proposal.isSelected,
						onCheckedChange = { onToggleSelected() },
						enabled = enabled,
						colors = CheckboxDefaults.colors(
							checkedColor = NemuriTheme.colors.cyan,
							checkmarkColor = NemuriTheme.colors.onCyan,
						),
					)
				}
				Text(
					text = proposal.seed.title,
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.Bold,
					color = NemuriTheme.colors.textPrimary,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.weight(1f),
				)
				if (proposal.isApplied) {
					Icon(
						imageVector = Icons.Default.CheckCircle,
						contentDescription = "Migrated",
						tint = NemuriTheme.colors.healthy,
					)
				}
			}

			// Side-by-side From -> To comparison row
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				// Current side
				Row(
					modifier = Modifier.weight(1f),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					MangaCoverImage(
						manga = proposal.seed,
						coverUrl = proposal.seed.coverUrl,
						targetWidthPx = 144,
						targetHeightPx = 200,
						modifier = Modifier
							.size(width = 40.dp, height = 56.dp)
							.clip(NemuriTheme.shape(6.dp)),
					)
					Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
						Text(
							text = proposal.seedSourceTitle,
							style = MaterialTheme.typography.labelMedium,
							color = NemuriTheme.colors.textSecondary,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = listOfNotNull("${proposal.seedChaptersCount} ch", proposal.seedLatestChapterLabel).joinToString(" • "),
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.textMuted,
						)
					}
				}

				Icon(
					imageVector = Icons.AutoMirrored.Filled.ArrowForward,
					contentDescription = null,
					tint = NemuriTheme.colors.cyan,
					modifier = Modifier.size(16.dp),
				)

				// Target side
				val replacement = proposal.workingReplacement
				if (replacement != null) {
					Row(
						modifier = Modifier.weight(1f),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						MangaCoverImage(
							manga = replacement,
							coverUrl = replacement.coverUrl,
							targetWidthPx = 144,
							targetHeightPx = 200,
							modifier = Modifier
								.size(width = 40.dp, height = 56.dp)
								.clip(NemuriTheme.shape(6.dp)),
						)
						Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
							Text(
								text = proposal.replacementSourceTitle.orEmpty(),
								style = MaterialTheme.typography.labelMedium,
								fontWeight = FontWeight.SemiBold,
								color = NemuriTheme.colors.cyan,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
							Text(
								text = listOfNotNull("${proposal.replacementChaptersCount} ch", proposal.replacementLatestChapterLabel).joinToString(" • "),
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.textSecondary,
							)
							if (proposal.seedChaptersCount > 0) {
								val delta = proposal.chapterDelta
								Text(
									text = when {
										delta > 0 -> "+$delta ch"
										delta < 0 -> "$delta ch"
										else -> "Same"
									},
									style = MaterialTheme.typography.labelSmall,
									color = if (delta >= 0) NemuriTheme.colors.healthy else NemuriTheme.colors.amber,
								)
							}
						}
					}
				} else {
					Text(
						text = "No automatic match",
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.amber,
						modifier = Modifier.weight(1f),
					)
				}
			}

			if (!proposal.isApplied) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					if (proposal.alternateCandidates.size > 1) {
						OutlinedButton(
							onClick = {
								NemuriHaptics.click(context)
								onOpenCandidatePicker()
							},
							enabled = enabled,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
							shape = NemuriTheme.shape(10.dp),
							contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
						) {
							Text("Switch (${proposal.alternateCandidates.size})", color = NemuriTheme.colors.textSecondary)
						}
					}
					OutlinedButton(
						onClick = {
							NemuriHaptics.click(context)
							onManualMigrate()
						},
						enabled = enabled,
						border = BorderStroke(1.dp, NemuriTheme.colors.border),
						shape = NemuriTheme.shape(10.dp),
						contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
					) {
						Text("Manual", color = NemuriTheme.colors.textSecondary)
					}
					Spacer(Modifier.weight(1f))
					if (proposal.workingReplacement != null) {
						Button(
							onClick = {
								NemuriHaptics.click(context)
								onConfirmOne()
							},
							enabled = enabled,
							colors = ButtonDefaults.buttonColors(
								containerColor = NemuriTheme.colors.tealContainer,
								contentColor = NemuriTheme.colors.cyan,
							),
							shape = NemuriTheme.shape(10.dp),
							contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
						) {
							Text("Swap Now")
						}
					}
				}
			}

			if (!proposal.errorMessage.isNullOrBlank()) {
				Text(
					text = proposal.errorMessage,
					style = MaterialTheme.typography.bodySmall,
					color = NemuriTheme.colors.danger,
				)
			}
		}
	}
}
