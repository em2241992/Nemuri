package org.nemuri.app.reader

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.core.net.toFile
import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.AiMode
import org.koitharu.kotatsu.ai.domain.CharacterCodexAnswer
import org.koitharu.kotatsu.ai.domain.CharacterCodexUseCase
import org.koitharu.kotatsu.ai.domain.CodexContextSlice
import org.koitharu.kotatsu.ai.domain.FullPageOcrResult
import org.koitharu.kotatsu.ai.domain.LocalLlmClient
import org.koitharu.kotatsu.ai.domain.LocalLlmRamResidency
import org.koitharu.kotatsu.ai.domain.NemuriAiRouter
import org.koitharu.kotatsu.ai.domain.NormalizedRectF
import org.koitharu.kotatsu.ai.domain.PageOcrTranslationEngine
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.SpotOcrTranslation
import org.koitharu.kotatsu.ai.domain.WhereWasIRecapUseCase
import org.koitharu.kotatsu.bookmarks.domain.Bookmark
import org.koitharu.kotatsu.bookmarks.domain.BookmarksRepository
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.core.cover.CoverVaultManager
import org.nemuri.app.core.os.HapticStrength
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException
import org.koitharu.kotatsu.core.model.getLocale
import org.koitharu.kotatsu.core.model.getLocalizedTitle
import org.koitharu.kotatsu.core.model.getPreferredBranch
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.model.parcelable.ParcelableManga
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.nav.MangaIntent
import org.koitharu.kotatsu.core.nav.ReaderIntent
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.koitharu.kotatsu.core.prefs.SelectionMenuStyle
import org.koitharu.kotatsu.core.ui.model.MangaOverride
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.isFileUri
import org.koitharu.kotatsu.core.util.ext.isPdfUri
import org.koitharu.kotatsu.core.util.ext.isZipUri
import org.koitharu.kotatsu.details.data.MangaDetails
import org.koitharu.kotatsu.details.domain.DetailsLoadUseCase
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.local.data.isEpub
import org.koitharu.kotatsu.local.ui.LocalStorageCleanupWorker
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.reader.domain.ChaptersLoader
import org.koitharu.kotatsu.reader.domain.DetectReaderModeUseCase
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.NeuralModelDownloadState
import org.koitharu.kotatsu.reader.domain.NeuralUpscaleModelManager
import org.koitharu.kotatsu.reader.domain.PageLoader
import org.koitharu.kotatsu.reader.domain.PageUpscaleEngine
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.koitharu.kotatsu.reader.domain.UpscalePriority
import org.koitharu.kotatsu.reader.ui.ReaderState
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import org.koitharu.kotatsu.stats.domain.StatsCollector
import org.nemuri.app.browser.WebViewChallengeAction
import org.nemuri.app.browser.toWebViewChallengeAction
import org.nemuri.app.core.cache.ChapterPageManifestCache
import org.nemuri.app.core.cache.MangaSeedCache
import org.nemuri.app.navigation.MangaTransferCache
import org.nemuri.app.ui.components.NemuriToastManager
import org.nemuri.app.ui.settings.NeuralModelUiItem
import java.io.File
import java.time.Instant
import java.util.zip.ZipFile
import javax.inject.Inject

@Immutable
sealed interface NovelBlock {
	val id: String

	@Immutable
	data class Heading(override val id: String, val text: String, val level: Int) : NovelBlock

	@Immutable
	data class Paragraph(override val id: String, val text: String) : NovelBlock

	@Immutable
	data class Divider(override val id: String) : NovelBlock

	@Immutable
	data class Image(override val id: String, val url: String) : NovelBlock
}

@Immutable
data class ReaderChapterItem(
	val chapter: MangaChapter,
	val title: String,
	val isCurrent: Boolean,
)

enum class ReaderChapterSortMode(val label: String) {
	SOURCE("Source"),
	NUMBER("Number"),
	NAME("Name"),
}

