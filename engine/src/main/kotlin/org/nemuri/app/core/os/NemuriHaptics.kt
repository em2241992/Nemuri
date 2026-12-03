package org.nemuri.app.core.os

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.preference.PreferenceManager

enum class HapticStrength(
	val key: String,
	val level: Int,
	val label: String,
	val amplitude: Int,
) {
	OFF("OFF", 0, "Off", 0),
	LIGHT("LIGHT", 1, "Light", 95),
	CRISP("CRISP", 2, "Crisp", 175),
	STRONG("STRONG", 3, "Strong", 255),
	;

	companion object {
		fun fromKey(key: String?): HapticStrength = when (key?.uppercase()) {
			"OFF" -> OFF
			"LIGHT" -> LIGHT
			"CRISP" -> CRISP
			"STRONG" -> STRONG
			else -> STRONG
		}
	}
}

/**
 * High-amplitude hardware linear-actuator haptics helper driving [Vibrator] / [VibratorManager]
 * directly via [VibrationEffect] rather than weak OEM view feedback ticks.
 */
object NemuriHaptics {

	private const val KEY_HAPTIC_STRENGTH = "nemuri_haptic_strength"
	private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"

	@Volatile
	private var cachedStrength: HapticStrength? = null

	fun updateCachedStrength(strength: HapticStrength) {
		cachedStrength = strength
	}

	fun resolveStrength(context: Context): HapticStrength {
		cachedStrength?.let { return it }
		return runCatching {
			val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
			val storedKey = prefs.getString(KEY_HAPTIC_STRENGTH, null)
			val resolved = if (!storedKey.isNullOrBlank()) {
				HapticStrength.fromKey(storedKey)
			} else if (prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)) {
				HapticStrength.STRONG
			} else {
				HapticStrength.OFF
			}
			cachedStrength = resolved
			resolved
		}.getOrDefault(HapticStrength.STRONG)
	}

	fun tick(context: Context, strength: HapticStrength = resolveStrength(context)) {
		if (strength == HapticStrength.OFF) return
		val tickAmp = when (strength) {
			HapticStrength.STRONG -> 220
			HapticStrength.CRISP -> 150
			HapticStrength.LIGHT -> 85
			HapticStrength.OFF -> 0
		}
		vibrateOneShot(
			context = context,
			durationMs = 14L,
			amplitude = tickAmp,
			predefinedFallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) VibrationEffect.EFFECT_TICK else -1,
		)
	}

	fun click(context: Context, strength: HapticStrength = resolveStrength(context)) {
		if (strength == HapticStrength.OFF) return
		vibrateOneShot(
			context = context,
			durationMs = 20L,
			amplitude = strength.amplitude,
			predefinedFallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) VibrationEffect.EFFECT_CLICK else -1,
		)
	}

	fun heavyClick(context: Context, strength: HapticStrength = resolveStrength(context)) {
		if (strength == HapticStrength.OFF) return
		runCatching {
			val vibrator = getVibrator(context) ?: return
			if (!vibrator.hasVibrator()) return
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator.hasAmplitudeControl()) {
				val mid = (strength.amplitude * 0.86f).toInt().coerceIn(40, 255)
				val peak = strength.amplitude.coerceIn(40, 255)
				vibrator.vibrate(
					VibrationEffect.createWaveform(
						longArrayOf(0L, 18L, 28L, 24L),
						intArrayOf(0, mid, 0, peak),
						-1,
					),
				)
			} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
				vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
			} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				vibrator.vibrate(VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE))
			} else {
				@Suppress("DEPRECATION")
				vibrator.vibrate(28L)
			}
		}
	}

	private fun vibrateOneShot(
		context: Context,
		durationMs: Long,
		amplitude: Int,
		predefinedFallback: Int,
	) {
		runCatching {
			val vibrator = getVibrator(context) ?: return
			if (!vibrator.hasVibrator()) return
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator.hasAmplitudeControl()) {
				vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
			} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && predefinedFallback >= 0) {
				vibrator.vibrate(VibrationEffect.createPredefined(predefinedFallback))
			} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
			} else {
				@Suppress("DEPRECATION")
				vibrator.vibrate(durationMs)
			}
		}
	}

	private fun getVibrator(context: Context): Vibrator? = runCatching {
		val appCtx = context.applicationContext ?: context
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			val vm = appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
			vm?.defaultVibrator
		} else {
			@Suppress("DEPRECATION")
			appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
		}
	}.getOrNull()
}
