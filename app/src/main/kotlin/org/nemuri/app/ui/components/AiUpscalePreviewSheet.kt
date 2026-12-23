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
import androidx.compose.material3.Slider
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

private enum class AiUpscalePreviewPreset(
	val title: String,
	val shortBadge: String,
	val subtitle: String,
) {
	OFF(
		title = "Off (Original)",
		shortBadge = "Original",
		subtitle = "Native decode",
	),
	FAST_ANIME4K(
		title = "1.5x Fast Anime4K",
		shortBadge = "1.5x Fast Anime4K",
		subtitle = "Crisp GPU shader",
	),
	HQ_LINE_ART(
		title = "2.0x HQ Line-Art",
		shortBadge = "2.0x HQ Line-Art",
		subtitle = "ArtCNN + Neural",
	),
	BEDTIME_WARM(
		title = "Bedtime Warm Contrast",
		shortBadge = "Bedtime Warm",
		subtitle = "Warm ink + glare guard",
	),
}

/**
 * Reusable live interactive split-preview frame comparing Original (left) vs live enhanced GPU shader /
 * Neural 2x / Warm output (right) with a draggable cyan divider handle.
 */
@Composable
fun InlineAiUpscaleSplitPreview(
	shaderConfig: ReaderShaderConfig,
	isNeuralUpscaleEnabled: Boolean,
	isWarmBedtimeActive: Boolean = false,
	isAmoledNightMode: Boolean = false,
	isAmbientGlowEnabled: Boolean = false,
	activeDelegateBadge: String = "GPU",
	previewUri: Uri? = null,
	enhancedPreviewUri: Uri? = null,
	previewModel: Any? = null,
	aspectRatioValue: Float = 0.84f,
	onExpandClick: (() -> Unit)? = null,
	modifier: Modifier = Modifier,
) {
	val rightBadgeLabel = remember(
		shaderConfig,
		isNeuralUpscaleEnabled,
		isWarmBedtimeActive,
		isAmoledNightMode,
		isAmbientGlowEnabled,
		activeDelegateBadge,
	) {
		buildRightBadgeLabel(
			shaderConfig = shaderConfig,
			isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
			isWarmBedtimeActive = isWarmBedtimeActive,
			isAmoledNightMode = isAmoledNightMode,
			isAmbientGlowEnabled = isAmbientGlowEnabled,
			delegateBadge = activeDelegateBadge,
		)
	}

	SplitWipePreviewFrame(
		shaderConfig = shaderConfig,
		isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
		isWarmBedtimeActive = isWarmBedtimeActive,
		isAmoledNightMode = isAmoledNightMode,
		isAmbientGlowEnabled = isAmbientGlowEnabled,
		rightBadgeLabel = rightBadgeLabel,
		previewUri = previewUri,
		enhancedPreviewUri = enhancedPreviewUri,
		previewModel = previewModel,
		aspectRatioValue = aspectRatioValue,
		onExpandClick = onExpandClick,
		modifier = modifier,
	)
}

