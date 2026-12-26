package org.nemuri.app.ui.details

import androidx.compose.runtime.Immutable
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.CharacterCodexAnswer
import org.koitharu.kotatsu.ai.domain.CodexContextSlice
import org.koitharu.kotatsu.ai.domain.RecapDepth
import org.koitharu.kotatsu.ai.domain.StoryResonanceResult
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.model.MangaHistory
import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.core.prefs.DetailsUiMode
import org.koitharu.kotatsu.core.prefs.DuplicateWinnerStrategy
import org.koitharu.kotatsu.core.prefs.TriStateOption
import org.koitharu.kotatsu.details.data.MangaDetails
import org.koitharu.kotatsu.favourites.domain.MangaDuplicate
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo

@Immutable
data class BranchOption(
	val branch: String?,
	val label: String,
	val chaptersCount: Int,
)

@Immutable
data class ChapterRowItem(
	val chapter: MangaChapter,
	val title: String,
	val subtitle: String,
	val isDownloaded: Boolean,
	val isCurrent: Boolean,
	val isRead: Boolean,
	val isNew: Boolean,
	val isBookmarked: Boolean,
)

@Immutable
data class PendingDuplicatePrompt(
	val incoming: Manga,
	val targetCategory: FavouriteCategory,
	val duplicates: List<MangaDuplicate>,
	val incomingChaptersCount: Int?,
	val migrateProgressOnReplace: Boolean = true,
)

@Immutable
data class MangaTitleStats(
	val isLoading: Boolean = false,
	val totalDurationMs: Long = 0L,
	val totalPages: Int = 0,
	val totalChapters: Int = 0,
	val activeDays: Int = 0,
	val firstReadAt: Long = 0L,
	val recentDailyPages: List<Pair<Long, Int>> = emptyList(),
)

@Immutable
data class DetailsResonanceModalState(
	val isLoading: Boolean = false,
	val result: StoryResonanceResult? = null,
)

@Immutable
data class DetailsCodexModalState(
	val isLoading: Boolean = false,
	val context: CodexContextSlice? = null,
	val answer: CharacterCodexAnswer? = null,
)

@Immutable
data class MangaDetailsUiState(
	val mangaId: Long = 0L,
	val manga: Manga? = null,
	val details: MangaDetails? = null,
	val title: String = "",
	val altTitle: String? = null,
	val coverUrl: String? = null,
	val backdropUrl: String? = null,
	val sourceTitle: String = "",
	val authorsLabel: String = "",
	val statusLabel: String = "",
	val formatBadge: String? = null,
	val ratingLabel: String? = null,
	val descriptionText: String = "",
	val publicUrl: String = "",
	val isLocalOnly: Boolean = false,
	val isNovel: Boolean = false,
	val isInLibrary: Boolean = false,
	val memberCategoryIds: Set<Long> = emptySet(),
	val allCategories: List<FavouriteCategory> = emptyList(),
	val history: MangaHistory? = null,
	val progressPercent: Float = 0f,
	val primaryActionLabel: String = "Start Reading",
	val primaryChapterId: Long? = null,
	val newChaptersCount: Int = 0,
	val branches: List<BranchOption> = emptyList(),
	val selectedBranch: String? = null,
	val totalBranchChapters: Int = 0,
	val downloadedCount: Int = 0,
	val chapters: List<ChapterRowItem> = emptyList(),
	val chapterQuery: String = "",
	val chaptersSortOrder: ChaptersSortOrder = ChaptersSortOrder.SOURCE,
	val isReversed: Boolean = false,
	val downloadedOnly: Boolean = false,
	val selectedChapterIds: Set<Long> = emptySet(),
	val relatedManga: List<Manga> = emptyList(),
	val isLoading: Boolean = true,
	val isRefreshing: Boolean = false,
	val errorMessage: String? = null,
	val pendingCloudFlare: CloudFlareProtectedException? = null,
	val pendingInteractive: InteractiveActionRequiredException? = null,
	val pendingDuplicatePrompt: PendingDuplicatePrompt? = null,
	val isReplacingDuplicate: Boolean = false,
	val titleStats: MangaTitleStats = MangaTitleStats(),
	val aiRecap: MangaAiRecapEntity? = null,
	val isGeneratingRecap: Boolean = false,
	val isRecapReady: Boolean = false,
	val isRecapCachedInstant: Boolean = false,
	val isRecapCardEnabled: Boolean = true,
	val isResonanceEnabled: Boolean = true,
	val isCharacterCodexEnabled: Boolean = true,
	val aiModeLabel: String = "Auto",
	val activeAiEngineLabel: String = "Auto",
	val recapEngineBadgeLabel: String = "Auto",
	val recapDepth: RecapDepth = RecapDepth.DETAILED,
	val translatedSynopsis: String? = null,
	val isTranslatingSynopsis: Boolean = false,
	val showTranslatedSynopsis: Boolean = false,
	val isIncognitoActive: Boolean = false,
	val isSessionIncognito: Boolean = false,
	val incognitoForNsfw: TriStateOption = TriStateOption.ASK,
	val isAdultTitle: Boolean = false,
	val duplicateWinnerStrategy: DuplicateWinnerStrategy = DuplicateWinnerStrategy.MOST_CHAPTERS,
	val detailsUiMode: DetailsUiMode = DetailsUiMode.COMPACT,
	val quickScrollButtonsEnabled: Boolean = false,
	val isFavouritesQuickAddEnabled: Boolean = false,
	val connectedTrackers: List<ScrobblerService> = emptyList(),
	val linkedTrackers: List<ScrobblingInfo> = emptyList(),
	val isSyncingTrackers: Boolean = false,
	val currentChapterPosition: Int = 0,
	val unreadChaptersCount: Int = 0,
	val primaryChapterShortLabel: String? = null,
	val hasCustomCoverOverride: Boolean = false,
	val altTitleEntries: List<MangaAltTitleItem> = emptyList(),
	val hasCustomTitleOverride: Boolean = false,
	val originalSourceTitle: String = "",
	val isFetchingAliases: Boolean = false,
)

@Immutable
data class MangaAltTitleItem(
	val title: String,
	val normalizedSlug: String,
	val language: String,
	val origin: String,
)
