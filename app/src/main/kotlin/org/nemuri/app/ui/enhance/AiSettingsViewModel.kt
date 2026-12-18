package org.nemuri.app.ui.enhance

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.ai.data.AiSecretStore
import org.koitharu.kotatsu.ai.data.LocalModelManager
import org.koitharu.kotatsu.ai.domain.AiConnectionTestResult
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.LocalEmbeddingClient
import org.koitharu.kotatsu.ai.domain.LocalLlmAccelerator
import org.koitharu.kotatsu.ai.domain.LocalLlmClient
import org.koitharu.kotatsu.ai.domain.LocalLlmRamResidency
import org.koitharu.kotatsu.ai.domain.LocalModelDownloadState
import org.koitharu.kotatsu.ai.domain.NanoAvailability
import org.koitharu.kotatsu.ai.domain.NemuriAiRouter
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.WhereWasIPrefetchMode
import org.koitharu.kotatsu.ai.domain.WhereWasIRecapUseCase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.nemuri.app.ui.components.NemuriToastManager
import javax.inject.Inject
import javax.inject.Provider

@Immutable
data class LocalModelUiItem(
	val id: String,
	val title: String,
	val subtitle: String,
	val isDownloadable: Boolean,
	val isDownloaded: Boolean,
	val isSelected: Boolean,
	val sizeMb: Long,
	val isRecommended: Boolean = false,
	val hardwareBadge: String = "[NPU / GPU]",
	val supportsVision: Boolean = false,
	val isEmbeddingModel: Boolean = false,
)

@Immutable
data class AiSettingsUiState(
	val aiMode: AiMode = AiMode.AUTO,
	val nanoAvailability: NanoAvailability = NanoAvailability.UNAVAILABLE,
	val nanoDiagnosticMessage: String = "",
	val isCheckingNano: Boolean = true,
	val isDownloadingNano: Boolean = false,
	val nanoDownloadedMb: Long = 0L,
	val isLocalRuntimeSupported: Boolean = false,
	val localAccelerator: LocalLlmAccelerator = LocalLlmAccelerator.AUTO,
	val localLlmRamResidency: LocalLlmRamResidency = LocalLlmRamResidency.UNLOAD_IN_READER,
	val localDelegateStatus: String = "",
	val selectedLocalModelId: String = "",
	val localCatalog: List<LocalModelUiItem> = emptyList(),
	val localDownloadState: LocalModelDownloadState = LocalModelDownloadState(),
	val isLocalModelLoadedInRam: Boolean = false,
	val localTotalDiskMb: Long = 0L,
	val remoteUrl: String = "http://127.0.0.1:11434/v1",
	val remoteModel: String = "qwen3:4b",
	val hasOpenAiKey: Boolean = false,
	val geminiModel: String = "gemini-2.5-flash",
	val hasGeminiKey: Boolean = false,
	val geminiZeroThinkingEnabled: Boolean = true,
	val hasHuggingFaceToken: Boolean = false,
	val showRecapCard: Boolean = true,
	val includeNovelExcerpt: Boolean = true,
	val recapDepth: RecapDepth = RecapDepth.DETAILED,
	val whereWasIPrefetchMode: WhereWasIPrefetchMode = WhereWasIPrefetchMode.ON_TAP_ONLY,
	val isTestingConnection: Boolean = false,
	val testResult: AiConnectionTestResult? = null,
)

private data class AiDynamicState(
	val nanoAvailability: NanoAvailability = NanoAvailability.UNAVAILABLE,
	val nanoDiagnosticMessage: String = "",
	val isCheckingNano: Boolean = true,
	val isDownloadingNano: Boolean = false,
	val nanoDownloadedMb: Long = 0L,
	val hasOpenAiKey: Boolean = false,
	val hasGeminiKey: Boolean = false,
	val hasHuggingFaceToken: Boolean = false,
	val isTestingConnection: Boolean = false,
	val testResult: AiConnectionTestResult? = null,
)

