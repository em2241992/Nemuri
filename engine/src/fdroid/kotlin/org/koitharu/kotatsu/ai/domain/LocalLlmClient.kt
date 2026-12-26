package org.koitharu.kotatsu.ai.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F-Droid flavor stub keeping FOSS builds free of prebuilt LiteRT-LM native runtimes.
 */
@Singleton
class LocalLlmClient @Inject constructor() {

	val isRuntimeSupported: Boolean = false

	private val _isModelLoadedInRam = MutableStateFlow(false)
	val isModelLoadedInRam: StateFlow<Boolean> = _isModelLoadedInRam.asStateFlow()

	private val _activeDelegateStatus = MutableStateFlow("Local LLM runtime unavailable on F-Droid")
	val activeDelegateStatus: StateFlow<String> = _activeDelegateStatus.asStateFlow()

	fun hasReadyModel(): Boolean = false

	fun hasReadyVisionModel(): Boolean = false

	fun isActiveModelRecommendedForRecaps(): Boolean = false

	fun isEngineWarm(): Boolean = false

	fun activeModelLabel(): String = "Local LLM (Unavailable on F-Droid)"

	fun computeDelegateStatusLabel(
		accel: LocalLlmAccelerator = LocalLlmAccelerator.AUTO,
	): String = "Local LLM runtime unavailable on F-Droid"

	fun refreshDelegateStatus(): String = _activeDelegateStatus.value

	suspend fun generate(
		systemPrompt: String,
		userPrompt: String,
		maxTokens: Int = 320,
		preferGpuOverride: Boolean = false,
	): Result<Pair<String, String>> = Result.failure(
		UnsupportedOperationException("On-device LiteRT-LM runtime is only included in the GitHub build"),
	)

	suspend fun generateWithImage(
		systemPrompt: String,
		userPrompt: String,
		jpegBytes: ByteArray,
		maxTokens: Int = 256,
	): Result<Pair<String, String>> = Result.failure(
		UnsupportedOperationException("On-device LiteRT-LM Vision runtime is only included in the GitHub build"),
	)

	suspend fun onReaderLaunch() = Unit

	suspend fun unloadNow() = Unit

	fun unloadAsync() = Unit

	fun onTrimMemory(level: Int) = Unit
}
