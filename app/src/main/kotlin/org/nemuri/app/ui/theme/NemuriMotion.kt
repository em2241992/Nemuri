package org.nemuri.app.ui.theme

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalNavAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

val LocalReducedMotion = staticCompositionLocalOf { false }

fun <T> nemuriSpatialSpring() = spring<T>(
	dampingRatio = 0.8f,
	stiffness = 380f,
)

fun <T> nemuriFastSpatialSpring() = spring<T>(
	dampingRatio = 0.78f,
	stiffness = 560f,
)

fun <T> nemuriEffectsSpring() = spring<T>(
	dampingRatio = Spring.DampingRatioNoBouncy,
	stiffness = 600f,
)

@Composable
fun rememberShouldReduceMotion(): Boolean {
	if (LocalInspectionMode.current) return false
	val context = LocalContext.current
	return remember(context) {
		val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
		val isPowerSave = powerManager?.isPowerSaveMode == true
		val animatorScale = runCatching {
			Settings.Global.getFloat(
				context.contentResolver,
				Settings.Global.ANIMATOR_DURATION_SCALE,
				1f,
			)
		}.getOrDefault(1f)
		isPowerSave || animatorScale == 0f
	}
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.nemuriSharedCover(
	key: String?,
	cornerRadiusDp: Dp,
): Modifier {
	if (key.isNullOrBlank() || LocalReducedMotion.current) {
		return this
	}
	val sharedScope = LocalSharedTransitionScope.current ?: return this
	val animatedScope = LocalNavAnimatedVisibilityScope.current ?: return this
	with(sharedScope) {
		val coverShape = NemuriTheme.shape(cornerRadiusDp)
		return this@nemuriSharedCover
			.sharedElement(
				sharedContentState = rememberSharedContentState(key = key),
				animatedVisibilityScope = animatedScope,
				clipInOverlayDuringTransition = OverlayClip(coverShape),
			)
			.clip(coverShape)
	}
}

fun Modifier.horizontalFadingEdge(
	fadeStart: Boolean = false,
	fadeEnd: Boolean = true,
	edgeWidth: Dp = 20.dp,
): Modifier = if (!fadeStart && !fadeEnd) {
	this
} else {
	this
		.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
		.drawWithContent {
			drawContent()
			val edgePx = edgeWidth.toPx().coerceAtMost(size.width * 0.45f)
			if (edgePx > 0f) {
				if (fadeStart) {
					drawRect(
						brush = Brush.horizontalGradient(
							colors = listOf(Color.Transparent, Color.Black),
							startX = 0f,
							endX = edgePx,
						),
						topLeft = Offset.Zero,
						size = Size(edgePx, size.height),
						blendMode = BlendMode.DstIn,
					)
				}
				if (fadeEnd) {
					drawRect(
						brush = Brush.horizontalGradient(
							colors = listOf(Color.Black, Color.Transparent),
							startX = size.width - edgePx,
							endX = size.width,
						),
						topLeft = Offset(size.width - edgePx, 0f),
						size = Size(edgePx, size.height),
						blendMode = BlendMode.DstIn,
					)
				}
			}
		}
}
