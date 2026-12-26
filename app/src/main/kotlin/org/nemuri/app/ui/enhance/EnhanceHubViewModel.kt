package org.nemuri.app.ui.enhance

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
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
import org.koitharu.kotatsu.core.db.DatabaseHealthSnapshot
import org.koitharu.kotatsu.core.db.DatabaseMaintenanceManager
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
import org.nemuri.app.core.cache.CacheQuotaTrimmer
import org.nemuri.app.core.cache.CacheUsageReport
import org.nemuri.app.core.cover.CoverVaultManager
import org.nemuri.app.core.cover.CoverVaultStats
import org.nemuri.app.core.crosswalk.CrosswalkResolver
import org.nemuri.app.core.diagnostics.NemuriCrashLogger
import org.nemuri.app.core.os.HapticStrength
import org.nemuri.app.core.tracker.HiatusMonitor
import org.nemuri.app.core.tracker.HiatusReturnEntry
import org.nemuri.app.reader.WideSplitMode
import org.nemuri.app.ui.components.NemuriToastManager
import java.util.Locale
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
	val isScanningDuplicates: Boolean = false,
	val totalReadingTimeMs: Long = 0L,
	val currentStreakDays: Int = 0,
	// Overview: Storage & Memory
	val neuralCacheBytes: Long = 0L,
	val coverShelfBytes: Long = 0L,
	val coverShelfCount: Int = 0,
	val coverHeroBytes: Long = 0L,
	val isOptimizingCovers: Boolean = false,
	val cacheUsage: CacheUsageReport = CacheUsageReport(),
	val isTrimmingCaches: Boolean = false,
	val dbHealth: DatabaseHealthSnapshot = DatabaseHealthSnapshot(),
	val isCompactingDb: Boolean = false,
	val dbStatusMessage: String = "",
	val dbStatusIsWarning: Boolean = false,
	val isDbBackupBeforeCompactEnabled: Boolean = true,
	val isLocalModelLoadedInRam: Boolean = false,
	val isAutoUnloadLlmOnReaderLaunch: Boolean = true,
	// Library Care: Crosswalk & Hiatus
	val crosswalkMasterCount: Int = 0,
	val crosswalkLinkedMangaCount: Int = 0,
	val crosswalkCrossSourceGroups: Int = 0,
	val crosswalkStoredAliasesCount: Int = 0,
	val isSyncingCrosswalk: Boolean = false,
	val isEnrichingCrosswalkAliases: Boolean = false,
	val isSmartSearchAliasesEnabled: Boolean = true,
	val isAutoCaptureAliasesOnAddEnabled: Boolean = true,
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
	val isReaderStatusHudEnabled: Boolean = true,
	val isReaderSeamlessStitchEnabled: Boolean = true,
	val wideSplitMode: WideSplitMode = WideSplitMode.MANUAL,
	val readerShaderPreset: ReaderShaderPreset = ReaderShaderPreset.OFF,
	val readerShaderStrength: Float = 0.75f,
	val isReaderDescreenEnabled: Boolean = false,
	val isReaderInkLevelsEnabled: Boolean = false,
	val isReaderAmoledNightMode: Boolean = false,
	val isReaderAmbientGlowEnabled: Boolean = false,
	val hapticStrength: HapticStrength = HapticStrength.STRONG,
	val activeShaderLabel: String = "Off",
	val isWarmBedtimePresetActive: Boolean = false,
	val sampleCoverUrl: String? = null,
	// NPU Upscaler Studio
	val isNeuralUpscaleSupported: Boolean = false,
	val isNeuralUpscaleEnabled: Boolean = false,
	val activeNeuralDelegateLabel: String = "",
	val neuralAccelerator: NeuralAccelerator = NeuralAccelerator.AUTO,
	val hasReadyNeuralModel: Boolean = false,
	val isNeuralPreloadEnabled: Boolean = true,
	val npuLookaheadPages: Int = 1,
	val npuHiResPolicy: NpuHiResPolicy = NpuHiResPolicy.SKIP_1400PX,
	val npuRamResidency: NpuRamResidency = NpuRamResidency.READER_OPEN,
	val selectedNeuralModelId: String = "",
	val neuralMangaDefaultModelId: String = "real_cugan_2x_conservative",
	val neuralWebtoonDefaultModelId: String = "span_2x_manga",
	val neuralCatalog: List<EnhanceNeuralModelItem> = emptyList(),
	val neuralDownloadState: NeuralModelDownloadState = NeuralModelDownloadState(),
	// Text & Vision AI
	val aiMode: AiMode = AiMode.AUTO,
	val aiModeLabel: String = "Auto",
	val activeAiEngineLabel: String = "Auto",
	val remoteUrl: String = "http://127.0.0.1:11434/v1",
	val remoteModel: String = "qwen3:4b",
	val hasOpenAiKey: Boolean = false,
	val geminiModel: String = "gemini-2.5-flash",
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
	val whereWasIPrefetchMode: WhereWasIPrefetchMode = WhereWasIPrefetchMode.ON_TAP_ONLY,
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
	val lastCrashReport: NemuriCrashLogger.CrashReportSummary? = null,
	val qaReport: org.nemuri.app.core.diagnostics.ReleaseQaReport? = null,
	val isRunningQaCheck: Boolean = false,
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
	val crossSourceGroups: Int = 0,
	val storedAliasesCount: Int = 0,
	val isSyncing: Boolean = false,
	val isEnrichingAliases: Boolean = false,
	val statusMessage: String = "",
)

