package org.nemuri.app.ui.feed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.filter
import org.koitharu.kotatsu.core.prefs.MangaCardStyle
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.LayoutStudioPrefs
import org.nemuri.app.ui.components.MangaComfortableGridCard
import org.nemuri.app.ui.components.MangaCompactGridCard
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriListNavigationOverlay
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.NemuriSuggestionsOptInCard
import org.nemuri.app.ui.components.NonWrappingBadgeText
import org.nemuri.app.ui.components.SnappingSwipeRow
import org.nemuri.app.ui.components.cornerSafeBadgeInset
import org.nemuri.app.ui.components.cornerSafeBottomPadding
import org.nemuri.app.ui.components.cornerSafeHorizontalPadding
import org.nemuri.app.ui.components.pinchToStepColumns
import org.nemuri.app.ui.components.rememberNemuriScrollAdapter
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriSharedCover
import org.nemuri.app.ui.theme.yorhaTacticalBrackets

@Composable
internal fun FeedUpdatesListView(
	uiState: FeedUiState,
	swipeEnabled: Boolean,
	bottomPadding: Dp,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenChapter: (Manga, Long) -> Unit,
	onCheckNow: () -> Unit,
	onMarkAllRead: () -> Unit,
	onClearReadEntries: () -> Unit,
	onOpenClearAllDialog: () -> Unit,
	onDownload: (FeedEntryItem) -> Unit,
	onMarkOrDismiss: (FeedEntryItem) -> Unit,
	onResetFilters: () -> Unit = {},
	listState: LazyListState = rememberLazyListState(),
) {
	val scrollAdapter = rememberNemuriScrollAdapter(listState)
	val updatesDateLabels = remember(uiState.groups) {
		buildList {
			uiState.groups.forEach { (dateLabel, entries) ->
				val shortDate = dateLabel.substringBefore(',')
				add(shortDate)
				repeat(entries.size) { add(shortDate) }
			}
		}
	}

	Box(modifier = Modifier.fillMaxSize()) {
		if (uiState.totalCount == 0) {
			val msg = when {
				uiState.query.isNotBlank() -> "No updates match \"${uiState.query}\"."
				uiState.secondaryFilter == FeedSecondaryFilter.UNREAD -> "You're caught up on all unread chapter drops."
				uiState.secondaryFilter != FeedSecondaryFilter.ALL -> "No feed entries match the ${uiState.secondaryFilter.label} filter."
				else -> "New chapters detected for tracked library titles appear here."
			}
			val isFeedFiltered = uiState.query.isNotBlank() || uiState.secondaryFilter != FeedSecondaryFilter.ALL
			Box(
				modifier = Modifier
					.fillMaxSize()
					.verticalScroll(rememberScrollState())
					.padding(bottom = bottomPadding),
				contentAlignment = Alignment.Center,
			) {
				NemuriEmptyState(
					icon = Icons.Default.DynamicFeed,
					title = "No updates found",
					subtitle = msg,
					actionLabel = when {
						isFeedFiltered -> "Reset Filter"
						!uiState.isTrackerRunning -> "Check Now"
						else -> null
					},
					onAction = when {
						isFeedFiltered -> onResetFilters
						!uiState.isTrackerRunning -> onCheckNow
						else -> null
					},
				)
			}
		} else {
			LazyColumn(
				state = listState,
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				uiState.groups.forEach { (dateLabel, entries) ->
					item(key = "feed_header_$dateLabel") {
						Text(
							text = "$dateLabel (${entries.size})",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = NemuriTheme.colors.cyan,
							modifier = Modifier
								.padding(top = 6.dp, bottom = 2.dp)
								.yorhaTacticalBrackets()
								.padding(horizontal = 4.dp, vertical = 2.dp),
						)
					}

					items(entries, key = { it.logId }, contentType = { "feed_entry_row" }) { entry ->
						val shareKey = "feed-upd-${entry.logId}"
						Box(modifier = Modifier.animateItem()) {
							if (swipeEnabled) {
								SnappingSwipeRow(
									rightLabel = if (entry.logItem.isNew) "Mark Read" else "Dismiss",
									rightIcon = Icons.Default.MarkEmailRead,
									onSwipeRight = { onMarkOrDismiss(entry) },
									leftLabel = "Download",
									onSwipeLeft = { onDownload(entry) },
								) {
									FeedEntryCard(
										entry = entry,
										sharedCoverKey = shareKey,
										onOpenDetails = {
											MangaTransferCache.put(entry.logItem.manga)
											onOpenDetails(entry.logItem.manga, shareKey)
										},
										onOpenLatestChapter = {
											val chId = entry.firstChapterId
											MangaTransferCache.put(entry.logItem.manga)
											if (chId != null) onOpenChapter(entry.logItem.manga, chId)
											else onOpenDetails(entry.logItem.manga, shareKey)
										},
										onDownload = { onDownload(entry) },
										onMarkRead = { onMarkOrDismiss(entry) },
									)
								}
							} else {
								FeedEntryCard(
									entry = entry,
									sharedCoverKey = shareKey,
									onOpenDetails = {
										MangaTransferCache.put(entry.logItem.manga)
										onOpenDetails(entry.logItem.manga, shareKey)
									},
									onOpenLatestChapter = {
										val chId = entry.firstChapterId
										MangaTransferCache.put(entry.logItem.manga)
										if (chId != null) onOpenChapter(entry.logItem.manga, chId)
										else onOpenDetails(entry.logItem.manga, shareKey)
									},
									onDownload = { onDownload(entry) },
									onMarkRead = { onMarkOrDismiss(entry) },
								)
							}
						}
					}
				}
			}
		}

		NemuriListNavigationOverlay(
			adapter = scrollAdapter,
			hasBottomDock = true,
			labelForIndex = { idx -> updatesDateLabels.getOrNull(idx) },
			bottomCenterAccessory = {
				FeedThumbActionPill(
					isTrackerRunning = uiState.isTrackerRunning,
					unreadCount = uiState.unreadCount,
					readFeedCount = uiState.readFeedCount,
					showClearWhenAllUnread = uiState.totalCount > 0,
					onCheckNow = onCheckNow,
					onMarkAllRead = onMarkAllRead,
					onClearRead = onClearReadEntries,
					onOpenClearAllDialog = onOpenClearAllDialog,
				)
			},
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedGalleryStreamView(
	uiState: FeedUiState,
	layoutPrefs: LayoutStudioPrefs,
	gridColumns: Int,
	bottomPadding: Dp,
	onStepColumns: (Int) -> Unit,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenChapter: (Manga, Long) -> Unit,
	onCheckNow: () -> Unit,
	onResetFilters: () -> Unit = {},
	gridState: LazyGridState = rememberLazyGridState(),
) {
	if (uiState.galleryEntries.isEmpty()) {
		val isGalleryFiltered = uiState.query.isNotBlank() || uiState.secondaryFilter != FeedSecondaryFilter.ALL
		val emptyMessage = when {
			uiState.query.isNotBlank() -> "No updates match \"${uiState.query}\"."
			uiState.secondaryFilter != FeedSecondaryFilter.ALL -> "No feed entries match the ${uiState.secondaryFilter.label} filter."
			else -> "Visual cover cards for new chapter releases appear here automatically."
		}
		Box(
			modifier = Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState()),
			contentAlignment = Alignment.Center,
		) {
			NemuriEmptyState(
				icon = Icons.Default.DynamicFeed,
				title = "No chapter drops in Gallery",
				subtitle = emptyMessage,
				actionLabel = when {
					isGalleryFiltered -> "Reset Filter"
					!uiState.isTrackerRunning -> "Check Now"
					else -> null
				},
				onAction = when {
					isGalleryFiltered -> onResetFilters
					!uiState.isTrackerRunning -> onCheckNow
					else -> null
				},
			)
		}
		return
	}

	val safeCorner = if (NemuriTheme.isSharpTacticalGeometry) 0 else layoutPrefs.cardCornerRadiusDp.coerceIn(0, 24)
	val aspectRatio = layoutPrefs.coverAspectRatio.ratio
	val outerPad = layoutPrefs.gutterDensity.outerPaddingDp.dp
	val gridGap = layoutPrefs.gutterDensity.spacingDp.dp
	val cardShape = NemuriTheme.shape(safeCorner.dp)
	val badgeInset = cornerSafeBadgeInset(safeCorner)
	val hInset = cornerSafeHorizontalPadding(safeCorner)
	val bInset = cornerSafeBottomPadding(safeCorner)
	val gridAdapter = rememberNemuriScrollAdapter(gridState)

	Box(modifier = Modifier.fillMaxSize()) {
		LazyVerticalGrid(
			state = gridState,
			columns = GridCells.Fixed(gridColumns),
			modifier = Modifier
				.fillMaxSize()
				.pinchToStepColumns(
					currentColumns = gridColumns,
					minColumns = 2,
					maxColumns = 6,
					onStepColumns = onStepColumns,
				),
			contentPadding = PaddingValues(start = outerPad, end = outerPad, top = 8.dp, bottom = bottomPadding),
			horizontalArrangement = Arrangement.spacedBy(gridGap),
			verticalArrangement = Arrangement.spacedBy(gridGap),
		) {
			items(uiState.galleryEntries, key = { "gal:${it.logId}" }, contentType = { "gallery_card" }) { entry ->
				val manga = entry.logItem.manga
				val isNew = entry.logItem.isNew
				val shareKey = "feed-gal-${entry.logId}"

				Box(
					modifier = Modifier
						.fillMaxWidth()
						.aspectRatio(aspectRatio)
						.clip(cardShape)
						.border(
							1.dp,
							if (isNew) NemuriTheme.colors.cyan.copy(alpha = 0.55f) else NemuriTheme.colors.border,
							cardShape,
						)
						.combinedClickable(
							onClick = {
								val chId = entry.firstChapterId
								MangaTransferCache.put(manga)
								if (chId != null) onOpenChapter(manga, chId)
								else onOpenDetails(manga, shareKey)
							},
							onLongClick = {
								MangaTransferCache.put(manga)
								onOpenDetails(manga, shareKey)
							},
						),
				) {
					MangaCoverImage(
						manga = manga,
						coverUrl = manga.coverUrl,
						modifier = Modifier
							.fillMaxSize()
							.nemuriSharedCover(shareKey, safeCorner.dp),
					)

					// Top-left unread dot + +N new chapters badge
					Row(
						modifier = Modifier
							.align(Alignment.TopStart)
							.padding(badgeInset),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp),
					) {
						val dotShape = NemuriTheme.shapes.pillOrSquare
						if (isNew) {
							Box(
								modifier = Modifier
									.size(8.dp)
									.background(NemuriTheme.colors.cyan, dotShape)
									.border(1.dp, NemuriTheme.colors.dock, dotShape),
							)
						}
						if (entry.newChaptersCount > 0) {
							Surface(
								color = if (isNew) NemuriTheme.colors.cyan else NemuriTheme.colors.dock.copy(alpha = 0.88f),
								shape = NemuriTheme.shape(6.dp),
							) {
								NonWrappingBadgeText(
									text = "+${entry.newChaptersCount}",
									color = if (isNew) NemuriTheme.colors.onCyan else NemuriTheme.colors.textPrimary,
									fontSizeSp = 9.5f,
									modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
								)
							}
						}
					}

					// Bottom chapter + title scrim
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.align(Alignment.BottomCenter)
							.background(
								Brush.verticalGradient(
									colors = listOf(
										Color.Transparent,
										Color.Black.copy(alpha = 0.76f),
										Color.Black.copy(alpha = 0.94f),
									),
								),
							)
							.padding(
								start = hInset,
								end = hInset,
								top = 20.dp,
								bottom = bInset,
							),
						verticalArrangement = Arrangement.spacedBy(1.dp),
					) {
						Text(
							text = entry.shortChapterLabel,
							style = MaterialTheme.typography.labelSmall,
							fontSize = 10.sp,
							fontWeight = FontWeight.Bold,
							color = NemuriTheme.colors.cyan,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = manga.title,
							style = MaterialTheme.typography.labelMedium,
							fontSize = 11.5.sp,
							fontWeight = FontWeight.SemiBold,
							color = Color.White,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}
			}
		}

		NemuriListNavigationOverlay(
			adapter = gridAdapter,
			hasBottomDock = true,
			labelForIndex = { idx -> uiState.galleryEntries.getOrNull(idx)?.dateGroup?.substringBefore(',') },
		)
	}
}

@Composable
internal fun FeedForYouView(
	uiState: FeedUiState,
	layoutPrefs: LayoutStudioPrefs,
	gridColumns: Int,
	bottomPadding: Dp,
	onStepColumns: (Int) -> Unit,
	onSelectGenre: (String?) -> Unit,
	onSelectVibe: (DiscoveryVibe?) -> Unit,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenExplore: () -> Unit,
	onRefresh: () -> Unit,
	onEnableSuggestions: () -> Unit,
	onDismissSuggestions: () -> Unit,
	listState: LazyListState = rememberLazyListState(),
) {
	if (uiState.enabledSources.isEmpty()) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState())
				.padding(bottom = bottomPadding),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			if (uiState.showSuggestionsOptIn) {
				NemuriSuggestionsOptInCard(
					onEnable = onEnableSuggestions,
					onDismiss = onDismissSuggestions,
					modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
				)
			}
			NemuriEmptyState(
				icon = Icons.Default.Explore,
				title = "Enable a source to unlock For You",
				subtitle = "Install or enable at least one manga or novel source in Explore to generate personalized recommendations.",
				actionLabel = "Open Explore",
				onAction = onOpenExplore,
			)
		}
		return
	}

	if (uiState.isDiscoveryLoading && uiState.discoverySections.isEmpty() && uiState.discoveryGridItems.isEmpty() && !uiState.showSuggestionsOptIn) {
		NemuriLoadingState(message = "Curating personalized picks across your sources…")
		return
	}

	val hasContent = uiState.discoverySections.isNotEmpty() || uiState.discoveryGridItems.isNotEmpty()
	val cornerRadiusDp = layoutPrefs.cardCornerRadiusDp
	val aspectRatio = layoutPrefs.coverAspectRatio.ratio
	val outerPad = layoutPrefs.gutterDensity.outerPaddingDp.dp
	val gridGap = layoutPrefs.gutterDensity.spacingDp.dp
	val useComfortableGridCard = layoutPrefs.cardStyle == MangaCardStyle.COMFORTABLE

	val gridRows = remember(uiState.discoveryGridItems, gridColumns) {
		uiState.discoveryGridItems.chunked(gridColumns.coerceIn(2, 6))
	}

	val scrollAdapter = rememberNemuriScrollAdapter(listState)
	val forYouCalloutLabels = remember(uiState.showSuggestionsOptIn, uiState.discoveryGenres, uiState.discoverySections, gridRows) {
		buildList {
			if (uiState.showSuggestionsOptIn) {
				add("Suggestions")
			}
			if (uiState.discoveryGenres.isNotEmpty()) {
				add("Taste")
			}
			uiState.discoverySections.forEach { sec ->
				val short = sec.title.take(16)
				add(short)
				add(short)
			}
			if (gridRows.isNotEmpty()) {
				add("Discover")
				repeat(gridRows.size) { rowIdx ->
					val firstTitle = gridRows[rowIdx].firstOrNull()?.manga?.title?.trim().orEmpty()
					val initial = firstTitle.firstOrNull { !it.isWhitespace() }?.uppercaseChar()
					add(if (initial != null && initial.isLetter()) "Discover • $initial" else "Discover")
				}
			}
		}
	}

	Box(modifier = Modifier.fillMaxSize()) {
		LazyColumn(
			state = listState,
			modifier = Modifier
				.fillMaxSize()
				.pinchToStepColumns(
					currentColumns = gridColumns,
					minColumns = 2,
					maxColumns = 6,
					onStepColumns = onStepColumns,
				),
			contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
		) {
			if (uiState.showSuggestionsOptIn) {
				item(key = "fy_suggestions_optin") {
					NemuriSuggestionsOptInCard(
						onEnable = onEnableSuggestions,
						onDismiss = onDismissSuggestions,
						modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
					)
				}
			}
			// Interactive RESONANCE VIBE Mood Chips (semantic tone/trope reranking)
			item(key = "fy_vibe_chips", contentType = "vibe_chips") {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.horizontalScroll(rememberScrollState())
						.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
					horizontalArrangement = Arrangement.spacedBy(6.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(
						text = "VIBE:",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.textMuted,
					)
					if (uiState.isScoringVibe) {
						CircularProgressIndicator(
							color = NemuriTheme.colors.cyan,
							strokeWidth = 1.8.dp,
							modifier = Modifier.size(12.dp),
						)
					}
					TasteGenreFilterChip(
						label = "Any",
						selected = uiState.selectedVibe == null,
						onClick = { onSelectVibe(null) },
					)
					DiscoveryVibe.entries.forEach { vibe ->
						TasteGenreFilterChip(
							label = vibe.label,
							selected = uiState.selectedVibe == vibe,
							onClick = { onSelectVibe(vibe) },
						)
					}
				}
			}
			// Interactive TASTE PROFILE Genre Filter Row
			if (uiState.discoveryGenres.isNotEmpty()) {
				item(key = "fy_profile_banner") {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState())
							.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							text = "TASTE PROFILE:",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.Bold,
							color = NemuriTheme.colors.textMuted,
						)

						val isAllSelected = uiState.selectedGenre == null
						TasteGenreFilterChip(
							label = "All",
							selected = isAllSelected,
							onClick = { onSelectGenre(null) },
						)

						uiState.discoveryGenres.forEach { genre ->
							val selected = uiState.selectedGenre.equals(genre, ignoreCase = true)
							TasteGenreFilterChip(
								label = genre,
								selected = selected,
								onClick = { onSelectGenre(genre) },
							)
						}

						val refreshShape = NemuriTheme.shapes.pillOrSquare
						Surface(
							color = NemuriTheme.colors.surfaceElevated,
							shape = refreshShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
							modifier = Modifier
								.clip(refreshShape)
								.clickable(enabled = !uiState.isDiscoveryLoading, onClick = onRefresh),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Icon(
									imageVector = Icons.Default.Refresh,
									contentDescription = "Refresh recommendations",
									tint = NemuriTheme.colors.cyan,
									modifier = Modifier.size(13.dp),
								)
								Text(
									text = "Refresh",
									style = MaterialTheme.typography.labelSmall,
									color = NemuriTheme.colors.cyan,
									maxLines = 1,
									softWrap = false,
								)
							}
						}
					}
				}
			}

			if (!hasContent) {
				item(key = "fy_empty_filtered") {
					NemuriEmptyState(
						icon = Icons.Default.AutoAwesome,
						title = if (uiState.selectedGenre != null) {
							"No picks for \"${uiState.selectedGenre}\""
						} else if (uiState.query.isNotBlank()) {
							"No matching recommendations"
						} else {
							"Couldn't reach recommendation sources"
						},
						subtitle = if (uiState.selectedGenre != null) {
							"Tap All in your Taste Profile to view all curated picks."
						} else if (uiState.query.isNotBlank()) {
							"Try clearing your search or filter chip."
						} else {
							"Pull down or tap Refresh to query your enabled catalogs."
						},
						actionLabel = if (uiState.selectedGenre != null) "Show All Genres" else "Refresh Picks",
						onAction = if (uiState.selectedGenre != null) ({ onSelectGenre(null) }) else onRefresh,
					)
				}
			} else {
				// Personalized Carousels ("Top Picks For Your Taste", "Because You Read <Series>", etc.)
				uiState.discoverySections.forEach { section ->
					item(key = "fy_sec_hdr_${section.id}") {
						Box(modifier = Modifier.padding(bottom = 8.dp)) {
							HubSectionHeader(
								title = section.title.uppercase(),
								subtitle = section.subtitle,
							)
						}
					}
					item(key = "fy_sec_row_${section.id}") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
							modifier = Modifier.padding(bottom = 18.dp),
						) {
							items(section.items, key = { "${section.id}:${it.manga.id}" }) { rec ->
								val shareKey = "fy-${section.id}-${rec.manga.id}"
								HubDiscoveryPosterCard(
									manga = rec.manga,
									subtitle = "${rec.sourceTitle} • ${rec.reasonLabel}",
									inLibrary = rec.inLibrary,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
									sharedCoverKey = shareKey,
									onClick = {
										MangaTransferCache.put(rec.manga)
										onOpenDetails(rec.manga, shareKey)
									},
								)
							}
						}
					}
				}

				// Full Multi-Column Vertical Discovery Grid (24-48 deduplicated picks, zero empty space)
				if (gridRows.isNotEmpty()) {
					item(key = "fy_discover_grid_hdr") {
						Box(modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)) {
							HubSectionHeader(
								title = if (uiState.selectedGenre != null) {
									"DISCOVER IN ${uiState.selectedGenre.uppercase()}"
								} else {
									"DISCOVER MORE FOR YOU"
								},
								subtitle = "${uiState.discoveryGridItems.size} fresh picks across sources • $gridColumns cols (pinch to resize)",
							)
						}
					}

					itemsIndexed(
						items = gridRows,
						key = { rowIdx, row -> "fy_grid_row_${rowIdx}_${row.first().manga.id}" },
					) { _, row ->
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(start = outerPad, end = outerPad, bottom = gridGap),
							horizontalArrangement = Arrangement.spacedBy(gridGap),
						) {
							row.forEach { rec ->
								val shareKey = "fy-grid-${rec.manga.id}"
								Box(modifier = Modifier.weight(1f)) {
									if (useComfortableGridCard) {
										MangaComfortableGridCard(
											manga = rec.manga,
											inLibraryBadge = rec.inLibrary,
											sourceBadge = rec.sourceTitle.take(6).uppercase(),
											aspectRatio = aspectRatio,
											cornerRadiusDp = cornerRadiusDp,
											showSourceBadge = true,
											sharedCoverKey = shareKey,
											onClick = {
												MangaTransferCache.put(rec.manga)
												onOpenDetails(rec.manga, shareKey)
											},
										)
									} else {
										MangaCompactGridCard(
											manga = rec.manga,
											inLibraryBadge = rec.inLibrary,
											sourceBadge = rec.sourceTitle.take(6).uppercase(),
											aspectRatio = aspectRatio,
											cornerRadiusDp = cornerRadiusDp,
											showSourceBadge = true,
											sharedCoverKey = shareKey,
											onClick = {
												MangaTransferCache.put(rec.manga)
												onOpenDetails(rec.manga, shareKey)
											},
										)
									}
								}
							}
							repeat((gridColumns - row.size).coerceAtLeast(0)) {
								Spacer(modifier = Modifier.weight(1f))
							}
						}
					}
				}
			}
		}

		NemuriListNavigationOverlay(
			adapter = scrollAdapter,
			hasBottomDock = true,
			labelForIndex = { idx -> forYouCalloutLabels.getOrNull(idx) },
		)
	}
}
