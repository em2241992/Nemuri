package org.koitharu.kotatsu.ai.domain

import android.content.Context
import android.os.Build
import android.os.Process
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerationConfig
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelConfig
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.ModelReleaseStage
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.Summarizer
import com.google.mlkit.genai.summarization.SummarizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.nemuri.app.core.ai.AiPromptVault
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gemini Nano client (GitHub flavor) probing Google ML Kit GenAI Prompt (`Generation`),
 * ML Kit GenAI Summarization (`Summarization`), and optional `com.google.ai.edge.aicore`
 * with a non-throwing availability handshake, cold-service warmup retries, and session caching.
 */
@Singleton
class GeminiNanoClient @Inject constructor(
	@ApplicationContext private val context: Context,
) {

	private data class NanoProfile(
		val label: String,
		val useDefaultClient: Boolean = false,
		val releaseStage: Int = ModelReleaseStage.STABLE,
		val preference: Int = ModelPreference.FULL,
	)

	private val clientMutex = Mutex()
	private var cachedProfile: NanoProfile? = null
	private var cachedClient: GenerativeModel? = null
	private var lastWarmedUpClient: GenerativeModel? = null
	private var lastWarmedUpAtMs: Long = 0L
	private var cachedBriefSummarizer: Summarizer? = null
	private var cachedDetailedSummarizer: Summarizer? = null
	private var cachedEdgeModel: Any? = null
	@Volatile
	private var cachedDiagnostics: NanoDiagnostics? = null
	@Volatile
	private var cachedDiagnosticsAtMs: Long = 0L

	suspend fun checkAvailability(): NanoAvailability = checkDiagnostics(forceRefresh = false).availability

	suspend fun checkDiagnostics(forceRefresh: Boolean = false): NanoDiagnostics = withContext(Dispatchers.IO) {
		val deviceLabel = resolveFriendlyDeviceLabel()
		if (Build.SUPPORTED_64_BIT_ABIS.isEmpty() || !Process.is64Bit()) {
			return@withContext NanoDiagnostics(
				availability = NanoAvailability.UNAVAILABLE,
				detailMessage = "Gemini Nano / AICore requires a 64-bit Android device.",
				deviceModelLabel = deviceLabel,
			)
		}

		val pkgInfo = runCatching {
			context.packageManager.getPackageInfo(AICORE_PACKAGE, 0)
		}.getOrNull()
			?: return@withContext NanoDiagnostics(
				availability = NanoAvailability.UNAVAILABLE,
				detailMessage = "Android AICore ($AICORE_PACKAGE) is not installed on this device.",
				isAiCorePackageInstalled = false,
				deviceModelLabel = deviceLabel,
			)

		val versionCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pkgInfo)
		val versionName = pkgInfo.versionName ?: versionCode.toString()
		if (versionName.contains("stub", ignoreCase = true) || versionCode < MIN_AICORE_VERSION_CODE) {
			return@withContext NanoDiagnostics(
				availability = NanoAvailability.AICORE_INSTALLED_RESTRICTED,
				detailMessage = "🟠 AICore Installed on $deviceLabel ($versionName stub) — Update 'Android AICore' via Google Play or enable \"AICore Persistent\" in Android Developer Options (Auto-routing via Local LiteRT/GGUF when locked)",
				aiCoreVersionName = versionName,
				isAiCorePackageInstalled = true,
				deviceModelLabel = deviceLabel,
			)
		}

		val nowMs = System.currentTimeMillis()
		val existingCached = cachedDiagnostics
		if (!forceRefresh &&
			existingCached != null &&
			existingCached.availability == NanoAvailability.AVAILABLE &&
			(nowMs - cachedDiagnosticsAtMs) < SESSION_CACHE_TTL_MS
		) {
			return@withContext existingCached
		}

		clientMutex.withLock {
			if (!forceRefresh) {
				val innerCached = cachedDiagnostics
				if (innerCached != null &&
					innerCached.availability == NanoAvailability.AVAILABLE &&
					(System.currentTimeMillis() - cachedDiagnosticsAtMs) < SESSION_CACHE_TTL_MS
				) {
					return@withContext innerCached
				}
			}

			var downloadableCandidate: Pair<NanoProfile, GenerativeModel>? = null
			var downloadingCandidate: Pair<NanoProfile, GenerativeModel>? = null
			var lastGenAiError: Throwable? = null

			val order = buildList {
				cachedProfile?.let(::add)
				for (p in PROFILES) {
					if (p != cachedProfile) add(p)
				}
			}

			// 1. Check ML Kit GenAI Prompt API (OEM default client first, then explicit profiles)
			for (profile in order) {
				val existing = if (profile == cachedProfile) cachedClient else null
				val model = existing ?: runCatching { createPromptClient(profile) }.getOrNull() ?: continue
				val statusRes = retryOnColdService {
					withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { model.checkStatus() }
						?: error("AICore checkStatus timed out")
				}
				if (statusRes.isFailure) {
					lastGenAiError = statusRes.exceptionOrNull()
					if (existing == null) runCatching { model.close() }
					continue
				}
				when (statusRes.getOrThrow()) {
					FeatureStatus.AVAILABLE -> {
						val warmupRes = retryOnColdService {
							withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { model.warmup() }
								?: error("AICore warmup timed out")
						}
						if (warmupRes.isFailure) {
							lastGenAiError = warmupRes.exceptionOrNull()
							if (existing == null) runCatching { model.close() }
							continue
						}
						if (existing == null) {
							closeOtherPromptLocked(keep = model)
							cachedClient = model
							cachedProfile = profile
						}
						lastWarmedUpClient = model
						lastWarmedUpAtMs = System.currentTimeMillis()
						closeNonMatching(downloadableCandidate?.second, downloadingCandidate?.second, keep = model)
						val readyDiag = NanoDiagnostics(
							availability = NanoAvailability.AVAILABLE,
							detailMessage = READY_STATUS_TEXT,
							activeProfileLabel = profile.label,
							aiCoreVersionName = versionName,
							supportsOpenPrompt = true,
							supportsSummarization = false,
							isAiCorePackageInstalled = true,
							deviceModelLabel = deviceLabel,
						)
						cachedDiagnostics = readyDiag
						cachedDiagnosticsAtMs = System.currentTimeMillis()
						return@withContext readyDiag
					}

					FeatureStatus.DOWNLOADING -> {
						if (downloadingCandidate == null) {
							downloadingCandidate = profile to model
						} else if (existing == null) {
							runCatching { model.close() }
						}
						if (profile.useDefaultClient) break
					}

					FeatureStatus.DOWNLOADABLE -> {
						if (downloadableCandidate == null) {
							downloadableCandidate = profile to model
						} else if (existing == null) {
							runCatching { model.close() }
						}
						if (profile.useDefaultClient) break
					}

					else -> {
						if (existing == null) runCatching { model.close() }
					}
				}
			}

			// 2. Check optional reflective com.google.ai.edge.aicore.GenerativeModel
			val edgeReady = tryPrepareEdgeAiCoreLocked()
			if (edgeReady.isSuccess && edgeReady.getOrDefault(false)) {
				closeNonMatching(downloadableCandidate?.second, downloadingCandidate?.second, keep = null)
				val readyDiag = NanoDiagnostics(
					availability = NanoAvailability.AVAILABLE,
					detailMessage = READY_STATUS_TEXT,
					activeProfileLabel = "Edge AICore",
					aiCoreVersionName = versionName,
					supportsOpenPrompt = true,
					supportsSummarization = true,
					isAiCorePackageInstalled = true,
					deviceModelLabel = deviceLabel,
				)
				cachedDiagnostics = readyDiag
				cachedDiagnosticsAtMs = System.currentTimeMillis()
				return@withContext readyDiag
			} else if (edgeReady.isFailure && lastGenAiError == null) {
				lastGenAiError = edgeReady.exceptionOrNull()
			}

			// 3. Galaxy S25 (SM8750) fallback: probe task-specific ML Kit GenAI Summarization API
			val summarizer = getOrCreateSummarizerLocked(RecapDepth.DETAILED)
			val sumStatusRes = if (summarizer != null) {
				retryOnColdService {
					withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { summarizer.checkFeatureStatus().await() }
						?: error("AICore summarizer check timed out")
				}
			} else {
				null
			}
			val sumStatus = sumStatusRes?.getOrNull()
			if (sumStatusRes != null && sumStatusRes.isFailure && lastGenAiError == null) {
				lastGenAiError = sumStatusRes.exceptionOrNull()
			}

			if (sumStatus == FeatureStatus.AVAILABLE) {
				val prepRes = retryOnColdService {
					withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { summarizer!!.prepareInferenceEngine().await() }
						?: error("AICore summarizer prepare timed out")
				}
				if (prepRes.isSuccess) {
					closeNonMatching(downloadableCandidate?.second, downloadingCandidate?.second, keep = null)
					val readyDiag = NanoDiagnostics(
						availability = NanoAvailability.AVAILABLE,
						detailMessage = READY_STATUS_TEXT,
						activeProfileLabel = "Summarizer (Brief / Detailed)",
						aiCoreVersionName = versionName,
						supportsOpenPrompt = false,
						supportsSummarization = true,
						isAiCorePackageInstalled = true,
						deviceModelLabel = deviceLabel,
					)
					cachedDiagnostics = readyDiag
					cachedDiagnosticsAtMs = System.currentTimeMillis()
					return@withContext readyDiag
				}
				lastGenAiError = prepRes.exceptionOrNull()
			}

			// Prioritize Open-Prompt download states ahead of Summarizer-only download states
			downloadingCandidate?.let { (profile, model) ->
				closeOtherPromptLocked(keep = model)
				cachedClient = model
				cachedProfile = profile
				if (downloadableCandidate != null && downloadableCandidate.second !== model) {
					runCatching { downloadableCandidate.second.close() }
				}
				val diag = NanoDiagnostics(
					availability = NanoAvailability.DOWNLOADING,
					detailMessage = DOWNLOADABLE_STATUS_TEXT,
					activeProfileLabel = profile.label,
					aiCoreVersionName = versionName,
					supportsOpenPrompt = true,
					supportsSummarization = false,
					isAiCorePackageInstalled = true,
					deviceModelLabel = deviceLabel,
				)
				cachedDiagnostics = diag
				cachedDiagnosticsAtMs = System.currentTimeMillis()
				return@withContext diag
			}

			downloadableCandidate?.let { (profile, model) ->
				closeOtherPromptLocked(keep = model)
				cachedClient = model
				cachedProfile = profile
				val diag = NanoDiagnostics(
					availability = NanoAvailability.DOWNLOADABLE,
					detailMessage = DOWNLOADABLE_STATUS_TEXT,
					activeProfileLabel = profile.label,
					aiCoreVersionName = versionName,
					supportsOpenPrompt = true,
					supportsSummarization = false,
					isAiCorePackageInstalled = true,
					deviceModelLabel = deviceLabel,
				)
				cachedDiagnostics = diag
				cachedDiagnosticsAtMs = System.currentTimeMillis()
				return@withContext diag
			}

			when (sumStatus) {
				FeatureStatus.DOWNLOADING -> {
					val diag = NanoDiagnostics(
						availability = NanoAvailability.DOWNLOADING,
						detailMessage = DOWNLOADABLE_STATUS_TEXT,
						activeProfileLabel = "Summarizer (Brief / Detailed)",
						aiCoreVersionName = versionName,
						supportsOpenPrompt = false,
						supportsSummarization = true,
						isAiCorePackageInstalled = true,
						deviceModelLabel = deviceLabel,
					)
					cachedDiagnostics = diag
					cachedDiagnosticsAtMs = System.currentTimeMillis()
					return@withContext diag
				}

				FeatureStatus.DOWNLOADABLE -> {
					val diag = NanoDiagnostics(
						availability = NanoAvailability.DOWNLOADABLE,
						detailMessage = DOWNLOADABLE_STATUS_TEXT,
						activeProfileLabel = "Summarizer (Brief / Detailed)",
						aiCoreVersionName = versionName,
						supportsOpenPrompt = false,
						supportsSummarization = true,
						isAiCorePackageInstalled = true,
						deviceModelLabel = deviceLabel,
					)
					cachedDiagnostics = diag
					cachedDiagnosticsAtMs = System.currentTimeMillis()
					return@withContext diag
				}

				else -> Unit
			}

			// com.google.android.aicore IS installed on the device: NEVER report "Unavailable on device".
			val restrictedDiag = NanoDiagnostics(
				availability = NanoAvailability.AICORE_INSTALLED_RESTRICTED,
				detailMessage = buildRestrictedMessage(deviceLabel, lastGenAiError),
				aiCoreVersionName = versionName,
				isAiCorePackageInstalled = true,
				deviceModelLabel = deviceLabel,
			)
			cachedDiagnostics = restrictedDiag
			cachedDiagnosticsAtMs = System.currentTimeMillis()
			restrictedDiag
		}
	}

	suspend fun triggerDownload(onProgress: (Long) -> Unit = {}): Result<Unit> = withContext(Dispatchers.IO) {
		val diag = checkDiagnostics(forceRefresh = true)
		if (diag.availability == NanoAvailability.UNAVAILABLE || diag.availability == NanoAvailability.AICORE_INSTALLED_RESTRICTED) {
			return@withContext Result.failure(IllegalStateException(diag.detailMessage))
		}
		cachedDiagnostics = null
		clientMutex.withLock {
			if (!diag.supportsOpenPrompt && diag.supportsSummarization) {
				val summarizer = getOrCreateSummarizerLocked(RecapDepth.DETAILED)
					?: return@withContext Result.failure(IllegalStateException("Unable to initialize Gemini Nano Summarizer"))
				return@withContext try {
					var failedError: Throwable? = null
					summarizer.downloadFeature(
						object : DownloadCallback {
							override fun onDownloadStarted(bytesToDownload: Long) = Unit

							override fun onDownloadProgress(totalBytesDownloaded: Long) {
								onProgress(totalBytesDownloaded)
							}

							override fun onDownloadFailed(e: GenAiException) {
								failedError = e
							}

							override fun onDownloadCompleted() = Unit
						},
					).await()
					val err = failedError
					if (err != null) Result.failure(err) else Result.success(Unit)
				} catch (t: Throwable) {
					if (t is CancellationException) throw t
					Result.failure(t)
				}
			}

			val model = cachedClient ?: runCatching { createPromptClient(cachedProfile ?: PROFILES.first()) }.getOrElse {
				return@withContext Result.failure(it)
			}.also {
				cachedClient = it
				cachedProfile = cachedProfile ?: PROFILES.first()
			}
			try {
				var failedError: Throwable? = null
				model.download().collect { status ->
					when (status) {
						is DownloadStatus.DownloadProgress -> onProgress(status.totalBytesDownloaded)
						is DownloadStatus.DownloadFailed -> failedError = status.e
						else -> Unit
					}
				}
				val err = failedError
				if (err != null) Result.failure(err) else Result.success(Unit)
			} catch (t: Throwable) {
				if (t is CancellationException) throw t
				Result.failure(t)
			}
		}
	}

	suspend fun ping(): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
		val diag = checkDiagnostics(forceRefresh = true)
		if (diag.availability != NanoAvailability.AVAILABLE) {
			return@withContext Result.failure(IllegalStateException(diag.detailMessage))
		}
		if (diag.supportsOpenPrompt) {
			val res = generateWithPromptLocked(
				prompt = AiPromptVault.HEALTH_CHECK_PING,
				maxOutputTokens = AiPromptVault.HEALTH_CHECK_MAX_OUTPUT_TOKENS,
			)
			if (res.isSuccess) {
				return@withContext Result.success(res.getOrThrow() to "Gemini Nano (On-Device AICore)")
			}
			val err = res.exceptionOrNull()
			if (isBindingOrAccessRestriction(err)) {
				cachedDiagnostics = null
				lastWarmedUpClient = null
				return@withContext Result.failure(
					IllegalStateException(buildRestrictedMessage(diag.deviceModelLabel, err)),
				)
			}
			if (!diag.supportsSummarization) {
				return@withContext Result.failure(
					IllegalStateException(describeNanoFailure(diag.deviceModelLabel, err)),
				)
			}
		}
		if (!diag.supportsSummarization) {
			return@withContext Result.failure(IllegalStateException(diag.detailMessage))
		}
		summarize(
			articleText = AiPromptVault.HEALTH_CHECK_ARTICLE,
			fallbackPrompt = AiPromptVault.HEALTH_CHECK_PING,
			recapDepth = RecapDepth.DETAILED,
			maxOutputTokens = AiPromptVault.HEALTH_CHECK_MAX_OUTPUT_TOKENS,
		)
	}

	suspend fun generate(prompt: String, maxOutputTokens: Int? = null): Result<String> = withContext(Dispatchers.IO) {
		val diag = checkDiagnostics(forceRefresh = false)
		if (diag.availability != NanoAvailability.AVAILABLE) {
			return@withContext Result.failure(IllegalStateException(diag.detailMessage))
		}
		if (!diag.supportsOpenPrompt) {
			return@withContext Result.failure(
				IllegalStateException("AICore open-ended prompt is not provisioned on this device (Summarizer-only)."),
			)
		}
		generateWithPromptLocked(prompt, maxOutputTokens = maxOutputTokens)
	}

	/**
	 * Generates a "Where Was I?" recap using open-ended `genai-prompt` when available,
	 * automatically falling back to task-specific `genai-summarization` on Samsung S25 (`SM8750`).
	 */
	suspend fun summarize(
		articleText: String,
		fallbackPrompt: String,
		recapDepth: RecapDepth = RecapDepth.DETAILED,
		maxOutputTokens: Int? = null,
	): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
		val diag = checkDiagnostics(forceRefresh = false)
		if (diag.availability != NanoAvailability.AVAILABLE) {
			return@withContext Result.failure(IllegalStateException(diag.detailMessage))
		}
		if (diag.supportsOpenPrompt) {
			val promptRes = generateWithPromptLocked(fallbackPrompt, maxOutputTokens = maxOutputTokens)
			if (promptRes.isSuccess) {
				return@withContext Result.success(promptRes.getOrThrow() to "Gemini Nano (On-Device AICore)")
			}
			if (!diag.supportsSummarization) {
				return@withContext Result.failure(
					promptRes.exceptionOrNull() ?: IllegalStateException(diag.detailMessage),
				)
			}
		}
		if (!diag.supportsSummarization) {
			return@withContext Result.failure(IllegalStateException(diag.detailMessage))
		}
		clientMutex.withLock {
			val summarizer = getOrCreateSummarizerLocked(recapDepth)
				?: return@withContext Result.failure(IllegalStateException("Unable to initialize Gemini Nano Summarizer"))
			try {
				val status = retryOnColdService {
					withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { summarizer.checkFeatureStatus().await() }
						?: error("AICore summarizer status check timed out")
				}.getOrNull()
				if (status != FeatureStatus.AVAILABLE) {
					cachedDiagnostics = null
					return@withContext Result.failure(
						IllegalStateException(
							if (status == FeatureStatus.DOWNLOADABLE || status == FeatureStatus.DOWNLOADING) {
								DOWNLOADABLE_STATUS_TEXT
							} else {
								buildRestrictedMessage(diag.deviceModelLabel, null)
							},
						),
					)
				}
				retryOnColdService {
					withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { summarizer.prepareInferenceEngine().await() }
						?: error("AICore summarizer prepare timed out")
				}
				val safeArticle = prepareSummarizerArticleOrNull(articleText)
					?: return@withContext Result.failure(
						IllegalStateException("Insufficient factual narrative text for Nano summarizer"),
					)
				val request = SummarizationRequest.builder(safeArticle).build()
				val summary = retryOnBusy {
					withTimeoutOrNull(AICORE_INFERENCE_TIMEOUT_MS) {
						summarizer.runInference(request).await().summary.trim()
					} ?: error("Gemini Nano Summarizer timed out")
				}
				if (summary.isEmpty()) {
					Result.failure(IllegalStateException("Gemini Nano Summarizer returned an empty summary"))
				} else {
					Result.success(summary to "Gemini Nano (AICore Summarizer)")
				}
			} catch (t: Throwable) {
				if (t is CancellationException) throw t
				Result.failure(IllegalStateException(describeNanoFailure(diag.deviceModelLabel, t), t))
			}
		}
	}

	private suspend fun <T> retryOnColdService(block: suspend () -> T): Result<T> {
		var lastErr: Throwable? = null
		for (attempt in 0..1) {
			try {
				return Result.success(block())
			} catch (ce: CancellationException) {
				throw ce
			} catch (t: Throwable) {
				lastErr = t
				if (attempt == 0) {
					delay(COLD_WARMUP_RETRY_DELAY_MS)
				}
			}
		}
		return Result.failure(lastErr ?: IllegalStateException("AICore probe failed"))
	}

	private suspend fun <T> retryOnBusy(block: suspend () -> T): T {
		val backoffsMs = longArrayOf(BUSY_RETRY_1_MS, BUSY_RETRY_2_MS)
		var attempt = 0
		while (true) {
			try {
				return block()
			} catch (ce: CancellationException) {
				throw ce
			} catch (t: Throwable) {
				val isBusy = (t as? GenAiException)?.errorCode == GENAI_ERR_BUSY ||
					t.message?.contains("BUSY", ignoreCase = true) == true
				if (!isBusy || attempt >= backoffsMs.size) throw t
				delay(backoffsMs[attempt])
				attempt++
			}
		}
	}

	private suspend fun tryPrepareEdgeAiCoreLocked(): Result<Boolean> {
		val existing = cachedEdgeModel
		if (existing != null) {
			val prep = retryOnColdService {
				val m = existing.javaClass.methods.firstOrNull { it.name == "prepareInferenceEngine" }
				if (m != null) invokeReflectiveFutureOrSuspend(m, existing)
			}
			return prep.map { true }
		}
		val classes = runCatching {
			Triple(
				Class.forName("com.google.ai.edge.aicore.GenerationConfig\$Builder"),
				Class.forName("com.google.ai.edge.aicore.GenerativeModel"),
				Class.forName("com.google.ai.edge.aicore.GenerationConfig"),
			)
		}.getOrElse { err ->
			return if (err is ClassNotFoundException) Result.success(false) else Result.failure(err)
		}
		return retryOnColdService {
			val (cfgBuilderCls, edgeModelCls, cfgCls) = classes
			val cfgBuilder = cfgBuilderCls.getConstructor(Context::class.java).newInstance(context)
			val cfg = cfgBuilderCls.getMethod("build").invoke(cfgBuilder)
			val edgeModel = edgeModelCls.getConstructor(cfgCls).newInstance(cfg)
			val prepMethod = edgeModelCls.methods.firstOrNull { it.name == "prepareInferenceEngine" }
			if (prepMethod != null) {
				invokeReflectiveFutureOrSuspend(prepMethod, edgeModel)
			}
			cachedEdgeModel = edgeModel
			true
		}
	}

	private suspend fun invokeReflectiveFutureOrSuspend(
		method: java.lang.reflect.Method,
		target: Any,
		vararg args: Any?,
	): Any? {
		val raw = method.invoke(target, *args) ?: return null
		if (raw is com.google.common.util.concurrent.ListenableFuture<*>) {
			return raw.await()
		}
		return raw
	}

	private suspend fun generateWithPromptLocked(prompt: String, maxOutputTokens: Int?): Result<String> = clientMutex.withLock {
		val edgeModel = cachedEdgeModel
		if (cachedClient == null && edgeModel != null) {
			return try {
				val genMethod = edgeModel.javaClass.methods.firstOrNull {
					it.name == "generateContent" && it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java
				}
				val resp = genMethod?.let { invokeReflectiveFutureOrSuspend(it, edgeModel, prompt) }
				val text = resp?.javaClass?.methods?.firstOrNull { it.name == "getText" }?.invoke(resp)?.toString()?.trim().orEmpty()
				if (text.isEmpty()) {
					Result.failure(IllegalStateException("Gemini Nano (Edge AICore) returned an empty response"))
				} else {
					Result.success(text)
				}
			} catch (t: Throwable) {
				if (t is CancellationException) throw t
				Result.failure(t)
			}
		}

		val profile = cachedProfile ?: PROFILES.first()
		val model = cachedClient ?: runCatching { createPromptClient(profile) }.getOrElse {
			return Result.failure(it)
		}.also { created ->
			cachedClient = created
			cachedProfile = profile
		}
		try {
			val nowMs = System.currentTimeMillis()
			val recentlyWarmed = model === lastWarmedUpClient && (nowMs - lastWarmedUpAtMs) < WARMUP_TTL_MS
			if (!recentlyWarmed) {
				val status = retryOnColdService {
					withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { model.checkStatus() }
						?: error("AICore checkStatus timed out")
				}.getOrElse { return Result.failure(it) }
				if (status != FeatureStatus.AVAILABLE) {
					cachedDiagnostics = null
					lastWarmedUpClient = null
					return Result.failure(
						IllegalStateException(
							if (status == FeatureStatus.DOWNLOADABLE || status == FeatureStatus.DOWNLOADING) {
								DOWNLOADABLE_STATUS_TEXT
							} else {
								buildRestrictedMessage(resolveFriendlyDeviceLabel(), null)
							},
						),
					)
				}
				val warmupRes = retryOnColdService {
					withTimeoutOrNull(AICORE_IPC_TIMEOUT_MS) { model.warmup() }
						?: error("AICore warmup timed out")
				}
				if (warmupRes.isFailure) {
					lastWarmedUpClient = null
					return Result.failure(warmupRes.exceptionOrNull() ?: IllegalStateException("AICore warmup failed"))
				}
				lastWarmedUpClient = model
				lastWarmedUpAtMs = System.currentTimeMillis()
			}
			val req = GenerateContentRequest.Builder(TextPart(prompt)).apply {
				if (maxOutputTokens != null) {
					this.maxOutputTokens = maxOutputTokens
				}
			}.build()
			val response = retryOnBusy {
				withTimeoutOrNull(AICORE_INFERENCE_TIMEOUT_MS) { model.generateContent(req) }
					?: error("Gemini Nano generation timed out")
			}
			val text = response.candidates.firstOrNull()?.text?.trim().orEmpty()
			if (text.isEmpty()) {
				Result.failure(IllegalStateException("Gemini Nano returned an empty response"))
			} else {
				Result.success(text)
			}
		} catch (t: Throwable) {
			if (t is CancellationException) throw t
			Result.failure(t)
		}
	}

	private fun createPromptClient(profile: NanoProfile): GenerativeModel {
		if (profile.useDefaultClient) {
			return Generation.getClient()
		}
		val modelCfg = ModelConfig.builder().apply {
			releaseStage = profile.releaseStage
			preference = profile.preference
		}.build()
		val genCfg = GenerationConfig.builder().apply {
			modelConfig = modelCfg
		}.build()
		return Generation.getClient(genCfg)
	}

	private fun resolveFriendlyDeviceLabel(): String {
		val model = Build.MODEL.orEmpty().trim()
		val modelUpper = model.uppercase(Locale.ROOT)
		return when {
			modelUpper.startsWith("SM-S938") -> "S25 Ultra"
			modelUpper.startsWith("SM-S93") -> "Galaxy S25"
			modelUpper.startsWith("SM-S928") -> "S24 Ultra"
			modelUpper.startsWith("SM-S92") -> "Galaxy S24"
			model.isNotBlank() -> model
			else -> "Android Device"
		}
	}

	private fun isBindingOrAccessRestriction(err: Throwable?): Boolean {
		if (err is GenAiException) {
			return when (err.errorCode) {
				GENAI_ERR_BUSY,
				GENAI_ERR_REQUEST_TOO_LARGE,
				GENAI_ERR_RESPONSE_GENERATION_ERROR,
				GENAI_ERR_PER_APP_BATTERY_QUOTA,
				GENAI_ERR_BACKGROUND_USE_BLOCKED,
				GENAI_ERR_REQUEST_TOO_SMALL,
				-> false
				else -> true
			}
		}
		val msg = err?.message?.lowercase(Locale.ROOT).orEmpty()
		return msg.contains("bind") ||
			msg.contains("permission") ||
			msg.contains("security") ||
			msg.contains("denied") ||
			msg.contains("persistent") ||
			msg.contains("aicore")
	}

	private fun describeNanoFailure(deviceLabel: String, err: Throwable?): String {
		if (err is GenAiException) {
			val codeSuffix = formatGenAiError(err)?.let { " [$it]" }.orEmpty()
			return when (err.errorCode) {
				GENAI_ERR_BUSY -> "AICore is busy initializing or serving another request; retry in a moment.$codeSuffix"
				GENAI_ERR_REQUEST_TOO_LARGE -> "Prompt exceeded Gemini Nano's on-device input limit.$codeSuffix"
				GENAI_ERR_REQUEST_TOO_SMALL -> "Input text was shorter than Gemini Nano Summarizer's minimum length.$codeSuffix"
				GENAI_ERR_RESPONSE_GENERATION_ERROR -> "Gemini Nano failed to generate tokens for this prompt.$codeSuffix"
				GENAI_ERR_PER_APP_BATTERY_QUOTA -> "AICore battery quota for this app was temporarily exceeded.$codeSuffix"
				GENAI_ERR_BACKGROUND_USE_BLOCKED -> "AICore denied inference while app is not in foreground.$codeSuffix"
				else -> buildRestrictedMessage(deviceLabel, err)
			}
		}
		if (isBindingOrAccessRestriction(err)) {
			return buildRestrictedMessage(deviceLabel, err)
		}
		return err?.localizedMessage?.trim()?.takeIf { it.isNotEmpty() }
			?: "Gemini Nano inference failed on $deviceLabel"
	}

	private fun buildRestrictedMessage(deviceLabel: String, err: Throwable?): String {
		val suffix = formatGenAiError(err)?.let { " [$it]" }.orEmpty()
		return "🟠 AICore Installed on $deviceLabel — Enable \"AICore Persistent\" in Android Developer Options (Auto-routing via Local LiteRT/GGUF when locked)$suffix"
	}

	private fun isKnownFlagshipAiCoreHardware(): Boolean {
		val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			Build.SOC_MODEL.orEmpty().uppercase(Locale.ROOT)
		} else {
			Build.HARDWARE.orEmpty().uppercase(Locale.ROOT)
		}
		val model = Build.MODEL.orEmpty().uppercase(Locale.ROOT)
		return soc.contains("SM8750") ||
			soc.contains("SM8650") ||
			soc.contains("TENSOR") ||
			model.startsWith("SM-S93") ||
			model.startsWith("SM-S92") ||
			model.contains("PIXEL 8") ||
			model.contains("PIXEL 9") ||
			model.contains("PIXEL 10")
	}

	/**
	 * Strips prompt/bullet scaffolding and returns cleaned narrative text, or `null` when there is
	 * too little factual text (< 120 chars) so callers fall back cleanly instead of injecting filler.
	 */
	private fun prepareSummarizerArticleOrNull(rawArticle: String): String? {
		val cleanedLines = rawArticle
			.lineSequence()
			.map { line ->
				line.trim()
					.removePrefix("- ")
					.removePrefix("* ")
					.removePrefix("• ")
					.trim()
			}
			.filter { line ->
				line.isNotEmpty() && !META_NOISE_PREFIX_REGEX.containsMatchIn(line)
			}
			.toList()

		val baseProse = cleanedLines
			.joinToString(" ")
			.replace(MULTI_SPACE_REGEX, " ")
			.trim()

		return baseProse.takeIf { it.length >= MIN_SUMMARIZER_ARTICLE_CHARS }
	}

	private fun getOrCreateSummarizerLocked(depth: RecapDepth): Summarizer? = when (depth) {
		RecapDepth.BRIEF -> cachedBriefSummarizer ?: runCatching {
			createSummarizerClient(SummarizerOptions.OutputType.ONE_BULLET)
		}.getOrNull()?.also { cachedBriefSummarizer = it }

		RecapDepth.DETAILED -> cachedDetailedSummarizer ?: runCatching {
			createSummarizerClient(SummarizerOptions.OutputType.THREE_BULLETS)
		}.getOrNull()?.also { cachedDetailedSummarizer = it }
	}

	private fun createSummarizerClient(outputType: Int): Summarizer {
		val options = SummarizerOptions.builder(context)
			.setInputType(SummarizerOptions.InputType.ARTICLE)
			.setOutputType(outputType)
			.setLanguage(SummarizerOptions.Language.ENGLISH)
			.setLongInputAutoTruncationEnabled(true)
			.build()
		return Summarization.getClient(options)
	}

	private fun closeOtherPromptLocked(keep: GenerativeModel?) {
		val old = cachedClient
		if (old != null && old !== keep) {
			runCatching { old.close() }
		}
	}

	private fun closeNonMatching(a: GenerativeModel?, b: GenerativeModel?, keep: GenerativeModel?) {
		if (a != null && a !== keep && a !== cachedClient) runCatching { a.close() }
		if (b != null && b !== keep && b !== cachedClient) runCatching { b.close() }
	}

	private fun formatGenAiError(err: Throwable?): String? = when (err) {
		is GenAiException -> "GenAiException code=${err.errorCode}, aicore=${err.aiCoreErrorCode}"
		null -> null
		else -> err.localizedMessage ?: err::class.java.simpleName
	}

	private companion object {
		const val AICORE_PACKAGE = "com.google.android.aicore"
		const val MIN_AICORE_VERSION_CODE = 193_575L
		const val MIN_SUMMARIZER_ARTICLE_CHARS = 120
		const val COLD_WARMUP_RETRY_DELAY_MS = 400L
		const val BUSY_RETRY_1_MS = 600L
		const val BUSY_RETRY_2_MS = 1_500L
		const val AICORE_IPC_TIMEOUT_MS = 15_000L
		const val AICORE_INFERENCE_TIMEOUT_MS = 20_000L
		const val WARMUP_TTL_MS = 60_000L
		const val SESSION_CACHE_TTL_MS = 300_000L
		const val GENAI_ERR_BUSY = 9
		const val GENAI_ERR_REQUEST_TOO_LARGE = 12
		const val GENAI_ERR_RESPONSE_GENERATION_ERROR = 15
		const val GENAI_ERR_PER_APP_BATTERY_QUOTA = 27
		const val GENAI_ERR_BACKGROUND_USE_BLOCKED = 30
		const val GENAI_ERR_REQUEST_TOO_SMALL = -100
		const val READY_STATUS_TEXT = "🟢 Connected & Ready • Gemini Nano (On-Device AICore)"
		const val DOWNLOADABLE_STATUS_TEXT = "🟡 AICore Detected — Tap to Initialize & Download Nano Weights"
		val MULTI_SPACE_REGEX = Regex("\\s+")
		val META_NOISE_PREFIX_REGEX = Regex(
			"""^(task|system|instruction|respond strictly|you are\b|critical anti-spoiler|never mention|avoid spoilers)\b""",
			RegexOption.IGNORE_CASE,
		)

		val PROFILES = listOf(
			NanoProfile("Default AICore", useDefaultClient = true),
			NanoProfile("Stable • Full", useDefaultClient = false, ModelReleaseStage.STABLE, ModelPreference.FULL),
			NanoProfile("Stable • Fast", useDefaultClient = false, ModelReleaseStage.STABLE, ModelPreference.FAST),
			NanoProfile("Preview • Full", useDefaultClient = false, ModelReleaseStage.PREVIEW, ModelPreference.FULL),
			NanoProfile("Preview • Fast", useDefaultClient = false, ModelReleaseStage.PREVIEW, ModelPreference.FAST),
		)
	}
}
