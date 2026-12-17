package org.koitharu.kotatsu.ai.domain

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GeminiNanoClient @Inject constructor() {

	suspend fun checkAvailability(): NanoAvailability = NanoAvailability.UNAVAILABLE

	suspend fun checkDiagnostics(forceRefresh: Boolean = false): NanoDiagnostics = NanoDiagnostics(
		availability = NanoAvailability.UNAVAILABLE,
		detailMessage = "Gemini Nano requires Google AICore (included in the GitHub build).",
	)

	suspend fun triggerDownload(onProgress: (Long) -> Unit = {}): Result<Unit> =
		Result.failure(UnsupportedOperationException("Gemini Nano requires AICore (GitHub build)"))

	suspend fun ping(): Result<Pair<String, String>> =
		Result.failure(UnsupportedOperationException("Gemini Nano requires AICore (GitHub build)"))

	suspend fun generate(prompt: String, maxOutputTokens: Int? = null): Result<String> =
		Result.failure(UnsupportedOperationException("Gemini Nano requires AICore (GitHub build)"))

	suspend fun summarize(
		articleText: String,
		fallbackPrompt: String,
		recapDepth: RecapDepth = RecapDepth.DETAILED,
		maxOutputTokens: Int? = null,
	): Result<Pair<String, String>> =
		Result.failure(UnsupportedOperationException("Gemini Nano requires AICore (GitHub build)"))
}
