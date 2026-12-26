package org.nemuri.app.ui.details

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.SubcomposeAsyncImage
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.core.model.LocalMangaSource
import org.koitharu.kotatsu.core.model.MangaHistory
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isBroken
import org.koitharu.kotatsu.core.model.isLocal
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.parser.favicon.faviconUri
import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.koitharu.kotatsu.core.prefs.DetailsUiMode
import org.koitharu.kotatsu.core.prefs.DuplicateWinnerStrategy
import org.koitharu.kotatsu.core.prefs.TriStateOption
import org.koitharu.kotatsu.favourites.domain.TitleSignatureParser
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import org.nemuri.app.browser.CloudFlareActivity
import org.nemuri.app.browser.NemuriBrowserActivity
import org.nemuri.app.browser.isLikelyChallengeErrorMessage
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.reader.ReaderActivity
import org.nemuri.app.ui.components.DismissKeyboardOnScroll
import org.nemuri.app.ui.components.LocalLayoutStudioPrefs
import org.nemuri.app.ui.components.MangaCompactGridCard
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.components.NemuriErrorState
import org.nemuri.app.ui.components.NemuriListNavigationOverlay
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.components.NemuriModalSheet
import org.nemuri.app.ui.components.SnappingSwipeRow
import org.nemuri.app.ui.components.listDragRangeSelect
import org.nemuri.app.ui.components.rememberNemuriScrollAdapter
import org.nemuri.app.ui.components.rememberPushScreenBottomPadding
import org.nemuri.app.ui.components.rememberSyncedTextField
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriSharedCover
import org.nemuri.app.ui.theme.nemuriSpatialSpring


@Composable
internal fun DetailsCompactHeader(
	manga: Manga,
	uiState: MangaDetailsUiState,
	sharedCoverKey: String,
	toolbar: @Composable () -> Unit,
	onToggleLibrary: () -> Unit,
	onOpenCategories: () -> Unit,
	onOpenSourceBrowse: () -> Unit,
	onCoverClick: () -> Unit = {},
	onTitleClick: () -> Unit = {},
	onTitleLongClick: () -> Unit = {},
	onAuthorClick: () -> Unit = {},
	onAuthorLongClick: () -> Unit = {},
) {
	val coverShape = NemuriTheme.shape(10.dp)

	Box(modifier = Modifier.fillMaxWidth()) {
		MangaCoverImage(
			manga = manga,
			coverUrl = uiState.backdropUrl,
			contentScale = ContentScale.Crop,
			modifier = Modifier
				.fillMaxWidth()
				.height(210.dp)
				.alpha(0.24f),
		)
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.height(210.dp)
				.background(
					Brush.verticalGradient(
						colors = listOf(
							NemuriTheme.colors.background.copy(alpha = 0.25f),
							NemuriTheme.colors.background.copy(alpha = 0.85f),
							NemuriTheme.colors.background,
						),
					),
				),
		)

		Column(
			modifier = Modifier
				.fillMaxWidth()
				.statusBarsPadding(),
		) {
			toolbar()

			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 6.dp),
				verticalAlignment = Alignment.Top,
			) {
				MangaCoverImage(
					manga = manga,
					coverUrl = uiState.coverUrl,
					modifier = Modifier
						.size(width = 94.dp, height = 132.dp)
						.clip(coverShape)
						.border(1.dp, MaterialTheme.colorScheme.outlineVariant, coverShape)
						.clickable(onClick = onCoverClick)
						.nemuriSharedCover(sharedCoverKey, if (NemuriTheme.isSharpTacticalGeometry) 2.dp else 10.dp),
				)

				Column(
					modifier = Modifier
						.weight(1f)
						.height(132.dp)
						.padding(start = 12.dp),
					verticalArrangement = Arrangement.SpaceBetween,
				) {
					Column(
						modifier = Modifier.weight(1f, fill = false),
					) {
						Text(
							text = uiState.title,
							fontSize = 16.5.sp,
							lineHeight = 20.sp,
							fontWeight = FontWeight.Bold,
							color = MaterialTheme.colorScheme.onSurface,
							maxLines = 3,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier
								.clip(NemuriTheme.shapes.chipShape)
								.combinedClickable(
									onClick = onTitleClick,
									onLongClick = onTitleLongClick,
								)
								.padding(end = 4.dp, bottom = 1.dp),
						)
						if (uiState.authorsLabel.isNotBlank()) {
							Spacer(modifier = Modifier.height(3.dp))
							Text(
								text = uiState.authorsLabel,
								fontSize = 12.5.sp,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier
									.clip(NemuriTheme.shapes.chipShape)
									.combinedClickable(
										onClick = onAuthorClick,
										onLongClick = onAuthorLongClick,
									)
									.padding(end = 4.dp, top = 1.dp, bottom = 1.dp),
							)
						}
					}

					DetailsLibraryButton(
						isInLibrary = uiState.isInLibrary,
						memberCategoriesCount = uiState.memberCategoryIds.size,
						activeCategoryName = resolveActiveLibraryCategoryName(uiState),
						height = 36.dp,
						onToggleLibrary = onToggleLibrary,
						onOpenCategories = onOpenCategories,
						modifier = Modifier.fillMaxWidth(),
					)
				}
			}

			Spacer(modifier = Modifier.height(4.dp))

			MetadataProgressCard(
				manga = manga,
				uiState = uiState,
				onOpenSourceBrowse = onOpenSourceBrowse,
			)

			Spacer(modifier = Modifier.height(4.dp))
		}
	}
}

