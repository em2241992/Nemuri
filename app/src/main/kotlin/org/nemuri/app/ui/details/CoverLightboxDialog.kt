package org.nemuri.app.ui.details

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.nemuri.app.core.cover.CoverRestoreResult
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.theme.NemuriTheme
import java.io.File

/**
 * Full-screen cover lightbox:
 * - Renders the already-cached Tier 1 / gradient cover on frame 0 (0ms blank gap) while
 *   streaming the full-resolution image from the 100 MB Hero LRU cache.
 * - Includes 4-tier hardware-fallback `✨ 2x Restore`, Original/Restored toggle,
 *   `Save to Gallery`, and `Set as Library Cover`.
 */
@Composable
fun CoverLightboxDialog(
	title: String,
	coverUrl: String?,
	backdropUrl: String?,
	loadHeroCover: suspend () -> File?,
	onRestore2x: suspend (File) -> CoverRestoreResult?,
	onSaveToGallery: (Bitmap) -> Unit,
	onSetAsLibraryCover: (Bitmap) -> Unit,
	onDismiss: () -> Unit,
) {
	val coroutineScope = rememberCoroutineScope()
	var heroFile by remember { mutableStateOf<File?>(null) }
	var heroBitmap by remember { mutableStateOf<Bitmap?>(null) }
	var isLoadingHero by remember { mutableStateOf(true) }
	var isRestoring by remember { mutableStateOf(false) }
	var restoreResult by remember { mutableStateOf<CoverRestoreResult?>(null) }
	var showOriginalComparison by remember { mutableStateOf(false) }

	var scale by remember { mutableFloatStateOf(1f) }
	var offset by remember { mutableStateOf(Offset.Zero) }
	val transformState = rememberTransformableState { _, zoomChange, panChange, _ ->
		val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
		scale = nextScale
		offset = if (nextScale > 1.01f) offset + panChange else Offset.Zero
	}

	LaunchedEffect(coverUrl, backdropUrl) {
		isLoadingHero = true
		val prevHero = heroBitmap
		val prevRestore = restoreResult?.bitmap
		heroBitmap = null
		restoreResult = null
		prevHero?.takeIf { !it.isRecycled }?.recycle()
		prevRestore?.takeIf { !it.isRecycled }?.recycle()

		val file = loadHeroCover()
		heroFile = file
		if (file != null && file.isFile) {
			heroBitmap = withContext(Dispatchers.IO) {
				runCatching {
					val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
					BitmapFactory.decodeFile(file.absolutePath, bounds)
					var sample = 1
					val maxSide = 2048
					while ((bounds.outWidth / sample) > maxSide || (bounds.outHeight / sample) > maxSide) {
						sample *= 2
					}
					BitmapFactory.decodeFile(
						file.absolutePath,
						BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) },
					)
				}.getOrNull()
			}
		}
		isLoadingHero = false
	}

	DisposableEffect(Unit) {
		onDispose {
			val r = restoreResult?.bitmap
			val h = heroBitmap
			restoreResult = null
			heroBitmap = null
			r?.takeIf { !it.isRecycled }?.recycle()
			h?.takeIf { !it.isRecycled }?.recycle()
		}
	}

	val activeRestore = restoreResult.takeUnless { showOriginalComparison }
	val displayedBitmap = activeRestore?.bitmap ?: heroBitmap
	val dimLabel = displayedBitmap?.takeIf { !it.isRecycled }?.let { " • ${it.width}×${it.height}" }.orEmpty()
	val activeTierLabel = when {
		isRestoring -> "Running 4-Tier 2x Restore…"
		activeRestore != null -> "${activeRestore.tierLabel} (${activeRestore.backendLabel})$dimLabel"
		heroBitmap != null -> if (restoreResult != null) "Original$dimLabel" else "Tier 2 • Hero LRU$dimLabel"
		isLoadingHero -> "Tier 1 Immediate • Loading Hero…"
		else -> "Cover Preview"
	}

	Dialog(
		onDismissRequest = onDismiss,
		properties = DialogProperties(
			usePlatformDefaultWidth = false,
			decorFitsSystemWindows = false,
		),
	) {
		Box(
			modifier = Modifier
				.fillMaxSize()
				.background(Color.Black),
		) {
			// Zoomable Cover Canvas (Tier 1 immediate frame 0 underneath, Hero / Restored 2x on top)
			Box(
				modifier = Modifier
					.fillMaxSize()
					.transformable(state = transformState)
					.pointerInput(Unit) {
						detectTapGestures(
							onDoubleTap = {
								if (scale > 1.2f) {
									scale = 1f
									offset = Offset.Zero
								} else {
									scale = 2.2f
								}
							},
						)
					}
					.graphicsLayer {
						scaleX = scale
						scaleY = scale
						translationX = offset.x
						translationY = offset.y
					},
				contentAlignment = Alignment.Center,
			) {
				if (displayedBitmap != null && !displayedBitmap.isRecycled) {
					Image(
						bitmap = displayedBitmap.asImageBitmap(),
						contentDescription = title,
						contentScale = ContentScale.Fit,
						modifier = Modifier.fillMaxSize(),
					)
				} else {
					MangaCoverImage(
						manga = null,
						coverUrl = backdropUrl ?: coverUrl,
						contentScale = ContentScale.Fit,
						useShelfThumb = true,
						modifier = Modifier.fillMaxSize(),
					)
				}
			}

			// Top Header Bar
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.align(Alignment.TopCenter)
					.background(
						Brush.verticalGradient(
							listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
						),
					)
					.statusBarsPadding()
					.padding(horizontal = 12.dp, vertical = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					modifier = Modifier.weight(1f),
				) {
					IconButton(onClick = onDismiss) {
						Icon(
							imageVector = Icons.Default.Close,
							contentDescription = "Close cover preview",
							tint = Color.White,
						)
					}
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = title,
							style = MaterialTheme.typography.titleSmall,
							color = Color.White,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = activeTierLabel,
							style = MaterialTheme.typography.labelSmall,
							color = NemuriTheme.colors.cyan,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}
			}

			// Bottom Action Dock
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.align(Alignment.BottomCenter)
					.background(
						Brush.verticalGradient(
							listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
						),
					)
					.navigationBarsPadding()
					.padding(horizontal = 14.dp, vertical = 14.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					val pillShape = NemuriTheme.pillShape()
					if (restoreResult == null) {
						val canRestore = !isRestoring && heroFile != null
						Surface(
							color = if (canRestore || isRestoring) {
								MaterialTheme.colorScheme.primaryContainer
							} else {
								Color.White.copy(alpha = 0.08f)
							},
							shape = pillShape,
							border = BorderStroke(
								1.dp,
								if (canRestore || isRestoring) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f),
							),
							modifier = Modifier
								.weight(1f)
								.clip(pillShape)
								.clickable(enabled = canRestore) {
									val target = heroFile ?: return@clickable
									coroutineScope.launch {
										isRestoring = true
										val result = onRestore2x(target)
										if (result != null) {
											restoreResult = result
											showOriginalComparison = false
										}
										isRestoring = false
									}
								},
						) {
							Row(
								modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
								horizontalArrangement = Arrangement.Center,
								verticalAlignment = Alignment.CenterVertically,
							) {
								if (isRestoring) {
									CircularProgressIndicator(
										color = MaterialTheme.colorScheme.onPrimaryContainer,
										strokeWidth = 2.dp,
										modifier = Modifier.size(16.dp),
									)
								} else {
									Icon(
										imageVector = Icons.Default.AutoAwesome,
										contentDescription = null,
										tint = if (canRestore) MaterialTheme.colorScheme.onPrimaryContainer else Color.White.copy(alpha = 0.5f),
										modifier = Modifier.size(16.dp),
									)
								}
								Spacer(Modifier.width(6.dp))
								Text(
									text = when {
										isRestoring -> "Restoring 2x…"
										isLoadingHero -> "Loading Cover…"
										heroFile == null -> "2x Restore Unavailable"
										else -> "✨ 2x Restore"
									},
									style = MaterialTheme.typography.labelLarge,
									fontWeight = FontWeight.Bold,
									color = if (canRestore || isRestoring) {
										MaterialTheme.colorScheme.onPrimaryContainer
									} else {
										Color.White.copy(alpha = 0.5f)
									},
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					} else {
						val restoredDims = restoreResult?.bitmap?.takeIf { !it.isRecycled }?.let { "${it.width}×${it.height}" }
						val origDims = heroBitmap?.takeIf { !it.isRecycled }?.let { "${it.width}×${it.height}" }
						val isRestoreOn = !showOriginalComparison
						Surface(
							color = if (isRestoreOn) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.14f),
							shape = pillShape,
							border = BorderStroke(
								1.dp,
								if (isRestoreOn) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f),
							),
							modifier = Modifier
								.weight(1f)
								.clip(pillShape)
								.clickable { showOriginalComparison = !showOriginalComparison },
						) {
							Row(
								modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
								horizontalArrangement = Arrangement.Center,
								verticalAlignment = Alignment.CenterVertically,
							) {
								Icon(
									imageVector = Icons.Default.Compare,
									contentDescription = null,
									tint = if (isRestoreOn) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
									modifier = Modifier.size(16.dp),
								)
								Spacer(Modifier.width(6.dp))
								Text(
									text = if (isRestoreOn) {
										"2x Restore: ON" + (restoredDims?.let { " ($it)" } ?: "")
									} else {
										"2x Restore: OFF" + (origDims?.let { " ($it)" } ?: "")
									},
									style = MaterialTheme.typography.labelMedium,
									fontWeight = FontWeight.Bold,
									color = if (isRestoreOn) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					}
				}

				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					val actionShape = NemuriTheme.shape(12.dp)
					Surface(
						color = Color.White.copy(alpha = 0.12f),
						shape = actionShape,
						border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
						modifier = Modifier
							.weight(1f)
							.clip(actionShape)
							.clickable(enabled = displayedBitmap != null) {
								displayedBitmap?.let(onSaveToGallery)
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
							horizontalArrangement = Arrangement.Center,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								imageVector = Icons.Default.Download,
								contentDescription = null,
								tint = Color.White,
								modifier = Modifier.size(16.dp),
							)
							Spacer(Modifier.width(6.dp))
							Text(
								text = "Save to Gallery",
								style = MaterialTheme.typography.labelMedium,
								color = Color.White,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}

					Surface(
						color = Color.White.copy(alpha = 0.12f),
						shape = actionShape,
						border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
						modifier = Modifier
							.weight(1f)
							.clip(actionShape)
							.clickable(enabled = displayedBitmap != null) {
								displayedBitmap?.let(onSetAsLibraryCover)
							},
					) {
						Row(
							modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
							horizontalArrangement = Arrangement.Center,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								imageVector = Icons.Default.BookmarkAdd,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(16.dp),
							)
							Spacer(Modifier.width(6.dp))
							Text(
								text = "Set as Library Cover",
								style = MaterialTheme.typography.labelMedium,
								color = Color.White,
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
