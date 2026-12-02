package org.nemuri.app.ui.enhance

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.ai.data.AiSecretStore
import org.koitharu.kotatsu.ai.data.LocalModelManager
import org.koitharu.kotatsu.ai.domain.AiConnectionTestResult
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.LocalLlmAccelerator
import org.koitharu.kotatsu.ai.domain.LocalLlmClient
import org.koitharu.kotatsu.ai.domain.LocalLlmRamResidency
import org.koitharu.kotatsu.ai.domain.LocalModelDownloadState
import org.koitharu.kotatsu.ai.domain.NanoAvailability
import org.koitharu.kotatsu.ai.domain.NemuriAiRouter
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.WhereWasIPrefetchMode
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.DuplicateWinnerStrategy
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.NeuralModelDownloadState
import org.koitharu.kotatsu.reader.domain.NeuralUpscaleModelManager
import org.koitharu.kotatsu.reader.domain.NpuHiResPolicy
import org.koitharu.kotatsu.reader.domain.NpuRamResidency
import org.koitharu.kotatsu.reader.domain.PageUpscaleEngine
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.koitharu.kotatsu.stats.data.StatsRepository
import org.koitharu.kotatsu.stats.domain.StatsPeriod
import org.nemuri.app.core.cover.CoverVaultManager
import org.nemuri.app.core.cover.CoverVaultStats
import org.nemuri.app.core.crosswalk.CrosswalkResolver
import org.nemuri.app.core.tracker.HiatusMonitor
import org.nemuri.app.core.tracker.HiatusReturnEntry
import org.nemuri.app.reader.WideSplitMode
import org.nemuri.app.ui.components.NemuriToastManager
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider

@Immutable
data class EnhanceNeuralModelItem(
	val id: String,
	val title: String,
	val subtitle: String,
	val isRecommended: Boolean,
	val isDownloadable: Boolean,
	val isDownloaded: Boolean,
	val isSelected: Boolean,
	val sizeLabel: String,
)

@Immutable
data class EnhanceHubUiState(
	val libraryCount: Int = 0,
	val brokenSourcesCount: Int = 0,
	val brokenTitlesCount: Int = 0,
	val brokenSourceEntries: List<Pair<String, Int>> = emptyList(),
	val duplicatePairsCount: Int = 0,
	val editionVariantPairsCount: Int = 0,
	val needsReviewPairsCount: Int = 0,
	val totalReadingTimeMs: Long = 0L,
	val currentStreakDays: Int = 0,
	// Overview: Storage & Memory
	val neuralCacheBytes: Long = 0L,
	val coverShelfBytes: Long = 0L,
	val coverShelfCount: Int = 0,
	val coverHeroBytes: Long = 0L,
	val isOptimizingCovers: Boolean = false,
	val isLocalModelLoadedInRam: Boolean = false,
	val isAutoUnloadLlmOnReaderLaunch: Boolean = true,
	// Library Care: Crosswalk & Hiatus
	val crosswalkMasterCount: Int = 0,
	val crosswalkLinkedMangaCount: Int = 0,
	val isSyncingCrosswalk: Boolean = false,
	val crosswalkSnapshotUrl: String = AppSettings.DEFAULT_CROSSWALK_SNAPSHOT_URL,
	val crosswalkLastSyncMs: Long = 0L,
	val crosswalkStatusMessage: String = "",
	val isHiatusMonitorEnabled: Boolean = true,
	val dormantSeriesCount: Int = 0,
	val pausedSeriesCount: Int = 0,
	val hiatusReturns: List<HiatusReturnEntry> = emptyList(),
	val isDuplicateCheckOnAdd: Boolean = true,
	val isDuplicateProgressMigrated: Boolean = true,
	val duplicateWinnerStrategy: DuplicateWinnerStrategy = DuplicateWinnerStrategy.MOST_CHAPTERS,
	val ignoredDuplicatePairsCount: Int = 0,
	// Shaders & Page
	val isReaderTopInfoStripEnabled: Boolean = true,
	val isReaderSeamlessStitchEnabled: Boolean = true,
	val wideSplitMode: WideSplitMode = WideSplitMode.MANUAL,
	val readerShaderPreset: ReaderShaderPreset = ReaderShaderPreset.OFF,
	val readerShaderStrength: Float = 0.75f,
	val isReaderDescreenEnabled: Boolean = false,
	val isReaderInkLevelsEnabled: Boolean = false,
	val isReaderAmoledNightMode: Boolean = false,
	val isReaderAmbientGlowEnabled: Boolean = false,
	val activeShaderLabel: String = "Off",
	val isWarmBedtimePresetActive: Boolean = false,
	val sampleCoverUrl: String? = null,
	// NPU Upscaler Studio (inline 7-model catalog)
	val isNeuralUpscaleSupported: Boolean = false,
	val isNeuralUpscaleEnabled: Boolean = false,
	val activeNeuralDelegateLabel: String = "",
	val neuralAccelerator: NeuralAccelerator = NeuralAccelerator.AUTO,
	val hasReadyNeuralModel: Boolean = false,
	val isNeuralPreloadEnabled: Boolean = true,
	val npuLookaheadPages: Int = 2,
	val npuHiResPolicy: NpuHiResPolicy = NpuHiResPolicy.SKIP_1400PX,
	val npuRamResidency: NpuRamResidency = NpuRamResidency.READER_OPEN,
	val selectedNeuralModelId: String = "",
	val neuralMangaDefaultModelId: String = "span_2x_manga",
	val neuralWebtoonDefaultModelId: String = "real_cugan_2x_conservative",
	val neuralCatalog: List<EnhanceNeuralModelItem> = emptyList(),
	val neuralDownloadState: NeuralModelDownloadState = NeuralModelDownloadState(),
	// Text & Vision AI
	val aiMode: AiMode = AiMode.AUTO,
	val aiModeLabel: String = "Auto",
	val activeAiEngineLabel: String = "Auto",
	val hasGeminiKey: Boolean = false,
	val isGeminiZeroThinkingEnabled: Boolean = true,
	val hasHuggingFaceToken: Boolean = false,
	val isLocalRuntimeSupported: Boolean = false,
	val localLlmAccelerator: LocalLlmAccelerator = LocalLlmAccelerator.AUTO,
	val localLlmRamResidency: LocalLlmRamResidency = LocalLlmRamResidency.UNLOAD_IN_READER,
	val localDelegateStatus: String = "",
	val localTotalDiskMb: Long = 0L,
	val localCatalog: List<LocalModelUiItem> = emptyList(),
	val localDownloadState: LocalModelDownloadState = LocalModelDownloadState(),
	val aiRecapDepth: RecapDepth = RecapDepth.DETAILED,
	val whereWasIPrefetchMode: WhereWasIPrefetchMode = WhereWasIPrefetchMode.SMART_STALE_LOCAL_ONLY,
	val isAiShowRecapCard: Boolean = true,
	val isAiIncludeNovelExcerpt: Boolean = true,
	val isResonanceEnabled: Boolean = true,
	val isCharacterCodexEnabled: Boolean = true,
	val isOcrLensEnabled: Boolean = true,
	val aiOcrSourceScript: String = "AUTO",
	val aiOcrTargetLanguage: String = "English",
	val isTestingAi: Boolean = false,
	val aiTestResult: AiConnectionTestResult? = null,
	val nanoAvailability: NanoAvailability = NanoAvailability.UNAVAILABLE,
	val nanoStatusMessage: String = "",
	val isCheckingNano: Boolean = false,
	val isDownloadingNano: Boolean = false,
	val nanoDownloadedMb: Long = 0L,
	val isStatsEnabled: Boolean = true,
	val isScanningHealth: Boolean = true,
)

