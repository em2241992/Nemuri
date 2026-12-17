package org.koitharu.kotatsu.ai.domain

import android.util.Base64
import kotlinx.coroutines.CancellationException
import org.koitharu.kotatsu.ai.data.AiSecretStore
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.nemuri.app.core.ai.AiPromptVault
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NemuriAiRouter @Inject constructor(
	private val settings: AppSettings,
	private val secretStore: AiSecretStore,
	private val geminiNanoClient: GeminiNanoClient,
	private val localLlmClient: LocalLlmClient,
	private val remoteAiClient: RemoteAiClient,
) {

	fun hasReadyLocalModel(): Boolean = localLlmClient.hasReadyModel()

	suspend fun isActiveBackendLocalOrNano(): Boolean = when (currentMode()) {
		AiMode.OFF, AiMode.REMOTE_OPENAI, AiMode.GEMINI_API -> false
		AiMode.GEMINI_NANO, AiMode.LOCAL_MODEL -> true
		AiMode.AUTO -> {
			safeCheckNanoAvailability() == NanoAvailability.AVAILABLE || localLlmClient.hasReadyModel()
		}
	}

	suspend fun isSmartPrefetchBackendEligible(policy: WhereWasIPrefetchMode): Boolean = when (policy) {
		WhereWasIPrefetchMode.ON_TAP_ONLY -> false
		WhereWasIPrefetchMode.SMART_STALE_LOCAL_ONLY -> isActiveBackendLocalOrNano()
		WhereWasIPrefetchMode.SMART_STALE_ALL -> {
			isAiEnabled() && (isActiveBackendLocalOrNano() || secretStore.hasGeminiApiKey() || hasRemoteConfigured())
		}
	}

	/**
	 * Verifies that if LOCAL_MODEL is selected, a real `.litertlm` file exists on disk.
	 * If the user deleted the model file, automatically clears stale mode and falls back to AUTO.
	 */
	fun sanitizeDeletedLocalModel(): AiMode {
		val raw = AiMode.fromKey(settings.aiMode)
		if (raw == AiMode.LOCAL_MODEL && !localLlmClient.hasReadyModel()) {
			settings.aiMode = AiMode.AUTO.key
			return AiMode.AUTO
		}
		return raw
	}

	fun currentMode(): AiMode = sanitizeDeletedLocalModel()

	fun isAiEnabled(): Boolean = currentMode() != AiMode.OFF

	suspend fun resolveActiveEngineDisplayLabel(): String = when (currentMode()) {
		AiMode.OFF -> "Off"
		AiMode.GEMINI_NANO -> {
			val diag = safeCheckNanoDiagnostics(forceRefresh = false)
			when (diag.availability) {
				NanoAvailability.AVAILABLE -> "🟢 Connected & Ready • Gemini Nano (On-Device AICore)"
				NanoAvailability.DOWNLOADABLE, NanoAvailability.DOWNLOADING -> "🟡 Gemini Nano (Tap to Initialize)"
				NanoAvailability.AICORE_INSTALLED_RESTRICTED -> "🟠 Gemini Nano (AICore Restricted)"
				NanoAvailability.UNAVAILABLE -> "Gemini Nano (Unavailable)"
			}
		}
		AiMode.LOCAL_MODEL -> localLlmClient.activeModelLabel()
		AiMode.REMOTE_OPENAI -> remoteEngineLabel()
		AiMode.GEMINI_API -> "Gemini (${settings.aiGeminiModel})"
		AiMode.AUTO -> {
			val diag = safeCheckNanoDiagnostics(forceRefresh = false)
			when {
				diag.availability == NanoAvailability.AVAILABLE ->
					"🟢 Connected & Ready • Gemini Nano (On-Device AICore)"
				localLlmClient.hasReadyModel() ->
					localLlmClient.activeModelLabel()
				secretStore.hasGeminiApiKey() ->
					"Gemini (${settings.aiGeminiModel})"
				hasRemoteConfigured() ->
					remoteEngineLabel()
				diag.availability == NanoAvailability.AICORE_INSTALLED_RESTRICTED ->
					"🟠 AICore Locked • Auto-routing ready"
				else -> "Auto (Reading Trail)"
			}
		}
	}

	suspend fun checkNanoAvailability(): NanoAvailability = safeCheckNanoAvailability()

	suspend fun checkNanoDiagnostics(forceRefresh: Boolean = false): NanoDiagnostics =
		safeCheckNanoDiagnostics(forceRefresh = forceRefresh)

	suspend fun downloadNanoModel(onProgress: (Long) -> Unit = {}): Result<Unit> =
		safeDownloadNanoModel(onProgress)

	suspend fun generate(
		systemPrompt: String,
		userPrompt: String,
		maxTokens: Int = 320,
	): Result<AiGenerationResult> = when (currentMode()) {
		AiMode.OFF -> Result.failure(IllegalStateException("AI features are turned off"))

		AiMode.GEMINI_NANO -> safeNanoGenerate("$systemPrompt\n\n$userPrompt", maxTokens).map { text ->
			AiGenerationResult(text = text, engineUsed = "Gemini Nano (On-Device)", isAiGenerated = true)
		}

		AiMode.LOCAL_MODEL -> localLlmClient.generate(systemPrompt, userPrompt, maxTokens).map { (text, label) ->
			AiGenerationResult(text = text, engineUsed = label, isAiGenerated = true)
		}

		AiMode.REMOTE_OPENAI -> remoteAiClient.generateOpenAiCompatible(systemPrompt, userPrompt, maxTokens).map { text ->
			AiGenerationResult(text = text, engineUsed = remoteEngineLabel(), isAiGenerated = true)
		}

		AiMode.GEMINI_API -> remoteAiClient.generateGeminiRest(systemPrompt, userPrompt, maxTokens).map { text ->
			AiGenerationResult(text = text, engineUsed = "Gemini (${settings.aiGeminiModel})", isAiGenerated = true)
		}

		AiMode.AUTO -> generateAuto(systemPrompt, userPrompt, maxTokens)
	}

	/**
	 * Specialized recap routing supporting `genai-prompt` first and falling back to
	 * task-specific ML Kit `genai-summarization` on Samsung Galaxy S25 (`SM8750`).
	 */
	suspend fun summarizeRecap(
		systemPrompt: String,
		userPrompt: String,
		articleText: String,
		maxTokens: Int = 280,
		recapDepth: RecapDepth = RecapDepth.DETAILED,
	): Result<AiGenerationResult> = when (currentMode()) {
		AiMode.OFF -> Result.failure(IllegalStateException("AI features are turned off"))

		AiMode.GEMINI_NANO -> safeNanoSummarize(
			articleText = articleText,
			fallbackPrompt = "$systemPrompt\n\n$userPrompt",
			recapDepth = recapDepth,
			maxOutputTokens = maxTokens,
		).map { (text, label) ->
			AiGenerationResult(text = text, engineUsed = label, isAiGenerated = true)
		}

		AiMode.LOCAL_MODEL -> localLlmClient.generate(systemPrompt, userPrompt, maxTokens).map { (text, label) ->
			AiGenerationResult(text = text, engineUsed = label, isAiGenerated = true)
		}

		AiMode.REMOTE_OPENAI -> remoteAiClient.generateOpenAiCompatible(systemPrompt, userPrompt, maxTokens).map { text ->
			AiGenerationResult(text = text, engineUsed = remoteEngineLabel(), isAiGenerated = true)
		}

		AiMode.GEMINI_API -> remoteAiClient.generateGeminiRest(systemPrompt, userPrompt, maxTokens).map { text ->
			AiGenerationResult(text = text, engineUsed = "Gemini (${settings.aiGeminiModel})", isAiGenerated = true)
		}

		AiMode.AUTO -> summarizeAuto(systemPrompt, userPrompt, articleText, maxTokens, recapDepth)
	}

	private suspend fun generateAuto(
		systemPrompt: String,
		userPrompt: String,
		maxTokens: Int,
	): Result<AiGenerationResult> {
		var lastError: Throwable? = null

		// 1. Open-ended Gemini Nano via AICore when provisioned
		val diag = safeCheckNanoDiagnostics()
		if (diag.availability == NanoAvailability.AVAILABLE && diag.supportsOpenPrompt) {
			val nanoRes = safeNanoGenerate("$systemPrompt\n\n$userPrompt", maxTokens)
			if (nanoRes.isSuccess) {
				return Result.success(
					AiGenerationResult(
						text = nanoRes.getOrThrow(),
						engineUsed = "Gemini Nano (On-Device)",
						isAiGenerated = true,
					),
				)
			}
			lastError = nanoRes.exceptionOrNull()
		}

		return fallbackAfterNano(systemPrompt, userPrompt, maxTokens, lastError)
	}

	private suspend fun summarizeAuto(
		systemPrompt: String,
		userPrompt: String,
		articleText: String,
		maxTokens: Int,
		recapDepth: RecapDepth,
	): Result<AiGenerationResult> {
		var lastError: Throwable? = null
		var attemptedLocal = false

		// Hybrid routing in Auto mode:
		// - Detailed recaps prefer loaded local GPU model (e.g. Gemma 4 E2B .litertlm) when available,
		//   falling back to onboard Gemini Nano (AICore).
		// - Brief recaps prefer instant zero-RAM Gemini Nano (AICore) first.
		if (recapDepth == RecapDepth.DETAILED &&
			localLlmClient.hasReadyModel() &&
			localLlmClient.isActiveModelRecommendedForRecaps()
		) {
			attemptedLocal = true
			val localRes = localLlmClient.generate(
				systemPrompt = systemPrompt,
				userPrompt = userPrompt,
				maxTokens = maxTokens,
			)
			if (localRes.isSuccess) {
				val (text, label) = localRes.getOrThrow()
				return Result.success(
					AiGenerationResult(
						text = text,
						engineUsed = label,
						isAiGenerated = true,
					),
				)
			}
			lastError = localRes.exceptionOrNull()
		}

		// On-device Gemini Nano (Prompt -> Summarizer fallback for S25 / SM8750)
		val diag = safeCheckNanoDiagnostics()
		if (diag.availability == NanoAvailability.AVAILABLE && (diag.supportsOpenPrompt || diag.supportsSummarization)) {
			val nanoRes = safeNanoSummarize(
				articleText = articleText,
				fallbackPrompt = "$systemPrompt\n\n$userPrompt",
				recapDepth = recapDepth,
				maxOutputTokens = maxTokens,
			)
			if (nanoRes.isSuccess) {
				val (text, label) = nanoRes.getOrThrow()
				return Result.success(
					AiGenerationResult(
						text = text,
						engineUsed = label,
						isAiGenerated = true,
					),
				)
			}
			lastError = nanoRes.exceptionOrNull()
		}

		return fallbackAfterNano(
			systemPrompt = systemPrompt,
			userPrompt = userPrompt,
			maxTokens = maxTokens,
			initialError = lastError,
			skipLocal = attemptedLocal,
		)
	}

	private suspend fun fallbackAfterNano(
		systemPrompt: String,
		userPrompt: String,
		maxTokens: Int,
		initialError: Throwable?,
		skipLocal: Boolean = false,
	): Result<AiGenerationResult> {
		var lastError: Throwable? = initialError

		// 2. Downloaded On-Device Local LLM (LiteRT NPU/GPU/CPU or GGUF GPU/CPU)
		if (!skipLocal && localLlmClient.hasReadyModel()) {
			val localRes = localLlmClient.generate(
				systemPrompt = systemPrompt,
				userPrompt = userPrompt,
				maxTokens = maxTokens,
			)
			if (localRes.isSuccess) {
				val (text, label) = localRes.getOrThrow()
				return Result.success(
					AiGenerationResult(
						text = text,
						engineUsed = label,
						isAiGenerated = true,
					),
				)
			}
			lastError = localRes.exceptionOrNull()
		}

		// 3. Configured Gemini Cloud REST API key (encrypted)
		if (secretStore.hasGeminiApiKey()) {
			val geminiRes = remoteAiClient.generateGeminiRest(systemPrompt, userPrompt, maxTokens)
			if (geminiRes.isSuccess) {
				return Result.success(
					AiGenerationResult(
						text = geminiRes.getOrThrow(),
						engineUsed = "Gemini (${settings.aiGeminiModel})",
						isAiGenerated = true,
					),
				)
			}
			lastError = geminiRes.exceptionOrNull()
		}

		// 4. Configured Ollama / OpenAI-compatible endpoint (only when explicitly enabled/configured)
		if (hasRemoteConfigured()) {
			val remoteRes = remoteAiClient.generateOpenAiCompatible(systemPrompt, userPrompt, maxTokens)
			if (remoteRes.isSuccess) {
				return Result.success(
					AiGenerationResult(
						text = remoteRes.getOrThrow(),
						engineUsed = remoteEngineLabel(),
						isAiGenerated = true,
					),
				)
			}
			lastError = remoteRes.exceptionOrNull()
		}

		return Result.failure(lastError ?: IllegalStateException("No active AI backend ready in Auto mode"))
	}

	fun hasVisionBackendAvailable(): Boolean = when (currentMode()) {
		AiMode.OFF, AiMode.GEMINI_NANO -> false
		AiMode.GEMINI_API -> secretStore.hasGeminiApiKey()
		AiMode.REMOTE_OPENAI -> hasRemoteConfigured()
		AiMode.LOCAL_MODEL -> localLlmClient.hasReadyVisionModel()
		AiMode.AUTO -> secretStore.hasGeminiApiKey() || hasRemoteConfigured() || localLlmClient.hasReadyVisionModel()
	}

	suspend fun isFastTextBackendAvailable(): Boolean = when (currentMode()) {
		AiMode.OFF -> false
		AiMode.GEMINI_API -> secretStore.hasGeminiApiKey()
		AiMode.REMOTE_OPENAI -> hasRemoteConfigured()
		AiMode.GEMINI_NANO -> safeCheckNanoAvailability() == NanoAvailability.AVAILABLE
		AiMode.LOCAL_MODEL -> localLlmClient.isEngineWarm()
		AiMode.AUTO -> {
			localLlmClient.isEngineWarm() ||
				safeCheckNanoAvailability() == NanoAvailability.AVAILABLE ||
				secretStore.hasGeminiApiKey() ||
				hasRemoteConfigured()
		}
	}

	suspend fun generateWithImage(
		systemPrompt: String,
		userPrompt: String,
		jpegBase64: String,
		maxTokens: Int = 420,
	): Result<AiGenerationResult> = when (currentMode()) {
		AiMode.OFF -> Result.failure(IllegalStateException("AI features are turned off"))
		AiMode.GEMINI_API -> remoteAiClient.generateGeminiVisionRest(systemPrompt, userPrompt, jpegBase64, maxTokens)
			.map { text -> AiGenerationResult(text = text, engineUsed = "Gemini Vision (${settings.aiGeminiModel})", isAiGenerated = true) }
		AiMode.REMOTE_OPENAI -> remoteAiClient.generateOpenAiVision(systemPrompt, userPrompt, jpegBase64, maxTokens)
			.map { text -> AiGenerationResult(text = text, engineUsed = "${remoteEngineLabel()} Vision", isAiGenerated = true) }
		AiMode.LOCAL_MODEL -> runLocalVision(systemPrompt, userPrompt, jpegBase64, maxTokens)
		AiMode.AUTO -> {
			var lastErr: Throwable? = null
			if (secretStore.hasGeminiApiKey()) {
				val res = remoteAiClient.generateGeminiVisionRest(systemPrompt, userPrompt, jpegBase64, maxTokens)
				if (res.isSuccess) {
					return Result.success(
						AiGenerationResult(res.getOrThrow(), "Gemini Vision (${settings.aiGeminiModel})", true),
					)
				}
				lastErr = res.exceptionOrNull()
			}
			if (hasRemoteConfigured()) {
				val res = remoteAiClient.generateOpenAiVision(systemPrompt, userPrompt, jpegBase64, maxTokens)
				if (res.isSuccess) {
					return Result.success(
						AiGenerationResult(res.getOrThrow(), "${remoteEngineLabel()} Vision", true),
					)
				}
				lastErr = res.exceptionOrNull()
			}
			if (localLlmClient.hasReadyVisionModel()) {
				val res = runLocalVision(systemPrompt, userPrompt, jpegBase64, maxTokens)
				if (res.isSuccess) {
					return res
				}
				lastErr = res.exceptionOrNull()
			}
			Result.failure(lastErr ?: IllegalStateException("No Vision-capable AI backend configured (configure Gemini/OpenAI or download Gemma 4 E2B IT)"))
		}
		else -> Result.failure(IllegalStateException("Gemini Nano is text-only; download Gemma 4 E2B/E4B or configure Gemini/OpenAI Vision"))
	}

	private suspend fun runLocalVision(
		systemPrompt: String,
		userPrompt: String,
		jpegBase64: String,
		maxTokens: Int,
	): Result<AiGenerationResult> {
		val jpegBytes = runCatching { Base64.decode(jpegBase64, Base64.DEFAULT) }.getOrElse { err ->
			return Result.failure(IllegalArgumentException("Invalid JPEG payload for local vision", err))
		}
		return localLlmClient.generateWithImage(
			systemPrompt = systemPrompt,
			userPrompt = userPrompt,
			jpegBytes = jpegBytes,
			maxTokens = maxTokens,
		).map { (text, label) ->
			AiGenerationResult(text = text, engineUsed = label, isAiGenerated = true)
		}
	}

	suspend fun testActiveBackend(): AiConnectionTestResult {
		val mode = currentMode()
		if (mode == AiMode.OFF) {
			return AiConnectionTestResult(
				ok = false,
				engineName = "Off",
				message = "AI Mode is Off. Select Auto or a specific backend first.",
				latencyMs = 0L,
			)
		}
		val start = System.currentTimeMillis()
		val nanoDiag = if (mode == AiMode.AUTO || mode == AiMode.GEMINI_NANO) {
			checkNanoDiagnostics(forceRefresh = true)
		} else {
			null
		}

		if (mode == AiMode.GEMINI_NANO && nanoDiag != null && nanoDiag.availability != NanoAvailability.AVAILABLE) {
			return AiConnectionTestResult(
				ok = false,
				engineName = nanoDiag.availability.label,
				message = nanoDiag.detailMessage,
				latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
			)
		}

		val res = when {
			mode == AiMode.GEMINI_NANO -> geminiNanoClient.ping().map { (text, engine) ->
				AiGenerationResult(text = text, engineUsed = engine, isAiGenerated = true)
			}
			mode == AiMode.AUTO && nanoDiag?.availability == NanoAvailability.AVAILABLE -> {
				val nanoPing = geminiNanoClient.ping().map { (text, engine) ->
					AiGenerationResult(text = text, engineUsed = engine, isAiGenerated = true)
				}
				if (nanoPing.isSuccess) {
					nanoPing
				} else {
					fallbackAfterNano(
						systemPrompt = AiPromptVault.HEALTH_CHECK_SYSTEM_PROMPT,
						userPrompt = AiPromptVault.HEALTH_CHECK_PING,
						maxTokens = AiPromptVault.HEALTH_CHECK_MAX_OUTPUT_TOKENS,
						initialError = nanoPing.exceptionOrNull(),
					)
				}
			}
			else -> generate(
				systemPrompt = AiPromptVault.HEALTH_CHECK_SYSTEM_PROMPT,
				userPrompt = AiPromptVault.HEALTH_CHECK_PING,
				maxTokens = AiPromptVault.HEALTH_CHECK_MAX_OUTPUT_TOKENS,
			)
		}
		val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
		return res.fold(
			onSuccess = { out ->
				val snippet = out.text.replace('\n', ' ').trim().take(60)
				AiConnectionTestResult(
					ok = true,
					engineName = out.engineUsed,
					message = "✓ Connected — ${out.engineUsed} (${elapsed}ms) • Reply: $snippet",
					latencyMs = elapsed,
				)
			},
			onFailure = { err ->
				val baseMsg = err.message?.trim().orEmpty().ifBlank { "Connection failed" }
				val nanoNote = if ((mode == AiMode.AUTO || mode == AiMode.GEMINI_NANO) && nanoDiag != null) {
					val diagMsg = nanoDiag.detailMessage.trim()
					if (diagMsg.isNotBlank() &&
						!baseMsg.contains(diagMsg, ignoreCase = true) &&
						!diagMsg.contains(baseMsg, ignoreCase = true)
					) {
						" (Gemini Nano: $diagMsg)"
					} else {
						""
					}
				} else {
					""
				}
				AiConnectionTestResult(
					ok = false,
					engineName = mode.label,
					message = "$baseMsg$nanoNote",
					latencyMs = elapsed,
				)
			},
		)
	}

	private suspend fun safeCheckNanoDiagnostics(forceRefresh: Boolean = false): NanoDiagnostics = runCatching {
		geminiNanoClient.checkDiagnostics(forceRefresh = forceRefresh)
	}.getOrElse { err ->
		if (err is CancellationException) throw err
		NanoDiagnostics(
			availability = NanoAvailability.UNAVAILABLE,
			detailMessage = err.message?.trim().orEmpty().ifBlank { "AICore unavailable on this device" },
			supportsOpenPrompt = false,
			supportsSummarization = false,
		)
	}

	private suspend fun safeCheckNanoAvailability(): NanoAvailability = runCatching {
		geminiNanoClient.checkAvailability()
	}.getOrElse { err ->
		if (err is CancellationException) throw err
		NanoAvailability.UNAVAILABLE
	}

	private suspend fun safeDownloadNanoModel(onProgress: (Long) -> Unit): Result<Unit> = runCatching {
		geminiNanoClient.triggerDownload(onProgress)
	}.getOrElse { err ->
		if (err is CancellationException) throw err
		Result.failure(err)
	}

	private suspend fun safeNanoGenerate(prompt: String, maxOutputTokens: Int? = null): Result<String> = runCatching {
		geminiNanoClient.generate(prompt, maxOutputTokens = maxOutputTokens)
	}.getOrElse { err ->
		if (err is CancellationException) throw err
		Result.failure(err)
	}

	private suspend fun safeNanoSummarize(
		articleText: String,
		fallbackPrompt: String,
		recapDepth: RecapDepth,
		maxOutputTokens: Int? = null,
	): Result<Pair<String, String>> = runCatching {
		geminiNanoClient.summarize(
			articleText = articleText,
			fallbackPrompt = fallbackPrompt,
			recapDepth = recapDepth,
			maxOutputTokens = maxOutputTokens,
		)
	}.getOrElse { err ->
		if (err is CancellationException) throw err
		Result.failure(err)
	}

	private fun hasRemoteConfigured(): Boolean {
		val url = settings.aiRemoteUrl.trim()
		val model = settings.aiRemoteModel.trim()
		if (url.isBlank() || model.isBlank()) return false
		return settings.isAiRemoteConfiguredByUser ||
			secretStore.hasOpenAiApiKey() ||
			!url.equals(DEFAULT_LOCAL_OLLAMA_URL, ignoreCase = true)
	}

	private fun remoteEngineLabel(): String {
		val url = settings.aiRemoteUrl.lowercase()
		val model = settings.aiRemoteModel.ifBlank { "remote" }
		return when {
			":11434" in url || "ollama" in url -> "Ollama ($model)"
			":1234" in url -> "LM Studio ($model)"
			"openrouter.ai" in url -> "OpenRouter ($model)"
			"api.groq.com" in url -> "Groq ($model)"
			else -> "OpenAI API ($model)"
		}
	}

	private companion object {
		const val DEFAULT_LOCAL_OLLAMA_URL = "http://127.0.0.1:11434/v1"
	}
}