@Composable
private fun SplitWipePreviewFrame(
	shaderConfig: ReaderShaderConfig,
	isNeuralUpscaleEnabled: Boolean,
	isWarmBedtimeActive: Boolean,
	isAmoledNightMode: Boolean,
	isAmbientGlowEnabled: Boolean,
	rightBadgeLabel: String,
	previewUri: Uri?,
	enhancedPreviewUri: Uri?,
	previewModel: Any?,
	aspectRatioValue: Float,
	onExpandClick: (() -> Unit)?,
	modifier: Modifier = Modifier,
) {
	val ext = NemuriTheme.colors
	val accentCyan = ext.cyan
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	val frameShape = NemuriTheme.shape(16.dp)
	val pillShape = NemuriTheme.pillShape()
	val handleShape = NemuriTheme.shapes.pillOrSquare

	var splitRatio by remember { mutableFloatStateOf(0.50f) }

	val rightColorFilter = remember(shaderConfig, isWarmBedtimeActive, isAmoledNightMode, isNeuralUpscaleEnabled) {
		buildPreviewColorFilter(
			shaderConfig = shaderConfig,
			isWarmBedtimeActive = isWarmBedtimeActive,
			isAmoledNightMode = isAmoledNightMode,
			isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
		)
	}
	val effectivePreviewConfig = remember(shaderConfig, enhancedPreviewUri) {
		if (enhancedPreviewUri != null && shaderConfig.preset != ReaderShaderPreset.OFF) {
			shaderConfig.copy(preset = ReaderShaderPreset.OFF)
		} else {
			shaderConfig
		}
	}
	val rightRenderEffect = remember(effectivePreviewConfig) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && effectivePreviewConfig.isActive) {
			UpscaleEffect.create(2.0f, effectivePreviewConfig)?.asComposeRenderEffect()
		} else {
			null
		}
	}

	val leftModel: Any? = previewUri ?: previewModel
	val rightModel: Any? = enhancedPreviewUri ?: previewUri ?: previewModel
	var frameWidthPx by remember { mutableFloatStateOf(1f) }
	val density = LocalDensity.current
	val context = LocalContext.current
	val leftRequest = remember(context, leftModel) {
		leftModel?.let { ImageRequest.Builder(context).data(it).build() }
	}
	val rightRequest = remember(context, rightModel, leftModel) {
		(rightModel ?: leftModel)?.let { ImageRequest.Builder(context).data(it).build() }
	}
	val glowContainerBg = if (isAmoledNightMode) Color(0xFF000000) else Color(0xFF0A0D13)

	Box(
		modifier = modifier
			.fillMaxWidth()
			.then(
				if (isAmbientGlowEnabled) {
					Modifier
						.drawBehind {
							val center = Offset(size.width / 2f, size.height / 2f)
							val radius = maxOf(size.width, size.height) * 0.78f
							drawCircle(
								brush = Brush.radialGradient(
									colors = listOf(
										accentCyan.copy(alpha = 0.30f),
										Color(0xFF94A3B8).copy(alpha = 0.14f),
										Color.Transparent,
									),
									center = center,
									radius = radius,
								),
								radius = radius,
								center = center,
							)
						}
						.padding(4.dp)
				} else {
					Modifier
				},
			),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(aspectRatioValue)
				.clip(frameShape)
				.background(glowContainerBg)
				.border(
					width = if (isAmbientGlowEnabled) 1.5.dp else 1.dp,
					color = if (isAmbientGlowEnabled) accentCyan.copy(alpha = 0.72f) else ext.border.copy(alpha = 0.85f),
					shape = frameShape,
				)
				.onSizeChanged { frameWidthPx = it.width.toFloat().coerceAtLeast(1f) }
				.pointerInput(Unit) {
					detectTapGestures { tapOffset ->
						splitRatio = (tapOffset.x / frameWidthPx).coerceIn(0.08f, 0.92f)
					}
				}
				.pointerInput(Unit) {
					detectHorizontalDragGestures { change, _ ->
						change.consume()
						splitRatio = (change.position.x / frameWidthPx).coerceIn(0.08f, 0.92f)
					}
				},
		) {
			if (leftRequest != null && rightRequest != null) {
				SubcomposeAsyncImage(
					model = leftRequest,
					contentDescription = "Original preview",
					contentScale = ContentScale.Crop,
					loading = {
						ShaderSplitSampleCanvas(
							isEnhanced = false,
							shaderConfig = shaderConfig,
							isWarmBedtimeActive = false,
							isAmoledNightMode = false,
							isNeuralUpscaleEnabled = false,
							isAmbientGlowEnabled = false,
							modifier = Modifier.fillMaxSize(),
						)
					},
					error = {
						ShaderSplitSampleCanvas(
							isEnhanced = false,
							shaderConfig = shaderConfig,
							isWarmBedtimeActive = false,
							isAmoledNightMode = false,
							isNeuralUpscaleEnabled = false,
							isAmbientGlowEnabled = false,
							modifier = Modifier.fillMaxSize(),
						)
					},
					modifier = Modifier
						.fillMaxSize()
						.drawWithContent {
							clipRect(left = 0f, top = 0f, right = size.width * splitRatio, bottom = size.height) {
								this@drawWithContent.drawContent()
							}
						},
				)
				SubcomposeAsyncImage(
					model = rightRequest,
					contentDescription = "Enhanced preview",
					contentScale = ContentScale.Crop,
					colorFilter = rightColorFilter,
					loading = {
						ShaderSplitSampleCanvas(
							isEnhanced = true,
							shaderConfig = shaderConfig,
							isWarmBedtimeActive = isWarmBedtimeActive,
							isAmoledNightMode = isAmoledNightMode,
							isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
							isAmbientGlowEnabled = isAmbientGlowEnabled,
							modifier = Modifier.fillMaxSize(),
						)
					},
					error = {
						ShaderSplitSampleCanvas(
							isEnhanced = true,
							shaderConfig = shaderConfig,
							isWarmBedtimeActive = isWarmBedtimeActive,
							isAmoledNightMode = isAmoledNightMode,
							isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
							isAmbientGlowEnabled = isAmbientGlowEnabled,
							modifier = Modifier.fillMaxSize(),
						)
					},
					modifier = Modifier
						.fillMaxSize()
						.drawWithContent {
							clipRect(left = size.width * splitRatio, top = 0f, right = size.width, bottom = size.height) {
								this@drawWithContent.drawContent()
							}
						}
						.graphicsLayer {
							if (rightRenderEffect != null) {
								renderEffect = rightRenderEffect
							}
						},
				)
			} else {
				ShaderSplitSampleCanvas(
					isEnhanced = false,
					shaderConfig = shaderConfig,
					isWarmBedtimeActive = false,
					isAmoledNightMode = false,
					isNeuralUpscaleEnabled = false,
					isAmbientGlowEnabled = false,
					modifier = Modifier
						.fillMaxSize()
						.drawWithContent {
							clipRect(left = 0f, top = 0f, right = size.width * splitRatio, bottom = size.height) {
								this@drawWithContent.drawContent()
							}
						},
				)
				ShaderSplitSampleCanvas(
					isEnhanced = true,
					shaderConfig = shaderConfig,
					isWarmBedtimeActive = isWarmBedtimeActive,
					isAmoledNightMode = isAmoledNightMode,
					isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
					isAmbientGlowEnabled = isAmbientGlowEnabled,
					modifier = Modifier
						.fillMaxSize()
						.drawWithContent {
							clipRect(left = size.width * splitRatio, top = 0f, right = size.width, bottom = size.height) {
								this@drawWithContent.drawContent()
							}
						},
				)
			}

			Surface(
				color = Color.Black.copy(alpha = 0.72f),
				shape = pillShape,
				border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
				modifier = Modifier
					.align(Alignment.TopStart)
					.padding(10.dp),
			) {
				Text(
					text = "Original",
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.SemiBold,
					color = Color.White,
					modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
				)
			}

			Surface(
				color = ext.dock.copy(alpha = 0.88f),
				shape = pillShape,
				border = BorderStroke(1.dp, accentCyan.copy(alpha = 0.65f)),
				modifier = Modifier
					.align(Alignment.TopEnd)
					.padding(10.dp),
			) {
				Text(
					text = rightBadgeLabel,
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = accentCyan,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
				)
			}

			if (onExpandClick != null) {
				Surface(
					color = Color.Black.copy(alpha = 0.72f),
					shape = pillShape,
					border = BorderStroke(1.dp, accentCyan.copy(alpha = 0.55f)),
					modifier = Modifier
						.align(Alignment.BottomEnd)
						.padding(10.dp)
						.clip(pillShape)
						.clickable(onClick = onExpandClick),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp),
					) {
						Icon(
							imageVector = Icons.Default.OpenInFull,
							contentDescription = "Expand split preview",
							tint = accentCyan,
							modifier = Modifier.size(13.dp),
						)
						Text(
							text = "Expand",
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = accentCyan,
						)
					}
				}
			}

			val handleXOffsetPx = (frameWidthPx * splitRatio).roundToInt()
			val halfHandlePx = with(density) { 18.dp.roundToPx() }
			val halfLinePx = with(density) { 1.dp.roundToPx() }

			Box(
				modifier = Modifier
					.offset { IntOffset(handleXOffsetPx - halfLinePx, 0) }
					.width(2.dp)
					.fillMaxHeight()
					.background(accentCyan),
			)

			Surface(
				color = accentCyan,
				shape = handleShape,
				shadowElevation = 8.dp,
				modifier = Modifier
					.align(Alignment.CenterStart)
					.offset { IntOffset(handleXOffsetPx - halfHandlePx, 0) }
					.size(36.dp),
			) {
				Box(contentAlignment = Alignment.Center) {
					Icon(
						imageVector = Icons.Default.SwapHoriz,
						contentDescription = "Drag left or right to compare Original vs Enhanced",
						tint = ext.onCyan,
						modifier = Modifier.size(20.dp),
					)
				}
			}
		}
	}
}