private data class EnhanceStatsResult(
	val isScanning: Boolean = true,
	val totalReadingTimeMs: Long = 0L,
	val currentStreakDays: Int = 0,
)

private data class EnhanceAiTestState(
	val isTesting: Boolean = false,
	val result: AiConnectionTestResult? = null,
)

private data class EnhanceNanoState(
	val availability: NanoAvailability = NanoAvailability.UNAVAILABLE,
	val detailMessage: String = "",
	val isChecking: Boolean = false,
	val isDownloading: Boolean = false,
	val downloadedMb: Long = 0L,
)

private data class EnhanceLocalLlmState(
	val isLoadedInRam: Boolean = false,
	val delegateStatus: String = "",
	val downloadState: LocalModelDownloadState = LocalModelDownloadState(),
	val inventoryVersion: Int = 0,
)

private data class EnhanceExtraRuntimeState(
	val aiTestState: EnhanceAiTestState = EnhanceAiTestState(),
	val localLlmState: EnhanceLocalLlmState = EnhanceLocalLlmState(),
	val activeAiEngineLabel: String = "Auto",
	val sampleCoverUrl: String? = null,
	val hasHuggingFaceToken: Boolean = false,
	val nanoState: EnhanceNanoState = EnhanceNanoState(),
)

private data class EnhanceCrosswalkLiveState(
	val masterCount: Int = 0,
	val linkedMangaCount: Int = 0,
	val isSyncing: Boolean = false,
	val statusMessage: String = "",
)

private data class EnhanceVaultAndCrosswalkState(
	val coverStats: CoverVaultStats = CoverVaultStats(),
	val isOptimizingCovers: Boolean = false,
	val masterCount: Int = 0,
	val linkedMangaCount: Int = 0,
	val isSyncingCrosswalk: Boolean = false,
	val crosswalkStatusMessage: String = "",
	val dormantCount: Int = 0,
	val pausedCount: Int = 0,
	val hiatusReturns: List<HiatusReturnEntry> = emptyList(),
)

private data class EnhanceNeuralState(
	val delegateLabel: String = "",
	val cacheBytes: Long = 0L,
	val dlState: NeuralModelDownloadState = NeuralModelDownloadState(),
	val inventoryVersion: Int = 0,
)

