package org.nemuri.app.reader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
private fun rememberReaderClockAndBattery(
	listenForBroadcasts: Boolean,
): Pair<String, Int?> {
	val context = LocalContext.current

	fun resolveBatteryPct(intent: Intent?): Int? {
		if (intent != null) {
			val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
			val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
			if (level >= 0) {
				return ((level * 100) / scale).coerceIn(0, 100)
			}
		}
		val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
		return manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
	}

	var timeText by remember(context) {
		mutableStateOf(DateFormat.getTimeFormat(context).format(Date()))
	}
	var batteryPercent by remember(context) {
		mutableStateOf(resolveBatteryPct(null))
	}

	// Only register broadcast updates when needed (zero frame/timer activity during idle static page reading).
	DisposableEffect(context, listenForBroadcasts) {
		timeText = DateFormat.getTimeFormat(context).format(Date())
		batteryPercent = resolveBatteryPct(null)
		if (!listenForBroadcasts) {
			onDispose { }
		} else {
			val receiver = object : BroadcastReceiver() {
				override fun onReceive(ctx: Context?, intent: Intent?) {
					val action = intent?.action ?: return
					when (action) {
						Intent.ACTION_BATTERY_CHANGED -> {
							resolveBatteryPct(intent)?.let { batteryPercent = it }
						}
						Intent.ACTION_TIME_TICK,
						Intent.ACTION_TIME_CHANGED,
						Intent.ACTION_TIMEZONE_CHANGED -> {
							timeText = DateFormat.getTimeFormat(context).format(Date())
						}
					}
				}
			}
			val filter = IntentFilter().apply {
				addAction(Intent.ACTION_BATTERY_CHANGED)
				addAction(Intent.ACTION_TIME_TICK)
				addAction(Intent.ACTION_TIME_CHANGED)
				addAction(Intent.ACTION_TIMEZONE_CHANGED)
			}
			runCatching {
				ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
			}
			onDispose {
				runCatching { context.unregisterReceiver(receiver) }
			}
		}
	}

	return timeText to batteryPercent
}

@Composable
internal fun ReaderClockAndStatusOverlay(
	uiState: ReaderUiState,
	showHud: Boolean,
	tempHudHiddenInFullscreen: Boolean,
	onToggleStatusHudPinned: () -> Unit,
	onShowHud: () -> Unit,
	onTempHideHud: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val showStatusHud = uiState.isStatusHudEnabled && !uiState.isLoading &&
		(showHud || (uiState.isStatusHudPinned && !tempHudHiddenInFullscreen))
	val showTopMicroBar = uiState.isTopInfoStripEnabled && !showHud && !uiState.isLoading
	val (hudClockText, hudBatteryPercent) = rememberReaderClockAndBattery(
		listenForBroadcasts = showTopMicroBar || showHud || showStatusHud,
	)

	Box(modifier = modifier.fillMaxWidth()) {
		AnimatedVisibility(
			visible = showTopMicroBar,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = Modifier.align(Alignment.TopCenter),
		) {
			TopMicroInfoBar(
				uiState = uiState,
				timeText = hudClockText,
				batteryPercent = hudBatteryPercent,
			)
		}

		AnimatedVisibility(
			visible = showStatusHud,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = Modifier
				.align(Alignment.TopCenter)
				.statusBarsPadding(),
		) {
			val hudTopOffset by animateDpAsState(
				targetValue = when {
					showHud && uiState.scrubberEdge == ReaderScrubberEdge.TOP -> 124.dp
					showHud -> 68.dp
					uiState.isTopInfoStripEnabled -> 26.dp
					else -> 6.dp
				},
				label = "minimal_status_hud_offset",
			)
			ReaderMinimalStatusHud(
				uiState = uiState,
				controlsVisible = showHud,
				clockText = hudClockText,
				batteryPct = hudBatteryPercent,
				onClick = {
					if (showHud) {
						onToggleStatusHudPinned()
					} else {
						onShowHud()
					}
				},
				onLongClick = {
					if (!showHud) {
						onTempHideHud()
					}
				},
				modifier = Modifier
					.graphicsLayer { translationY = hudTopOffset.toPx() }
					.padding(horizontal = 16.dp),
			)
		}
	}
}

