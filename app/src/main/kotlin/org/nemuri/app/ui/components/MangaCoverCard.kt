package org.nemuri.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Size
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import org.koitharu.kotatsu.core.util.ext.mangaExtra
import org.koitharu.kotatsu.core.util.ext.stableMangaCoverKey
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.core.cover.CoverVaultManager
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriFastSpatialSpring
import org.nemuri.app.ui.theme.nemuriSharedCover
import kotlin.math.max

fun cornerSafeHorizontalPadding(cornerRadiusDp: Int): Dp = max(10f, cornerRadiusDp * 0.60f).dp

fun cornerSafeBottomPadding(cornerRadiusDp: Int): Dp = max(8f, cornerRadiusDp * 0.45f).dp

fun cornerSafeBadgeInset(cornerRadiusDp: Int): Dp = max(6f, cornerRadiusDp * 0.42f).dp

/**
 * Corner-safe inset reading progress capsule (`height = 3.dp`, `CircleShape` ends,
 * `bottomPadding = 5.dp`, `horizontalPadding = max(8.dp, cardCornerRadius * 0.50f)`)
 * over a subtle dark backing track so even 1% or 100% progress stays 100% visible
 * inside any card corner radius (`0.dp`–`24.dp`).
 */
@Composable
fun CornerSafeCoverProgressBar(
	progress: Float,
	cornerRadiusDp: Int,
	modifier: Modifier = Modifier,
	fillColor: Color = NemuriTheme.colors.secondary,
	trackColor: Color = Color.Black.copy(alpha = 0.52f),
) {
	val clamped = progress.coerceIn(0f, 1f)
	if (clamped <= 0f) return
	val safeCorner = if (NemuriTheme.isSharpTacticalGeometry) 0 else cornerRadiusDp.coerceIn(0, 24)
	val horizontalPad = max(8f, safeCorner * 0.50f).dp
	val barShape = NemuriTheme.pillShape()
	Box(
		modifier = modifier
			.fillMaxWidth()
			.padding(start = horizontalPad, end = horizontalPad, bottom = 5.dp)
			.height(3.dp)
			.clip(barShape)
			.background(trackColor, barShape),
	) {
		Box(
			modifier = Modifier
				.widthIn(min = 6.dp)
				.fillMaxWidth(clamped.coerceAtLeast(0.04f))
				.fillMaxHeight()
				.clip(barShape)
				.background(fillColor, barShape),
		)
	}
}

