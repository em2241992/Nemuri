package org.nemuri.app.core.ai

import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.reader.domain.NeuralUpscaleModelEntry

data class LlmBackendSpec(
	val mode: AiMode,
	val displayName: String,
	val summary: String,
)

/**
 * Single source of truth for Nemuri's on-demand NPU/GPU upscaler catalog and LLM backend metadata.
 */
object AiModelRegistry {

	const val CUSTOM_UPSCALER_MODEL_ID = "custom_upscale_onnx"

	val upscalerModels: List<NeuralUpscaleModelEntry> = listOf(
		NeuralUpscaleModelEntry(
			id = "real_cugan_2x_conservative",
			title = "Real-CUGAN 2x Conservative",
			subtitle = "Recommended default for B&W manga — halftone & ink-safe gentle denoising • ~4.9 MB",
			fileName = "real_cugan_pro_conservative_up2x.onnx",
			downloadUrl = "https://huggingface.co/Hoshino-Yumetsuki/Real-CUGAN-ONNX/resolve/main/weights_pro/pro-conservative-up2x.onnx?download=true",
			approxSizeBytes = 5_167_729L,
			nativeScale = 2,
			isRecommended = true,
			formatBadge = "ONNX",
		),
		NeuralUpscaleModelEntry(
			id = "swin_unet_art_scan_2x",
			title = "Waifu2x Swin-UNet Art Scan 2x",
			subtitle = "Trained specifically for scanned B&W manga, JPEG artifacts & halftones • ~18.0 MB",
			fileName = "waifu2x_swin_unet_art_scan_noise1_scale2x.onnx",
			downloadUrl = "https://huggingface.co/deepghs/waifu2x_onnx/resolve/main/20250502/onnx_models/swin_unet/art_scan/noise1_scale2x.onnx?download=true",
			approxSizeBytes = 18_905_935L,
			nativeScale = 2,
			isRecommended = true,
			formatBadge = "ONNX",
		),
		NeuralUpscaleModelEntry(
			id = "span_2x_manga",
			title = "SPAN 2x Color & Webtoon",
			subtitle = "Fast SPAN super-resolution for color webtoons, manhwa & covers • ~1.6 MB",
			fileName = "2xHFA2k_LUDVAE_SPAN_fp32_opset17.onnx",
			downloadUrl = "https://huggingface.co/nesaorg/2xHFA2k_LUDVAE_SPAN_fp32_opset17/resolve/main/2xHFA2k_LUDVAE_SPAN_fp32_opset17.onnx?download=true",
			approxSizeBytes = 1_655_053L,
			nativeScale = 2,
			isRecommended = true,
			formatBadge = "ONNX",
		),
		NeuralUpscaleModelEntry(
			id = "waifu2x_upconv7_2x",
			title = "Waifu2x UpConv-7 Anime 2x",
			subtitle = "Fast 2x manga line restoration + denoise • ~2.1 MB",
			fileName = "waifu2x_upconv7_anime_noise1_2x.onnx",
			downloadUrl = "https://huggingface.co/lookx2/waifu2x_upconv7/resolve/main/waifu2x_upconv7_anime_noise1_2x.onnx?download=true",
			approxSizeBytes = 2_212_306L,
			nativeScale = 2,
			formatBadge = "ONNX",
		),
		NeuralUpscaleModelEntry(
			id = "realesr_animevideov3",
			title = "Real-ESRGAN AnimeVideo v3",
			subtitle = "Compact SRVGGNet restoration (feathered 2x downsample) • ~2.4 MB",
			fileName = "realesr_animevideov3_fp32.onnx",
			downloadUrl = "https://huggingface.co/skillsafe-ai/realesr-animevideov3/resolve/main/model.onnx?download=true",
			approxSizeBytes = 2_492_908L,
			nativeScale = 4,
			formatBadge = "ONNX",
		),
		NeuralUpscaleModelEntry(
			id = "waifu2x_cunet_art_2x",
			title = "Waifu2x CUNet Art 2x",
			subtitle = "High-detail color illustration & clean line art • ~4.9 MB",
			fileName = "waifu2x_cunet_art_noise1_scale2x.onnx",
			downloadUrl = "https://huggingface.co/deepghs/waifu2x_onnx/resolve/main/20250502/onnx_models/cunet/art/noise1_scale2x.onnx?download=true",
			approxSizeBytes = 5_178_591L,
			nativeScale = 2,
			formatBadge = "ONNX",
		),
		NeuralUpscaleModelEntry(
			id = CUSTOM_UPSCALER_MODEL_ID,
			title = "Custom Imported Model (.onnx / .tflite)",
			subtitle = "Import a custom RGB super-resolution .onnx or .tflite model",
			fileName = "custom_upscaler.onnx",
			downloadUrl = null,
			approxSizeBytes = 0L,
			nativeScale = 2,
			formatBadge = "Custom",
		),
	)

	val llmBackends: List<LlmBackendSpec> = listOf(
		LlmBackendSpec(AiMode.AUTO, "Auto", "Nano NPU → Local NPU/GPU → Cloud fallback"),
		LlmBackendSpec(AiMode.GEMINI_NANO, "Gemini Nano", "System AICore NPU"),
		LlmBackendSpec(AiMode.LOCAL_MODEL, "Local (NPU/GPU/CPU)", "LiteRT-LM NPU/GPU (.litertlm / .task) — Text, Vision & Embeddings"),
		LlmBackendSpec(AiMode.GEMINI_API, "Cloud / LAN (Gemini API)", "Google Gemini REST API using encrypted user key"),
		LlmBackendSpec(AiMode.REMOTE_OPENAI, "Cloud / LAN (Ollama / OpenAI)", "Custom local LAN or OpenAI-compatible endpoint"),
	)
}