private data class EnhanceVaultAndCrosswalkState(
	val coverStats: CoverVaultStats = CoverVaultStats(),
	val isOptimizingCovers: Boolean = false,
	val masterCount: Int = 0,
	val linkedMangaCount: Int = 0,
	val crossSourceGroups: Int = 0,
	val storedAliasesCount: Int = 0,
	val isSyncingCrosswalk: Boolean = false,
	val isEnrichingCrosswalkAliases: Boolean = false,
	val crosswalkStatusMessage: String = "",
	val dormantCount: Int = 0,
	val pausedCount: Int = 0,
	val hiatusReturns: List<HiatusReturnEntry> = emptyList(),
	val cacheUsage: CacheUsageReport = CacheUsageReport(),
	val isTrimmingCaches: Boolean = false,
	val lastCrashReport: NemuriCrashLogger.CrashReportSummary? = null,
)

private data class EnhanceNeuralState(
	val delegateLabel: String = "",
	val cacheBytes: Long = 0L,
	val dlState: NeuralModelDownloadState = NeuralModelDownloadState(),
	val inventoryVersion: Int = 0,
)

private data class EnhanceDbHealthState(
	val snapshot: DatabaseHealthSnapshot = DatabaseHealthSnapshot(),
	val isCompacting: Boolean = false,
	val statusMessage: String = "",
	val isWarning: Boolean = false,
)

