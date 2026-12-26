package org.nemuri.app.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import org.nemuri.app.ui.components.NemuriLoadingState
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
internal fun NovelReaderViewport(
	uiState: ReaderUiState,
	viewModel: ReaderViewModel,
	onRegisterVolumeHandler: (((Boolean) -> Unit)?) -> Unit,
	onToggleHud: () -> Unit,
	onDismissHud: () -> Unit = {},
) {
	val context = LocalContext.current
	val density = LocalDensity.current
	val listState = rememberLazyListState()
	val coroutineScope = rememberCoroutineScope()
	val latestOnDismissHud by rememberUpdatedState(onDismissHud)

	LaunchedEffect(uiState.isAutoScrollEnabled, uiState.isAutoScrollPaused, uiState.autoScrollSpeed) {
		if (!uiState.isAutoScrollEnabled || uiState.isAutoScrollPaused) return@LaunchedEffect
		var prevNanos = withFrameNanos { it }
		while (true) {
			val nowNanos = withFrameNanos { it }
			val dtSec = ((nowNanos - prevNanos).coerceIn(0L, 64_000_000L)) / 1_000_000_000f
			prevNanos = nowNanos
			if (!listState.isScrollInProgress && listState.canScrollForward) {
				val pxPerSec = with(density) { (42f + uiState.autoScrollSpeed * 280f).dp.toPx() }
				listState.dispatchRawDelta(pxPerSec * dtSec)
			}
		}
	}

	val (bgColor, textColor, accentColor) = if (uiState.isAmoledNightMode) {
		Triple(Color(0xFF000000), Color(0xFFE0E4EC), NemuriTheme.colors.cyan)
	} else {
		when (uiState.epubTheme) {
			"white" -> Triple(Color(0xFFFAF8F4), Color(0xFF1D1F24), Color(0xFF00778F))
			"gray" -> Triple(Color(0xFFECE5D8), Color(0xFF2B2620), Color(0xFF006D82))
			"black" -> Triple(Color(0xFF000000), Color(0xFFE0E4EC), NemuriTheme.colors.cyan)
			else -> Triple(NemuriTheme.colors.background, NemuriTheme.colors.textPrimary, NemuriTheme.colors.cyan)
		}
	}

	val fontFamily = when (uiState.epubFontFamily) {
		"sans-serif" -> FontFamily.SansSerif
		"monospace" -> FontFamily.Monospace
		else -> FontFamily.Serif
	}
	val fontSizeSp = (17f * (uiState.epubFontSize / 100f)).sp
	val lineHeightSp = (17f * (uiState.epubFontSize / 100f) * (uiState.epubLineHeight / 100f)).sp

	LaunchedEffect(uiState.novelScrollToken) {
		if (uiState.novelBlocks.isNotEmpty()) {
			val target = uiState.novelInitialBlockIndex.coerceIn(0, uiState.novelBlocks.lastIndex)
			// Index 0 in LazyColumn is the chapter header item; blocks begin at index 1.
			listState.scrollToItem(target + 1)
		}
	}

	LaunchedEffect(listState) {
		listState.interactionSource.interactions
			.filterIsInstance<DragInteraction.Start>()
			.collect {
				latestOnDismissHud()
			}
	}

	LaunchedEffect(listState, uiState.novelBlocks) {
		snapshotFlow { (listState.firstVisibleItemIndex - 1).coerceAtLeast(0) }
			.distinctUntilChanged()
			.collect { idx ->
				if (uiState.novelBlocks.isNotEmpty()) {
					viewModel.onNovelScrollChanged(idx.coerceIn(0, uiState.novelBlocks.lastIndex))
				}
			}
	}

	LaunchedEffect(listState, uiState.novelBlocks) {
		onRegisterVolumeHandler { forward ->
			latestOnDismissHud()
			val viewportPx = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }?.toFloat() ?: 900f
			val deltaPx = viewportPx * 0.82f * if (forward) 1f else -1f
			coroutineScope.launch { listState.animateScrollBy(deltaPx) }
		}
	}

	val currentTapZoneMode by rememberUpdatedState(uiState.tapZoneMode)
	val latestBlocksSize by rememberUpdatedState(uiState.novelBlocks.size)
	val latestOnToggleHud by rememberUpdatedState(onToggleHud)
	val latestIsChapterLoading by rememberUpdatedState(uiState.isChapterLoading)

	if (uiState.novelBlocks.isEmpty()) {
		Box(
			modifier = Modifier
				.fillMaxSize()
				.background(bgColor)
				.pointerInput(Unit) {
					detectTapGestures(onTap = { latestOnToggleHud() })
				},
			contentAlignment = Alignment.Center,
		) {
			if (uiState.isChapterLoading) {
				NemuriLoadingState(message = "Loading chapter…")
			}
		}
		return
	}

	SelectionContainer {
		LazyColumn(
			state = listState,
			contentPadding = PaddingValues(
				start = uiState.epubHorizontalPadding.dp,
				end = uiState.epubHorizontalPadding.dp,
				top = 72.dp,
				bottom = 96.dp,
			),
			verticalArrangement = Arrangement.spacedBy(14.dp),
			modifier = Modifier
				.fillMaxSize()
				.background(bgColor)
				.pointerInput(Unit) {
					detectTapGestures(
						onTap = { offset ->
							if (latestIsChapterLoading) {
								latestOnToggleHud()
								return@detectTapGestures
							}
							val nx = if (size.width > 0) offset.x / size.width.toFloat() else 0.5f
							val ny = if (size.height > 0) offset.y / size.height.toFloat() else 0.5f
							when (resolveTapZoneAction(nx, ny, currentTapZoneMode, isRtl = false, isWebtoon = true)) {
								TapZoneAction.TOGGLE_HUD -> latestOnToggleHud()
								TapZoneAction.PREV -> {
									latestOnDismissHud()
									val viewportPx = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }?.toFloat() ?: 900f
									coroutineScope.launch { listState.animateScrollBy(-viewportPx * 0.82f) }
								}
								TapZoneAction.NEXT -> {
									latestOnDismissHud()
									val viewportPx = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }?.toFloat() ?: 900f
									coroutineScope.launch { listState.animateScrollBy(viewportPx * 0.82f) }
								}
							}
						},
					)
				}
				.statusBarsPadding(),
		) {
			item(key = "novel_chapter_header", contentType = "novel_header") {
				Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Icon(
							imageVector = Icons.AutoMirrored.Filled.MenuBook,
							contentDescription = null,
							tint = accentColor,
							modifier = Modifier.size(16.dp),
						)
						Text(
							text = uiState.title,
							style = MaterialTheme.typography.labelMedium,
							color = accentColor,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
					Text(
						text = uiState.chapterTitle,
						style = MaterialTheme.typography.headlineSmall.copy(fontFamily = fontFamily),
						color = textColor,
						fontWeight = FontWeight.Bold,
					)
					HorizontalDivider(color = textColor.copy(alpha = 0.14f), modifier = Modifier.padding(top = 6.dp))
				}
			}

			items(
				uiState.novelBlocks,
				key = { it.id },
				contentType = { it::class.simpleName },
			) { block ->
				when (block) {
					is NovelBlock.Heading -> {
						Text(
							text = block.text,
							fontFamily = fontFamily,
							fontSize = ((20 - (block.level - 1) * 1.5f).coerceAtLeast(15f) * (uiState.epubFontSize / 100f)).sp,
							lineHeight = (lineHeightSp.value * 1.1f).sp,
							fontWeight = FontWeight.Bold,
							color = textColor,
							modifier = Modifier.padding(top = 6.dp),
						)
					}

					is NovelBlock.Paragraph -> {
						Text(
							text = block.text,
							fontFamily = fontFamily,
							fontSize = fontSizeSp,
							lineHeight = lineHeightSp,
							color = textColor,
						)
					}

					is NovelBlock.Divider -> {
						HorizontalDivider(
							color = textColor.copy(alpha = 0.2f),
							modifier = Modifier.padding(vertical = 8.dp),
						)
					}

					is NovelBlock.Image -> {
						AsyncImage(
							model = ImageRequest.Builder(context)
								.data(block.url)
								.build(),
							contentDescription = null,
							contentScale = ContentScale.FillWidth,
							modifier = Modifier
								.fillMaxWidth()
								.clip(NemuriTheme.shape(8.dp)),
						)
					}
				}
			}

			item(key = "novel_footer_nav", contentType = "novel_footer") {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(top = 20.dp),
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					val navBtnShape = NemuriTheme.shapes.tileShape
					if (uiState.hasPrevChapter) {
						Surface(
							color = textColor.copy(alpha = 0.08f),
							shape = navBtnShape,
							modifier = Modifier
								.weight(1f)
								.clip(navBtnShape)
								.clickable { viewModel.goToAdjacentChapter(isNext = false) },
						) {
							Text(
								text = "Previous Chapter",
								style = MaterialTheme.typography.labelLarge,
								color = textColor,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 12.dp),
							)
						}
					}
					if (uiState.hasNextChapter) {
						Surface(
							color = accentColor,
							shape = navBtnShape,
							modifier = Modifier
								.weight(1f)
								.clip(navBtnShape)
								.clickable { viewModel.goToAdjacentChapter(isNext = true) },
						) {
							Text(
								text = "Next Chapter",
								style = MaterialTheme.typography.labelLarge,
								color = if (uiState.epubTheme == "white" || uiState.epubTheme == "gray") Color.White else NemuriTheme.colors.onCyan,
								textAlign = TextAlign.Center,
								modifier = Modifier.padding(vertical = 12.dp),
							)
						}
					}
				}
			}
		}
	}
}

@Composable
internal fun ChapterTransitionFooter(
	hasNext: Boolean,
	onNext: () -> Unit,
) {
	if (!hasNext) return
	Box(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 20.dp, vertical = 28.dp),
		contentAlignment = Alignment.Center,
	) {
		Button(
			onClick = onNext,
			colors = ButtonDefaults.buttonColors(
				containerColor = NemuriTheme.colors.cyan,
				contentColor = NemuriTheme.colors.onCyan,
			),
			shape = NemuriTheme.shapes.tileShape,
			modifier = Modifier.fillMaxWidth(),
		) {
			Text("Continue to Next Chapter")
		}
	}
}