fun resolveComputeDelegateCapability(
	selected: NeuralAccelerator,
	activeDelegateLabel: String,
	isNeuralSupported: Boolean,
): Pair<String, String> {
	val status = resolveComputeDelegateStatus(
		selected = selected,
		activeDelegateLabel = activeDelegateLabel,
		isNeuralSupported = isNeuralSupported,
		socModel = resolveDeviceSocLabel(),
	)
	return status.shortBadge to status.capabilitySubtitle
}

@Composable
fun AiUpscalePreviewSheet(
	shaderConfig: ReaderShaderConfig,
	isNeuralUpscaleEnabled: Boolean,
	isNeuralUpscaleSupported: Boolean,
	neuralAccelerator: NeuralAccelerator,
	activeDelegateLabel: String = "",
	hasReadyNeuralModel: Boolean = false,
	isWarmBedtimeActive: Boolean = false,
	isAmoledNightMode: Boolean = false,
	isAmbientGlowEnabled: Boolean = false,
	previewUri: Uri? = null,
	enhancedPreviewUri: Uri? = null,
	previewModel: Any? = null,
	onSelectShaderPreset: (ReaderShaderPreset) -> Unit,
	onSetInkLevels: (Boolean) -> Unit = {},
	onSetDescreen: (Boolean) -> Unit = {},
	onSetShaderStrength: ((Float) -> Unit)? = null,
	onSetAmoledNightMode: ((Boolean) -> Unit)? = null,
	onSetAmbientGlowEnabled: ((Boolean) -> Unit)? = null,
	onSetNeuralUpscaleEnabled: (Boolean) -> Unit = {},
	onSelectNeuralAccelerator: (NeuralAccelerator) -> Unit,
	onApplyBedtimeWarmPreset: ((Boolean) -> Unit)? = null,
	onOpenUpscalingSettings: () -> Unit,
	onDismiss: () -> Unit,
) {
	val ext = NemuriTheme.colors
	val accentCyan = ext.cyan
	val sheetShape = NemuriTheme.shape(24.dp)
	val pillShape = NemuriTheme.pillShape()
	val cardShape = NemuriTheme.shape(12.dp)

	var lastNonOffPreset by remember { mutableStateOf(AiUpscalePreviewPreset.FAST_ANIME4K) }

	val activePreset = remember(shaderConfig, isNeuralUpscaleEnabled, isWarmBedtimeActive) {
		when {
			isWarmBedtimeActive -> AiUpscalePreviewPreset.BEDTIME_WARM
			shaderConfig.preset == ReaderShaderPreset.ARTCNN ||
				(isNeuralUpscaleEnabled && shaderConfig.preset != ReaderShaderPreset.ANIME4K) ->
				AiUpscalePreviewPreset.HQ_LINE_ART
			shaderConfig.preset == ReaderShaderPreset.ANIME4K || shaderConfig.isActive ->
				AiUpscalePreviewPreset.FAST_ANIME4K
			else -> AiUpscalePreviewPreset.OFF
		}
	}
	if (activePreset != AiUpscalePreviewPreset.OFF) {
		lastNonOffPreset = activePreset
	}
	val isUpscalingActive = activePreset != AiUpscalePreviewPreset.OFF ||
		shaderConfig.isActive ||
		isNeuralUpscaleEnabled ||
		isAmoledNightMode ||
		isAmbientGlowEnabled

	val socModel = remember { resolveDeviceSocLabel() }
	val delegateStatus = remember(neuralAccelerator, activeDelegateLabel, isNeuralUpscaleSupported, socModel) {
		resolveComputeDelegateStatus(
			selected = neuralAccelerator,
			activeDelegateLabel = activeDelegateLabel,
			isNeuralSupported = isNeuralUpscaleSupported,
			socModel = socModel,
		)
	}

	fun applyPreset(preset: AiUpscalePreviewPreset) {
		when (preset) {
			AiUpscalePreviewPreset.OFF -> {
				onSelectShaderPreset(ReaderShaderPreset.OFF)
				onSetDescreen(false)
				onSetInkLevels(false)
				if (isNeuralUpscaleEnabled) {
					onSetNeuralUpscaleEnabled(false)
				}
				onApplyBedtimeWarmPreset?.invoke(false)
			}

			AiUpscalePreviewPreset.FAST_ANIME4K -> {
				onApplyBedtimeWarmPreset?.invoke(false)
				if (UpscaleEffect.isSupported) {
					onSelectShaderPreset(ReaderShaderPreset.ANIME4K)
					onSetDescreen(false)
					onSetInkLevels(false)
				}
				if (isNeuralUpscaleEnabled) {
					onSetNeuralUpscaleEnabled(false)
				}
			}

			AiUpscalePreviewPreset.HQ_LINE_ART -> {
				onApplyBedtimeWarmPreset?.invoke(false)
				if (UpscaleEffect.isSupported) {
					onSelectShaderPreset(ReaderShaderPreset.ARTCNN)
					onSetDescreen(true)
					onSetInkLevels(true)
				}
				if (isNeuralUpscaleSupported && hasReadyNeuralModel && !isNeuralUpscaleEnabled) {
					onSetNeuralUpscaleEnabled(true)
				}
			}

			AiUpscalePreviewPreset.BEDTIME_WARM -> {
				if (isNeuralUpscaleEnabled) {
					onSetNeuralUpscaleEnabled(false)
				}
				if (onApplyBedtimeWarmPreset != null) {
					onApplyBedtimeWarmPreset(true)
				} else if (UpscaleEffect.isSupported) {
					onSelectShaderPreset(ReaderShaderPreset.FSR_1)
					onSetDescreen(false)
					onSetInkLevels(true)
				}
			}
		}
	}

	val rightBadgeLabel = remember(
		shaderConfig,
		isNeuralUpscaleEnabled,
		isWarmBedtimeActive,
		isAmoledNightMode,
		isAmbientGlowEnabled,
		delegateStatus.shortBadge,
	) {
		buildRightBadgeLabel(
			shaderConfig = shaderConfig,
			isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
			isWarmBedtimeActive = isWarmBedtimeActive,
			isAmoledNightMode = isAmoledNightMode,
			isAmbientGlowEnabled = isAmbientGlowEnabled,
			delegateBadge = delegateStatus.shortBadge,
		)
	}

	Dialog(
		onDismissRequest = onDismiss,
		properties = DialogProperties(
			usePlatformDefaultWidth = false,
			securePolicy = SecureFlagPolicy.SecureOff,
		),
	) {
		Surface(
			color = ext.sheet,
			shape = sheetShape,
			tonalElevation = 12.dp,
			shadowElevation = 24.dp,
			modifier = Modifier
				.fillMaxWidth(0.93f)
				.border(1.dp, accentCyan.copy(alpha = 0.28f), sheetShape),
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 18.dp, vertical = 16.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				// 1. Header: Left cyan ✨ + bold "AI upscaling preview"; right close button (✕)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(9.dp),
						modifier = Modifier.weight(1f),
					) {
						Icon(
							imageVector = Icons.Default.AutoAwesome,
							contentDescription = null,
							tint = accentCyan,
							modifier = Modifier.size(21.dp),
						)
						Text(
							text = "AI upscaling preview",
							style = MaterialTheme.typography.titleMedium,
							fontWeight = FontWeight.Bold,
							color = ext.textPrimary,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}

					Surface(
						color = ext.surfaceElevated,
						shape = pillShape,
						border = BorderStroke(1.dp, ext.border),
						modifier = Modifier
							.size(34.dp)
							.clip(pillShape)
							.clickable(onClick = onDismiss),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								imageVector = Icons.Default.Close,
								contentDescription = "Close AI upscaling preview",
								tint = ext.textPrimary,
								modifier = Modifier.size(17.dp),
							)
						}
					}
				}

				// 2. Interactive Split Preview Box (aspectRatio 0.84f)
				// 2. Interactive Split-Wipe Preview Frame (shared with inline preview)
				SplitWipePreviewFrame(
					shaderConfig = shaderConfig,
					isNeuralUpscaleEnabled = isNeuralUpscaleEnabled,
					isWarmBedtimeActive = isWarmBedtimeActive,
					isAmoledNightMode = isAmoledNightMode,
					isAmbientGlowEnabled = isAmbientGlowEnabled,
					rightBadgeLabel = rightBadgeLabel,
					previewUri = previewUri,
					enhancedPreviewUri = enhancedPreviewUri,
					previewModel = previewModel,
					aspectRatioValue = 0.84f,
					onExpandClick = null,
				)

				// 3. 2x2 Preset Grid
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					val presetRows = listOf(
						AiUpscalePreviewPreset.OFF to AiUpscalePreviewPreset.FAST_ANIME4K,
						AiUpscalePreviewPreset.HQ_LINE_ART to AiUpscalePreviewPreset.BEDTIME_WARM,
					)
					presetRows.forEach { (leftPreset, rightPreset) ->
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							listOf(leftPreset, rightPreset).forEach { preset ->
								val selected = activePreset == preset
								Surface(
									color = if (selected) ext.tealContainer else ext.surfaceElevated,
									shape = cardShape,
									border = BorderStroke(
										width = if (selected) 1.5.dp else 1.dp,
										color = if (selected) accentCyan else ext.border,
									),
									modifier = Modifier
										.weight(1f)
										.clip(cardShape)
										.clickable { applyPreset(preset) },
								) {
									Column(
										modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
										verticalArrangement = Arrangement.spacedBy(2.dp),
									) {
										Text(
											text = preset.title,
											style = MaterialTheme.typography.labelMedium,
											fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
											color = if (selected) accentCyan else ext.textPrimary,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
										Text(
											text = preset.subtitle,
											style = MaterialTheme.typography.labelSmall,
											fontSize = 10.5.sp,
											color = if (selected) accentCyan.copy(alpha = 0.85f) else ext.textMuted,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
									}
								}
							}
						}
					}
				}

				// 3b. Live Shader & Display Fine-Tuning (Descreen, Ink Levels, AMOLED, Glow, Intensity)
				Surface(
					color = ext.surfaceElevated.copy(alpha = 0.72f),
					shape = cardShape,
					border = BorderStroke(1.dp, ext.border),
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 11.dp, vertical = 9.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							PreviewToggleChip(
								label = "Descreen",
								selected = shaderConfig.descreen,
								enabled = UpscaleEffect.isSupported,
								onClick = { onSetDescreen(!shaderConfig.descreen) },
								modifier = Modifier.weight(1f),
							)
							PreviewToggleChip(
								label = "Levels",
								selected = shaderConfig.inkLevels,
								enabled = UpscaleEffect.isSupported,
								onClick = { onSetInkLevels(!shaderConfig.inkLevels) },
								modifier = Modifier.weight(1f),
							)
							if (onSetAmoledNightMode != null) {
								PreviewToggleChip(
									label = "AMOLED",
									selected = isAmoledNightMode,
									enabled = true,
									onClick = { onSetAmoledNightMode(!isAmoledNightMode) },
									modifier = Modifier.weight(1f),
								)
							}
							if (onSetAmbientGlowEnabled != null) {
								PreviewToggleChip(
									label = "Glow",
									selected = isAmbientGlowEnabled,
									enabled = true,
									onClick = { onSetAmbientGlowEnabled(!isAmbientGlowEnabled) },
									modifier = Modifier.weight(1f),
								)
							}
						}
						if (onSetShaderStrength != null) {
							Column {
								Text(
									text = "Enhancement Intensity (${(shaderConfig.strength * 100f).roundToInt()}%)",
									style = MaterialTheme.typography.labelMedium,
									color = ext.textPrimary,
								)
								Slider(
									value = shaderConfig.strength.coerceIn(0.3f, 1.0f),
									onValueChange = onSetShaderStrength,
									valueRange = 0.3f..1f,
									enabled = UpscaleEffect.isSupported && shaderConfig.isActive,
									colors = SliderDefaults.colors(
										thumbColor = accentCyan,
										activeTrackColor = accentCyan,
									),
								)
							}
						}
					}
				}

				// 4. Compute Delegate Selector (Header + Active pill + 4-pill row + real hardware capability subtitle)
				Surface(
					color = ext.surfaceElevated.copy(alpha = 0.72f),
					shape = cardShape,
					border = BorderStroke(1.dp, ext.border),
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.padding(11.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = "Compute delegate",
								style = MaterialTheme.typography.labelLarge,
								fontWeight = FontWeight.SemiBold,
								color = ext.textPrimary,
							)
							Surface(
								color = ext.tealContainer,
								shape = pillShape,
								border = BorderStroke(1.dp, accentCyan.copy(alpha = 0.55f)),
							) {
								Text(
									text = "Active: ${delegateStatus.shortBadge}",
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.Bold,
									color = accentCyan,
									modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
								)
							}
						}

						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							NeuralAccelerator.entries.forEach { accel ->
								val selected = neuralAccelerator == accel
								val label = when (accel) {
									NeuralAccelerator.AUTO -> "Auto"
									NeuralAccelerator.NPU -> "NPU"
									NeuralAccelerator.GPU -> "GPU"
									NeuralAccelerator.CPU -> "CPU"
								}
								Surface(
									color = if (selected) accentCyan else ext.card,
									shape = pillShape,
									border = BorderStroke(
										width = 1.dp,
										color = if (selected) accentCyan else ext.border,
									),
									modifier = Modifier
										.weight(1f)
										.clip(pillShape)
										.clickable { onSelectNeuralAccelerator(accel) },
								) {
									Text(
										text = label,
										style = MaterialTheme.typography.labelMedium,
										fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
										color = if (selected) ext.onCyan else ext.textSecondary,
										textAlign = TextAlign.Center,
										maxLines = 1,
										modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
									)
								}
							}
						}

						Text(
							text = delegateStatus.capabilitySubtitle,
							style = MaterialTheme.typography.bodySmall,
							fontSize = 11.sp,
							lineHeight = 15.sp,
							color = ext.textMuted,
						)
					}
				}

				// 5. Bottom Bar: ⚙️ Upscaling settings link on left + Active master switch on right
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(top = 2.dp),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						modifier = Modifier
							.clip(NemuriTheme.shape(8.dp))
							.clickable {
								onDismiss()
								onOpenUpscalingSettings()
							}
							.padding(vertical = 6.dp, horizontal = 4.dp),
					) {
						Icon(
							imageVector = Icons.Default.Settings,
							contentDescription = null,
							tint = accentCyan,
							modifier = Modifier.size(16.dp),
						)
						Text(
							text = "Upscaling settings",
							style = MaterialTheme.typography.labelLarge,
							fontWeight = FontWeight.SemiBold,
							color = accentCyan,
						)
					}

					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Text(
							text = "Active",
							style = MaterialTheme.typography.labelLarge,
							fontWeight = FontWeight.SemiBold,
							color = ext.textPrimary,
						)
						Switch(
							checked = isUpscalingActive,
							onCheckedChange = { enabled ->
								if (enabled) {
									applyPreset(lastNonOffPreset)
								} else {
									applyPreset(AiUpscalePreviewPreset.OFF)
								}
							},
							colors = SwitchDefaults.colors(
								checkedThumbColor = ext.onCyan,
								checkedTrackColor = accentCyan,
							),
						)
					}
				}
			}
		}
	}
}

