package org.koitharu.kotatsu.ai.domain

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import android.os.Process
import android.system.Os
import android.util.Log
import org.koitharu.kotatsu.core.cache.MemoryTrimmableRegistry
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.ai.data.LocalModelManager
import org.koitharu.kotatsu.core.prefs.AppSettings
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device local LLM inference powered by LiteRT-LM (`.litertlm`), featuring lazy native loading,
 * GPU -> CPU automatic fallback, low-RAM OOM protection, and 60-second idle RAM auto-unload.
 */
@Singleton
class LocalLlmClient @Inject constructor(
	@ApplicationContext private val context: Context,
	private val modelManager: LocalModelManager,
	private val settings: AppSettings,
) {

	val isRuntimeSupported: Boolean
		get() = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() && Process.is64Bit()

	private val _isModelLoadedInRam = MutableStateFlow(false)
	val isModelLoadedInRam: StateFlow<Boolean> = _isModelLoadedInRam.asStateFlow()

	private val _activeDelegateStatus = MutableStateFlow(computeDelegateStatusLabel())
	val activeDelegateStatus: StateFlow<String> = _activeDelegateStatus.asStateFlow()

	private val engineMutex = Mutex()
	private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private var idleUnloadJob: Job? = null

	private var loadedEngine: Engine? = null
	private var loadedModelPath: String? = null
	private var loadedBackendLabel: String = "NPU"
	private var loadedRequestedAccel: LocalLlmAccelerator? = null
	private var loadedVisionEnabled: Boolean = false

	init {
		MemoryTrimmableRegistry.register(
			object : MemoryTrimmableRegistry.Listener {
				override fun onTrimMemory(level: Int) = this@LocalLlmClient.onTrimMemory(level)
				override fun onLowMemory() = unloadAsync()
			},
		)
	}

	fun hasReadyModel(): Boolean {
		if (!isRuntimeSupported) return false
		val loadedPath = loadedModelPath
		if (loadedPath != null && !File(loadedPath).isFile) {
			idleScope.launch { unloadNow() }
		}
		val resolved = modelManager.resolveActiveReadyModel()
		return resolved != null && resolved.second.isFile
	}

	fun hasReadyVisionModel(): Boolean {
		if (!isRuntimeSupported) return false
		val resolved = modelManager.resolveReadyVisionModel()
		return resolved != null && resolved.second.isFile
	}

	fun isActiveModelRecommendedForRecaps(): Boolean {
		if (!isRuntimeSupported) return false
		val resolved = modelManager.resolveActiveReadyModel() ?: return false
		return resolved.second.isFile && resolved.first.isRecommendedForRecaps
	}

	fun isEngineWarm(): Boolean = loadedEngine != null && _isModelLoadedInRam.value

	fun activeModelLabel(): String {
		val (entry, file) = modelManager.resolveActiveReadyModel()
			?.takeIf { it.second.isFile }
			?: return "Local LLM (Not downloaded)"
		val configured = LocalLlmAccelerator.fromKey(settings.aiLocalAccelerator)
		val accel = if (loadedEngine != null && loadedModelPath == file.absolutePath && loadedRequestedAccel == configured) {
			loadedBackendLabel
		} else if (entry.isGguf || file.name.endsWith(".gguf", ignoreCase = true)) {
			if (configured == LocalLlmAccelerator.CPU) "CPU" else "Adreno GPU"
		} else {
			when (configured) {
				LocalLlmAccelerator.AUTO -> "Auto NPU/GPU"
				LocalLlmAccelerator.NPU -> "Hexagon NPU"
				LocalLlmAccelerator.GPU -> "Adreno GPU"
				LocalLlmAccelerator.CPU -> "CPU"
			}
		}
		return "Local ${entry.title} ($accel)"
	}

	fun computeDelegateStatusLabel(
		accel: LocalLlmAccelerator = LocalLlmAccelerator.fromKey(settings.aiLocalAccelerator),
	): String {
		val resolved = modelManager.resolveActiveReadyModel()
		val entry = resolved?.first
		val file = resolved?.second
		val isGguf = entry?.isGguf == true || file?.name?.endsWith(".gguf", ignoreCase = true) == true
		if (loadedEngine != null && file != null && loadedModelPath == file.absolutePath && loadedRequestedAccel == accel) {
			val npuFallbackSuffix = if (accel == LocalLlmAccelerator.NPU) {
				" (Fallback — NPU incompatible with model)"
			} else {
				""
			}
			return when {
				isGguf && (accel == LocalLlmAccelerator.AUTO || accel == LocalLlmAccelerator.NPU) ->
					"GGUF loaded -> Auto-bridged to Adreno GPU"
				loadedBackendLabel.contains("Tensor", ignoreCase = true) ->
					"Active Delegate: NPU (Google Tensor)"
				loadedBackendLabel.contains("NPU", ignoreCase = true) ->
					"Active Delegate: NPU (Hexagon HTP)"
				loadedBackendLabel.contains("GPU", ignoreCase = true) ->
					"Active Delegate: Adreno GPU (OpenCL / Vulkan)$npuFallbackSuffix"
				else -> "Active Delegate: ARM CPU (XNNPACK)$npuFallbackSuffix"
			}
		}
		if (isGguf) {
			return when (accel) {
				LocalLlmAccelerator.AUTO, LocalLlmAccelerator.NPU ->
					"GGUF loaded -> Auto-bridged to Adreno GPU"
				LocalLlmAccelerator.GPU -> "Active Delegate: Adreno GPU (OpenCL / Vulkan)"
				LocalLlmAccelerator.CPU -> "Active Delegate: ARM CPU (XNNPACK)"
			}
		}
		return when (accel) {
			LocalLlmAccelerator.AUTO -> "Auto (NPU First): Hexagon NPU → Adreno GPU → CPU"
			LocalLlmAccelerator.NPU -> "Active Delegate: NPU (Hexagon HTP)"
			LocalLlmAccelerator.GPU -> "Active Delegate: Adreno GPU (OpenCL / Vulkan)"
			LocalLlmAccelerator.CPU -> "Active Delegate: ARM CPU (XNNPACK)"
		}
	}

	fun refreshDelegateStatus(): String {
		val label = computeDelegateStatusLabel()
		_activeDelegateStatus.value = label
		return label
	}

	suspend fun generate(
		systemPrompt: String,
		userPrompt: String,
		maxTokens: Int = 320,
		preferGpuOverride: Boolean = false,
	): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
		if (!isRuntimeSupported) {
			return@withContext Result.failure(
				UnsupportedOperationException("On-device LiteRT-LM requires a 64-bit ARM/x86_64 CPU"),
			)
		}
		val resolved = modelManager.resolveActiveReadyModel()
			?: return@withContext Result.failure(
				IllegalStateException("No local .litertlm model downloaded or imported yet"),
			)
		val (entry, modelFile) = resolved

		engineMutex.withLock {
			currentCoroutineContext().ensureActive()
			idleUnloadJob?.cancel()
			if (!modelFile.isFile) {
				closeLoadedEngineLocked()
				modelManager.resolveActiveReadyModel()
				return@withContext Result.failure(
					IllegalStateException("Selected local .litertlm file is missing — switched back to Auto (Gemini Nano)"),
				)
			}
			try {
				val engine = getOrLoadEngineLocked(entry, modelFile, preferGpuOverride, enableVision = false)
				currentCoroutineContext().ensureActive()
				val convConfig = ConversationConfig(
					Contents.of(systemPrompt),
					emptyList(),
					emptyList(),
					SamplerConfig(40, 0.9, 0.3, 42),
					false,
					emptyList(),
					emptyMap(),
					null,
					false,
					maxTokens,
					ThinkingConfig(false),
				)
				val replyText = engine.createConversation(convConfig).use { conversation ->
					currentCoroutineContext().ensureActive()
					val msg = conversation.sendMessage(userPrompt)
					val raw = msg.contents.contents
						.filterIsInstance<Content.Text>()
						.joinToString("") { it.text }
						.trim()
					AiTextSanitizer.stripThinkingBlocks(raw)
				}
				currentCoroutineContext().ensureActive()
				if (replyText.isEmpty()) {
					Result.failure(IllegalStateException("Local model returned an empty response"))
				} else {
					Result.success(replyText to "Local ${entry.title} ($loadedBackendLabel)")
				}
			} catch (ce: CancellationException) {
				throw ce
			} catch (t: Throwable) {
				closeLoadedEngineLocked()
				Result.failure(mapFriendlyLiteRtError(t))
			} finally {
				if (loadedEngine != null) {
					scheduleIdleUnloadLocked()
				}
			}
		}
	}

	suspend fun generateWithImage(
		systemPrompt: String,
		userPrompt: String,
		jpegBytes: ByteArray,
		maxTokens: Int = 256,
	): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
		if (!isRuntimeSupported) {
			return@withContext Result.failure(
				UnsupportedOperationException("On-device LiteRT-LM requires a 64-bit ARM/x86_64 CPU"),
			)
		}
		val resolved = modelManager.resolveReadyVisionModel()
			?: return@withContext Result.failure(
				IllegalStateException("No Vision-capable local model downloaded (download Gemma 4 E2B or E4B IT in AI Settings)"),
			)
		val (entry, modelFile) = resolved

		engineMutex.withLock {
			currentCoroutineContext().ensureActive()
			idleUnloadJob?.cancel()
			if (!modelFile.isFile) {
				closeLoadedEngineLocked()
				return@withContext Result.failure(
					IllegalStateException("Selected local vision .litertlm file is missing on disk"),
				)
			}
			try {
				val engine = getOrLoadEngineLocked(
					entry = entry,
					modelFile = modelFile,
					preferGpuOverride = true,
					enableVision = true,
				)
				currentCoroutineContext().ensureActive()
				val convConfig = ConversationConfig(
					Contents.of(systemPrompt),
					emptyList(),
					emptyList(),
					SamplerConfig(40, 0.9, 0.2, 42),
					false,
					emptyList(),
					emptyMap(),
					null,
					false,
					maxTokens,
					ThinkingConfig(false),
				)
				val replyText = engine.createConversation(convConfig).use { conversation ->
					currentCoroutineContext().ensureActive()
					val msg = conversation.sendMessage(
						Contents.of(
							Content.ImageBytes(jpegBytes),
							Content.Text(userPrompt),
						),
					)
					val raw = msg.contents.contents
						.filterIsInstance<Content.Text>()
						.joinToString("") { it.text }
						.trim()
					AiTextSanitizer.stripThinkingBlocks(raw)
				}
				currentCoroutineContext().ensureActive()
				if (replyText.isEmpty()) {
					Result.failure(IllegalStateException("Local vision model returned an empty response"))
				} else {
					Result.success(replyText to "Local ${entry.title} Vision ($loadedBackendLabel)")
				}
			} catch (ce: CancellationException) {
				throw ce
			} catch (t: Throwable) {
				closeLoadedEngineLocked()
				Result.failure(mapFriendlyLiteRtError(t))
			} finally {
				if (loadedEngine != null) {
					scheduleIdleUnloadLocked()
				}
			}
		}
	}

	suspend fun onReaderLaunch() {
		when (LocalLlmRamResidency.fromKey(settings.localLlmRamResidencyKey)) {
			LocalLlmRamResidency.UNLOAD_IN_READER -> unloadNow()
			LocalLlmRamResidency.TTL_5_MIN -> {
				engineMutex.withLock {
					if (loadedEngine != null) {
						scheduleIdleUnloadLocked()
					}
				}
			}
			LocalLlmRamResidency.PINNED -> {
				engineMutex.withLock {
					idleUnloadJob?.cancel()
				}
			}
		}
	}

	suspend fun unloadNow() {
		withContext(Dispatchers.IO) {
			engineMutex.withLock {
				idleUnloadJob?.cancel()
				closeLoadedEngineLocked()
			}
		}
	}

	fun unloadAsync() {
		if (!_isModelLoadedInRam.value && !engineMutex.isLocked) return
		idleScope.launch {
			unloadNow()
		}
	}

	@Suppress("DEPRECATION")
	fun onTrimMemory(level: Int) {
		if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
			unloadAsync()
		}
	}

	private fun getOrLoadEngineLocked(
		entry: LocalLlmCatalogEntry,
		modelFile: File,
		preferGpuOverride: Boolean = false,
		enableVision: Boolean = false,
	): Engine {
		if (!modelFile.isFile) {
			throw IllegalStateException("Local .litertlm file not found on disk")
		}
		val configuredAccel = LocalLlmAccelerator.fromKey(settings.aiLocalAccelerator)
		val isGgufModel = entry.isGguf || modelFile.name.endsWith(".gguf", ignoreCase = true)
		val effectiveAccel = if (preferGpuOverride && entry.requiredSocModel.isNullOrBlank() && configuredAccel != LocalLlmAccelerator.CPU) {
			LocalLlmAccelerator.GPU
		} else {
			configuredAccel
		}
		val wantVision = enableVision && entry.supportsVision
		val existing = loadedEngine
		if (existing != null &&
			loadedModelPath == modelFile.absolutePath &&
			loadedRequestedAccel == effectiveAccel &&
			(!wantVision || loadedVisionEnabled)
		) {
			return existing
		}
		closeLoadedEngineLocked()

		checkAvailableRamOrThrow(entry.minRamMb)

		val cacheDir = File(context.cacheDir, "litertlm_cache").apply { mkdirs() }
		val nativeLibDir = context.applicationInfo.nativeLibraryDir.orEmpty()
		if (nativeLibDir.isNotBlank()) {
			ensureNpuRuntimeEnvironment(nativeLibDir)
		}
		val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
		val targetMaxTokens = resolveTargetMaxTokens(modelFile)
		val preferNpu = !isGgufModel && (
			effectiveAccel == LocalLlmAccelerator.AUTO ||
				effectiveAccel == LocalLlmAccelerator.NPU ||
				!entry.requiredSocModel.isNullOrBlank()
			)
		var firstBackendFailure: Throwable? = null

		fun buildEngineConfig(
			backend: Backend,
			maxTokensArg: Int?,
			visionBackend: Backend?,
		): EngineConfig = EngineConfig(
			modelPath = modelFile.absolutePath,
			backend = backend,
			visionBackend = visionBackend,
			maxNumTokens = maxTokensArg,
			maxNumImages = if (visionBackend != null) 1 else null,
			cacheDir = cacheDir.absolutePath,
		)

		fun buildCpuEngine(): Pair<Engine, String> {
			val cpuVision = if (wantVision) Backend.CPU() else null
			val cpuCfg = buildEngineConfig(Backend.CPU(threadCount = threads), targetMaxTokens, cpuVision)
			return try {
				Engine(cpuCfg).apply { initialize() } to "CPU"
			} catch (t: Throwable) {
				Log.w(LOG_TAG, "CPU backend init failed for ${modelFile.name}: ${t.message}", t)
				throw mapFriendlyLiteRtError(firstBackendFailure ?: t, isGgufModel)
			}
		}

		fun tryGpuEngine(): Pair<Engine, String>? = runCatching {
			val gpuVision = if (wantVision) Backend.GPU() else null
			val cfg = buildEngineConfig(Backend.GPU(), targetMaxTokens, gpuVision)
			Engine(cfg).apply { initialize() } to "GPU"
		}.onFailure { err ->
			Log.w(LOG_TAG, "GPU backend init failed for ${modelFile.name}: ${err.message}", err)
			if (firstBackendFailure == null) firstBackendFailure = err
		}.getOrNull() ?: if (wantVision) {
			runCatching {
				val cfg = buildEngineConfig(Backend.GPU(), targetMaxTokens, Backend.CPU())
				Engine(cfg).apply { initialize() } to "GPU"
			}.getOrNull()
		} else {
			null
		}

		fun initNpuWithTokenFallback(backend: Backend): Engine {
			val visionBackend = if (wantVision) Backend.GPU() else null
			val autoTokenCfg = buildEngineConfig(backend, null, visionBackend)
			return try {
				Engine(autoTokenCfg).apply { initialize() }
			} catch (err: Throwable) {
				if (needsExplicitMaxTokens(err)) {
					Log.i(
						LOG_TAG,
						"Retrying NPU init for ${modelFile.name} with explicit maxNumTokens=$targetMaxTokens",
					)
					val explicitCfg = buildEngineConfig(backend, targetMaxTokens, visionBackend)
					Engine(explicitCfg).apply { initialize() }
				} else {
					throw err
				}
			}
		}

		fun tryNpuEngine(): Pair<Engine, String>? {
			if (isGoogleTensorDevice()) {
				val tensorAttempt = runCatching {
					initNpuWithTokenFallback(Backend.GOOGLE_TENSOR()) to "Tensor NPU"
				}.onSuccess {
					Log.i(LOG_TAG, "Initialized Google Tensor NPU engine for ${modelFile.name}")
				}.onFailure { err ->
					Log.w(LOG_TAG, "Tensor NPU backend init failed for ${modelFile.name}: ${err.message}", err)
					if (firstBackendFailure == null) firstBackendFailure = err
				}.getOrNull()
				if (tensorAttempt != null) return tensorAttempt
			}
			if (nativeLibDir.isBlank()) {
				Log.w(LOG_TAG, "nativeLibraryDir is blank; skipping Hexagon NPU backend for ${modelFile.name}")
				return null
			}
			val hasDispatchSo = File(nativeLibDir, "libLiteRtDispatch_Qualcomm.so").exists()
			val hasQnnHtpSo = File(nativeLibDir, "libQnnHtp.so").exists()
			Log.i(
				LOG_TAG,
				"Probing Hexagon NPU for ${modelFile.name} (nativeLibDir=$nativeLibDir, hasDispatchSo=$hasDispatchSo, hasQnnHtpSo=$hasQnnHtpSo)",
			)
			return runCatching {
				initNpuWithTokenFallback(Backend.NPU(nativeLibraryDir = nativeLibDir)) to "Hexagon NPU"
			}.onSuccess {
				Log.i(LOG_TAG, "Initialized Hexagon NPU engine for ${modelFile.name}")
			}.onFailure { err ->
				Log.w(LOG_TAG, "NPU backend init failed for ${modelFile.name}; falling back", err)
				if (firstBackendFailure == null) firstBackendFailure = err
			}.getOrNull()
		}

		val (engine, actualBackend) = when {
			isGgufModel && (effectiveAccel == LocalLlmAccelerator.AUTO || effectiveAccel == LocalLlmAccelerator.NPU || effectiveAccel == LocalLlmAccelerator.GPU) ->
				tryGpuEngine() ?: buildCpuEngine()
			isGgufModel -> buildCpuEngine()
			preferNpu -> tryNpuEngine() ?: tryGpuEngine() ?: buildCpuEngine()
			effectiveAccel == LocalLlmAccelerator.GPU -> tryGpuEngine() ?: buildCpuEngine()
			else -> buildCpuEngine()
		}

		loadedEngine = engine
		loadedModelPath = modelFile.absolutePath
		loadedBackendLabel = actualBackend
		loadedRequestedAccel = effectiveAccel
		loadedVisionEnabled = wantVision
		_isModelLoadedInRam.value = true
		_activeDelegateStatus.value = computeDelegateStatusLabel(effectiveAccel)
		return engine
	}

	private fun mapFriendlyLiteRtError(t: Throwable, isGguf: Boolean = false): Throwable {
		if (isGguf) {
			return IllegalStateException(
				"This .gguf weight file cannot be parsed directly by LiteRT-LM in-process — switch to a [NPU / GPU] .litertlm model or serve GGUF via Cloud / LAN (Ollama)",
				t,
			)
		}
		var cur: Throwable? = t
		var depth = 0
		while (cur != null && depth < 6) {
			val msg = cur.message.orEmpty()
			if (msg.contains("Input tensor not found", ignoreCase = true) ||
				msg.contains("NOT_FOUND", ignoreCase = true)
			) {
				return IllegalStateException(
					"Incompatible .litertlm tensor format — use Gemma 4 E2B or Gemma 3 1B .litertlm on Auto (NPU/GPU)",
					t,
				)
			}
			cur = cur.cause
			depth++
		}
		return t
	}

	private fun checkAvailableRamOrThrow(minRequiredMb: Int) {
		val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
		if (am.isLowRamDevice) {
			error("Device reports low-RAM configuration; skipping local LLM load")
		}
		val memInfo = ActivityManager.MemoryInfo()
		am.getMemoryInfo(memInfo)
		val availMb = memInfo.availMem / (1024L * 1024L)
		if (memInfo.lowMemory || availMb < minRequiredMb.toLong()) {
			error("Insufficient free RAM (${availMb} MB free, need ~${minRequiredMb} MB) to load local model safely")
		}
	}

	private fun scheduleIdleUnloadLocked() {
		idleUnloadJob?.cancel()
		val delayMs = when (LocalLlmRamResidency.fromKey(settings.localLlmRamResidencyKey)) {
			LocalLlmRamResidency.PINNED -> return
			LocalLlmRamResidency.TTL_5_MIN -> TTL_5_MIN_IDLE_UNLOAD_MS
			LocalLlmRamResidency.UNLOAD_IN_READER -> IDLE_UNLOAD_DELAY_MS
		}
		idleUnloadJob = idleScope.launch {
			delay(delayMs)
			engineMutex.withLock {
				closeLoadedEngineLocked()
			}
		}
	}

	private fun ensureNpuRuntimeEnvironment(nativeLibDir: String) {
		runCatching {
			Os.setenv(
				"ADSP_LIBRARY_PATH",
				"$nativeLibDir;/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp;/system/lib/rfsa/adsp;/dsp",
				true,
			)
		}.onFailure { err ->
			Log.w(LOG_TAG, "Failed to set ADSP_LIBRARY_PATH: ${err.message}")
		}
		runCatching {
			val curLd = Os.getenv("LD_LIBRARY_PATH").orEmpty()
			val segments = curLd.split(':').filter { it.isNotBlank() }
			if (nativeLibDir !in segments) {
				Os.setenv(
					"LD_LIBRARY_PATH",
					if (curLd.isBlank()) nativeLibDir else "$nativeLibDir:$curLd",
					true,
				)
			}
		}.onFailure { err ->
			Log.w(LOG_TAG, "Failed to update LD_LIBRARY_PATH: ${err.message}")
		}
	}

	private fun resolveTargetMaxTokens(modelFile: File): Int {
		val parsed = EKV_TOKEN_REGEX.find(modelFile.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
		return if (parsed != null && parsed in 256..32_768) parsed else MAX_CONTEXT_TOKENS
	}

	private fun isGoogleTensorDevice(): Boolean {
		val hardware = Build.HARDWARE.orEmpty()
		val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.orEmpty() else ""
		return listOf(hardware, soc).any { token ->
			token.contains("tensor", ignoreCase = true) ||
				token.contains("gs101", ignoreCase = true) ||
				token.contains("gs201", ignoreCase = true) ||
				token.contains("zuma", ignoreCase = true) ||
				token.contains("laguna", ignoreCase = true)
		}
	}

	private fun needsExplicitMaxTokens(error: Throwable): Boolean {
		var cur: Throwable? = error
		var depth = 0
		while (cur != null && depth < 6) {
			val msg = cur.message.orEmpty()
			if (msg.contains("Dynamic KV cache models require max_num_tokens", ignoreCase = true) ||
				msg.contains("Failed to determine max sequence length", ignoreCase = true)
			) {
				return true
			}
			cur = cur.cause
			depth++
		}
		return false
	}

	private fun closeLoadedEngineLocked() {
		runCatching { loadedEngine?.close() }
		loadedEngine = null
		loadedModelPath = null
		loadedRequestedAccel = null
		loadedVisionEnabled = false
		_isModelLoadedInRam.value = false
	}

	companion object {
		private const val LOG_TAG = "NemuriLocalLlm"
		private const val IDLE_UNLOAD_DELAY_MS = 60_000L
		private const val TTL_5_MIN_IDLE_UNLOAD_MS = 300_000L
		private const val MAX_CONTEXT_TOKENS = 2048
		private val EKV_TOKEN_REGEX = Regex("ekv(\\d+)", RegexOption.IGNORE_CASE)
	}
}
