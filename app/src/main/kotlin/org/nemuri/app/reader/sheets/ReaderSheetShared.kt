package org.nemuri.app.reader.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.nemuri.app.ui.theme.NemuriTheme

@Composable
internal fun ReaderInlineSwitchRow(
	title: String,
	subtitle: String,
	checked: Boolean,
	enabled: Boolean = true,
	onCheckedChange: (Boolean) -> Unit,
) {
	Row(
		modifier = Modifier.fillMaxWidth(),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
			Text(
				text = title,
				style = MaterialTheme.typography.bodyMedium,
				color = if (enabled) NemuriTheme.colors.textPrimary else NemuriTheme.colors.textDim,
			)
			Text(
				text = subtitle,
				style = MaterialTheme.typography.labelSmall,
				color = NemuriTheme.colors.textMuted,
			)
		}
		Switch(
			checked = checked,
			onCheckedChange = onCheckedChange,
			enabled = enabled,
			colors = SwitchDefaults.colors(
				checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
				checkedTrackColor = MaterialTheme.colorScheme.primary,
			),
		)
	}
}

@Composable
internal fun ReaderCompactChoiceRow(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val choiceShape = NemuriTheme.shape(10.dp)
	Surface(
		color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else NemuriTheme.colors.surfaceElevated,
		shape = choiceShape,
		border = BorderStroke(
			1.dp,
			if (selected) MaterialTheme.colorScheme.primary else NemuriTheme.colors.border,
		),
		modifier = Modifier
			.fillMaxWidth()
			.clip(choiceShape)
			.clickable(onClick = onClick),
	) {
		Row(
			modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.SpaceBetween,
		) {
			Text(
				text = label,
				style = MaterialTheme.typography.bodySmall,
				fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
				color = if (selected) MaterialTheme.colorScheme.primary else NemuriTheme.colors.textPrimary,
				modifier = Modifier.weight(1f),
			)
			if (selected) {
				Icon(
					imageVector = Icons.Default.Check,
					contentDescription = null,
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(16.dp),
				)
			}
		}
	}
}

