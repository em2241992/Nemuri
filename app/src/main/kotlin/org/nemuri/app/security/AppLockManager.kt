package org.nemuri.app.security

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koitharu.kotatsu.core.prefs.AppSettings
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppLockEntryPoint {
	fun appLockManager(): AppLockManager
}

@Singleton
class AppLockManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val settings: AppSettings,
) : DefaultLifecycleObserver {

	private val _isLocked = MutableStateFlow(settings.isAppProtectionEnabled)
	val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

	@Volatile
	private var lastBackgroundElapsedMs: Long = -1L

	@Volatile
	private var recentsOpenedElapsedMs: Long = -1L

	@Volatile
	private var lastLeaveSignalElapsedMs: Long = -1L

	private var receiverRegistered = false

	private val systemDialogsReceiver = object : android.content.BroadcastReceiver() {
		override fun onReceive(context: Context, intent: android.content.Intent) {
			if (!settings.isAppProtectionEnabled) return
			when (intent.getStringExtra("reason")) {
				"homekey" -> {
					lastLeaveSignalElapsedMs = SystemClock.elapsedRealtime()
					if (settings.appProtectionTimeoutMillis <= 0L) {
						_isLocked.value = true
					}
				}
				"recentapps" -> {
					recentsOpenedElapsedMs = SystemClock.elapsedRealtime()
				}
			}
		}
	}

	init {
		Handler(Looper.getMainLooper()).post {
			ProcessLifecycleOwner.get().lifecycle.addObserver(this)
		}
	}

	override fun onStop(owner: LifecycleOwner) {
		unregisterSystemDialogsReceiver()
		if (!settings.isAppProtectionEnabled) {
			lastBackgroundElapsedMs = -1L
			recentsOpenedElapsedMs = -1L
			lastLeaveSignalElapsedMs = -1L
			return
		}
		lastBackgroundElapsedMs = SystemClock.elapsedRealtime()
		if (settings.appProtectionTimeoutMillis <= 0L) {
			_isLocked.value = true
		}
	}

	override fun onStart(owner: LifecycleOwner) {
		registerSystemDialogsReceiver()
		if (!settings.isAppProtectionEnabled) {
			_isLocked.value = false
			lastBackgroundElapsedMs = -1L
			recentsOpenedElapsedMs = -1L
			lastLeaveSignalElapsedMs = -1L
			return
		}
		val bgAt = lastBackgroundElapsedMs
		if (bgAt > 0L) {
			val elapsedAway = SystemClock.elapsedRealtime() - bgAt
			if (AppLockPolicy.shouldLockAfterBackground(elapsedAway, settings.appProtectionTimeoutMillis)) {
				_isLocked.value = true
			}
			lastBackgroundElapsedMs = -1L
		}
	}

	fun onActivityResumed() {
		if (!settings.isAppProtectionEnabled) {
			recentsOpenedElapsedMs = -1L
			lastLeaveSignalElapsedMs = -1L
			return
		}
		val now = SystemClock.elapsedRealtime()
		val recentsAt = recentsOpenedElapsedMs
		if (recentsAt > 0L) {
			recentsOpenedElapsedMs = -1L
			if (AppLockPolicy.shouldLockAfterRecents(now - recentsAt, settings.appProtectionTimeoutMillis)) {
				_isLocked.value = true
			}
		}
		val leaveAt = lastLeaveSignalElapsedMs
		if (leaveAt > 0L) {
			lastLeaveSignalElapsedMs = -1L
			if (AppLockPolicy.shouldLockAfterHomeSignal(now - leaveAt, settings.appProtectionTimeoutMillis)) {
				_isLocked.value = true
			}
		}
	}

	fun unlock() {
		lastBackgroundElapsedMs = -1L
		recentsOpenedElapsedMs = -1L
		lastLeaveSignalElapsedMs = -1L
		_isLocked.value = false
	}

	fun lockNowIfEnabled() {
		if (settings.isAppProtectionEnabled) {
			_isLocked.value = true
		}
	}

	fun onAppLockPreferenceChanged(enabled: Boolean) {
		settings.isAppProtectionEnabled = enabled
		if (!enabled) {
			lastBackgroundElapsedMs = -1L
			recentsOpenedElapsedMs = -1L
			lastLeaveSignalElapsedMs = -1L
			_isLocked.value = false
		}
	}

	private fun registerSystemDialogsReceiver() {
		if (receiverRegistered) return
		runCatching {
			androidx.core.content.ContextCompat.registerReceiver(
				context,
				systemDialogsReceiver,
				@Suppress("DEPRECATION") android.content.IntentFilter(android.content.Intent.ACTION_CLOSE_SYSTEM_DIALOGS),
				androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
			)
			receiverRegistered = true
		}
	}

	private fun unregisterSystemDialogsReceiver() {
		if (!receiverRegistered) return
		receiverRegistered = false
		runCatching {
			context.unregisterReceiver(systemDialogsReceiver)
		}
	}

	fun canAuthenticateDevice(checkContext: Context = context): Boolean {
		val bm = BiometricManager.from(checkContext)
		val status = bm.canAuthenticate(ALLOWED_AUTHENTICATORS)
		return status == BiometricManager.BIOMETRIC_SUCCESS
	}

	companion object {
		const val ALLOWED_AUTHENTICATORS: Int =
			BIOMETRIC_STRONG or BIOMETRIC_WEAK or DEVICE_CREDENTIAL

		fun from(context: Context): AppLockManager =
			EntryPointAccessors.fromApplication(context.applicationContext, AppLockEntryPoint::class.java)
				.appLockManager()
	}
}

internal object AppLockPolicy {
	const val RECENTS_GRACE_MS = 700L

	fun shouldLockAfterBackground(elapsedAwayMs: Long, timeoutMs: Long): Boolean =
		elapsedAwayMs.coerceAtLeast(0L) >= timeoutMs

	fun shouldLockAfterRecents(elapsedSinceRecentsMs: Long, timeoutMs: Long): Boolean =
		elapsedSinceRecentsMs.coerceAtLeast(0L) >= timeoutMs.coerceAtLeast(RECENTS_GRACE_MS)

	fun shouldLockAfterHomeSignal(elapsedSinceLeaveMs: Long, timeoutMs: Long): Boolean =
		elapsedSinceLeaveMs.coerceAtLeast(0L) >= timeoutMs
}
