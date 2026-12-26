package org.nemuri.app.reader

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Immutable
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.CharacterCodexAnswer
import org.koitharu.kotatsu.ai.domain.CodexContextSlice
import org.koitharu.kotatsu.ai.domain.FullPageOcrResult
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.SpotOcrTranslation
import org.koitharu.kotatsu.bookmarks.domain.Bookmark
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.prefs.ReaderScrubberEdge
import org.koitharu.kotatsu.core.prefs.ReaderTapZoneMode
import org.koitharu.kotatsu.core.prefs.SelectionMenuStyle
import org.koitharu.kotatsu.details.data.MangaDetails
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.NeuralModelDownloadState
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import org.nemuri.app.core.os.HapticStrength
import org.nemuri.app.ui.settings.NeuralModelUiItem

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
	val hasPerMangaColorFilter: Boolean = false,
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
