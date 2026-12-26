package org.nemuri.app.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderDefaults
import org.nemuri.app.ui.components.NemuriSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerManga
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingStatus
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.theme.NemuriTheme
import kotlin.math.roundToInt

/**
 * Centered Pop-Up Tracker Dialog supporting status chips (greying out unsupported tracker states),
 * chapter stepping, 0–10 rating adjustments, two-way reverse tracking sync, and inline search/link.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrackerManageDialog(
	mangaTitle: String,
	connectedTrackers: List<ScrobblerService>,
	linkedTrackers: List<ScrobblingInfo>,
	isSyncing: Boolean,
	onSyncProgressFromTrackers: () -> Unit,
	onUpdateProgress: (service: ScrobblerService, chapter: Int, rating: Float, status: ScrobblingStatus?, comment: String?) -> Unit,
	onUnlink: (ScrobblerService) -> Unit,
	onSearchTracker: suspend (service: ScrobblerService, query: String) -> List<ScrobblerManga>,
	onLinkTracker: (service: ScrobblerService, targetId: Long) -> Unit,
	onOpenTrackerSettings: () -> Unit,
	onDismiss: () -> Unit,
) {
	val coroutineScope = rememberCoroutineScope()
	val primary = MaterialTheme.colorScheme.primary
	val linkedByService = remember(linkedTrackers) { linkedTrackers.associateBy { it.scrobbler } }
	val searchQueries = remember { mutableStateMapOf<ScrobblerService, String>() }
	val searchResults = remember { mutableStateMapOf<ScrobblerService, List<ScrobblerManga>>() }
	val searchingServices = remember { mutableStateMapOf<ScrobblerService, Boolean>() }

	NemuriCenteredDialog(
		title = "Track & Reverse Sync",
		subtitle = mangaTitle,
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (linkedTrackers.isNotEmpty()) {
					OutlinedButton(
						onClick = onSyncProgressFromTrackers,
						enabled = !isSyncing,
						shape = NemuriTheme.shape(10.dp),
						modifier = Modifier.weight(1f),
					) {
						if (isSyncing) {
							CircularProgressIndicator(
								strokeWidth = 2.dp,
								color = primary,
								modifier = Modifier.size(15.dp),
							)
						} else {
							Icon(
								imageVector = Icons.Default.Sync,
								contentDescription = null,
								modifier = Modifier.size(16.dp),
							)
						}
						Spacer(modifier = Modifier.width(6.dp))
						Text(
							text = if (isSyncing) "Syncing…" else "Pull Progress",
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}
				Button(
					onClick = onDismiss,
					shape = NemuriTheme.shape(10.dp),
					colors = ButtonDefaults.buttonColors(
						containerColor = primary,
						contentColor = MaterialTheme.colorScheme.onPrimary,
					),
					modifier = Modifier.weight(1f),
				) {
					Text("Done", fontWeight = FontWeight.Bold)
				}
			}
		},
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			if (connectedTrackers.isEmpty()) {
				Text(
					text = "No trackers are signed in yet. Connect AniList, MyAnimeList, Kitsu, Shikimori, MangaBaka, or ComicK in Settings to sync reading progress.",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				OutlinedButton(
					onClick = {
						onDismiss()
						onOpenTrackerSettings()
					},
					shape = NemuriTheme.shape(10.dp),
					modifier = Modifier.fillMaxWidth(),
				) {
					Text("Open Tracker Accounts")
				}
			} else {
				connectedTrackers.forEach { service ->
					val info = linkedByService[service]
					if (info != null) {
						LinkedTrackerCard(
							service = service,
							info = info,
							onUpdate = { ch, rating, status ->
								onUpdateProgress(service, ch, rating, status, info.comment)
							},
							onUnlink = { onUnlink(service) },
						)
					} else {
						val query = searchQueries[service] ?: mangaTitle
						val results = searchResults[service].orEmpty()
						val searching = searchingServices[service] == true
						Surface(
							color = MaterialTheme.colorScheme.surfaceContainer,
							shape = NemuriTheme.shape(14.dp),
							border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
							modifier = Modifier.fillMaxWidth(),
						) {
							Column(
								modifier = Modifier.padding(12.dp),
								verticalArrangement = Arrangement.spacedBy(8.dp),
							) {
								Row(
									verticalAlignment = Alignment.CenterVertically,
									horizontalArrangement = Arrangement.spacedBy(8.dp),
								) {
									Icon(
										painter = painterResource(service.iconResId),
										contentDescription = null,
										tint = if (service.isBitmapIcon) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
										modifier = Modifier.size(18.dp),
									)
									Text(
										text = stringResource(service.titleResId),
										style = MaterialTheme.typography.titleSmall,
										fontWeight = FontWeight.SemiBold,
										color = MaterialTheme.colorScheme.onSurface,
										modifier = Modifier.weight(1f),
									)
									Text(
										text = "Not linked",
										style = MaterialTheme.typography.labelSmall,
										color = MaterialTheme.colorScheme.onSurfaceVariant,
									)
								}
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.spacedBy(6.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									OutlinedTextField(
										value = query,
										onValueChange = { searchQueries[service] = it },
										singleLine = true,
										placeholder = { Text("Search ${stringResource(service.titleResId)}") },
										modifier = Modifier.weight(1f),
									)
									IconButton(
										onClick = {
											val q = (searchQueries[service] ?: mangaTitle).trim()
											if (q.isNotEmpty() && !searching) {
												searchingServices[service] = true
												coroutineScope.launch {
													try {
														searchResults[service] = onSearchTracker(service, q)
													} finally {
														searchingServices[service] = false
													}
												}
											}
										},
									) {
										if (searching) {
											CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = primary)
										} else {
											Icon(Icons.Default.Search, contentDescription = "Search", tint = primary)
										}
									}
								}
								if (results.isNotEmpty()) {
									Column(
										verticalArrangement = Arrangement.spacedBy(6.dp),
										modifier = Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState()),
									) {
										results.take(8).forEach { candidate ->
											Surface(
												color = NemuriTheme.colors.surfaceElevated,
												shape = NemuriTheme.shape(10.dp),
												border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
												modifier = Modifier
													.fillMaxWidth()
													.clip(NemuriTheme.shape(10.dp))
													.clickable {
														searchResults.remove(service)
														onLinkTracker(service, candidate.id)
													},
											) {
												Column(
													modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
													verticalArrangement = Arrangement.spacedBy(2.dp),
												) {
													Text(
														text = candidate.name,
														style = MaterialTheme.typography.labelLarge,
														color = MaterialTheme.colorScheme.onSurface,
														maxLines = 1,
														overflow = TextOverflow.Ellipsis,
													)
													val altName = candidate.altName
													if (!altName.isNullOrBlank()) {
														Text(
															text = altName,
															style = MaterialTheme.typography.labelSmall,
															color = MaterialTheme.colorScheme.onSurfaceVariant,
															maxLines = 1,
															overflow = TextOverflow.Ellipsis,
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
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkedTrackerCard(
	service: ScrobblerService,
	info: ScrobblingInfo,
	onUpdate: (chapter: Int, rating: Float, status: ScrobblingStatus?) -> Unit,
	onUnlink: () -> Unit,
) {
	val primary = MaterialTheme.colorScheme.primary
	var chapterValue by remember(info.targetId, info.chapter) { mutableIntStateOf(info.chapter) }
	var ratingValue by remember(info.targetId, info.rating) { mutableFloatStateOf(info.rating.coerceIn(0f, 1f)) }
	val chipShape = NemuriTheme.shape(8.dp)

	Surface(
		color = MaterialTheme.colorScheme.surfaceContainer,
		shape = NemuriTheme.shape(14.dp),
		border = BorderStroke(1.dp, primary.copy(alpha = 0.5f)),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier.padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Icon(
					painter = painterResource(service.iconResId),
					contentDescription = null,
					tint = if (service.isBitmapIcon) Color.Unspecified else primary,
					modifier = Modifier.size(18.dp),
				)
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = stringResource(service.titleResId),
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = primary,
					)
					Text(
						text = info.title,
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.SemiBold,
						color = MaterialTheme.colorScheme.onSurface,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
				IconButton(
					onClick = onUnlink,
					modifier = Modifier.size(32.dp),
				) {
					Icon(
						imageVector = Icons.Default.LinkOff,
						contentDescription = "Unlink tracker",
						tint = NemuriTheme.colors.danger,
						modifier = Modifier.size(17.dp),
					)
				}
			}

			// Status chips — unsupported statuses for this tracker are visibly disabled
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(6.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
			) {
				ScrobblingStatus.entries.forEach { st ->
					val supported = st in info.supportedStatuses
					val selected = info.status == st
					val label = when (st) {
						ScrobblingStatus.PLANNED -> "Planned"
						ScrobblingStatus.READING -> "Reading"
						ScrobblingStatus.RE_READING -> "Re-reading"
						ScrobblingStatus.COMPLETED -> "Completed"
						ScrobblingStatus.ON_HOLD -> "On Hold"
						ScrobblingStatus.DROPPED -> "Dropped"
					}
					Surface(
						color = when {
							selected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
							else -> NemuriTheme.colors.surfaceElevated
						},
						shape = chipShape,
						border = BorderStroke(
							width = 1.dp,
							color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
						),
						modifier = Modifier
							.alpha(if (supported) 1f else 0.35f)
							.clip(chipShape)
							.clickable(enabled = supported) {
								onUpdate(chapterValue, ratingValue, st)
							},
					) {
						Text(
							text = label,
							style = MaterialTheme.typography.labelSmall,
							fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
							color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
							modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
						)
					}
				}
			}

			// Chapter stepper
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Text(
					text = "Progress",
					style = MaterialTheme.typography.labelMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					IconButton(
						onClick = {
							val next = (chapterValue - 1).coerceAtLeast(0)
							chapterValue = next
							onUpdate(next, ratingValue, info.status)
						},
						modifier = Modifier.size(30.dp),
					) {
						Icon(Icons.Default.Remove, contentDescription = "Decrease chapter", modifier = Modifier.size(16.dp))
					}
					val totalSuffix = if (info.totalChapters > 0) " / ${info.totalChapters}" else ""
					Text(
						text = "Ch. $chapterValue$totalSuffix",
						style = MaterialTheme.typography.labelLarge,
						fontWeight = FontWeight.Bold,
						color = MaterialTheme.colorScheme.onSurface,
					)
					IconButton(
						onClick = {
							val max = if (info.totalChapters > 0) info.totalChapters else Int.MAX_VALUE
							val next = (chapterValue + 1).coerceAtMost(max)
							chapterValue = next
							onUpdate(next, ratingValue, info.status)
						},
						modifier = Modifier.size(30.dp),
					) {
						Icon(Icons.Default.Add, contentDescription = "Increase chapter", modifier = Modifier.size(16.dp))
					}
				}
			}

			// Rating slider (0..10 scale mapped to 0f..1f)
			Column {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Text("Score", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
					val score10 = (ratingValue * 10f).roundToInt()
					Text(
						text = if (score10 == 0) "Unrated" else "★ $score10 / 10",
						style = MaterialTheme.typography.labelMedium,
						fontWeight = FontWeight.SemiBold,
						color = primary,
					)
				}
				NemuriSlider(
					value = (ratingValue * 10f).roundToInt().toFloat(),
					onValueChange = { ratingValue = (it / 10f).coerceIn(0f, 1f) },
					onValueChangeFinished = {
						onUpdate(chapterValue, ratingValue, info.status)
					},
					valueRange = 0f..10f,
					steps = 9,
					colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary),
				)
			}
		}
	}
}