@Composable
fun NonWrappingBadgeText(
	text: String,
	color: Color,
	modifier: Modifier = Modifier,
	fontSizeSp: Float = 10f,
) {
	Text(
		text = text,
		color = color,
		style = MaterialTheme.typography.labelSmall,
		fontSize = fontSizeSp.sp,
		fontWeight = FontWeight.Bold,
		maxLines = 1,
		softWrap = false,
		overflow = TextOverflow.Ellipsis,
		modifier = modifier,
	)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CoverVaultEntryPoint {
	fun coverVaultManager(): CoverVaultManager
}

val LocalCoverVaultManager = staticCompositionLocalOf<CoverVaultManager?> { null }

@Composable
fun MangaCoverImage(
	manga: Manga?,
	coverUrl: String?,
	modifier: Modifier = Modifier,
	contentScale: ContentScale = ContentScale.Crop,
	useShelfThumb: Boolean = true,
	persistShelfThumb: Boolean = false,
	targetWidthPx: Int = NemuriTuningDefaults.COVER_THUMB_WIDTH,
	targetHeightPx: Int = NemuriTuningDefaults.COVER_THUMB_HEIGHT,
) {
	val context = LocalContext.current
	val isPreview = LocalInspectionMode.current
	val providedVault = LocalCoverVaultManager.current
	val coverVault = remember(context, isPreview, providedVault) {
		providedVault ?: if (isPreview) {
			null
		} else {
			runCatching {
				EntryPointAccessors.fromApplication(
					context.applicationContext,
					CoverVaultEntryPoint::class.java,
				).coverVaultManager()
			}.getOrNull()
		}
	}
	val shelfThumbFile = remember(coverVault, coverUrl, useShelfThumb) {
		if (useShelfThumb) coverVault?.getShelfThumbFile(coverUrl) else null
	}
	val gradientPair = remember(coverVault, coverUrl) {
		coverVault?.getCoverGradient(coverUrl)
	}
	val gradientColors = remember(gradientPair) {
		if (gradientPair != null) {
			listOf(Color(gradientPair.first), Color(gradientPair.second))
		} else {
			listOf(Color(0xFF141824), Color(0xFF0B0E14))
		}
	}

	val monogram = remember(manga?.title) {
		manga?.title
			?.trim()
			?.split(' ')
			?.filter { it.isNotEmpty() }
			?.take(2)
			?.joinToString("") { it.first().uppercase() }
			?.ifEmpty { "?" }
			?: "?"
	}

	val imageRequest = remember(
		context,
		shelfThumbFile,
		coverUrl,
		useShelfThumb,
		targetWidthPx,
		targetHeightPx,
		manga?.id,
		manga?.coverUrl,
	) {
		if (coverUrl.isNullOrBlank()) {
			null
		} else {
			ImageRequest.Builder(context)
				.data(shelfThumbFile ?: coverUrl)
				.size(
					if (useShelfThumb) {
						Size(targetWidthPx, targetHeightPx)
					} else {
						Size.ORIGINAL
					},
				)
				.precision(Precision.INEXACT)
				.allowHardware(useShelfThumb)
				.mangaExtra(manga)
				.stableMangaCoverKey(manga, coverUrl)
				.build()
		}
	}

	val gradientBrush = remember(gradientColors) {
		Brush.verticalGradient(colors = gradientColors)
	}
	var loadFailed by remember(shelfThumbFile, coverUrl) {
		mutableStateOf(false)
	}
	val showMonogram = imageRequest == null || loadFailed

	Box(
		modifier = modifier.background(gradientBrush),
		contentAlignment = Alignment.Center,
	) {
		if (showMonogram) {
			Text(
				text = monogram,
				style = MaterialTheme.typography.titleMedium,
				color = NemuriTheme.colors.textDim,
			)
		}
		if (imageRequest != null) {
			AsyncImage(
				model = imageRequest,
				contentDescription = manga?.title,
				contentScale = contentScale,
				onSuccess = {
					if (loadFailed) loadFailed = false
					if (!isPreview && useShelfThumb && persistShelfThumb && manga != null && !coverUrl.isNullOrBlank() && shelfThumbFile == null) {
						coverVault?.schedulePassiveThumbTranscode(manga, coverUrl)
					}
				},
				onError = { loadFailed = true },
				modifier = Modifier.fillMaxSize(),
			)
		}
	}
}

private val CompactCoverScrimBrush = Brush.verticalGradient(
	colors = listOf(
		Color.Transparent,
		Color.Black.copy(alpha = 0.72f),
		Color.Black.copy(alpha = 0.92f),
	),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaCompactGridCard(
	manga: Manga,
	onClick: () -> Unit,
	unreadCount: Int = 0,
	isCaughtUp: Boolean = false,
	isDownloaded: Boolean = false,
	sourceBadge: String? = null,
	progress: Float = 0f,
	isSelected: Boolean = false,
	inLibraryBadge: Boolean = false,
	onLongClick: (() -> Unit)? = null,
	aspectRatio: Float = LocalLayoutStudioPrefs.current.coverAspectRatio.ratio,
	cornerRadiusDp: Int = LocalLayoutStudioPrefs.current.cardCornerRadiusDp,
	showUnreadBadge: Boolean = LocalLayoutStudioPrefs.current.showUnreadBadge,
	showDownloadedBadge: Boolean = LocalLayoutStudioPrefs.current.showDownloadedBadge,
	showSourceBadge: Boolean = LocalLayoutStudioPrefs.current.showSourceBadge,
	showProgressBar: Boolean = LocalLayoutStudioPrefs.current.showBottomProgressBar,
	persistShelfThumb: Boolean = false,
	sharedCoverKey: String? = null,
	modifier: Modifier = Modifier,
) {
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	val safeCorner = if (isSharp) 0 else cornerRadiusDp.coerceIn(0, 24)
	val shape = NemuriTheme.shape(safeCorner.dp)
	val badgeRectShape = NemuriTheme.shape(6.dp)
	val badgeDotShape = NemuriTheme.pillShape()
	val borderColor by animateColorAsState(
		targetValue = when {
			isSelected -> NemuriTheme.colors.cyan
			isSharp -> NemuriTheme.colors.border
			else -> NemuriTheme.colors.border.copy(alpha = 0.40f)
		},
		label = "compactCardBorder",
	)
	val scale by animateFloatAsState(
		targetValue = if (isSelected) 0.96f else 1f,
		animationSpec = nemuriFastSpatialSpring(),
		label = "compactCardScale",
	)
	val hInset = cornerSafeHorizontalPadding(safeCorner)
	val bInset = cornerSafeBottomPadding(safeCorner)
	val badgeInset = cornerSafeBadgeInset(safeCorner)
	val effectiveProgress = if (showProgressBar) progress.coerceIn(0f, 1f) else 0f

	Box(
		modifier = modifier
			.graphicsLayer {
				scaleX = scale
				scaleY = scale
			}
			.fillMaxWidth()
			.aspectRatio(aspectRatio)
			.clip(shape)
			.border(if (isSelected) 2.5.dp else 1.dp, borderColor, shape)
			.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
	) {
		MangaCoverImage(
			manga = manga,
			coverUrl = manga.coverUrl,
			persistShelfThumb = persistShelfThumb,
			modifier = Modifier
				.fillMaxSize()
				.nemuriSharedCover(sharedCoverKey, safeCorner.dp),
		)

		Box(
			modifier = Modifier
				.fillMaxWidth()
				.align(Alignment.BottomCenter)
				.background(CompactCoverScrimBrush)
				.padding(
					start = hInset,
					end = hInset,
					top = 22.dp,
					bottom = bInset + if (effectiveProgress > 0f) 6.dp else 0.dp,
				),
		) {
			Text(
				text = manga.title,
				style = MaterialTheme.typography.titleSmall,
				fontSize = 12.sp,
				fontWeight = FontWeight.Bold,
				color = Color.White,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
		}

		// Top-left badge cluster
		Row(
			modifier = Modifier
				.align(Alignment.TopStart)
				.padding(badgeInset),
			horizontalArrangement = Arrangement.spacedBy(4.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			when {
				inLibraryBadge -> Surface(
					color = NemuriTheme.colors.cyan,
					shape = badgeRectShape,
				) {
					NonWrappingBadgeText(
						text = "In Library",
						color = NemuriTheme.colors.onCyan,
						modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
					)
				}
				showUnreadBadge && unreadCount > 0 -> Surface(
					color = MaterialTheme.colorScheme.primary,
					shape = badgeRectShape,
				) {
					NonWrappingBadgeText(
						text = unreadCount.toString(),
						color = MaterialTheme.colorScheme.onPrimary,
						modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
					)
				}
				showUnreadBadge && isCaughtUp -> Surface(
					color = NemuriTheme.colors.healthy.copy(alpha = 0.92f),
					shape = badgeDotShape,
					modifier = Modifier.size(20.dp),
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							imageVector = Icons.Default.Check,
							contentDescription = "Caught up",
							tint = Color.White,
							modifier = Modifier.size(13.dp),
						)
					}
				}
			}
		}

		// Top-right badge cluster
		Row(
			modifier = Modifier
				.align(Alignment.TopEnd)
				.padding(badgeInset),
			horizontalArrangement = Arrangement.spacedBy(4.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (isSelected) {
				Surface(
					color = NemuriTheme.colors.cyan,
					shape = badgeDotShape,
					modifier = Modifier.size(22.dp),
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							imageVector = Icons.Default.CheckCircle,
							contentDescription = "Selected",
							tint = NemuriTheme.colors.onCyan,
							modifier = Modifier.size(16.dp),
						)
					}
				}
			}
			if (showDownloadedBadge && isDownloaded) {
				Surface(
					color = Color.Black.copy(alpha = 0.72f),
					shape = badgeDotShape,
					border = BorderStroke(0.5.dp, Color.Black.copy(alpha = 0.35f)),
					modifier = Modifier.size(20.dp),
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							imageVector = Icons.Default.CloudDone,
							contentDescription = "Downloaded",
							tint = NemuriTheme.colors.healthy,
							modifier = Modifier.size(12.dp),
						)
					}
				}
			}
			if (showSourceBadge && !sourceBadge.isNullOrBlank() && !isSelected) {
				Surface(
					color = Color.Black.copy(alpha = 0.72f),
					shape = badgeRectShape,
					border = BorderStroke(0.5.dp, Color.Black.copy(alpha = 0.35f)),
				) {
					NonWrappingBadgeText(
						text = sourceBadge,
						color = NemuriTheme.colors.cyan,
						fontSizeSp = 9f,
						modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
					)
				}
			}
		}

		if (effectiveProgress > 0f) {
			CornerSafeCoverProgressBar(
				progress = effectiveProgress,
				cornerRadiusDp = safeCorner,
				modifier = Modifier.align(Alignment.BottomCenter),
			)
		}
	}
}

