package org.nemuri.app.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.ai.domain.FullPageOcrResult
import org.koitharu.kotatsu.ai.domain.NormalizedRectF
import org.koitharu.kotatsu.ai.domain.SpotOcrTranslation
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.nemuri.app.ui.theme.NemuriTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Touch-first OCR Translation & SFX Lens overlay supporting:
 * 1. Non-destructive full-page translation pills over detected text blocks.
 * 2. Finger/S-Pen drag-box selection for instant SFX, sign, and margin-note translation with Copy.
 */
@Composable
fun ReaderOcrLensOverlay(
	pageKey: Any = Unit,
	pageId: Long? = null,
	isSpotLensActive: Boolean,
	isFullPageVisible: Boolean,
	isTranslatingSpot: Boolean,
	isTranslatingFullPage: Boolean,
	spotTranslation: SpotOcrTranslation?,
	fullPageResult: FullPageOcrResult?,
	onSpotRectSelected: (NormalizedRectF) -> Unit,
	onToggleFullPageTranslate: () -> Unit,
	onClearSpot: () -> Unit,
	onCopied: (String) -> Unit,
	onCloseLens: () -> Unit,
	modifier: Modifier = Modifier,
) {
	@Suppress("DEPRECATION")
	val clipboardManager = LocalClipboardManager.current
	val pillShape = NemuriTheme.pillShape()
	val cardShape = NemuriTheme.shape(14.dp)

	var dragStart by remember(pageKey) { mutableStateOf<Offset?>(null) }
	var dragEnd by remember(pageKey) { mutableStateOf<Offset?>(null) }
	var lastSelectionNorm by remember(pageKey) { mutableStateOf<NormalizedRectF?>(null) }
	var overlayPosInWindow by remember { mutableStateOf(Offset.Zero) }

	androidx.compose.runtime.LaunchedEffect(pageKey, spotTranslation, isTranslatingSpot) {
		if (spotTranslation == null && !isTranslatingSpot && dragStart == null) {
			lastSelectionNorm = null
		}
	}

	BoxWithConstraints(
		modifier = modifier
			.fillMaxSize()
			.onGloballyPositioned { coords ->
				overlayPosInWindow = coords.positionInWindow()
			},
	) {
		val density = LocalDensity.current
		val widthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
		val heightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
		val imgWinBounds = pageId?.let { UpscaleEffect.imageBoundsInWindow(it) }
		val imgLeft = if (imgWinBounds != null) imgWinBounds.left - overlayPosInWindow.x else 0f
		val imgTop = if (imgWinBounds != null) imgWinBounds.top - overlayPosInWindow.y else 0f
		val imgWidth = if (imgWinBounds != null) (imgWinBounds.right - imgWinBounds.left).coerceAtLeast(1f) else widthPx
		val imgHeight = if (imgWinBounds != null) (imgWinBounds.bottom - imgWinBounds.top).coerceAtLeast(1f) else heightPx

		// 1. Non-destructive Full-Page Translated Pills
		if (isFullPageVisible && fullPageResult != null) {
			fullPageResult.blocks.forEach { block ->
				val xPx = (imgLeft + block.box.left * imgWidth).roundToInt().coerceIn(8, (widthPx - 120).roundToInt().coerceAtLeast(8))
				val yPx = (imgTop + block.box.top * imgHeight).roundToInt().coerceIn(8, (heightPx - 64).roundToInt().coerceAtLeast(8))
				Surface(
					color = Color.Black.copy(alpha = 0.84f),
					shape = NemuriTheme.shape(8.dp),
					border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.72f)),
					shadowElevation = 6.dp,
					modifier = Modifier
						.offset { IntOffset(xPx, yPx) }
						.widthIn(min = 48.dp, max = 210.dp),
				) {
					Text(
						text = block.translatedText,
						style = MaterialTheme.typography.labelSmall,
						color = Color.White,
						fontWeight = FontWeight.Medium,
						maxLines = 4,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
					)
				}
			}
		}

		// 2. Finger-Drag Spot Selection Surface (only active when Spot Lens is toggled ON)
		if (isSpotLensActive) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.background(Color.Black.copy(alpha = 0.16f))
					.pointerInput(imgLeft, imgTop, imgWidth, imgHeight) {
						detectDragGestures(
							onDragStart = { start ->
								dragStart = start
								dragEnd = start
								lastSelectionNorm = null
							},
							onDrag = { change, _ ->
								change.consume()
								dragEnd = change.position
							},
							onDragEnd = {
								val s = dragStart
								val e = dragEnd
								dragStart = null
								dragEnd = null
								if (s != null && e != null) {
									val left = ((min(s.x, e.x) - imgLeft) / imgWidth).coerceIn(0f, 1f)
									val top = ((min(s.y, e.y) - imgTop) / imgHeight).coerceIn(0f, 1f)
									val right = ((max(s.x, e.x) - imgLeft) / imgWidth).coerceIn(0f, 1f)
									val bottom = ((max(s.y, e.y) - imgTop) / imgHeight).coerceIn(0f, 1f)
									if ((right - left) >= 0.03f && (bottom - top) >= 0.02f) {
										val norm = NormalizedRectF(left, top, right, bottom)
										lastSelectionNorm = norm
										onSpotRectSelected(norm)
									}
								}
							},
							onDragCancel = {
								dragStart = null
								dragEnd = null
							},
						)
					},
			) {
				val cyan = NemuriTheme.colors.cyan
				Canvas(modifier = Modifier.fillMaxSize()) {
					val activeNorm = if (dragStart != null && dragEnd != null) {
						val s = dragStart!!
						val e = dragEnd!!
						NormalizedRectF(
							left = ((min(s.x, e.x) - imgLeft) / imgWidth).coerceIn(0f, 1f),
							top = ((min(s.y, e.y) - imgTop) / imgHeight).coerceIn(0f, 1f),
							right = ((max(s.x, e.x) - imgLeft) / imgWidth).coerceIn(0f, 1f),
							bottom = ((max(s.y, e.y) - imgTop) / imgHeight).coerceIn(0f, 1f),
						)
					} else {
						lastSelectionNorm
					}
					if (activeNorm != null) {
						val tl = Offset(imgLeft + activeNorm.left * imgWidth, imgTop + activeNorm.top * imgHeight)
						val rectSize = Size(
							(activeNorm.right - activeNorm.left) * imgWidth,
							(activeNorm.bottom - activeNorm.top) * imgHeight,
						)
						drawRect(
							color = cyan.copy(alpha = 0.18f),
							topLeft = tl,
							size = rectSize,
						)
						drawRect(
							color = cyan,
							topLeft = tl,
							size = rectSize,
							style = Stroke(width = 2.5.dp.toPx()),
						)
					}
				}
			}
		}

		// 3. Top Lens Control Bar (Translate Full Page toggle pill + Exit)
		if (isSpotLensActive || isFullPageVisible) {
			Row(
				modifier = Modifier
					.align(Alignment.TopCenter)
					.statusBarsPadding()
					.padding(top = 14.dp, start = 16.dp, end = 16.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Surface(
					color = if (isFullPageVisible) NemuriTheme.colors.tealContainer else NemuriTheme.colors.dock.copy(alpha = 0.94f),
					shape = pillShape,
					border = BorderStroke(
						1.dp,
						if (isFullPageVisible) NemuriTheme.colors.cyan else NemuriTheme.colors.border,
					),
					shadowElevation = 8.dp,
					modifier = Modifier
						.clip(pillShape)
						.clickable(enabled = !isTranslatingFullPage, onClick = onToggleFullPageTranslate),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						if (isTranslatingFullPage) {
							CircularProgressIndicator(
								color = NemuriTheme.colors.cyan,
								strokeWidth = 2.dp,
								modifier = Modifier.size(14.dp),
							)
						} else {
							Icon(
								imageVector = Icons.Default.Translate,
								contentDescription = null,
								tint = NemuriTheme.colors.cyan,
								modifier = Modifier.size(15.dp),
							)
						}
						Text(
							text = when {
								isTranslatingFullPage -> "Scanning Page…"
								isFullPageVisible -> "Hide Full-Page Overlay"
								else -> "Translate Full Page"
							},
							style = MaterialTheme.typography.labelMedium,
							fontWeight = FontWeight.Bold,
							color = if (isFullPageVisible) NemuriTheme.colors.cyan else NemuriTheme.colors.textPrimary,
						)
					}
				}

				Surface(
					color = NemuriTheme.colors.dock.copy(alpha = 0.94f),
					shape = pillShape,
					border = BorderStroke(1.dp, NemuriTheme.colors.border),
					shadowElevation = 8.dp,
					modifier = Modifier
						.clip(pillShape)
						.clickable(onClick = onCloseLens),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp),
					) {
						Icon(
							imageVector = Icons.Default.Close,
							contentDescription = "Exit OCR Lens",
							tint = NemuriTheme.colors.textSecondary,
							modifier = Modifier.size(14.dp),
						)
						Text(
							text = "Done",
							style = MaterialTheme.typography.labelMedium,
							color = NemuriTheme.colors.textPrimary,
						)
					}
				}
			}
		}

		// 4. Bottom Instruction Hint or Floating Spot Translation Tooltip Card
		if (isSpotLensActive) {
			Box(
				modifier = Modifier
					.align(Alignment.BottomCenter)
					.navigationBarsPadding()
					.padding(horizontal = 16.dp, vertical = 18.dp),
			) {
				when {
					isTranslatingSpot -> {
						Surface(
							color = NemuriTheme.colors.dock.copy(alpha = 0.95f),
							shape = pillShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.6f)),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								CircularProgressIndicator(
									color = NemuriTheme.colors.cyan,
									strokeWidth = 2.dp,
									modifier = Modifier.size(15.dp),
								)
								Text(
									text = "Recognizing & translating region…",
									style = MaterialTheme.typography.labelMedium,
									color = NemuriTheme.colors.textPrimary,
								)
							}
						}
					}

					spotTranslation != null -> {
						Surface(
							color = NemuriTheme.colors.dock.copy(alpha = 0.96f),
							shape = cardShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.7f)),
							shadowElevation = 14.dp,
							modifier = Modifier.fillMaxWidth(),
						) {
							Column(
								modifier = Modifier.padding(14.dp),
								verticalArrangement = Arrangement.spacedBy(6.dp),
							) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
									verticalAlignment = Alignment.CenterVertically,
								) {
									Text(
										text = buildString {
											if (spotTranslation.originalText.isNotBlank()) append(spotTranslation.originalText)
											if (spotTranslation.pronunciation.isNotBlank()) {
												if (isNotEmpty()) append(" ")
												append("(${spotTranslation.pronunciation})")
											}
										}.ifBlank { "OCR Region Result" },
										style = MaterialTheme.typography.titleSmall,
										fontWeight = FontWeight.Bold,
										color = NemuriTheme.colors.cyan,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
										modifier = Modifier.weight(1f),
									)
									Text(
										text = spotTranslation.engineUsed,
										style = MaterialTheme.typography.labelSmall,
										color = NemuriTheme.colors.textMuted,
									)
								}
								Text(
									text = spotTranslation.translatedText,
									style = MaterialTheme.typography.bodyMedium,
									color = NemuriTheme.colors.textPrimary,
								)
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.End,
									verticalAlignment = Alignment.CenterVertically,
								) {
									TextButton(
										onClick = {
											lastSelectionNorm = null
											onClearSpot()
										},
									) {
										Text("Clear Box", color = NemuriTheme.colors.textMuted)
									}
									Spacer(Modifier.width(4.dp))
									TextButton(
										onClick = {
											val copyText = buildString {
												if (spotTranslation.originalText.isNotBlank()) append(spotTranslation.originalText)
												if (spotTranslation.pronunciation.isNotBlank()) append(" (${spotTranslation.pronunciation})")
												if (isNotEmpty()) append(" — ")
												append(spotTranslation.translatedText)
											}
											clipboardManager.setText(AnnotatedString(copyText))
											onCopied("Copied translation")
										},
									) {
										Icon(
											imageVector = Icons.Default.ContentCopy,
											contentDescription = null,
											tint = NemuriTheme.colors.cyan,
											modifier = Modifier.size(15.dp),
										)
										Spacer(Modifier.width(5.dp))
										Text("Copy", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.Bold)
									}
								}
							}
						}
					}

					else -> {
						Surface(
							color = NemuriTheme.colors.dock.copy(alpha = 0.92f),
							shape = pillShape,
							border = BorderStroke(1.dp, NemuriTheme.colors.border),
						) {
							Text(
								text = "Drag finger over any SFX, sign, or bubble to translate • Or tap Translate Full Page",
								style = MaterialTheme.typography.labelMedium,
								color = NemuriTheme.colors.textSecondary,
								modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
							)
						}
					}
				}
			}
		}
	}
}
