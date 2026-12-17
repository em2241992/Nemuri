package org.koitharu.kotatsu.ai.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import org.koitharu.kotatsu.ai.domain.LocalLlmCatalogEntry
import org.koitharu.kotatsu.ai.domain.LocalModelDownloadState
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.core.prefs.AppSettings
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Manages user-downloaded and imported on-device `.litertlm` models stored in [Context.filesDir]
 * so weights are never bundled in the APK and are never silently evicted by OS cache cleanup.
 */
@Singleton
class LocalModelManager @Inject constructor(
	@ApplicationContext private val context: Context,
	@BaseHttpClient private val okHttpClientProvider: Provider<OkHttpClient>,
	private val settings: AppSettings,
	private val secretStore: AiSecretStore,
) {

	private val modelsDir: File
		get() = File(context.filesDir, "ai_models").apply { mkdirs() }

	private val allCatalogEntries: List<LocalLlmCatalogEntry> = listOf(
		LocalLlmCatalogEntry(
			id = "qwen3_1_7b_int4",
			title = "Qwen 3 1.7B Instruct INT4",
			subtitle = "Recommended balanced LiteRT-LM (great CJK & recaps) • ~932 MB • 6 GB+ RAM",
			fileName = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/main/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm?download=true",
			approxSizeBytes = 977_184_032L,
			minRamMb = 1400,
			isRecommended = true,
			hardwareBadge = "[NPU / GPU]",
			isRecommendedForRecaps = true,
		),
		LocalLlmCatalogEntry(
			id = "gemma4_e2b_it",
			title = "Gemma 4 E2B IT (Vision)",
			subtitle = "Multimodal LiteRT NPU/GPU for Text + Offline Page OCR Vision • ~2.37 GB",
			fileName = "gemma-4-E2B-it.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm?download=true",
			approxSizeBytes = 2_481_831_936L,
			minRamMb = 2400,
			isRecommended = true,
			hardwareBadge = "[NPU / GPU]",
			supportsVision = true,
			isRecommendedForRecaps = true,
		),
		LocalLlmCatalogEntry(
			id = "qwen3_0_6b_int4",
			title = "Qwen 3 0.6B INT4 (Compact)",
			subtitle = "Ultra-light fast LiteRT-LM for low-RAM devices • ~328 MB • 4 GB+ RAM",
			fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm?download=true",
			approxSizeBytes = 343_490_560L,
			minRamMb = 900,
			hardwareBadge = "[NPU / GPU]",
			isRecommendedForRecaps = false,
		),
		LocalLlmCatalogEntry(
			id = "qwen3_5_2b_int8",
			title = "Qwen 3.5 2B INT8 (GPU)",
			subtitle = "Hybrid GatedDeltaNet GPU-composite LiteRT-LM • ~1.95 GB • 8 GB+ RAM",
			fileName = "Qwen3.5-2B_int8_gpu_composite_v0200.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen3.5-2B/resolve/main/Qwen3.5-2B_int8_gpu_composite_v0200.litertlm?download=true",
			approxSizeBytes = 2_042_986_496L,
			minRamMb = 2200,
			hardwareBadge = "[GPU / CPU]",
			isRecommendedForRecaps = true,
		),
		LocalLlmCatalogEntry(
			id = "qwen3_5_4b_int4",
			title = "Qwen 3.5 4B INT4 (Flagship)",
			subtitle = "Flagship reasoning & detailed recaps (Adreno GPU composite) • ~2.57 GB • 12 GB RAM",
			fileName = "Qwen3.5-4B_mixed_int4_gpu_composite_v0200.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen3.5-4B/resolve/main/Qwen3.5-4B_mixed_int4_gpu_composite_v0200.litertlm?download=true",
			approxSizeBytes = 2_698_231_808L,
			minRamMb = 3600,
			hardwareBadge = "[GPU / CPU]",
			isRecommendedForRecaps = true,
		),
		LocalLlmCatalogEntry(
			id = "gemma4_e4b_it",
			title = "Gemma 4 E4B IT (Flagship Vision)",
			subtitle = "Flagship Multimodal Text + Manga Vision encoder • ~3.32 GB • 12 GB+ RAM",
			fileName = "gemma-4-E4B-it.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm?download=true",
			approxSizeBytes = 3_486_040_064L,
			minRamMb = 4400,
			hardwareBadge = "[NPU / GPU]",
			supportsVision = true,
			isRecommendedForRecaps = true,
		),
		LocalLlmCatalogEntry(
			id = "qwen2_5_1_5b_it_q8",
			title = "Qwen 2.5 1.5B Instruct Q8",
			subtitle = "Legacy 8-bit LiteRT NPU/GPU fallback • ~1.49 GB • 8–12 GB+ RAM",
			fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm?download=true",
			approxSizeBytes = 1_597_922_856L,
			minRamMb = 1800,
			hardwareBadge = "[NPU / GPU]",
			isRecommendedForRecaps = true,
		),
		LocalLlmCatalogEntry(
			id = EMBEDDING_MODEL_ID,
			title = "EmbeddingGemma 2 270M (Resonance)",
			subtitle = "Dedicated offline semantic vector model for Story Resonance search • ~157 MB",
			fileName = "embeddinggemma-2-text-270m.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/resolve/main/embeddinggemma-2-text-270m.litertlm?download=true",
			approxSizeBytes = 164_626_432L,
			minRamMb = 800,
			hardwareBadge = "[EMBED]",
			isEmbeddingModel = true,
			isRecommendedForRecaps = false,
		),
		LocalLlmCatalogEntry(
			id = CUSTOM_MODEL_ID,
			title = "Custom Imported Model (.litertlm / .task)",
			subtitle = "Import a user-provided LiteRT-LM (.litertlm or .task) model from storage",
			fileName = "custom_user_model.litertlm",
			downloadUrl = null,
			approxSizeBytes = 0L,
			minRamMb = 1100,
			hardwareBadge = "[NPU / GPU]",
		),
	)

	val catalog: List<LocalLlmCatalogEntry>
		get() = allCatalogEntries.filter { isSocCompatible(it.requiredSocModel) }.map { entry ->
			if (entry.id == CUSTOM_MODEL_ID) {
				val customFile = resolveCustomModelFile()
				entry.copy(
					fileName = customFile?.name ?: entry.fileName,
					hardwareBadge = "[NPU / GPU]",
				)
			} else {
				entry
			}
		}

	private fun resolveCustomModelFile(): File? = CUSTOM_MODEL_FILENAMES
		.asSequence()
		.map { File(modelsDir, it) }
		.firstOrNull { it.isFile && it.length() > MIN_VALID_MODEL_BYTES }

	private fun isSocCompatible(requiredSoc: String?): Boolean {
		if (requiredSoc.isNullOrBlank()) return true
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
		val soc = Build.SOC_MODEL.orEmpty()
		if (soc.equals(requiredSoc, ignoreCase = true) || soc.contains(requiredSoc, ignoreCase = true)) {
			return true
		}
		return requiredSoc.equals("SM8750", ignoreCase = true) && Build.MODEL.startsWith("SM-S93", ignoreCase = true)
	}

	private val _downloadState = MutableStateFlow(LocalModelDownloadState())
	val downloadState: StateFlow<LocalModelDownloadState> = _downloadState.asStateFlow()

	private val _inventoryVersion = MutableStateFlow(0)
	val inventoryVersion: StateFlow<Int> = _inventoryVersion.asStateFlow()

	@Volatile
	private var activeCall: Call? = null

	@Volatile
	private var downloadCancelled = false

	private val downloadHttpClient: OkHttpClient by lazy {
		okHttpClientProvider.get().newBuilder()
			.connectTimeout(30L, TimeUnit.SECONDS)
			.readTimeout(120L, TimeUnit.SECONDS)
			.writeTimeout(30L, TimeUnit.SECONDS)
			.followRedirects(true)
			.followSslRedirects(true)
			.build()
	}

	fun findEntry(modelId: String): LocalLlmCatalogEntry? =
		catalog.firstOrNull { it.id == modelId }

	fun isModelDownloaded(modelId: String): Boolean =
		getModelFile(modelId) != null

	fun getModelFile(modelId: String): File? {
		if (modelId == CUSTOM_MODEL_ID) {
			return resolveCustomModelFile()
		}
		val entry = findEntry(modelId) ?: return null
		val file = File(modelsDir, entry.fileName)
		return file.takeIf { it.isFile && it.length() > MIN_VALID_MODEL_BYTES }
	}

	fun getDownloadedSizeBytes(modelId: String): Long =
		getModelFile(modelId)?.length() ?: 0L

	fun totalDiskUsageBytes(): Long =
		modelsDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

	fun resolveActiveReadyModel(): Pair<LocalLlmCatalogEntry, File>? {
		val selectedId = normalizeModelId(settings.aiLocalModelId)
		if (selectedId.isNotBlank()) {
			val selectedEntry = findEntry(selectedId)
			if (selectedEntry != null && !selectedEntry.isEmbeddingModel) {
				getModelFile(selectedId)?.let { file ->
					if (settings.aiLocalModelId != selectedId) {
						settings.aiLocalModelId = selectedId
					}
					return selectedEntry to file
				}
			}
		}
		for (entry in catalog) {
			if (entry.isEmbeddingModel) continue
			getModelFile(entry.id)?.let { file ->
				if (settings.aiLocalModelId != entry.id) {
					settings.aiLocalModelId = entry.id
				}
				return entry to file
			}
		}
		// Stale model ID on disk (e.g. user deleted .litertlm file): clear stale selection and fall back to Auto.
		if (selectedId.isNotBlank()) {
			settings.aiLocalModelId = ""
		}
		if (settings.aiMode.equals(org.koitharu.kotatsu.ai.domain.AiMode.LOCAL_MODEL.key, ignoreCase = true)) {
			settings.aiMode = org.koitharu.kotatsu.ai.domain.AiMode.AUTO.key
		}
		return null
	}

	fun resolveReadyVisionModel(): Pair<LocalLlmCatalogEntry, File>? {
		val selectedId = normalizeModelId(settings.aiLocalModelId)
		if (selectedId.isNotBlank()) {
			val selectedEntry = findEntry(selectedId)
			if (selectedEntry != null && selectedEntry.supportsVision) {
				getModelFile(selectedId)?.let { return selectedEntry to it }
			}
		}
		for (entry in catalog) {
			if (!entry.supportsVision) continue
			getModelFile(entry.id)?.let { return entry to it }
		}
		return null
	}

	fun resolveReadyEmbeddingModel(): File? = getModelFile(EMBEDDING_MODEL_ID)

	suspend fun downloadModel(modelId: String): Result<File> = withContext(Dispatchers.IO) {
		val entry = findEntry(modelId)
			?: return@withContext Result.failure(IllegalArgumentException("Unknown model: $modelId"))
		val url = entry.downloadUrl
			?: return@withContext Result.failure(IllegalStateException("This slot only supports local file import"))
		if (_downloadState.value.activeModelId != null) {
			return@withContext Result.failure(IllegalStateException("Another model download is already in progress"))
		}

		val dir = modelsDir
		val requiredBytes = entry.approxSizeBytes + 64L * 1024L * 1024L
		val availBytes = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
		if (availBytes < requiredBytes) {
			return@withContext Result.failure(
				IOException("Not enough free storage (${availBytes / (1024 * 1024)} MB free, need ~${requiredBytes / (1024 * 1024)} MB)"),
			)
		}

		val targetFile = File(dir, entry.fileName)
		val partFile = File(dir, "${entry.fileName}.part")
		partFile.delete()
		downloadCancelled = false

		_downloadState.value = LocalModelDownloadState(
			activeModelId = modelId,
			downloadedBytes = 0L,
			totalBytes = entry.approxSizeBytes,
			error = null,
		)

		runCatching {
			HuggingFaceDownloadHelper.executeGet(
				client = downloadHttpClient,
				initialUrl = url,
				hfToken = secretStore.getHuggingFaceToken(),
				onCallCreated = { activeCall = it },
			).use { resp ->
				if (!resp.isSuccessful) {
					val authHint = if (resp.code == 401 || resp.code == 403) {
						" (authentication required — add a HuggingFace token in AI Settings)"
					} else {
						""
					}
					error("HTTP ${resp.code} while downloading ${entry.title}$authHint")
				}
				val body = resp.body
				val total = body.contentLength().takeIf { it > 0L } ?: entry.approxSizeBytes
				_downloadState.update { it.copy(totalBytes = total) }

				var copied = 0L
				var lastEmitAt = 0L
				val header = ByteArray(64)
				var headerLen = 0
				val digest = MessageDigest.getInstance("SHA-256")
				val buffer = ByteArray(64 * 1024)
				body.byteStream().use { input ->
					FileOutputStream(partFile).use { output ->
						while (true) {
							if (downloadCancelled) {
								error("Download cancelled")
							}
							val read = input.read(buffer)
							if (read < 0) break
							if (headerLen < header.size) {
								val take = minOf(header.size - headerLen, read)
								System.arraycopy(buffer, 0, header, headerLen, take)
								headerLen += take
							}
							digest.update(buffer, 0, read)
							output.write(buffer, 0, read)
							copied += read
							val now = System.currentTimeMillis()
							if (now - lastEmitAt >= 150L) {
								lastEmitAt = now
								_downloadState.update { it.copy(downloadedBytes = copied) }
							}
						}
						output.flush()
					}
				}
				if (copied < MIN_VALID_MODEL_BYTES) {
					error("Downloaded file is unexpectedly small ($copied bytes)")
				}
				ModelFileValidator.validateMagicHeader(header, headerLen, entry.fileName)?.let { err ->
					error(err)
				}
				ModelFileValidator.verifySha256(
					ModelFileValidator.sha256Hex(digest.digest()),
					entry.expectedSha256,
				)?.let { err ->
					error(err)
				}
				if (targetFile.exists()) {
					targetFile.delete()
				}
				if (!partFile.renameTo(targetFile)) {
					partFile.copyTo(targetFile, overwrite = true)
					partFile.delete()
				}
				if (!entry.isEmbeddingModel) {
					settings.aiLocalModelId = modelId
				}
				_inventoryVersion.update { it + 1 }
				_downloadState.value = LocalModelDownloadState()
				targetFile
			}
		}.onFailure { err ->
			partFile.delete()
			_downloadState.value = LocalModelDownloadState(
				activeModelId = null,
				error = if (downloadCancelled) null else (err.localizedMessage ?: "Download failed"),
			)
		}.also {
			activeCall = null
		}
	}

	fun cancelDownload() {
		downloadCancelled = true
		activeCall?.cancel()
		modelsDir.listFiles { _, name -> name.endsWith(".part") }?.forEach { it.delete() }
		_downloadState.value = LocalModelDownloadState()
	}

	suspend fun importModelFromUri(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
		val dir = modelsDir
		val displayName = resolveDisplayName(uri)
		val tempPartFile = File(dir, "custom_user_model.import.part")
		tempPartFile.delete()
		runCatching {
			val input = context.contentResolver.openInputStream(uri)
				?: error("Unable to open selected file")
			var copied = 0L
			val headerPrefix = ByteArray(64)
			var headerBytesRead = 0
			val buffer = ByteArray(64 * 1024)
			input.use { stream ->
				FileOutputStream(tempPartFile).use { output ->
					while (true) {
						val read = stream.read(buffer)
						if (read < 0) break
						if (headerBytesRead < headerPrefix.size) {
							val toCopy = minOf(headerPrefix.size - headerBytesRead, read)
							System.arraycopy(buffer, 0, headerPrefix, headerBytesRead, toCopy)
							headerBytesRead += toCopy
						}
						output.write(buffer, 0, read)
						copied += read
					}
					output.flush()
				}
			}
			if (copied < MIN_VALID_MODEL_BYTES) {
				error("Selected file is smaller than 1 MB and is not a valid LLM model")
			}
			val isGgufMagic = headerBytesRead >= 4 &&
				headerPrefix[0] == 'G'.code.toByte() &&
				headerPrefix[1] == 'G'.code.toByte() &&
				headerPrefix[2] == 'U'.code.toByte() &&
				headerPrefix[3] == 'F'.code.toByte()
			if (isGgufMagic || displayName.endsWith(".gguf", ignoreCase = true)) {
				error("Direct .gguf weights are not supported by LiteRT-LM; serve GGUF models via Ollama or LM Studio instead.")
			}
			val targetFileName = if (displayName.endsWith(".task", ignoreCase = true)) {
				CUSTOM_TASK_FILE
			} else {
				CUSTOM_LITERTLM_FILE
			}
			ModelFileValidator.validateMagicHeader(headerPrefix, headerBytesRead, targetFileName)?.let { err ->
				error(err)
			}
			// Remove any previously imported custom format so only one active custom slot exists on disk.
			CUSTOM_MODEL_FILENAMES.forEach { oldName ->
				if (oldName != targetFileName) {
					File(dir, oldName).delete()
				}
			}
			val targetFile = File(dir, targetFileName)
			if (targetFile.exists()) targetFile.delete()
			if (!tempPartFile.renameTo(targetFile)) {
				tempPartFile.copyTo(targetFile, overwrite = true)
				tempPartFile.delete()
			}
			settings.aiLocalModelId = CUSTOM_MODEL_ID
			_inventoryVersion.update { it + 1 }
			targetFile
		}.onFailure {
			tempPartFile.delete()
		}
	}

	private fun resolveDisplayName(uri: Uri): String {
		runCatching {
			context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
				?.use { cursor ->
					if (cursor.moveToFirst()) {
						val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
						if (idx >= 0) {
							return cursor.getString(idx).orEmpty()
						}
					}
				}
		}
		return uri.lastPathSegment.orEmpty()
	}

	fun deleteModel(modelId: String): Boolean {
		val deleted = if (modelId == CUSTOM_MODEL_ID) {
			var anyDeleted = false
			CUSTOM_MODEL_FILENAMES.forEach { fileName ->
				val f = File(modelsDir, fileName)
				val p = File(modelsDir, "$fileName.part")
				if ((f.exists() && f.delete()) || (p.exists() && p.delete())) {
					anyDeleted = true
				}
			}
			File(modelsDir, "custom_user_model.import.part").delete()
			anyDeleted
		} else {
			val entry = findEntry(modelId) ?: return false
			val targetFile = File(modelsDir, entry.fileName)
			val partFile = File(modelsDir, "${entry.fileName}.part")
			(targetFile.exists() && targetFile.delete()) || (partFile.exists() && partFile.delete())
		}
		if (deleted) {
			if (settings.aiLocalModelId == modelId || !isModelDownloaded(settings.aiLocalModelId)) {
				val replacement = catalog.firstOrNull { it.id != modelId && isModelDownloaded(it.id) }
				if (replacement != null) {
					settings.aiLocalModelId = replacement.id
				} else {
					settings.aiLocalModelId = ""
					if (settings.aiMode.equals(org.koitharu.kotatsu.ai.domain.AiMode.LOCAL_MODEL.key, ignoreCase = true)) {
						settings.aiMode = org.koitharu.kotatsu.ai.domain.AiMode.AUTO.key
					}
				}
			}
			_inventoryVersion.update { it + 1 }
		}
		return deleted
	}

	companion object {
		const val CUSTOM_MODEL_ID = "custom_imported"
		const val EMBEDDING_MODEL_ID = "embeddinggemma_2_270m"
		private const val CUSTOM_LITERTLM_FILE = "custom_user_model.litertlm"
		private const val CUSTOM_TASK_FILE = "custom_user_model.task"
		private val CUSTOM_MODEL_FILENAMES = listOf(
			CUSTOM_LITERTLM_FILE,
			CUSTOM_TASK_FILE,
		)
		private const val MIN_VALID_MODEL_BYTES = 1_048_576L

		fun normalizeModelId(modelId: String): String = when (modelId.trim()) {
			"qwen2_5_coder_1_5b_int4",
			"smollm2_360m_it",
			"deepseek_r1_qwen_1_5b_q8",
			"lfm3_1_7b_int4",
			"qwen2_5_1_5b_gguf",
			"qwen2_5_3b_gguf",
			"smollm2_1_7b_gguf",
			"llama3_2_1b_gguf", -> "qwen3_1_7b_int4"
			else -> modelId.trim()
		}
	}
}