/**
 * Comfortable grid card: clips rounded corners strictly to the cover image Box so
 * curved borders never shave or clip the 2-line title below.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaComfortableGridCard(
	manga: Manga,
	onClick: () -> Unit,
	unreadCount: Int = 0,
	isCaughtUp: Boolean = false,
	isDownloaded: Boolean = false,
	sourceBadge: String? = null,
	progress: Float = 0f,
	isSelected: Boolean = false,
	inLibraryBadge: Boolean = false,
	onLongClick: (() -> Unit)? = null,
	aspectRatio: Float = LocalLayoutStudioPrefs.current.coverAspectRatio.ratio,
	cornerRadiusDp: Int = LocalLayoutStudioPrefs.current.cardCornerRadiusDp,
	showUnreadBadge: Boolean = LocalLayoutStudioPrefs.current.showUnreadBadge,
	showDownloadedBadge: Boolean = LocalLayoutStudioPrefs.current.showDownloadedBadge,
	showSourceBadge: Boolean = LocalLayoutStudioPrefs.current.showSourceBadge,
	showProgressBar: Boolean = LocalLayoutStudioPrefs.current.showBottomProgressBar,
	persistShelfThumb: Boolean = false,
	sharedCoverKey: String? = null,
	modifier: Modifier = Modifier,
) {
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	val safeCorner = if (isSharp) 0 else cornerRadiusDp.coerceIn(0, 24)
	val coverShape = NemuriTheme.shape(safeCorner.dp)
	val badgeRectShape = NemuriTheme.shape(6.dp)
	val badgeDotShape = NemuriTheme.pillShape()
	val borderColor by animateColorAsState(
		targetValue = when {
			isSelected -> NemuriTheme.colors.cyan
			isSharp -> NemuriTheme.colors.border
			else -> NemuriTheme.colors.border.copy(alpha = 0.40f)
		},
		label = "comfortableCardBorder",
	)
	val scale by animateFloatAsState(
		targetValue = if (isSelected) 0.96f else 1f,
		animationSpec = nemuriFastSpatialSpring(),
		label = "comfortableCardScale",
	)
	val badgeInset = cornerSafeBadgeInset(safeCorner)
	val effectiveProgress = if (showProgressBar) progress.coerceIn(0f, 1f) else 0f

	Column(
		modifier = modifier
			.graphicsLayer {
				scaleX = scale
				scaleY = scale
			}
			.fillMaxWidth()
			.clip(coverShape)
			.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(aspectRatio)
				.clip(coverShape)
				.border(if (isSelected) 2.5.dp else 1.dp, borderColor, coverShape),
		) {
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				persistShelfThumb = persistShelfThumb,
				modifier = Modifier
					.fillMaxSize()
					.nemuriSharedCover(sharedCoverKey, safeCorner.dp),
			)

			Row(
				modifier = Modifier
					.align(Alignment.TopStart)
					.padding(badgeInset),
				horizontalArrangement = Arrangement.spacedBy(4.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				when {
					inLibraryBadge -> Surface(
						color = NemuriTheme.colors.cyan,
						shape = badgeRectShape,
					) {
						NonWrappingBadgeText(
							text = "In Library",
							color = NemuriTheme.colors.onCyan,
							modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
						)
					}
					showUnreadBadge && unreadCount > 0 -> Surface(
						color = MaterialTheme.colorScheme.primary,
						shape = badgeRectShape,
					) {
						NonWrappingBadgeText(
							text = unreadCount.toString(),
							color = MaterialTheme.colorScheme.onPrimary,
							modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
						)
					}
					showUnreadBadge && isCaughtUp -> Surface(
						color = NemuriTheme.colors.healthy.copy(alpha = 0.92f),
						shape = badgeDotShape,
						modifier = Modifier.size(20.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = Icons.Default.Check,
								contentDescription = "Caught up",
								tint = Color.White,
								modifier = Modifier.size(13.dp),
							)
						}
					}
				}
			}

			Row(
				modifier = Modifier
					.align(Alignment.TopEnd)
					.padding(badgeInset),
				horizontalArrangement = Arrangement.spacedBy(4.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (isSelected) {
					Surface(
						color = NemuriTheme.colors.cyan,
						shape = badgeDotShape,
						modifier = Modifier.size(22.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = Icons.Default.CheckCircle,
								contentDescription = "Selected",
								tint = NemuriTheme.colors.onCyan,
								modifier = Modifier.size(16.dp),
							)
						}
					}
				}
				if (showDownloadedBadge && isDownloaded) {
					Surface(
						color = Color.Black.copy(alpha = 0.72f),
						shape = badgeDotShape,
						border = BorderStroke(0.5.dp, Color.Black.copy(alpha = 0.35f)),
						modifier = Modifier.size(20.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = Icons.Default.CloudDone,
								contentDescription = "Downloaded",
								tint = NemuriTheme.colors.healthy,
								modifier = Modifier.size(12.dp),
							)
						}
					}
				}
				if (showSourceBadge && !sourceBadge.isNullOrBlank() && !isSelected) {
					Surface(
						color = Color.Black.copy(alpha = 0.72f),
						shape = badgeRectShape,
						border = BorderStroke(0.5.dp, Color.Black.copy(alpha = 0.35f)),
					) {
						NonWrappingBadgeText(
							text = sourceBadge,
							color = NemuriTheme.colors.cyan,
							fontSizeSp = 9f,
							modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
						)
					}
				}
			}

			if (effectiveProgress > 0f) {
				CornerSafeCoverProgressBar(
					progress = effectiveProgress,
					cornerRadiusDp = safeCorner,
					modifier = Modifier.align(Alignment.BottomCenter),
				)
			}
		}

		Text(
			text = manga.title,
			style = MaterialTheme.typography.titleSmall,
			fontSize = 12.sp,
			lineHeight = 16.sp,
			fontWeight = FontWeight.SemiBold,
			color = if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
			minLines = 2,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 2.dp),
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaListRow(
	manga: Manga,
	subtitle: String,
	onClick: () -> Unit,
	unreadCount: Int = 0,
	progress: Float = 0f,
	onQuickActionClick: (() -> Unit)? = null,
	onLongClick: (() -> Unit)? = null,
	isSelected: Boolean = false,
	isDownloaded: Boolean = false,
	tagsSummary: String? = null,
	cornerRadiusDp: Int = LocalLayoutStudioPrefs.current.cardCornerRadiusDp,
	showUnreadBadge: Boolean = LocalLayoutStudioPrefs.current.showUnreadBadge,
	showDownloadedBadge: Boolean = LocalLayoutStudioPrefs.current.showDownloadedBadge,
	showProgressBar: Boolean = LocalLayoutStudioPrefs.current.showBottomProgressBar,
	persistShelfThumb: Boolean = false,
	sharedCoverKey: String? = null,
	modifier: Modifier = Modifier,
) {
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	val safeRowCorner = if (isSharp) 0 else cornerRadiusDp.coerceIn(8, 18)
	val thumbCorner = if (isSharp) 0 else (safeRowCorner - 2).coerceIn(4, 14)
	val rowShape = NemuriTheme.shape(safeRowCorner.dp)
	val thumbShape = NemuriTheme.shape(thumbCorner.dp)
	Surface(
		color = if (isSelected) NemuriTheme.colors.tealContainer else NemuriTheme.colors.card,
		shape = rowShape,
		modifier = modifier
			.fillMaxWidth()
			.border(
				width = if (isSelected) 2.dp else 1.dp,
				color = when {
					isSelected -> NemuriTheme.colors.cyan
					isSharp -> NemuriTheme.colors.border
					else -> NemuriTheme.colors.border.copy(alpha = 0.40f)
				},
				shape = rowShape,
			)
			.clip(rowShape)
			.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
	) {
		Row(
			modifier = Modifier.padding(10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			MangaCoverImage(
				manga = manga,
				coverUrl = manga.coverUrl,
				persistShelfThumb = persistShelfThumb,
				targetWidthPx = 160,
				targetHeightPx = 224,
				modifier = Modifier
					.size(width = 52.dp, height = 74.dp)
					.clip(thumbShape)
					.nemuriSharedCover(sharedCoverKey, thumbCorner.dp),
			)
			Column(
				modifier = Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(4.dp),
			) {
				Text(
					text = manga.title,
					style = MaterialTheme.typography.titleMedium,
					color = if (isSelected) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				Text(
					text = subtitle,
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
				if (!tagsSummary.isNullOrBlank()) {
					Text(
						text = tagsSummary,
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textDim,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
				if (showProgressBar && progress > 0f) {
					Spacer(modifier = Modifier.height(2.dp))
					LinearProgressIndicator(
						progress = { progress.coerceIn(0f, 1f) },
						color = NemuriTheme.colors.secondary,
						trackColor = NemuriTheme.colors.border,
						modifier = Modifier
							.fillMaxWidth()
							.height(3.dp)
							.clip(NemuriTheme.shape(2.dp)),
					)
				}
			}
			if (isSelected) {
				Icon(
					imageVector = Icons.Default.CheckCircle,
					contentDescription = "Selected",
					tint = NemuriTheme.colors.cyan,
					modifier = Modifier.size(20.dp),
				)
			}
			if (showDownloadedBadge && isDownloaded) {
				Icon(
					imageVector = Icons.Default.CloudDone,
					contentDescription = "Downloaded",
					tint = NemuriTheme.colors.healthy,
					modifier = Modifier.size(16.dp),
				)
			}
			if (showUnreadBadge && unreadCount > 0) {
				Surface(
					color = MaterialTheme.colorScheme.primary,
					shape = NemuriTheme.shape(8.dp),
				) {
					NonWrappingBadgeText(
						text = unreadCount.toString(),
						color = MaterialTheme.colorScheme.onPrimary,
						modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
					)
				}
			}
			if (onQuickActionClick != null) {
				val quickActionShape = NemuriTheme.shape(10.dp)
				Surface(
					color = NemuriTheme.colors.tealContainer,
					shape = quickActionShape,
					modifier = Modifier
						.size(36.dp)
						.clip(quickActionShape)
						.clickable(onClick = onQuickActionClick),
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							imageVector = Icons.Default.PlayArrow,
							contentDescription = "Open",
							tint = NemuriTheme.colors.cyan,
							modifier = Modifier.size(18.dp),
						)
					}
				}
			}
		}
	}
}
