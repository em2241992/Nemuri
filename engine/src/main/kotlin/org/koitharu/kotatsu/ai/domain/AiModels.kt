package org.koitharu.kotatsu.ai.domain

enum class RecapDepth(
	val key: String,
	val shortLabel: String,
	val label: String,
	val description: String,
) {
	BRIEF(
		key = "BRIEF",
		shortLabel = "Brief",
		label = "Brief (Safe Teaser)",
		description = "Atmospheric reminder of premise and arc position without major plot twists or character fates",
	),
	DETAILED(
		key = "DETAILED",
		shortLabel = "Detailed",
		label = "Detailed (Story & Characters So Far)",
		description = "Names characters, key relationships, faction conflicts, and events strictly at or before your last read chapter",
	),
	;

	companion object {
		fun fromKey(key: String?): RecapDepth =
			entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DETAILED
	}
}

enum class AiMode(val key: String, val label: String) {
	OFF("OFF", "Off"),
	AUTO("AUTO", "Auto"),
	GEMINI_NANO("GEMINI_NANO", "Gemini Nano"),
	LOCAL_MODEL("LOCAL_MODEL", "Local (NPU/GPU/CPU)"),
	REMOTE_OPENAI("REMOTE_OPENAI", "Ollama / OpenAI"),
	GEMINI_API("GEMINI_API", "Gemini API"),
	;

	companion object {
		fun fromKey(key: String?): AiMode = entries.firstOrNull { it.key == key } ?: AUTO
	}
}

enum class LocalLlmAccelerator(
	val key: String,
	val label: String,
	val shortLabel: String,
) {
	AUTO("AUTO", "Auto (NPU First)", "Auto"),
	NPU("NPU", "Hexagon NPU (LiteRT)", "NPU"),
	GPU("GPU", "Adreno GPU (OpenCL/Vulkan)", "GPU"),
	CPU("CPU", "ARM CPU (Multi-Core XNNPACK)", "CPU"),
	;

	companion object {
		fun fromKey(key: String?): LocalLlmAccelerator =
			entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: AUTO
	}
}

data class LocalLlmCatalogEntry(
	val id: String,
	val title: String,
	val subtitle: String,
	val fileName: String,
	val downloadUrl: String?,
	val approxSizeBytes: Long,
	val minRamMb: Int,
	val isRecommended: Boolean = false,
	val requiredSocModel: String? = null,
	val hardwareBadge: String = "[NPU / GPU]",
	val supportsVision: Boolean = false,
	val isEmbeddingModel: Boolean = false,
	val isRecommendedForRecaps: Boolean = true,
	val expectedSha256: String? = null,
) {
	val isGguf: Boolean
		get() = fileName.endsWith(".gguf", ignoreCase = true)
}

data class LocalModelDownloadState(
	val activeModelId: String? = null,
	val downloadedBytes: Long = 0L,
	val totalBytes: Long = 0L,
	val error: String? = null,
)

enum class NanoAvailability(val label: String) {
	AVAILABLE("Ready (AICore)"),
	DOWNLOADABLE("Downloadable (AICore)"),
	DOWNLOADING("Downloading…"),
	AICORE_INSTALLED_RESTRICTED("AICore Installed (Restricted)"),
	UNAVAILABLE("Unavailable on device"),
}

data class NanoDiagnostics(
	val availability: NanoAvailability,
	val detailMessage: String,
	val activeProfileLabel: String? = null,
	val aiCoreVersionName: String? = null,
	val supportsOpenPrompt: Boolean = false,
	val supportsSummarization: Boolean = false,
	val isAiCorePackageInstalled: Boolean = false,
	val deviceModelLabel: String = "",
)

data class AiGenerationResult(
	val text: String,
	val engineUsed: String,
	val isAiGenerated: Boolean,
)

data class AiConnectionTestResult(
	val ok: Boolean,
	val engineName: String,
	val message: String,
	val latencyMs: Long,
)

enum class LocalLlmRamResidency(
	val key: String,
	val shortLabel: String,
	val description: String,
) {
	UNLOAD_IN_READER(
		key = "UNLOAD_IN_READER",
		shortLabel = "Unload in Reader",
		description = "Unloads weights when opening Reader to keep max RAM free (Default)",
	),
	TTL_5_MIN(
		key = "TTL_5_MIN",
		shortLabel = "5-Min Idle TTL",
		description = "Keeps Local LLM warm in RAM for 5 minutes after last recap or prompt",
	),
	PINNED(
		key = "PINNED",
		shortLabel = "Keep Pinned",
		description = "Keeps Local LLM warm in RAM until Android reports low memory",
	),
	;

	companion object {
		fun fromKey(key: String?): LocalLlmRamResidency = when (key?.uppercase()) {
			"TTL_5_MIN" -> TTL_5_MIN
			"PINNED" -> PINNED
			else -> UNLOAD_IN_READER
		}
	}
}

enum class WhereWasIPrefetchMode(
	val key: String,
	val shortLabel: String,
	val description: String,
) {
	ON_TAP_ONLY(
		key = "ON_TAP_ONLY",
		shortLabel = "Off: On-Tap Only",
		description = "Opens cached recaps instantly and generates uncached recaps only when tapped",
	),
	SMART_STALE_LOCAL_ONLY(
		key = "SMART_STALE_LOCAL_ONLY",
		shortLabel = "Smart Stale: Local & Nano Only",
		description = "Quietly warms Brief recaps on Local/Nano when 3+ chapters read and stale (3+ days) or behind",
	),
	SMART_STALE_ALL(
		key = "SMART_STALE_ALL",
		shortLabel = "Smart Stale: Local + Cloud Flash-Lite",
		description = "Quietly warms Brief recaps on Local/Nano or low-latency Cloud Flash backends",
	),
	;

	companion object {
		fun fromKey(key: String?): WhereWasIPrefetchMode = when (key?.uppercase()) {
			"SMART_STALE_LOCAL_ONLY" -> SMART_STALE_LOCAL_ONLY
			"SMART_STALE_ALL" -> SMART_STALE_ALL
			else -> ON_TAP_ONLY
		}
	}
}
