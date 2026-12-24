package org.nemuri.app.ui.feed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.core.model.MangaHistory
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.NemuriEmptyState
import org.nemuri.app.ui.components.NemuriListNavigationOverlay
import org.nemuri.app.ui.components.NemuriSuggestionsOptInCard
import org.nemuri.app.ui.components.rememberNemuriScrollAdapter
import org.nemuri.app.ui.theme.NemuriTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedHubView(
	uiState: FeedUiState,
	cornerRadiusDp: Int,
	aspectRatio: Float,
	bottomPadding: Dp,
	onOpenDetails: (Manga, String?) -> Unit,
	onOpenChapter: (Manga, Long) -> Unit,
	onResumeReading: (Manga, MangaHistory) -> Unit,
	onOpenSourceBrowse: (String) -> Unit,
	onOpenExplore: () -> Unit,
	onPickHomeSource: () -> Unit,
	onRefreshHomeSource: () -> Unit,
	onSolveChallenge: () -> Unit,
	onSeeAllUpdates: () -> Unit,
	onSeeAllForYou: () -> Unit,
	onOpenUnreadUpdates: () -> Unit,
	onOpenLocalFiles: () -> Unit,
	onOpenBrokenSources: () -> Unit,
	onPickNext: () -> Unit,
	onOpenPickNextModes: () -> Unit,
	onCustomizeHub: () -> Unit,
	onCheckUpdatesNow: () -> Unit,
	onEnableSuggestions: () -> Unit,
	onDismissSuggestions: () -> Unit,
	listState: LazyListState = rememberLazyListState(),
) {
	val context = LocalContext.current
	val showContinue = HubSection.CONTINUE_READING.key !in uiState.hiddenHubSections
	val showUpdates = HubSection.UPDATES.key !in uiState.hiddenHubSections
	val showRecent = HubSection.RECENTLY_ADDED.key !in uiState.hiddenHubSections
	val showHome = HubSection.HOME_SOURCE.key !in uiState.hiddenHubSections
	val showSuggested = HubSection.SUGGESTED_FOR_YOU.key !in uiState.hiddenHubSections
	val allSectionsHidden = !showContinue && !showUpdates && !showRecent && !showHome && !showSuggested
	val hasSourceIssue = !uiState.homeSourceError.isNullOrBlank() ||
		uiState.homeSourceCloudFlare != null ||
		uiState.homeSourceInteractive != null

	val hasAnyContent = !allSectionsHidden && (
		uiState.showSuggestionsOptIn ||
			(showContinue && uiState.continueReading.isNotEmpty()) ||
			(showUpdates && uiState.hubUpdates.isNotEmpty()) ||
			(showHome && uiState.homeSource != null) ||
			(showSuggested && uiState.discoveryPreview.isNotEmpty()) ||
			(showRecent && uiState.recentlyAdded.isNotEmpty())
		)

	val scrollAdapter = rememberNemuriScrollAdapter(listState)

	Box(modifier = Modifier.fillMaxSize()) {
		if (allSectionsHidden) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(bottom = bottomPadding),
				contentAlignment = Alignment.Center,
			) {
				NemuriEmptyState(
					icon = Icons.Default.Dashboard,
					title = "All Hub sections are hidden",
					subtitle = "Re-enable any dashboard section inside Feed display settings.",
					actionLabel = "Customize Hub",
					onAction = onCustomizeHub,
				)
			}
		} else if (!hasAnyContent) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.verticalScroll(rememberScrollState())
					.padding(bottom = bottomPadding),
				contentAlignment = Alignment.Center,
			) {
				NemuriEmptyState(
					icon = Icons.Default.DynamicFeed,
					title = if (uiState.query.isNotBlank()) "No hub matches" else "Your Reading Hub is ready",
					subtitle = if (uiState.query.isNotBlank()) {
						"No history, updates, or source titles match \"${uiState.query}\"."
					} else {
						"Add sources in Explore or save manga to your library to populate Continue Reading, Suggested For You, and Live Source Carousels."
					},
					actionLabel = if (uiState.enabledSources.isEmpty()) "Browse Sources" else "Check Updates Now",
					onAction = if (uiState.enabledSources.isEmpty()) onOpenExplore else onCheckUpdatesNow,
				)
			}
		} else {
			LazyColumn(
				state = listState,
				modifier = Modifier.fillMaxSize(),
				contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding),
				verticalArrangement = Arrangement.spacedBy(18.dp),
			) {
				// 0. Quick-Glance Action Strip (actionable 1-tap pills; source health auto-hides when healthy)
				item(key = "hub_quick_glance_strip", contentType = "quick_glance_strip") {
					val pillShape = NemuriTheme.pillShape()
					LazyRow(
						contentPadding = PaddingValues(horizontal = 16.dp),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						item(key = "qg_updates") {
							val hasNew = uiState.unreadCount > 0
							Surface(
								color = if (hasNew) NemuriTheme.colors.tealContainer else NemuriTheme.colors.surfaceElevated,
								shape = pillShape,
								border = BorderStroke(
									1.dp,
									if (hasNew) NemuriTheme.colors.cyan.copy(alpha = 0.55f) else NemuriTheme.colors.border.copy(alpha = 0.5f),
								),
								modifier = Modifier
									.height(34.dp)
									.clip(pillShape)
									.clickable {
										NemuriHaptics.tick(context)
										if (hasNew) onOpenUnreadUpdates() else onCheckUpdatesNow()
									},
							) {
								Row(
									modifier = Modifier.padding(horizontal = 11.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(5.dp),
								) {
									Icon(
										imageVector = if (hasNew) Icons.Default.Bolt else Icons.Default.Refresh,
										contentDescription = null,
										tint = if (hasNew) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = if (hasNew) "${uiState.unreadCount} New" else "Check Updates",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = if (hasNew) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
										maxLines = 1,
										softWrap = false,
									)
								}
							}
						}
						if (uiState.offlineCount > 0) {
							item(key = "qg_offline") {
								Surface(
									color = NemuriTheme.colors.surfaceElevated,
									shape = pillShape,
									border = BorderStroke(1.dp, NemuriTheme.colors.healthy.copy(alpha = 0.45f)),
									modifier = Modifier
										.height(34.dp)
										.clip(pillShape)
										.clickable {
											NemuriHaptics.tick(context)
											onOpenLocalFiles()
										},
								) {
									Row(
										modifier = Modifier.padding(horizontal = 11.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(5.dp),
									) {
										Icon(
											imageVector = Icons.Default.CloudDone,
											contentDescription = null,
											tint = NemuriTheme.colors.healthy,
											modifier = Modifier.size(14.dp),
										)
										Text(
											text = "Offline (${uiState.offlineCount})",
											style = MaterialTheme.typography.labelSmall,
											fontWeight = FontWeight.SemiBold,
											color = NemuriTheme.colors.healthy,
											maxLines = 1,
											softWrap = false,
										)
									}
								}
							}
						}
						item(key = "qg_pick_next") {
							Surface(
								color = NemuriTheme.colors.surfaceElevated,
								shape = pillShape,
								border = BorderStroke(1.dp, NemuriTheme.colors.border.copy(alpha = 0.55f)),
								modifier = Modifier
									.height(34.dp)
									.clip(pillShape)
									.combinedClickable(
										onClick = {
											NemuriHaptics.tick(context)
											onPickNext()
										},
										onLongClick = {
											NemuriHaptics.heavyClick(context)
											onOpenPickNextModes()
										},
									),
							) {
								Row(
									modifier = Modifier.padding(horizontal = 11.dp),
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(5.dp),
								) {
									Icon(
										imageVector = Icons.Default.Casino,
										contentDescription = "Pick next series (hold for modes)",
										tint = NemuriTheme.colors.textPrimary,
										modifier = Modifier.size(14.dp),
									)
									Text(
										text = "Pick Next",
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										color = NemuriTheme.colors.textPrimary,
										maxLines = 1,
										softWrap = false,
									)
								}
							}
						}
						if (hasSourceIssue) {
							item(key = "qg_source_health") {
								val canSolve = uiState.homeSourceCloudFlare != null ||
									uiState.homeSourceInteractive != null ||
									!uiState.homeSourceBrowserUrl.isNullOrBlank()
								Surface(
									color = NemuriTheme.colors.amber.copy(alpha = 0.14f),
									shape = pillShape,
									border = BorderStroke(1.dp, NemuriTheme.colors.amber.copy(alpha = 0.55f)),
									modifier = Modifier
										.height(34.dp)
										.clip(pillShape)
										.clickable {
											NemuriHaptics.tick(context)
											if (canSolve) onSolveChallenge() else onOpenBrokenSources()
										},
								) {
									Row(
										modifier = Modifier.padding(horizontal = 11.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(5.dp),
									) {
										Icon(
											imageVector = Icons.Default.WarningAmber,
											contentDescription = "Source needs attention",
											tint = NemuriTheme.colors.amber,
											modifier = Modifier.size(14.dp),
										)
										Text(
											text = if (canSolve) "Fix Source" else "Source Alert",
											style = MaterialTheme.typography.labelSmall,
											fontWeight = FontWeight.SemiBold,
											color = NemuriTheme.colors.amber,
											maxLines = 1,
											softWrap = false,
										)
									}
								}
							}
						}
					}
				}

				// 1. Continue Reading Hero Resume Row (Personal)
				if (showContinue && uiState.continueReading.isNotEmpty()) {
					item(key = "hub_continue_header", contentType = "section_header") {
						HubSectionHeader(
							title = "CONTINUE READING",
							subtitle = "Tap card to resume • Tap cover for details",
						)
					}
					item(key = "hub_continue_row", contentType = "continue_row") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(12.dp),
						) {
							items(uiState.continueReading, key = { "cont:${it.manga.id}" }) { item ->
								val shareKey = "feed-cont-${item.manga.id}"
								ContinueReadingCard(
									item = item,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
									sharedCoverKey = shareKey,
									onResume = {
										MangaTransferCache.put(item.manga)
										onResumeReading(item.manga, item.history)
									},
									onOpenDetails = {
										MangaTransferCache.put(item.manga)
										onOpenDetails(item.manga, shareKey)
									},
								)
							}
						}
					}
				}

				// 2. Compact Updates Horizontal Cover Carousel (Personal — inline refresh + "See all →")
				if (showUpdates && uiState.hubUpdates.isNotEmpty()) {
					item(key = "hub_updates_header", contentType = "section_header") {
						HubSectionHeader(
							title = if (uiState.unreadCount > 0) "UPDATES (${uiState.unreadCount} NEW)" else "RECENT UPDATES",
							onRefreshClick = onCheckUpdatesNow,
							isRefreshing = uiState.isTrackerRunning,
							actionLabel = "See all →",
							onAction = onSeeAllUpdates,
						)
					}
					item(key = "hub_updates_row", contentType = "poster_row") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							items(uiState.hubUpdates, key = { "hub_upd:${it.logId}" }) { entry ->
								val shareKey = "feed-hub-${entry.logId}"
								HubUpdatePosterCard(
									entry = entry,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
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
								)
							}
						}
					}
				}

				// 3. Recently Added Library Row (Personal — grouped above discovery)
				if (showRecent && uiState.recentlyAdded.isNotEmpty()) {
					item(key = "hub_recent_header", contentType = "section_header") {
						HubSectionHeader(
							title = "RECENTLY ADDED",
							subtitle = "Latest titles saved to your library",
						)
					}
					item(key = "hub_recent_row", contentType = "poster_row") {
						LazyRow(
							contentPadding = PaddingValues(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							items(uiState.recentlyAdded, key = { "rec:${it.id}" }) { manga ->
								val shareKey = "feed-rec-${manga.id}"
								HubDiscoveryPosterCard(
									manga = manga,
									subtitle = null,
									inLibrary = false,
									persistShelfThumb = true,
									cornerRadiusDp = cornerRadiusDp,
									aspectRatio = aspectRatio,
									sharedCoverKey = shareKey,
									onClick = {
										MangaTransferCache.put(manga)
										onOpenDetails(manga, shareKey)
									},
								)
							}
						}
					}
				}

				// 4. Pinned Home Source (Popular & Latest Updates) Carousels with inline Source Dropdown + Refresh
				if (showHome && uiState.homeSource != null) {
					val home = uiState.homeSource
					val canSwitchHome = uiState.enabledSources.size > 1
					if (uiState.isHomeSourceLoading && uiState.homeCarousels.isEmpty()) {
						item(key = "hub_home_loading_hdr") {
							HubSectionHeader(
								title = "POPULAR ON ${home.title.uppercase()}",
								showTitleDropdownArrow = canSwitchHome,
								onTitleClick = if (canSwitchHome) onPickHomeSource else null,
								onRefreshClick = onRefreshHomeSource,
								isRefreshing = true,
								actionLabel = "Browse →",
								onAction = { onOpenSourceBrowse(home.sourceName) },
							)
						}
						item(key = "hub_home_loading") {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(vertical = 12.dp),
								horizontalArrangement = Arrangement.Center,
								verticalAlignment = Alignment.CenterVertically,
							) {
								CircularProgressIndicator(
									color = NemuriTheme.colors.cyan,
									strokeWidth = 2.dp,
									modifier = Modifier.size(16.dp),
								)
								Spacer(modifier = Modifier.width(8.dp))
								Text(
									text = "Loading ${home.title} feeds…",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
								)
							}
						}
					} else if (!uiState.homeSourceError.isNullOrBlank() && uiState.homeCarousels.isEmpty()) {
						item(key = "hub_home_error_hdr") {
							HubSectionHeader(
								title = "POPULAR ON ${home.title.uppercase()}",
								showTitleDropdownArrow = canSwitchHome,
								onTitleClick = if (canSwitchHome) onPickHomeSource else null,
								onRefreshClick = onRefreshHomeSource,
								isRefreshing = uiState.isHomeSourceLoading,
							)
						}
						item(key = "hub_home_error") {
							val errCardShape = NemuriTheme.shape(14.dp)
							Surface(
								color = NemuriTheme.colors.card,
								shape = errCardShape,
								modifier = Modifier
									.padding(horizontal = 16.dp)
									.fillMaxWidth()
									.border(1.dp, NemuriTheme.colors.border, errCardShape),
							) {
								Column(
									modifier = Modifier.padding(12.dp),
									verticalArrangement = Arrangement.spacedBy(8.dp),
								) {
									Text(
										text = uiState.homeSourceError,
										style = MaterialTheme.typography.bodySmall,
										color = NemuriTheme.colors.textMuted,
									)
									Row(
										horizontalArrangement = Arrangement.spacedBy(8.dp),
										verticalAlignment = Alignment.CenterVertically,
									) {
										val hasChallenge = uiState.homeSourceCloudFlare != null ||
											uiState.homeSourceInteractive != null ||
											!uiState.homeSourceBrowserUrl.isNullOrBlank() ||
											!home.homeUrl.isNullOrBlank()
										val smallActionShape = NemuriTheme.shape(8.dp)
										if (hasChallenge) {
											Surface(
												color = NemuriTheme.colors.tealContainer,
												shape = smallActionShape,
												modifier = Modifier
													.clip(smallActionShape)
													.clickable(onClick = onSolveChallenge),
											) {
												Text(
													text = "Solve in WebView",
													style = MaterialTheme.typography.labelMedium,
													color = NemuriTheme.colors.cyan,
													modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
												)
											}
										}
										Text(
											text = "Retry",
											style = MaterialTheme.typography.labelMedium,
											color = NemuriTheme.colors.cyan,
											modifier = Modifier
												.clip(smallActionShape)
												.clickable(onClick = onRefreshHomeSource)
												.padding(horizontal = 8.dp, vertical = 5.dp),
										)
										if (uiState.enabledSources.size > 1) {
											Text(
												text = "Switch Source",
												style = MaterialTheme.typography.labelMedium,
												color = NemuriTheme.colors.textSecondary,
												modifier = Modifier
													.clip(smallActionShape)
													.clickable(onClick = onPickHomeSource)
													.padding(horizontal = 8.dp, vertical = 5.dp),
											)
										}
									}
								}
							}
						}
					} else {
						uiState.homeCarousels.forEachIndexed { index, carousel ->
							item(key = "hub_carousel_hdr_${carousel.id}") {
								val isPrimaryHomeHeader = index == 0
								HubSectionHeader(
									title = carousel.title.uppercase(),
									showTitleDropdownArrow = isPrimaryHomeHeader && canSwitchHome,
									onTitleClick = if (isPrimaryHomeHeader && canSwitchHome) onPickHomeSource else null,
									onRefreshClick = if (isPrimaryHomeHeader) onRefreshHomeSource else null,
									isRefreshing = isPrimaryHomeHeader && uiState.isHomeSourceLoading,
									actionLabel = "Browse →",
									onAction = { onOpenSourceBrowse(home.sourceName) },
								)
							}
							item(key = "hub_carousel_row_${carousel.id}") {
								LazyRow(
									contentPadding = PaddingValues(horizontal = 16.dp),
									horizontalArrangement = Arrangement.spacedBy(10.dp),
								) {
									items(carousel.items, key = { "${carousel.id}:${it.id}" }) { manga ->
										val inLib = manga.id in uiState.libraryMangaIds || manga.url in uiState.libraryMangaUrls
										val coverKey = "hub-${carousel.id}-${manga.id}"
										HubDiscoveryPosterCard(
											manga = manga,
											subtitle = null,
											inLibrary = inLib,
											cornerRadiusDp = cornerRadiusDp,
											aspectRatio = aspectRatio,
											sharedCoverKey = coverKey,
											onClick = {
												MangaTransferCache.put(manga)
												onOpenDetails(manga, coverKey)
											},
										)
									}
								}
							}
						}
					}
				}

				// 5. Cold Discovery: Suggestions Opt-In Card + "SUGGESTED FOR YOU" Carousel
				if (showSuggested && uiState.showSuggestionsOptIn) {
					item(key = "hub_suggestions_optin", contentType = "hub_suggestions_opt_in") {
						NemuriSuggestionsOptInCard(
							onEnable = onEnableSuggestions,
							onDismiss = onDismissSuggestions,
							modifier = Modifier.padding(horizontal = 16.dp),
						)
					}
				}
				if (showSuggested && (uiState.discoveryPreview.isNotEmpty() || (uiState.isDiscoveryLoading && uiState.enabledSources.isNotEmpty()))) {
					item(key = "hub_foryou_header", contentType = "hub_section_header") {
						HubSectionHeader(
							title = "SUGGESTED FOR YOU",
							subtitle = if (uiState.discoveryGenres.isNotEmpty()) {
								"Matched to ${uiState.discoveryGenres.take(3).joinToString(", ")}"
							} else {
								"Personalized picks across your enabled sources"
							},
							actionLabel = "See all →",
							onAction = onSeeAllForYou,
						)
					}
					if (uiState.discoveryPreview.isNotEmpty()) {
						item(key = "hub_foryou_row", contentType = "hub_discovery_row") {
							LazyRow(
								contentPadding = PaddingValues(horizontal = 16.dp),
								horizontalArrangement = Arrangement.spacedBy(10.dp),
							) {
								items(uiState.discoveryPreview, key = { "fy_prev:${it.manga.id}" }) { rec ->
									val shareKey = "feed-fy-prev-${rec.manga.id}"
									HubDiscoveryPosterCard(
										manga = rec.manga,
										subtitle = rec.reasonLabel,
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
					} else {
						item(key = "hub_foryou_loading", contentType = "hub_discovery_loading") {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 16.dp, vertical = 6.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								CircularProgressIndicator(
									color = NemuriTheme.colors.cyan,
									strokeWidth = 2.dp,
									modifier = Modifier.size(14.dp),
								)
								Text(
									text = "Curating personalized suggestions…",
									style = MaterialTheme.typography.bodySmall,
									color = NemuriTheme.colors.textMuted,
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
		)
	}
}