private data class ComputeDelegateStatus(
	val shortBadge: String,
	val capabilitySubtitle: String,
)

private fun resolveDeviceSocLabel(): String {
	val socRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
		Build.SOC_MODEL.orEmpty().trim()
	} else {
		Build.HARDWARE.orEmpty().trim()
	}
	return socRaw
		.takeUnless { it.isBlank() || it.equals("unknown", ignoreCase = true) }
		?: Build.HARDWARE.orEmpty().trim().takeUnless { it.isBlank() || it.equals("unknown", ignoreCase = true) }
		?: Build.MODEL.orEmpty().ifBlank { "this device" }
}

private fun resolveComputeDelegateStatus(
	selected: NeuralAccelerator,
	activeDelegateLabel: String,
	isNeuralSupported: Boolean,
	socModel: String,
): ComputeDelegateStatus {
	val lower = activeDelegateLabel.lowercase()
	val npuReportedActive = ("npu" in lower || "qnn" in lower || "htp" in lower) &&
		"unavailable" !in lower &&
		"fallback" !in lower
	val cpuReportedActive = "cpu" in lower || "xnnpack" in lower
	val isFallback = "fallback" in lower || "unavailable" in lower
	val socUpper = socModel.uppercase()
	val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
	val isNpuCapableSoc = is64Bit && (
		socUpper.startsWith("SM8") ||
			socUpper.startsWith("SM7") ||
			"TENSOR" in socUpper ||
			socUpper.startsWith("MT68") ||
			socUpper.startsWith("MT69") ||
			socUpper.startsWith("S5E")
		)

	if (!isNeuralSupported) {
		return ComputeDelegateStatus(
			shortBadge = if (UpscaleEffect.isSupported) "GPU" else "CPU",
			capabilitySubtitle = if (UpscaleEffect.isSupported) {
				"On-device AGSL GPU shaders active on $socModel • Neural NPU runtime unavailable in FOSS build"
			} else {
				"NPU runtime unavailable in FOSS build on $socModel — using CPU pipeline"
			},
		)
	}

	return when (selected) {
		NeuralAccelerator.AUTO -> when {
			npuReportedActive -> ComputeDelegateStatus(
				shortBadge = "NPU",
				capabilitySubtitle = "Hardware NPU active on $socModel ($activeDelegateLabel)",
			)
			isNpuCapableSoc && !isFallback && !cpuReportedActive -> ComputeDelegateStatus(
				shortBadge = "NPU",
				capabilitySubtitle = "Hexagon NPU ready on $socModel (QNN/LiteRT • GPU shader active)",
			)
			cpuReportedActive -> ComputeDelegateStatus(
				shortBadge = "CPU",
				capabilitySubtitle = "NPU/GPU delegate unavailable on $socModel — Auto using CPU",
			)
			else -> ComputeDelegateStatus(
				shortBadge = "GPU",
				capabilitySubtitle = "Adreno/Vulkan GPU delegate active on $socModel",
			)
		}

		NeuralAccelerator.NPU -> when {
			npuReportedActive -> ComputeDelegateStatus(
				shortBadge = "NPU",
				capabilitySubtitle = "Qualcomm/LiteRT NPU active on $socModel ($activeDelegateLabel)",
			)
			isNpuCapableSoc && !isFallback -> ComputeDelegateStatus(
				shortBadge = "NPU",
				capabilitySubtitle = "Qualcomm Hexagon NPU ready on $socModel (QNN/LiteRT HTP Burst)",
			)
			else -> ComputeDelegateStatus(
				shortBadge = "GPU",
				capabilitySubtitle = "NPU unavailable or model rejected on $socModel — falling back to GPU",
			)
		}

		NeuralAccelerator.GPU -> ComputeDelegateStatus(
			shortBadge = "GPU",
			capabilitySubtitle = "GPU shader & OpenCL/GL FP16 pipeline active on $socModel",
		)

		NeuralAccelerator.CPU -> ComputeDelegateStatus(
			shortBadge = "CPU",
			capabilitySubtitle = "Multi-core ARM NEON / XNNPACK CPU execution on $socModel",
		)
	}
}