@Composable
internal fun ReaderQuickActionTile(
	icon: ImageVector,
	label: String,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	subtitle: String? = null,
	highlighted: Boolean = false,
	highlightTint: Color = MaterialTheme.colorScheme.primary,
	enabled: Boolean = true,
) {
	val tileShape = NemuriTheme.shape(12.dp)
	Surface(
		color = when {
			!enabled -> NemuriTheme.colors.surfaceElevated.copy(alpha = 0.45f)
			highlighted -> highlightTint.copy(alpha = 0.16f)
			else -> NemuriTheme.colors.surfaceElevated
		},
		shape = tileShape,
		border = BorderStroke(
			width = if (highlighted) 1.5.dp else 1.dp,
			color = if (highlighted) highlightTint else NemuriTheme.colors.border,
		),
		modifier = modifier
			.clip(tileShape)
			.clickable(enabled = enabled, onClick = onClick),
	) {
		Column(
			modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Icon(
				imageVector = icon,
				contentDescription = label,
				tint = when {
					!enabled -> NemuriTheme.colors.textDim
					highlighted -> highlightTint
					else -> MaterialTheme.colorScheme.primary
				},
				modifier = Modifier.size(20.dp),
			)
			Text(
				text = label,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = if (highlighted) FontWeight.Bold else FontWeight.SemiBold,
				color = when {
					!enabled -> NemuriTheme.colors.textDim
					highlighted -> highlightTint
					else -> NemuriTheme.colors.textPrimary
				},
				textAlign = TextAlign.Center,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (!subtitle.isNullOrBlank()) {
				Text(
					text = subtitle,
					style = MaterialTheme.typography.labelSmall,
					fontSize = 9.5.sp,
					color = NemuriTheme.colors.textMuted,
					textAlign = TextAlign.Center,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
	}
}

@Composable
internal fun ReaderModeDiagramCanvas(
	mode: ReaderMode,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val primary = if (selected) MaterialTheme.colorScheme.primary else NemuriTheme.colors.textSecondary
	val frame = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else NemuriTheme.colors.border
	Canvas(modifier = modifier) {
		val stroke = Stroke(width = 1.4.dp.toPx())
		val arrowStroke = 1.8.dp.toPx()
		when (mode) {
			ReaderMode.STANDARD, ReaderMode.REVERSED -> {
				val pageW = size.width * 0.42f
				val pageH = size.height * 0.84f
				val top = (size.height - pageH) * 0.5f
				drawRoundRect(
					color = frame,
					topLeft = Offset(size.width * 0.06f, top),
					size = ComposeSize(pageW, pageH),
					cornerRadius = CornerRadius(3.dp.toPx()),
					style = stroke,
				)
				drawRoundRect(
					color = frame,
					topLeft = Offset(size.width * 0.52f, top),
					size = ComposeSize(pageW, pageH),
					cornerRadius = CornerRadius(3.dp.toPx()),
					style = stroke,
				)
				val cy = size.height * 0.5f
				val startX = if (mode == ReaderMode.STANDARD) size.width * 0.24f else size.width * 0.76f
				val endX = if (mode == ReaderMode.STANDARD) size.width * 0.76f else size.width * 0.24f
				drawLine(primary, Offset(startX, cy), Offset(endX, cy), strokeWidth = arrowStroke, cap = StrokeCap.Round)
				val dir = if (mode == ReaderMode.STANDARD) -1f else 1f
				val head = 4.dp.toPx()
				drawLine(primary, Offset(endX, cy), Offset(endX + dir * head, cy - head * 0.8f), strokeWidth = arrowStroke, cap = StrokeCap.Round)
				drawLine(primary, Offset(endX, cy), Offset(endX + dir * head, cy + head * 0.8f), strokeWidth = arrowStroke, cap = StrokeCap.Round)
			}
			ReaderMode.VERTICAL -> {
				val w = size.width * 0.62f
				val left = (size.width - w) * 0.5f
				val h = size.height * 0.40f
				drawRoundRect(frame, Offset(left, size.height * 0.06f), ComposeSize(w, h), CornerRadius(3.dp.toPx()), stroke)
				drawRoundRect(frame, Offset(left, size.height * 0.54f), ComposeSize(w, h), CornerRadius(3.dp.toPx()), stroke)
				val cx = size.width * 0.5f
				val startY = size.height * 0.24f
				val endY = size.height * 0.76f
				drawLine(primary, Offset(cx, startY), Offset(cx, endY), strokeWidth = arrowStroke, cap = StrokeCap.Round)
				val head = 3.8.dp.toPx()
				drawLine(primary, Offset(cx, endY), Offset(cx - head, endY - head), strokeWidth = arrowStroke, cap = StrokeCap.Round)
				drawLine(primary, Offset(cx, endY), Offset(cx + head, endY - head), strokeWidth = arrowStroke, cap = StrokeCap.Round)
			}
			ReaderMode.WEBTOON -> {
				val w = size.width * 0.62f
				val left = (size.width - w) * 0.5f
				drawRoundRect(
					color = frame,
					topLeft = Offset(left, size.height * 0.06f),
					size = ComposeSize(w, size.height * 0.88f),
					cornerRadius = CornerRadius(3.dp.toPx()),
					style = stroke,
				)
				drawLine(frame, Offset(left, size.height * 0.36f), Offset(left + w, size.height * 0.36f), strokeWidth = 1.dp.toPx())
				drawLine(frame, Offset(left, size.height * 0.66f), Offset(left + w, size.height * 0.66f), strokeWidth = 1.dp.toPx())
				val cx = size.width * 0.5f
				val startY = size.height * 0.22f
				val endY = size.height * 0.80f
				drawLine(primary, Offset(cx, startY), Offset(cx, endY), strokeWidth = arrowStroke, cap = StrokeCap.Round)
				val head = 3.8.dp.toPx()
				drawLine(primary, Offset(cx, endY), Offset(cx - head, endY - head), strokeWidth = arrowStroke, cap = StrokeCap.Round)
				drawLine(primary, Offset(cx, endY), Offset(cx + head, endY - head), strokeWidth = arrowStroke, cap = StrokeCap.Round)
			}
		}
	}
}

@Composable
internal fun TapZoneDiagramCanvas(
	mode: ReaderTapZoneMode,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val prevCol = NemuriTheme.colors.amber.copy(alpha = if (selected) 0.48f else 0.28f)
	val nextCol = MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 0.52f else 0.30f)
	val hudCol = NemuriTheme.colors.textMuted.copy(alpha = 0.22f)
	val borderCol = if (selected) MaterialTheme.colorScheme.primary else NemuriTheme.colors.border
	Canvas(modifier = modifier) {
		val w = size.width
		val h = size.height
		when (mode) {
			ReaderTapZoneMode.DEFAULT -> {
				drawRect(prevCol, Offset(0f, 0f), ComposeSize(w * 0.33f, h))
				drawRect(hudCol, Offset(w * 0.33f, 0f), ComposeSize(w * 0.34f, h))
				drawRect(nextCol, Offset(w * 0.67f, 0f), ComposeSize(w * 0.33f, h))
			}
			ReaderTapZoneMode.L_SHAPED -> {
				val prevPath = Path().apply {
					moveTo(0f, 0f)
					lineTo(w, 0f)
					lineTo(w, h * 0.25f)
					lineTo(w * 0.33f, h * 0.25f)
					lineTo(w * 0.33f, h * 0.75f)
					lineTo(0f, h * 0.75f)
					close()
				}
				drawPath(prevPath, prevCol)
				drawRect(hudCol, Offset(w * 0.33f, h * 0.25f), ComposeSize(w * 0.34f, h * 0.50f))
				val nextPath = Path().apply {
					moveTo(w * 0.67f, h * 0.25f)
					lineTo(w, h * 0.25f)
					lineTo(w, h)
					lineTo(0f, h)
					lineTo(0f, h * 0.75f)
					lineTo(w * 0.67f, h * 0.75f)
					close()
				}
				drawPath(nextPath, nextCol)
			}
			ReaderTapZoneMode.KINDLE -> {
				drawRect(hudCol, Offset(0f, 0f), ComposeSize(w, h * 0.20f))
				drawRect(prevCol, Offset(0f, h * 0.20f), ComposeSize(w * 0.26f, h * 0.80f))
				drawRect(nextCol, Offset(w * 0.26f, h * 0.20f), ComposeSize(w * 0.74f, h * 0.80f))
			}
			ReaderTapZoneMode.EDGE_ONLY -> {
				drawRect(prevCol, Offset(0f, 0f), ComposeSize(w * 0.18f, h))
				drawRect(hudCol, Offset(w * 0.18f, 0f), ComposeSize(w * 0.64f, h))
				drawRect(nextCol, Offset(w * 0.82f, 0f), ComposeSize(w * 0.18f, h))
			}
		}
		drawRoundRect(
			color = borderCol,
			topLeft = Offset.Zero,
			size = size,
			cornerRadius = CornerRadius(4.dp.toPx()),
			style = Stroke(width = 1.2.dp.toPx()),
		)
	}
}

@Composable
internal fun ScrubberEdgeDiagramCanvas(
	edge: ReaderScrubberEdge,
	selected: Boolean,
	modifier: Modifier = Modifier,
) {
	val accent = if (selected) MaterialTheme.colorScheme.primary else NemuriTheme.colors.textSecondary
	val frame = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else NemuriTheme.colors.border
	Canvas(modifier = modifier) {
		drawRoundRect(
			color = frame,
			topLeft = Offset.Zero,
			size = size,
			cornerRadius = CornerRadius(4.dp.toPx()),
			style = Stroke(width = 1.2.dp.toPx()),
		)
		val pad = 4.dp.toPx()
		val thick = 3.2.dp.toPx()
		when (edge) {
			ReaderScrubberEdge.RIGHT -> drawLine(
				color = accent,
				start = Offset(size.width - pad, pad * 1.4f),
				end = Offset(size.width - pad, size.height - pad * 1.4f),
				strokeWidth = thick,
				cap = StrokeCap.Round,
			)
			ReaderScrubberEdge.LEFT -> drawLine(
				color = accent,
				start = Offset(pad, pad * 1.4f),
				end = Offset(pad, size.height - pad * 1.4f),
				strokeWidth = thick,
				cap = StrokeCap.Round,
			)
			ReaderScrubberEdge.BOTTOM -> drawLine(
				color = accent,
				start = Offset(pad * 1.4f, size.height - pad),
				end = Offset(size.width - pad * 1.4f, size.height - pad),
				strokeWidth = thick,
				cap = StrokeCap.Round,
			)
			ReaderScrubberEdge.TOP -> drawLine(
				color = accent,
				start = Offset(pad * 1.4f, pad),
				end = Offset(size.width - pad * 1.4f, pad),
				strokeWidth = thick,
				cap = StrokeCap.Round,
			)
		}
	}
}
