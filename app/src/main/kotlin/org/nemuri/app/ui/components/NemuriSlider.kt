package org.nemuri.app.ui.components

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import kotlin.math.abs

/**
 * Drop-in wrapper over Material3 1.5's state-based [Slider] overload so call sites
 * stay concise and free of deprecation warnings while keeping external state synced.
 */
@Composable
fun NemuriSlider(
	value: Float,
	onValueChange: (Float) -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
	steps: Int = 0,
	onValueChangeFinished: (() -> Unit)? = null,
	colors: SliderColors = SliderDefaults.colors(),
) {
	val coerced = value.coerceIn(valueRange.start, valueRange.endInclusive)
	val sliderState = rememberSliderState(
		value = coerced,
		steps = steps,
		trackRange = valueRange,
	)
	LaunchedEffect(coerced, sliderState.isDragging) {
		if (!sliderState.isDragging && abs(sliderState.value - coerced) > 1e-4f) {
			sliderState.value = coerced
		}
	}
	Slider(
		state = sliderState,
		onValueChange = { next ->
			sliderState.value = next
			onValueChange(next)
		},
		modifier = modifier,
		enabled = enabled,
		onValueChangeFinished = onValueChangeFinished,
		colors = colors,
	)
}
