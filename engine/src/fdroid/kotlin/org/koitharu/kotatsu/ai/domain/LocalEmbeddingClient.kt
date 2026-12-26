package org.koitharu.kotatsu.ai.domain

import javax.inject.Inject
import javax.inject.Singleton

/**
 * F-Droid flavor stub keeping FOSS builds free of prebuilt LiteRT-LM native runtimes.
 */
@Singleton
class LocalEmbeddingClient @Inject constructor() {

	val isSupported: Boolean = false

	fun isReady(): Boolean = false

	suspend fun embedQuery(text: String): FloatArray? = null

	suspend fun embedDocument(text: String): FloatArray? = null

	fun release() = Unit

	suspend fun releaseNow() = Unit

	fun onTrimMemory(level: Int) = Unit

	companion object {
		fun cosineSimilarity(a: FloatArray, b: FloatArray): Float = 0f
	}
}
