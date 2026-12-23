package org.nemuri.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
fun NemuriLoadingState(
	message: String = "Loading…",
	modifier: Modifier = Modifier,
) {
	Box(
		modifier = modifier.fillMaxSize(),
		contentAlignment = Alignment.Center,
	) {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			CircularProgressIndicator(
				color = NemuriTheme.colors.cyan,
				strokeWidth = 3.dp,
				modifier = Modifier.size(34.dp),
			)
			Text(
				text = message,
				style = MaterialTheme.typography.labelSmall,
				color = NemuriTheme.colors.textMuted,
			)
		}
	}
}

@Composable
fun NemuriEmptyState(
	icon: ImageVector,
	title: String,
	subtitle: String,
	actionLabel: String? = null,
	onAction: (() -> Unit)? = null,
	secondaryActionLabel: String? = null,
	onSecondaryAction: (() -> Unit)? = null,
	modifier: Modifier = Modifier,
) {
	Box(
		modifier = modifier
			.fillMaxSize()
			.padding(32.dp),
		contentAlignment = Alignment.Center,
	) {
		Column(
			modifier = Modifier.widthIn(max = 320.dp),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Surface(
				color = NemuriTheme.colors.surfaceElevated,
				shape = NemuriTheme.shapes.pillOrSquare,
				border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.25f)),
				modifier = Modifier.size(64.dp),
			) {
				Box(contentAlignment = Alignment.Center) {
					Icon(
						imageVector = icon,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan.copy(alpha = 0.85f),
						modifier = Modifier.size(30.dp),
					)
				}
			}
			Spacer(modifier = Modifier.height(4.dp))
			Text(
				text = title,
				style = MaterialTheme.typography.titleMedium,
				color = NemuriTheme.colors.textPrimary,
				textAlign = TextAlign.Center,
			)
			Text(
				text = subtitle,
				style = MaterialTheme.typography.bodyMedium,
				color = NemuriTheme.colors.textMuted,
				textAlign = TextAlign.Center,
			)
			if (actionLabel != null && onAction != null) {
				Spacer(modifier = Modifier.height(8.dp))
				Button(
					onClick = onAction,
					colors = ButtonDefaults.buttonColors(
						containerColor = NemuriTheme.colors.cyan,
						contentColor = NemuriTheme.colors.onCyan,
					),
					shape = NemuriTheme.shape(12.dp),
				) {
					Text(actionLabel)
				}
			}
			if (secondaryActionLabel != null && onSecondaryAction != null) {
				androidx.compose.material3.OutlinedButton(
					onClick = onSecondaryAction,
					shape = NemuriTheme.shape(12.dp),
				) {
					Text(secondaryActionLabel, color = NemuriTheme.colors.cyan)
				}
			}
		}
	}
}

@Composable
fun NemuriErrorState(
	message: String,
	retryLabel: String = "Retry",
	onRetry: (() -> Unit)? = null,
	modifier: Modifier = Modifier,
) {
	NemuriEmptyState(
		icon = Icons.Default.ErrorOutline,
		title = "Something went wrong",
		subtitle = message,
		actionLabel = if (onRetry != null) retryLabel else null,
		onAction = onRetry,
		modifier = modifier,
	)
}

@Composable
private fun rememberNemuriShimmerAlphaState(): androidx.compose.runtime.State<Float>? {
	if (org.nemuri.app.ui.theme.LocalReducedMotion.current) return null
	val transition = rememberInfiniteTransition(label = "nemuri_shimmer")
	return transition.animateFloat(
		initialValue = 0.35f,
		targetValue = 0.72f,
		animationSpec = infiniteRepeatable(
			animation = tween(durationMillis = 850, easing = LinearEasing),
			repeatMode = RepeatMode.Reverse,
		),
		label = "nemuri_shimmer_alpha",
	)
}