@Immutable
data class ReaderUiState(
	val manga: Manga? = null,
	val details: MangaDetails? = null,
	val title: String = "",
	val sourceTitle: String = "",
	val chapterTitle: String = "",
	val currentChapterId: Long = 0L,
	val chapters: List<ReaderChapterItem> = emptyList(),
	val isTextMode: Boolean = false,
	val readerMode: ReaderMode = ReaderMode.STANDARD,
	val pages: List<ReaderPage> = emptyList(),
	val currentPageIndex: Int = 0,
	val pageJumpToken: Int = 0,
	val novelBlocks: List<NovelBlock> = emptyList(),
	val novelInitialBlockIndex: Int = 0,
	val novelScrollToken: Int = 0,
	val novelCurrentBlockIndex: Int = 0,
	val hasPrevChapter: Boolean = false,
	val hasNextChapter: Boolean = false,
	val isBookmarked: Boolean = false,
	val mangaBookmarks: List<Bookmark> = emptyList(),
	val isChaptersReversed: Boolean = false,
	val chapterSortMode: ReaderChapterSortMode = ReaderChapterSortMode.SOURCE,
	val pagesGridColumns: Int = 3,
	val colorFilter: ReaderColorFilter = ReaderColorFilter.EMPTY,
	val colorWarmth: Float = 0f,
	val isAutoScrollEnabled: Boolean = false,
	val isAutoScrollPaused: Boolean = false,
	val autoScrollSpeed: Float = AppSettings.DEFAULT_AUTOSCROLL_SPEED,
	val autoScrollPageDelaySec: Int = AppSettings.DEFAULT_AUTOSCROLL_PAGE_DELAY,
	val isIncognito: Boolean = false,
	val keepScreenOn: Boolean = true,
	val volumeButtonsEnabled: Boolean = false,
	val is32BitColors: Boolean = false,
	val shaderConfig: ReaderShaderConfig = ReaderShaderConfig(),
	val isAmoledNightMode: Boolean = false,
	val isAmbientGlowEnabled: Boolean = false,
	val coverGradientColors: Pair<Int, Int>? = null,
	val isNeuralUpscaleSupported: Boolean = false,
	val isNeuralUpscaleEnabled: Boolean = false,
	val neuralAccelerator: NeuralAccelerator = NeuralAccelerator.AUTO,
	val selectedNeuralModelId: String = "",
	val hasReadyNeuralModel: Boolean = false,
	val activeNeuralModelLabel: String = "",
	val activeNeuralDelegate: String = "Idle (Ready)",
	val isNeuralPreloadEnabled: Boolean = true,
	val neuralCatalog: List<NeuralModelUiItem> = emptyList(),
	val neuralDownloadState: NeuralModelDownloadState = NeuralModelDownloadState(),
	val neuralCacheBytes: Long = 0L,
	val neuralRevision: Int = 0,
	val isSeamlessStitchEnabled: Boolean = true,
	val tapZoneMode: ReaderTapZoneMode = ReaderTapZoneMode.DEFAULT,
	val isDoubleTapSmartZoom: Boolean = true,
	val scrubberEdge: ReaderScrubberEdge = ReaderScrubberEdge.RIGHT,
	val selectionMenuStyle: SelectionMenuStyle = SelectionMenuStyle.VISUAL_DIAGRAM,
	val defaultWebtoonZoomOutPercent: Int = 0,
	val isWebtoonGapsEnabled: Boolean = false,
	val isDoubleOnLandscape: Boolean = true,
	val isDoubleOnFoldable: Boolean = true,
	val isManualDoublePageEnabled: Boolean = false,
	val isDoublePageShiftCover: Boolean = false,
	val doublePagesSensitivity: Float = 0.5f,
	val screenBrightnessOverride: Float? = null,
	val wideSplitMode: WideSplitMode = WideSplitMode.MANUAL,
	val manualSplitPageIds: Set<Long> = emptySet(),
	val manualWholePageIds: Set<Long> = emptySet(),
	val isHapticsEnabled: Boolean = true,
	val hapticStrength: HapticStrength = HapticStrength.STRONG,
	val chapterCrossoverTitle: String? = null,
	val chapterCrossoverToken: Int = 0,
	val isRecapCardEnabled: Boolean = true,
	val isCharacterCodexEnabled: Boolean = true,
	val isOcrLensEnabled: Boolean = true,
	val codexContext: CodexContextSlice? = null,
	val codexAnswer: CharacterCodexAnswer? = null,
	val isLoadingCodex: Boolean = false,
	val aiRecap: MangaAiRecapEntity? = null,
	val recapDepth: RecapDepth = RecapDepth.BRIEF,
	val recapEngineBadgeLabel: String = "Auto",
	val isGeneratingRecap: Boolean = false,
	val isStatusHudEnabled: Boolean = true,
	val isStatusHudPinned: Boolean = false,
	val isTopInfoStripEnabled: Boolean = true,
	val isOcrLensActive: Boolean = false,
	val isFullPageTranslateVisible: Boolean = false,
	val isTranslatingSpot: Boolean = false,
	val isTranslatingFullPage: Boolean = false,
	val spotOcrTranslation: SpotOcrTranslation? = null,
	val fullPageOcrResult: FullPageOcrResult? = null,
	val showPageNumbers: Boolean = false,
	val isZoomButtonsEnabled: Boolean = false,
	val chapterStartPageNumber: Int = 1,
	val chapterEndPageNumber: Int = 1,
	val chapterTotalPages: Int = 0,
	val chapterStartGlobalIndex: Int = 0,
	val chapterLogicalCount: Int = 0,
	val epubTheme: String = "system",
	val epubFontSize: Int = 100,
	val epubLineHeight: Int = 160,
	val epubFontFamily: String = "serif",
	val epubHorizontalPadding: Int = 20,
	val isLoading: Boolean = true,
	val isChapterLoading: Boolean = false,
	val errorMessage: String? = null,
	val pendingCloudFlare: CloudFlareProtectedException? = null,
	val pendingInteractive: InteractiveActionRequiredException? = null,
	val pendingChallengeUrl: String? = null,
	val pageRetrySignal: Int = 0,
	val appThemeMode: Int = AppCompatDelegate.MODE_NIGHT_YES,
	val isAppAmoled: Boolean = false,
	val appColorScheme: ColorScheme = ColorScheme.DEFAULT,
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
	private val savedStateHandle: SavedStateHandle,
	@ApplicationContext private val context: Context,
	private val detailsLoadUseCase: DetailsLoadUseCase,
	private val mangaDataRepository: MangaDataRepository,
	private val historyRepository: HistoryRepository,
	private val bookmarksRepository: BookmarksRepository,
	private val chaptersLoader: ChaptersLoader,
	private val pageLoader: PageLoader,
	private val pageUpscaleEngine: PageUpscaleEngine,
	private val upscaleModelManager: NeuralUpscaleModelManager,
	private val detectReaderModeUseCase: DetectReaderModeUseCase,
	private val mangaRepositoryFactory: MangaRepository.Factory,
	private val statsCollector: StatsCollector,
	private val localLlmClient: LocalLlmClient,
	private val aiRouter: NemuriAiRouter,
	private val recapUseCase: WhereWasIRecapUseCase,
	private val characterCodexUseCase: CharacterCodexUseCase,
	private val pageOcrTranslationEngine: PageOcrTranslationEngine,
	private val coverVaultManager: CoverVaultManager,
	private val settings: AppSettings,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val rawIntent = MangaIntent(savedStateHandle)
	private val initialState = savedStateHandle.get<ReaderState>(ReaderIntent.EXTRA_STATE)
	private val requestedBranch = savedStateHandle.get<String>(ReaderIntent.EXTRA_BRANCH)
	private var extraIncognito = savedStateHandle.get<Boolean>(ReaderIntent.EXTRA_INCOGNITO) == true
	private val isPeek = savedStateHandle.get<Boolean>(ReaderIntent.EXTRA_PEEK) == true

	private val _uiState = MutableStateFlow(
		run {
			val initialCf = settings.readerColorFilter ?: ReaderColorFilter.EMPTY
			ReaderUiState(
				keepScreenOn = settings.isReaderKeepScreenOn,
				volumeButtonsEnabled = settings.isReaderVolumeButtonsEnabled,
				is32BitColors = settings.is32BitColorsEnabled,
				appThemeMode = settings.theme,
				isAppAmoled = settings.isAmoledTheme,
				appColorScheme = settings.colorScheme,
				isChaptersReversed = settings.isChaptersReverse,
				pagesGridColumns = settings.readerPagesGridColumns,
				colorFilter = initialCf,
				colorWarmth = if (initialCf.isBookBackground) settings.readerColorWarmth else 0f,
				autoScrollSpeed = settings.readerAutoscrollSpeed,
				autoScrollPageDelaySec = settings.readerAutoscrollPageDelay,
				shaderConfig = ReaderShaderConfig(
					preset = ReaderShaderPreset.fromKey(settings.readerShaderMode),
					descreen = settings.isReaderDescreenEnabled,
					inkLevels = settings.isReaderInkLevelsEnabled,
					strength = settings.readerShaderStrength,
				),
				isAmoledNightMode = settings.isReaderAmoledNightMode,
				isAmbientGlowEnabled = settings.isReaderAmbientGlowEnabled,
				isNeuralUpscaleSupported = pageUpscaleEngine.isSupported,
				isNeuralUpscaleEnabled = settings.isNeuralUpscaleEnabled,
				isNeuralPreloadEnabled = settings.isNeuralPreloadEnabled,
				neuralAccelerator = NeuralAccelerator.fromKey(settings.neuralUpscaleAccelerator),
				selectedNeuralModelId = settings.neuralUpscaleModelId,
				isSeamlessStitchEnabled = settings.isReaderSeamlessStitchEnabled,
				tapZoneMode = ReaderTapZoneMode.fromKey(settings.readerTapZoneMode),
				isDoubleTapSmartZoom = settings.isReaderDoubleTapFill,
				scrubberEdge = settings.readerScrubberEdge,
				selectionMenuStyle = settings.selectionMenuStyle,
				defaultWebtoonZoomOutPercent = settings.defaultWebtoonZoomOutPercent,
				isWebtoonGapsEnabled = settings.isWebtoonGapsEnabled,
				isDoubleOnLandscape = settings.isReaderDoubleOnLandscape,
				isDoubleOnFoldable = settings.isReaderDoubleOnFoldable,
				isDoublePageShiftCover = settings.isReaderDoubleShiftCover,
				doublePagesSensitivity = settings.readerDoublePagesSensitivity,
				wideSplitMode = when {
					!settings.isReaderWideSplit -> WideSplitMode.OFF
					settings.isReaderWideSplitManual -> WideSplitMode.MANUAL
					else -> WideSplitMode.AUTO
				},
				isHapticsEnabled = settings.isHapticFeedbackEnabled,
				hapticStrength = settings.hapticStrength,
				isRecapCardEnabled = settings.isAiShowRecapCard,
				isCharacterCodexEnabled = settings.isCharacterCodexEnabled,
				isOcrLensEnabled = settings.isOcrLensEnabled,
				recapDepth = RecapDepth.fromKey(settings.aiRecapDepth),
				isStatusHudEnabled = settings.isReaderStatusHudEnabled,
				isStatusHudPinned = settings.isReaderStatusHudPinned,
				isTopInfoStripEnabled = settings.isReaderTopInfoStripEnabled,
				showPageNumbers = settings.isPagesNumbersEnabled,
				isZoomButtonsEnabled = settings.isReaderZoomButtonsEnabled,
				epubTheme = settings.epubTheme,
				epubFontSize = settings.epubFontSize,
				epubLineHeight = settings.epubLineHeight,
				epubFontFamily = settings.epubFontFamily,
				epubHorizontalPadding = settings.epubHorizontalPadding,
			)
		},
	)
	val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

	private val _pagerJumpCommand = MutableSharedFlow<Int>(extraBufferCapacity = 8)
	val pagerJumpCommand: SharedFlow<Int> = _pagerJumpCommand.asSharedFlow()

	private var rawUnorderedDetails: MangaDetails? = null
	private var currentBranchName: String? = null
	private var hasSessionNumberSortOverride: Boolean = false
	private var rememberedQuickShaderConfig: ReaderShaderConfig? = null
	private var rememberedQuickNeuralEnabled: Boolean? = null
	private var activeDetails: MangaDetails? = null
	private var activeBranchChapters: List<MangaChapter> = emptyList()
	private var activeChapter: MangaChapter? = null
	private var loadJob: Job? = null
	private var chapterLoadJob: Job? = null
	private var autosaveJob: Job? = null
	private var neuralPreloadJob: Job? = null
	private var nextChapterPreloadJob: Job? = null
	private var lastPreloadGlobalIndex: Int = -1
	private var spotOcrJob: Job? = null
	private var fullPageOcrJob: Job? = null
	private val bookmarkTargetFlow = MutableStateFlow<Triple<Manga, Long, Int>?>(null)
	private val activeMangaFlow = MutableStateFlow<Manga?>(null)
	private var effectiveIncognito: Boolean = extraIncognito || settings.isIncognitoModeEnabled
	private var latestChapterPageIndex: Int = 0
	private var latestChapterEndPageIndex: Int = 0
	private var latestScrollOffset: Int = 0
	@Volatile
	private var isProgressDirty: Boolean = false
	private val rawPagesByChapter = java.util.concurrent.ConcurrentHashMap<Long, List<MangaPage>>()
	private val pageBoundsCache = LruCache<Long, Size>(512)
	private val _boundsRevision = MutableStateFlow(0)
	val boundsRevisionFlow: StateFlow<Int> = _boundsRevision.asStateFlow()
	private val prebufferedChapterIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
	@Volatile
	private var loadedMangaId: Long = -1L
	@Volatile
	private var userSelectedReaderModeInSession = false
	@Volatile
	private var openedViaAutoModeDetection = false
	@Volatile
	private var preSmartSwapReaderMode: ReaderMode? = null
	@Volatile
	private var detectedHorizontalSliceInChapter = false
	@Volatile
	private var pendingWebViewPageRetry = false
	private val autoWebtoonSwitchTriggered = java.util.concurrent.atomic.AtomicBoolean(false)

	init {
		// RAM/GPU Mutex Handoff & session warm guard based on configured RAM residency.
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { localLlmClient.onReaderLaunch() }
			runCatching { pageUpscaleEngine.onReaderOpened() }
		}
		viewModelScope.launch {
			pageUpscaleEngine.activeDelegateLabel.collect { label ->
				_uiState.update { it.copy(activeNeuralDelegate = label) }
			}
		}
		viewModelScope.launch {
			pageUpscaleEngine.cacheBytesFlow.collect { bytes ->
				_uiState.update { it.copy(neuralCacheBytes = bytes) }
			}
		}
		viewModelScope.launch {
			combine(
				upscaleModelManager.downloadState,
				upscaleModelManager.inventoryVersion,
			) { dlState, _ -> dlState }.collect { dlState ->
				refreshNeuralUiState(dlState)
			}
		}
		viewModelScope.launch {
			settings.observeChanges().collect { key ->
				when (key) {
					AppSettings.KEY_READER_SHADER_MODE,
					AppSettings.KEY_READER_SHADER_DESCREEN,
					AppSettings.KEY_READER_SHADER_INK_LEVELS,
					AppSettings.KEY_READER_SHADER_STRENGTH,
					AppSettings.KEY_READER_AMOLED_NIGHT,
					AppSettings.KEY_READER_AMBIENT_GLOW,
					AppSettings.KEY_READER_SEAMLESS_STITCH,
					AppSettings.KEY_READER_WIDE_SPLIT,
					AppSettings.KEY_READER_WIDE_SPLIT_MANUAL,
					AppSettings.KEY_HAPTIC_FEEDBACK,
					AppSettings.KEY_HAPTIC_STRENGTH,
					AppSettings.KEY_AI_SHOW_RECAP_CARD,
					AppSettings.KEY_AI_RECAP_DEPTH,
					AppSettings.KEY_AI_CHARACTER_CODEX_ENABLED,
					AppSettings.KEY_AI_OCR_LENS_ENABLED,
					AppSettings.KEY_READER_SCREEN_ON,
					AppSettings.KEY_READER_VOLUME_BUTTONS,
					AppSettings.KEY_READER_TOP_INFO_STRIP,
					AppSettings.KEY_READER_STATUS_HUD_ENABLED,
					AppSettings.KEY_PAGES_NUMBERS,
					AppSettings.KEY_READER_ZOOM_BUTTONS,
					AppSettings.KEY_THEME,
					AppSettings.KEY_THEME_AMOLED,
					AppSettings.KEY_32BIT_COLOR,
					AppSettings.KEY_COLOR_THEME -> syncGlobalReaderSettingsFromPrefs()

					AppSettings.KEY_NEURAL_UPSCALE_ENABLED,
					AppSettings.KEY_NEURAL_UPSCALE_ACCELERATOR,
					AppSettings.KEY_NEURAL_UPSCALE_PRELOAD,
					AppSettings.KEY_NEURAL_UPSCALE_MODEL_ID,
					AppSettings.KEY_NEURAL_MANGA_MODEL_ID,
					AppSettings.KEY_NEURAL_WEBTOON_MODEL_ID,
					AppSettings.KEY_NPU_LOOKAHEAD_PAGES,
					AppSettings.KEY_NPU_HIRES_POLICY,
					AppSettings.KEY_NPU_RAM_RESIDENCY -> refreshNeuralUiState(bumpRevision = true)
				}
			}
		}
		viewModelScope.launch {
			bookmarkTargetFlow
				.flatMapLatest { target ->
					if (target == null) {
						flowOf(false)
					} else {
						bookmarksRepository.observeBookmark(target.first, target.second, target.third)
							.map { it != null }
							.catch { emit(false) }
					}
				}
				.distinctUntilChanged()
				.collect { saved ->
					_uiState.update { it.copy(isBookmarked = saved) }
				}
		}
		viewModelScope.launch {
			activeMangaFlow
				.flatMapLatest { manga ->
					if (manga == null) {
						flowOf(emptyList())
					} else {
						bookmarksRepository.observeBookmarks(manga).catch { emit(emptyList()) }
					}
				}
				.collect { bookmarks ->
					_uiState.update { it.copy(mangaBookmarks = bookmarks) }
				}
		}
		loadReader()
	}

	fun retry() {
		loadReader()
	}

	fun selectChapter(chapterId: Long) {
		val details = activeDetails ?: return
		val chapter = activeBranchChapters.firstOrNull { it.id == chapterId }
			?: details.allChapters.firstOrNull { it.id == chapterId }
			?: return
		loadChapterContent(details, chapter, targetPage = 0, targetScroll = 0)
	}

	fun goToAdjacentChapter(isNext: Boolean) {
		val current = activeChapter ?: return
		val chapters = activeBranchChapters
		val idx = chapters.indexOfFirst { it.id == current.id }
		if (idx < 0) return
		val nextIdx = if (isNext) idx + 1 else idx - 1
		val target = chapters.getOrNull(nextIdx) ?: return
		loadChapterContent(
			details = activeDetails ?: return,
			chapter = target,
			targetPage = 0,
			targetScroll = 0,
		)
	}

	fun setReaderMode(mode: ReaderMode) {
		val manga = _uiState.value.manga ?: return
		userSelectedReaderModeInSession = true
		preSmartSwapReaderMode = null
		val anchorRawIndex = _uiState.value.pages.getOrNull(_uiState.value.currentPageIndex)?.index ?: latestChapterPageIndex
		_uiState.update { it.copy(readerMode = mode) }
		viewModelScope.launch(Dispatchers.IO) {
			mangaDataRepository.saveReaderMode(manga, mode)
			regroupAllLoadedChapters(isWebtoon = mode == ReaderMode.WEBTOON, anchorChapterId = _uiState.value.currentChapterId, anchorRawIndex = anchorRawIndex)
		}
	}

	fun setSeamlessStitchEnabled(enabled: Boolean) {
		settings.isReaderSeamlessStitchEnabled = enabled
		_uiState.update { it.copy(isSeamlessStitchEnabled = enabled) }
		val manga = _uiState.value.manga ?: return
		if (manga.isEpub || _uiState.value.isTextMode) return
		if (!enabled) {
			val restoreMode = preSmartSwapReaderMode ?: if (
				detectedHorizontalSliceInChapter &&
				openedViaAutoModeDetection &&
				_uiState.value.readerMode == ReaderMode.WEBTOON
			) {
				settings.defaultReaderMode.takeUnless { it == ReaderMode.WEBTOON } ?: ReaderMode.STANDARD
			} else {
				null
			}
			preSmartSwapReaderMode = null
			autoWebtoonSwitchTriggered.set(false)
			if (restoreMode != null && _uiState.value.readerMode != restoreMode) {
				val anchorRawIndex = _uiState.value.pages.getOrNull(_uiState.value.currentPageIndex)?.index ?: latestChapterPageIndex
				_uiState.update { it.copy(readerMode = restoreMode) }
				viewModelScope.launch(Dispatchers.IO) {
					runCatching { mangaDataRepository.saveReaderMode(manga, restoreMode) }
					regroupAllLoadedChapters(
						isWebtoon = restoreMode == ReaderMode.WEBTOON,
						anchorChapterId = _uiState.value.currentChapterId,
						anchorRawIndex = anchorRawIndex,
					)
				}
			}
		} else if (detectedHorizontalSliceInChapter && _uiState.value.readerMode != ReaderMode.WEBTOON) {
			val priorMode = _uiState.value.readerMode
			preSmartSwapReaderMode = priorMode
			userSelectedReaderModeInSession = false
			autoWebtoonSwitchTriggered.set(true)
			val anchorRawIndex = _uiState.value.pages.getOrNull(_uiState.value.currentPageIndex)?.index ?: latestChapterPageIndex
			_uiState.update { it.copy(readerMode = ReaderMode.WEBTOON) }
			viewModelScope.launch(Dispatchers.IO) {
				runCatching { mangaDataRepository.saveReaderMode(manga, ReaderMode.WEBTOON) }
				regroupAllLoadedChapters(
					isWebtoon = true,
					anchorChapterId = _uiState.value.currentChapterId,
					anchorRawIndex = anchorRawIndex,
				)
			}
		}
	}

	fun setTapZoneMode(mode: ReaderTapZoneMode) {
		settings.readerTapZoneMode = mode.key
		_uiState.update { it.copy(tapZoneMode = mode) }
	}

	fun setDoubleTapSmartZoom(enabled: Boolean) {
		settings.isReaderDoubleTapFill = enabled
		_uiState.update { it.copy(isDoubleTapSmartZoom = enabled) }
	}

	fun setScrubberEdge(edge: ReaderScrubberEdge) {
		settings.readerScrubberEdge = edge
		_uiState.update { it.copy(scrubberEdge = edge) }
	}

	fun setSelectionMenuStyle(style: SelectionMenuStyle) {
		settings.selectionMenuStyle = style
		_uiState.update { it.copy(selectionMenuStyle = style) }
	}

	fun setDefaultWebtoonZoomOutPercent(percent: Int) {
		val clamped = percent.coerceIn(0, 50)
		settings.defaultWebtoonZoomOutPercent = clamped
		_uiState.update { it.copy(defaultWebtoonZoomOutPercent = clamped) }
	}

	fun setWebtoonGapsEnabled(enabled: Boolean) {
		settings.isWebtoonGapsEnabled = enabled
		_uiState.update { it.copy(isWebtoonGapsEnabled = enabled) }
	}

	fun setDoubleOnLandscape(enabled: Boolean) {
		settings.isReaderDoubleOnLandscape = enabled
		_uiState.update { it.copy(isDoubleOnLandscape = enabled) }
	}

	fun setDoubleOnFoldable(enabled: Boolean) {
		settings.isReaderDoubleOnFoldable = enabled
		_uiState.update { it.copy(isDoubleOnFoldable = enabled) }
	}

	fun setManualDoublePageEnabled(enabled: Boolean) {
		_uiState.update { it.copy(isManualDoublePageEnabled = enabled) }
	}

	fun setDoublePageShiftCover(enabled: Boolean) {
		settings.isReaderDoubleShiftCover = enabled
		_uiState.update { it.copy(isDoublePageShiftCover = enabled) }
	}

	fun setScreenBrightnessOverride(brightness: Float?) {
		val normalized = brightness?.coerceIn(0.02f, 1.0f)
		_uiState.update { it.copy(screenBrightnessOverride = normalized) }
	}

	fun setDoublePagesSensitivity(sensitivity: Float) {
		val clamped = sensitivity.coerceIn(0f, 1f)
		settings.readerDoublePagesSensitivity = clamped
		_uiState.update { it.copy(doublePagesSensitivity = clamped) }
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
		_uiState.update { it.copy(wideSplitMode = mode) }
	}

	fun toggleWidePageSplit(pageId: Long, currentlySplit: Boolean) {
		_uiState.update { state ->
			val nextSplit = state.manualSplitPageIds.toMutableSet()
			val nextWhole = state.manualWholePageIds.toMutableSet()
			if (currentlySplit) {
				nextSplit.remove(pageId)
				nextWhole.add(pageId)
			} else {
				nextWhole.remove(pageId)
				nextSplit.add(pageId)
			}
			state.copy(
				manualSplitPageIds = nextSplit,
				manualWholePageIds = nextWhole,
			)
		}
	}

	fun setKeepScreenOn(enabled: Boolean) {
		settings.setReaderKeepScreenOn(enabled)
		_uiState.update { it.copy(keepScreenOn = enabled) }
	}

	fun setShowPageNumbers(enabled: Boolean) {
		settings.setPagesNumbersEnabled(enabled)
		_uiState.update { it.copy(showPageNumbers = enabled) }
	}

	fun setZoomButtonsEnabled(enabled: Boolean) {
		settings.isReaderZoomButtonsEnabled = enabled
		_uiState.update { it.copy(isZoomButtonsEnabled = enabled) }
	}

	fun setAmoledNightMode(enabled: Boolean) {
		settings.isReaderAmoledNightMode = enabled
		_uiState.update { it.copy(isAmoledNightMode = enabled) }
	}

	fun setAmbientGlowEnabled(enabled: Boolean) {
		settings.isReaderAmbientGlowEnabled = enabled
		_uiState.update { it.copy(isAmbientGlowEnabled = enabled) }
	}

	private fun syncGlobalReaderSettingsFromPrefs() {
		_uiState.update { state ->
			state.copy(
				keepScreenOn = settings.isReaderKeepScreenOn,
				volumeButtonsEnabled = settings.isReaderVolumeButtonsEnabled,
				shaderConfig = ReaderShaderConfig(
					preset = ReaderShaderPreset.fromKey(settings.readerShaderMode),
					descreen = settings.isReaderDescreenEnabled,
					inkLevels = settings.isReaderInkLevelsEnabled,
					strength = settings.readerShaderStrength,
				),
				isAmoledNightMode = settings.isReaderAmoledNightMode,
				isAmbientGlowEnabled = settings.isReaderAmbientGlowEnabled,
				isSeamlessStitchEnabled = settings.isReaderSeamlessStitchEnabled,
				wideSplitMode = when {
					!settings.isReaderWideSplit -> WideSplitMode.OFF
					settings.isReaderWideSplitManual -> WideSplitMode.MANUAL
					else -> WideSplitMode.AUTO
				},
				isHapticsEnabled = settings.isHapticFeedbackEnabled,
				hapticStrength = settings.hapticStrength,
				isRecapCardEnabled = settings.isAiShowRecapCard,
				isCharacterCodexEnabled = settings.isCharacterCodexEnabled,
				isOcrLensEnabled = settings.isOcrLensEnabled,
				recapDepth = RecapDepth.fromKey(settings.aiRecapDepth),
				isStatusHudEnabled = settings.isReaderStatusHudEnabled,
				isStatusHudPinned = settings.isReaderStatusHudPinned,
				isTopInfoStripEnabled = settings.isReaderTopInfoStripEnabled,
				showPageNumbers = settings.isPagesNumbersEnabled,
				isZoomButtonsEnabled = settings.isReaderZoomButtonsEnabled,
				is32BitColors = settings.is32BitColorsEnabled,
				appThemeMode = settings.theme,
				isAppAmoled = settings.isAmoledTheme,
				appColorScheme = settings.colorScheme,
			)
		}
	}

	fun applyBedtimeWarmPreset(enabled: Boolean) {
		if (enabled) {
			val cur = _uiState.value.colorFilter
			setColorFilter(cur.copy(contrast = cur.contrast.coerceAtLeast(0.14f), isBookBackground = true))
			setColorWarmth(0.55f)
		} else {
			val cur = _uiState.value.colorFilter
			if (cur.isBookBackground || _uiState.value.colorWarmth > WARMTH_SYNC_THRESHOLD) {
				val nextContrast = if (kotlin.math.abs(cur.contrast - 0.14f) < 0.02f) 0f else cur.contrast
				setColorFilter(cur.copy(contrast = nextContrast, isBookBackground = false))
				setColorWarmth(0f)
			}
		}
	}

	fun setVolumeButtonsEnabled(enabled: Boolean) {
		settings.setReaderVolumeButtonsEnabled(enabled)
		_uiState.update { it.copy(volumeButtonsEnabled = enabled) }
	}

	fun setHapticStrength(strength: HapticStrength) {
		settings.hapticStrength = strength
		_uiState.update {
			it.copy(
				hapticStrength = strength,
				isHapticsEnabled = strength != HapticStrength.OFF,
			)
		}
	}

	fun setPagesGridColumns(columns: Int) {
		val clamped = columns.coerceIn(2, 6)
		settings.readerPagesGridColumns = clamped
		_uiState.update { it.copy(pagesGridColumns = clamped) }
	}

	fun toggleChaptersReversed() {
		val next = !_uiState.value.isChaptersReversed
		settings.isChaptersReverse = next
		_uiState.update { it.copy(isChaptersReversed = next) }
	}

	fun setChapterSortMode(mode: ReaderChapterSortMode) {
		val baseDetails = rawUnorderedDetails ?: activeDetails ?: return
		hasSessionNumberSortOverride = (mode == ReaderChapterSortMode.NUMBER)
		when (mode) {
			ReaderChapterSortMode.SOURCE -> settings.setChaptersSortOrder(baseDetails.id, ChaptersSortOrder.SOURCE)
			ReaderChapterSortMode.NAME -> settings.setChaptersSortOrder(baseDetails.id, ChaptersSortOrder.NAME)
			ReaderChapterSortMode.NUMBER -> Unit
		}
		val (sortedDetails, sortedChapters) = resolveSortedBranchChapters(
			rawDetails = baseDetails,
			branch = currentBranchName,
			mode = mode,
		)
		activeDetails = sortedDetails
		activeBranchChapters = sortedChapters
		val curChId = _uiState.value.currentChapterId
		val chIdx = sortedChapters.indexOfFirst { it.id == curChId }
		_uiState.update { state ->
			state.copy(
				details = sortedDetails,
				chapterSortMode = mode,
				chapters = sortedChapters.map { c ->
					ReaderChapterItem(c, chapterDisplayName(c), c.id == curChId)
				},
				hasPrevChapter = chIdx > 0,
				hasNextChapter = chIdx in 0 until sortedChapters.lastIndex,
			)
		}
	}

	private fun resolveSortedBranchChapters(
		rawDetails: MangaDetails,
		branch: String?,
		mode: ReaderChapterSortMode,
	): Pair<MangaDetails, List<MangaChapter>> {
		val engineOrder = when (mode) {
			ReaderChapterSortMode.NAME -> ChaptersSortOrder.NAME
			else -> ChaptersSortOrder.SOURCE
		}
		val detailsOrdered = rawDetails.withChaptersOrder(engineOrder)
		val baseList = (detailsOrdered.chapters[branch] ?: detailsOrdered.allChapters).distinctBy { it.id }
		val finalChapters = if (mode == ReaderChapterSortMode.NUMBER) {
			baseList.sortedWith(
				compareBy<MangaChapter> { ch -> ch.volume.takeIf { v -> v > 0 } ?: 0 }
					.thenBy { ch -> if (ch.number > 0f) ch.number else Float.MAX_VALUE },
			)
		} else {
			baseList
		}
		return detailsOrdered to finalChapters
	}

	fun toggleAutoScroll() {
		_uiState.update {
			val nextEnabled = !it.isAutoScrollEnabled
			it.copy(
				isAutoScrollEnabled = nextEnabled,
				isAutoScrollPaused = false,
			)
		}
	}

	fun setAutoScrollEnabled(enabled: Boolean) {
		_uiState.update {
			it.copy(
				isAutoScrollEnabled = enabled,
				isAutoScrollPaused = false,
			)
		}
	}

	fun setAutoScrollPaused(paused: Boolean) {
		_uiState.update { it.copy(isAutoScrollPaused = paused) }
	}

	fun setAutoScrollSpeed(speed: Float) {
		val clamped = speed.coerceIn(0.05f, 1.0f)
		settings.readerAutoscrollSpeed = clamped
		_uiState.update { it.copy(autoScrollSpeed = clamped) }
	}

	fun setAutoScrollPageDelaySec(seconds: Int) {
		val clamped = seconds.coerceIn(1, 10)
		settings.readerAutoscrollPageDelay = clamped
		_uiState.update { it.copy(autoScrollPageDelaySec = clamped) }
	}

	fun setColorFilter(filter: ReaderColorFilter) {
		val normalized = ReaderColorFilter(
			brightness = filter.brightness.coerceIn(-0.5f, 0.5f),
			contrast = filter.contrast.coerceIn(-0.5f, 0.8f),
			isInverted = filter.isInverted,
			isGrayscale = filter.isGrayscale,
			isBookBackground = filter.isBookBackground,
		)
		val nextWarmth = when {
			!normalized.isBookBackground -> 0f
			_uiState.value.colorWarmth > WARMTH_SYNC_THRESHOLD -> _uiState.value.colorWarmth
			else -> DEFAULT_WARMTH_LEVEL
		}
		val toPersist = normalized.takeUnless { it.isEmpty }
		settings.readerColorFilter = toPersist
		_uiState.update { it.copy(colorFilter = normalized, colorWarmth = nextWarmth) }
		val manga = _uiState.value.manga ?: return
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { mangaDataRepository.saveColorFilter(manga, toPersist) }
		}
	}

	fun setColorWarmth(warmth: Float) {
		val clamped = warmth.coerceIn(0f, 1f)
		val current = _uiState.value.colorFilter
		val isWarm = clamped > WARMTH_SYNC_THRESHOLD
		if (isWarm) {
			settings.readerColorWarmth = clamped
		}
		val updated = current.copy(isBookBackground = isWarm)
		val toPersist = updated.takeUnless { it.isEmpty }
		settings.readerColorFilter = toPersist
		_uiState.update { it.copy(colorFilter = updated, colorWarmth = clamped) }
		val manga = _uiState.value.manga ?: return
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { mangaDataRepository.saveColorFilter(manga, toPersist) }
		}
	}

	fun resetColorFilter() {
		settings.readerColorFilter = null
		_uiState.update { it.copy(colorFilter = ReaderColorFilter.EMPTY, colorWarmth = 0f) }
		val manga = _uiState.value.manga ?: return
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { mangaDataRepository.saveColorFilter(manga, null) }
		}
	}

	fun getCachedPageSize(pageId: Long): Size? = pageBoundsCache[pageId]

	fun onMangaPageSelected(globalIndex: Int) {
		val pages = _uiState.value.pages
		val page = pages.getOrNull(globalIndex) ?: return
		val details = activeDetails ?: return
		val chapterPages = pages.filter { it.chapterId == page.chapterId }
		val chFirstGlobal = pages.indexOfFirst { it.chapterId == page.chapterId }.coerceAtLeast(0)
		val rawTotal = rawPagesByChapter[page.chapterId]?.size ?: chapterPages.size
		latestChapterPageIndex = page.index
		latestChapterEndPageIndex = page.endIndex
		latestScrollOffset = 0

		val switchedChapter = page.chapterId != activeChapter?.id
		if (switchedChapter) {
			detectedHorizontalSliceInChapter = false
			autoWebtoonSwitchTriggered.set(false)
			val ch = activeBranchChapters.firstOrNull { it.id == page.chapterId }
				?: chaptersLoader.peekChapter(page.chapterId)
			if (ch != null) {
				activeChapter = ch
			}
		}

		// Cancel stale network & neural lookahead jobs when jumping/scrubbing outside [P - 2, P + 3].
		val isLargeJump = lastPreloadGlobalIndex >= 0 && kotlin.math.abs(globalIndex - lastPreloadGlobalIndex) > 2
		if (isLargeJump || switchedChapter) {
			pageLoader.retainPagesInWindow(pages = pages, centerIndex = globalIndex, radiusBefore = 2, radiusAfter = 3)
		}
		lastPreloadGlobalIndex = globalIndex

		// Cancel stale neural lookahead jobs behind or far ahead of the current page immediately.
		val lookaheadWindow = settings.npuUpscaleLookaheadPages.coerceAtLeast(1)
		pageUpscaleEngine.cancelStaleLookahead(
			activeIndex = globalIndex,
			keepRange = (globalIndex - 1)..(globalIndex + lookaheadWindow),
		)

		spotOcrJob?.cancel()
		fullPageOcrJob?.cancel()

		val chIdx = activeBranchChapters.indexOfFirst { it.id == page.chapterId }
		val chapterDisplay = activeChapter?.let { chapterDisplayName(it) }
		val cachedFullPage = pageOcrTranslationEngine.getCachedFullPage(page.chapterId, page.index)
		_uiState.update { state ->
			val nextChapters = if (switchedChapter || state.chapters.isEmpty()) {
				activeBranchChapters.map { c ->
					ReaderChapterItem(c, chapterDisplayName(c), c.id == page.chapterId)
				}
			} else {
				state.chapters
			}
			state.copy(
				currentPageIndex = globalIndex,
				currentChapterId = page.chapterId,
				chapterTitle = chapterDisplay ?: state.chapterTitle,
				chapters = nextChapters,
				hasPrevChapter = chIdx > 0,
				hasNextChapter = chIdx in 0 until activeBranchChapters.lastIndex,
				chapterStartPageNumber = (page.index + 1).coerceIn(1, rawTotal.coerceAtLeast(1)),
				chapterEndPageNumber = (page.endIndex + 1).coerceIn(1, rawTotal.coerceAtLeast(1)),
				chapterTotalPages = rawTotal,
				chapterStartGlobalIndex = chFirstGlobal,
				chapterLogicalCount = chapterPages.size,
				chapterCrossoverTitle = if (switchedChapter) chapterDisplay else state.chapterCrossoverTitle,
				chapterCrossoverToken = if (switchedChapter) state.chapterCrossoverToken + 1 else state.chapterCrossoverToken,
				isTranslatingSpot = false,
				isTranslatingFullPage = false,
				isFullPageTranslateVisible = state.isFullPageTranslateVisible && cachedFullPage != null,
				spotOcrTranslation = null,
				fullPageOcrResult = cachedFullPage,
			)
		}
		observeCurrentBookmark()

		pageLoader.preload(pages, page) {
			chaptersLoader.loadNextChapterPages(details, page.chapterId)
		}
		scheduleNeuralPreloadAhead(pages, globalIndex)

		val remainingInChapter = (chFirstGlobal + chapterPages.size - 1) - globalIndex
		if (remainingInChapter <= NemuriTuningDefaults.CHAPTER_PREBUFFER_PAGE_OFFSET &&
			chIdx in 0 until activeBranchChapters.lastIndex
		) {
			val nextChapter = activeBranchChapters[chIdx + 1]
			val existingNextHead = pages.filter { it.chapterId == nextChapter.id }.take(2)
			if (existingNextHead.isNotEmpty()) {
				prebufferChapterHead(nextChapter.id, existingNextHead)
			} else if (!stateHasChapterAfter(pages, globalIndex) && nextChapterPreloadJob?.isActive != true) {
				nextChapterPreloadJob = viewModelScope.launch(Dispatchers.IO) {
					if (chaptersLoader.loadPrevNextChapter(details, page.chapterId, isNext = true)) {
						val rawNext = chaptersLoader.snapshot().distinctBy { it.id }
						val isWebtoonNow = _uiState.value.readerMode == ReaderMode.WEBTOON
						val grouped = buildAllLoadedChaptersGrouped(rawNext, isWebtoonNow)
						var shiftedToIndex: Int? = null
						_uiState.update { cur ->
							val curChId = cur.currentChapterId
							val curChCount = grouped.count { it.chapterId == curChId }
							val curChStart = grouped.indexOfFirst { it.chapterId == curChId }.coerceAtLeast(0)
							val curPage = cur.pages.getOrNull(cur.currentPageIndex)
							val newIndex = curPage?.let { cp ->
								grouped.indexOfFirst { it.id == cp.id && it.index == cp.index }
							}?.takeIf { it >= 0 } ?: cur.currentPageIndex.coerceIn(0, (grouped.size - 1).coerceAtLeast(0))
							if (newIndex != cur.currentPageIndex) {
								shiftedToIndex = newIndex
							}
							cur.copy(
								pages = grouped,
								currentPageIndex = newIndex,
								chapterStartGlobalIndex = curChStart,
								chapterLogicalCount = curChCount,
							)
						}
						shiftedToIndex?.let { _pagerJumpCommand.tryEmit(it) }
						prebufferChapterHead(
							nextChapter.id,
							grouped.filter { it.chapterId == nextChapter.id }.take(2),
						)
					}
				}
			}
		}

		scheduleProgressSave(
			chapterId = page.chapterId,
			page = page.index,
			scroll = 0,
			inChapterFraction = if (rawTotal > 0) (page.endIndex + 1f) / rawTotal else 0f,
		)
		statsCollector.onMangaPageChanged(
			mangaId = details.id,
			chapterId = page.chapterId,
			pageIndex = page.endIndex,
			totalPages = rawTotal.coerceAtLeast(1),
			isIncognito = effectiveIncognito || isPeek,
		)
	}

	fun jumpToMangaPage(globalIndex: Int) {
		val pages = _uiState.value.pages
		val clamped = globalIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
		if (pages.isNotEmpty()) {
			pageLoader.retainPagesInWindow(pages = pages, centerIndex = clamped, radiusBefore = 2, radiusAfter = 3)
		}
		onMangaPageSelected(clamped)
		_pagerJumpCommand.tryEmit(clamped)
	}

	fun onNovelScrollChanged(firstBlockIndex: Int) {
		val chapter = activeChapter ?: return
		val total = _uiState.value.novelBlocks.size.coerceAtLeast(1)
		latestChapterPageIndex = 0
		latestScrollOffset = ReaderState.encodeEpubOffset(firstBlockIndex)
		val fraction = (firstBlockIndex + 1f) / total.toFloat()
		_uiState.update { it.copy(novelCurrentBlockIndex = firstBlockIndex) }
		observeCurrentBookmark()
		scheduleProgressSave(
			chapterId = chapter.id,
			page = 0,
			scroll = latestScrollOffset,
			inChapterFraction = fraction,
		)
		activeDetails?.let { details ->
			statsCollector.onNovelProgressChanged(
				mangaId = details.id,
				chapterId = chapter.id,
				blockIndex = firstBlockIndex,
				totalBlocks = total,
				isIncognito = effectiveIncognito || isPeek,
			)
		}
	}

	fun setShaderPreset(preset: ReaderShaderPreset) {
		settings.readerShaderMode = preset.key
		_uiState.update { it.copy(shaderConfig = it.shaderConfig.copy(preset = preset)) }
	}

	fun setShaderDescreen(enabled: Boolean) {
		settings.isReaderDescreenEnabled = enabled
		_uiState.update { it.copy(shaderConfig = it.shaderConfig.copy(descreen = enabled)) }
	}

	fun setShaderInkLevels(enabled: Boolean) {
		settings.isReaderInkLevelsEnabled = enabled
		_uiState.update { it.copy(shaderConfig = it.shaderConfig.copy(inkLevels = enabled)) }
	}

	fun setShaderStrength(strength: Float) {
		val clamped = strength.coerceIn(0.3f, 1.0f)
		settings.readerShaderStrength = clamped
		_uiState.update { it.copy(shaderConfig = it.shaderConfig.copy(strength = clamped)) }
	}

	fun toggleQuickUpscale() {
		val state = _uiState.value
		val isNeuralActive = state.isNeuralUpscaleEnabled && state.hasReadyNeuralModel
		val isAnyActive = state.shaderConfig.isActive || isNeuralActive
		if (isAnyActive) {
			rememberedQuickShaderConfig = state.shaderConfig
			rememberedQuickNeuralEnabled = isNeuralActive
			settings.readerShaderMode = ReaderShaderPreset.OFF.key
			settings.isReaderDescreenEnabled = false
			settings.isReaderInkLevelsEnabled = false
			val wasNeuralEnabled = state.isNeuralUpscaleEnabled
			if (wasNeuralEnabled) {
				settings.isNeuralUpscaleEnabled = false
			}
			_uiState.update {
				it.copy(
					shaderConfig = it.shaderConfig.copy(
						preset = ReaderShaderPreset.OFF,
						descreen = false,
						inkLevels = false,
					),
					isNeuralUpscaleEnabled = false,
					neuralRevision = if (wasNeuralEnabled) it.neuralRevision + 1 else it.neuralRevision,
				)
			}
			toastManager.show("Upscale disabled")
		} else {
			val prevShader = rememberedQuickShaderConfig
			val prevNeural = rememberedQuickNeuralEnabled
			val restoreNeural = state.isNeuralUpscaleSupported && state.hasReadyNeuralModel &&
				(prevNeural == true || (prevNeural == null && prevShader == null))
			val shaderToApply = when {
				prevShader != null && prevShader.isActive -> prevShader
				!restoreNeural && UpscaleEffect.isSupported -> state.shaderConfig.copy(
					preset = ReaderShaderPreset.ANIME4K,
				)
				else -> null
			}
			if (shaderToApply != null && UpscaleEffect.isSupported) {
				settings.readerShaderMode = shaderToApply.preset.key
				settings.isReaderDescreenEnabled = shaderToApply.descreen
				settings.isReaderInkLevelsEnabled = shaderToApply.inkLevels
			}
			if (restoreNeural) {
				settings.isNeuralUpscaleEnabled = true
			} else if (shaderToApply == null && state.isNeuralUpscaleSupported) {
				setNeuralUpscaleEnabled(true)
				return
			}
			_uiState.update {
				it.copy(
					shaderConfig = shaderToApply ?: it.shaderConfig,
					isNeuralUpscaleEnabled = if (restoreNeural) true else it.isNeuralUpscaleEnabled,
					neuralRevision = if (restoreNeural) it.neuralRevision + 1 else it.neuralRevision,
				)
			}
			val activeSummary = when {
				restoreNeural && shaderToApply != null -> "Neural 2x + ${shaderToApply.summaryLabel()}"
				restoreNeural -> "Neural 2x (${state.activeNeuralModelLabel})"
				shaderToApply != null -> shaderToApply.summaryLabel()
				else -> "Upscale"
			}
			toastManager.show("Upscale enabled • $activeSummary")
		}
	}

	fun setNeuralUpscaleEnabled(enabled: Boolean) {
		settings.isNeuralUpscaleEnabled = enabled
		if (!enabled) {
			neuralPreloadJob?.cancel()
			neuralPreloadJob = null
			pageUpscaleEngine.cancelAllInFlightUpscales()
		} else {
			if (upscaleModelManager.resolveActiveReadyModel(isWebtoon = _uiState.value.readerMode == ReaderMode.WEBTOON) == null) {
				toastManager.show("Download a Neural 2x model below to activate super-resolution")
			} else {
				pageUpscaleEngine.warmSessionAsync(isWebtoon = _uiState.value.readerMode == ReaderMode.WEBTOON)
			}
		}
		_uiState.update {
			it.copy(
				isNeuralUpscaleEnabled = enabled,
				neuralRevision = it.neuralRevision + 1,
			)
		}
		if (enabled) {
			scheduleNeuralPreloadAhead(_uiState.value.pages, _uiState.value.currentPageIndex)
		}
	}

	fun setNeuralAccelerator(accelerator: NeuralAccelerator) {
		settings.neuralUpscaleAccelerator = accelerator.key
		refreshNeuralUiState(bumpRevision = false)
	}

	fun setNeuralPreloadEnabled(enabled: Boolean) {
		settings.isNeuralPreloadEnabled = enabled
		_uiState.update { it.copy(isNeuralPreloadEnabled = enabled) }
	}

	fun selectNeuralModel(modelId: String) {
		val normalized = NeuralUpscaleModelManager.normalizeModelId(modelId)
		settings.neuralUpscaleModelId = normalized
		if (_uiState.value.readerMode == ReaderMode.WEBTOON) {
			settings.neuralWebtoonDefaultModelId = normalized
		} else {
			settings.neuralMangaDefaultModelId = normalized
		}
		refreshNeuralUiState(bumpRevision = settings.isNeuralUpscaleEnabled)
	}

	fun downloadNeuralModel(modelId: String) {
		if (upscaleModelManager.downloadState.value.activeModelId != null) return
		viewModelScope.launch(Dispatchers.IO) {
			val res = upscaleModelManager.downloadModel(modelId)
			res.onSuccess {
				if (!settings.isNeuralUpscaleEnabled) {
					settings.isNeuralUpscaleEnabled = true
				}
				refreshNeuralUiState(bumpRevision = true)
				toastManager.show("Neural 2x model ready")
			}.onFailure { err ->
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
				refreshNeuralUiState(bumpRevision = true)
				toastManager.show("Deleted neural model")
			}
		}
	}

	fun clearNeuralCache() {
		viewModelScope.launch(Dispatchers.IO) {
			pageUpscaleEngine.clearCache()
			refreshNeuralUiState(bumpRevision = settings.isNeuralUpscaleEnabled)
			toastManager.show("Cleared neural upscale cache")
		}
	}

	private fun refreshNeuralUiState(
		dlState: NeuralModelDownloadState = upscaleModelManager.downloadState.value,
		bumpRevision: Boolean = false,
	) {
		viewModelScope.launch(Dispatchers.IO) {
			val selectedId = settings.neuralUpscaleModelId
			val isWebtoon = _uiState.value.readerMode == ReaderMode.WEBTOON
			val ready = upscaleModelManager.resolveActiveReadyModel(isWebtoon = isWebtoon)?.first
			val activeRowId = ready?.id ?: selectedId
			val items = upscaleModelManager.catalog.map { entry ->
				val file = upscaleModelManager.getModelFile(entry.id)
				val bytes = file?.length() ?: entry.approxSizeBytes
				NeuralModelUiItem(
					id = entry.id,
					title = entry.title,
					subtitle = entry.subtitle,
					isDownloadable = entry.downloadUrl != null,
					isDownloaded = file != null,
					isSelected = activeRowId == entry.id,
					sizeLabel = formatCompactBytes(bytes),
				)
			}
			val cacheBytes = pageUpscaleEngine.computeCacheSizeBytes()
			_uiState.update { state ->
				state.copy(
					isNeuralUpscaleEnabled = settings.isNeuralUpscaleEnabled,
					isNeuralPreloadEnabled = settings.isNeuralPreloadEnabled,
					neuralAccelerator = NeuralAccelerator.fromKey(settings.neuralUpscaleAccelerator),
					selectedNeuralModelId = selectedId,
					hasReadyNeuralModel = ready != null,
					activeNeuralModelLabel = ready?.title ?: "None downloaded",
					neuralCatalog = items,
					neuralDownloadState = dlState,
					neuralCacheBytes = cacheBytes,
					neuralRevision = if (bumpRevision) state.neuralRevision + 1 else state.neuralRevision,
				)
			}
		}
	}

	private fun prebufferChapterHead(nextChapterId: Long, headPages: List<ReaderPage>) {
		if (!settings.isNeuralPreloadEnabled || headPages.isEmpty() || !prebufferedChapterIds.add(nextChapterId)) return
		val isWebtoon = _uiState.value.readerMode == ReaderMode.WEBTOON
		viewModelScope.launch(Dispatchers.IO) {
			for (headPage in headPages) {
				runCatchingCancellable {
					val (resolvedUri, resolvedBounds) = resolveLogicalPageUri(headPage, force = false)
					if (pageUpscaleEngine.isSupported &&
						_uiState.value.isNeuralUpscaleEnabled &&
						settings.npuUpscaleLookaheadPages > 0 &&
						upscaleModelManager.resolveActiveReadyModel() != null
					) {
						pageUpscaleEngine.upscalePageIfEnabled(
							sourceUri = resolvedUri,
							cropBounds = resolvedBounds,
							isWebtoon = isWebtoon,
							pageIndex = -1,
							priority = UpscalePriority.LOOKAHEAD,
						)
					}
				}
			}
		}
	}

	private fun scheduleNeuralPreloadAhead(pages: List<ReaderPage>, globalIndex: Int) {
		neuralPreloadJob?.cancel()
		val state = _uiState.value
		val isWebtoon = state.readerMode == ReaderMode.WEBTOON
		val rawLookahead = settings.npuUpscaleLookaheadPages
		val lookaheadCount = if (isWebtoon) rawLookahead.coerceAtMost(1) else rawLookahead
		if (!pageUpscaleEngine.isSupported ||
			!state.isNeuralUpscaleEnabled ||
			!settings.isNeuralPreloadEnabled ||
			lookaheadCount <= 0 ||
			upscaleModelManager.resolveActiveReadyModel(isWebtoon = isWebtoon) == null
		) {
			return
		}
		val nextPages = (1..lookaheadCount).mapNotNull { offset ->
			pages.getOrNull(globalIndex + offset)
		}
		if (nextPages.isEmpty()) return
		neuralPreloadJob = viewModelScope.launch(Dispatchers.IO) {
			for (offset in 1..lookaheadCount) {
				val targetIdx = globalIndex + offset
				val nextPage = pages.getOrNull(targetIdx) ?: continue
				val overlapPage = if (offset < lookaheadCount) pages.getOrNull(globalIndex + offset + 1) else null
				if (overlapPage != null) {
					launch {
						runCatchingCancellable {
							val (overlapUri, _) = resolveLogicalPageUri(overlapPage, force = false)
							pageUpscaleEngine.preDecodePageAsync(overlapUri, isWebtoon = isWebtoon)
						}
					}
				}
				runCatchingCancellable {
					val (resolvedUri, resolvedBounds) = resolveLogicalPageUri(nextPage, force = false)
					pageUpscaleEngine.upscalePageIfEnabled(
						sourceUri = resolvedUri,
						cropBounds = resolvedBounds,
						isWebtoon = isWebtoon,
						pageIndex = targetIdx,
						priority = UpscalePriority.LOOKAHEAD,
					)
				}
			}
		}
	}

	private fun formatCompactBytes(bytes: Long): String {
		if (bytes <= 0L) return "Custom"
		val mb = bytes.toFloat() / (1024f * 1024f)
		return if (mb >= 10f) "${mb.toInt()} MB" else String.format("%.1f MB", mb)
	}

	fun onPauseReading() {
		autosaveJob?.cancel()
		val mangaId = activeDetails?.id
		CoroutineScope(SupervisorJob() + Dispatchers.IO + NonCancellable).launch {
			persistProgressNow()
			if (mangaId != null) {
				statsCollector.flushSessionNow(mangaId)
			}
		}
	}

	fun releaseUpscalerOnClose() {
		neuralPreloadJob?.cancel()
		if (effectiveIncognito) {
			ChapterPageManifestCache.clear()
			MangaSeedCache.clear()
		}
		CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
			pageUpscaleEngine.onReaderClosed()
		}
	}

	fun disableGlobalIncognito() {
		settings.isIncognitoModeEnabled = false
		extraIncognito = false
		effectiveIncognito = false
		ChapterPageManifestCache.clear()
		MangaSeedCache.clear()
		_uiState.update { it.copy(isIncognito = false) }
		toastManager.show("Incognito mode disabled")
	}

	override fun onCleared() {
		autosaveJob?.cancel()
		neuralPreloadJob?.cancel()
		spotOcrJob?.cancel()
		fullPageOcrJob?.cancel()
		if (effectiveIncognito) {
			ChapterPageManifestCache.clear()
			MangaSeedCache.clear()
		}
		activeDetails?.id?.let { statsCollector.onPauseOrClose(it) }
		val shouldFlushProgress = isProgressDirty
		val shouldRunAutoCleanup = settings.isAutoLocalChaptersCleanupEnabled
		val shouldUnloadLlm = LocalLlmRamResidency.fromKey(settings.localLlmRamResidencyKey) == LocalLlmRamResidency.UNLOAD_IN_READER
		CoroutineScope(SupervisorJob() + Dispatchers.IO + NonCancellable).launch {
			if (shouldFlushProgress) {
				persistProgressNow()
			}
			pageUpscaleEngine.onReaderClosed()
			runCatching { pageOcrTranslationEngine.release() }
			if (shouldUnloadLlm) {
				runCatching { localLlmClient.unloadNow() }
			}
			if (shouldRunAutoCleanup) {
				runCatching { LocalStorageCleanupWorker.enqueue(context) }
			}
		}
		super.onCleared()
	}

	fun jumpToNovelBlock(blockIndex: Int) {
		val clamped = blockIndex.coerceIn(0, (_uiState.value.novelBlocks.size - 1).coerceAtLeast(0))
		_uiState.update {
			it.copy(
				novelInitialBlockIndex = clamped,
				novelCurrentBlockIndex = clamped,
				novelScrollToken = it.novelScrollToken + 1,
			)
		}
		onNovelScrollChanged(clamped)
	}

	fun setEpubTheme(theme: String) {
		settings.epubTheme = theme
		_uiState.update { it.copy(epubTheme = theme) }
	}

	fun setEpubFontSize(size: Int) {
		val clamped = size.coerceIn(70, 200)
		settings.epubFontSize = clamped
		_uiState.update { it.copy(epubFontSize = clamped) }
	}

	fun setEpubLineHeight(height: Int) {
		val clamped = height.coerceIn(110, 230)
		settings.epubLineHeight = clamped
		_uiState.update { it.copy(epubLineHeight = clamped) }
	}

	fun setEpubFontFamily(family: String) {
		settings.epubFontFamily = family
		_uiState.update { it.copy(epubFontFamily = family) }
	}

	fun setEpubHorizontalPadding(paddingDp: Int) {
		val clamped = paddingDp.coerceIn(8, 56)
		settings.epubHorizontalPadding = clamped
		_uiState.update { it.copy(epubHorizontalPadding = clamped) }
	}

	fun toggleBookmark() {
		val state = _uiState.value
		val manga = state.manga ?: return
		val chapterId = state.currentChapterId
		if (chapterId == 0L) return

		val pageNum = if (state.isTextMode) state.novelCurrentBlockIndex else latestChapterPageIndex
		val pageObj = state.pages.getOrNull(state.currentPageIndex)
		val chapterIdx = activeBranchChapters.indexOfFirst { it.id == chapterId }.coerceAtLeast(0)
		val percent = if (activeBranchChapters.isNotEmpty()) {
			((chapterIdx + 0.5f) / activeBranchChapters.size).coerceIn(0f, 1f)
		} else {
			0f
		}

		viewModelScope.launch(Dispatchers.IO) {
			if (state.isBookmarked) {
				bookmarksRepository.removeBookmark(manga.id, chapterId, pageNum)
				toastManager.show("Bookmark removed")
			} else {
				val bookmark = Bookmark(
					manga = manga,
					pageId = pageObj?.id ?: (chapterId xor pageNum.toLong()),
					chapterId = chapterId,
					page = pageNum,
					scroll = latestScrollOffset,
					imageUrl = pageObj?.preview ?: pageObj?.url ?: manga.coverUrl.orEmpty(),
					createdAt = Instant.now(),
					percent = percent,
				)
				bookmarksRepository.addBookmark(bookmark)
				toastManager.show("Bookmark saved")
			}
		}
	}

	fun isPageBookmarked(page: ReaderPage): Boolean {
		return _uiState.value.mangaBookmarks.any { bm ->
			bm.chapterId == page.chapterId && bm.page in page.index..page.endIndex
		}
	}

	fun toggleBookmarkForPage(page: ReaderPage) {
		val state = _uiState.value
		val manga = state.manga ?: return
		val chapterIdx = activeBranchChapters.indexOfFirst { it.id == page.chapterId }.coerceAtLeast(0)
		val percent = if (activeBranchChapters.isNotEmpty()) {
			((chapterIdx + 0.5f) / activeBranchChapters.size).coerceIn(0f, 1f)
		} else {
			0f
		}
		viewModelScope.launch(Dispatchers.IO) {
			val existing = _uiState.value.mangaBookmarks.filter { bm ->
				bm.chapterId == page.chapterId && bm.page in page.index..page.endIndex
			}
			if (existing.isNotEmpty()) {
				existing.forEach { bm -> runCatching { bookmarksRepository.removeBookmark(bm) } }
				toastManager.show("Bookmark removed")
			} else {
				val bookmark = Bookmark(
					manga = manga,
					pageId = page.id,
					chapterId = page.chapterId,
					page = page.index,
					scroll = 0,
					imageUrl = page.preview ?: page.url.ifBlank { manga.coverUrl.orEmpty() },
					createdAt = Instant.now(),
					percent = percent,
				)
				bookmarksRepository.addBookmark(bookmark)
				toastManager.show("Bookmarked page ${page.index + 1}")
			}
		}
	}

	fun removeBookmarkItem(bookmark: Bookmark) {
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { bookmarksRepository.removeBookmark(bookmark) }
				.onSuccess { toastManager.show("Bookmark removed") }
		}
	}

	fun jumpToBookmark(bookmark: Bookmark) {
		val state = _uiState.value
		if (bookmark.chapterId == state.currentChapterId) {
			if (state.isTextMode) {
				val blockIdx = ReaderState.decodeEpubOffset(bookmark.scroll) ?: bookmark.page
				jumpToNovelBlock(blockIdx)
			} else {
				val globalIdx = state.pages.indexOfFirst {
					it.chapterId == bookmark.chapterId && it.containsRawIndex(bookmark.page)
				}.let { found ->
					if (found >= 0) found else (state.chapterStartGlobalIndex + bookmark.page)
				}
				jumpToMangaPage(globalIdx)
			}
		} else {
			val details = activeDetails ?: return
			val targetChapter = activeBranchChapters.firstOrNull { it.id == bookmark.chapterId }
				?: details.allChapters.firstOrNull { it.id == bookmark.chapterId }
				?: return
			loadChapterContent(
				details = details,
				chapter = targetChapter,
				targetPage = bookmark.page,
				targetScroll = bookmark.scroll,
			)
		}
	}

	fun savePageToGallery(targetPage: ReaderPage? = null) {
		val state = _uiState.value
		val page = targetPage ?: state.pages.getOrNull(state.currentPageIndex) ?: return
		val safeTitle = state.title
			.replace(SAVE_TITLE_STRIP_REGEX, "")
			.trim()
			.replace(WHITESPACE_COLLAPSE_REGEX, "_")
			.take(36)
			.ifBlank { "Nemuri" }
		val pageNum = page.index + 1
		val chapterSlug = activeChapter?.number?.takeIf { it >= 0f }?.let { n ->
			if (n % 1f == 0f) n.toInt().toString() else n.toString().replace('.', '_')
		} ?: page.chapterId.toString()
		viewModelScope.launch(Dispatchers.IO) {
			runCatchingCancellable {
				val (bytes, ext, mimeType) = readExportablePageBytes(page)
				val fileName = "Nemuri_${safeTitle}_Ch${chapterSlug}_P${pageNum}.${ext}"
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
					val values = ContentValues().apply {
						put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
						put(MediaStore.Images.Media.MIME_TYPE, mimeType)
						put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Nemuri")
						put(MediaStore.Images.Media.IS_PENDING, 1)
					}
					val resolver = context.contentResolver
					val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
						?: error("Unable to create image in Pictures/Nemuri")
					try {
						resolver.openOutputStream(destUri)?.use { out -> out.write(bytes) }
							?: error("Unable to write image stream")
						values.clear()
						values.put(MediaStore.Images.Media.IS_PENDING, 0)
						resolver.update(destUri, values, null, null)
					} catch (t: Throwable) {
						runCatching { resolver.delete(destUri, null, null) }
						throw t
					}
				} else {
					@Suppress("DEPRECATION")
					val picturesDir = File(
						Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
						"Nemuri",
					).apply { mkdirs() }
					val outFile = File(picturesDir, fileName)
					outFile.writeBytes(bytes)
					MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
				}
			}.onSuccess {
				toastManager.show("Saved page $pageNum to Pictures/Nemuri")
			}.onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Failed to save page")
			}
		}
	}

	fun sharePage(targetPage: ReaderPage? = null, onChooserReady: (Intent) -> Unit) {
		val state = _uiState.value
		val page = targetPage ?: state.pages.getOrNull(state.currentPageIndex) ?: return
		val pageNum = page.index + 1
		viewModelScope.launch(Dispatchers.IO) {
			runCatchingCancellable {
				val (bytes, ext, mimeType) = readExportablePageBytes(page)
				val shareDir = File(context.cacheDir, "shared_pages").apply {
					mkdirs()
					listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000L }
						?.forEach { runCatching { it.delete() } }
				}
				val shareFile = File(shareDir, "Nemuri_Page_${pageNum}.${ext}")
				shareFile.writeBytes(bytes)
				val contentUri = FileProvider.getUriForFile(
					context,
					"${context.packageName}.files",
					shareFile,
				)
				val sendIntent = Intent(Intent.ACTION_SEND).apply {
					type = mimeType
					putExtra(Intent.EXTRA_STREAM, contentUri)
					clipData = ClipData.newRawUri("${state.title} - Page $pageNum", contentUri)
					addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
				}
				Intent.createChooser(sendIntent, "Share Page $pageNum")
			}.onSuccess { chooser ->
				withContext(Dispatchers.Main) {
					onChooserReady(chooser)
				}
			}.onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Failed to prepare page for sharing")
			}
		}
	}

	fun setPageAsMangaCover(targetPage: ReaderPage? = null) {
		val state = _uiState.value
		val manga = state.manga ?: return
		val page = targetPage ?: state.pages.getOrNull(state.currentPageIndex) ?: return
		viewModelScope.launch(Dispatchers.IO) {
			runCatchingCancellable {
				val (bytes, ext, _) = readExportablePageBytes(page)
				val coversDir = File(context.filesDir, "custom_covers").apply { mkdirs() }
				coversDir.listFiles()
					?.filter { it.name.startsWith("cover_${manga.id}_") }
					?.forEach { runCatching { it.delete() } }
				val destFile = File(coversDir, "cover_${manga.id}_${System.currentTimeMillis()}.$ext")
				destFile.writeBytes(bytes)
				val coverUri = destFile.toUri().toString()
				val existing = mangaDataRepository.getOverride(manga.id)
				mangaDataRepository.setOverride(
					manga = manga,
					override = MangaOverride(
						coverUrl = coverUri,
						title = existing?.title,
						description = existing?.description,
						contentRating = existing?.contentRating,
					),
				)
				val updatedManga = manga.copy(coverUrl = coverUri, largeCoverUrl = coverUri)
				MangaTransferCache.put(updatedManga)
				_uiState.update { it.copy(manga = updatedManga) }
			}.onSuccess {
				toastManager.show("Set Page ${page.index + 1} as custom cover")
			}.onFailure { err ->
				toastManager.show(err.localizedMessage ?: "Failed to update cover")
			}
		}
	}

	private suspend fun readExportablePageBytes(page: ReaderPage): Triple<ByteArray, String, String> {
		val preferredPair = if (_uiState.value.isNeuralUpscaleEnabled && settings.isNeuralUpscaleEnabled) {
			loadPageImage(page, force = false).getOrNull()
		} else {
			null
		}
		val (rawUri, _) = preferredPair ?: resolveLogicalPageUri(page, force = false)
		val effectiveUri = if (rawUri.isPdfUri()) {
			pageLoader.loadPageImage(page.toMangaPage())
		} else {
			rawUri
		}
		val rawBytes = when {
			effectiveUri.isZipUri() -> {
				val zipPath = effectiveUri.path?.takeIf { it.isNotBlank() }
					?: effectiveUri.schemeSpecificPart.substringBefore('#').removePrefix("//")
				val entryName = effectiveUri.fragment.orEmpty()
				ZipFile(File(zipPath)).use { zip ->
					val entry = zip.getEntry(entryName)
						?: zip.getEntry(Uri.decode(entryName))
						?: error("Archive page entry not found")
					zip.getInputStream(entry).use { it.readBytes() }
				}
			}
			effectiveUri.isFileUri() -> effectiveUri.toFile().readBytes()
			else -> context.contentResolver.openInputStream(effectiveUri)?.use { it.readBytes() }
				?: error("Unable to read page image")
		}
		if (rawBytes.size >= 12) {
			val isPng = rawBytes[0] == 0x89.toByte() && rawBytes[1] == 0x50.toByte() &&
				rawBytes[2] == 0x4E.toByte() && rawBytes[3] == 0x47.toByte()
			val isJpeg = rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xD8.toByte()
			val isWebp = rawBytes[0] == 'R'.code.toByte() && rawBytes[1] == 'I'.code.toByte() &&
				rawBytes[2] == 'F'.code.toByte() && rawBytes[3] == 'F'.code.toByte() &&
				rawBytes[8] == 'W'.code.toByte() && rawBytes[9] == 'E'.code.toByte()
			when {
				isPng -> return Triple(rawBytes, "png", "image/png")
				isJpeg -> return Triple(rawBytes, "jpg", "image/jpeg")
				isWebp -> return Triple(rawBytes, "webp", "image/webp")
			}
		}
		val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
		if (decoded != null) {
			try {
				val out = java.io.ByteArrayOutputStream()
				decoded.compress(Bitmap.CompressFormat.PNG, 100, out)
				return Triple(out.toByteArray(), "png", "image/png")
			} finally {
				if (!decoded.isRecycled) decoded.recycle()
			}
		}
		return Triple(rawBytes, "jpg", "image/jpeg")
	}

	suspend fun loadRawPageImage(page: ReaderPage): Result<Pair<Uri, Rect?>> =
		withContext(Dispatchers.IO) {
			runCatchingCancellable {
				resolveLogicalPageUri(page, force = false)
			}
		}

	fun showToastMessage(message: String) {
		toastManager.show(message)
	}

	fun setStatusHudEnabled(enabled: Boolean) {
		settings.isReaderStatusHudEnabled = enabled
		if (enabled && settings.isReaderTopInfoStripEnabled) {
			settings.isReaderTopInfoStripEnabled = false
		}
		_uiState.update {
			it.copy(
				isStatusHudEnabled = enabled,
				isTopInfoStripEnabled = if (enabled) false else it.isTopInfoStripEnabled,
			)
		}
	}

	fun setTopInfoStripEnabled(enabled: Boolean) {
		settings.isReaderTopInfoStripEnabled = enabled
		if (enabled && settings.isReaderStatusHudEnabled) {
			settings.isReaderStatusHudEnabled = false
		}
		_uiState.update {
			it.copy(
				isTopInfoStripEnabled = enabled,
				isStatusHudEnabled = if (enabled) false else it.isStatusHudEnabled,
			)
		}
	}

	fun cycleTopStatusBarMode() {
		val cur = _uiState.value
		when {
			!cur.isTopInfoStripEnabled && !cur.isStatusHudEnabled -> {
				setTopInfoStripEnabled(true)
				toastManager.show("Top info strip enabled")
			}
			cur.isTopInfoStripEnabled -> {
				setStatusHudEnabled(true)
				toastManager.show("Floating status pill enabled")
			}
			else -> {
				setStatusHudEnabled(false)
				setTopInfoStripEnabled(false)
				toastManager.show("Reader status bar hidden")
			}
		}
	}

	fun toggleStatusHudPinned() {
		val next = !_uiState.value.isStatusHudPinned
		settings.isReaderStatusHudPinned = next
		_uiState.update { it.copy(isStatusHudPinned = next) }
		toastManager.show(
			if (next) "Status HUD pinned always on" else "Status HUD shown with controls",
		)
	}

	fun openWhereWasIDialog() {
		val state = _uiState.value
		if (state.isCharacterCodexEnabled) {
			openCharacterCodex(quarantineLocked = true)
		}
		if (state.isRecapCardEnabled && state.aiRecap == null && !state.isGeneratingRecap) {
			generateRecapAndSetDepth(
				depth = state.recapDepth,
				quarantineLocked = true,
				focusQuery = "",
				forceRefresh = false,
			)
		}
	}

	fun generateRecapAndSetDepth(
		depth: RecapDepth,
		quarantineLocked: Boolean = true,
		focusQuery: String = "",
		forceRefresh: Boolean = false,
	) {
		val manga = _uiState.value.manga ?: return
		val currentChapterId = _uiState.value.currentChapterId.takeIf { it != 0L }
		val chapters = activeBranchChapters
		settings.aiRecapDepth = depth.key
		_uiState.update { it.copy(recapDepth = depth, isGeneratingRecap = true) }
		viewModelScope.launch(Dispatchers.IO) {
			val engineLabel = runCatchingCancellable {
				aiRouter.resolveActiveEngineDisplayLabel()
			}.getOrElse { AiMode.fromKey(settings.aiMode).label }
			_uiState.update { it.copy(recapEngineBadgeLabel = engineLabel) }
			runCatchingCancellable {
				recapUseCase.generateRecap(
					manga = manga,
					orderedChapters = chapters,
					currentChapterId = currentChapterId,
					descriptionText = _uiState.value.details?.description ?: manga.description,
					forceRefresh = forceRefresh,
					depthOverride = depth,
					quarantineLocked = quarantineLocked,
					focusQuery = focusQuery,
				)
			}.onSuccess { entity ->
				_uiState.update {
					it.copy(
						aiRecap = entity,
						isGeneratingRecap = false,
						recapEngineBadgeLabel = engineLabel,
					)
				}
			}.onFailure { err ->
				_uiState.update { it.copy(isGeneratingRecap = false) }
				toastManager.show(err.localizedMessage ?: "Failed to build recap")
			}
		}
	}

	fun openCharacterCodex(quarantineLocked: Boolean = true) {
		val manga = _uiState.value.manga ?: return
		val currentChapterId = _uiState.value.currentChapterId
		val chapters = activeBranchChapters
		viewModelScope.launch(Dispatchers.IO) {
			val slice = runCatchingCancellable {
				characterCodexUseCase.prepareContext(
					manga = manga,
					orderedChapters = chapters,
					currentChapterId = currentChapterId,
					quarantineLocked = quarantineLocked,
				)
			}.getOrNull()
			_uiState.update { it.copy(codexContext = slice) }
		}
	}

	fun askCharacterCodex(query: String, quarantineLocked: Boolean = true) {
		val manga = _uiState.value.manga ?: return
		if (_uiState.value.isLoadingCodex) return
		val currentChapterId = _uiState.value.currentChapterId
		val chapters = activeBranchChapters
		viewModelScope.launch(Dispatchers.IO) {
			_uiState.update { it.copy(isLoadingCodex = true) }
			runCatchingCancellable {
				characterCodexUseCase.lookupEntity(
					manga = manga,
					query = query,
					orderedChapters = chapters,
					currentChapterId = currentChapterId,
					quarantineLocked = quarantineLocked,
				)
			}.onSuccess { answer ->
				_uiState.update { it.copy(isLoadingCodex = false, codexAnswer = answer) }
			}.onFailure { err ->
				_uiState.update { it.copy(isLoadingCodex = false) }
				toastManager.show(err.localizedMessage ?: "Character Codex lookup failed")
			}
		}
	}

	fun setOcrLensActive(active: Boolean) {
		_uiState.update {
			it.copy(
				isOcrLensActive = active,
				spotOcrTranslation = if (active) it.spotOcrTranslation else null,
			)
		}
	}

	fun clearSpotTranslation() {
		spotOcrJob?.cancel()
		_uiState.update { it.copy(isTranslatingSpot = false, spotOcrTranslation = null) }
	}

	fun closeOcrLens() {
		spotOcrJob?.cancel()
		fullPageOcrJob?.cancel()
		_uiState.update {
			it.copy(
				isOcrLensActive = false,
				isFullPageTranslateVisible = false,
				isTranslatingSpot = false,
				isTranslatingFullPage = false,
				spotOcrTranslation = null,
			)
		}
	}

	fun translateSpotRegion(page: ReaderPage, normRect: NormalizedRectF) {
		spotOcrJob?.cancel()
		spotOcrJob = viewModelScope.launch(Dispatchers.IO) {
			_uiState.update { it.copy(isTranslatingSpot = true) }
			val decodedPair = decodeSpotRegionBitmap(page, normRect)
			if (decodedPair == null) {
				_uiState.update { it.copy(isTranslatingSpot = false) }
				toastManager.show("Page not ready for OCR")
				return@launch
			}
			val (bmp, effectiveNormRect) = decodedPair
			try {
				val locale = _uiState.value.manga?.source?.getLocale()?.language
				val res = pageOcrTranslationEngine.translateRegion(bmp, effectiveNormRect, sourceLocale = locale)
				val current = _uiState.value.pages.getOrNull(_uiState.value.currentPageIndex)
				if (current?.id == page.id) {
					_uiState.update { it.copy(isTranslatingSpot = false, spotOcrTranslation = res) }
				} else {
					_uiState.update { it.copy(isTranslatingSpot = false) }
				}
			} catch (ce: CancellationException) {
				_uiState.update { it.copy(isTranslatingSpot = false) }
				throw ce
			} catch (err: Throwable) {
				_uiState.update { it.copy(isTranslatingSpot = false) }
				toastManager.show(err.localizedMessage ?: "OCR translation failed")
			} finally {
				if (!bmp.isRecycled) bmp.recycle()
			}
		}
	}

	fun toggleFullPageTranslate(page: ReaderPage) {
		val currentVisible = _uiState.value.isFullPageTranslateVisible
		if (currentVisible) {
			fullPageOcrJob?.cancel()
			_uiState.update { it.copy(isTranslatingFullPage = false, isFullPageTranslateVisible = false) }
			return
		}
		val cached = pageOcrTranslationEngine.getCachedFullPage(page.chapterId, page.index)
		if (cached != null) {
			_uiState.update { it.copy(isFullPageTranslateVisible = true, fullPageOcrResult = cached) }
			return
		}
		fullPageOcrJob?.cancel()
		fullPageOcrJob = viewModelScope.launch(Dispatchers.IO) {
			_uiState.update { it.copy(isTranslatingFullPage = true, isFullPageTranslateVisible = true) }
			val bmp = decodePageBitmap(page)
			if (bmp == null) {
				_uiState.update { it.copy(isTranslatingFullPage = false, isFullPageTranslateVisible = false) }
				toastManager.show("Page not ready for OCR")
				return@launch
			}
			try {
				val locale = _uiState.value.manga?.source?.getLocale()?.language
				val res = pageOcrTranslationEngine.translateFullPage(
					page.chapterId,
					page.index,
					bmp,
					sourceLocale = locale,
				)
				val current = _uiState.value.pages.getOrNull(_uiState.value.currentPageIndex)
				if (current?.id == page.id) {
					_uiState.update {
						it.copy(
							isTranslatingFullPage = false,
							isFullPageTranslateVisible = res.blocks.isNotEmpty(),
							fullPageOcrResult = res,
						)
					}
					if (res.blocks.isEmpty()) {
						toastManager.show("No text blocks detected on this page")
					}
				} else {
					_uiState.update { it.copy(isTranslatingFullPage = false, isFullPageTranslateVisible = false) }
				}
			} catch (ce: CancellationException) {
				_uiState.update { it.copy(isTranslatingFullPage = false, isFullPageTranslateVisible = false) }
				throw ce
			} catch (err: Throwable) {
				_uiState.update { it.copy(isTranslatingFullPage = false, isFullPageTranslateVisible = false) }
				toastManager.show(err.localizedMessage ?: "Full-page OCR failed")
			} finally {
				if (!bmp.isRecycled) bmp.recycle()
			}
		}
	}

	private suspend fun decodePageBitmap(page: ReaderPage): Bitmap? = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val (bytes, _, _) = readExportablePageBytes(page)
			val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
			BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
			var sample = 1
			val maxWidth = 2048
			val maxPixels = 6_000_000L
			val hardMaxPixels = 12_000_000L
			val minReadableWidth = bounds.outWidth.coerceAtMost(720)
			while (bounds.outWidth > 0 && bounds.outHeight > 0) {
				val w = (bounds.outWidth / sample).coerceAtLeast(1)
				val h = (bounds.outHeight / sample).coerceAtLeast(1)
				val px = w.toLong() * h.toLong()
				val nextW = bounds.outWidth / (sample * 2)
				val mustShrinkForWidth = w > maxWidth
				val mustShrinkForHardPixels = px > hardMaxPixels
				val shouldShrinkForPixels = px > maxPixels && nextW >= minReadableWidth
				if (mustShrinkForWidth || mustShrinkForHardPixels || shouldShrinkForPixels) {
					sample *= 2
				} else {
					break
				}
			}
			BitmapFactory.decodeByteArray(
				bytes,
				0,
				bytes.size,
				BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) },
			)
		}.getOrNull()
	}

	private suspend fun decodeSpotRegionBitmap(
		page: ReaderPage,
		normRect: NormalizedRectF,
	): Pair<Bitmap, NormalizedRectF>? = withContext(Dispatchers.IO) {
		val (bytes, _, _) = runCatchingCancellable { readExportablePageBytes(page) }.getOrNull()
			?: return@withContext null
		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
		val outW = bounds.outWidth
		val outH = bounds.outHeight
		if (outW > 0 && outH > 0) {
			val l = normRect.left.coerceIn(0f, 1f)
			val t = normRect.top.coerceIn(0f, 1f)
			val r = normRect.right.coerceIn(l, 1f)
			val b = normRect.bottom.coerceIn(t, 1f)
			val margin = 0.04f
			val padLeft = (l - margin).coerceIn(0f, 1f)
			val padTop = (t - margin).coerceIn(0f, 1f)
			val padRight = (r + margin).coerceIn(padLeft, 1f)
			val padBottom = (b + margin).coerceIn(padTop, 1f)
			val pxLeft = (padLeft * outW).toInt().coerceIn(0, outW - 1)
			val pxTop = (padTop * outH).toInt().coerceIn(0, outH - 1)
			val pxRight = (padRight * outW).toInt().coerceIn(pxLeft + 1, outW)
			val pxBottom = (padBottom * outH).toInt().coerceIn(pxTop + 1, outH)
			val regionW = pxRight - pxLeft
			val regionH = pxBottom - pxTop
			if (regionW >= 16 && regionH >= 16) {
				var decoder: BitmapRegionDecoder? = null
				try {
					decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
						BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
					} else {
						@Suppress("DEPRECATION")
						BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
					}
					if (decoder != null) {
						var cropSample = 1
						while ((regionW / cropSample) > 2048 || (regionH / cropSample) > 2048) {
							cropSample *= 2
						}
						val opts = BitmapFactory.Options().apply { inSampleSize = cropSample.coerceAtLeast(1) }
						val cropBmp = decoder.decodeRegion(Rect(pxLeft, pxTop, pxRight, pxBottom), opts)
						if (cropBmp != null) {
							val padW = (padRight - padLeft).coerceAtLeast(1e-4f)
							val padH = (padBottom - padTop).coerceAtLeast(1e-4f)
							val adjusted = NormalizedRectF(
								left = ((l - padLeft) / padW).coerceIn(0f, 1f),
								top = ((t - padTop) / padH).coerceIn(0f, 1f),
								right = ((r - padLeft) / padW).coerceIn(0f, 1f),
								bottom = ((b - padTop) / padH).coerceIn(0f, 1f),
							)
							return@withContext cropBmp to adjusted
						}
					}
				} catch (_: Throwable) {
					// Fall back to full page decode below if codec does not support region decoding.
				} finally {
					runCatching { decoder?.recycle() }
				}
			}
		}
		decodePageBitmap(page)?.let { it to normRect }
	}

	suspend fun loadRawPage(page: ReaderPage, force: Boolean = false): Result<Pair<Uri, Rect?>> =
		withContext(Dispatchers.IO) {
			runCatchingCancellable {
				resolveLogicalPageUri(page, force = force)
			}.onFailure { err ->
				when (err) {
					is CloudFlareProtectedException -> _uiState.update { it.copy(pendingCloudFlare = err) }
					is InteractiveActionRequiredException -> _uiState.update { it.copy(pendingInteractive = err) }
				}
			}
		}

	fun peekUpscaledPage(rawUri: Uri, rawBounds: Rect?): Pair<Uri, Rect?>? {
		if (!_uiState.value.isNeuralUpscaleEnabled || !settings.isNeuralUpscaleEnabled) return null
		val isWebtoon = _uiState.value.readerMode == ReaderMode.WEBTOON
		return pageUpscaleEngine.peekCachedResult(rawUri, rawBounds, isWebtoon)
	}

	suspend fun upscaleResolvedPage(
		page: ReaderPage,
		rawUri: Uri,
		rawBounds: Rect?,
	): Result<Pair<Uri, Rect?>> = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			if (!_uiState.value.isNeuralUpscaleEnabled || !settings.isNeuralUpscaleEnabled) {
				return@runCatchingCancellable rawUri to rawBounds
			}
			val isWebtoon = _uiState.value.readerMode == ReaderMode.WEBTOON
			val pageIdx = _uiState.value.pages.indexOfFirst { it.id == page.id }.let {
				if (it >= 0) it else page.index
			}
			val result = pageUpscaleEngine.upscalePageIfEnabled(
				sourceUri = rawUri,
				cropBounds = rawBounds,
				isWebtoon = isWebtoon,
				pageIndex = pageIdx,
				priority = UpscalePriority.VISIBLE_NOW,
			)
			_uiState.update { it.copy(neuralCacheBytes = pageUpscaleEngine.cacheBytesFlow.value) }
			result
		}
	}

	suspend fun loadPageImage(page: ReaderPage, force: Boolean = false): Result<Pair<Uri, Rect?>> =
		withContext(Dispatchers.IO) {
			runCatchingCancellable {
				val (uri, bounds) = resolveLogicalPageUri(page, force = force)
				if (!_uiState.value.isNeuralUpscaleEnabled || !settings.isNeuralUpscaleEnabled) {
					return@runCatchingCancellable uri to bounds
				}
				val isWebtoon = _uiState.value.readerMode == ReaderMode.WEBTOON
				val pageIdx = _uiState.value.pages.indexOfFirst { it.id == page.id }.let {
					if (it >= 0) it else page.index
				}
				val result = pageUpscaleEngine.upscalePageIfEnabled(
					sourceUri = uri,
					cropBounds = bounds,
					isWebtoon = isWebtoon,
					pageIndex = pageIdx,
					priority = UpscalePriority.VISIBLE_NOW,
				)
				_uiState.update { it.copy(neuralCacheBytes = pageUpscaleEngine.cacheBytesFlow.value) }
				result
			}.onFailure { err ->
				when (err) {
					is CloudFlareProtectedException -> _uiState.update { it.copy(pendingCloudFlare = err) }
					is InteractiveActionRequiredException -> _uiState.update { it.copy(pendingInteractive = err) }
				}
			}
		}

	fun markPendingWebViewRetry() {
		pendingWebViewPageRetry = true
	}

	fun triggerFailedPageRetryOnResume() {
		if (!pendingWebViewPageRetry) return
		pendingWebViewPageRetry = false
		_uiState.update { it.copy(pageRetrySignal = it.pageRetrySignal + 1) }
	}

	private suspend fun resolveLogicalPageUri(
		page: ReaderPage,
		force: Boolean,
	): Pair<Uri, Rect?> {
		val uri = if (force) {
			pageLoader.retryPage(page.toMangaPage(), bypassCache = true)
		} else {
			pageLoader.loadPage(page.toMangaPage(), force = false)
		}
		val bounds = pageLoader.getImageBounds(uri)
		if (bounds != null && !bounds.isEmpty) {
			val size = Size(bounds.width(), bounds.height())
			val prevSize = pageBoundsCache.put(page.id, size)
			if (DetectReaderModeUseCase.isHorizontalSliceSliver(size.width, size.height)) {
				detectedHorizontalSliceInChapter = true
				if (_uiState.value.isSeamlessStitchEnabled &&
					settings.isReaderModeDetectionEnabled &&
					!userSelectedReaderModeInSession &&
					_uiState.value.readerMode != ReaderMode.WEBTOON &&
					settings.defaultReaderMode != ReaderMode.WEBTOON
				) {
					autoSwitchToWebtoonOnSliceDetected()
				}
			}
			if (prevSize == null && _uiState.value.readerMode != ReaderMode.WEBTOON) {
				_boundsRevision.update { it + 1 }
			}
		}
		return uri to bounds
	}

	private fun autoSwitchToWebtoonOnSliceDetected() {
		val manga = _uiState.value.manga ?: return
		if (!uiState.value.isSeamlessStitchEnabled) return
		val currentMode = _uiState.value.readerMode
		if (manga.isEpub || currentMode == ReaderMode.WEBTOON) return
		if (!autoWebtoonSwitchTriggered.compareAndSet(false, true)) return
		preSmartSwapReaderMode = currentMode
		val anchorRawIndex = _uiState.value.pages.getOrNull(_uiState.value.currentPageIndex)?.index ?: latestChapterPageIndex
		_uiState.update { it.copy(readerMode = ReaderMode.WEBTOON) }
		viewModelScope.launch(Dispatchers.IO) {
			runCatching { mangaDataRepository.saveReaderMode(manga, ReaderMode.WEBTOON) }
			regroupAllLoadedChapters(
				isWebtoon = true,
				anchorChapterId = _uiState.value.currentChapterId,
				anchorRawIndex = anchorRawIndex,
			)
		}
	}

	private suspend fun groupChapterFromCachedBounds(
		chapterId: Long,
		rawPages: List<MangaPage>,
		isWebtoon: Boolean,
	): List<ReaderPage> = rawPages.mapIndexed { idx, p -> ReaderPage(p, idx, chapterId) }

	private suspend fun buildAllLoadedChaptersGrouped(
		rawSnapshot: List<ReaderPage>,
		isWebtoon: Boolean,
	): List<ReaderPage> {
		val result = ArrayList<ReaderPage>(rawSnapshot.size)
		val byChapter = rawSnapshot.groupBy { it.chapterId }
		for ((chId, pages) in byChapter) {
			val rawList = rawPagesByChapter.getOrPut(chId) { pages.map { it.toMangaPage() } }
			result += groupChapterFromCachedBounds(chId, rawList, isWebtoon)
		}
		return result
	}

	private suspend fun regroupAllLoadedChapters(
		isWebtoon: Boolean,
		anchorChapterId: Long,
		anchorRawIndex: Int,
	) {
		val snapshot = chaptersLoader.snapshot().distinctBy { it.id }
		if (snapshot.isEmpty()) return
		val grouped = buildAllLoadedChaptersGrouped(snapshot, isWebtoon)
		val newGlobalIdx = grouped.indexOfFirst {
			it.chapterId == anchorChapterId && it.containsRawIndex(anchorRawIndex)
		}.let { found ->
			if (found >= 0) found else grouped.indexOfFirst { it.chapterId == anchorChapterId }.coerceAtLeast(0)
		}
		val activePage = grouped.getOrNull(newGlobalIdx)
		val rawTotal = rawPagesByChapter[anchorChapterId]?.size ?: grouped.count { it.chapterId == anchorChapterId }
		val chStartGlobal = grouped.indexOfFirst { it.chapterId == anchorChapterId }.coerceAtLeast(0)
		val chLogicalCount = grouped.count { it.chapterId == anchorChapterId }
		latestChapterPageIndex = activePage?.index ?: anchorRawIndex
		latestChapterEndPageIndex = activePage?.endIndex ?: anchorRawIndex
		_uiState.update { state ->
			state.copy(
				pages = grouped,
				currentPageIndex = newGlobalIdx,
				pageJumpToken = state.pageJumpToken + 1,
				chapterStartPageNumber = ((activePage?.index ?: 0) + 1).coerceIn(1, rawTotal.coerceAtLeast(1)),
				chapterEndPageNumber = ((activePage?.endIndex ?: 0) + 1).coerceIn(1, rawTotal.coerceAtLeast(1)),
				chapterTotalPages = rawTotal,
				chapterStartGlobalIndex = chStartGlobal,
				chapterLogicalCount = chLogicalCount,
			)
		}
		_pagerJumpCommand.tryEmit(newGlobalIdx)
	}

	private suspend fun persistProgressNow() {
		val state = _uiState.value
		val manga = activeDetails?.toManga() ?: state.manga ?: return
		val chapterId = state.currentChapterId
		if (chapterId == 0L || effectiveIncognito || isPeek) {
			isProgressDirty = false
			return
		}
		val fraction = if (state.isTextMode) {
			val total = state.novelBlocks.size.coerceAtLeast(1)
			(state.novelCurrentBlockIndex + 1f) / total
		} else {
			val rawTotal = rawPagesByChapter[chapterId]?.size ?: state.pages.count { it.chapterId == chapterId }
			if (rawTotal > 0) (latestChapterEndPageIndex + 1f) / rawTotal else 0f
		}
		val percent = computeOverallPercent(chapterId, fraction)
		runCatching {
			historyRepository.addOrUpdate(
				manga = manga,
				chapterId = chapterId,
				page = latestChapterPageIndex,
				scroll = latestScrollOffset,
				percent = percent,
				force = false,
			)
			isProgressDirty = false
		}
	}

	private fun loadReader() {
		loadJob?.cancel()
		val cachedManga = rawIntent.manga ?: MangaTransferCache.get(rawIntent.mangaId)
		val resolvedHandle = SavedStateHandle(
			buildMap {
				put(AppRouter.KEY_ID, rawIntent.mangaId)
				if (cachedManga != null) {
					put(AppRouter.KEY_MANGA, ParcelableManga(cachedManga))
				}
			},
		)
		val intent = MangaIntent(resolvedHandle)

		loadJob = viewModelScope.launch(Dispatchers.IO) {
			_uiState.update {
				it.copy(
					isLoading = true,
					errorMessage = null,
					pendingCloudFlare = null,
					pendingInteractive = null,
					pendingChallengeUrl = null,
				)
			}

			try {
				var initializedChapter = false
				detailsLoadUseCase.invoke(intent, force = false).collect { rawLoaded ->
					rawUnorderedDetails = rawLoaded
					val storedSortOrder = settings.getChaptersSortOrder(rawLoaded.id)
					val effectiveSortMode = when {
						hasSessionNumberSortOverride -> ReaderChapterSortMode.NUMBER
						storedSortOrder == ChaptersSortOrder.NAME -> ReaderChapterSortMode.NAME
						else -> ReaderChapterSortMode.SOURCE
					}
					val prelimDetails = rawLoaded.withChaptersOrder(
						if (effectiveSortMode == ReaderChapterSortMode.NAME) ChaptersSortOrder.NAME else ChaptersSortOrder.SOURCE,
					)
					val manga = prelimDetails.toManga()
					activeMangaFlow.value = manga
					MangaTransferCache.put(manga)
					effectiveIncognito = extraIncognito || settings.isIncognitoModeEnabled(manga.isNsfw())
					val savedColorFilter = runCatchingCancellable { mangaDataRepository.getColorFilter(manga.id) }.getOrNull()
						?: settings.readerColorFilter
						?: ReaderColorFilter.EMPTY
					val restoredWarmth = when {
						!savedColorFilter.isBookBackground -> 0f
						_uiState.value.colorWarmth > WARMTH_SYNC_THRESHOLD -> _uiState.value.colorWarmth
						else -> settings.readerColorWarmth
					}
					val coverGradient = coverVaultManager.getCoverGradient(manga.coverUrl)

					val history = runCatchingCancellable { historyRepository.getOne(manga) }.getOrNull()
					val branch = requestedBranch?.takeIf { prelimDetails.chapters.containsKey(it) }
						?: manga.getPreferredBranch(history).takeIf { prelimDetails.chapters.containsKey(it) }
						?: prelimDetails.chapters.keys.firstOrNull()
					currentBranchName = branch
					val (loaded, branchChapters) = resolveSortedBranchChapters(
						rawDetails = rawLoaded,
						branch = branch,
						mode = effectiveSortMode,
					)
					activeDetails = loaded
					activeBranchChapters = branchChapters
					_uiState.update {
						it.copy(
							colorFilter = savedColorFilter,
							colorWarmth = restoredWarmth,
							chapterSortMode = effectiveSortMode,
							coverGradientColors = coverGradient,
						)
					}

					if (!initializedChapter && branchChapters.isNotEmpty()) {
						initializedChapter = true
						val targetChapter = initialState?.chapterId?.let { id ->
							branchChapters.firstOrNull { it.id == id } ?: loaded.allChapters.firstOrNull { it.id == id }
						} ?: history?.chapterId?.let { id ->
							branchChapters.firstOrNull { it.id == id }
						} ?: branchChapters.first()

						val targetPage = initialState?.page ?: history?.takeIf { it.chapterId == targetChapter.id }?.page ?: 0
						val targetScroll = initialState?.scroll ?: history?.takeIf { it.chapterId == targetChapter.id }?.scroll ?: 0

						loadChapterContent(
							details = loaded,
							chapter = targetChapter,
							targetPage = targetPage,
							targetScroll = targetScroll,
						)
					} else if (branchChapters.isEmpty() && loaded.isLoaded) {
						_uiState.update {
							it.copy(
								manga = manga,
								details = loaded,
								title = manga.title,
								sourceTitle = manga.source.getTitle(context),
								isIncognito = effectiveIncognito,
								isLoading = false,
								errorMessage = "No chapters available to read.",
							)
						}
					}
				}
			} catch (e: CloudFlareProtectedException) {
				_uiState.update {
					it.copy(
						isLoading = false,
						pendingCloudFlare = e,
						errorMessage = e.getDisplayMessage(context.resources),
					)
				}
			} catch (e: InteractiveActionRequiredException) {
				_uiState.update {
					it.copy(
						isLoading = false,
						pendingInteractive = e,
						errorMessage = e.getDisplayMessage(context.resources),
					)
				}
			} catch (e: kotlinx.coroutines.CancellationException) {
				throw e
			} catch (e: Throwable) {
				val challenge = e.toWebViewChallengeAction(
					fallbackUrl = cachedManga?.publicUrl ?: activeDetails?.sourceManga?.publicUrl,
					fallbackSource = cachedManga?.source ?: activeDetails?.sourceManga?.source ?: org.koitharu.kotatsu.core.model.UnknownMangaSource,
					title = cachedManga?.title ?: activeDetails?.toManga()?.title,
				)
				_uiState.update {
					it.copy(
						isLoading = false,
						pendingCloudFlare = (challenge as? WebViewChallengeAction.CloudFlare)?.exception,
						pendingInteractive = (challenge as? WebViewChallengeAction.Interactive)?.exception,
						pendingChallengeUrl = (challenge as? WebViewChallengeAction.BrowserUrl)?.url,
						errorMessage = e.getDisplayMessage(context.resources),
					)
				}
			}
		}
	}

	private fun loadChapterContent(
		details: MangaDetails,
		chapter: MangaChapter,
		targetPage: Int,
		targetScroll: Int,
	) {
		chapterLoadJob?.cancel()
		spotOcrJob?.cancel()
		fullPageOcrJob?.cancel()
		activeChapter = chapter
		val manga = details.toManga()
		if (loadedMangaId != manga.id) {
			loadedMangaId = manga.id
			preSmartSwapReaderMode = null
			userSelectedReaderModeInSession = false
		}
		detectedHorizontalSliceInChapter = false
		autoWebtoonSwitchTriggered.set(false)
		val isTextMode = manga.isEpub ||
			manga.source.isNovelSource ||
			chapter.url.substringBefore('#').endsWith(".epub", ignoreCase = true)

		chapterLoadJob = viewModelScope.launch(Dispatchers.IO) {
			val chIdx = activeBranchChapters.indexOfFirst { it.id == chapter.id }
			_uiState.update {
				it.copy(
					manga = manga,
					details = details,
					title = manga.title,
					sourceTitle = manga.source.getTitle(context),
					chapterTitle = chapterDisplayName(chapter),
					currentChapterId = chapter.id,
					chapters = activeBranchChapters.map { c ->
						ReaderChapterItem(c, chapterDisplayName(c), c.id == chapter.id)
					},
					isTextMode = isTextMode,
					hasPrevChapter = chIdx > 0,
					hasNextChapter = chIdx in 0 until activeBranchChapters.lastIndex,
					isIncognito = effectiveIncognito,
					isChapterLoading = true,
					isOcrLensActive = false,
					isFullPageTranslateVisible = false,
					isTranslatingSpot = false,
					isTranslatingFullPage = false,
					spotOcrTranslation = null,
					fullPageOcrResult = null,
					errorMessage = null,
					pendingCloudFlare = null,
					pendingInteractive = null,
					pendingChallengeUrl = null,
				)
			}

			try {
				if (isTextMode) {
					val rawHtml = loadNovelChapterHtml(chapter)
					val blocks = parseHtmlToBlocks(rawHtml, chapter.url)
					val decodedOffset = ReaderState.decodeEpubOffset(targetScroll)
					val restoredIdx = when {
						decodedOffset != null -> decodedOffset.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
						targetScroll > 0 && blocks.size > 1 -> ((targetScroll / 1000f) * blocks.lastIndex).toInt().coerceIn(0, blocks.lastIndex)
						else -> targetPage.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
					}
					latestChapterPageIndex = 0
					latestScrollOffset = ReaderState.encodeEpubOffset(restoredIdx)

					_uiState.update {
						it.copy(
							novelBlocks = blocks,
							novelInitialBlockIndex = restoredIdx,
							novelCurrentBlockIndex = restoredIdx,
							novelScrollToken = it.novelScrollToken + 1,
							isLoading = false,
							isChapterLoading = false,
						)
					}
					observeCurrentBookmark()
					if (!effectiveIncognito && !isPeek) {
						isProgressDirty = true
						persistProgressNow()
					}
				} else {
					val savedMode = mangaDataRepository.getReaderMode(manga.id)
					openedViaAutoModeDetection = (savedMode == null)
					val resolvedMode = savedMode ?: detectReaderModeUseCase(manga, initialState)
					chaptersLoader.init(details)
					val loadedOk = chaptersLoader.loadSingleChapter(chapter.id)
					val rawSnapshot = chaptersLoader.snapshot().distinctBy { it.id }
					if (!loadedOk || rawSnapshot.isEmpty()) {
						error("This chapter has no readable pages.")
					}
					val rawChapterList = rawSnapshot.filter { it.chapterId == chapter.id }.map { it.toMangaPage() }
					rawPagesByChapter[chapter.id] = rawChapterList
					if (rawPagesByChapter.size > 8) {
						val activeChapterIds = rawSnapshot.mapTo(HashSet()) { it.chapterId }
						rawPagesByChapter.keys.retainAll { it in activeChapterIds || it == chapter.id }
					}
					val snapshot = buildAllLoadedChaptersGrouped(rawSnapshot, isWebtoon = resolvedMode == ReaderMode.WEBTOON)

					val firstIndexOfChapter = snapshot.indexOfFirst { it.chapterId == chapter.id }.coerceAtLeast(0)
					val chapterLogicalCount = snapshot.count { it.chapterId == chapter.id }.coerceAtLeast(1)
					val rawTotal = rawChapterList.size.coerceAtLeast(1)
					val clampedRawTarget = targetPage.coerceIn(0, rawTotal - 1)
					val globalIndex = snapshot.indexOfFirst {
						it.chapterId == chapter.id && it.containsRawIndex(clampedRawTarget)
					}.let { found ->
						if (found >= 0) found else firstIndexOfChapter
					}.coerceIn(0, snapshot.lastIndex)
					val activePage = snapshot[globalIndex]
					latestChapterPageIndex = activePage.index
					latestChapterEndPageIndex = activePage.endIndex
					latestScrollOffset = targetScroll

					_uiState.update {
						it.copy(
							readerMode = resolvedMode,
							pages = snapshot,
							currentPageIndex = globalIndex,
							pageJumpToken = it.pageJumpToken + 1,
							chapterStartPageNumber = (activePage.index + 1).coerceIn(1, rawTotal),
							chapterEndPageNumber = (activePage.endIndex + 1).coerceIn(1, rawTotal),
							chapterTotalPages = rawTotal,
							chapterStartGlobalIndex = firstIndexOfChapter,
							chapterLogicalCount = chapterLogicalCount,
							isLoading = false,
							isChapterLoading = false,
						)
					}
					_pagerJumpCommand.tryEmit(globalIndex)
					snapshot.getOrNull(globalIndex)?.let { current ->
						pageLoader.preload(snapshot, current) {
							chaptersLoader.loadNextChapterPages(details, current.chapterId)
						}
					}
					observeCurrentBookmark()
					if (!effectiveIncognito && !isPeek) {
						isProgressDirty = true
						persistProgressNow()
					}
				}
			} catch (e: CloudFlareProtectedException) {
				_uiState.update {
					it.copy(
						isLoading = false,
						isChapterLoading = false,
						pendingCloudFlare = e,
						errorMessage = e.getDisplayMessage(context.resources),
					)
				}
			} catch (e: InteractiveActionRequiredException) {
				_uiState.update {
					it.copy(
						isLoading = false,
						isChapterLoading = false,
						pendingInteractive = e,
						errorMessage = e.getDisplayMessage(context.resources),
					)
				}
			} catch (e: kotlinx.coroutines.CancellationException) {
				throw e
			} catch (e: Throwable) {
				val challenge = e.toWebViewChallengeAction(
					fallbackUrl = manga.publicUrl,
					fallbackSource = manga.source,
					title = manga.title,
				)
				_uiState.update {
					it.copy(
						isLoading = false,
						isChapterLoading = false,
						pendingCloudFlare = (challenge as? WebViewChallengeAction.CloudFlare)?.exception,
						pendingInteractive = (challenge as? WebViewChallengeAction.Interactive)?.exception,
						pendingChallengeUrl = (challenge as? WebViewChallengeAction.BrowserUrl)?.url,
						errorMessage = e.getDisplayMessage(context.resources),
					)
				}
			}
		}
	}

	private fun observeCurrentBookmark() {
		val state = _uiState.value
		val manga = state.manga ?: return
		val chapterId = state.currentChapterId
		if (chapterId == 0L) return
		val pageNum = if (state.isTextMode) state.novelCurrentBlockIndex else latestChapterPageIndex
		bookmarkTargetFlow.value = Triple(manga, chapterId, pageNum)
	}

	private fun scheduleProgressSave(
		chapterId: Long,
		page: Int,
		scroll: Int,
		inChapterFraction: Float,
	) {
		if (effectiveIncognito || isPeek) return
		val manga = activeDetails?.toManga() ?: _uiState.value.manga ?: return
		val percent = computeOverallPercent(chapterId, inChapterFraction)
		isProgressDirty = true
		autosaveJob?.cancel()
		autosaveJob = viewModelScope.launch(Dispatchers.IO) {
			delay(900L)
			runCatching {
				historyRepository.addOrUpdate(
					manga = manga,
					chapterId = chapterId,
					page = page,
					scroll = scroll,
					percent = percent,
					force = false,
				)
				isProgressDirty = false
			}
		}
	}

	private fun computeOverallPercent(chapterId: Long, inChapterFraction: Float): Float {
		val chapters = activeBranchChapters
		if (chapters.isEmpty()) return inChapterFraction.coerceIn(0f, 1f)
		val idx = chapters.indexOfFirst { it.id == chapterId }.coerceAtLeast(0)
		return ((idx + inChapterFraction.coerceIn(0f, 1f)) / chapters.size.toFloat()).coerceIn(0f, 1f)
	}

	private suspend fun loadNovelChapterHtml(chapter: MangaChapter): String = runInterruptible(Dispatchers.IO) {
		val url = chapter.url
		val uri = url.toUri()
		if (uri.isZipUri() || url.substringBefore('#').endsWith(".epub", ignoreCase = true)) {
			val zipPath = uri.path?.takeIf { it.isNotBlank() }
				?: uri.schemeSpecificPart.substringBefore('#').removePrefix("//")
			val rawEntry = uri.fragment.orEmpty().removePrefix("/").substringBefore('#')
			val decodedEntry = Uri.decode(rawEntry).removePrefix("/")
			if (zipPath.isNotBlank() && rawEntry.isNotBlank()) {
				val zipFileObj = File(zipPath)
				val zip = try {
					ZipFile(zipFileObj)
				} catch (_: IllegalArgumentException) {
					ZipFile(zipFileObj, java.nio.charset.Charset.forName("ISO-8859-1"))
				}
				zip.use { archive ->
					val entry = archive.getEntry(rawEntry)
						?: archive.getEntry(decodedEntry)
						?: archive.entries().asSequence().firstOrNull {
							it.name.equals(rawEntry, ignoreCase = true) ||
								it.name.equals(decodedEntry, ignoreCase = true)
						}
					if (entry != null) {
						return@runInterruptible archive.getInputStream(entry).bufferedReader().use { it.readText() }
					}
				}
			}
		}
		""
	}.ifEmpty {
		mangaRepositoryFactory.create(chapter.source).getChapterHtml(chapter).orEmpty()
	}

	private fun parseHtmlToBlocks(rawHtml: String, chapterUrl: String): List<NovelBlock> {
		if (rawHtml.isBlank()) {
			return listOf(NovelBlock.Paragraph("empty", "Chapter content is empty."))
		}
		val cleaned = rawHtml
			.replace(HTML_COMMENT_REGEX, "")
			.replace(HTML_STRIP_HEAD_REGEX, "")

		val body = HTML_BODY_REGEX.find(cleaned)?.groupValues?.get(1) ?: cleaned

		val baseZipUrl = chapterUrl.toUri().takeIf {
			it.isZipUri() || chapterUrl.substringBefore('#').endsWith(".epub", ignoreCase = true)
		}
		val zipPath = baseZipUrl?.let {
			it.path?.takeIf { p -> p.isNotBlank() } ?: it.schemeSpecificPart.substringBefore('#').removePrefix("//")
		}
		val entryDir = baseZipUrl?.fragment?.removePrefix("/")?.substringBeforeLast('/', "")

		val result = ArrayList<NovelBlock>()
		val blockPattern = HTML_BLOCK_PATTERN

		var lastIndex = 0
		var seq = 0
		for (match in blockPattern.findAll(body)) {
			val prefixRaw = body.substring(lastIndex, match.range.first)
			val prefixText = htmlToPlain(prefixRaw)
			if (prefixText.isNotBlank()) {
				prefixText.split(PARAGRAPH_SPLIT_REGEX).forEach { part ->
					val trimmed = part.trim()
					if (trimmed.isNotEmpty()) {
						result.add(NovelBlock.Paragraph("p_${seq++}", trimmed))
					}
				}
			}
			lastIndex = match.range.last + 1

			val whole = match.value.lowercase()
			when {
				whole.startsWith("<hr") -> result.add(NovelBlock.Divider("hr_${seq++}"))
				whole.startsWith("<img") || whole.startsWith("<image") -> {
					val src = (match.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }
						?: match.groupValues.getOrNull(4)?.takeIf { it.isNotBlank() })
					if (!src.isNullOrBlank()) {
						val resolvedSrc = resolveAssetUrl(src, zipPath, entryDir)
						if (resolvedSrc != null) {
							result.add(NovelBlock.Image("img_${seq++}", resolvedSrc))
						}
					}
				}
				else -> {
					val tag = match.groupValues[1].lowercase()
					val inner = match.groupValues[2]
					// Also extract nested <img> inside <p> / <div>
					val nestedImg = HTML_NESTED_IMG_REGEX.find(inner)
					if (nestedImg != null) {
						val resolved = resolveAssetUrl(nestedImg.groupValues[1], zipPath, entryDir)
						if (resolved != null) {
							result.add(NovelBlock.Image("img_${seq++}", resolved))
						}
					}
					val text = htmlToPlain(inner)
					if (text.isNotBlank()) {
						if (tag.startsWith("h")) {
							val level = tag.drop(1).toIntOrNull()?.coerceIn(1, 6) ?: 2
							result.add(NovelBlock.Heading("h_${seq++}", text, level))
						} else {
							result.add(NovelBlock.Paragraph("p_${seq++}", text))
						}
					}
				}
			}
		}

		if (lastIndex < body.length) {
			val tailText = htmlToPlain(body.substring(lastIndex))
			if (tailText.isNotBlank()) {
				tailText.split(PARAGRAPH_SPLIT_REGEX).forEach { part ->
					val trimmed = part.trim()
					if (trimmed.isNotEmpty()) {
						result.add(NovelBlock.Paragraph("p_${seq++}", trimmed))
					}
				}
			}
		}

		return if (result.isEmpty()) {
			val plain = htmlToPlain(body)
			if (plain.isBlank()) {
				listOf(NovelBlock.Paragraph("empty", "Chapter has no readable text."))
			} else {
				plain.split(PARAGRAPH_SPLIT_REGEX).mapIndexed { i, p -> NovelBlock.Paragraph("p_$i", p.trim()) }
			}
		} else {
			result
		}
	}

	private fun htmlToPlain(fragment: String): String {
		if (fragment.isBlank()) return ""
		return HtmlCompat.fromHtml(fragment, HtmlCompat.FROM_HTML_MODE_COMPACT)
			.toString()
			.replace('\u00A0', ' ')
			.replace(HTML_TRAILING_SPACES_REGEX, "\n")
			.replace(HTML_MULTI_NEWLINE_REGEX, "\n\n")
			.trim()
	}

	private fun resolveAssetUrl(src: String, zipPath: String?, entryDir: String?): String? {
		if (src.startsWith("http://", ignoreCase = true) || src.startsWith("https://", ignoreCase = true)) {
			return src
		}
		if (zipPath == null) return null
		val segments = ArrayList<String>()
		if (!entryDir.isNullOrEmpty() && !src.startsWith('/')) {
			segments.addAll(entryDir.split('/'))
		}
		src.substringBefore('#').trimStart('/').split('/').forEach { part ->
			when (part) {
				"", "." -> Unit
				".." -> segments.removeLastOrNull()
				else -> segments.add(part)
			}
		}
		val resolvedPath = segments.joinToString("/")
		return if (resolvedPath.isNotEmpty()) "file+zip://$zipPath#$resolvedPath" else null
	}

	private fun stateHasChapterAfter(pages: List<ReaderPage>, index: Int): Boolean {
		val currentId = pages.getOrNull(index)?.chapterId ?: return false
		return pages.drop(index + 1).any { it.chapterId != currentId }
	}

	private fun chapterDisplayName(chapter: MangaChapter): String =
		chapter.getLocalizedTitle(context.resources).ifBlank {
			chapter.title?.takeIf { it.isNotBlank() } ?: "Chapter ${chapter.number.toInt()}"
		}

	private companion object {
		const val DEFAULT_WARMTH_LEVEL = 0.45f
		const val WARMTH_SYNC_THRESHOLD = 0.05f
		val SAVE_TITLE_STRIP_REGEX = Regex("[^A-Za-z0-9._ -]")
		val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")
		val HTML_COMMENT_REGEX = Regex("(?is)<!--.*?-->")
		val HTML_STRIP_HEAD_REGEX = Regex("(?is)<(head|style|script|title)[^>]*>.*?</\\1>")
		val HTML_BODY_REGEX = Regex("(?is)<body[^>]*>(.*?)</body>")
		val HTML_BLOCK_PATTERN = Regex(
			"(?is)<(h[1-6]|p|blockquote|li|pre|div)[^>]*>(.*?)</\\1>|<hr[^>]*/?>|<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>|<image[^>]+(?:xlink:href|href)\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>",
		)
		val HTML_NESTED_IMG_REGEX = Regex("(?is)<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']")
		val PARAGRAPH_SPLIT_REGEX = Regex("\\n{2,}")
		val HTML_TRAILING_SPACES_REGEX = Regex("[ \t]+\\n")
		val HTML_MULTI_NEWLINE_REGEX = Regex("\\n{3,}")
	}
}