@HiltViewModel
class EnhanceHubViewModel @Inject constructor(
	private val favouritesRepository: FavouritesRepository,
	private val historyRepository: HistoryRepository,
	private val databaseProvider: Provider<MangaDatabase>,
	private val sourcesRepository: MangaSourcesRepository,
	private val statsRepository: StatsRepository,
	private val duplicateCache: LibraryDuplicateCache,
	private val pageUpscaleEngine: PageUpscaleEngine,
	private val upscaleModelManager: NeuralUpscaleModelManager,
	private val coverVaultManager: CoverVaultManager,
	private val crosswalkResolver: CrosswalkResolver,
	private val hiatusMonitor: HiatusMonitor,
	private val aiRouterProvider: Provider<NemuriAiRouter>,
	private val localModelManager: LocalModelManager,
	private val localLlmClientProvider: Provider<LocalLlmClient>,
	private val secretStore: AiSecretStore,
	private val settings: AppSettings,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val statsResultFlow = MutableStateFlow(EnhanceStatsResult())
	private val aiTestStateFlow = MutableStateFlow(EnhanceAiTestState())
	private val sampleCoverUrlFlow = MutableStateFlow<String?>(null)
	private val activeAiEngineLabelFlow = MutableStateFlow("Auto")
	private val isOptimizingCoversFlow = MutableStateFlow(false)
	private val isSyncingCrosswalkFlow = MutableStateFlow(false)
	private val crosswalkStatusMessageFlow = MutableStateFlow("")
	private val dormantCountsFlow = MutableStateFlow(0 to 0)
	private val hasHfTokenFlow = MutableStateFlow(secretStore.hasHuggingFaceToken())
	private val nanoStateFlow = MutableStateFlow(EnhanceNanoState())

	init {
		refreshDiagnostics()
		refreshNanoStatus(forceRefresh = false)
		viewModelScope.launch(Dispatchers.IO) {
			settings.observe(
				AppSettings.KEY_AI_MODE,
				AppSettings.KEY_AI_LOCAL_MODEL_ID,
				AppSettings.KEY_AI_LOCAL_ACCELERATOR,
				AppSettings.KEY_AI_GEMINI_MODEL,
				AppSettings.KEY_AI_REMOTE_URL,
				AppSettings.KEY_AI_REMOTE_MODEL,
				AppSettings.KEY_AI_REMOTE_ENABLED,
			).collect {
				localLlmClientProvider.get().refreshDelegateStatus()
				refreshActiveAiEngineLabel()
			}
		}
	}

	private val neuralCombinedFlow = combine(
		pageUpscaleEngine.activeDelegateLabel,
		pageUpscaleEngine.cacheBytesFlow,
		upscaleModelManager.downloadState,
		upscaleModelManager.inventoryVersion,
	) { label, bytes, dlState, inv ->
		EnhanceNeuralState(
			delegateLabel = label,
			cacheBytes = bytes,
			dlState = dlState,
			inventoryVersion = inv,
		)
	}

	private val localLlmCombinedFlow = combine(
		localLlmClientProvider.get().isModelLoadedInRam,
		localLlmClientProvider.get().activeDelegateStatus,
		localModelManager.downloadState,
		localModelManager.inventoryVersion,
	) { loadedInRam, delegateStatus, dlState, inv ->
		EnhanceLocalLlmState(
			isLoadedInRam = loadedInRam,
			delegateStatus = delegateStatus,
			downloadState = dlState,
			inventoryVersion = inv,
		)
	}

	private val extraRuntimeFlow = combine(
		aiTestStateFlow,
		localLlmCombinedFlow,
		activeAiEngineLabelFlow,
		combine(sampleCoverUrlFlow, hasHfTokenFlow) { url, hf -> url to hf },
		nanoStateFlow,
	) { testState, localLlmState, engineLabel, coverAndHf, nano ->
		EnhanceExtraRuntimeState(
			aiTestState = testState,
			localLlmState = localLlmState,
			activeAiEngineLabel = engineLabel,
			sampleCoverUrl = coverAndHf.first,
			hasHuggingFaceToken = coverAndHf.second,
			nanoState = nano,
		)
	}

	private val vaultAndCrosswalkFlow = combine(
		combine(coverVaultManager.stats, isOptimizingCoversFlow) { s, opt -> s to opt },
		combine(
			crosswalkResolver.observeMasterCount(),
			crosswalkResolver.observeLinkedMangaCount(),
			isSyncingCrosswalkFlow,
			crosswalkStatusMessageFlow,
		) { m, linked, syncing, status ->
			EnhanceCrosswalkLiveState(
				masterCount = m,
				linkedMangaCount = linked,
				isSyncing = syncing,
				statusMessage = status,
			)
		},
		combine(dormantCountsFlow, hiatusMonitor.recentReturns) { d, ret -> d to ret },
	) { coverPair, cwState, hiatusPair ->
		EnhanceVaultAndCrosswalkState(
			coverStats = coverPair.first,
			isOptimizingCovers = coverPair.second,
			masterCount = cwState.masterCount,
			linkedMangaCount = cwState.linkedMangaCount,
			isSyncingCrosswalk = cwState.isSyncing,
			crosswalkStatusMessage = cwState.statusMessage,
			dormantCount = hiatusPair.first.first,
			pausedCount = hiatusPair.first.second,
			hiatusReturns = hiatusPair.second,
		)
	}

	val uiState: StateFlow<EnhanceHubUiState> = combine(
		favouritesRepository.observeMangaCount(),
		databaseProvider.get().getMangaDao().observeLibrarySourceUsage(),
		sourcesRepository.observeEnabledSources(),
		statsResultFlow,
		duplicateCache.snapshot,
		neuralCombinedFlow,
		extraRuntimeFlow,
		vaultAndCrosswalkFlow,
		settings.observeChanges().onStart { emit(null) },
	) { values ->
		@Suppress("UNCHECKED_CAST")
		val libraryCount = values[0] as Int
		@Suppress("UNCHECKED_CAST")
		val usages = values[1] as List<org.koitharu.kotatsu.core.db.dao.LibrarySourceUsage>
		@Suppress("UNCHECKED_CAST")
		val enabledSources = values[2] as List<org.koitharu.kotatsu.parsers.model.MangaSource>
		val stats = values[3] as EnhanceStatsResult
		val dupSnap = values[4] as DuplicateScanSnapshot
		val neural = values[5] as EnhanceNeuralState
		val extra = values[6] as EnhanceExtraRuntimeState
		val vaultCw = values[7] as EnhanceVaultAndCrosswalkState

		val enabledNames = enabledSources.mapTo(HashSet(enabledSources.size)) { it.name }
		val broken = usages.filter { it.source !in enabledNames }
		val shaderPreset = ReaderShaderPreset.fromKey(settings.readerShaderMode)
		val shaderCfg = ReaderShaderConfig(
			preset = shaderPreset,
			descreen = settings.isReaderDescreenEnabled,
			inkLevels = settings.isReaderInkLevelsEnabled,
			strength = settings.readerShaderStrength,
		)
		val shaderSummary = shaderCfg.summaryLabel()
		val neuralActive = settings.isNeuralUpscaleEnabled
		val activeUpscalerLabel = when {
			neuralActive && shaderCfg.isActive -> "Neural 2x + $shaderSummary"
			neuralActive -> "Neural 2x"
			else -> shaderSummary
		}
		val currentAiMode = aiRouterProvider.get().sanitizeDeletedLocalModel()
		val effectiveAiLabel = extra.activeAiEngineLabel.ifBlank { currentAiMode.label }
		val hasReadyNeuralModel = upscaleModelManager.resolveActiveReadyModel() != null
		val selectedModelId = settings.neuralUpscaleModelId
		val neuralItems = upscaleModelManager.catalog.map { entry ->
			val file = upscaleModelManager.getModelFile(entry.id)
			val bytes = file?.length() ?: entry.approxSizeBytes
			EnhanceNeuralModelItem(
				id = entry.id,
				title = entry.title,
				subtitle = entry.subtitle,
				isRecommended = entry.isRecommended,
				isDownloadable = entry.downloadUrl != null,
				isDownloaded = file != null,
				isSelected = selectedModelId == entry.id,
				sizeLabel = formatCompactBytes(bytes),
			)
		}
		val selectedLocalModelId = settings.aiLocalModelId
		val localCatalogItems = localModelManager.catalog.map { entry ->
			val downloadedBytes = localModelManager.getDownloadedSizeBytes(entry.id)
			val downloaded = downloadedBytes > 0L
			val mb = (if (downloaded) downloadedBytes else entry.approxSizeBytes) / (1024L * 1024L)
			LocalModelUiItem(
				id = entry.id,
				title = entry.title,
				subtitle = entry.subtitle,
				isDownloadable = entry.downloadUrl != null,
				isDownloaded = downloaded,
				isSelected = selectedLocalModelId == entry.id,
				sizeMb = mb,
				isRecommended = entry.isRecommended,
				hardwareBadge = entry.hardwareBadge,
			)
		}
		val currentLocalAccel = LocalLlmAccelerator.fromKey(settings.localLlmComputeDelegate)
		val localDelegateLabel = extra.localLlmState.delegateStatus.ifBlank {
			localLlmClientProvider.get().computeDelegateStatusLabel(currentLocalAccel)
		}
		val wideMode = when {
			!settings.isReaderWideSplit -> WideSplitMode.OFF
			settings.isReaderWideSplitManual -> WideSplitMode.MANUAL
			else -> WideSplitMode.AUTO
		}
		EnhanceHubUiState(
			libraryCount = libraryCount,
			brokenSourcesCount = broken.size,
			brokenTitlesCount = broken.sumOf { it.mangaCount },
			brokenSourceEntries = broken.map { it.source to it.mangaCount },
			duplicatePairsCount = dupSnap.exactPairCount,
			editionVariantPairsCount = dupSnap.editionVariantCount,
			needsReviewPairsCount = dupSnap.needsReviewCount,
			totalReadingTimeMs = stats.totalReadingTimeMs,
			currentStreakDays = stats.currentStreakDays,
			neuralCacheBytes = neural.cacheBytes,
			coverShelfBytes = vaultCw.coverStats.shelfThumbBytes,
			coverShelfCount = vaultCw.coverStats.shelfThumbCount,
			coverHeroBytes = vaultCw.coverStats.heroCacheBytes,
			isOptimizingCovers = vaultCw.isOptimizingCovers,
			isLocalModelLoadedInRam = extra.localLlmState.isLoadedInRam,
			isAutoUnloadLlmOnReaderLaunch = settings.isAutoUnloadLlmOnReaderLaunch,
			crosswalkMasterCount = vaultCw.masterCount,
			crosswalkLinkedMangaCount = vaultCw.linkedMangaCount,
			isSyncingCrosswalk = vaultCw.isSyncingCrosswalk,
			crosswalkSnapshotUrl = settings.crosswalkSnapshotUrl,
			crosswalkLastSyncMs = settings.crosswalkLastSyncMs,
			crosswalkStatusMessage = vaultCw.crosswalkStatusMessage,
			isHiatusMonitorEnabled = settings.isHiatusMonitorEnabled,
			dormantSeriesCount = vaultCw.dormantCount,
			pausedSeriesCount = vaultCw.pausedCount,
			hiatusReturns = vaultCw.hiatusReturns,
			isDuplicateCheckOnAdd = settings.isDuplicateCheckEnabled,
			isDuplicateProgressMigrated = settings.isDuplicateProgressMigrated,
			duplicateWinnerStrategy = settings.duplicateWinnerStrategy,
			ignoredDuplicatePairsCount = settings.ignoredDuplicatePairs.size,
			isReaderTopInfoStripEnabled = settings.isReaderTopInfoStripEnabled,
			isReaderSeamlessStitchEnabled = settings.isReaderSeamlessStitchEnabled,
			wideSplitMode = wideMode,
			readerShaderPreset = shaderPreset,
			readerShaderStrength = settings.readerShaderStrength,
			isReaderDescreenEnabled = settings.isReaderDescreenEnabled,
			isReaderInkLevelsEnabled = settings.isReaderInkLevelsEnabled,
			isReaderAmoledNightMode = settings.isReaderAmoledNightMode,
			isReaderAmbientGlowEnabled = settings.isReaderAmbientGlowEnabled,
			activeShaderLabel = activeUpscalerLabel,
			isWarmBedtimePresetActive = settings.readerColorFilter?.isBookBackground == true,
			sampleCoverUrl = extra.sampleCoverUrl,
			isNeuralUpscaleSupported = pageUpscaleEngine.isSupported,
			isNeuralUpscaleEnabled = neuralActive,
			activeNeuralDelegateLabel = neural.delegateLabel,
			neuralAccelerator = NeuralAccelerator.fromKey(settings.neuralUpscaleAccelerator),
			hasReadyNeuralModel = hasReadyNeuralModel,
			isNeuralPreloadEnabled = settings.isNeuralPreloadEnabled,
			npuLookaheadPages = settings.npuUpscaleLookaheadPages,
			npuHiResPolicy = NpuHiResPolicy.fromKey(settings.npuHiResPolicyKey),
			npuRamResidency = NpuRamResidency.fromKey(settings.npuRamResidencyKey),
			selectedNeuralModelId = selectedModelId,
			neuralMangaDefaultModelId = NeuralUpscaleModelManager.normalizeModelId(settings.neuralMangaDefaultModelId),
			neuralWebtoonDefaultModelId = NeuralUpscaleModelManager.normalizeModelId(settings.neuralWebtoonDefaultModelId),
			neuralCatalog = neuralItems,
			neuralDownloadState = neural.dlState,
			aiMode = currentAiMode,
			aiModeLabel = currentAiMode.label,
			activeAiEngineLabel = effectiveAiLabel,
			hasGeminiKey = secretStore.hasGeminiApiKey(),
			isGeminiZeroThinkingEnabled = settings.isGeminiZeroThinkingEnabled,
			hasHuggingFaceToken = extra.hasHuggingFaceToken,
			isLocalRuntimeSupported = localLlmClientProvider.get().isRuntimeSupported,
			localLlmAccelerator = currentLocalAccel,
			localLlmRamResidency = LocalLlmRamResidency.fromKey(settings.localLlmRamResidencyKey),
			localDelegateStatus = localDelegateLabel,
			localTotalDiskMb = localModelManager.totalDiskUsageBytes() / (1024L * 1024L),
			localCatalog = localCatalogItems,
			localDownloadState = extra.localLlmState.downloadState,
			aiRecapDepth = RecapDepth.fromKey(settings.aiRecapDepth),
			whereWasIPrefetchMode = WhereWasIPrefetchMode.fromKey(settings.whereWasIPrefetchModeKey),
			isAiShowRecapCard = settings.isAiShowRecapCard,
			isAiIncludeNovelExcerpt = settings.isAiIncludeNovelExcerpt,
			isResonanceEnabled = settings.isResonanceEnabled,
			isCharacterCodexEnabled = settings.isCharacterCodexEnabled,
			isOcrLensEnabled = settings.isOcrLensEnabled,
			aiOcrSourceScript = settings.aiOcrSourceScript,
			aiOcrTargetLanguage = settings.aiOcrTargetLanguage,
			isTestingAi = extra.aiTestState.isTesting,
			aiTestResult = extra.aiTestState.result,
			nanoAvailability = extra.nanoState.availability,
			nanoStatusMessage = extra.nanoState.detailMessage,
			isCheckingNano = extra.nanoState.isChecking,
			isDownloadingNano = extra.nanoState.isDownloading,
			nanoDownloadedMb = extra.nanoState.downloadedMb,
			isStatsEnabled = settings.isStatsEnabled,
			isScanningHealth = stats.isScanning || dupSnap.isScanningTier1,
		)
	}.stateIn(
		scope = viewModelScope,
		started = SharingStarted.WhileSubscribed(5_000L),
		initialValue = EnhanceHubUiState(),
	)

	fun refreshDiagnostics() {
		duplicateCache.ensureScanned(forceRefresh = true)
		viewModelScope.launch(Dispatchers.IO) {
			statsResultFlow.value = statsResultFlow.value.copy(isScanning = true)
			val stats = runCatchingCancellable {
				statsRepository.getStatsSnapshot(StatsPeriod.ALL, emptySet())
			}.getOrNull()
			val sampleCover = runCatchingCancellable {
				val fromHistory = historyRepository.getLastOrNull()
					?.let { it.largeCoverUrl?.takeIf(String::isNotBlank) ?: it.coverUrl?.takeIf(String::isNotBlank) }
				fromHistory ?: favouritesRepository.getLastManga(1)
					.firstOrNull()
					?.let { it.largeCoverUrl?.takeIf(String::isNotBlank) ?: it.coverUrl?.takeIf(String::isNotBlank) }
			}.getOrNull()
			sampleCoverUrlFlow.value = sampleCover
			runCatchingCancellable {
				val hiatusSummary = hiatusMonitor.scanDormantLibrarySeries()
				dormantCountsFlow.value = hiatusSummary.dormantCount to hiatusSummary.pausedCount
			}
			coverVaultManager.refreshStats()
			refreshActiveAiEngineLabel()
			statsResultFlow.value = EnhanceStatsResult(
				isScanning = false,
				totalReadingTimeMs = stats?.totalDuration ?: 0L,
				currentStreakDays = stats?.currentStreak ?: 0,
			)
		}
	}

	private suspend fun refreshActiveAiEngineLabel() {
		val router = aiRouterProvider.get()
		val sanitizedMode = router.sanitizeDeletedLocalModel()
		val label = runCatchingCancellable {
			router.resolveActiveEngineDisplayLabel()
		}.getOrElse { sanitizedMode.label }
		activeAiEngineLabelFlow.value = label
	}

	// Overview Storage & Memory
	fun optimizeAndDedupeCovers() {
		if (isOptimizingCoversFlow.value) return
		viewModelScope.launch(Dispatchers.IO) {
			isOptimizingCoversFlow.value = true
			val result = runCatchingCancellable { coverVaultManager.optimizeAndDedupeLibraryCovers() }.getOrNull()
			isOptimizingCoversFlow.value = false
			if (result != null) {
				toastManager.show("Cover Vault: ${result.createdCount} built, ${result.dedupedRemovedCount} deduped")
			}
		}
	}

	fun setAutoUnloadLlmOnReaderLaunch(enabled: Boolean) {
		settings.isAutoUnloadLlmOnReaderLaunch = enabled
	}

	// Library Care: Crosswalk, Duplicates & Hiatus
	fun setCrosswalkSnapshotUrl(url: String) {
		settings.crosswalkSnapshotUrl = url
	}

	fun resetCrosswalkSnapshotUrl() {
		settings.crosswalkSnapshotUrl = AppSettings.DEFAULT_CROSSWALK_SNAPSHOT_URL
		toastManager.show("Snapshot URL reset to default GitHub Release")
	}

	fun syncCrosswalkSnapshotFromUrl(urlOverride: String? = null) {
		if (isSyncingCrosswalkFlow.value) return
		val targetUrl = (urlOverride ?: settings.crosswalkSnapshotUrl).trim()
			.ifBlank { AppSettings.DEFAULT_CROSSWALK_SNAPSHOT_URL }
		settings.crosswalkSnapshotUrl = targetUrl
		viewModelScope.launch(Dispatchers.IO) {
			isSyncingCrosswalkFlow.value = true
			crosswalkStatusMessageFlow.value = "Downloading & mounting Crosswalk snapshot…"
			val res = runCatchingCancellable {
				crosswalkResolver.downloadAndImportSnapshot(targetUrl)
			}
			isSyncingCrosswalkFlow.value = false
			res.onSuccess { summary ->
				settings.crosswalkLastSyncMs = System.currentTimeMillis()
				duplicateCache.ensureScanned(forceRefresh = true)
				val msg = "Synced ${summary.totalIndexedSeries} canonical series • Linked ${summary.linkedLibraryManga} library manga"
				crosswalkStatusMessageFlow.value = msg
				toastManager.show(msg)
			}.onFailure { err ->
				val msg = err.localizedMessage ?: "Snapshot download failed"
				crosswalkStatusMessageFlow.value = msg
				toastManager.show(msg)
			}
		}
	}

	fun importCrosswalkSnapshotUri(uri: Uri) {
		if (isSyncingCrosswalkFlow.value) return
		viewModelScope.launch(Dispatchers.IO) {
			isSyncingCrosswalkFlow.value = true
			crosswalkStatusMessageFlow.value = "Importing local Crosswalk snapshot…"
			val res = runCatchingCancellable {
				crosswalkResolver.importSnapshotFromUri(uri)
			}
			isSyncingCrosswalkFlow.value = false
			res.onSuccess { summary ->
				settings.crosswalkLastSyncMs = System.currentTimeMillis()
				duplicateCache.ensureScanned(forceRefresh = true)
				val msg = "Imported ${summary.totalIndexedSeries} canonical series • Linked ${summary.linkedLibraryManga} library manga"
				crosswalkStatusMessageFlow.value = msg
				toastManager.show(msg)
			}.onFailure { err ->
				val msg = err.localizedMessage ?: "Snapshot import failed"
				crosswalkStatusMessageFlow.value = msg
				toastManager.show(msg)
			}
		}
	}

	fun resolveCrosswalkLibraryOnDevice() {
		if (isSyncingCrosswalkFlow.value) return
		viewModelScope.launch(Dispatchers.IO) {
			isSyncingCrosswalkFlow.value = true
			crosswalkStatusMessageFlow.value = "Resolving library via trackers & AniList/MangaDex/MU…"
			val res = runCatchingCancellable {
				crosswalkResolver.resolveLibraryNowOnDevice { done, total ->
					crosswalkStatusMessageFlow.value = "Resolving library ($done/$total)…"
				}
			}
			isSyncingCrosswalkFlow.value = false
			res.onSuccess { summary ->
				settings.crosswalkLastSyncMs = System.currentTimeMillis()
				duplicateCache.ensureScanned(forceRefresh = true)
				val msg = "Indexed ${summary.totalIndexedSeries} series • Linked ${summary.linkedLibraryManga} library manga (+${summary.newlyLinkedCount} new)"
				crosswalkStatusMessageFlow.value = msg
				toastManager.show(msg)
			}.onFailure { err ->
				val msg = err.localizedMessage ?: "On-device resolution failed"
				crosswalkStatusMessageFlow.value = msg
				toastManager.show(msg)
			}
		}
	}

	fun syncAndNormalizeCrosswalk() = resolveCrosswalkLibraryOnDevice()

	fun setHiatusMonitorEnabled(enabled: Boolean) {
		settings.isHiatusMonitorEnabled = enabled
	}

	fun scanDormantSeries() {
		viewModelScope.launch(Dispatchers.IO) {
			val summary = runCatchingCancellable { hiatusMonitor.scanDormantLibrarySeries() }.getOrNull() ?: return@launch
			dormantCountsFlow.value = summary.dormantCount to summary.pausedCount
			toastManager.show("Hiatus Monitor: ${summary.dormantCount} dormant 90+ days • ${summary.pausedCount} on hiatus")
		}
	}

	fun setDuplicateCheckOnAdd(enabled: Boolean) {
		settings.isDuplicateCheckEnabled = enabled
	}

	fun setDuplicateProgressMigrated(enabled: Boolean) {
		settings.isDuplicateProgressMigrated = enabled
	}

	fun setDuplicateWinnerStrategy(strategy: DuplicateWinnerStrategy) {
		settings.duplicateWinnerStrategy = strategy
	}

	fun resetIgnoredDuplicatePairs() {
		settings.clearIgnoredDuplicatePairs()
		duplicateCache.ensureScanned(forceRefresh = true)
		toastManager.show("Ignored duplicate pairs reset")
	}

	// Shaders & Page
	fun setReaderTopInfoStripEnabled(enabled: Boolean) {
		settings.isReaderTopInfoStripEnabled = enabled
	}

	fun setReaderSeamlessStitchEnabled(enabled: Boolean) {
		settings.isReaderSeamlessStitchEnabled = enabled
	}

	fun setWideSplitMode(mode: WideSplitMode) {
		when (mode) {
			WideSplitMode.OFF -> {
				settings.isReaderWideSplit = false
				settings.isReaderWideSplitManual = false
			}
			WideSplitMode.AUTO -> {
				settings.isReaderWideSplit = true
				settings.isReaderWideSplitManual = false
			}
			WideSplitMode.MANUAL -> {
				settings.isReaderWideSplit = true
				settings.isReaderWideSplitManual = true
			}
		}
	}

	fun setReaderShaderPreset(preset: ReaderShaderPreset) {
		settings.readerShaderMode = preset.key
	}

	fun setReaderShaderStrength(strength: Float) {
		settings.readerShaderStrength = strength.coerceIn(0.3f, 1.0f)
	}

	fun setReaderDescreenEnabled(enabled: Boolean) {
		settings.isReaderDescreenEnabled = enabled
	}

	fun setReaderInkLevelsEnabled(enabled: Boolean) {
		settings.isReaderInkLevelsEnabled = enabled
	}

	fun setReaderAmoledNightMode(enabled: Boolean) {
		settings.isReaderAmoledNightMode = enabled
	}

	fun setReaderAmbientGlowEnabled(enabled: Boolean) {
		settings.isReaderAmbientGlowEnabled = enabled
	}

	fun applyBedtimeWarmPreset(enabled: Boolean) {
		val current = settings.readerColorFilter ?: ReaderColorFilter.EMPTY
		if (enabled) {
			settings.readerColorFilter = current.copy(
				contrast = current.contrast.coerceAtLeast(0.14f),
				isBookBackground = true,
			)
			if (UpscaleEffect.isSupported) {
				settings.readerShaderMode = ReaderShaderPreset.FSR_1.key
				settings.isReaderInkLevelsEnabled = true
				settings.isReaderDescreenEnabled = false
			}
		} else if (current.isBookBackground) {
			val nextContrast = if (kotlin.math.abs(current.contrast - 0.14f) < 0.02f) 0f else current.contrast
			val updated = current.copy(contrast = nextContrast, isBookBackground = false)
			settings.readerColorFilter = updated.takeUnless { it.isEmpty }
		}
	}

	// Inline 7-Model NPU Upscaler Studio
	fun setNeuralUpscaleEnabled(enabled: Boolean) {
		settings.isNeuralUpscaleEnabled = enabled
	}

	fun setNeuralAccelerator(accelerator: NeuralAccelerator) {
		settings.neuralUpscaleAccelerator = accelerator.key
	}

	fun setNeuralPreloadEnabled(enabled: Boolean) {
		settings.isNeuralPreloadEnabled = enabled
	}

	fun setNpuLookaheadPages(pages: Int) {
		settings.npuUpscaleLookaheadPages = pages
	}

	fun setNpuHiResPolicy(policy: NpuHiResPolicy) {
		settings.npuHiResPolicyKey = policy.key
	}

	fun setNpuRamResidency(residency: NpuRamResidency) {
		settings.npuRamResidencyKey = residency.key
		if (residency == NpuRamResidency.READER_OPEN) {
			viewModelScope.launch(Dispatchers.IO) {
				pageUpscaleEngine.releaseSession()
			}
		}
	}

	fun setLocalLlmRamResidency(residency: LocalLlmRamResidency) {
		settings.localLlmRamResidencyKey = residency.key
	}

	fun setGeminiZeroThinkingEnabled(enabled: Boolean) {
		settings.isGeminiZeroThinkingEnabled = enabled
		aiTestStateFlow.value = EnhanceAiTestState()
	}

	fun setWhereWasIPrefetchMode(mode: WhereWasIPrefetchMode) {
		settings.whereWasIPrefetchModeKey = mode.key
	}

	fun selectNeuralModel(modelId: String) {
		settings.neuralUpscaleModelId = modelId
	}

	fun setNeuralMangaDefaultModelId(modelId: String) {
		settings.neuralMangaDefaultModelId = NeuralUpscaleModelManager.normalizeModelId(modelId)
	}

	fun setNeuralWebtoonDefaultModelId(modelId: String) {
		settings.neuralWebtoonDefaultModelId = NeuralUpscaleModelManager.normalizeModelId(modelId)
	}

	fun importCustomNeuralModel(uri: Uri) {
		viewModelScope.launch(Dispatchers.IO) {
			upscaleModelManager.importModelFromUri(uri)
				.onSuccess {
					if (!settings.isNeuralUpscaleEnabled) {
						settings.isNeuralUpscaleEnabled = true
					}
					pageUpscaleEngine.releaseSession()
					toastManager.show("Imported custom neural upscaler")
				}
				.onFailure { err ->
					toastManager.show(err.localizedMessage ?: "Failed to import custom model")
				}
		}
	}

	fun downloadNeuralModel(modelId: String) {
		if (upscaleModelManager.downloadState.value.activeModelId != null) return
		viewModelScope.launch(Dispatchers.IO) {
			upscaleModelManager.downloadModel(modelId)
				.onSuccess {
					if (!settings.isNeuralUpscaleEnabled) {
						settings.isNeuralUpscaleEnabled = true
					}
					toastManager.show("Neural 2x model ready")
				}
				.onFailure { err ->
					val msg = err.localizedMessage
					if (!msg.isNullOrBlank() && !msg.contains("cancel", ignoreCase = true)) {
						toastManager.show(msg)
					}
				}
		}
	}

	fun cancelNeuralDownload() {
		upscaleModelManager.cancelDownload()
		toastManager.show("Download cancelled")
	}

	fun deleteNeuralModel(modelId: String) {
		viewModelScope.launch(Dispatchers.IO) {
			if (upscaleModelManager.deleteModel(modelId)) {
				pageUpscaleEngine.releaseSession()
				toastManager.show("Deleted neural model")
			}
		}
	}

	fun clearUpscaleCache() {
		viewModelScope.launch(Dispatchers.IO) {
			pageUpscaleEngine.clearCache()
			toastManager.show("Cleared neural upscale cache")
		}
	}

	// Text & Vision AI
	fun setAiMode(mode: AiMode) {
		settings.aiMode = mode.key
		aiTestStateFlow.value = EnhanceAiTestState()
		viewModelScope.launch(Dispatchers.IO) {
			refreshActiveAiEngineLabel()
		}
	}

	fun setCloudOrLanMode() {
		val target = if (secretStore.hasGeminiApiKey()) AiMode.GEMINI_API else AiMode.REMOTE_OPENAI
		setAiMode(target)
	}

	fun setLocalLlmAccelerator(accel: LocalLlmAccelerator) {
		settings.localLlmComputeDelegate = accel.key
		localLlmClientProvider.get().refreshDelegateStatus()
		aiTestStateFlow.value = EnhanceAiTestState()
		viewModelScope.launch(Dispatchers.IO) {
			refreshActiveAiEngineLabel()
		}
	}

	fun selectLocalModel(modelId: String) {
		settings.aiLocalModelId = modelId
		localLlmClientProvider.get().refreshDelegateStatus()
		aiTestStateFlow.value = EnhanceAiTestState()
		viewModelScope.launch(Dispatchers.IO) {
			refreshActiveAiEngineLabel()
		}
	}

	fun downloadLocalModel(modelId: String) {
		if (localModelManager.downloadState.value.activeModelId != null) return
		viewModelScope.launch(Dispatchers.IO) {
			localModelManager.downloadModel(modelId)
				.onSuccess {
					localLlmClientProvider.get().refreshDelegateStatus()
					refreshActiveAiEngineLabel()
					toastManager.show("Local LLM weights ready")
				}
				.onFailure { err ->
					val msg = err.localizedMessage
					if (!msg.isNullOrBlank() && !msg.contains("cancel", ignoreCase = true)) {
						toastManager.show(msg)
					}
				}
		}
	}

	fun cancelLocalDownload() {
		localModelManager.cancelDownload()
		toastManager.show("Local model download cancelled")
	}

	fun importLocalModelUri(uri: Uri) {
		viewModelScope.launch(Dispatchers.IO) {
			toastManager.show("Importing local model (.litertlm / .task / .gguf)…")
			localModelManager.importModelFromUri(uri)
				.onSuccess {
					localLlmClientProvider.get().refreshDelegateStatus()
					refreshActiveAiEngineLabel()
					toastManager.show("Custom local LLM imported and selected")
				}
				.onFailure { err ->
					toastManager.show(err.localizedMessage ?: "Failed to import local LLM")
				}
		}
	}

	fun deleteLocalModel(modelId: String) {
		viewModelScope.launch(Dispatchers.IO) {
			localLlmClientProvider.get().unloadNow()
			if (localModelManager.deleteModel(modelId)) {
				localLlmClientProvider.get().refreshDelegateStatus()
				refreshActiveAiEngineLabel()
				toastManager.show("Deleted local LLM weights")
			}
		}
	}

	fun setAiRecapDepth(depth: RecapDepth) {
		settings.aiRecapDepth = depth.key
	}

	fun setAiShowRecapCard(enabled: Boolean) {
		settings.isAiShowRecapCard = enabled
	}

	fun setAiIncludeNovelExcerpt(enabled: Boolean) {
		settings.isAiIncludeNovelExcerpt = enabled
	}

	fun setResonanceEnabled(enabled: Boolean) {
		settings.isResonanceEnabled = enabled
	}

	fun setCharacterCodexEnabled(enabled: Boolean) {
		settings.isCharacterCodexEnabled = enabled
	}

	fun setOcrLensEnabled(enabled: Boolean) {
		settings.isOcrLensEnabled = enabled
	}

	fun setAiOcrSourceScript(script: String) {
		settings.aiOcrSourceScript = script
	}

	fun setAiOcrTargetLanguage(language: String) {
		settings.aiOcrTargetLanguage = language
	}

	fun setHuggingFaceToken(token: String) {
		secretStore.setHuggingFaceToken(token)
		val saved = secretStore.hasHuggingFaceToken()
		hasHfTokenFlow.value = saved
		toastManager.show(
			if (saved) "HuggingFace token saved (encrypted)" else "HuggingFace token cleared",
		)
	}

	fun clearHuggingFaceToken() {
		secretStore.setHuggingFaceToken("")
		hasHfTokenFlow.value = false
		toastManager.show("HuggingFace token cleared from Keystore")
	}

	fun unloadLocalModelFromRam() {
		viewModelScope.launch(Dispatchers.IO) {
			localLlmClientProvider.get().unloadNow()
			toastManager.show("Unloaded local LLM from RAM")
		}
	}

	fun testAiBackend() {
		if (aiTestStateFlow.value.isTesting) return
		viewModelScope.launch(Dispatchers.IO) {
			aiTestStateFlow.value = EnhanceAiTestState(isTesting = true, result = null)
			val res = runCatchingCancellable {
				aiRouterProvider.get().testActiveBackend()
			}.getOrElse { err ->
				AiConnectionTestResult(
					ok = false,
					engineName = AiMode.fromKey(settings.aiMode).label,
					message = err.localizedMessage ?: "Backend health check failed",
					latencyMs = 0L,
				)
			}
			aiTestStateFlow.value = EnhanceAiTestState(isTesting = false, result = res)
			toastManager.show(
				if (res.ok) "AI Ready: ${res.engineName} (${res.latencyMs}ms)" else res.message,
			)
		}
	}

	fun refreshNanoStatus(forceRefresh: Boolean = true) {
		viewModelScope.launch(Dispatchers.IO) {
			nanoStateFlow.update { it.copy(isChecking = true) }
			val diag = aiRouterProvider.get().checkNanoDiagnostics(forceRefresh = forceRefresh)
			nanoStateFlow.update {
				it.copy(
					availability = diag.availability,
					detailMessage = diag.detailMessage,
					isChecking = false,
				)
			}
			refreshActiveAiEngineLabel()
		}
	}

	fun downloadNanoModel() {
		if (nanoStateFlow.value.isDownloading) return
		viewModelScope.launch(Dispatchers.IO) {
			nanoStateFlow.update {
				it.copy(
					isDownloading = true,
					availability = NanoAvailability.DOWNLOADING,
					downloadedMb = 0L,
				)
			}
			val result = aiRouterProvider.get().downloadNanoModel { bytes ->
				nanoStateFlow.update { it.copy(downloadedMb = bytes / (1024L * 1024L)) }
			}
			val diag = aiRouterProvider.get().checkNanoDiagnostics(forceRefresh = true)
			nanoStateFlow.update {
				it.copy(
					isDownloading = false,
					availability = diag.availability,
					detailMessage = diag.detailMessage,
				)
			}
			refreshActiveAiEngineLabel()
			result.onSuccess {
				toastManager.show("Gemini Nano model ready")
			}.onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Gemini Nano download failed")
			}
		}
	}

	private fun formatCompactBytes(bytes: Long): String {
		if (bytes <= 0L) return "Custom"
		val mb = bytes.toFloat() / (1024f * 1024f)
		return if (mb >= 10f) "${mb.toInt()} MB" else String.format(Locale.US, "%.1f MB", mb)
	}
}