@Composable
private fun PreviewToggleChip(
	label: String,
	selected: Boolean,
	enabled: Boolean,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val ext = NemuriTheme.colors
	val pillShape = NemuriTheme.pillShape()
	Surface(
		color = if (selected) ext.tealContainer else ext.card,
		shape = pillShape,
		border = BorderStroke(1.dp, if (selected) ext.cyan else ext.border),
		modifier = modifier
			.clip(pillShape)
			.clickable(enabled = enabled, onClick = onClick),
	) {
		Text(
			text = label,
			style = MaterialTheme.typography.labelSmall,
			fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
			color = if (selected) ext.cyan else ext.textSecondary,
			textAlign = TextAlign.Center,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
		)
	}
}

private fun buildRightBadgeLabel(
	shaderConfig: ReaderShaderConfig,
	isNeuralUpscaleEnabled: Boolean,
	isWarmBedtimeActive: Boolean,
	isAmoledNightMode: Boolean,
	isAmbientGlowEnabled: Boolean,
	delegateBadge: String,
): String {
	val base = when {
		isWarmBedtimeActive -> "Bedtime Warm"
		shaderConfig.preset == ReaderShaderPreset.ANIME4K -> "Anime4K"
		shaderConfig.preset == ReaderShaderPreset.ARTCNN -> {
			if (isNeuralUpscaleEnabled) "ArtCNN • $delegateBadge" else "ArtCNN"
		}
		shaderConfig.preset == ReaderShaderPreset.FSR_1 -> "FSR 1.0"
		isNeuralUpscaleEnabled -> "Neural 2x • $delegateBadge"
		else -> null
	}
	val extras = buildList {
		if (shaderConfig.descreen) add("Descreen")
		if (shaderConfig.inkLevels) add("Levels")
		if (isAmoledNightMode) add("AMOLED")
		if (isAmbientGlowEnabled && isAmoledNightMode.not() && base == null && !shaderConfig.descreen && !shaderConfig.inkLevels) {
			add("Glow")
		} else if (isAmbientGlowEnabled && (base != null || shaderConfig.descreen || shaderConfig.inkLevels || isAmoledNightMode)) {
			add("Glow")
		}
	}
	val parts = listOfNotNull(base) + extras
	return if (parts.isEmpty()) "Off (Raw)" else parts.take(3).joinToString(" • ")
}