@Composable
internal fun DetailsUltraCompactHeader(
	manga: Manga,
	uiState: MangaDetailsUiState,
	sharedCoverKey: String,
	toolbar: @Composable () -> Unit,
	onToggleLibrary: () -> Unit,
	onOpenCategories: () -> Unit,
	onOpenSourceBrowse: () -> Unit,
	onCoverClick: () -> Unit = {},
	onTitleClick: () -> Unit = {},
	onTitleLongClick: () -> Unit = {},
	onAuthorClick: () -> Unit = {},
	onAuthorLongClick: () -> Unit = {},
) {
	val thumbShape = NemuriTheme.shape(8.dp)
	val barShape = NemuriTheme.shape(8.dp)
	val pct = (uiState.progressPercent * 100f).roundToInt().coerceIn(0, 100)
	val starRating = formatStarRating(uiState.ratingLabel)
	val chapterRatioText = if (uiState.totalBranchChapters > 0) {
		"${uiState.currentChapterPosition}/${uiState.totalBranchChapters} • $pct%"
	} else {
		"0 ch"
	}

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.statusBarsPadding(),
	) {
		toolbar()

		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 16.dp, vertical = 4.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			MangaCoverImage(
				manga = manga,
				coverUrl = uiState.coverUrl,
				modifier = Modifier
					.size(width = 48.dp, height = 68.dp)
					.clip(thumbShape)
					.border(1.dp, MaterialTheme.colorScheme.outlineVariant, thumbShape)
					.clickable(onClick = onCoverClick)
					.nemuriSharedCover(sharedCoverKey, if (NemuriTheme.isSharpTacticalGeometry) 2.dp else 8.dp),
			)

			Column(
				modifier = Modifier
					.weight(1f)
					.padding(start = 10.dp),
				verticalArrangement = Arrangement.spacedBy(2.dp),
			) {
				Text(
					text = uiState.title,
					fontSize = 15.sp,
					lineHeight = 19.sp,
					fontWeight = FontWeight.Bold,
					color = MaterialTheme.colorScheme.onSurface,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier
						.clip(NemuriTheme.shapes.chipShape)
						.combinedClickable(
							onClick = onTitleClick,
							onLongClick = onTitleLongClick,
						)
						.padding(end = 4.dp, bottom = 1.dp),
				)
				if (uiState.authorsLabel.isNotBlank()) {
					Text(
						text = uiState.authorsLabel,
						fontSize = 12.sp,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier
							.clip(NemuriTheme.shapes.chipShape)
							.combinedClickable(
								onClick = onAuthorClick,
								onLongClick = onAuthorLongClick,
							)
							.padding(end = 4.dp, top = 1.dp, bottom = 1.dp),
					)
				}
			}
		}

		Spacer(modifier = Modifier.height(8.dp))

		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 16.dp),
			horizontalArrangement = Arrangement.spacedBy(6.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Surface(
				color = MaterialTheme.colorScheme.surfaceContainer,
				shape = barShape,
				border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
				modifier = Modifier
					.weight(1f)
					.height(36.dp),
			) {
				Box(
					modifier = Modifier
						.fillMaxSize()
						.clip(barShape),
				) {
					Row(
						modifier = Modifier
							.fillMaxSize()
							.padding(horizontal = 8.dp)
							.padding(bottom = 2.5.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Row(
							modifier = Modifier
								.weight(1f)
								.clickable(
									enabled = !uiState.isLocalOnly && uiState.sourceTitle.isNotBlank(),
									onClick = onOpenSourceBrowse,
								),
							verticalAlignment = Alignment.CenterVertically,
						) {
							DetailsSourceIcon(
								manga = manga,
								isLocalOnly = uiState.isLocalOnly,
								size = 13.dp,
							)
							Spacer(modifier = Modifier.width(4.dp))
							Text(
								text = uiState.sourceTitle.ifBlank { "Local" },
								fontSize = 11.5.sp,
								fontWeight = FontWeight.Medium,
								color = MaterialTheme.colorScheme.onSurface,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}

						if (uiState.statusLabel.isNotBlank()) {
							Box(
								modifier = Modifier
									.width(1.dp)
									.height(14.dp)
									.background(MaterialTheme.colorScheme.outlineVariant),
							)
							Text(
								text = uiState.statusLabel,
								fontSize = 11.5.sp,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
							)
						}

						if (starRating != null) {
							Box(
								modifier = Modifier
									.width(1.dp)
									.height(14.dp)
									.background(MaterialTheme.colorScheme.outlineVariant),
							)
							Text(
								text = starRating,
								style = MaterialTheme.typography.bodySmall.copy(
									fontSize = 11.5.sp,
									fontFeatureSettings = "tnum",
								),
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
							)
						}

						Box(
							modifier = Modifier
								.width(1.dp)
								.height(14.dp)
								.background(MaterialTheme.colorScheme.outlineVariant),
						)
						Text(
							text = chapterRatioText,
							style = MaterialTheme.typography.bodySmall.copy(
								fontSize = 11.5.sp,
								fontWeight = FontWeight.Medium,
								fontFeatureSettings = "tnum",
							),
							color = MaterialTheme.colorScheme.onSurface,
							maxLines = 1,
						)
					}

					Box(
						modifier = Modifier
							.align(Alignment.BottomStart)
							.fillMaxWidth()
							.height(2.5.dp)
							.background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
					) {
						val fraction = uiState.progressPercent.coerceIn(0f, 1f)
						if (fraction > 0f) {
							Box(
								modifier = Modifier
									.fillMaxWidth(fraction)
									.fillMaxHeight()
									.background(MaterialTheme.colorScheme.primary),
							)
						}
					}
				}
			}

			DetailsLibraryButton(
				isInLibrary = uiState.isInLibrary,
				memberCategoriesCount = uiState.memberCategoryIds.size,
				activeCategoryName = null,
				height = DETAILS_ULTRA_LIBRARY_ICON_SIZE,
				iconOnly = true,
				onToggleLibrary = onToggleLibrary,
				onOpenCategories = onOpenCategories,
			)
		}

		Spacer(modifier = Modifier.height(5.dp))
	}
}

