package org.koitharu.kotatsu.core.cache

import android.content.ComponentCallbacks2
import java.util.concurrent.CopyOnWriteArraySet

object MemoryTrimmableRegistry {
	interface Listener {
		fun onTrimMemory(level: Int)
		fun onLowMemory() = onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
	}

	private val listeners = CopyOnWriteArraySet<Listener>()

	fun register(listener: Listener) {
		listeners.add(listener)
	}

	fun dispatchTrimMemory(level: Int) {
		listeners.forEach { runCatching { it.onTrimMemory(level) } }
	}

	fun dispatchLowMemory() {
		listeners.forEach { runCatching { it.onLowMemory() } }
	}
}