private fun buildPreviewColorFilter(
	shaderConfig: ReaderShaderConfig,
	isWarmBedtimeActive: Boolean,
	isAmoledNightMode: Boolean,
	isNeuralUpscaleEnabled: Boolean,
): ColorFilter? {
	if (!isWarmBedtimeActive && !isAmoledNightMode) {
		return null
	}
	// Mirror ReaderActivity.buildEffectiveColorFilter exactly (no synthetic contrast boost or inversion mismatch)
	val cm = android.graphics.ColorMatrix()
	if (isWarmBedtimeActive) {
		val warmth = 0.55f
		val gScale = 1f - 0.14f * warmth
		val bScale = 1f - 0.36f * warmth
		cm.postConcat(
			android.graphics.ColorMatrix(
				floatArrayOf(
					1f, 0f, 0f, 0f, 0f,
					0f, gScale, 0f, 0f, 0f,
					0f, 0f, bScale, 0f, 0f,
					0f, 0f, 0f, 1f, 0f,
				),
			),
		)
	}
	if (isAmoledNightMode) {
		cm.postConcat(
			android.graphics.ColorMatrix(
				floatArrayOf(
					0.94f, 0f, 0f, 0f, -8f,
					0f, 0.94f, 0f, 0f, -8f,
					0f, 0f, 0.94f, 0f, -8f,
					0f, 0f, 0f, 1f, 0f,
				),
			),
		)
	}
	@Suppress("UNUSED_EXPRESSION")
	shaderConfig
	@Suppress("UNUSED_EXPRESSION")
	isNeuralUpscaleEnabled
	return ColorFilter.colorMatrix(ColorMatrix(cm.array))
}

/**
 * Crisp halftone-aware vector manga sample canvas comparing raw aged scan paper (#EAE6DF),
 * visible 4.dp halftone screentone dots (#4A4A4A), and soft JPEG-haze charcoal ink (#2C2C2C)
 * against the live 6-control GPU shader, Descreen, Ink Levels, Intensity, AMOLED Night, and Ambient Glow state.
 */
@Composable
private fun ShaderSplitSampleCanvas(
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
			ReaderShaderPreset.OFF -> if (isNeuralUpscaleEnabled && isEnhanced) 1f - 0.24f * shaderFactor else 1f
		}

		// Dramatic radial manga action speedlines
		val center = Offset(w * 0.50f, h * 0.48f)
		val rayCount = 36
		val speedLineStroke = (2.1.dp * lineScale).toPx()
		val speedLineAlpha = when (activePreset) {
			ReaderShaderPreset.ARTCNN -> 0.44f
			ReaderShaderPreset.FSR_1 -> 0.40f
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