@HiltViewModel
class AiSettingsViewModel @Inject constructor(
	private val settings: AppSettings,
	private val secretStore: AiSecretStore,
	private val aiRouterProvider: Provider<NemuriAiRouter>,
	private val localModelManager: LocalModelManager,
	private val localLlmClientProvider: Provider<LocalLlmClient>,
	private val localEmbeddingClientProvider: Provider<LocalEmbeddingClient>,
	private val recapUseCaseProvider: Provider<WhereWasIRecapUseCase>,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val dynamicState = MutableStateFlow(
		AiDynamicState(
			hasOpenAiKey = secretStore.hasOpenAiApiKey(),
			hasGeminiKey = secretStore.hasGeminiApiKey(),
			hasHuggingFaceToken = secretStore.hasHuggingFaceToken(),
		),
	)
	private var activeTestJob: Job? = null

	init {
		refreshNanoStatus(forceRefresh = false)
	}

	val uiState: StateFlow<AiSettingsUiState> = combine(
		settings.observeChanges().onStart { emit(null) },
		dynamicState,
		localModelManager.downloadState,
		localModelManager.inventoryVersion,
		localLlmClientProvider.get().isModelLoadedInRam,
	) { _, dyn, localDl, _, loadedInRam ->
		val selectedLocalId = settings.aiLocalModelId
		val catalogItems = localModelManager.catalog.map { entry ->
			val downloadedBytes = localModelManager.getDownloadedSizeBytes(entry.id)
			val downloaded = downloadedBytes > 0L
			val mb = (if (downloaded) downloadedBytes else entry.approxSizeBytes) / (1024L * 1024L)
			LocalModelUiItem(
				id = entry.id,
				title = entry.title,
				subtitle = entry.subtitle,
				isDownloadable = entry.downloadUrl != null,
				isDownloaded = downloaded,
				isSelected = !entry.isEmbeddingModel && selectedLocalId == entry.id,
				sizeMb = mb,
				isRecommended = entry.isRecommended,
				hardwareBadge = entry.hardwareBadge,
				supportsVision = entry.supportsVision,
				isEmbeddingModel = entry.isEmbeddingModel,
			)
		}
		val currentAccel = LocalLlmAccelerator.fromKey(settings.localLlmComputeDelegate)
		val localClient = localLlmClientProvider.get()
		AiSettingsUiState(
			aiMode = AiMode.fromKey(settings.aiMode),
			nanoAvailability = dyn.nanoAvailability,
			nanoDiagnosticMessage = dyn.nanoDiagnosticMessage,
			isCheckingNano = dyn.isCheckingNano,
			isDownloadingNano = dyn.isDownloadingNano,
			nanoDownloadedMb = dyn.nanoDownloadedMb,
			isLocalRuntimeSupported = localClient.isRuntimeSupported,
			localAccelerator = currentAccel,
			localLlmRamResidency = LocalLlmRamResidency.fromKey(settings.localLlmRamResidencyKey),
			localDelegateStatus = localClient.computeDelegateStatusLabel(currentAccel),
			selectedLocalModelId = selectedLocalId,
			localCatalog = catalogItems,
			localDownloadState = localDl,
			isLocalModelLoadedInRam = loadedInRam,
			localTotalDiskMb = localModelManager.totalDiskUsageBytes() / (1024L * 1024L),
			remoteUrl = settings.aiRemoteUrl,
			remoteModel = settings.aiRemoteModel,
			hasOpenAiKey = dyn.hasOpenAiKey,
			geminiModel = settings.aiGeminiModel,
			hasGeminiKey = dyn.hasGeminiKey,
			geminiZeroThinkingEnabled = settings.isGeminiZeroThinkingEnabled,
			hasHuggingFaceToken = dyn.hasHuggingFaceToken,
			showRecapCard = settings.isAiShowRecapCard,
			includeNovelExcerpt = settings.isAiIncludeNovelExcerpt,
			recapDepth = RecapDepth.fromKey(settings.aiRecapDepth),
			whereWasIPrefetchMode = WhereWasIPrefetchMode.fromKey(settings.whereWasIPrefetchModeKey),
			isTestingConnection = dyn.isTestingConnection,
			testResult = dyn.testResult,
		)
	}.flowOn(Dispatchers.IO).stateIn(
		scope = viewModelScope,
		started = SharingStarted.WhileSubscribed(5_000L),
		initialValue = AiSettingsUiState(),
	)

	fun setLocalAccelerator(accel: LocalLlmAccelerator) {
		settings.localLlmComputeDelegate = accel.key
		localLlmClientProvider.get().refreshDelegateStatus()
		dynamicState.update { it.copy(testResult = null) }
	}

	fun selectLocalModel(modelId: String) {
		if (localModelManager.findEntry(modelId)?.isEmbeddingModel == true) return
		settings.aiLocalModelId = modelId
		localLlmClientProvider.get().refreshDelegateStatus()
		dynamicState.update { it.copy(testResult = null) }
	}

	fun downloadLocalModel(modelId: String) {
		if (localModelManager.downloadState.value.activeModelId != null) return
		viewModelScope.launch(Dispatchers.IO) {
			val result = localModelManager.downloadModel(modelId)
			result.onSuccess {
				toastManager.show("Local model ready for offline recaps")
			}.onFailure { err ->
				val msg = err.localizedMessage
				if (!msg.isNullOrBlank() && !msg.contains("cancel", ignoreCase = true)) {
					toastManager.show(msg)
				}
			}
		}
	}

	fun cancelLocalDownload() {
		localModelManager.cancelDownload()
		toastManager.show("Model download cancelled")
	}

	fun importLocalModelUri(uri: Uri) {
		viewModelScope.launch(Dispatchers.IO) {
			toastManager.show("Importing local model (.litertlm / .task)…")
			localModelManager.importModelFromUri(uri).onSuccess {
				localLlmClientProvider.get().refreshDelegateStatus()
				toastManager.show("Custom model imported and selected")
			}.onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Failed to import model file")
			}
		}
	}

	fun deleteLocalModel(modelId: String) {
		viewModelScope.launch(Dispatchers.IO) {
			if (modelId == LocalModelManager.EMBEDDING_MODEL_ID) {
				localEmbeddingClientProvider.get().releaseNow()
			} else {
				localLlmClientProvider.get().unloadNow()
			}
			if (localModelManager.deleteModel(modelId)) {
				toastManager.show("Deleted local model weights")
			}
		}
	}

	fun unloadLocalModelFromRam() {
		viewModelScope.launch(Dispatchers.IO) {
			localLlmClientProvider.get().unloadNow()
			localEmbeddingClientProvider.get().releaseNow()
			toastManager.show("Unloaded local LLM from RAM")
		}
	}

	fun setAiMode(mode: AiMode) {
		settings.aiMode = mode.key
		dynamicState.update { it.copy(testResult = null) }
	}

	fun refreshNanoStatus(forceRefresh: Boolean = true) {
		viewModelScope.launch(Dispatchers.IO) {
			dynamicState.update { it.copy(isCheckingNano = true) }
			try {
				val diag = aiRouterProvider.get().checkNanoDiagnostics(forceRefresh = forceRefresh)
				dynamicState.update {
					it.copy(
						nanoAvailability = diag.availability,
						nanoDiagnosticMessage = diag.detailMessage,
						isCheckingNano = false,
					)
				}
			} finally {
				dynamicState.update { it.copy(isCheckingNano = false) }
			}
		}
	}

	fun downloadNanoModel() {
		if (dynamicState.value.isDownloadingNano) return
		viewModelScope.launch(Dispatchers.IO) {
			dynamicState.update {
				it.copy(
					isDownloadingNano = true,
					nanoAvailability = NanoAvailability.DOWNLOADING,
					nanoDownloadedMb = 0L,
				)
			}
			try {
				val result = aiRouterProvider.get().downloadNanoModel { bytes ->
					val mb = bytes / (1024L * 1024L)
					dynamicState.update { it.copy(nanoDownloadedMb = mb) }
				}
				val diag = aiRouterProvider.get().checkNanoDiagnostics(forceRefresh = true)
				dynamicState.update {
					it.copy(
						isDownloadingNano = false,
						nanoAvailability = diag.availability,
						nanoDiagnosticMessage = diag.detailMessage,
					)
				}
				result.onSuccess {
					toastManager.show("Gemini Nano model downloaded")
				}.onFailure { err ->
					toastManager.show(err.localizedMessage ?: "Gemini Nano download failed")
				}
			} finally {
				dynamicState.update { it.copy(isDownloadingNano = false) }
			}
		}
	}

	fun saveRemoteConfig(url: String, model: String, bearerTokenInput: String?) {
		settings.aiRemoteUrl = url.trim().ifEmpty { "http://127.0.0.1:11434/v1" }
		settings.aiRemoteModel = model.trim().ifEmpty { "llama3.2" }
		settings.isAiRemoteConfiguredByUser = true
		if (bearerTokenInput != null) {
			secretStore.setOpenAiApiKey(bearerTokenInput)
		}
		dynamicState.update {
			it.copy(hasOpenAiKey = secretStore.hasOpenAiApiKey(), testResult = null)
		}
		toastManager.show("OpenAI / Ollama endpoint saved")
	}

	fun clearOpenAiApiKey() {
		secretStore.setOpenAiApiKey("")
		dynamicState.update { it.copy(hasOpenAiKey = false, testResult = null) }
		toastManager.show("Bearer token cleared from Keystore")
	}

	fun saveGeminiConfig(model: String, apiKeyInput: String?) {
		settings.aiGeminiModel = model.trim().ifEmpty { "gemini-2.5-flash" }
		if (apiKeyInput != null) {
			secretStore.setGeminiApiKey(apiKeyInput)
		}
		dynamicState.update {
			it.copy(hasGeminiKey = secretStore.hasGeminiApiKey(), testResult = null)
		}
		toastManager.show("Gemini API config saved (encrypted)")
	}

	fun clearGeminiApiKey() {
		secretStore.setGeminiApiKey("")
		dynamicState.update { it.copy(hasGeminiKey = false, testResult = null) }
		toastManager.show("Gemini API key cleared from Keystore")
	}

	fun setHuggingFaceToken(token: String) {
		secretStore.setHuggingFaceToken(token)
		val saved = secretStore.hasHuggingFaceToken()
		dynamicState.update { it.copy(hasHuggingFaceToken = saved) }
		toastManager.show(
			if (saved) "HuggingFace token saved (encrypted)" else "HuggingFace token cleared",
		)
	}

	fun clearHuggingFaceToken() {
		secretStore.setHuggingFaceToken("")
		dynamicState.update { it.copy(hasHuggingFaceToken = false) }
		toastManager.show("HuggingFace token cleared from Keystore")
	}

	fun setShowRecapCard(enabled: Boolean) {
		settings.isAiShowRecapCard = enabled
	}

	fun setIncludeNovelExcerpt(enabled: Boolean) {
		settings.isAiIncludeNovelExcerpt = enabled
	}

	fun setRecapDepth(depth: RecapDepth) {
		settings.aiRecapDepth = depth.key
	}

	fun setLocalLlmRamResidency(residency: LocalLlmRamResidency) {
		settings.localLlmRamResidencyKey = residency.key
	}

	fun setGeminiZeroThinkingEnabled(enabled: Boolean) {
		settings.isGeminiZeroThinkingEnabled = enabled
		dynamicState.update { it.copy(testResult = null) }
	}

	fun setWhereWasIPrefetchMode(mode: WhereWasIPrefetchMode) {
		settings.whereWasIPrefetchModeKey = mode.key
	}

	fun testActiveBackend() {
		if (dynamicState.value.isTestingConnection) return
		activeTestJob = viewModelScope.launch(Dispatchers.IO) {
			dynamicState.update { it.copy(isTestingConnection = true, testResult = null) }
			try {
				val res = aiRouterProvider.get().testActiveBackend()
				val latestDiag = runCatching {
					aiRouterProvider.get().checkNanoDiagnostics(forceRefresh = false)
				}.getOrNull()
				dynamicState.update { state ->
					state.copy(
						isTestingConnection = false,
						testResult = res,
						nanoAvailability = latestDiag?.availability ?: state.nanoAvailability,
						nanoDiagnosticMessage = latestDiag?.detailMessage ?: state.nanoDiagnosticMessage,
					)
				}
			} catch (e: CancellationException) {
				throw e
			} finally {
				dynamicState.update { it.copy(isTestingConnection = false) }
			}
		}
	}

	fun cancelActiveBackendTest() {
		activeTestJob?.cancel()
		activeTestJob = null
		dynamicState.update { it.copy(isTestingConnection = false) }
		toastManager.show("AI test cancelled")
	}

	fun clearAllCachedRecaps() {
		viewModelScope.launch(Dispatchers.IO) {
			recapUseCaseProvider.get().clearAllCaches()
			toastManager.show("Cleared cached AI recaps")
		}
	}
}