@Composable
internal fun TopMicroInfoBar(
	uiState: ReaderUiState,
	timeText: String,
	batteryPercent: Int?,
	modifier: Modifier = Modifier,
) {

	val chapterTotal = uiState.chapters.size.coerceAtLeast(1)
	val chapterIdx = remember(uiState.chapters, uiState.currentChapterId) {
		uiState.chapters.indexOfFirst { it.chapter.id == uiState.currentChapterId }
	}
	val chapterCurrent = (if (chapterIdx >= 0) chapterIdx + 1 else 1).coerceIn(1, chapterTotal)

	val pageTotal = if (uiState.isTextMode) {
		uiState.novelBlocks.size.coerceAtLeast(1)
	} else {
		(if (uiState.chapterLogicalCount > 0) uiState.chapterLogicalCount else uiState.chapterTotalPages)
			.coerceAtLeast(1)
	}
	val pageCurrent = if (uiState.isTextMode) {
		(uiState.novelCurrentBlockIndex + 1).coerceIn(1, pageTotal)
	} else {
		((uiState.currentPageIndex - uiState.chapterStartGlobalIndex) + 1).coerceIn(1, pageTotal)
	}
	val progressPercent = ((pageCurrent.toFloat() / pageTotal.toFloat()) * 100f)
		.toInt()
		.coerceIn(0, 100)

	val leftLabel = "Ch. $chapterCurrent/$chapterTotal  Pg. $pageCurrent/$pageTotal  $progressPercent%"
	val rightLabel = if (batteryPercent != null) "$batteryPercent%  $timeText" else timeText
	val stripTextStyle = remember {
		TextStyle(
			fontSize = 11.sp,
			fontWeight = FontWeight.Medium,
			color = Color.White.copy(alpha = 0.90f),
			shadow = Shadow(color = Color.Black.copy(alpha = 0.85f), blurRadius = 3f),
		)
	}

	Row(
		modifier = modifier
			.fillMaxWidth()
			.background(Color.Black.copy(alpha = 0.45f))
			.statusBarsPadding()
			.padding(horizontal = 10.dp, vertical = 2.dp),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(
			text = leftLabel,
			style = stripTextStyle,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f, fill = false),
		)
		Spacer(modifier = Modifier.width(8.dp))
		Text(
			text = rightLabel,
			style = stripTextStyle,
			maxLines = 1,
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReaderMinimalStatusHud(
	uiState: ReaderUiState,
	controlsVisible: Boolean,
	clockText: String,
	batteryPct: Int?,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
	modifier: Modifier = Modifier,
) {

	val pageLabel = remember(
		uiState.isTextMode,
		uiState.novelCurrentBlockIndex,
		uiState.novelBlocks.size,
		uiState.currentPageIndex,
		uiState.chapterStartGlobalIndex,
		uiState.chapterTotalPages,
		uiState.pages.size,
	) {
		if (uiState.isTextMode) {
			val total = uiState.novelBlocks.size.coerceAtLeast(1)
			val cur = (uiState.novelCurrentBlockIndex + 1).coerceIn(1, total)
			"$cur/$total"
		} else if (uiState.chapterTotalPages > 0) {
			val localPage = (uiState.currentPageIndex - uiState.chapterStartGlobalIndex + 1)
				.coerceIn(1, uiState.chapterTotalPages)
			"Page $localPage / ${uiState.chapterTotalPages}"
		} else if (uiState.pages.isNotEmpty()) {
			"Page ${uiState.currentPageIndex + 1} / ${uiState.pages.size}"
		} else {
			""
		}
	}

	val engineBadge = remember(
		uiState.isTextMode,
		uiState.isNeuralUpscaleEnabled,
		uiState.hasReadyNeuralModel,
		uiState.shaderConfig,
		uiState.colorWarmth,
		uiState.colorFilter.isBookBackground,
	) {
		when {
			uiState.isTextMode -> null
			uiState.isNeuralUpscaleEnabled && uiState.hasReadyNeuralModel -> "NPU 2x"
			uiState.shaderConfig.isActive -> uiState.shaderConfig.preset.label
			uiState.colorWarmth > 0.05f || uiState.colorFilter.isBookBackground -> "Warm"
			else -> null
		}
	}

	val pillShape = NemuriTheme.shapes.pillOrSquare
	val parts = buildList {
		if (clockText.isNotEmpty()) add(clockText)
		if (batteryPct != null) add("$batteryPct%")
		if (pageLabel.isNotEmpty()) add(pageLabel)
	}
	Surface(
		color = NemuriTheme.colors.dock.copy(alpha = 0.78f),
		shape = pillShape,
		border = BorderStroke(
			1.dp,
			if (uiState.isStatusHudPinned && controlsVisible) {
				MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
			} else {
				NemuriTheme.colors.border.copy(alpha = 0.7f)
			},
		),
		modifier = modifier
			.height(26.dp)
			.clip(pillShape)
			.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Text(
				text = parts.joinToString(" • "),
				style = MaterialTheme.typography.labelSmall,
				fontWeight = FontWeight.Medium,
				color = NemuriTheme.colors.textPrimary,
				maxLines = 1,
			)
			if (engineBadge != null) {
				Text(
					text = engineBadge,
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = MaterialTheme.colorScheme.primary,
					maxLines = 1,
				)
			}
			if (controlsVisible && uiState.isStatusHudPinned) {
				Icon(
					imageVector = Icons.Default.PushPin,
					contentDescription = "Pinned",
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(12.dp),
				)
			}
		}
	}
}

internal enum class TapZoneAction {
	PREV,
	NEXT,
	TOGGLE_HUD,
}

@Composable
internal fun TapZoneFlashOverlay(
	mode: ReaderTapZoneMode,
	isRtl: Boolean,
	isWebtoon: Boolean,
	modifier: Modifier = Modifier,
) {
	val flip = isRtl && !isWebtoon
	val leftLabel = if (flip) "NEXT" else "PREV"
	val rightLabel = if (flip) "PREV" else "NEXT"
	val prevColor = NemuriTheme.colors.cyan
	val nextColor = MaterialTheme.colorScheme.primary
	val menuColor = NemuriTheme.colors.surfaceElevated
	val leftColor = if (flip) nextColor else prevColor
	val rightColor = if (flip) prevColor else nextColor

	Box(modifier = modifier) {
		androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
			val w = size.width
			val h = size.height
			when (mode) {
				ReaderTapZoneMode.DEFAULT -> {
					drawRect(leftColor.copy(alpha = 0.24f), Offset.Zero, androidx.compose.ui.geometry.Size(w * 0.33f, h))
					drawRect(menuColor.copy(alpha = 0.26f), Offset(w * 0.33f, 0f), androidx.compose.ui.geometry.Size(w * 0.34f, h))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(w * 0.67f, 0f), androidx.compose.ui.geometry.Size(w * 0.33f, h))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.33f, 0f), Offset(w * 0.33f, h), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.67f, 0f), Offset(w * 0.67f, h), 2f)
				}
				ReaderTapZoneMode.L_SHAPED -> {
					drawRect(leftColor.copy(alpha = 0.24f), Offset.Zero, androidx.compose.ui.geometry.Size(w, h * 0.25f))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(0f, h * 0.75f), androidx.compose.ui.geometry.Size(w, h * 0.25f))
					drawRect(leftColor.copy(alpha = 0.20f), Offset(0f, h * 0.25f), androidx.compose.ui.geometry.Size(w * 0.33f, h * 0.50f))
					drawRect(menuColor.copy(alpha = 0.26f), Offset(w * 0.33f, h * 0.25f), androidx.compose.ui.geometry.Size(w * 0.34f, h * 0.50f))
					drawRect(rightColor.copy(alpha = 0.20f), Offset(w * 0.67f, h * 0.25f), androidx.compose.ui.geometry.Size(w * 0.33f, h * 0.50f))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.33f, h * 0.25f), Offset(w * 0.33f, h * 0.75f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.67f, h * 0.25f), Offset(w * 0.67f, h * 0.75f), 2f)
				}
				ReaderTapZoneMode.KINDLE -> {
					drawRect(menuColor.copy(alpha = 0.28f), Offset.Zero, androidx.compose.ui.geometry.Size(w, h * 0.18f))
					drawRect(leftColor.copy(alpha = 0.24f), Offset(0f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.24f, h * 0.82f))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(w * 0.24f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.82f))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, h * 0.18f), Offset(w, h * 0.18f), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.24f, h * 0.18f), Offset(w * 0.24f, h), 2f)
				}
				ReaderTapZoneMode.EDGE_ONLY -> {
					drawRect(leftColor.copy(alpha = 0.24f), Offset.Zero, androidx.compose.ui.geometry.Size(w * 0.16f, h))
					drawRect(menuColor.copy(alpha = 0.24f), Offset(w * 0.16f, 0f), androidx.compose.ui.geometry.Size(w * 0.68f, h))
					drawRect(rightColor.copy(alpha = 0.24f), Offset(w * 0.84f, 0f), androidx.compose.ui.geometry.Size(w * 0.16f, h))
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.16f, 0f), Offset(w * 0.16f, h), 2f)
					drawLine(Color.White.copy(alpha = 0.45f), Offset(w * 0.84f, 0f), Offset(w * 0.84f, h), 2f)
				}
			}
		}

		Surface(
			color = NemuriTheme.colors.dock.copy(alpha = 0.90f),
			shape = NemuriTheme.pillShape(),
			border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.65f)),
			modifier = Modifier
				.align(Alignment.Center)
				.padding(horizontal = 20.dp),
		) {
			Text(
				text = "${mode.label.uppercase()} • $leftLabel  |  MENU  |  $rightLabel",
				style = MaterialTheme.typography.labelLarge,
				fontWeight = FontWeight.Bold,
				color = NemuriTheme.colors.textPrimary,
				modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
			)
		}
	}
}

internal fun resolveTapZoneAction(
	normX: Float,
	normY: Float,
	mode: ReaderTapZoneMode,
	isRtl: Boolean,
	isWebtoon: Boolean,
): TapZoneAction {
	val horizontalAction = when (mode) {
		ReaderTapZoneMode.DEFAULT -> when {
			normX < 0.33f -> -1
			normX > 0.67f -> 1
			else -> 0
		}

		ReaderTapZoneMode.L_SHAPED -> when {
			normY < 0.25f -> -1
			normY > 0.75f -> 1
			normX < 0.33f -> -1
			normX > 0.67f -> 1
			else -> 0
		}

		ReaderTapZoneMode.KINDLE -> when {
			normY < 0.18f -> 0
			normX < 0.24f -> -1
			else -> 1
		}

		ReaderTapZoneMode.EDGE_ONLY -> when {
			normX < 0.16f -> -1
			normX > 0.84f -> 1
			else -> 0
		}
	}
	if (horizontalAction == 0) return TapZoneAction.TOGGLE_HUD
	val flip = isRtl && !isWebtoon
	val effective = if (flip) -horizontalAction else horizontalAction
	return if (effective < 0) TapZoneAction.PREV else TapZoneAction.NEXT
}