@Composable
internal fun DetailsAiActionPillsRow(
	showResonance: Boolean,
	showWhereWasI: Boolean,
	resonanceMatchPercent: Int?,
	isWhereWasIReady: Boolean = false,
	onOpenResonance: () -> Unit,
	onOpenWhereWasI: () -> Unit,
) {
	val pillShape = NemuriTheme.shapes.pillOrSquare
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (showResonance) {
			Surface(
				color = NemuriTheme.colors.tealContainer,
				shape = pillShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.65f)),
				modifier = Modifier
					.weight(1f)
					.height(38.dp)
					.clip(pillShape)
					.clickable(onClick = onOpenResonance),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 12.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.Center,
				) {
					Icon(
						imageVector = Icons.Rounded.GraphicEq,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(16.dp),
					)
					Spacer(Modifier.width(6.dp))
					Text(
						text = if (resonanceMatchPercent != null) {
							"Resonance • $resonanceMatchPercent%"
						} else {
							"Resonance"
						},
						style = MaterialTheme.typography.labelLarge,
						fontWeight = FontWeight.SemiBold,
						color = NemuriTheme.colors.cyan,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}
		}
		if (showWhereWasI) {
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = pillShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier
					.weight(1f)
					.height(38.dp)
					.clip(pillShape)
					.clickable(onClick = onOpenWhereWasI),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 12.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.Center,
				) {
					Icon(
						imageVector = Icons.Rounded.Bookmark,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(15.dp),
					)
					Spacer(Modifier.width(6.dp))
					Text(
						text = "Where Was I?",
						style = MaterialTheme.typography.labelLarge,
						fontWeight = FontWeight.SemiBold,
						color = NemuriTheme.colors.textPrimary,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					if (isWhereWasIReady) {
						Spacer(Modifier.width(6.dp))
						Box(
							modifier = Modifier
								.size(6.dp)
								.clip(pillShape)
								.background(MaterialTheme.colorScheme.primary),
						)
					}
				}
			}
		}
	}
}

@Composable
internal fun MiniStatBox(
	label: String,
	value: String,
	modifier: Modifier = Modifier,
) {
	val boxShape = NemuriTheme.shapes.tileShape
	Surface(
		color = NemuriTheme.colors.surfaceElevated,
		shape = boxShape,
		modifier = modifier.border(1.dp, NemuriTheme.colors.border, boxShape),
	) {
		Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(value, style = MaterialTheme.typography.titleMedium, color = NemuriTheme.colors.cyan)
			Text(label, style = MaterialTheme.typography.labelSmall, color = NemuriTheme.colors.textMuted)
		}
	}
}

