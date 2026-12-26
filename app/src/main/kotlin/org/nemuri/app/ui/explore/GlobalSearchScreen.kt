package org.nemuri.app.ui.explore

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.SubcomposeAsyncImage
import org.koitharu.kotatsu.core.parser.favicon.faviconUri
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.search.domain.SearchKind
import org.nemuri.app.browser.CloudFlareActivity
import org.nemuri.app.browser.NemuriBrowserActivity
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.BatchCategoryPickerDialog
import org.nemuri.app.ui.components.BatchLibrarySelectionBar
import org.nemuri.app.ui.components.DismissKeyboardOnScroll
import org.nemuri.app.ui.components.MangaCompactGridCard
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NonWrappingBadgeText
import org.nemuri.app.ui.components.rememberSyncedTextField
import org.nemuri.app.ui.theme.NemuriTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalSearchScreen(
	initialQuery: String = "",
	onBack: () -> Unit,
	onOpenDetails: (Manga) -> Unit,
	onOpenSourceBrowse: (sourceName: String, query: String) -> Unit,
	viewModel: GlobalSearchViewModel = viewModel(key = "global_search:$initialQuery"),
) {
	val context = LocalContext.current
	val keyboardController = LocalSoftwareKeyboardController.current
	val searchFocusRequester = remember { FocusRequester() }
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()

	LaunchedEffect(initialQuery) {
		viewModel.bind(initialQuery)
		if (initialQuery.isBlank()) {
			searchFocusRequester.requestFocus()
		}
	}

	var showErrors by remember { mutableStateOf(false) }
	val selectedManga = remember(uiState.activeQuery) { mutableStateMapOf<Long, Manga>() }
	var showBatchCategoryPicker by remember { mutableStateOf(false) }

	BackHandler(enabled = selectedManga.isNotEmpty()) {
		selectedManga.clear()
	}

	var retryTargetSource by remember { mutableStateOf<MangaSource?>(null) }
	val cfLauncher = rememberLauncherForActivityResult(CloudFlareActivity.Contract()) { success ->
		val source = retryTargetSource
		retryTargetSource = null
		if (success && source != null) {
			viewModel.retrySource(source)
		}
	}
	val browserLauncher = rememberLauncherForActivityResult(NemuriBrowserActivity.Contract()) { success ->
		val source = retryTargetSource
		retryTargetSource = null
		if (success && source != null) {
			viewModel.retrySource(source)
		}
	}

	Column(
		modifier = Modifier
			.fillMaxSize()
			.background(NemuriTheme.colors.background)
			.statusBarsPadding()
			.navigationBarsPadding(),
	) {
		// Search Header
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 8.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			IconButton(onClick = onBack) {
				Icon(
					imageVector = Icons.AutoMirrored.Filled.ArrowBack,
					contentDescription = "Back",
					tint = NemuriTheme.colors.textPrimary,
				)
			}
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = NemuriTheme.shape(16.dp),
				modifier = Modifier
					.weight(1f)
					.height(44.dp)
					.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(16.dp)),
			) {
				val queryField = rememberSyncedTextField(uiState.query, viewModel::setQuery)
				Row(
					modifier = Modifier.padding(horizontal = 12.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Icon(
						imageVector = Icons.Default.Search,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(18.dp),
					)
					Box(modifier = Modifier.weight(1f)) {
						if (queryField.fieldValue.text.isEmpty()) {
							Text(
								text = "Search titles, tags, or ask by Resonance…",
								style = MaterialTheme.typography.bodyMedium,
								color = NemuriTheme.colors.textDim,
								maxLines = 1,
							)
						}
						BasicTextField(
							value = queryField.fieldValue,
							onValueChange = queryField::onValueChange,
							singleLine = true,
							textStyle = MaterialTheme.typography.bodyMedium.copy(color = NemuriTheme.colors.textPrimary),
							cursorBrush = SolidColor(NemuriTheme.colors.cyan),
							keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
							keyboardActions = KeyboardActions(
								onSearch = {
									keyboardController?.hide()
									viewModel.submitSearch()
								},
							),
							modifier = Modifier
								.fillMaxWidth()
								.focusRequester(searchFocusRequester),
						)
					}
					if (queryField.fieldValue.text.isNotEmpty()) {
						Box(
							modifier = Modifier
								.size(40.dp)
								.clip(NemuriTheme.shapes.pillOrSquare)
								.clickable {
									queryField.clear()
									viewModel.submitSearch("")
								},
							contentAlignment = Alignment.Center,
						) {
							Icon(
								imageVector = Icons.Default.Close,
								contentDescription = "Clear",
								tint = NemuriTheme.colors.textMuted,
								modifier = Modifier.size(18.dp),
							)
						}
					}
				}
			}
			Surface(
				color = NemuriTheme.colors.cyan,
				shape = NemuriTheme.shape(12.dp),
				modifier = Modifier
					.height(44.dp)
					.clip(NemuriTheme.shape(12.dp))
					.clickable {
						keyboardController?.hide()
						viewModel.submitSearch()
					},
			) {
				Box(
					modifier = Modifier.padding(horizontal = 14.dp),
					contentAlignment = Alignment.Center,
				) {
					Text(
						text = "Search",
						style = MaterialTheme.typography.labelLarge,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.onCyan,
					)
				}
			}
		}

		// Search Kind & Scope Filter Chips
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.horizontalScroll(rememberScrollState())
				.padding(horizontal = 12.dp, vertical = 4.dp),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			SearchScopeFilter.entries.forEach { scope ->
				SearchChip(
					label = scope.label,
					selected = uiState.scopeFilter == scope,
					onClick = { viewModel.setScopeFilter(scope) },
				)
			}
			SearchKind.entries.forEach { kind ->
				SearchChip(
					label = when (kind) {
						SearchKind.SIMPLE -> "Default"
						SearchKind.TITLE -> "Title"
						SearchKind.AUTHOR -> "Author"
						SearchKind.TAG -> "Tag/Genre"
					},
					selected = uiState.searchKind == kind,
					onClick = { viewModel.setSearchKind(kind) },
				)
			}
		}

		if (uiState.expandedAliases.isNotEmpty()) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.horizontalScroll(rememberScrollState())
					.padding(horizontal = 12.dp, vertical = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				Text(
					text = "Smart Aliases:",
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
				)
				uiState.expandedAliases.forEach { alias ->
					SearchChip(
						label = alias,
						selected = false,
						onClick = {
							viewModel.setQuery(alias)
							viewModel.submitSearch(alias)
						},
					)
				}
			}
		}

		if (uiState.isSearching && uiState.totalCount > 0) {
			LinearProgressIndicator(
				progress = { (uiState.completedCount.toFloat() / uiState.totalCount.toFloat()).coerceIn(0f, 1f) },
				color = NemuriTheme.colors.cyan,
				trackColor = NemuriTheme.colors.border,
				modifier = Modifier
					.fillMaxWidth()
					.height(2.5.dp),
			)
		} else {
			HorizontalDivider(color = NemuriTheme.colors.border, modifier = Modifier.padding(top = 4.dp))
		}

		if (selectedManga.isNotEmpty()) {
			BatchLibrarySelectionBar(
				selectedCount = selectedManga.size,
				onSelectAll = {
					uiState.sections.forEach { sec ->
						sec.items.forEach { m -> selectedManga[m.id] = m }
					}
				},
				onClear = { selectedManga.clear() },
				onAddSelectedToLibrary = { showBatchCategoryPicker = true },
			)
		}

		if (uiState.activeQuery.isBlank()) {
			val recentListState = rememberLazyListState()
			DismissKeyboardOnScroll { recentListState.isScrollInProgress }
			LazyColumn(
				state = recentListState,
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(16.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				if (uiState.recentQueries.isNotEmpty()) {
					item(contentType = "recent_header") {
						Row(
							modifier = Modifier.fillMaxWidth(),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.SpaceBetween,
						) {
							Text(
								text = "RECENT SEARCHES",
								style = MaterialTheme.typography.labelSmall,
								color = NemuriTheme.colors.cyan,
							)
							TextButton(onClick = viewModel::clearRecentQueries) {
								Icon(
									imageVector = Icons.Default.DeleteSweep,
									contentDescription = null,
									tint = NemuriTheme.colors.textMuted,
									modifier = Modifier.size(16.dp),
								)
								Spacer(modifier = Modifier.width(4.dp))
								Text("Clear all", color = NemuriTheme.colors.textMuted)
							}
						}
					}
					item(contentType = "recent_chips") {
						FlowRow(
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							uiState.recentQueries.forEach { past ->
								Surface(
									color = NemuriTheme.colors.surfaceElevated,
									shape = NemuriTheme.pillShape(),
									modifier = Modifier
										.border(1.dp, NemuriTheme.colors.border, NemuriTheme.pillShape())
										.clip(NemuriTheme.pillShape())
										.clickable { viewModel.submitSearch(past) },
								) {
									Row(
										modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(6.dp),
									) {
										Icon(
											imageVector = Icons.Default.History,
											contentDescription = null,
											tint = NemuriTheme.colors.textMuted,
											modifier = Modifier.size(15.dp),
										)
										Text(
											text = past,
											style = MaterialTheme.typography.labelMedium,
											color = NemuriTheme.colors.textPrimary,
										)
										Box(
											modifier = Modifier
												.size(32.dp)
												.clip(NemuriTheme.shapes.pillOrSquare)
												.clickable { viewModel.deleteRecentQuery(past) },
											contentAlignment = Alignment.Center,
										) {
											Icon(
												imageVector = Icons.Default.Close,
												contentDescription = "Delete",
												tint = NemuriTheme.colors.textDim,
												modifier = Modifier.size(16.dp),
											)
										}
									}
								}
							}
						}
					}
				} else {
					item(contentType = "empty_state") {
						NemuriEmptyState(
							icon = Icons.Default.Search,
							title = "Search across your sources",
							subtitle = "Type a title, author, or comma-separated genre tags (using Tag/Genre mode).",
						)
					}
				}
			}
		} else if (!uiState.isSearching &&
			uiState.sections.isEmpty() &&
			uiState.sourceErrors.isEmpty() &&
			uiState.libraryResonanceHits.isEmpty()
		) {
			NemuriEmptyState(
				icon = Icons.Default.SearchOff,
				title = "No results for \"${uiState.activeQuery}\"",
				subtitle = if (uiState.totalCount == 0) {
					"No enabled sources matched the selected filter."
				} else {
					"Searched ${uiState.totalCount} source(s) with no matches."
				},
				actionLabel = if (uiState.activeQuery.isNotBlank()) "Clear Search" else null,
				onAction = if (uiState.activeQuery.isNotBlank()) { { viewModel.submitSearch("") } } else null,
			)
		} else {
			val resultsListState = rememberLazyListState()
			DismissKeyboardOnScroll { resultsListState.isScrollInProgress }
			LazyColumn(
				state = resultsListState,
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(16.dp),
			) {
				if (uiState.isSearching) {
					item(contentType = "search_progress") {
						Text(
							text = "Searched ${uiState.completedCount} of ${uiState.totalCount} sources • ${uiState.sections.size} with matches",
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.cyan,
							modifier = Modifier.padding(horizontal = 16.dp),
						)
					}
				}

				if (uiState.libraryResonanceHits.isNotEmpty()) {
					item(key = "library_resonance_hits", contentType = "resonance_strip") {
						Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 16.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Text(
									text = "〰️ Library Resonance Matches",
									style = MaterialTheme.typography.titleSmall,
									color = NemuriTheme.colors.cyan,
								)
								Text(
									text = "${uiState.libraryResonanceHits.size} match(es)",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.horizontalScroll(rememberScrollState())
									.padding(horizontal = 16.dp),
								horizontalArrangement = Arrangement.spacedBy(10.dp),
							) {
								uiState.libraryResonanceHits.take(10).forEach { hit ->
									Surface(
										color = NemuriTheme.colors.card,
										shape = NemuriTheme.shape(12.dp),
										border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.45f)),
										modifier = Modifier
											.width(108.dp)
											.clip(NemuriTheme.shape(12.dp))
											.clickable {
												MangaTransferCache.put(hit.manga)
												onOpenDetails(hit.manga)
											},
									) {
										Column(
											modifier = Modifier.padding(6.dp),
											verticalArrangement = Arrangement.spacedBy(4.dp),
										) {
											Box {
												MangaCoverImage(
													manga = hit.manga,
													coverUrl = hit.manga.coverUrl,
													modifier = Modifier
														.fillMaxWidth()
														.aspectRatio(0.70f)
														.clip(NemuriTheme.shape(8.dp)),
												)
												Surface(
													color = NemuriTheme.colors.dock.copy(alpha = 0.90f),
													shape = NemuriTheme.pillShape(),
													modifier = Modifier
														.align(Alignment.TopEnd)
														.padding(4.dp),
												) {
													Text(
														text = "${hit.matchPercent}%",
														style = MaterialTheme.typography.labelSmall,
														fontWeight = FontWeight.Bold,
														color = NemuriTheme.colors.cyan,
														modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
													)
												}
											}
											Text(
												text = hit.manga.title,
												style = MaterialTheme.typography.labelSmall,
												color = NemuriTheme.colors.textPrimary,
												maxLines = 2,
												overflow = TextOverflow.Ellipsis,
											)
										}
									}
								}
							}
						}
					}
				}

				items(
					items = uiState.sections,
					key = { it.sourceName },
					contentType = { "search_section" },
				) { section ->
					Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 16.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							Surface(
								color = NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shape(8.dp),
								modifier = Modifier
									.size(28.dp)
									.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(8.dp)),
							) {
								SubcomposeAsyncImage(
									model = section.source.faviconUri(),
									contentDescription = section.sourceTitle,
									contentScale = ContentScale.Crop,
									modifier = Modifier
										.fillMaxSize()
										.clip(NemuriTheme.shape(8.dp)),
								)
							}
							Text(
								text = section.sourceTitle,
								style = MaterialTheme.typography.titleSmall,
								color = NemuriTheme.colors.textPrimary,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f, fill = false),
							)
							if (section.isNovel) {
								Surface(
									color = NemuriTheme.colors.cyan.copy(alpha = 0.16f),
									shape = NemuriTheme.shape(5.dp),
								) {
									NonWrappingBadgeText(
										text = "NOVEL",
										color = NemuriTheme.colors.cyan,
										fontSizeSp = 8.5f,
										modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
									)
								}
							}
							if (section.matchedAlias != null) {
								Surface(
									color = NemuriTheme.colors.tealContainer,
									shape = NemuriTheme.shape(5.dp),
								) {
									Text(
										text = "via ${section.matchedAlias}",
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.cyan,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
										modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
									)
								}
							}
							Surface(
								color = NemuriTheme.colors.surfaceElevated,
								shape = NemuriTheme.shape(6.dp),
							) {
								Text(
									text = section.items.size.toString(),
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.textMuted,
									modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
								)
							}
							Spacer(modifier = Modifier.weight(1f))
							Row(
								modifier = Modifier
									.clip(NemuriTheme.shape(8.dp))
									.clickable { onOpenSourceBrowse(section.sourceName, uiState.activeQuery) }
									.padding(horizontal = 6.dp, vertical = 4.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Text(
									text = "See all",
									style = MaterialTheme.typography.labelMedium,
									color = NemuriTheme.colors.cyan,
								)
								Icon(
									imageVector = Icons.AutoMirrored.Filled.ArrowForward,
									contentDescription = null,
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(14.dp),
								)
							}
						}

						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							items(
								items = section.items,
								key = { "${section.sourceName}:${it.id}" },
								contentType = { "search_card" },
							) { manga ->
								val isSelected = selectedManga.containsKey(manga.id)
								MangaCompactGridCard(
									manga = manga,
									isSelected = isSelected,
									inLibraryBadge = manga.id in uiState.favouriteIds,
									onClick = {
										if (selectedManga.isNotEmpty()) {
											NemuriHaptics.click(context)
											if (isSelected) selectedManga.remove(manga.id) else selectedManga[manga.id] = manga
										} else {
											MangaTransferCache.put(manga)
											onOpenDetails(manga)
										}
									},
									onLongClick = {
										NemuriHaptics.heavyClick(context)
										if (isSelected) selectedManga.remove(manga.id) else selectedManga[manga.id] = manga
									},
									modifier = Modifier.width(116.dp),
								)
							}
						}
					}
				}

				if (uiState.sourceErrors.isNotEmpty()) {
					item(contentType = "source_errors") {
						Surface(
							color = NemuriTheme.colors.card,
							shape = NemuriTheme.shape(14.dp),
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 16.dp)
								.border(1.dp, NemuriTheme.colors.border, NemuriTheme.shape(14.dp)),
						) {
							Column(modifier = Modifier.fillMaxWidth()) {
								val retryableErrorCount = remember(uiState.sourceErrors) {
									uiState.sourceErrors.count {
										it.cloudFlareException == null && it.interactiveException == null
									}
								}
								Row(
									modifier = Modifier
										.fillMaxWidth()
										.clickable { showErrors = !showErrors }
										.padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(8.dp),
								) {
									Text(
										text = "${uiState.sourceErrors.size} source(s) reported errors or challenges",
										style = MaterialTheme.typography.titleSmall,
										color = NemuriTheme.colors.amber,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
										modifier = Modifier.weight(1f),
									)
									if (retryableErrorCount > 0) {
										TextButton(
											onClick = viewModel::retryAllFailedSources,
											contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
										) {
											Text(
												text = "Retry ($retryableErrorCount)",
												style = MaterialTheme.typography.labelMedium,
												color = NemuriTheme.colors.cyan,
											)
										}
									}
									Icon(
										imageVector = if (showErrors) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
										contentDescription = null,
										tint = NemuriTheme.colors.textMuted,
									)
								}
								if (showErrors) {
									HorizontalDivider(color = NemuriTheme.colors.border)
									uiState.sourceErrors.forEach { err ->
										Row(
											modifier = Modifier
												.fillMaxWidth()
												.padding(horizontal = 14.dp, vertical = 10.dp),
											verticalAlignment = Alignment.CenterVertically,
											horizontalArrangement = Arrangement.spacedBy(10.dp),
										) {
											Column(modifier = Modifier.weight(1f)) {
												Text(
													text = err.sourceTitle,
													style = MaterialTheme.typography.titleSmall,
													color = NemuriTheme.colors.textPrimary,
												)
												Text(
													text = err.message,
													style = MaterialTheme.typography.labelSmall,
													color = NemuriTheme.colors.textMuted,
													maxLines = 2,
													overflow = TextOverflow.Ellipsis,
												)
											}
											val cf = err.cloudFlareException
											val interactive = err.interactiveException
											OutlinedButton(
												onClick = {
													when {
														cf != null -> {
															retryTargetSource = err.source
															cfLauncher.launch(cf)
														}
														interactive != null -> {
															retryTargetSource = err.source
															browserLauncher.launch(interactive)
														}
														else -> viewModel.retrySource(err.source)
													}
												},
												shape = NemuriTheme.shape(10.dp),
												contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
											) {
												Icon(
													imageVector = if (cf != null || interactive != null) {
														Icons.Default.Security
													} else {
														Icons.Default.Refresh
													},
													contentDescription = null,
													tint = NemuriTheme.colors.cyan,
													modifier = Modifier.size(15.dp),
												)
												Spacer(modifier = Modifier.width(4.dp))
												Text(
													text = if (cf != null || interactive != null) "Verify" else "Retry",
													color = NemuriTheme.colors.cyan,
													style = MaterialTheme.typography.labelMedium,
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
		}
	}

	if (showBatchCategoryPicker && selectedManga.isNotEmpty()) {
		BatchCategoryPickerDialog(
			selectedCount = selectedManga.size,
			categories = uiState.categories,
			defaultCategoryId = uiState.defaultCategoryId,
			onConfirm = { chosenIds ->
				viewModel.batchAddToLibrary(selectedManga.values.toList(), chosenIds)
				selectedManga.clear()
				showBatchCategoryPicker = false
			},
			onDismiss = { showBatchCategoryPicker = false },
		)
	}
}

@Composable
private fun SearchChip(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	Surface(
		color = if (selected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
		shape = NemuriTheme.pillShape(),
		modifier = Modifier
			.border(
				1.dp,
				if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
				NemuriTheme.pillShape(),
			)
			.clip(NemuriTheme.pillShape())
			.clickable(onClick = onClick),
	) {
		Text(
			text = label,
			style = MaterialTheme.typography.labelMedium,
			color = if (selected) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
			modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
		)
	}
}
