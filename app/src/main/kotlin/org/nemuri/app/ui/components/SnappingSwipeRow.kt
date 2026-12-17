package org.nemuri.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.nemuri.app.core.os.NemuriHaptics
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriSpatialSpring
import kotlin.math.abs

/**
 * Horizontal swipe wrapper with snapping spring-back and threshold haptics.
 * - Swipe Right (> 88dp) triggers [onSwipeRight] (e.g., Toggle Read / Clear Update)
 * - Swipe Left (< -88dp) triggers [onSwipeLeft] (e.g., Download)
 */
@Composable
fun SnappingSwipeRow(
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	rightLabel: String = "Read",
	rightIcon: ImageVector = Icons.Default.DoneAll,
	rightTint: Color = NemuriTheme.colors.cyan,
	onSwipeRight: (() -> Unit)? = null,
	leftLabel: String = "Download",
	leftIcon: ImageVector = Icons.Default.Download,
	leftTint: Color = NemuriTheme.colors.healthy,
	onSwipeLeft: (() -> Unit)? = null,
	content: @Composable () -> Unit,
) {
	val prefs = LocalLayoutStudioPrefs.current
	val active = enabled && prefs.isSwipeActionsEnabled && (onSwipeRight != null || onSwipeLeft != null)
	if (!active) {
		Box(modifier = modifier) {
			content()
		}
		return
	}

	val context = LocalContext.current
	val density = LocalDensity.current
	val scope = rememberCoroutineScope()
	val thresholdPx = with(density) { 84.dp.toPx() }
	val maxOffsetPx = with(density) { 126.dp.toPx() }
	val offsetX = remember { Animatable(0f) }
	var armedDirection by remember { mutableStateOf(0) }

	val latestOnSwipeRight by rememberUpdatedState(onSwipeRight)
	val latestOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
	val dragModifier = Modifier.pointerInput(onSwipeRight != null, onSwipeLeft != null) {
		detectHorizontalDragGestures(
			onDragStart = {
				armedDirection = 0
			},
			onDragCancel = {
				armedDirection = 0
				scope.launch {
					offsetX.animateTo(0f, nemuriSpatialSpring())
				}
			},
			onDragEnd = {
				val current = offsetX.value
				when {
					current >= thresholdPx -> latestOnSwipeRight?.invoke()
					current <= -thresholdPx -> latestOnSwipeLeft?.invoke()
				}
				armedDirection = 0
				scope.launch {
					offsetX.animateTo(0f, nemuriSpatialSpring())
				}
			},
			onHorizontalDrag = { change, dragAmount ->
				change.consume()
				val hasRight = latestOnSwipeRight != null
				val hasLeft = latestOnSwipeLeft != null
				val minTarget = if (hasLeft) -maxOffsetPx else 0f
				val maxTarget = if (hasRight) maxOffsetPx else 0f
				val target = (offsetX.value + dragAmount).coerceIn(minTarget, maxTarget)
				val nextDir = when {
					target >= thresholdPx && hasRight -> 1
					target <= -thresholdPx && hasLeft -> -1
					else -> 0
				}
				if (nextDir != 0 && nextDir != armedDirection) {
					NemuriHaptics.heavyClick(context)
				}
				armedDirection = nextDir
				scope.launch {
					offsetX.snapTo(target)
				}
			},
		)
	}

	val swipeVisualState by remember(thresholdPx) {
		derivedStateOf {
			val px = offsetX.value
			when {
				px > 2f -> (if (px >= thresholdPx) 2 else 1)
				px < -2f -> (if (-px >= thresholdPx) -2 else -1)
				else -> 0
			}
		}
	}

	Box(
		modifier = modifier.fillMaxWidth(),
		contentAlignment = Alignment.Center,
	) {
		if (swipeVisualState != 0) {
			val isRight = swipeVisualState > 0
			val accent = if (isRight) rightTint else leftTint
			val armed = abs(swipeVisualState) == 2
			Box(
				modifier = Modifier
					.matchParentSize()
					.padding(horizontal = 4.dp, vertical = 3.dp)
					.clip(NemuriTheme.shape(14.dp))
					.background(accent.copy(alpha = if (armed) 0.24f else 0.11f))
					.padding(horizontal = 18.dp),
				contentAlignment = if (isRight) Alignment.CenterStart else Alignment.CenterEnd,
			) {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					if (!isRight) {
						Text(
							text = leftLabel,
							style = MaterialTheme.typography.labelMedium,
							color = accent,
						)
					}
					Icon(
						imageVector = if (isRight) rightIcon else leftIcon,
						contentDescription = null,
						tint = accent,
						modifier = Modifier.size(18.dp),
					)
					if (isRight) {
						Spacer(modifier = Modifier.width(2.dp))
						Text(
							text = rightLabel,
							style = MaterialTheme.typography.labelMedium,
							color = accent,
						)
					}
				}
			}
		}

		Box(
			modifier = Modifier
				.graphicsLayer { translationX = offsetX.value }
				.then(dragModifier),
		) {
			content()
		}
	}
}
