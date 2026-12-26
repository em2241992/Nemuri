package org.koitharu.kotatsu.reader.domain

enum class NeuralAccelerator(val key: String, val label: String, val subtitle: String) {
	AUTO("AUTO", "Auto (NPU → GPU → CPU)", "Tries NPU (QNN/LiteRT/NNAPI), then GPU (FP16), then XNNPACK CPU"),
	NPU("NPU", "NPU", "Qualcomm QNN HTP / LiteRT NPU / NNAPI with safe GPU & CPU fallback"),
	GPU("GPU", "GPU", "LiteRT OpenCL/GL FP16 / NNAPI GPU delegate with CPU fallback"),
	CPU("CPU", "CPU", "Multi-core ARM NEON / XNNPACK execution"),
	;

	companion object {
		fun fromKey(key: String?): NeuralAccelerator = when (key?.uppercase()) {
			"NPU", "NNAPI" -> NPU
			"GPU" -> GPU
			"CPU", "XNNPACK" -> CPU
			else -> AUTO
		}
	}
}

data class NeuralUpscaleModelEntry(
	val id: String,
	val title: String,
	val subtitle: String,
	val fileName: String,
	val downloadUrl: String?,
	val approxSizeBytes: Long,
	val nativeScale: Int,
	val targetOutputScale: Int = 2,
	val isRecommended: Boolean = false,
	val formatBadge: String = "ONNX",
	val expectedSha256: String? = null,
)

data class NeuralModelDownloadState(
	val activeModelId: String? = null,
	val downloadedBytes: Long = 0L,
	val totalBytes: Long = 0L,
	val error: String? = null,
)

enum class UpscalePriority {
	VISIBLE_NOW,
	LOOKAHEAD,
}

enum class NpuHiResPolicy(
	val key: String,
	val shortLabel: String,
	val description: String,
) {
	SKIP_1400PX(
		key = "SKIP_1400PX",
		shortLabel = "Skip ≥1400px",
		description = "Bypass NPU on already sharp >= 1400px wide pages for maximum battery & speed (Default)",
	),
	CLAMP_1000PX_RECONSTRUCT(
		key = "CLAMP_1000PX_RECONSTRUCT",
		shortLabel = "Reconstruct All",
		description = "Clamp wide pages to 1000px and reconstruct via 2x NPU to 2000px for crisp ink lines",
	),
	;

	companion object {
		fun fromKey(key: String?): NpuHiResPolicy = when (key?.uppercase()) {
			"CLAMP_1000PX_RECONSTRUCT" -> CLAMP_1000PX_RECONSTRUCT
			else -> SKIP_1400PX
		}
	}
}

enum class NpuRamResidency(
	val key: String,
	val shortLabel: String,
	val description: String,
) {
	READER_OPEN(
		key = "READER_OPEN",
		shortLabel = "Warm While Reader Open",
		description = "Unloads upscaler session when exiting Reader (Default)",
	),
	TTL_5_MIN(
		key = "TTL_5_MIN",
		shortLabel = "5-Min Idle TTL",
		description = "Keeps QNN/ORT upscaler session warm for 5 minutes between chapters",
	),
	PINNED(
		key = "PINNED",
		shortLabel = "Always Pinned in RAM",
		description = "Keeps upscaler session pinned until Android signals memory pressure",
	),
	;

	companion object {
		fun fromKey(key: String?): NpuRamResidency = when (key?.uppercase()) {
			"TTL_5_MIN" -> TTL_5_MIN
			"PINNED" -> PINNED
			else -> READER_OPEN
		}
	}
}