private fun Modifier.nemuriShimmerBackground(
	alphaState: androidx.compose.runtime.State<Float>?,
	baseColor: androidx.compose.ui.graphics.Color,
	staticAlpha: Float = 0.45f,
): Modifier = drawBehind {
	val alpha = alphaState?.value ?: staticAlpha
	val brush = if (alphaState != null) {
		Brush.horizontalGradient(
			colors = listOf(
				baseColor.copy(alpha = alpha),
				baseColor.copy(alpha = (alpha + 0.18f).coerceAtMost(0.95f)),
				baseColor.copy(alpha = alpha),
			),
		)
	} else {
		SolidColor(baseColor.copy(alpha = staticAlpha))
	}
	drawRect(brush = brush)
}

@Deprecated("Prefer draw-phase shimmer modifier to avoid per-frame recomposition")
@Composable
fun rememberNemuriShimmerBrush(): Brush {
	val transition = rememberInfiniteTransition(label = "nemuri_shimmer")
	val alpha by transition.animateFloat(
		initialValue = 0.35f,
		targetValue = 0.72f,
		animationSpec = infiniteRepeatable(
			animation = tween(durationMillis = 850, easing = LinearEasing),
			repeatMode = RepeatMode.Reverse,
		),
		label = "nemuri_shimmer_alpha",
	)
	val base = NemuriTheme.colors.surfaceElevated
	return Brush.horizontalGradient(
		colors = listOf(
			base.copy(alpha = alpha),
			base.copy(alpha = (alpha + 0.18f).coerceAtMost(0.95f)),
			base.copy(alpha = alpha),
		),
	)
}

@Composable
fun NemuriGridSkeleton(
	columns: Int = 3,
	rows: Int = 4,
	animated: Boolean = true,
	modifier: Modifier = Modifier,
) {
	val cols = columns.coerceIn(2, 6)
	val alphaState = if (animated) rememberNemuriShimmerAlphaState() else null
	val baseColor = NemuriTheme.colors.surfaceElevated
	val cardShape = NemuriTheme.shapes.tileShape
	Column(
		modifier = modifier
			.fillMaxSize()
			.padding(horizontal = 16.dp, vertical = 10.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		repeat(rows) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				repeat(cols) {
					Box(
						modifier = Modifier
							.weight(1f)
							.aspectRatio(0.67f)
							.clip(cardShape)
							.nemuriShimmerBackground(alphaState, baseColor),
					)
				}
			}
		}
	}
}

@Composable
fun NemuriListSkeleton(
	rows: Int = 6,
	animated: Boolean = true,
	modifier: Modifier = Modifier,
) {
	val alphaState = if (animated) rememberNemuriShimmerAlphaState() else null
	val baseColor = NemuriTheme.colors.surfaceElevated
	val cardShape = NemuriTheme.shape(14.dp)
	val thumbShape = NemuriTheme.shape(10.dp)
	val lineShape = NemuriTheme.shapes.pillOrSquare
	Column(
		modifier = modifier
			.fillMaxSize()
			.padding(horizontal = 16.dp, vertical = 10.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		repeat(rows) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.clip(cardShape)
					.background(NemuriTheme.colors.card.copy(alpha = 0.65f))
					.padding(10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Box(
					modifier = Modifier
						.size(width = 52.dp, height = 74.dp)
						.clip(thumbShape)
						.nemuriShimmerBackground(alphaState, baseColor),
				)
				Column(
					modifier = Modifier.weight(1f),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Box(
						modifier = Modifier
							.fillMaxWidth(0.72f)
							.height(14.dp)
							.clip(lineShape)
							.nemuriShimmerBackground(alphaState, baseColor),
					)
					Box(
						modifier = Modifier
							.fillMaxWidth(0.48f)
							.height(11.dp)
							.clip(lineShape)
							.nemuriShimmerBackground(alphaState, baseColor),
					)
					Box(
						modifier = Modifier
							.fillMaxWidth(0.32f)
							.height(10.dp)
							.clip(lineShape)
							.nemuriShimmerBackground(alphaState, baseColor),
					)
				}
			}
		}
	}
}
