package org.nemuri.app.ui.components

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.nemuri.app.ui.theme.NemuriTheme
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin


/**
 * Crisp halftone-aware vector manga sample canvas comparing raw aged scan paper (#EAE6DF),
 * visible 4.dp halftone screentone dots (#4A4A4A), and soft JPEG-haze charcoal ink (#2C2C2C)
 * against the live 6-control GPU shader, Descreen, Ink Levels, Intensity, AMOLED Night, and Ambient Glow state.
 */
@Composable
internal fun ShaderSplitSampleCanvas(
	isEnhanced: Boolean,
	shaderConfig: ReaderShaderConfig,
	isWarmBedtimeActive: Boolean,
	isAmoledNightMode: Boolean,
	isNeuralUpscaleEnabled: Boolean,
	isAmbientGlowEnabled: Boolean,
	modifier: Modifier = Modifier,
) {
	Canvas(modifier = modifier) {
		val w = size.width
		val h = size.height
		val strength = shaderConfig.strength.coerceIn(0f, 1f)
		val activePreset = if (isEnhanced) shaderConfig.preset else ReaderShaderPreset.OFF
		val hasShader = isEnhanced && (activePreset != ReaderShaderPreset.OFF || isNeuralUpscaleEnabled)
		val levelsFactor = if (isEnhanced && shaderConfig.inkLevels) strength else 0f
		val descreenFactor = if (isEnhanced && shaderConfig.descreen) strength else 0f
		val amoled = isEnhanced && isAmoledNightMode
		val warm = isEnhanced && isWarmBedtimeActive && !amoled
		val shaderFactor = if (hasShader) strength else 0f

		val rawPaper = Color(0xFFEAE6DF)
		val rawInk = Color(0xFF2C2C2C)
		val rawTone = Color(0xFF4A4A4A)

		val paperBg = when {
			amoled -> Color(0xFF000000)
			warm -> lerp(rawPaper, Color(0xFFF3E7D2), 0.75f + 0.25f * levelsFactor)
			else -> lerp(rawPaper, Color(0xFFFFFFFF), levelsFactor)
		}
		val inkColor = when {
			amoled -> lerp(Color(0xFFDCE2EC), Color(0xFFFFFFFF), (0.35f + 0.65f * levelsFactor).coerceIn(0f, 1f))
			warm -> lerp(Color(0xFF2C221A), Color(0xFF140E0A), levelsFactor)
			else -> lerp(rawInk, Color(0xFF000000), maxOf(levelsFactor, shaderFactor * 0.45f))
		}
		val toneColor = when {
			amoled -> Color(0xFF323846)
			warm -> Color(0xFF5A493A)
			else -> lerp(rawTone, Color(0xFF262A30), levelsFactor * 0.65f)
		}

		// Paper sheet background
		drawRect(color = paperBg, size = size)

		val pad = w * 0.06f
		val panelW = w - pad * 2f
		val panelH = h - pad * 2f

		// Subtle interior edge-sampled ambient light halo when Ambient Canvas Glow is toggled ON
		if (isEnhanced && isAmbientGlowEnabled) {
			drawRect(
				brush = Brush.radialGradient(
					colors = listOf(
						Color.Transparent,
						if (amoled) Color(0xFF38BDF8).copy(alpha = 0.16f) else Color(0xFF64748B).copy(alpha = 0.16f),
					),
					center = Offset(w * 0.5f, h * 0.5f),
					radius = maxOf(w, h) * 0.65f,
				),
				topLeft = Offset.Zero,
				size = size,
			)
		}

		// Panel background sky gradient — Descreen smoothly converts halftone density into even continuous wash
		val skyBottomColor = if (amoled) {
			Color(0xFF1E222A).copy(alpha = 0.72f)
		} else {
			toneColor.copy(alpha = 0.11f + 0.14f * descreenFactor)
		}
		drawRect(
			brush = Brush.verticalGradient(
				colors = listOf(paperBg, skyBottomColor),
				startY = pad,
				endY = pad + panelH,
			),
			topLeft = Offset(pad, pad),
			size = Size(panelW, panelH),
		)

		// Dense 4.dp-pitch halftone screentone matrix in upper sky & banner gradient band
		val pitchPx = 4.dp.toPx().coerceAtLeast(6f)
		val baseDotRadius = 1.28.dp.toPx() * when (activePreset) {
			ReaderShaderPreset.ARTCNN -> 0.90f
			ReaderShaderPreset.FSR_1 -> 1.06f
			ReaderShaderPreset.SGSR_1 -> 1.02f
			else -> 1.0f
		}
		val dotRadius = baseDotRadius * (1f - 0.35f * descreenFactor)
		val baseDotAlpha = if (amoled) 0.48f else 0.42f
		val dotAlpha = (baseDotAlpha * (1f - 0.92f * descreenFactor)).coerceAtLeast(0f)
		if (dotAlpha > 0.015f) {
			var y = pad + pitchPx * 0.65f
			var rowIdx = 0
			while (y < pad + panelH * 0.46f) {
				val stagger = if (rowIdx % 2 == 1) pitchPx * 0.5f else 0f
				var x = pad + pitchPx * 0.65f + stagger
				while (x < pad + panelW - pitchPx * 0.45f) {
					val verticalFade = 1f - ((y - pad) / (panelH * 0.48f)).coerceIn(0f, 0.45f)
					drawCircle(
						color = toneColor.copy(alpha = dotAlpha * verticalFade),
						radius = dotRadius,
						center = Offset(x, y),
					)
					x += pitchPx
				}
				y += pitchPx
				rowIdx++
			}
		}

		// Edge haze factor: original scan exhibits JPEG/bilinear halo; active shaders strip haze cleanly
		val hazeAlpha = (0.24f * (1f - shaderFactor)).coerceAtLeast(0f)
		val lineScale = when (activePreset) {
			ReaderShaderPreset.ANIME4K -> 1f - 0.22f * shaderFactor
			ReaderShaderPreset.ARTCNN -> 1f - 0.32f * shaderFactor
			ReaderShaderPreset.FSR_1 -> 1f - 0.18f * shaderFactor
			ReaderShaderPreset.SGSR_1 -> 1f - 0.20f * shaderFactor
			ReaderShaderPreset.OFF -> if (isNeuralUpscaleEnabled && isEnhanced) 1f - 0.24f * shaderFactor else 1f
		}

		// Dramatic radial manga action speedlines
		val center = Offset(w * 0.50f, h * 0.48f)
		val rayCount = 36
		val speedLineStroke = (2.1.dp * lineScale).toPx()
		val speedLineAlpha = when (activePreset) {
			ReaderShaderPreset.ARTCNN -> 0.44f
			ReaderShaderPreset.FSR_1 -> 0.40f
			ReaderShaderPreset.SGSR_1 -> 0.41f
			ReaderShaderPreset.ANIME4K -> 0.36f
			ReaderShaderPreset.OFF -> 0.24f
		} + (0.14f * levelsFactor)
		for (i in 0 until rayCount) {
			val angle = (i * (360f / rayCount)) * (Math.PI / 180.0)
			val innerR = w * (if (i % 3 == 0) 0.22f else 0.30f)
			val outerR = maxOf(w, h) * 0.62f
			val sx = (center.x + (cos(angle) * innerR).toFloat()).coerceIn(pad, w - pad)
			val sy = (center.y + (sin(angle) * innerR).toFloat()).coerceIn(pad, h - pad)
			val ex = (center.x + (cos(angle) * outerR).toFloat()).coerceIn(pad, w - pad)
			val ey = (center.y + (sin(angle) * outerR).toFloat()).coerceIn(pad, h - pad)
			if (hazeAlpha > 0.02f) {
				drawLine(
					color = inkColor.copy(alpha = hazeAlpha * 0.45f),
					start = Offset(sx, sy),
					end = Offset(ex, ey),
					strokeWidth = speedLineStroke + 1.6.dp.toPx(),
					cap = StrokeCap.Round,
				)
			}
			drawLine(
				color = inkColor.copy(alpha = speedLineAlpha.coerceAtMost(0.9f)),
				start = Offset(sx, sy),
				end = Offset(ex, ey),
				strokeWidth = speedLineStroke,
				cap = StrokeCap.Round,
			)
		}

		// Celestial moon disc behind torii gate
		val moonCenter = Offset(w * 0.50f, h * 0.44f)
		val moonRadius = w * 0.22f
		val moonFill = when {
			amoled -> Color(0xFF1E222A)
			warm -> Color(0xFFFFF4DC)
			else -> lerp(Color(0xFFF0ECE4), Color.White, levelsFactor)
		}
		drawCircle(color = moonFill, radius = moonRadius, center = moonCenter)
		val ringStroke = (3.0.dp * lineScale).toPx()
		if (hazeAlpha > 0.02f) {
			drawCircle(
				color = inkColor.copy(alpha = hazeAlpha),
				radius = moonRadius,
				center = moonCenter,
				style = Stroke(width = ringStroke + 2.0.dp.toPx()),
			)
		}
		drawCircle(
			color = inkColor,
			radius = moonRadius,
			center = moonCenter,
			style = Stroke(width = ringStroke),
		)

		// Stylized Torii gate architectural ink silhouette
		val gateStroke = (6.4.dp * lineScale).toPx()
		val topBeamY = h * 0.46f
		val secondBeamY = h * 0.525f
		val baseY = h * 0.80f
		val gateSegments = listOf(
			Triple(Offset(w * 0.23f, topBeamY), Offset(w * 0.77f, topBeamY), gateStroke * 1.15f),
			Triple(Offset(w * 0.29f, secondBeamY), Offset(w * 0.71f, secondBeamY), gateStroke * 0.85f),
			Triple(Offset(w * 0.36f, topBeamY), Offset(w * 0.34f, baseY), gateStroke),
			Triple(Offset(w * 0.64f, topBeamY), Offset(w * 0.66f, baseY), gateStroke),
		)
		gateSegments.forEach { (start, end, strokeW) ->
			if (hazeAlpha > 0.02f) {
				drawLine(
					color = inkColor.copy(alpha = hazeAlpha),
					start = start,
					end = end,
					strokeWidth = strokeW + 2.4.dp.toPx(),
					cap = StrokeCap.Round,
				)
			}
			drawLine(
				color = inkColor,
				start = start,
				end = end,
				strokeWidth = strokeW,
				cap = StrokeCap.Round,
			)
		}

		// Sweeping diagonal slash arc for contour edge inspection
		val slashPath = Path().apply {
			moveTo(w * 0.14f, h * 0.76f)
			quadraticTo(w * 0.48f, h * 0.56f, w * 0.86f, h * 0.26f)
		}
		val slashWidth = (4.6.dp * lineScale).toPx()
		val slashColor = when {
			hasShader -> Color(0xFF5CE1E6)
			amoled -> Color(0xFF38BDF8)
			else -> Color(0xFF7CA4AB)
		}
		if (hazeAlpha > 0.02f) {
			drawPath(
				path = slashPath,
				color = slashColor.copy(alpha = hazeAlpha * 1.1f),
				style = Stroke(width = slashWidth + 2.5.dp.toPx(), cap = StrokeCap.Round),
			)
		}
		drawPath(
			path = slashPath,
			color = slashColor,
			style = Stroke(width = slashWidth, cap = StrokeCap.Round),
		)

		// Speech bubble in lower-left corner with Japanese-style vertical dialogue strokes
		val bubbleLeft = w * 0.12f
		val bubbleTop = h * 0.72f
		val bubbleW = w * 0.36f
		val bubbleH = h * 0.14f
		val bubbleStroke = (2.8.dp * lineScale).toPx()
		drawRoundRect(
			color = paperBg,
			topLeft = Offset(bubbleLeft, bubbleTop),
			size = Size(bubbleW, bubbleH),
			cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
		)
		if (hazeAlpha > 0.02f) {
			drawRoundRect(
				color = inkColor.copy(alpha = hazeAlpha),
				topLeft = Offset(bubbleLeft, bubbleTop),
				size = Size(bubbleW, bubbleH),
				cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
				style = Stroke(width = bubbleStroke + 1.8.dp.toPx()),
			)
		}
		drawRoundRect(
			color = inkColor,
			topLeft = Offset(bubbleLeft, bubbleTop),
			size = Size(bubbleW, bubbleH),
			cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
			style = Stroke(width = bubbleStroke),
		)
		val textLineW = (2.6.dp * lineScale).toPx()
		for (col in 0..3) {
			val tx = bubbleLeft + bubbleW * (0.22f + col * 0.18f)
			drawLine(
				color = inkColor,
				start = Offset(tx, bubbleTop + bubbleH * 0.24f),
				end = Offset(tx, bubbleTop + bubbleH * (if (col % 2 == 0) 0.76f else 0.62f)),
				strokeWidth = textLineW,
				cap = StrokeCap.Round,
			)
		}

		// Heavy manga frame stroke
		drawRect(
			color = inkColor,
			topLeft = Offset(pad, pad),
			size = Size(panelW, panelH),
			style = Stroke(width = (3.8.dp * lineScale).toPx()),
		)
	}
}
