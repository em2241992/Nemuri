package org.nemuri.app.ui.theme

import android.app.Activity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import org.koitharu.kotatsu.core.prefs.ColorScheme
import java.util.concurrent.ConcurrentHashMap

val LocalIsYorhaVisor: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }
val LocalIsSharpTacticalGeometry: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

@Immutable
data class NemuriShapeTokens(
	val pillOrSquare: Shape,
	val cardShape: Shape,
	val dialogShape: Shape,
	val sheetShape: Shape,
	val tileShape: Shape,
	val chipShape: Shape,
)

private val RoundedMaterialShapes = Shapes(
	extraSmall = RoundedCornerShape(8.dp),
	small = RoundedCornerShape(12.dp),
	medium = RoundedCornerShape(16.dp),
	large = RoundedCornerShape(20.dp),
	extraLarge = RoundedCornerShape(28.dp),
)

private val SquareMaterialShapes = Shapes(
	extraSmall = RoundedCornerShape(0.dp),
	small = RoundedCornerShape(0.dp),
	medium = RoundedCornerShape(0.dp),
	large = RoundedCornerShape(0.dp),
	extraLarge = RoundedCornerShape(0.dp),
)

private val RoundedNemuriShapes = NemuriShapeTokens(
	pillOrSquare = RoundedCornerShape(999.dp),
	cardShape = RoundedCornerShape(16.dp),
	dialogShape = RoundedCornerShape(24.dp),
	sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
	tileShape = RoundedCornerShape(12.dp),
	chipShape = RoundedCornerShape(10.dp),
)

private val SquareNemuriShapes = NemuriShapeTokens(
	pillOrSquare = RectangleShape,
	cardShape = RectangleShape,
	dialogShape = RectangleShape,
	sheetShape = RectangleShape,
	tileShape = RectangleShape,
	chipShape = RectangleShape,
)

val LocalNemuriShapes: ProvidableCompositionLocal<NemuriShapeTokens> =
	staticCompositionLocalOf { RoundedNemuriShapes }

private val ZeroCornerShape = RoundedCornerShape(0.dp)
private val PillCornerShape = RoundedCornerShape(999.dp)
private val RadiusShapeCache = ConcurrentHashMap<Float, RoundedCornerShape>()

object NemuriTheme {
	val colors: NemuriExtendedColors
		@Composable
		@ReadOnlyComposable
		get() = LocalNemuriColors.current

	val shapes: NemuriShapeTokens
		@Composable
		@ReadOnlyComposable
		get() = LocalNemuriShapes.current

	val isYorhaVisor: Boolean
		@Composable
		@ReadOnlyComposable
		get() = LocalIsYorhaVisor.current

	val isSharpTacticalGeometry: Boolean
		@Composable
		@ReadOnlyComposable
		get() = LocalIsSharpTacticalGeometry.current

	@Composable
	@ReadOnlyComposable
	fun shape(defaultRadius: Dp): RoundedCornerShape =
		if (LocalIsSharpTacticalGeometry.current) {
			ZeroCornerShape
		} else {
			RadiusShapeCache.getOrPut(defaultRadius.value) { RoundedCornerShape(defaultRadius) }
		}

	@Composable
	@ReadOnlyComposable
	fun pillShape(): RoundedCornerShape =
		if (LocalIsSharpTacticalGeometry.current) ZeroCornerShape else PillCornerShape
}

@Composable
fun NemuriTheme(
	themeMode: Int = AppCompatDelegate.MODE_NIGHT_YES,
	amoled: Boolean = false,
	colorScheme: ColorScheme = ColorScheme.DEFAULT,
	content: @Composable () -> Unit,
) {
	val systemDark = isSystemInDarkTheme()
	val isDark = when (themeMode) {
		AppCompatDelegate.MODE_NIGHT_NO -> false
		AppCompatDelegate.MODE_NIGHT_YES -> true
		else -> systemDark || themeMode == AppCompatDelegate.MODE_NIGHT_UNSPECIFIED
	}
	val context = LocalContext.current
	val (materialColors, extendedColors) = remember(context, isDark, amoled, colorScheme) {
		buildMaterialColorScheme(
			context = context,
			isDark = isDark,
			amoled = amoled,
			colorScheme = colorScheme,
		)
	}
	val isYorhaVisor = colorScheme == ColorScheme.YORHA_VISOR_V2
	val isSharpTacticalGeometry = colorScheme == ColorScheme.YORHA_VISOR_V2

	val view = LocalView.current
	val reduceMotion = rememberShouldReduceMotion()
	if (!view.isInEditMode) {
		SideEffect {
			val window = (view.context as? Activity)?.window ?: return@SideEffect
			val insetsController = WindowCompat.getInsetsController(window, view)
			insetsController.isAppearanceLightStatusBars = !isDark
			insetsController.isAppearanceLightNavigationBars = !isDark
		}
	}

	CompositionLocalProvider(
		LocalNemuriColors provides extendedColors,
		LocalNemuriShapes provides if (isSharpTacticalGeometry) SquareNemuriShapes else RoundedNemuriShapes,
		LocalIsYorhaVisor provides isYorhaVisor,
		LocalIsSharpTacticalGeometry provides isSharpTacticalGeometry,
		LocalReducedMotion provides reduceMotion,
	) {
		MaterialTheme(
			colorScheme = materialColors,
			shapes = if (isSharpTacticalGeometry) SquareMaterialShapes else RoundedMaterialShapes,
			motionScheme = if (reduceMotion) androidx.compose.material3.MotionScheme.standard() else androidx.compose.material3.MotionScheme.expressive(),
			typography = NemuriTypography,
			content = content,
		)
	}
}