@HiltViewModel
class EnhanceHubViewModel @Inject constructor(
	@ApplicationContext private val appContext: Context,
	private val favouritesRepository: FavouritesRepository,
	private val historyRepository: HistoryRepository,
	private val databaseProvider: Provider<MangaDatabase>,
	private val databaseMaintenanceManager: DatabaseMaintenanceManager,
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
	private val localEmbeddingClientProvider: Provider<LocalEmbeddingClient>,
	private val recapUseCaseProvider: Provider<WhereWasIRecapUseCase>,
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
	private val isEnrichingAliasesFlow = MutableStateFlow(false)
	private val crosswalkStatusMessageFlow = MutableStateFlow("")
	private val dormantCountsFlow = MutableStateFlow(0 to 0)
	private val hasHfTokenFlow = MutableStateFlow(secretStore.hasHuggingFaceToken())
	private val cloudKeysVersionFlow = MutableStateFlow(0)
	private val nanoStateFlow = MutableStateFlow(EnhanceNanoState())
	private val cacheQuotaStateFlow = MutableStateFlow(CacheUsageReport() to false)
	private val dbHealthStateFlow = MutableStateFlow(EnhanceDbHealthState())
	private val lastCrashReportFlow = MutableStateFlow<NemuriCrashLogger.CrashReportSummary?>(null)
	private val qaStateFlow = MutableStateFlow<Pair<org.nemuri.app.core.diagnostics.ReleaseQaReport?, Boolean>>(null to false)
	@Volatile
	private var hasAutoMatchedCrosswalk = false
	private var activeAiTestJob: Job? = null

	init {
		refreshDiagnosticsInternal(forceDuplicateRescan = false)
		refreshNanoStatus(forceRefresh = false)
		refreshDbHealth()
		viewModelScope.launch(Dispatchers.IO) {
			combine(
				favouritesRepository.observeMangaCount(),
				crosswalkResolver.observeLinkedMangaCount(),
			) { libCount, linkedCount ->
				libCount to linkedCount
			}.collect { (libCount, linkedCount) ->
				if (!hasAutoMatchedCrosswalk && libCount > 0 && linkedCount == 0) {
					hasAutoMatchedCrosswalk = true
					matchAndLinkCrosswalkTitles(silent = true)
				}
			}
		}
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
		combine(sampleCoverUrlFlow, hasHfTokenFlow, cloudKeysVersionFlow) { url, hf, _ -> url to hf },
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
			combine(
				crosswalkResolver.observeMasterCount(),
				crosswalkResolver.observeLinkedMangaCount(),
				crosswalkResolver.observeCrossSourceGroupCount(),
				crosswalkResolver.observeStoredAltTitleCount(),
			) { m, linked, crossGroups, storedAliases ->
				intArrayOf(m, linked, crossGroups, storedAliases)
			},
			isSyncingCrosswalkFlow,
			isEnrichingAliasesFlow,
			crosswalkStatusMessageFlow,
		) { counts, syncing, enriching, status ->
			EnhanceCrosswalkLiveState(
				masterCount = counts[0],
				linkedMangaCount = counts[1],
				crossSourceGroups = counts[2],
				storedAliasesCount = counts[3],
				isSyncing = syncing,
				isEnrichingAliases = enriching,
				statusMessage = status,
			)
		},
		combine(dormantCountsFlow, hiatusMonitor.recentReturns) { d, ret -> d to ret },
		cacheQuotaStateFlow,
		lastCrashReportFlow,
	) { coverPair, cwState, hiatusPair, cachePair, crashReport ->
		EnhanceVaultAndCrosswalkState(
			coverStats = coverPair.first,
			isOptimizingCovers = coverPair.second,
			masterCount = cwState.masterCount,
			linkedMangaCount = cwState.linkedMangaCount,
			crossSourceGroups = cwState.crossSourceGroups,
			storedAliasesCount = cwState.storedAliasesCount,
			isSyncingCrosswalk = cwState.isSyncing,
			isEnrichingCrosswalkAliases = cwState.isEnrichingAliases,
			crosswalkStatusMessage = cwState.statusMessage,
			dormantCount = hiatusPair.first.first,
			pausedCount = hiatusPair.first.second,
			hiatusReturns = hiatusPair.second,
			cacheUsage = cachePair.first,
			isTrimmingCaches = cachePair.second,
			lastCrashReport = crashReport,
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
		combine(
			dbHealthStateFlow,
			databaseMaintenanceManager.runState,
			qaStateFlow,
			settings.observeChanges()
				.filter { it == null || it in ENHANCE_HUB_PREF_KEYS }
				.onStart { emit(null) },
		) { dbHealth, runState, qaState, _ ->
			val effectiveDb = if (runState.isRunning) {
				dbHealth.copy(
					isCompacting = true,
					statusMessage = runState.statusMessage.ifBlank { dbHealth.statusMessage },
					isWarning = false,
				)
			} else {
				dbHealth
			}
			effectiveDb to qaState
		},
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
		@Suppress("UNCHECKED_CAST")
		val dbAndQa = values[8] as Pair<EnhanceDbHealthState, Pair<org.nemuri.app.core.diagnostics.ReleaseQaReport?, Boolean>>
		val dbHealth = dbAndQa.first
		val qaState = dbAndQa.second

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
				isSelected = !entry.isEmbeddingModel && selectedLocalModelId == entry.id,
				sizeMb = mb,
				isRecommended = entry.isRecommended,
				hardwareBadge = entry.hardwareBadge,
				supportsVision = entry.supportsVision,
				isEmbeddingModel = entry.isEmbeddingModel,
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
			isScanningDuplicates = dupSnap.isScanningTier1 || dupSnap.isScanningTier2,
			totalReadingTimeMs = stats.totalReadingTimeMs,
			currentStreakDays = stats.currentStreakDays,
			neuralCacheBytes = neural.cacheBytes,
			coverShelfBytes = vaultCw.coverStats.shelfThumbBytes,
			coverShelfCount = vaultCw.coverStats.shelfThumbCount,
			coverHeroBytes = vaultCw.coverStats.heroCacheBytes,
			isOptimizingCovers = vaultCw.isOptimizingCovers,
			cacheUsage = vaultCw.cacheUsage,
			isTrimmingCaches = vaultCw.isTrimmingCaches,
			dbHealth = dbHealth.snapshot,
			isCompactingDb = dbHealth.isCompacting,
			dbStatusMessage = dbHealth.statusMessage,
			dbStatusIsWarning = dbHealth.isWarning,
			isDbBackupBeforeCompactEnabled = settings.isDbBackupBeforeCompactEnabled,
			isLocalModelLoadedInRam = extra.localLlmState.isLoadedInRam,
			isAutoUnloadLlmOnReaderLaunch = settings.isAutoUnloadLlmOnReaderLaunch,
			crosswalkMasterCount = vaultCw.masterCount,
			crosswalkLinkedMangaCount = vaultCw.linkedMangaCount,
			crosswalkCrossSourceGroups = vaultCw.crossSourceGroups,
			crosswalkStoredAliasesCount = vaultCw.storedAliasesCount,
			isSyncingCrosswalk = vaultCw.isSyncingCrosswalk,
			isEnrichingCrosswalkAliases = vaultCw.isEnrichingCrosswalkAliases,
			isSmartSearchAliasesEnabled = settings.isSmartSearchAliasesEnabled,
			isAutoCaptureAliasesOnAddEnabled = settings.isAutoCaptureAliasesOnAddEnabled,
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
			isReaderStatusHudEnabled = settings.isReaderStatusHudEnabled,
			isReaderSeamlessStitchEnabled = settings.isReaderSeamlessStitchEnabled,
			wideSplitMode = wideMode,
			readerShaderPreset = shaderPreset,
			readerShaderStrength = settings.readerShaderStrength,
			isReaderDescreenEnabled = settings.isReaderDescreenEnabled,
			isReaderInkLevelsEnabled = settings.isReaderInkLevelsEnabled,
			isReaderAmoledNightMode = settings.isReaderAmoledNightMode,
			isReaderAmbientGlowEnabled = settings.isReaderAmbientGlowEnabled,
			hapticStrength = settings.hapticStrength,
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
			remoteUrl = settings.aiRemoteUrl,
			remoteModel = settings.aiRemoteModel,
			hasOpenAiKey = secretStore.hasOpenAiApiKey(),
			geminiModel = settings.aiGeminiModel,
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
			lastCrashReport = vaultCw.lastCrashReport,
			qaReport = qaState.first,
			isRunningQaCheck = qaState.second,
		)
	}.flowOn(Dispatchers.IO).stateIn(
		scope = viewModelScope,
		started = SharingStarted.WhileSubscribed(60_000L),
		initialValue = EnhanceHubUiState(),
	)

	fun refreshDiagnostics() = refreshDiagnosticsInternal(forceDuplicateRescan = true)

	fun runReleaseQaCheck() {
		if (qaStateFlow.value.second) return
		viewModelScope.launch(Dispatchers.IO) {
			qaStateFlow.value = qaStateFlow.value.first to true
			try {
				val current = uiState.value
				val report = org.nemuri.app.core.diagnostics.ReleaseQaSelfCheck.run(
					context = appContext,
					settings = settings,
					maintenanceManager = databaseMaintenanceManager,
					brokenSourcesCount = current.brokenSourcesCount,
					libraryCount = current.libraryCount,
					hasLastCrashReport = current.lastCrashReport != null,
				)
				qaStateFlow.value = report to false
				toastManager.show("QA check: ${report.passCount} pass • ${report.warnCount} warn • ${report.failCount} fail")
			} finally {
				qaStateFlow.update { it.first to false }
			}
		}
	}

	fun onQaReportCopied() {
		toastManager.show("QA report copied to clipboard")
	}

	private fun refreshDiagnosticsInternal(forceDuplicateRescan: Boolean) {
		duplicateCache.ensureScanned(forceRefresh = forceDuplicateRescan)
		viewModelScope.launch(Dispatchers.IO) {
			statsResultFlow.update { it.copy(isScanning = true) }
			try {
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
				cacheQuotaStateFlow.value = CacheQuotaTrimmer.inspectUsage(appContext) to false
				refreshDbHealth()
				lastCrashReportFlow.value = NemuriCrashLogger.readLastCrashReport(appContext)
				statsResultFlow.value = EnhanceStatsResult(
					isScanning = false,
					totalReadingTimeMs = stats?.totalDuration ?: 0L,
					currentStreakDays = stats?.currentStreak ?: 0,
				)
				if (forceDuplicateRescan) {
					refreshActiveAiEngineLabel()
				}
			} finally {
				statsResultFlow.update { it.copy(isScanning = false) }
			}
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

	fun onCrashLogCopied() {
		toastManager.show("Crash diagnostic copied to clipboard")
	}

	fun clearLastCrashReport() {
		viewModelScope.launch(Dispatchers.IO) {
			NemuriCrashLogger.clearLastCrashReport(appContext)
			org.nemuri.app.crash.CrashLogStore.clearLastCrashLog(appContext)
			lastCrashReportFlow.value = null
			toastManager.show("Crash diagnostic cleared")
		}
	}

	// Overview Storage & Memory
	fun optimizeAndDedupeCovers() {
		if (isOptimizingCoversFlow.value) return
		viewModelScope.launch(Dispatchers.IO) {
			isOptimizingCoversFlow.value = true
			try {
				val result = runCatchingCancellable { coverVaultManager.optimizeAndDedupeLibraryCovers() }.getOrNull()
				if (result != null) {
					toastManager.show("Cover Vault: ${result.createdCount} built, ${result.dedupedRemovedCount} deduped")
				}
			} finally {
				isOptimizingCoversFlow.value = false
			}
		}
	}

	fun trimCachesNow() {
		if (cacheQuotaStateFlow.value.second) return
		viewModelScope.launch(Dispatchers.IO) {
			cacheQuotaStateFlow.update { it.first to true }
			try {
				val res = CacheQuotaTrimmer.trimNow(appContext, force = true)
				coverVaultManager.refreshStats()
				cacheQuotaStateFlow.value = res.usageAfter to false
				refreshDbHealth()
				val freedMb = res.freedBytes / (1024f * 1024f)
				val label = if (freedMb >= 1f) {
					"${freedMb.toInt()} MB freed"
				} else if (res.freedBytes > 0L) {
					String.format(Locale.US, "%.1f MB freed", freedMb)
				} else {
					"Caches within quota (30m active files protected)"
				}
				toastManager.show("Cache trim complete • $label")
			} finally {
				cacheQuotaStateFlow.update { it.first to false }
			}
		}
	}

	fun refreshDbHealth() {
		viewModelScope.launch(Dispatchers.IO) {
			val snap = databaseMaintenanceManager.inspectHealth()
			dbHealthStateFlow.update { it.copy(snapshot = snap) }
		}
	}

	fun setDbBackupBeforeCompactEnabled(enabled: Boolean) {
		settings.isDbBackupBeforeCompactEnabled = enabled
	}

	fun checkAndCompactDatabase() {
		if (dbHealthStateFlow.value.isCompacting || databaseMaintenanceManager.runState.value.isRunning) return
		if (
			isSyncingCrosswalkFlow.value ||
			isEnrichingAliasesFlow.value ||
			isOptimizingCoversFlow.value ||
			cacheQuotaStateFlow.value.second ||
			duplicateCache.snapshot.value.isScanningTier1 ||
			duplicateCache.snapshot.value.isScanningTier2
		) {
			toastManager.show("Wait for active library/cache tasks to finish before compacting")
			return
		}
		viewModelScope.launch(Dispatchers.IO) {
			val includeBackup = settings.isDbBackupBeforeCompactEnabled
			val freshBefore = databaseMaintenanceManager.inspectHealth()
			val required = freshBefore.requiredStorageBytes(includeBackup)
			if (!freshBefore.hasEnoughStorage(includeBackup)) {
				val msg = "Compaction unavailable: needs ${formatStorageMb(required)} free (${formatStorageMb(freshBefore.availableStorageBytes)} available)"
				dbHealthStateFlow.value = EnhanceDbHealthState(
					snapshot = freshBefore,
					isCompacting = false,
					statusMessage = msg,
					isWarning = true,
				)
				toastManager.show(msg)
				return@launch
			}

			dbHealthStateFlow.value = EnhanceDbHealthState(
				snapshot = freshBefore,
				isCompacting = true,
				statusMessage = "Starting database check…",
				isWarning = false,
			)
			try {
				val res = runCatchingCancellable {
					databaseMaintenanceManager.runCheckAndCompact(
						createSafetyBackup = includeBackup,
						onlyCompactIfFragmented = false,
						lockAppUi = true,
						onProgress = { msg ->
							dbHealthStateFlow.update { it.copy(statusMessage = msg, isWarning = false) }
						},
					)
				}.getOrElse { err ->
					val msg = err.localizedMessage ?: "Database check failed"
					dbHealthStateFlow.update {
						it.copy(isCompacting = false, statusMessage = msg, isWarning = true)
					}
					toastManager.show(msg)
					return@launch
				}
				val freshSnap = databaseMaintenanceManager.inspectHealth()
				val (summary, isWarning) = when {
					res.skippedInsufficientStorage -> {
						"Compaction skipped — needs at least ${formatStorageMb(res.requiredStorageBytes)} free storage (${formatStorageMb(res.availableStorageBytes)} available)" to true
					}
					res.backupFailed -> {
						(res.errorMessage ?: "Pre-compact safety backup failed — compaction cancelled") to true
					}
					!res.integrityOk -> {
						"Integrity warning: ${res.integrityMessage}" to true
					}
					!res.compacted -> {
						(res.errorMessage ?: "Database compaction did not complete") to true
					}
					else -> {
						buildString {
							append("Integrity OK")
							if (res.ftsRebuilt) append(" • FTS rebuilt")
							if (res.reclaimedBytes > 0L) {
								append(" • ${formatStorageMb(res.reclaimedBytes)} reclaimed")
							} else {
								append(" • Already compact")
							}
							res.backupLabel?.let { append(" • Backup: $it") }
						} to false
					}
				}
				dbHealthStateFlow.value = EnhanceDbHealthState(
					snapshot = freshSnap,
					isCompacting = false,
					statusMessage = summary,
					isWarning = isWarning,
				)
				toastManager.show(summary)
			} finally {
				dbHealthStateFlow.update { it.copy(isCompacting = false) }
			}
		}
	}

	fun setAutoUnloadLlmOnReaderLaunch(enabled: Boolean) {
		settings.isAutoUnloadLlmOnReaderLaunch = enabled
	}

	// Library Care: Crosswalk, Duplicates & Hiatus
	fun matchAndLinkCrosswalkTitles(silent: Boolean = false) {
		if (isSyncingCrosswalkFlow.value) return
		hasAutoMatchedCrosswalk = true
		viewModelScope.launch(Dispatchers.IO) {
			isSyncingCrosswalkFlow.value = true
			crosswalkStatusMessageFlow.value = if (silent) "" else "Matching library titles & local tracker links…"
			try {
				val res = runCatchingCancellable {
					crosswalkResolver.matchLibraryTitlesInMemory()
				}
				res.onSuccess { summary ->
					settings.crosswalkLastSyncMs = System.currentTimeMillis()
					duplicateCache.ensureScanned(forceRefresh = true)
					crosswalkStatusMessageFlow.value = ""
					if (!silent) {
						toastManager.show(
							"Linked ${summary.linkedLibraryManga} of ${summary.totalLibraryCount} library titles (${summary.crossSourceGroups} cross-source groups)",
						)
					}
				}.onFailure { err ->
					val msg = err.localizedMessage ?: "Crosswalk matching failed"
					crosswalkStatusMessageFlow.value = if (silent) "" else msg
					if (!silent) {
						toastManager.show(msg)
					}
				}
			} finally {
				isSyncingCrosswalkFlow.value = false
			}
		}
	}

	fun syncAndNormalizeCrosswalk() = matchAndLinkCrosswalkTitles(silent = false)

	fun setSmartSearchAliasesEnabled(enabled: Boolean) {
		settings.isSmartSearchAliasesEnabled = enabled
	}

	fun setAutoCaptureAliasesOnAddEnabled(enabled: Boolean) {
		settings.isAutoCaptureAliasesOnAddEnabled = enabled
	}

	fun enrichLibraryCrosswalkAliases() {
		if (isSyncingCrosswalkFlow.value || isEnrichingAliasesFlow.value) return
		hasAutoMatchedCrosswalk = true
		viewModelScope.launch(Dispatchers.IO) {
			isEnrichingAliasesFlow.value = true
			crosswalkStatusMessageFlow.value = "Preparing library alias enrichment…"
			try {
				val summary = runCatchingCancellable {
					crosswalkResolver.enrichLibraryAliases { done, total, enriched ->
						crosswalkStatusMessageFlow.value = "Enriching aliases ($done/$total • $enriched updated)…"
					}
				}.getOrElse { err ->
					val msg = err.localizedMessage ?: "Alias enrichment failed"
					crosswalkStatusMessageFlow.value = msg
					toastManager.show(msg)
					return@launch
				}
				settings.crosswalkLastSyncMs = System.currentTimeMillis()
				duplicateCache.ensureScanned(forceRefresh = true)
				crosswalkStatusMessageFlow.value = ""
				toastManager.show(
					if (summary.enrichedMangaCount > 0) {
						"Added ${summary.aliasesAddedCount} aliases across ${summary.enrichedMangaCount} titles"
					} else {
						"All ${summary.totalProcessed} library titles checked — no new aliases found"
					},
				)
			} finally {
				isEnrichingAliasesFlow.value = false
			}
		}
	}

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
	fun setReaderTopBarMode(mode: Int) {
		when (mode) {
			1 -> {
				settings.isReaderTopInfoStripEnabled = true
				settings.isReaderStatusHudEnabled = false
			}
			2 -> {
				settings.isReaderTopInfoStripEnabled = false
				settings.isReaderStatusHudEnabled = true
			}
			else -> {
				settings.isReaderTopInfoStripEnabled = false
				settings.isReaderStatusHudEnabled = false
			}
		}
	}

	fun setReaderTopInfoStripEnabled(enabled: Boolean) {
		settings.isReaderTopInfoStripEnabled = enabled
		if (enabled) settings.isReaderStatusHudEnabled = false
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
		settings.readerShaderStrength = strength.coerceIn(0f, 1f)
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

	fun setHapticStrength(strength: HapticStrength) {
		settings.hapticStrength = strength
	}

	fun applyBedtimeWarmPreset(enabled: Boolean) {
		val current = settings.readerColorFilter ?: ReaderColorFilter.EMPTY
		if (enabled) {
			settings.readerColorFilter = current.copy(
				contrast = current.contrast.coerceAtLeast(0.14f),
				isBookBackground = true,
			)
			settings.readerColorWarmth = 0.55f
		} else if (current.isBookBackground || settings.readerColorWarmth > 0.05f) {
			val nextContrast = if (kotlin.math.abs(current.contrast - 0.14f) < 0.02f) 0f else current.contrast
			val updated = current.copy(contrast = nextContrast, isBookBackground = false)
			settings.readerColorFilter = updated.takeUnless { it.isEmpty }
			settings.readerColorWarmth = 0f
		}
	}

	fun resetVisualDefaults() {
		settings.readerShaderMode = ReaderShaderPreset.OFF.key
		settings.isReaderDescreenEnabled = false
		settings.isReaderInkLevelsEnabled = false
		settings.readerShaderStrength = 0.75f
		settings.readerColorFilter = null
		settings.readerColorWarmth = 0f
		settings.isReaderAmoledNightMode = false
		settings.isReaderAmbientGlowEnabled = false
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

	fun saveRemoteConfig(url: String, model: String, bearerTokenInput: String?) {
		settings.aiRemoteUrl = url.trim().ifEmpty { "http://127.0.0.1:11434/v1" }
		settings.aiRemoteModel = model.trim().ifEmpty { "qwen3:4b" }
		settings.isAiRemoteConfiguredByUser = true
		if (bearerTokenInput != null) {
			secretStore.setOpenAiApiKey(bearerTokenInput)
		}
		cloudKeysVersionFlow.value += 1
		aiTestStateFlow.update { it.copy(result = null) }
		viewModelScope.launch(Dispatchers.IO) { refreshActiveAiEngineLabel() }
		toastManager.show("OpenAI / Ollama endpoint saved")
	}

	fun clearOpenAiApiKey() {
		secretStore.setOpenAiApiKey("")
		cloudKeysVersionFlow.value += 1
		aiTestStateFlow.update { it.copy(result = null) }
		viewModelScope.launch(Dispatchers.IO) { refreshActiveAiEngineLabel() }
		toastManager.show("Bearer token cleared from Keystore")
	}

	fun saveGeminiConfig(model: String, apiKeyInput: String?) {
		settings.aiGeminiModel = model.trim().ifEmpty { "gemini-2.5-flash" }
		if (apiKeyInput != null) {
			secretStore.setGeminiApiKey(apiKeyInput)
		}
		cloudKeysVersionFlow.value += 1
		aiTestStateFlow.update { it.copy(result = null) }
		viewModelScope.launch(Dispatchers.IO) { refreshActiveAiEngineLabel() }
		toastManager.show("Gemini API config saved (encrypted)")
	}

	fun clearGeminiApiKey() {
		secretStore.setGeminiApiKey("")
		cloudKeysVersionFlow.value += 1
		aiTestStateFlow.update { it.copy(result = null) }
		viewModelScope.launch(Dispatchers.IO) { refreshActiveAiEngineLabel() }
		toastManager.show("Gemini API key cleared from Keystore")
	}

	fun setWhereWasIPrefetchMode(mode: WhereWasIPrefetchMode) {
		settings.whereWasIPrefetchModeKey = mode.key
	}

	fun clearAllCachedRecaps() {
		viewModelScope.launch(Dispatchers.IO) {
			recapUseCaseProvider.get().clearAllCaches()
			toastManager.show("Cleared cached AI recaps")
		}
	}

	fun selectNeuralModel(modelId: String) {
		val normalized = NeuralUpscaleModelManager.normalizeModelId(modelId)
		settings.neuralUpscaleModelId = normalized
		settings.neuralMangaDefaultModelId = normalized
		settings.neuralWebtoonDefaultModelId = normalized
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
		if (localModelManager.findEntry(modelId)?.isEmbeddingModel == true) return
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
			toastManager.show("Importing local model (.litertlm / .task)…")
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
			if (modelId == LocalModelManager.EMBEDDING_MODEL_ID) {
				localEmbeddingClientProvider.get().releaseNow()
			} else {
				localLlmClientProvider.get().unloadNow()
			}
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
			localEmbeddingClientProvider.get().releaseNow()
			toastManager.show("Unloaded local LLM from RAM")
		}
	}

	fun testAiBackend() {
		if (aiTestStateFlow.value.isTesting) return
		activeAiTestJob = viewModelScope.launch(Dispatchers.IO) {
			aiTestStateFlow.value = EnhanceAiTestState(isTesting = true, result = null)
			try {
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
				val latestDiag = runCatchingCancellable {
					aiRouterProvider.get().checkNanoDiagnostics(forceRefresh = false)
				}.getOrNull()
				if (latestDiag != null) {
					nanoStateFlow.update {
						it.copy(
							availability = latestDiag.availability,
							detailMessage = latestDiag.detailMessage,
							isChecking = false,
						)
					}
				}
				refreshActiveAiEngineLabel()
				toastManager.show(
					if (res.ok) "AI Ready: ${res.engineName} (${res.latencyMs}ms)" else res.message,
				)
			} finally {
				aiTestStateFlow.update { it.copy(isTesting = false) }
			}
		}
	}

	fun cancelAiBackendTest() {
		activeAiTestJob?.cancel()
		activeAiTestJob = null
		aiTestStateFlow.update { it.copy(isTesting = false) }
		toastManager.show("AI ping cancelled")
	}

	fun refreshNanoStatus(forceRefresh: Boolean = true) {
		viewModelScope.launch(Dispatchers.IO) {
			nanoStateFlow.update { it.copy(isChecking = true) }
			try {
				val diag = aiRouterProvider.get().checkNanoDiagnostics(forceRefresh = forceRefresh)
				nanoStateFlow.update {
					it.copy(
						availability = diag.availability,
						detailMessage = diag.detailMessage,
						isChecking = false,
					)
				}
				refreshActiveAiEngineLabel()
			} finally {
				nanoStateFlow.update { it.copy(isChecking = false) }
			}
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
			try {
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
			} finally {
				nanoStateFlow.update { it.copy(isDownloading = false) }
			}
		}
	}

	private fun formatCompactBytes(bytes: Long): String {
		if (bytes <= 0L) return "Custom"
		val mb = bytes.toFloat() / (1024f * 1024f)
		return if (mb >= 10f) "${mb.toInt()} MB" else String.format(Locale.US, "%.1f MB", mb)
	}

	private companion object {
		val ENHANCE_HUB_PREF_KEYS: Set<String> = setOf(
			AppSettings.KEY_AI_AUTO_UNLOAD_ON_READER,
			AppSettings.KEY_CROSSWALK_LAST_SYNC_MS,
			AppSettings.KEY_SMART_SEARCH_ALIASES_ENABLED,
			AppSettings.KEY_AUTO_CAPTURE_ALIASES_ON_ADD,
			AppSettings.KEY_DB_BACKUP_BEFORE_COMPACT,
			AppSettings.KEY_HIATUS_MONITOR_ENABLED,
			AppSettings.KEY_CHECK_DUPLICATES,
			AppSettings.KEY_MIGRATE_DUPLICATE_PROGRESS,
			AppSettings.KEY_DUPLICATE_WINNER_STRATEGY,
			AppSettings.KEY_IGNORED_DUPLICATE_PAIRS,
			AppSettings.KEY_READER_TOP_INFO_STRIP,
			AppSettings.KEY_READER_STATUS_HUD_ENABLED,
			AppSettings.KEY_READER_SEAMLESS_STITCH,
			AppSettings.KEY_READER_WIDE_SPLIT,
			AppSettings.KEY_READER_WIDE_SPLIT_MANUAL,
			AppSettings.KEY_READER_SHADER_MODE,
			AppSettings.KEY_READER_SHADER_STRENGTH,
			AppSettings.KEY_READER_SHADER_DESCREEN,
			AppSettings.KEY_READER_SHADER_INK_LEVELS,
			AppSettings.KEY_READER_AMOLED_NIGHT,
			AppSettings.KEY_READER_AMBIENT_GLOW,
			AppSettings.KEY_HAPTIC_STRENGTH,
			AppSettings.KEY_READER_UPSCALE,
			AppSettings.KEY_NEURAL_UPSCALE_ENABLED,
			AppSettings.KEY_NEURAL_UPSCALE_ACCELERATOR,
			AppSettings.KEY_NEURAL_UPSCALE_PRELOAD,
			AppSettings.KEY_NPU_LOOKAHEAD_PAGES,
			AppSettings.KEY_NPU_HIRES_POLICY,
			AppSettings.KEY_NPU_RAM_RESIDENCY,
			AppSettings.KEY_NEURAL_UPSCALE_MODEL_ID,
			AppSettings.KEY_NEURAL_MANGA_MODEL_ID,
			AppSettings.KEY_NEURAL_WEBTOON_MODEL_ID,
			AppSettings.KEY_AI_MODE,
			AppSettings.KEY_AI_REMOTE_URL,
			AppSettings.KEY_AI_REMOTE_MODEL,
			AppSettings.KEY_AI_GEMINI_MODEL,
			AppSettings.KEY_AI_LOCAL_MODEL_ID,
			AppSettings.KEY_AI_LOCAL_ACCELERATOR,
			AppSettings.KEY_LOCAL_LLM_RAM_RESIDENCY,
			AppSettings.KEY_AI_RECAP_DEPTH,
			AppSettings.KEY_WHERE_WAS_I_PREFETCH_MODE,
			AppSettings.KEY_AI_SHOW_RECAP_CARD,
			AppSettings.KEY_AI_INCLUDE_NOVEL_EXCERPT,
			AppSettings.KEY_AI_RESONANCE_ENABLED,
			AppSettings.KEY_AI_CHARACTER_CODEX_ENABLED,
			AppSettings.KEY_AI_OCR_LENS_ENABLED,
			AppSettings.KEY_AI_OCR_SOURCE_SCRIPT,
			AppSettings.KEY_AI_OCR_TARGET_LANGUAGE,
			AppSettings.KEY_GEMINI_ZERO_THINKING,
			AppSettings.KEY_STATS_ENABLED,
			AppSettings.KEY_CF_BRIGHTNESS,
			AppSettings.KEY_CF_CONTRAST,
			AppSettings.KEY_CF_INVERTED,
			AppSettings.KEY_CF_GRAYSCALE,
			AppSettings.KEY_CF_BOOK,
			AppSettings.KEY_CF_WARMTH,
		)
	}
}
