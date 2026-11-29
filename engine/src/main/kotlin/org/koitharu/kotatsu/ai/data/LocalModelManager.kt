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
			id = "gemma4_e2b_it",
			title = "Gemma 4 E2B Instruct",
			subtitle = "Recommended LiteRT NPU/GPU • ~2.41 GB • 8 GB+ RAM",
			fileName = "gemma-4-E2B-it.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm?download=true",
			approxSizeBytes = 2_588_147_712L,
			minRamMb = 2200,
			isRecommended = true,
			hardwareBadge = "[NPU / GPU]",
		),
		LocalLlmCatalogEntry(
			id = "qwen3_0_6b_int4",
			title = "Qwen 3 0.6B Instruct INT4",
			subtitle = "Ultra-fast ungated LiteRT NPU/GPU • ~328 MB • 4 GB+ RAM",
			fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm?download=true",
			approxSizeBytes = 343_490_560L,
			minRamMb = 900,
			hardwareBadge = "[NPU / GPU]",
		),
		LocalLlmCatalogEntry(
			id = "smollm2_360m_it",
			title = "SmolLM2 360M Instruct",
			subtitle = "Ultra-light LiteRT NPU/GPU • ~356 MB • 6 GB+ RAM",
			fileName = "SmolLM2_360M_instruct.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/SmolLM2-360M-Instruct/resolve/main/SmolLM2_360M_instruct.litertlm?download=true",
			approxSizeBytes = 373_719_040L,
			minRamMb = 900,
			hardwareBadge = "[NPU / GPU]",
		),
		LocalLlmCatalogEntry(
			id = "qwen2_5_coder_1_5b_int4",
			title = "Qwen 2.5 1.5B INT4",
			subtitle = "Balanced 4-bit LiteRT NPU/GPU • ~1.04 GB • 8 GB+ RAM",
			fileName = "Qwen2.5-Coder-1.5B-Instruct_int4.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-Coder-1.5B-Instruct/resolve/main/Qwen2.5-Coder-1.5B-Instruct_int4.litertlm?download=true",
			approxSizeBytes = 1_118_076_928L,
			minRamMb = 1400,
			hardwareBadge = "[NPU / GPU]",
		),
		LocalLlmCatalogEntry(
			id = "lfm3_1_7b_int4",
			title = "Liquid LFM3 1.7B INT4",
			subtitle = "High-quality LiteRT NPU/GPU recap synthesis • ~1.34 GB",
			fileName = "LFM3-1.7B_mixed_int4_ekv2048.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/LFM3-1.7B-LiteRT/resolve/main/LFM3-1.7B_mixed_int4_ekv2048.litertlm?download=true",
			approxSizeBytes = 1_441_620_928L,
			minRamMb = 1600,
			hardwareBadge = "[NPU / GPU]",
		),
		LocalLlmCatalogEntry(
			id = "qwen2_5_1_5b_it_q8",
			title = "Qwen 2.5 1.5B Instruct Q8",
			subtitle = "High precision 8-bit LiteRT NPU/GPU • ~1.49 GB • 8–12 GB+ RAM",
			fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm?download=true",
			approxSizeBytes = 1_597_922_856L,
			minRamMb = 1800,
			hardwareBadge = "[NPU / GPU]",
		),
		LocalLlmCatalogEntry(
			id = "deepseek_r1_qwen_1_5b_q8",
			title = "DeepSeek-R1 Distill Qwen 1.5B Q8",
			subtitle = "Ungated LiteRT NPU/GPU reasoning • ~1.71 GB • 8 GB+ RAM",
			fileName = "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm",
			downloadUrl = "https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm?download=true",
			approxSizeBytes = 1_833_451_520L,
			minRamMb = 2000,
			hardwareBadge = "[NPU / GPU]",
		),
		LocalLlmCatalogEntry(
			id = "qwen2_5_1_5b_gguf",
			title = "Qwen 2.5 1.5B Instruct GGUF (Q4_K_M)",
			subtitle = "Portable GGUF Q4_K_M • Auto-bridged Adreno GPU / CPU • ~1.04 GB",
			fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
			downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true",
			approxSizeBytes = 1_117_320_736L,
			minRamMb = 1400,
			hardwareBadge = "[GPU / CPU]",
		),
		LocalLlmCatalogEntry(
			id = "qwen2_5_3b_gguf",
			title = "Qwen 2.5 3B Instruct GGUF (Q4_K_M)",
			subtitle = "Rich narrative recap GGUF Q4_K_M • Adreno GPU / CPU • ~1.96 GB",
			fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
			downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf?download=true",
			approxSizeBytes = 2_104_932_768L,
			minRamMb = 2400,
			hardwareBadge = "[GPU / CPU]",
		),
		LocalLlmCatalogEntry(
			id = "smollm2_1_7b_gguf",
			title = "SmolLM2 1.7B Instruct GGUF (Q4_K_M)",
			subtitle = "Fast GGUF Q4_K_M • Auto-bridged Adreno GPU / CPU • ~1.01 GB",
			fileName = "SmolLM2-1.7B-Instruct-Q4_K_M.gguf",
			downloadUrl = "https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF/resolve/main/SmolLM2-1.7B-Instruct-Q4_K_M.gguf?download=true",
			approxSizeBytes = 1_055_609_824L,
			minRamMb = 1400,
			hardwareBadge = "[GPU / CPU]",
		),
		LocalLlmCatalogEntry(
			id = "llama3_2_1b_gguf",
			title = "Llama 3.2 1B Instruct GGUF (Q4_K_M)",
			subtitle = "Compact GGUF Q4_K_M • Auto-bridged Adreno GPU / CPU • ~770 MB",
			fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
			downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf?download=true",
			approxSizeBytes = 807_694_464L,
			minRamMb = 1200,
			hardwareBadge = "[GPU / CPU]",
		),
		LocalLlmCatalogEntry(
			id = CUSTOM_MODEL_ID,
			title = "Custom Imported Model (.litertlm / .task / .gguf)",
			subtitle = "Import a user-provided .litertlm, .task, or .gguf model from storage",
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
				val isCustomGguf = customFile?.name?.endsWith(".gguf", ignoreCase = true) == true
				entry.copy(
					fileName = customFile?.name ?: entry.fileName,
					hardwareBadge = if (isCustomGguf) "[GPU / CPU]" else "[NPU / GPU]",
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
		val selectedId = settings.aiLocalModelId
		if (selectedId.isNotBlank()) {
			getModelFile(selectedId)?.let { file ->
				findEntry(selectedId)?.let { return it to file }
			}
		}
		for (entry in catalog) {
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
				val buffer = ByteArray(64 * 1024)
				body.byteStream().use { input ->
					FileOutputStream(partFile).use { output ->
						while (true) {
							if (downloadCancelled) {
								error("Download cancelled")
							}
							val read = input.read(buffer)
							if (read < 0) break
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
				if (targetFile.exists()) {
					targetFile.delete()
				}
				if (!partFile.renameTo(targetFile)) {
					partFile.copyTo(targetFile, overwrite = true)
					partFile.delete()
				}
				settings.aiLocalModelId = modelId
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
			var headerPrefix = ByteArray(4)
			var headerBytesRead = 0
			val buffer = ByteArray(64 * 1024)
			input.use { stream ->
				FileOutputStream(tempPartFile).use { output ->
					while (true) {
						val read = stream.read(buffer)
						if (read < 0) break
						if (headerBytesRead < 4) {
							val toCopy = minOf(4 - headerBytesRead, read)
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
			val isGgufMagic = headerBytesRead == 4 &&
				headerPrefix[0] == 'G'.code.toByte() &&
				headerPrefix[1] == 'G'.code.toByte() &&
				headerPrefix[2] == 'U'.code.toByte() &&
				headerPrefix[3] == 'F'.code.toByte()
			val targetFileName = when {
				isGgufMagic || displayName.endsWith(".gguf", ignoreCase = true) -> CUSTOM_GGUF_FILE
				displayName.endsWith(".task", ignoreCase = true) -> CUSTOM_TASK_FILE
				else -> CUSTOM_LITERTLM_FILE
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
		private const val CUSTOM_LITERTLM_FILE = "custom_user_model.litertlm"
		private const val CUSTOM_TASK_FILE = "custom_user_model.task"
		private const val CUSTOM_GGUF_FILE = "custom_user_model.gguf"
		private val CUSTOM_MODEL_FILENAMES = listOf(
			CUSTOM_LITERTLM_FILE,
			CUSTOM_TASK_FILE,
			CUSTOM_GGUF_FILE,
		)
		private const val MIN_VALID_MODEL_BYTES = 1_048_576L
	}
}
