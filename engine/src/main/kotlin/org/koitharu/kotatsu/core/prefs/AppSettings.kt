package org.koitharu.kotatsu.core.prefs

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import androidx.annotation.FloatRange
import androidx.annotation.IntRange
import androidx.appcompat.app.AppCompatDelegate
import androidx.collection.ArraySet
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import androidx.documentfile.provider.DocumentFile
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.kanade.tachiyomi.util.lang.Hash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.koitharu.kotatsu.mihon.model.ExternalRepoInfo
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionInstallMode
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreRegistryState
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.ContentWarning
import org.koitharu.kotatsu.core.model.ZoomMode
import org.koitharu.kotatsu.core.network.DoHProvider
import org.koitharu.kotatsu.core.prefs.DetailsUiMode.COMPACT
import org.koitharu.kotatsu.core.util.ext.connectivityManager
import org.koitharu.kotatsu.core.util.ext.getEnumValue
import org.koitharu.kotatsu.core.util.ext.observeChanges
import org.koitharu.kotatsu.core.util.ext.putAll
import org.koitharu.kotatsu.core.util.ext.putEnumValue
import org.koitharu.kotatsu.core.util.ext.takeIfReadable
import org.koitharu.kotatsu.core.util.ext.toUriOrNull
import org.koitharu.kotatsu.explore.data.SourcesSortOrder
import org.koitharu.kotatsu.favourites.domain.model.CategoriesOrder
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.parsers.model.SortOrder
import org.nemuri.app.core.os.HapticStrength
import org.nemuri.app.core.os.NemuriHaptics
import org.koitharu.kotatsu.parsers.util.find
import org.koitharu.kotatsu.parsers.util.mapNotNullToSet
import org.koitharu.kotatsu.parsers.util.mapToSet
import org.koitharu.kotatsu.parsers.util.nullIfEmpty
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import java.io.File
import java.net.Proxy
import java.util.UUID
import java.util.EnumSet
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppSettings @Inject constructor(@ApplicationContext context: Context) {

	private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
	private val secretStore = CredentialSecretStore(context)
	private val secretChanges = MutableSharedFlow<String>(extraBufferCapacity = 16)
	private val json = Json { ignoreUnknownKeys = true }
	private val onboardingInstallIdFile = File(context.noBackupFilesDir, "onboarding_install_id")
	private val connectivityManager = context.connectivityManager
	private val mangaListBadgesDefault = ArraySet(context.resources.getStringArray(R.array.values_list_badges_default))

	init {
		// Checked before the one-time flags below get written: true when the app was used before this start.
		val isUpdate = prefs.contains(KEY_PRELOAD_POLICIES_RESET) || prefs.contains(KEY_NAV_PINNED_RESET)
		// One-time: quick add became opt-in, so it goes off for everyone, with a note in favourites for updaters.
		if (!prefs.getBoolean(KEY_FAVOURITES_QUICK_ADD_RESET, false)) {
			prefs.edit {
				putBoolean(KEY_FAVOURITES_QUICK_ADD, false)
				putBoolean(KEY_FAVOURITES_QUICK_ADD_RESET, true)
			}
			if (!isUpdate) {
				closeTip(TIP_QUICK_ADD)
			}
		}
		if (!prefs.getBoolean(KEY_PRELOAD_POLICIES_RESET, false)) {
			prefs.edit {
				putString(KEY_PREFETCH_CONTENT, "1")
				putBoolean(KEY_PRELOAD_POLICIES_RESET, true)
			}
		}
		// One-time: turn "Pin navigation UI" on for everyone updating; user can turn it off afterwards.
		if (!prefs.getBoolean(KEY_NAV_PINNED_RESET, false)) {
			prefs.edit {
				putBoolean(KEY_NAV_PINNED, true)
				putBoolean(KEY_NAV_PINNED_RESET, true)
			}
		}
		// One-time: the settings screen used to show every suggestion type off, so many ended up off.
		if (!prefs.getBoolean(KEY_SEARCH_SUGGESTIONS_RESET, false)) {
			prefs.edit {
				remove(KEY_SEARCH_SUGGESTION_TYPES)
				putBoolean(KEY_SEARCH_SUGGESTIONS_RESET, true)
			}
		}
		if (prefs.getString(KEY_DOH, null) == DoHProvider.MULLVAD.name) {
			prefs.edit {
				putString(KEY_DOH, DoHProvider.QUAD9.name)
			}
		}
		secretStore.migrateFromPlaintext(prefs, KEY_PROXY_PASSWORD, SECRET_PROXY_PASSWORD, trimValue = false)
		secretStore.migrateFromPlaintext(prefs, KEY_DISCORD_TOKEN, SECRET_DISCORD_TOKEN, trimValue = true)
	}
	private val onboardingInstallId by lazy {
		runCatching {
			onboardingInstallIdFile.parentFile?.mkdirs()
			if (onboardingInstallIdFile.exists()) {
				onboardingInstallIdFile.readText().trim().ifBlank { throw IllegalStateException() }
			} else {
				val value = UUID.randomUUID().toString()
				onboardingInstallIdFile.writeText(value)
				value
			}
		}.getOrElse {
			UUID.randomUUID().toString()
		}
	}

	var listMode: ListMode
		get() = prefs.getEnumValue(KEY_LIST_MODE, ListMode.GRID)
		set(value) = prefs.edit { putEnumValue(KEY_LIST_MODE, value) }

	val theme: Int
		get() = prefs.getString(KEY_THEME, null)?.toIntOrNull()
			?: AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM

	fun setTheme(mode: Int) = prefs.edit {
		putString(KEY_THEME, mode.toString())
	}

	val colorScheme: ColorScheme
		get() = prefs.getEnumValue(KEY_COLOR_THEME, ColorScheme.default)

	fun setColorScheme(value: ColorScheme) = prefs.edit {
		putEnumValue(KEY_COLOR_THEME, value)
	}

	val isAmoledTheme: Boolean
		get() = prefs.getBoolean(KEY_THEME_AMOLED, false)

	fun setAmoledTheme(enabled: Boolean) = prefs.edit {
		putBoolean(KEY_THEME_AMOLED, enabled)
	}

	val isStatusBarHidden: Boolean
		get() = prefs.getBoolean(KEY_HIDE_STATUS_BAR, false)

	val hasOnboardingDecisionRecorded: Boolean
		get() = prefs.contains(KEY_ONBOARDING_COMPLETED)

	var isOnboardingCompleted: Boolean
		get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
			&& prefs.getString(KEY_ONBOARDING_INSTALL_ID, null) == onboardingInstallId
		set(value) = prefs.edit {
			putBoolean(KEY_ONBOARDING_COMPLETED, value)
			if (value) {
				putString(KEY_ONBOARDING_INSTALL_ID, onboardingInstallId)
			} else {
				remove(KEY_ONBOARDING_INSTALL_ID)
			}
		}

	var readerPagesGridColumns: Int
		get() = prefs.getInt(KEY_READER_PAGES_COLUMNS, 3).coerceIn(2, 6)
		set(value) = prefs.edit { putInt(KEY_READER_PAGES_COLUMNS, value.coerceIn(2, 6)) }

	/** 0 means match Library grid columns; 2..6 overrides Feed Gallery & For You columns. */
	var feedGridColumnsOverride: Int
		get() = prefs.getInt(KEY_FEED_GRID_COLUMNS_OVERRIDE, 0).let { if (it in 2..6) it else 0 }
		set(value) = prefs.edit { putInt(KEY_FEED_GRID_COLUMNS_OVERRIDE, if (value in 2..6) value else 0) }

	var isFastScrollEnabled: Boolean
		get() = prefs.getBoolean(KEY_LIST_FAST_SCROLL, true)
		set(value) = prefs.edit { putBoolean(KEY_LIST_FAST_SCROLL, value) }

	var isFastScrollLeftHanded: Boolean
		get() = prefs.getBoolean(KEY_LIST_FAST_SCROLL_LEFT, false)
		set(value) = prefs.edit { putBoolean(KEY_LIST_FAST_SCROLL_LEFT, value) }

	var quickScrollButtonsMode: QuickScrollButtonsMode
		get() = QuickScrollButtonsMode.fromKey(prefs.getString(KEY_QUICK_SCROLL_BUTTONS, null))
		set(value) = prefs.edit { putString(KEY_QUICK_SCROLL_BUTTONS, value.key) }

	var isLastPositionPillEnabled: Boolean
		get() = prefs.getBoolean(KEY_LAST_POSITION_PILL, true)
		set(value) = prefs.edit { putBoolean(KEY_LAST_POSITION_PILL, value) }

	var mainNavItems: List<NavItem>
		get() {
			val raw = prefs.getString(KEY_NAV_MAIN, null)?.split(',')
			val items = if (raw.isNullOrEmpty()) {
				listOf(NavItem.FAVORITES, NavItem.FEED, NavItem.HISTORY, NavItem.EXPLORE)
			} else {
				raw.mapNotNull { x -> NavItem.entries.find(x) }.ifEmpty { listOf(NavItem.EXPLORE) }
			}
			return items.take(6) // MainNavigationDelegate.MAX_ITEM_COUNT
		}
		set(value) {
			prefs.edit {
				putString(KEY_NAV_MAIN, value.joinToString(",") { it.name })
			}
		}

	val isNavLabelsVisible: Boolean
		get() = prefs.getBoolean(KEY_NAV_LABELS, true)

	val isNavBarPinned: Boolean
		get() = prefs.getBoolean(KEY_NAV_PINNED, true)

	val isBarBlurEnabled: Boolean
		get() = prefs.getBoolean(KEY_BAR_BLUR, true)

	var isLegacyNavigationBar: Boolean
		get() = prefs.getBoolean(KEY_NAV_LEGACY, false)
		set(value) = prefs.edit { putBoolean(KEY_NAV_LEGACY, value) }

	var selectionMenuStyle: SelectionMenuStyle
		get() = SelectionMenuStyle.fromKey(prefs.getString(KEY_SELECTION_MENU_STYLE, null))
		set(value) = prefs.edit { putString(KEY_SELECTION_MENU_STYLE, value.key) }

	var readerScrubberEdge: ReaderScrubberEdge
		get() = ReaderScrubberEdge.fromKey(prefs.getString(KEY_READER_SCRUBBER_EDGE, null))
		set(value) = prefs.edit { putString(KEY_READER_SCRUBBER_EDGE, value.key) }

	val isMainFabEnabled: Boolean
		get() = prefs.getBoolean(KEY_MAIN_FAB, true)

	/**
	 * Version name of the app update whose home screen prompt was dismissed. Stored rather than a
	 * plain flag so a newer release brings the prompt back on its own.
	 */
	var dismissedUpdateVersion: String?
		get() = prefs.getString(KEY_UPDATE_PROMPT_DISMISSED, null)
		set(value) = prefs.edit { putString(KEY_UPDATE_PROMPT_DISMISSED, value) }

	var gridSize: Int
		get() = prefs.getInt(KEY_GRID_SIZE, 100)
		set(value) = prefs.edit { putInt(KEY_GRID_SIZE, value) }

	var mangaCardStyle: MangaCardStyle
		get() {
			val raw = prefs.getString(KEY_MANGA_CARD_STYLE, null)
			if (raw != null) return MangaCardStyle.fromKey(raw)
			return if (isTitleOverCover) MangaCardStyle.COMPACT else MangaCardStyle.COMFORTABLE
		}
		set(value) = prefs.edit {
			putString(KEY_MANGA_CARD_STYLE, value.key)
			putBoolean(KEY_TITLE_OVER_COVER, value == MangaCardStyle.COMPACT)
		}

	var gridColumnsPortrait: Int
		get() {
			if (prefs.contains(KEY_GRID_COLUMNS_PORTRAIT)) {
				return prefs.getInt(KEY_GRID_COLUMNS_PORTRAIT, 3).coerceIn(2, 6)
			}
			val fallback = when {
				gridSize <= 75 -> 4
				gridSize >= 125 -> 2
				else -> 3
			}
			return fallback.coerceIn(2, 6)
		}
		set(value) = prefs.edit { putInt(KEY_GRID_COLUMNS_PORTRAIT, value.coerceIn(2, 6)) }

	var gridColumnsLandscape: Int
		get() = prefs.getInt(KEY_GRID_COLUMNS_LANDSCAPE, 5).coerceIn(4, 9)
		set(value) = prefs.edit { putInt(KEY_GRID_COLUMNS_LANDSCAPE, value.coerceIn(4, 9)) }

	var cardCornerRadiusDp: Int
		get() = prefs.getInt(KEY_CARD_CORNER_RADIUS_DP, 14).coerceIn(0, 24)
		set(value) = prefs.edit { putInt(KEY_CARD_CORNER_RADIUS_DP, value.coerceIn(0, 24)) }

	var gridGutterDensity: GridGutterDensity
		get() = GridGutterDensity.fromKey(prefs.getString(KEY_GRID_GUTTER_DENSITY, null))
		set(value) = prefs.edit {
			putString(KEY_GRID_GUTTER_DENSITY, value.key)
			putBoolean(KEY_GRID_SPACING_INCREASED, value == GridGutterDensity.RELAXED)
		}

	var coverAspectRatio: CoverAspectRatio
		get() = CoverAspectRatio.fromKey(prefs.getString(KEY_COVER_ASPECT_RATIO, null))
		set(value) = prefs.edit { putString(KEY_COVER_ASPECT_RATIO, value.key) }

	var showUnreadBadge: Boolean
		get() = prefs.getBoolean(KEY_BADGE_UNREAD, true)
		set(value) = prefs.edit { putBoolean(KEY_BADGE_UNREAD, value) }

	var showDownloadedBadge: Boolean
		get() = prefs.getBoolean(KEY_BADGE_DOWNLOADED, true)
		set(value) = prefs.edit { putBoolean(KEY_BADGE_DOWNLOADED, value) }

	var showSourceBadge: Boolean
		get() = prefs.getBoolean(KEY_BADGE_SOURCE, true)
		set(value) = prefs.edit { putBoolean(KEY_BADGE_SOURCE, value) }

	var showBottomProgressBar: Boolean
		get() = prefs.getBoolean(KEY_BADGE_PROGRESS_BAR, true)
		set(value) = prefs.edit { putBoolean(KEY_BADGE_PROGRESS_BAR, value) }

	var isNavBarCompact: Boolean
		get() = prefs.getBoolean(KEY_NAV_COMPACT_HEIGHT, false)
		set(value) = prefs.edit { putBoolean(KEY_NAV_COMPACT_HEIGHT, value) }

	var navLabelVisibility: NavLabelVisibility
		get() {
			val raw = prefs.getString(KEY_NAV_LABEL_VISIBILITY, null)
			if (raw != null) return NavLabelVisibility.fromKey(raw)
			return if (isNavLabelsVisible) NavLabelVisibility.ALWAYS else NavLabelVisibility.HIDDEN
		}
		set(value) = prefs.edit {
			putString(KEY_NAV_LABEL_VISIBILITY, value.key)
			putBoolean(KEY_NAV_LABELS, value != NavLabelVisibility.HIDDEN)
		}

	var isSwipeActionsEnabled: Boolean
		get() = prefs.getBoolean(KEY_SWIPE_ACTIONS_ENABLED, true)
		set(value) = prefs.edit { putBoolean(KEY_SWIPE_ACTIONS_ENABLED, value) }

	// Global UI scale as a percent (85 = smaller, 100 = default, 115 = larger). Applied by overriding
	// densityDpi in BaseActivity.attachBaseContext, so it scales everything. It sits on top of the
	// automatic per-screen baseline there, so 100 means "the reference look" on every device.
	var uiScalePercent: Int
		get() = prefs.getInt(KEY_UI_SCALE, 100)
		set(value) = prefs.edit { putInt(KEY_UI_SCALE, value) }

	var isTitleOverCover: Boolean
		get() = prefs.getBoolean(KEY_TITLE_OVER_COVER, true)
		set(value) = prefs.edit { putBoolean(KEY_TITLE_OVER_COVER, value) }

	var isTitleTapToReadEnabled: Boolean
		get() = prefs.getBoolean(KEY_TITLE_TAP_TO_READ, false)
		set(value) = prefs.edit { putBoolean(KEY_TITLE_TAP_TO_READ, value) }

	var isListCheckpointEnabled: Boolean
		get() = prefs.getBoolean(KEY_LIST_CHECKPOINT, true)
		set(value) = prefs.edit { putBoolean(KEY_LIST_CHECKPOINT, value) }

	/** Opaque record of where the user was in the list identified by [scope]. */
	fun getListCheckpoint(scope: String): String? {
		val key = KEY_LIST_CHECKPOINT + '_' + scope
		return try {
			prefs.getString(key, null)
		} catch (e: ClassCastException) {
			// An earlier build stored a bare manga id under this key - drop it and start over.
			prefs.edit { remove(key) }
			null
		}
	}

	fun setListCheckpoint(scope: String, value: String) {
		prefs.edit { putString(KEY_LIST_CHECKPOINT + '_' + scope, value) }
	}

	var isDuplicateCheckEnabled: Boolean
		get() = prefs.getBoolean(KEY_CHECK_DUPLICATES, true)
		set(value) = prefs.edit { putBoolean(KEY_CHECK_DUPLICATES, value) }

	/** Whether replacing a duplicate carries reading progress, bookmarks and trackers over. */
	var isDuplicateProgressMigrated: Boolean
		get() = prefs.getBoolean(KEY_MIGRATE_DUPLICATE_PROGRESS, true)
		set(value) = prefs.edit { putBoolean(KEY_MIGRATE_DUPLICATE_PROGRESS, value) }

	var duplicateWinnerStrategy: DuplicateWinnerStrategy
		get() = DuplicateWinnerStrategy.fromKey(prefs.getString(KEY_DUPLICATE_WINNER_STRATEGY, null))
		set(value) = prefs.edit { putString(KEY_DUPLICATE_WINNER_STRATEGY, value.key) }

	var ignoredDuplicatePairs: Set<String>
		get() = prefs.getStringSet(KEY_IGNORED_DUPLICATE_PAIRS, emptySet()).orEmpty()
			.mapToSet { it.replace('_', ':') }
		set(value) = prefs.edit { putStringSet(KEY_IGNORED_DUPLICATE_PAIRS, value.mapToSet { it.replace('_', ':') }) }

	fun ignoreDuplicatePair(idA: Long, idB: Long) {
		if (idA == 0L || idB == 0L || idA == idB) return
		val key = "${minOf(idA, idB)}:${maxOf(idA, idB)}"
		ignoredDuplicatePairs = ignoredDuplicatePairs + key
	}

	fun unignoreDuplicatePair(idA: Long, idB: Long) {
		if (idA == 0L || idB == 0L || idA == idB) return
		val key = "${minOf(idA, idB)}:${maxOf(idA, idB)}"
		ignoredDuplicatePairs = ignoredDuplicatePairs - key
	}

	fun isDuplicatePairIgnored(idA: Long, idB: Long): Boolean {
		if (idA == 0L || idB == 0L || idA == idB) return false
		val key = "${minOf(idA, idB)}:${maxOf(idA, idB)}"
		return key in ignoredDuplicatePairs
	}

	fun clearIgnoredDuplicatePairs() {
		prefs.edit { remove(KEY_IGNORED_DUPLICATE_PAIRS) }
	}

	var migrationTargetOrder: List<String>
		get() = prefs.getString(KEY_MIGRATION_TARGET_ORDER, "")
			.orEmpty()
			.split(',')
			.map { it.trim() }
			.filter { it.isNotEmpty() }
		set(value) = prefs.edit {
			putString(KEY_MIGRATION_TARGET_ORDER, value.distinct().joinToString(","))
		}

	var isGridSpacingIncreased: Boolean
		get() = prefs.getBoolean(KEY_GRID_SPACING_INCREASED, false)
		set(value) = prefs.edit { putBoolean(KEY_GRID_SPACING_INCREASED, value) }

	var gridSizePages: Int
		get() = prefs.getInt(KEY_GRID_SIZE_PAGES, 100)
		set(value) = prefs.edit { putInt(KEY_GRID_SIZE_PAGES, value) }

	val isQuickFilterEnabled: Boolean
		get() = prefs.getBoolean(KEY_QUICK_FILTER, true)

	val isBackdropEnabled: Boolean
		get() = prefs.getBoolean(KEY_DETAILS_BACKDROP, true)

	var backdropBlurAmount: Int
		get() {
			val raw = prefs.getInt(KEY_DETAILS_BACKDROP_BLUR_AMOUNT, 2)
			return when {
				raw <= 0 -> 0
				raw == 1 -> 1
				else -> 2
			}
		}
		set(value) = prefs.edit { putInt(KEY_DETAILS_BACKDROP_BLUR_AMOUNT, value) }

	var historyListMode: ListMode
		get() = prefs.getEnumValue(KEY_LIST_MODE_HISTORY, listMode)
		set(value) = prefs.edit { putEnumValue(KEY_LIST_MODE_HISTORY, value) }

	var suggestionsListMode: ListMode
		get() = prefs.getEnumValue(KEY_LIST_MODE_SUGGESTIONS, listMode)
		set(value) = prefs.edit { putEnumValue(KEY_LIST_MODE_SUGGESTIONS, value) }

	var favoritesListMode: ListMode
		get() = prefs.getEnumValue(KEY_LIST_MODE_FAVORITES, listMode)
		set(value) = prefs.edit { putEnumValue(KEY_LIST_MODE_FAVORITES, value) }

	/**
	 * The most adult [ContentWarning] whose extensions are shown: all of them, up to Mixed, or SFW only.
	 * Falls back to the old single "Disable NSFW" switch, which meant SFW only.
	 */
	var contentFilter: ContentWarning
		get() = prefs.getString(KEY_CONTENT_FILTER, null)?.let { x -> ContentWarning.entries.find { it.name == x } }
			?: if (prefs.getBoolean(KEY_DISABLE_NSFW_LEGACY, false)) ContentWarning.SAFE else ContentWarning.NSFW
		set(value) = prefs.edit {
			putString(KEY_CONTENT_FILTER, value.name)
			remove(KEY_DISABLE_NSFW_LEGACY)
		}

	/** Adult manga are hidden wherever 18+ extensions are. */
	val isNsfwContentDisabled: Boolean
		get() = contentFilter < ContentWarning.NSFW

	var appLocales: LocaleListCompat
		get() {
			val raw = prefs.getString(KEY_APP_LOCALE, null)
			return LocaleListCompat.forLanguageTags(raw)
		}
		set(value) {
			prefs.edit {
				putString(KEY_APP_LOCALE, value.toLanguageTags())
			}
		}

	var isReaderDoubleOnLandscape: Boolean
		get() = prefs.getBoolean(KEY_READER_DOUBLE_PAGES, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_DOUBLE_PAGES, value) }

	var isReaderDoubleOnFoldable: Boolean
		get() = prefs.getBoolean(KEY_READER_DOUBLE_FOLDABLE, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_DOUBLE_FOLDABLE, value) }

	var isReaderDoubleShiftCover: Boolean
		get() = prefs.getBoolean(KEY_READER_DOUBLE_SHIFT_COVER, false)
		set(value) = prefs.edit { putBoolean(KEY_READER_DOUBLE_SHIFT_COVER, value) }

	@get:FloatRange(0.0, 1.0)
	var readerDoublePagesSensitivity: Float
		get() = prefs.getFloat(KEY_READER_DOUBLE_PAGES_SENSITIVITY, 0.5f)
		set(@FloatRange(0.0, 1.0) value) = prefs.edit { putFloat(KEY_READER_DOUBLE_PAGES_SENSITIVITY, value) }

	val readerScreenOrientation: Int
		get() = prefs.getString(KEY_READER_ORIENTATION, null)?.toIntOrNull()
			?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

	val isReaderVolumeButtonsEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_VOLUME_BUTTONS, false)

	var epubFontSize: Int
		get() = prefs.getInt(KEY_EPUB_FONT_SIZE, 100)
		set(value) = prefs.edit { putInt(KEY_EPUB_FONT_SIZE, value.coerceIn(50, 200)) }

	var epubFontFamily: String
		get() = prefs.getString(KEY_EPUB_FONT_FAMILY, "serif") ?: "serif"
		set(value) = prefs.edit { putString(KEY_EPUB_FONT_FAMILY, value) }

	var epubLineHeight: Int
		get() = prefs.getInt(KEY_EPUB_LINE_HEIGHT, 160)
		set(value) = prefs.edit { putInt(KEY_EPUB_LINE_HEIGHT, value.coerceIn(100, 240)) }

	var epubParagraphSpacing: Int
		get() = prefs.getInt(KEY_EPUB_PARAGRAPH_SPACING, 0)
		set(value) = prefs.edit { putInt(KEY_EPUB_PARAGRAPH_SPACING, value.coerceIn(-32, 48)) }

	var epubHorizontalPadding: Int
		get() = prefs.getInt(KEY_EPUB_HORIZONTAL_PADDING, 20)
		set(value) = prefs.edit { putInt(KEY_EPUB_HORIZONTAL_PADDING, value.coerceIn(0, 64)) }

	var epubVerticalPadding: Int
		get() = prefs.getInt(KEY_EPUB_VERTICAL_PADDING, 112).coerceIn(0, 112)
		set(value) = prefs.edit { putInt(KEY_EPUB_VERTICAL_PADDING, value.coerceIn(0, 112)) }

	var epubTextAlign: String
		get() = prefs.getString(KEY_EPUB_TEXT_ALIGN, "justify") ?: "justify"
		set(value) = prefs.edit { putString(KEY_EPUB_TEXT_ALIGN, value) }

	/**
	 * Novel page turning: "scroll" or "paged". Reading direction is a separate axis
	 * ([isEpubRtl]) so RTL works in scroll mode too.
	 */
	var epubReadingMode: String
		get() = if (rawEpubReadingMode.startsWith("paged")) "paged" else "scroll"
		set(value) = prefs.edit { putString(KEY_EPUB_READING_MODE, value) }

	/**
	 * Right-to-left reading. Defaults from the legacy combined "paged_rtl" value, so books already
	 * set to RTL paged stay RTL without a migration pass.
	 */
	var isEpubRtl: Boolean
		get() = prefs.getBoolean(KEY_EPUB_RTL, rawEpubReadingMode == "paged_rtl")
		set(value) = prefs.edit { putBoolean(KEY_EPUB_RTL, value) }

	private val rawEpubReadingMode: String
		get() = prefs.getString(KEY_EPUB_READING_MODE, "scroll") ?: "scroll"

	/** Speech rate for the novel text-to-speech, 0.25f..3f where 1f is the engine default. */
	var epubTtsSpeed: Float
		get() = prefs.getFloat(KEY_EPUB_TTS_SPEED, 1f).coerceIn(0.25f, 3f)
		set(value) = prefs.edit { putFloat(KEY_EPUB_TTS_SPEED, value) }

	/** Pitch for the novel text-to-speech, 0.5f..2f where 1f is the engine default. */
	var epubTtsPitch: Float
		get() = prefs.getFloat(KEY_EPUB_TTS_PITCH, 1f).coerceIn(0.5f, 2f)
		set(value) = prefs.edit { putFloat(KEY_EPUB_TTS_PITCH, value) }

	/**
	 * Which of the offered voices is selected, as an index rather than a name: the offer is the best
	 * few voices of whatever language is being read, so the same slot keeps working in every book.
	 */
	var epubTtsVoiceIndex: Int
		get() = prefs.getInt(KEY_EPUB_TTS_VOICE, 0)
		set(value) = prefs.edit { putInt(KEY_EPUB_TTS_VOICE, value) }

	/**
	 * Engine voice names the user linked to the voice slots, kept per spoken language (an English
	 * voice can't read a Japanese novel). A blank entry leaves that slot on the automatic pick.
	 */
	fun getTtsSlotVoices(language: String): List<String> =
		prefs.getString(KEY_EPUB_TTS_SLOT_VOICES + language, null)?.split(',').orEmpty()

	fun setTtsSlotVoice(language: String, slot: Int, voiceName: String?) {
		val names = getTtsSlotVoices(language).toMutableList()
		while (names.size <= slot) names += ""
		names[slot] = voiceName.orEmpty()
		prefs.edit { putString(KEY_EPUB_TTS_SLOT_VOICES + language, names.joinToString(",")) }
	}

	var isEpubPagedTapGesturesEnabled: Boolean
		get() = prefs.getBoolean(KEY_EPUB_PAGED_TAP_GESTURES, false)
		set(value) = prefs.edit { putBoolean(KEY_EPUB_PAGED_TAP_GESTURES, value) }

	var isEpubPublisherStyleEnabled: Boolean
		get() = prefs.getBoolean(KEY_EPUB_PUBLISHER_STYLE, false)
		set(value) = prefs.edit { putBoolean(KEY_EPUB_PUBLISHER_STYLE, value) }

	/** Explore puts the novel sources on the left (and opens there) instead of manga. */
	var isNovelTabFirst: Boolean
		get() = prefs.getBoolean(KEY_EXPLORE_NOVEL_TAB_FIRST, false)
		set(value) = prefs.edit { putBoolean(KEY_EXPLORE_NOVEL_TAB_FIRST, value) }

	/** Explore shows only its first tab's kind; the tab itself stays so the long-press menu is reachable. */
	var isExploreSingleKind: Boolean
		get() = prefs.getBoolean(KEY_EXPLORE_SINGLE_KIND, false)
		set(value) = prefs.edit { putBoolean(KEY_EXPLORE_SINGLE_KIND, value) }

	var isEpubBionicReadingEnabled: Boolean
		get() = prefs.getBoolean(KEY_EPUB_BIONIC_READING, false)
		set(value) = prefs.edit { putBoolean(KEY_EPUB_BIONIC_READING, value) }

	var isEpubChapterDividerEnabled: Boolean
		get() = prefs.getBoolean(KEY_EPUB_CHAPTER_DIVIDER, true)
		set(value) = prefs.edit { putBoolean(KEY_EPUB_CHAPTER_DIVIDER, value) }

	// "system" | "white" | "gray" | "black" | "custom" - page colors of the EPUB reader only
	var epubTheme: String
		get() = prefs.getString(KEY_EPUB_THEME, "system") ?: "system"
		set(value) = prefs.edit { putString(KEY_EPUB_THEME, value) }

	var epubCustomBackgroundColor: Int
		get() = prefs.getInt(KEY_EPUB_CUSTOM_BACKGROUND_COLOR, 0xFFFFFFFF.toInt())
		set(value) = prefs.edit { putInt(KEY_EPUB_CUSTOM_BACKGROUND_COLOR, value) }

	var epubCustomTextColor: Int
		get() = prefs.getInt(KEY_EPUB_CUSTOM_TEXT_COLOR, 0xFF1B1B1F.toInt())
		set(value) = prefs.edit { putInt(KEY_EPUB_CUSTOM_TEXT_COLOR, value) }

	var epubCustomHighlightColor: Int
		get() = prefs.getInt(KEY_EPUB_CUSTOM_HIGHLIGHT_COLOR, 0xFFFFD54F.toInt())
		set(value) = prefs.edit { putInt(KEY_EPUB_CUSTOM_HIGHLIGHT_COLOR, value) }

	var epubCustomFontName: String
		get() = prefs.getString(KEY_EPUB_CUSTOM_FONT_NAME, "").orEmpty()
		set(value) = prefs.edit { putString(KEY_EPUB_CUSTOM_FONT_NAME, value) }

	var epubCustomFontRevision: Int
		get() = prefs.getInt(KEY_EPUB_CUSTOM_FONT_REVISION, 0)
		set(value) = prefs.edit { putInt(KEY_EPUB_CUSTOM_FONT_REVISION, value) }

	/** Where the details screen's quick-add button puts a title; 0 until the user picks one. */
	var defaultFavouriteCategoryId: Long
		get() = prefs.getLong(KEY_FAVOURITES_DEFAULT_CATEGORY, 0L)
		set(value) = prefs.edit { putLong(KEY_FAVOURITES_DEFAULT_CATEGORY, value) }

	/** Off by default: turned on in the default category dialog (manage categories). Off = tap opens the picker. */
	var isFavouritesQuickAddEnabled: Boolean
		get() = prefs.getBoolean(KEY_FAVOURITES_QUICK_ADD, false)
		set(value) = prefs.edit { putBoolean(KEY_FAVOURITES_QUICK_ADD, value) }

	val isReaderRotateWideEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_ROTATE_WIDE, true)

	val isReaderRotateWideInverted: Boolean
		get() = prefs.getBoolean(KEY_READER_ROTATE_WIDE_INVERT, false)

	var isReaderWideSplit: Boolean
		get() = prefs.getBoolean(KEY_READER_WIDE_SPLIT, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_WIDE_SPLIT, value) }

	/** Wide pages open whole and only split from the reader's spread button. */
	var isReaderWideSplitManual: Boolean
		get() = prefs.getBoolean(KEY_READER_WIDE_SPLIT_MANUAL, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_WIDE_SPLIT_MANUAL, value) }

	var isReaderDoubleTapFill: Boolean
		get() = prefs.getBoolean(KEY_READER_DOUBLE_TAP_FILL, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_DOUBLE_TAP_FILL, value) }

	var isReaderSeamlessStitchEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_SEAMLESS_STITCH, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_SEAMLESS_STITCH, value) }

	var readerTapZoneMode: String
		get() = prefs.getString(KEY_READER_TAP_ZONE_MODE, ReaderTapZoneMode.DEFAULT.key)
			?: ReaderTapZoneMode.DEFAULT.key
		set(value) = prefs.edit { putString(KEY_READER_TAP_ZONE_MODE, value) }

	var isReaderZoomButtonsEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_ZOOM_BUTTONS, false)
		set(value) = prefs.edit { putBoolean(KEY_READER_ZOOM_BUTTONS, value) }

	var isSuggestionsPromptHandled: Boolean
		get() = prefs.getBoolean(KEY_SUGGESTIONS_PROMPT_HANDLED, false)
		set(value) = prefs.edit { putBoolean(KEY_SUGGESTIONS_PROMPT_HANDLED, value) }

	var dismissedUpdateId: Long
		get() = prefs.getLong(KEY_DISMISSED_UPDATE_ID, 0L)
		set(value) = prefs.edit { putLong(KEY_DISMISSED_UPDATE_ID, value) }

	var lastUpdateCheckAt: Long
		get() = prefs.getLong(KEY_LAST_UPDATE_CHECK_AT, 0L)
		set(value) = prefs.edit { putLong(KEY_LAST_UPDATE_CHECK_AT, value) }

	var visibleNavTabs: Set<String>
		get() {
			val raw = prefs.getString(KEY_VISIBLE_NAV_TABS, null)
			if (raw.isNullOrBlank()) return DEFAULT_VISIBLE_NAV_TABS
			val parsed = raw.split(',').map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
			return parsed.ifEmpty { DEFAULT_VISIBLE_NAV_TABS }
		}
		set(value) = prefs.edit {
			val sanitized = value.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
				.ifEmpty { setOf("LIBRARY") }
			putString(KEY_VISIBLE_NAV_TABS, sanitized.joinToString(","))
		}

	val isReaderControlAlwaysLTR: Boolean
		get() = prefs.getBoolean(KEY_READER_CONTROL_LTR, false)

	val isReaderNavigationInverted: Boolean
		get() = prefs.getBoolean(KEY_READER_NAVIGATION_INVERTED, false)

	val isReaderFullscreenEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_FULLSCREEN, true)

	val isReaderOptimizationEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_OPTIMIZE, false)

	val isReaderUpscaleEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_UPSCALE, false)

	var isChapterJumpDialogEnabled: Boolean
		get() = prefs.getBoolean(KEY_CHAPTER_JUMP_DIALOG, true)
		set(value) = prefs.edit { putBoolean(KEY_CHAPTER_JUMP_DIALOG, value) }

	/**
	 * The reader bottom bar layout: every control in the user's order, paired with whether it is
	 * shown. Hidden controls keep their slot so re-enabling one puts it back where it was.
	 * Serialized as a comma-separated list of names, hidden ones prefixed with '-'.
	 */
	var readerControlsLayout: List<Pair<ReaderControl, Boolean>>
		get() {
			val stored = prefs.getString(KEY_READER_CONTROLS, null)
				?.split(',')
				?.mapNotNull { token ->
					val name = token.trim()
					val control = ReaderControl.entries.find(name.removePrefix("-")) ?: return@mapNotNull null
					control to !name.startsWith('-')
				}
				?.distinctBy { it.first }
				.orEmpty()
			val base = stored.ifEmpty { legacyReaderControlsLayout() }
			// Controls introduced by a later version are appended, hidden.
			val known = base.mapToSet { it.first }
			return base + ReaderControl.entries.filterNot { it in known }.map { it to false }
		}
		set(value) = prefs.edit {
			putString(KEY_READER_CONTROLS, value.joinToString(",") { (c, isShown) -> if (isShown) c.name else "-${c.name}" })
		}

	/** Just the controls the bar renders, left to right. */
	val readerControls: List<ReaderControl>
		get() = readerControlsLayout.mapNotNull { (control, isShown) -> control.takeIf { isShown } }

	// Pre-ordering builds stored an unordered string set under a different key; read it once so an
	// update does not silently reset a customised bar.
	private fun legacyReaderControlsLayout(): List<Pair<ReaderControl, Boolean>> {
		val legacy = runCatching {
			prefs.getStringSet(KEY_READER_CONTROLS_LEGACY, null)
		}.getOrNull()
		val shown = if (legacy != null) {
			ReaderControl.entries.filter { it.name in legacy }
		} else {
			ReaderControl.DEFAULT
		}
		return shown.map { it to true }
	}

	val isOfflineCheckDisabled: Boolean
		get() = prefs.getBoolean(KEY_OFFLINE_DISABLED, false)

	var isAllFavouritesVisible: Boolean
		get() = prefs.getBoolean(KEY_ALL_FAVOURITES_VISIBLE, true)
		set(value) = prefs.edit { putBoolean(KEY_ALL_FAVOURITES_VISIBLE, value) }

	val isTrackerEnabled: Boolean
		get() = prefs.getBoolean(KEY_TRACKER_ENABLED, true) &&
			prefs.getString(KEY_TRACKER_INTERVAL, null) != TrackerCheckInterval.MANUAL_ONLY.key

	val isTrackerWifiOnly: Boolean
		get() = prefs.getBoolean(KEY_TRACKER_WIFI_ONLY, false)

	val trackerFrequencyFactor: Float
		get() = prefs.getString(KEY_TRACKER_FREQUENCY, null)?.toFloatOrNull() ?: 1f

	var trackerCheckInterval: TrackerCheckInterval
		get() {
			val explicit = TrackerCheckInterval.fromKeyOrNull(prefs.getString(KEY_TRACKER_INTERVAL, null))
			if (explicit != null) {
				return if (!prefs.getBoolean(KEY_TRACKER_ENABLED, true)) {
					TrackerCheckInterval.MANUAL_ONLY
				} else {
					explicit
				}
			}
			return TrackerCheckInterval.fromLegacyFactor(
				enabled = prefs.getBoolean(KEY_TRACKER_ENABLED, true),
				factor = trackerFrequencyFactor,
			)
		}
		set(value) = prefs.edit {
			putString(KEY_TRACKER_INTERVAL, value.key)
			putBoolean(KEY_TRACKER_ENABLED, value != TrackerCheckInterval.MANUAL_ONLY)
			val legacyFactor = when (value) {
				TrackerCheckInterval.MANUAL_ONLY -> 0f
				TrackerCheckInterval.EVERY_2_HOURS -> 4f
				TrackerCheckInterval.EVERY_6_HOURS -> 2f
				TrackerCheckInterval.EVERY_12_HOURS -> 1f
				TrackerCheckInterval.DAILY -> 0.5f
				TrackerCheckInterval.EVERY_2_DAYS -> 0.25f
			}
			putString(KEY_TRACKER_FREQUENCY, legacyFactor.toString())
		}

	val isTrackerNsfwDisabled: Boolean
		get() = prefs.getBoolean(KEY_TRACKER_NO_NSFW, false)

	/** Off by default: the "couldn't check these" notification is noise for most users. */
	val isTrackerFailureNotificationEnabled: Boolean
		get() = prefs.getBoolean(KEY_TRACKER_FAILURE_NOTIFICATION, false)

	/** Entries the tracker should not spend a network request on, see [SMART_UPDATE_SKIP_COMPLETED] etc. */
	val trackerSmartUpdateRules: Set<String>
		get() = prefs.getStringSet(KEY_TRACKER_SMART_UPDATE, null).orEmpty()

	val isFeedSwipeGesturesEnabled: Boolean
		get() = prefs.getBoolean(KEY_FEED_SWIPE_GESTURES, true)

	var isFeedUnreadOnly: Boolean
		get() = prefs.getBoolean(KEY_FEED_UNREAD_ONLY, false)
		set(value) = prefs.edit { putBoolean(KEY_FEED_UNREAD_ONLY, value) }

	/** Mark the Feed tab with a plain dot instead of the exact number of unread updates. */
	val isFeedCounterAsDot: Boolean
		get() = prefs.getBoolean(KEY_FEED_COUNTER_DOT, false)

	val trackerDownloadStrategy: TrackerDownloadStrategy
		get() = prefs.getEnumValue(KEY_TRACKER_DOWNLOAD, TrackerDownloadStrategy.DISABLED)

	fun consumeLegacyTrackerDownloadStrategy(): Boolean {
		val strategy = trackerDownloadStrategy
		if (strategy != TrackerDownloadStrategy.DISABLED) {
			prefs.edit { remove(KEY_TRACKER_DOWNLOAD) }
		}
		return strategy == TrackerDownloadStrategy.DOWNLOADED
	}

	val readerAnimation: ReaderAnimation
		get() = prefs.getEnumValue(KEY_READER_ANIMATION, ReaderAnimation.DEFAULT)

	val readerBackground: ReaderBackground
		get() = prefs.getEnumValue(KEY_READER_BACKGROUND, ReaderBackground.DEFAULT)

	val defaultReaderMode: ReaderMode
		get() = prefs.getEnumValue(KEY_READER_MODE, ReaderMode.STANDARD)

	val isReaderModeDetectionEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_MODE_DETECT, true)

	var isHistoryGroupingEnabled: Boolean
		get() = prefs.getBoolean(KEY_HISTORY_GROUPING, true)
		set(value) = prefs.edit { putBoolean(KEY_HISTORY_GROUPING, value) }

	var isUpdatedGroupingEnabled: Boolean
		get() = prefs.getBoolean(KEY_UPDATED_GROUPING, true)
		set(value) = prefs.edit { putBoolean(KEY_UPDATED_GROUPING, value) }

	// A single on/off toggle now: on = show the read-percentage pill, off = no indicator.
	var progressIndicatorMode: ProgressIndicatorMode
		get() {
			val value = try {
				prefs.getString(KEY_PROGRESS_INDICATORS, null)
			} catch (e: ClassCastException) {
				null
			}
			if (value == null) {
				val legacyEnabled = try {
					prefs.getBoolean(KEY_PROGRESS_INDICATORS, true)
				} catch (e: ClassCastException) {
					true
				}
				return if (legacyEnabled) ProgressIndicatorMode.PERCENT_READ else ProgressIndicatorMode.NONE
			}
			return prefs.getEnumValue(KEY_PROGRESS_INDICATORS, ProgressIndicatorMode.PERCENT_READ)
		}
		set(value) = prefs.edit { putEnumValue(KEY_PROGRESS_INDICATORS, value) }

	var detailsUiMode: DetailsUiMode
		get() = prefs.getEnumValue(KEY_DETAILS_UI, COMPACT)
		set(value) = prefs.edit { putEnumValue(KEY_DETAILS_UI, value) }

	var incognitoModeForNsfw: TriStateOption
		get() = prefs.getEnumValue(KEY_INCOGNITO_NSFW, TriStateOption.ASK)
		set(value) = prefs.edit { putEnumValue(KEY_INCOGNITO_NSFW, value) }

	var isIncognitoModeEnabled: Boolean
		get() = prefs.getBoolean(KEY_INCOGNITO_MODE, false)
		set(value) = prefs.edit { putBoolean(KEY_INCOGNITO_MODE, value) }

	val isReaderMultiTaskEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_MULTITASK, false)

	var isChaptersReverse: Boolean
		get() = prefs.getBoolean(KEY_REVERSE_CHAPTERS, false)
		set(value) = prefs.edit { putBoolean(KEY_REVERSE_CHAPTERS, value) }

	var isChaptersGridView: Boolean
		get() = prefs.getBoolean(KEY_GRID_VIEW_CHAPTERS, false)
		set(value) = prefs.edit { putBoolean(KEY_GRID_VIEW_CHAPTERS, value) }

	// Per-manga, because only a handful of sources hand back a badly ordered chapter list.
	// Two flags rather than one value, so the "sort by name" choices people already made still apply.
	fun getChaptersSortOrder(mangaId: Long): ChaptersSortOrder = when {
		prefs.getBoolean(KEY_SORT_CHAPTERS_BY_DATE + mangaId, false) -> ChaptersSortOrder.DATE
		prefs.getBoolean(KEY_SORT_CHAPTERS_BY_NAME + mangaId, false) -> ChaptersSortOrder.NAME
		else -> ChaptersSortOrder.SOURCE
	}

	fun setChaptersSortOrder(mangaId: Long, value: ChaptersSortOrder) {
		prefs.edit {
			remove(KEY_SORT_CHAPTERS_BY_NAME + mangaId)
			remove(KEY_SORT_CHAPTERS_BY_DATE + mangaId)
			when (value) {
				ChaptersSortOrder.SOURCE -> Unit
				ChaptersSortOrder.NAME -> putBoolean(KEY_SORT_CHAPTERS_BY_NAME + mangaId, true)
				ChaptersSortOrder.DATE -> putBoolean(KEY_SORT_CHAPTERS_BY_DATE + mangaId, true)
			}
		}
	}

	/**
	 * Settings ▸ Extensions ▸ Default browse order. Picking it rewrites every installed extension's
	 * stored sort; this copy is what extensions installed afterwards fall back to.
	 */
	var defaultBrowseSortOrder: SortOrder
		get() = prefs.getEnumValue(KEY_DEFAULT_BROWSE_SORT, SortOrder.POPULARITY)
			.takeIf { it == SortOrder.POPULARITY || it == SortOrder.UPDATED } ?: SortOrder.POPULARITY
		set(value) = prefs.edit { putEnumValue(KEY_DEFAULT_BROWSE_SORT, value) }

	val zoomMode: ZoomMode
		get() = prefs.getEnumValue(KEY_ZOOM_MODE, ZoomMode.FIT_CENTER)

	val trackSources: Set<String>
		get() = prefs.getStringSet(KEY_TRACK_SOURCES, null) ?: setOf(TRACK_FAVOURITES)

	var isAppProtectionEnabled: Boolean
		get() = prefs.getBoolean(KEY_PROTECT_APP, false)
		set(value) = prefs.edit { putBoolean(KEY_PROTECT_APP, value) }

	var appProtectionTimeout: AppProtectionTimeout
		get() = prefs.getEnumValue(KEY_PROTECT_APP_TIMEOUT, AppProtectionTimeout.INSTANT)
		set(value) = prefs.edit { putEnumValue(KEY_PROTECT_APP_TIMEOUT, value) }

	val appProtectionTimeoutMillis: Long
		get() = appProtectionTimeout.timeoutMillis

	/** Salted SHA-256 of the custom unlock PIN; null means the lock uses device/biometric auth. */
	val appPasswordHash: String?
		get() = prefs.getString(KEY_APP_PASSWORD, null)

	/** True when the app lock uses a custom PIN rather than device/biometric auth. */
	val isAppPasswordSet: Boolean
		get() = !appPasswordHash.isNullOrEmpty()

	/** Store a new unlock PIN as a salted SHA-256 hash. Never backed up (see [SENSITIVE_BACKUP_KEYS]). */
	fun setAppPassword(pin: String) {
		val salt = UUID.randomUUID().toString()
		prefs.edit {
			putString(KEY_APP_PASSWORD_SALT, salt)
			putString(KEY_APP_PASSWORD, Hash.sha256(salt + pin))
		}
	}

	fun clearAppPassword() = prefs.edit {
		remove(KEY_APP_PASSWORD)
		remove(KEY_APP_PASSWORD_SALT)
	}

	fun verifyAppPassword(pin: String): Boolean {
		val salt = prefs.getString(KEY_APP_PASSWORD_SALT, null) ?: return false
		val hash = prefs.getString(KEY_APP_PASSWORD, null) ?: return false
		return Hash.sha256(salt + pin) == hash
	}

	/**
	 * Ids of installed novel (text) extension sources, remembered from the last extension scan.
	 * Loading extensions needs a classloader pass, so right after launch a novel already in the
	 * library would otherwise look like a manga source and open in the image reader.
	 */
	var novelSourceIds: Set<Long>
		get() = prefs.getStringSet(KEY_NOVEL_SOURCE_IDS, emptySet())
			.orEmpty()
			.mapNotNullToSet { it.toLongOrNull() }
		set(value) = prefs.edit {
			putStringSet(KEY_NOVEL_SOURCE_IDS, value.mapToSet { it.toString() })
		}

	var isGlobalSearchNovelScope: Boolean
		get() = prefs.getBoolean(KEY_GLOBAL_SEARCH_NOVEL_SCOPE, false)
		set(value) = prefs.edit { putBoolean(KEY_GLOBAL_SEARCH_NOVEL_SCOPE, value) }

	var isSearchPinnedOnly: Boolean
		get() = prefs.getBoolean(KEY_SEARCH_PINNED_ONLY, false)
		set(value) = prefs.edit { putBoolean(KEY_SEARCH_PINNED_ONLY, value) }

	var isSearchLocalOnly: Boolean
		get() = prefs.getBoolean(KEY_SEARCH_LOCAL_ONLY, false)
		set(value) = prefs.edit { putBoolean(KEY_SEARCH_LOCAL_ONLY, value) }

	var isShizukuInstallerEnabled: Boolean
		get() = prefs.getBoolean(KEY_SHIZUKU_INSTALLER, false)
		set(value) = prefs.edit {
			putBoolean(KEY_SHIZUKU_INSTALLER, value)
			if (!value) putBoolean(KEY_AUTO_UPDATE_EXTENSIONS, false)
			if (value) putBoolean(KEY_PRIVATE_INSTALLER, false)
		}

	var isPrivateInstallEnabled: Boolean
		get() = prefs.getBoolean(KEY_PRIVATE_INSTALLER, false)
		set(value) = prefs.edit {
			putBoolean(KEY_PRIVATE_INSTALLER, value)
			if (value) putBoolean(KEY_SHIZUKU_INSTALLER, false)
		}

	var isAutoUpdateExtensionsEnabled: Boolean
		get() = prefs.getBoolean(KEY_AUTO_UPDATE_EXTENSIONS, false)
		set(value) = prefs.edit { putBoolean(KEY_AUTO_UPDATE_EXTENSIONS, value) }

	/**
	 * Last computed "extension updates available" result, persisted like Mihon's extension update
	 * count so the indicator survives a cold start where the store catalog isn't loaded yet.
	 */
	var hasExtensionUpdates: Boolean
		get() = prefs.getBoolean(KEY_EXTENSION_UPDATES_AVAILABLE, false)
		set(value) = prefs.edit { putBoolean(KEY_EXTENSION_UPDATES_AVAILABLE, value) }

	var isExtensionUpdateNotificationsEnabled: Boolean
		get() = prefs.getBoolean(KEY_EXTENSION_UPDATE_NOTIFICATIONS, true)
		set(value) = prefs.edit { putBoolean(KEY_EXTENSION_UPDATE_NOTIFICATIONS, value) }

	var lastExtensionUpdateNotificationTime: Long
		get() = prefs.getLong(KEY_LAST_EXTENSION_UPDATE_NOTIFICATION_TIME, 0L)
		set(value) = prefs.edit { putLong(KEY_LAST_EXTENSION_UPDATE_NOTIFICATION_TIME, value) }

	/** The search bar's genre chips, in order; removing a default keeps it gone until it's typed in again. */
	var searchQuickTags: List<String>
		get() = prefs.getString(KEY_SEARCH_QUICK_TAGS, null)?.split('\n')?.filter { it.isNotBlank() }
			?: DEFAULT_SEARCH_QUICK_TAGS
		set(value) = prefs.edit { putString(KEY_SEARCH_QUICK_TAGS, value.joinToString("\n")) }

	val searchSuggestionTypes: Set<SearchSuggestionType>
		get() = prefs.getStringSet(KEY_SEARCH_SUGGESTION_TYPES, null)?.let { stringSet ->
			stringSet.mapNotNullTo(EnumSet.noneOf(SearchSuggestionType::class.java)) { x ->
				enumValueOf<SearchSuggestionType>(x)
			}
		} ?: EnumSet.allOf(SearchSuggestionType::class.java)

	val isExitConfirmationEnabled: Boolean
		get() = prefs.getBoolean(KEY_EXIT_CONFIRM, false)

	val isDynamicShortcutsEnabled: Boolean
		get() = prefs.getBoolean(KEY_SHORTCUTS, true)

	val isPagesTabEnabled: Boolean
		get() = prefs.getBoolean(KEY_PAGES_TAB, true)

	val defaultDetailsTab: Int
		get() = if (isPagesTabEnabled) {
			val raw = prefs.getString(KEY_DETAILS_TAB, null)?.toIntOrNull() ?: -1
			if (raw == -1) {
				lastDetailsTab
			} else {
				raw
			}.coerceIn(0, 2)
		} else {
			0
		}

	var lastDetailsTab: Int
		get() = prefs.getInt(KEY_DETAILS_LAST_TAB, 0)
		set(value) = prefs.edit { putInt(KEY_DETAILS_LAST_TAB, value) }

	val isContentPrefetchEnabled: Boolean
		get() {
			if (isBackgroundNetworkRestricted()) {
				return false
			}
			val policy = NetworkPolicy.from(prefs.getString(KEY_PREFETCH_CONTENT, null), NetworkPolicy.ALWAYS)
			return policy.isNetworkAllowed(connectivityManager)
		}

	var sourcesSortOrder: SourcesSortOrder
		get() = prefs.getEnumValue(KEY_SOURCES_ORDER, SourcesSortOrder.ALPHABETIC)
		set(value) = prefs.edit { putEnumValue(KEY_SOURCES_ORDER, value) }

	var isSourcesGridMode: Boolean
		get() = prefs.getBoolean(KEY_SOURCES_GRID, true)
		set(value) = prefs.edit { putBoolean(KEY_SOURCES_GRID, value) }

	/** Extensions in a row of Explore's grid on a phone (3, 4 or 5); wider screens fit proportionally more. */
	var sourcesGridColumns: Int
		get() = prefs.getInt(KEY_SOURCES_GRID_COLUMNS, 4).coerceIn(3, 5)
		set(value) = prefs.edit { putInt(KEY_SOURCES_GRID_COLUMNS, value.coerceIn(3, 5)) }

	var isSourceBrowseGridMode: Boolean
		get() = prefs.getBoolean(KEY_SOURCE_BROWSE_GRID, true)
		set(value) = prefs.edit { putBoolean(KEY_SOURCE_BROWSE_GRID, value) }

	/**
	 * The active language chosen per logical source (a package + source-name pair) for
	 * multi-language extensions. Each entry is encoded as "lang\npkgName\nsourceName" (newline
	 * delimited; none of the parts can contain a newline), so a single source collapses its
	 * language variants into one Explore entity and the user picks exactly one active language
	 * for it. Unset sources fall back to the install-time default (app language -> English ->
	 * any), resolved at read time.
	 */
	var mihonPerExtActiveLangs: Set<String>
		get() = prefs.getStringSet(KEY_MIHON_PER_EXT_ACTIVE_LANG, emptySet()).orEmpty()
		set(value) = prefs.edit { putStringSet(KEY_MIHON_PER_EXT_ACTIVE_LANG, value) }

	fun getMihonActiveLang(pkgName: String, sourceName: String): String? {
		val suffix = "\n" + mihonSourceKey(pkgName, sourceName)
		return mihonPerExtActiveLangs.firstOrNull { it.endsWith(suffix) }
			?.substringBefore('\n')
			?.takeIf { it.isNotEmpty() }
	}

	fun setMihonActiveLang(pkgName: String, sourceName: String, lang: String) {
		val suffix = "\n" + mihonSourceKey(pkgName, sourceName)
		mihonPerExtActiveLangs = mihonPerExtActiveLangs.filterNot { it.endsWith(suffix) }.toSet() + (lang + suffix)
	}

	private fun mihonSourceKey(pkgName: String, sourceName: String): String = "$pkgName\n$sourceName"

	/** Package names of extensions hidden from Explore. They remain in the extension manager. */
	var mihonHiddenPackages: Set<String>
		get() = prefs.getStringSet(KEY_MIHON_HIDDEN_PACKAGES, emptySet()).orEmpty()
		set(value) = prefs.edit { putStringSet(KEY_MIHON_HIDDEN_PACKAGES, value) }

	/** BCP-47 codes of source languages hidden from Explore. Empty means "show everything". */
	var hiddenSourceLanguages: Set<String>
		get() = prefs.getStringSet(KEY_HIDDEN_SOURCE_LANGUAGES, emptySet()).orEmpty()
		set(value) = prefs.edit { putStringSet(KEY_HIDDEN_SOURCE_LANGUAGES, value) }

	/** LNReader plugin ids hidden from Explore. Mirrors [mihonHiddenPackages] for novel plugins. */
	var lnHiddenPlugins: Set<String>
		get() = prefs.getStringSet(KEY_LN_HIDDEN_PLUGINS, emptySet()).orEmpty()
		set(value) = prefs.edit { putStringSet(KEY_LN_HIDDEN_PLUGINS, value) }

	fun isMihonPackageHidden(pkgName: String): Boolean = pkgName in mihonHiddenPackages

	fun setMihonPackageHidden(pkgName: String, hidden: Boolean) {
		val updated = mihonHiddenPackages.toMutableSet()
		if (hidden) updated.add(pkgName) else updated.remove(pkgName)
		mihonHiddenPackages = updated
	}

	var externalExtensionsRepoUrl: String?
		get() = prefs.getString(KEY_EXTERNAL_EXTENSIONS_REPO_URL, null)?.takeIf { it.isNotBlank() }
		set(value) = prefs.edit {
			if (value.isNullOrBlank()) {
				remove(KEY_EXTERNAL_EXTENSIONS_REPO_URL)
			} else {
				putString(KEY_EXTERNAL_EXTENSIONS_REPO_URL, value.trim())
			}
		}

	// Legacy single-store ownership, read once by ExtensionStoreRegistry migration.
	private val extensionRepoMap: Map<String, String>
		get() = prefs.getStringSet(KEY_MIHON_EXTENSION_REPOS, emptySet()).orEmpty()
			.mapNotNull { entry ->
				val sep = entry.indexOf('\t')
				if (sep <= 0) null else entry.substring(0, sep) to entry.substring(sep + 1)
			}.toMap()

	fun getExtensionRepoUrls(): Map<String, String> = extensionRepoMap

	// Legacy repo metadata, read once by ExtensionStoreRegistry migration.
	val externalRepoInfos: List<ExternalRepoInfo>
		get() = prefs.getString(KEY_MIHON_REPO_INFOS, null)
			?.let { runCatching { json.decodeFromString<List<ExternalRepoInfo>>(it) }.getOrNull() }
			?: emptyList()

	var extensionStoreRegistryState: ExtensionStoreRegistryState
		get() = prefs.getString(KEY_EXTENSION_STORE_REGISTRY, null)
			?.let { runCatching { json.decodeFromString<ExtensionStoreRegistryState>(it) }.getOrNull() }
			?: ExtensionStoreRegistryState()
		set(value) = prefs.edit {
			putString(KEY_EXTENSION_STORE_REGISTRY, json.encodeToString(value))
		}

	var isExtensionStoreMigrationComplete: Boolean
		get() = prefs.getBoolean(KEY_EXTENSION_STORE_MIGRATED, false)
		set(value) = prefs.edit { putBoolean(KEY_EXTENSION_STORE_MIGRATED, value) }

	fun getExtensionStoreLabel(packageName: String, signatures: Collection<String>): String? {
		val state = extensionStoreRegistryState
		val mode = if (isPrivateInstallEnabled) ExtensionInstallMode.SANDBOX else ExtensionInstallMode.SYSTEM
		state.ownerships.firstOrNull { it.mode == mode && it.packageName == packageName }
			?.storeId
			?.let { id -> state.stores.firstOrNull { it.id == id } }
			?.let { return it.displayName }
		return state.stores.filter { store ->
			store.fingerprint?.let { fingerprint ->
				signatures.any { it.equals(fingerprint, ignoreCase = true) }
			} == true
		}.singleOrNull()?.displayName
	}


	val isPagesNumbersEnabled: Boolean
		get() = prefs.getBoolean(KEY_PAGES_NUMBERS, false)

	val screenshotsPolicy: ScreenshotsPolicy
		get() = prefs.getEnumValue(KEY_SCREENSHOTS_POLICY, ScreenshotsPolicy.BLOCK_INCOGNITO)

	val isAdBlockEnabled: Boolean
		get() = prefs.getBoolean(KEY_ADBLOCK, false)

	var userSpecifiedMangaDirectories: Set<File>
		get() {
			val set = prefs.getStringSet(KEY_LOCAL_MANGA_DIRS, emptySet()).orEmpty()
			return set.mapNotNullToSet { File(it).takeIfReadable() }
		}
		set(value) {
			val set = value.mapToSet { it.absolutePath }
			prefs.edit { putStringSet(KEY_LOCAL_MANGA_DIRS, set) }
		}

	var mangaStorageDir: File?
		get() = prefs.getString(KEY_LOCAL_STORAGE, null)?.let {
			File(it)
		}?.takeIf { it.exists() && it in userSpecifiedMangaDirectories }
		set(value) = prefs.edit {
			if (value == null) {
				remove(KEY_LOCAL_STORAGE)
			} else {
				val userDirs = userSpecifiedMangaDirectories
				if (value !in userDirs) {
					userSpecifiedMangaDirectories = userDirs + value
				}
				putString(KEY_LOCAL_STORAGE, value.path)
			}
		}

	var allowDownloadOnMeteredNetwork: TriStateOption
		get() = prefs.getEnumValue(KEY_DOWNLOADS_METERED_NETWORK, TriStateOption.ASK)
		set(value) = prefs.edit { putEnumValue(KEY_DOWNLOADS_METERED_NETWORK, value) }

	val preferredDownloadFormat: DownloadFormat
		get() = prefs.getEnumValue(KEY_DOWNLOADS_FORMAT, DownloadFormat.AUTOMATIC)

	var isSuggestionsEnabled: Boolean
		get() = prefs.getBoolean(KEY_SUGGESTIONS, true)
		set(value) = prefs.edit { putBoolean(KEY_SUGGESTIONS, value) }

	val isSuggestionsWiFiOnly: Boolean
		get() = prefs.getBoolean(KEY_SUGGESTIONS_WIFI_ONLY, false)

	val isSuggestionsExcludeNsfw: Boolean
		get() = prefs.getBoolean(KEY_SUGGESTIONS_EXCLUDE_NSFW, false)

	val isSuggestionsExcludeNovels: Boolean
		get() = prefs.getBoolean(KEY_SUGGESTIONS_EXCLUDE_NOVELS, true)

	val isSuggestionsNotificationAvailable: Boolean
		get() = prefs.getBoolean(KEY_SUGGESTIONS_NOTIFICATIONS, false)

	val suggestionsTagsBlacklist: Set<String>
		get() {
			val string = prefs.getString(KEY_SUGGESTIONS_EXCLUDE_TAGS, null)?.trimEnd(' ', ',')
			if (string.isNullOrEmpty()) {
				return emptySet()
			}
			return string.split(',').mapToSet { it.trim() }
		}

	val isReaderBarEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_BAR, true)

	val isReaderKeepScreenOn: Boolean
		get() = prefs.getBoolean(KEY_READER_SCREEN_ON, true)

	var readerColorFilter: ReaderColorFilter?
		get() = runCatching {
			ReaderColorFilter(
				brightness = prefs.getFloat(KEY_CF_BRIGHTNESS, ReaderColorFilter.EMPTY.brightness),
				contrast = prefs.getFloat(KEY_CF_CONTRAST, ReaderColorFilter.EMPTY.contrast),
				isInverted = prefs.getBoolean(KEY_CF_INVERTED, ReaderColorFilter.EMPTY.isInverted),
				isGrayscale = prefs.getBoolean(KEY_CF_GRAYSCALE, ReaderColorFilter.EMPTY.isGrayscale),
				isBookBackground = prefs.getBoolean(KEY_CF_BOOK, ReaderColorFilter.EMPTY.isBookBackground),
			).takeUnless { it.isEmpty }
		}.getOrNull()
		set(value) {
			prefs.edit {
				if (value != null) {
					putFloat(KEY_CF_BRIGHTNESS, value.brightness)
					putFloat(KEY_CF_CONTRAST, value.contrast)
					putBoolean(KEY_CF_INVERTED, value.isInverted)
					putBoolean(KEY_CF_GRAYSCALE, value.isGrayscale)
					putBoolean(KEY_CF_BOOK, value.isBookBackground)
				} else {
					remove(KEY_CF_BRIGHTNESS)
					remove(KEY_CF_CONTRAST)
					remove(KEY_CF_INVERTED)
					remove(KEY_CF_GRAYSCALE)
					remove(KEY_CF_BOOK)
				}
			}
		}

	val imagesProxy: Int
		get() {
			val raw = prefs.getString(KEY_IMAGES_PROXY, null)?.toIntOrNull()
			return raw ?: if (prefs.getBoolean(KEY_IMAGES_PROXY_OLD, false)) 0 else -1
		}

	val dnsOverHttps: DoHProvider
		get() = prefs.getEnumValue(KEY_DOH, DoHProvider.NONE).let {
			if (it == DoHProvider.MULLVAD) DoHProvider.QUAD9 else it
		}

	/**
	 * User-supplied override for the User-Agent header sent by Mihon/Tachiyomi extensions.
	 * `null` when the user hasn't set one, in which case the extension layer falls back to the
	 * device WebView's User-Agent (so it matches the UA that solves Cloudflare challenges) and
	 * finally to [DEFAULT_MIHON_USER_AGENT]. Mirrors Mihon's "Default user agent string" option.
	 */
	val mihonUserAgentOverride: String?
		get() = prefs.getString(KEY_MIHON_USER_AGENT, null)
			?.trim()
			?.takeIf { it.isNotEmpty() }

	var isSSLBypassEnabled: Boolean
		get() = prefs.getBoolean(KEY_SSL_BYPASS, false)
		set(value) = prefs.edit { putBoolean(KEY_SSL_BYPASS, value) }

	val proxyType: Proxy.Type
		get() {
			val raw = prefs.getString(KEY_PROXY_TYPE, null) ?: return Proxy.Type.DIRECT
			return enumValues<Proxy.Type>().find { it.name == raw } ?: Proxy.Type.DIRECT
		}

	val proxyAddress: String?
		get() = prefs.getString(KEY_PROXY_ADDRESS, null)

	val proxyPort: Int
		get() = prefs.getString(KEY_PROXY_PORT, null)?.toIntOrNull() ?: 0

	val proxyLogin: String?
		get() = prefs.getString(KEY_PROXY_LOGIN, null)?.nullIfEmpty()

	val proxyPassword: String?
		get() {
			if (prefs.contains(KEY_PROXY_PASSWORD)) {
				secretStore.migrateFromPlaintext(prefs, KEY_PROXY_PASSWORD, SECRET_PROXY_PASSWORD, trimValue = false)
			}
			return (secretStore.getSecret(SECRET_PROXY_PASSWORD) ?: prefs.getString(KEY_PROXY_PASSWORD, null))?.nullIfEmpty()
		}

	var localListOrder: SortOrder
		get() = prefs.getEnumValue(KEY_LOCAL_LIST_ORDER, SortOrder.NEWEST)
		set(value) = prefs.edit { putEnumValue(KEY_LOCAL_LIST_ORDER, value) }

	var historySortOrder: ListSortOrder
		get() = prefs.getEnumValue(KEY_HISTORY_ORDER, ListSortOrder.LAST_READ)
		set(value) = prefs.edit { putEnumValue(KEY_HISTORY_ORDER, value) }

	var allFavoritesSortOrder: ListSortOrder
		get() = prefs.getEnumValue(KEY_FAVORITES_ORDER, ListSortOrder.NEWEST)
		set(value) = prefs.edit { putEnumValue(KEY_FAVORITES_ORDER, value) }

	/** Sort given to new categories; picking one also rewrites every existing category's sort. */
	var defaultCategorySortOrder: ListSortOrder
		get() = prefs.getEnumValue(KEY_CATEGORY_DEFAULT_ORDER, ListSortOrder.NEWEST)
		set(value) = prefs.edit { putEnumValue(KEY_CATEGORY_DEFAULT_ORDER, value) }

	/** Order of the favourite categories everywhere they are listed. */
	var favouriteCategoriesOrder: CategoriesOrder
		get() = prefs.getEnumValue(KEY_CATEGORIES_ORDER, CategoriesOrder.RANDOM)
		set(value) = prefs.edit { putEnumValue(KEY_CATEGORIES_ORDER, value) }

	// comma-joined in pin order, oldest pin first
	fun getPinnedFavourites(categoryId: Long): List<Long> =
		prefs.getString(KEY_FAVORITES_PINNED + categoryId, null)
			?.split(',')
			?.mapNotNull { it.toLongOrNull() }
			.orEmpty()

	fun setPinnedFavourites(categoryId: Long, ids: List<Long>) {
		prefs.edit { putString(KEY_FAVORITES_PINNED + categoryId, ids.joinToString(",")) }
	}

	val isRelatedMangaEnabled: Boolean
		get() = prefs.getBoolean(KEY_RELATED_MANGA, true)

	val isScrobblingProgressSyncEnabled: Boolean
		get() = prefs.getBoolean(KEY_SCROBBLING_PROGRESS_SYNC, true)

	val isWebtoonZoomEnabled: Boolean
		get() = prefs.getBoolean(KEY_WEBTOON_ZOOM, true)

	var isWebtoonGapsEnabled: Boolean
		get() = prefs.getBoolean(KEY_WEBTOON_GAPS, false)
		set(value) = prefs.edit { putBoolean(KEY_WEBTOON_GAPS, value) }

	var isWebtoonPullGestureEnabled: Boolean
		get() = prefs.getBoolean(KEY_WEBTOON_PULL_GESTURE, false)
		set(value) = prefs.edit { putBoolean(KEY_WEBTOON_PULL_GESTURE, value) }

	@get:FloatRange(from = 0.0, to = 0.5)
	val defaultWebtoonZoomOut: Float
		get() = prefs.getInt(KEY_WEBTOON_ZOOM_OUT, 0).coerceIn(0, 50) / 100f

	var defaultWebtoonZoomOutPercent: Int
		get() = prefs.getInt(KEY_WEBTOON_ZOOM_OUT, 0).coerceIn(0, 50)
		set(value) = prefs.edit { putInt(KEY_WEBTOON_ZOOM_OUT, value.coerceIn(0, 50)) }

	@get:FloatRange(from = 0.0, to = 1.0)
	var readerAutoscrollSpeed: Float
		// 0 is unreachable from the slider and used to mean "never configured", which left the
		// timer permanently disabled — fold it into the default instead.
		get() = prefs.getFloat(KEY_READER_AUTOSCROLL_SPEED, 0f)
			.takeIf { it > 0f }?.coerceAtMost(1f) ?: DEFAULT_AUTOSCROLL_SPEED
		set(@FloatRange(from = 0.0, to = 1.0) value) = prefs.edit {
			putFloat(
				KEY_READER_AUTOSCROLL_SPEED,
				value,
			)
		}

	/** Seconds a page stays on screen while autoscroll runs in the paged reader modes. */
	@get:IntRange(from = 1, to = 10)
	var readerAutoscrollPageDelay: Int
		get() = prefs.getInt(KEY_READER_AUTOSCROLL_PAGE_DELAY, DEFAULT_AUTOSCROLL_PAGE_DELAY)
			.coerceIn(1, 10)
		set(value) = prefs.edit { putInt(KEY_READER_AUTOSCROLL_PAGE_DELAY, value.coerceIn(1, 10)) }

	var isReaderAutoscrollFabVisible: Boolean
		get() = prefs.getBoolean(KEY_READER_AUTOSCROLL_FAB, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_AUTOSCROLL_FAB, value) }

	/**
	 * Sticky "the reader wants text-to-speech" flag. Set when TTS is started, cleared only when it is
	 * explicitly stopped, so the quick-start button survives leaving the book or the app.
	 */
	var isReaderTtsFabVisible: Boolean
		get() = prefs.getBoolean(KEY_READER_TTS_FAB, false)
		set(value) = prefs.edit { putBoolean(KEY_READER_TTS_FAB, value) }

	val is32BitColorsEnabled: Boolean
		get() = prefs.getBoolean(KEY_32BIT_COLOR, true)

	val isDiscordRpcEnabled: Boolean
		get() = prefs.getBoolean(KEY_DISCORD_RPC, false)

	val isDiscordRpcSkipNsfw: Boolean
		get() = prefs.getBoolean(KEY_DISCORD_RPC_SKIP_NSFW, false)

	var discordToken: String?
		get() {
			if (prefs.contains(KEY_DISCORD_TOKEN)) {
				secretStore.migrateFromPlaintext(prefs, KEY_DISCORD_TOKEN, SECRET_DISCORD_TOKEN, trimValue = true)
			}
			return (secretStore.getSecret(SECRET_DISCORD_TOKEN) ?: prefs.getString(KEY_DISCORD_TOKEN, null))
				?.trim()
				?.nullIfEmpty()
		}
		set(value) {
			val normalized = value?.trim()?.nullIfEmpty()
			val stored = secretStore.putSecret(SECRET_DISCORD_TOKEN, normalized)
			prefs.edit {
				if (stored) {
					remove(KEY_DISCORD_TOKEN)
				} else {
					putString(KEY_DISCORD_TOKEN, normalized)
				}
			}
			secretChanges.tryEmit(KEY_DISCORD_TOKEN)
		}

	var isVerboseLoggingEnabled: Boolean
		get() = prefs.getBoolean(KEY_VERBOSE_LOGGING, false)
		set(value) = prefs.edit { putBoolean(KEY_VERBOSE_LOGGING, value) }

	val isReadingTimeEstimationEnabled: Boolean
		get() = prefs.getBoolean(KEY_READING_TIME, true)

	val isEyeReminderEnabled: Boolean
		get() = prefs.getBoolean(KEY_EYE_REMINDER, false)

	val eyeReminderIntervalSeconds: Int
		get() = prefs.getInt(KEY_EYE_REMINDER_INTERVAL, EYE_REMINDER_DEFAULT_INTERVAL)

	val isPagesSavingAskEnabled: Boolean
		get() = prefs.getBoolean(KEY_PAGES_SAVE_ASK, true)

	val isStatsEnabled: Boolean
		get() = prefs.getBoolean(KEY_STATS_ENABLED, true)

	val isAutoLocalChaptersCleanupEnabled: Boolean
		get() = prefs.getBoolean(KEY_CHAPTERS_CLEAR_AUTO, false)

	/**
	 * How many chapters behind the current reading position are kept when read chapters are
	 * deleted. 0 deletes the previous chapter as soon as the next one is opened.
	 */
	val localChaptersCleanupKeep: Int
		get() = prefs.getInt(KEY_CHAPTERS_CLEAR_KEEP, 2).coerceIn(0, 3)

	fun isPagesCropEnabled(mode: ReaderMode): Boolean {
		val rawValue = prefs.getStringSet(KEY_READER_CROP, emptySet())
		if (rawValue.isNullOrEmpty()) {
			return false
		}
		val needle = if (mode == ReaderMode.WEBTOON) READER_CROP_WEBTOON else READER_CROP_PAGED
		return needle.toString() in rawValue
	}

	fun isTipEnabled(tip: String): Boolean {
		return prefs.getStringSet(KEY_TIPS_CLOSED, emptySet())?.contains(tip) != true
	}

	fun closeTip(tip: String) {
		val closedTips = prefs.getStringSet(KEY_TIPS_CLOSED, emptySet()).orEmpty()
		if (tip in closedTips) {
			return
		}
		prefs.edit { putStringSet(KEY_TIPS_CLOSED, closedTips + tip) }
	}

	fun isIncognitoModeEnabled(isNsfw: Boolean): Boolean {
		return isIncognitoModeEnabled || (isNsfw && incognitoModeForNsfw == TriStateOption.ENABLED)
	}

	fun getPagesSaveDir(context: Context): DocumentFile? =
		prefs.getString(KEY_PAGES_SAVE_DIR, null)?.toUriOrNull()?.let {
			DocumentFile.fromTreeUri(context, it)?.takeIf { it.canWrite() }
		}

	val isPeriodicalBackupEnabled: Boolean
		get() = prefs.getBoolean(KEY_BACKUP_PERIODICAL_ENABLED, false)

	var periodicalBackupDirectory: Uri?
		get() = prefs.getString(KEY_BACKUP_PERIODICAL_OUTPUT, null)?.toUriOrNull()
		set(value) = prefs.edit {
			if (value != null) putString(KEY_BACKUP_PERIODICAL_OUTPUT, value.toString())
			else remove(KEY_BACKUP_PERIODICAL_OUTPUT)
		}

	val periodicalBackupFrequencyMillis: Long
		get() {
			if (!isPeriodicalBackupEnabled) return 0L
			return when (prefs.getString(KEY_BACKUP_PERIODICAL_FREQ, "3")?.toIntOrNull() ?: 3) {
				0 -> 6 * 60 * 60 * 1000L
				1 -> 24 * 60 * 60 * 1000L
				2 -> 2 * 24 * 60 * 60 * 1000L
				3 -> 7 * 24 * 60 * 60 * 1000L
				4 -> 14 * 24 * 60 * 60 * 1000L
				5 -> 30 * 24 * 60 * 60 * 1000L
				else -> 7 * 24 * 60 * 60 * 1000L
			}
		}

	val periodicalBackupMaxCount: Int
		get() {
			if (!prefs.getBoolean(KEY_BACKUP_PERIODICAL_TRIM, true)) return Int.MAX_VALUE
			return prefs.getInt(KEY_BACKUP_PERIODICAL_COUNT, 10).coerceAtLeast(1)
		}

	val periodicalBackupFrequencyIndex: Int
		get() = prefs.getString(KEY_BACKUP_PERIODICAL_FREQ, "3")?.toIntOrNull()?.coerceIn(0, 5) ?: 3

	val isPeriodicalBackupTrimEnabled: Boolean
		get() = prefs.getBoolean(KEY_BACKUP_PERIODICAL_TRIM, true)

	val periodicalBackupKeepCount: Int
		get() = prefs.getInt(KEY_BACKUP_PERIODICAL_COUNT, 10).coerceAtLeast(1)

	fun setPeriodicalBackupEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_BACKUP_PERIODICAL_ENABLED, enabled) }
	}

	fun setPeriodicalBackupFrequencyIndex(index: Int) {
		prefs.edit { putString(KEY_BACKUP_PERIODICAL_FREQ, index.coerceIn(0, 5).toString()) }
	}

	fun setPeriodicalBackupTrim(enabled: Boolean, maxCount: Int) {
		prefs.edit {
			putBoolean(KEY_BACKUP_PERIODICAL_TRIM, enabled)
			putInt(KEY_BACKUP_PERIODICAL_COUNT, maxCount.coerceIn(1, 50))
		}
	}

	fun setDefaultReaderMode(mode: ReaderMode) {
		prefs.edit { putEnumValue(KEY_READER_MODE, mode) }
	}

	fun setReaderModeDetectionEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_READER_MODE_DETECT, enabled) }
	}

	fun setReaderKeepScreenOn(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_READER_SCREEN_ON, enabled) }
	}

	fun setReaderVolumeButtonsEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_READER_VOLUME_BUTTONS, enabled) }
	}

	fun set32BitColorsEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_32BIT_COLOR, enabled) }
	}

	fun setPagesNumbersEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_PAGES_NUMBERS, enabled) }
	}

	fun setPreferredDownloadFormat(format: DownloadFormat) {
		prefs.edit { putEnumValue(KEY_DOWNLOADS_FORMAT, format) }
	}

	fun setAutoLocalChaptersCleanupEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_CHAPTERS_CLEAR_AUTO, enabled) }
	}

	fun setLocalChaptersCleanupKeep(count: Int) {
		prefs.edit { putInt(KEY_CHAPTERS_CLEAR_KEEP, count.coerceIn(0, 3)) }
	}

	fun setMihonUserAgentOverride(value: String?) {
		prefs.edit { putString(KEY_MIHON_USER_AGENT, value?.trim()?.takeIf { it.isNotEmpty() }) }
	}

	fun setTrackerEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_TRACKER_ENABLED, enabled) }
	}

	fun setTrackerWifiOnly(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_TRACKER_WIFI_ONLY, enabled) }
	}

	fun setTrackerFrequencyFactor(factor: Float) {
		prefs.edit { putString(KEY_TRACKER_FREQUENCY, factor.toString()) }
	}

	fun setTrackerNsfwDisabled(disabled: Boolean) {
		prefs.edit { putBoolean(KEY_TRACKER_NO_NSFW, disabled) }
	}

	fun setTrackerDownloadStrategy(strategy: TrackerDownloadStrategy) {
		prefs.edit { putEnumValue(KEY_TRACKER_DOWNLOAD, strategy) }
	}

	fun setSuggestionsWiFiOnly(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_SUGGESTIONS_WIFI_ONLY, enabled) }
	}

	fun setSuggestionsExcludeNsfw(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_SUGGESTIONS_EXCLUDE_NSFW, enabled) }
	}

	fun setSuggestionsExcludeNovels(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_SUGGESTIONS_EXCLUDE_NOVELS, enabled) }
	}

	fun setScreenshotsPolicy(policy: ScreenshotsPolicy) {
		prefs.edit { putEnumValue(KEY_SCREENSHOTS_POLICY, policy) }
	}

	fun setAdBlockEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_ADBLOCK, enabled) }
	}

	fun setDnsOverHttps(provider: DoHProvider) {
		prefs.edit { putEnumValue(KEY_DOH, provider) }
	}

	fun setProxyConfig(
		type: Proxy.Type,
		address: String?,
		port: Int,
		login: String?,
		password: String?,
	) {
		val normalizedPassword = password?.nullIfEmpty()
		val stored = secretStore.putSecret(SECRET_PROXY_PASSWORD, normalizedPassword)
		prefs.edit {
			putString(KEY_PROXY_TYPE, type.name)
			putString(KEY_PROXY_ADDRESS, address?.trim().orEmpty())
			putString(KEY_PROXY_PORT, port.coerceIn(0, 65535).toString())
			putString(KEY_PROXY_LOGIN, login?.trim().orEmpty())
			if (stored) {
				remove(KEY_PROXY_PASSWORD)
			} else {
				putString(KEY_PROXY_PASSWORD, normalizedPassword.orEmpty())
			}
		}
		secretChanges.tryEmit(KEY_PROXY_PASSWORD)
	}

	fun setDiscordRpcEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_DISCORD_RPC, enabled) }
	}

	fun setDiscordRpcSkipNsfw(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_DISCORD_RPC_SKIP_NSFW, enabled) }
	}

	fun setPagesSaveDir(uri: Uri?) {
		prefs.edit { putString(KEY_PAGES_SAVE_DIR, uri?.toString()) }
	}

	fun setStatsEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_STATS_ENABLED, enabled) }
	}

	fun setReaderUpscaleEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_READER_UPSCALE, enabled) }
	}

	var isFeedHubMode: Boolean
		get() = prefs.getBoolean(KEY_FEED_HUB_MODE, true)
		set(value) = prefs.edit { putBoolean(KEY_FEED_HUB_MODE, value) }

	var feedMode: FeedScreenMode
		get() {
			val raw = prefs.getString(KEY_FEED_MODE, null)
			if (raw != null) return FeedScreenMode.fromKey(raw)
			return if (isFeedHubMode) FeedScreenMode.HUB else FeedScreenMode.UPDATES
		}
		set(value) = prefs.edit {
			putString(KEY_FEED_MODE, value.key)
			putBoolean(KEY_FEED_HUB_MODE, value == FeedScreenMode.HUB)
		}

	var isFeedUpdatesGridView: Boolean
		get() {
			if (prefs.contains(KEY_FEED_UPDATES_GRID_VIEW)) {
				return prefs.getBoolean(KEY_FEED_UPDATES_GRID_VIEW, false)
			}
			return prefs.getString(KEY_FEED_MODE, null) == "GALLERY"
		}
		set(value) = prefs.edit { putBoolean(KEY_FEED_UPDATES_GRID_VIEW, value) }

	var hiddenHubSections: Set<String>
		get() {
			val raw = prefs.getString(KEY_HIDDEN_HUB_SECTIONS, null).orEmpty()
			if (raw.isBlank()) return emptySet()
			return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
		}
		set(value) = prefs.edit {
			val cleaned = value.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
			if (cleaned.isEmpty()) remove(KEY_HIDDEN_HUB_SECTIONS)
			else putString(KEY_HIDDEN_HUB_SECTIONS, cleaned.joinToString(","))
		}

	var exploreHomeSource: String?
		get() = prefs.getString(KEY_EXPLORE_HOME_SOURCE, null)?.takeIf { it.isNotBlank() }
		set(value) = prefs.edit {
			if (value.isNullOrBlank()) remove(KEY_EXPLORE_HOME_SOURCE)
			else putString(KEY_EXPLORE_HOME_SOURCE, value)
		}

	var readerShaderMode: String
		get() = prefs.getString(KEY_READER_SHADER_MODE, null)
			?: if (isReaderUpscaleEnabled) "ANIME4K" else "OFF"
		set(value) = prefs.edit {
			putString(KEY_READER_SHADER_MODE, value)
			putBoolean(KEY_READER_UPSCALE, value != "OFF" || isReaderDescreenEnabled || isReaderInkLevelsEnabled)
		}

	var isReaderDescreenEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_SHADER_DESCREEN, false)
		set(value) = prefs.edit {
			putBoolean(KEY_READER_SHADER_DESCREEN, value)
			putBoolean(KEY_READER_UPSCALE, value || readerShaderMode != "OFF" || isReaderInkLevelsEnabled)
		}

	var isReaderInkLevelsEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_SHADER_INK_LEVELS, false)
		set(value) = prefs.edit {
			putBoolean(KEY_READER_SHADER_INK_LEVELS, value)
			putBoolean(KEY_READER_UPSCALE, value || readerShaderMode != "OFF" || isReaderDescreenEnabled)
		}

	var readerShaderStrength: Float
		get() = prefs.getFloat(KEY_READER_SHADER_STRENGTH, 0.75f).coerceIn(0.3f, 1.0f)
		set(value) = prefs.edit { putFloat(KEY_READER_SHADER_STRENGTH, value.coerceIn(0.3f, 1.0f)) }

	var aiMode: String
		get() = prefs.getString(KEY_AI_MODE, "AUTO")?.takeIf { it.isNotBlank() } ?: "AUTO"
		set(value) = prefs.edit { putString(KEY_AI_MODE, value) }

	var aiRemoteUrl: String
		get() = prefs.getString(KEY_AI_REMOTE_URL, "http://127.0.0.1:11434/v1")?.trim().orEmpty()
			.ifEmpty { "http://127.0.0.1:11434/v1" }
		set(value) = prefs.edit { putString(KEY_AI_REMOTE_URL, value.trim()) }

	var isAiRemoteConfiguredByUser: Boolean
		get() = prefs.getBoolean(KEY_AI_REMOTE_ENABLED, false)
		set(value) = prefs.edit { putBoolean(KEY_AI_REMOTE_ENABLED, value) }

	var aiRemoteModel: String
		get() = prefs.getString(KEY_AI_REMOTE_MODEL, "qwen3:4b")?.trim().orEmpty()
			.ifEmpty { "qwen3:4b" }
		set(value) = prefs.edit { putString(KEY_AI_REMOTE_MODEL, value.trim()) }

	var aiGeminiModel: String
		get() = prefs.getString(KEY_AI_GEMINI_MODEL, "gemini-2.5-flash")?.trim().orEmpty()
			.ifEmpty { "gemini-2.5-flash" }
		set(value) = prefs.edit { putString(KEY_AI_GEMINI_MODEL, value.trim()) }

	var isAiShowRecapCard: Boolean
		get() = prefs.getBoolean(KEY_AI_SHOW_RECAP_CARD, true)
		set(value) = prefs.edit { putBoolean(KEY_AI_SHOW_RECAP_CARD, value) }

	var isAiIncludeNovelExcerpt: Boolean
		get() = prefs.getBoolean(KEY_AI_INCLUDE_NOVEL_EXCERPT, true)
		set(value) = prefs.edit { putBoolean(KEY_AI_INCLUDE_NOVEL_EXCERPT, value) }

	var aiRecapDepth: String
		get() = prefs.getString(KEY_AI_RECAP_DEPTH, "DETAILED")?.takeIf { it.isNotBlank() } ?: "DETAILED"
		set(value) = prefs.edit { putString(KEY_AI_RECAP_DEPTH, value) }

	var aiLocalModelId: String
		get() = prefs.getString(KEY_AI_LOCAL_MODEL_ID, "qwen3_1_7b_int4")?.takeIf { it.isNotBlank() }
			?: "qwen3_1_7b_int4"
		set(value) = prefs.edit { putString(KEY_AI_LOCAL_MODEL_ID, value) }

	var aiLocalAccelerator: String
		get() = prefs.getString(KEY_AI_LOCAL_ACCELERATOR, "AUTO")?.takeIf { it.isNotBlank() } ?: "AUTO"
		set(value) = prefs.edit { putString(KEY_AI_LOCAL_ACCELERATOR, value) }

	var aiOcrSourceScript: String
		get() = prefs.getString(KEY_AI_OCR_SOURCE_SCRIPT, "AUTO")?.takeIf { it.isNotBlank() } ?: "AUTO"
		set(value) = prefs.edit { putString(KEY_AI_OCR_SOURCE_SCRIPT, value) }

	var aiOcrTargetLanguage: String
		get() = prefs.getString(KEY_AI_OCR_TARGET_LANGUAGE, "English")?.takeIf { it.isNotBlank() } ?: "English"
		set(value) = prefs.edit { putString(KEY_AI_OCR_TARGET_LANGUAGE, value) }

	var localLlmComputeDelegate: String
		get() = aiLocalAccelerator
		set(value) {
			aiLocalAccelerator = value
		}

	var isNeuralUpscaleEnabled: Boolean
		get() = prefs.getBoolean(KEY_NEURAL_UPSCALE_ENABLED, false)
		set(value) = prefs.edit { putBoolean(KEY_NEURAL_UPSCALE_ENABLED, value) }

	var neuralUpscaleModelId: String
		get() = prefs.getString(KEY_NEURAL_UPSCALE_MODEL_ID, "real_cugan_2x_conservative")?.takeIf { it.isNotBlank() }
			?: "real_cugan_2x_conservative"
		set(value) = prefs.edit { putString(KEY_NEURAL_UPSCALE_MODEL_ID, value) }

	var neuralUpscaleAccelerator: String
		get() = prefs.getString(KEY_NEURAL_UPSCALE_ACCELERATOR, "AUTO")?.takeIf { it.isNotBlank() } ?: "AUTO"
		set(value) = prefs.edit { putString(KEY_NEURAL_UPSCALE_ACCELERATOR, value) }

	var isNeuralPreloadEnabled: Boolean
		get() = prefs.getBoolean(KEY_NEURAL_UPSCALE_PRELOAD, true)
		set(value) = prefs.edit { putBoolean(KEY_NEURAL_UPSCALE_PRELOAD, value) }

	var hapticStrength: HapticStrength
		get() {
			val storedKey = prefs.getString(KEY_HAPTIC_STRENGTH, null)
			val resolved = if (!storedKey.isNullOrBlank()) {
				HapticStrength.fromKey(storedKey)
			} else if (prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)) {
				HapticStrength.STRONG
			} else {
				HapticStrength.OFF
			}
			NemuriHaptics.updateCachedStrength(resolved)
			return resolved
		}
		set(value) {
			NemuriHaptics.updateCachedStrength(value)
			prefs.edit {
				putString(KEY_HAPTIC_STRENGTH, value.key)
				putBoolean(KEY_HAPTIC_FEEDBACK, value != HapticStrength.OFF)
			}
		}

	var isHapticFeedbackEnabled: Boolean
		get() = hapticStrength != HapticStrength.OFF
		set(value) {
			hapticStrength = if (value) HapticStrength.STRONG else HapticStrength.OFF
		}

	var isAutoUnloadLlmOnReaderLaunch: Boolean
		get() = localLlmRamResidencyKey == "UNLOAD_IN_READER"
		set(value) = prefs.edit {
			putBoolean(KEY_AI_AUTO_UNLOAD_ON_READER, value)
			val mapped = if (value) "UNLOAD_IN_READER" else "TTL_5_MIN"
			putString(KEY_LOCAL_LLM_RAM_RESIDENCY, mapped)
		}

	var isGeminiZeroThinkingEnabled: Boolean
		get() = prefs.getBoolean(KEY_GEMINI_ZERO_THINKING, true)
		set(value) = prefs.edit { putBoolean(KEY_GEMINI_ZERO_THINKING, value) }

	var npuUpscaleLookaheadPages: Int
		get() = prefs.getInt(KEY_NPU_LOOKAHEAD_PAGES, 1).coerceIn(0, 3)
		set(value) = prefs.edit { putInt(KEY_NPU_LOOKAHEAD_PAGES, value.coerceIn(0, 3)) }

	var npuHiResPolicyKey: String
		get() = prefs.getString(KEY_NPU_HIRES_POLICY, "SKIP_1400PX")?.takeIf { it.isNotBlank() } ?: "SKIP_1400PX"
		set(value) = prefs.edit { putString(KEY_NPU_HIRES_POLICY, value) }

	var npuRamResidencyKey: String
		get() = prefs.getString(KEY_NPU_RAM_RESIDENCY, "READER_OPEN")?.takeIf { it.isNotBlank() } ?: "READER_OPEN"
		set(value) = prefs.edit { putString(KEY_NPU_RAM_RESIDENCY, value) }

	var localLlmRamResidencyKey: String
		get() = prefs.getString(KEY_LOCAL_LLM_RAM_RESIDENCY, null)?.takeIf { it.isNotBlank() }
			?: if (prefs.getBoolean(KEY_AI_AUTO_UNLOAD_ON_READER, true)) "UNLOAD_IN_READER" else "PINNED"
		set(value) = prefs.edit {
			putString(KEY_LOCAL_LLM_RAM_RESIDENCY, value)
			putBoolean(KEY_AI_AUTO_UNLOAD_ON_READER, value == "UNLOAD_IN_READER")
		}

	var whereWasIPrefetchModeKey: String
		get() = prefs.getString(KEY_WHERE_WAS_I_PREFETCH_MODE, "ON_TAP_ONLY")
			?.takeIf { it.isNotBlank() } ?: "ON_TAP_ONLY"
		set(value) = prefs.edit { putString(KEY_WHERE_WAS_I_PREFETCH_MODE, value) }

	var neuralMangaDefaultModelId: String
		get() = prefs.getString(KEY_NEURAL_MANGA_MODEL_ID, "real_cugan_2x_conservative")
			?.takeIf { it.isNotBlank() } ?: "real_cugan_2x_conservative"
		set(value) = prefs.edit { putString(KEY_NEURAL_MANGA_MODEL_ID, value) }

	var neuralWebtoonDefaultModelId: String
		get() = prefs.getString(KEY_NEURAL_WEBTOON_MODEL_ID, "span_2x_manga")
			?.takeIf { it.isNotBlank() } ?: "span_2x_manga"
		set(value) = prefs.edit { putString(KEY_NEURAL_WEBTOON_MODEL_ID, value) }

	var readerColorWarmth: Float
		get() = prefs.getFloat(KEY_CF_WARMTH, 0f).coerceIn(0f, 1f)
		set(value) = prefs.edit { putFloat(KEY_CF_WARMTH, value.coerceIn(0f, 1f)) }

	var isReaderAmoledNightMode: Boolean
		get() = prefs.getBoolean(KEY_READER_AMOLED_NIGHT, false)
		set(value) = prefs.edit { putBoolean(KEY_READER_AMOLED_NIGHT, value) }

	var isReaderAmbientGlowEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_AMBIENT_GLOW, false)
		set(value) = prefs.edit { putBoolean(KEY_READER_AMBIENT_GLOW, value) }

	var isReaderStatusHudEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_STATUS_HUD_ENABLED, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_STATUS_HUD_ENABLED, value) }

	var isReaderStatusHudPinned: Boolean
		get() = prefs.getBoolean(KEY_READER_STATUS_HUD_PINNED, false)
		set(value) = prefs.edit { putBoolean(KEY_READER_STATUS_HUD_PINNED, value) }

	var isReaderTopInfoStripEnabled: Boolean
		get() = prefs.getBoolean(KEY_READER_TOP_INFO_STRIP, true)
		set(value) = prefs.edit { putBoolean(KEY_READER_TOP_INFO_STRIP, value) }

	var isHiatusMonitorEnabled: Boolean
		get() = prefs.getBoolean(KEY_HIATUS_MONITOR_ENABLED, true)
		set(value) = prefs.edit { putBoolean(KEY_HIATUS_MONITOR_ENABLED, value) }

	var hiatusReturnsJson: String
		get() = prefs.getString(KEY_HIATUS_RETURNS_JSON, "").orEmpty()
		set(value) = prefs.edit { putString(KEY_HIATUS_RETURNS_JSON, value) }

	var isResonanceEnabled: Boolean
		get() = prefs.getBoolean(KEY_AI_RESONANCE_ENABLED, true)
		set(value) = prefs.edit { putBoolean(KEY_AI_RESONANCE_ENABLED, value) }

	var isCharacterCodexEnabled: Boolean
		get() = prefs.getBoolean(KEY_AI_CHARACTER_CODEX_ENABLED, true)
		set(value) = prefs.edit { putBoolean(KEY_AI_CHARACTER_CODEX_ENABLED, value) }

	var isOcrLensEnabled: Boolean
		get() = prefs.getBoolean(KEY_AI_OCR_LENS_ENABLED, true)
		set(value) = prefs.edit { putBoolean(KEY_AI_OCR_LENS_ENABLED, value) }

	var crosswalkLastSyncMs: Long
		get() = prefs.getLong(KEY_CROSSWALK_LAST_SYNC_MS, 0L)
		set(value) = prefs.edit { putLong(KEY_CROSSWALK_LAST_SYNC_MS, value) }

	var isSmartSearchAliasesEnabled: Boolean
		get() = prefs.getBoolean(KEY_SMART_SEARCH_ALIASES_ENABLED, true)
		set(value) = prefs.edit { putBoolean(KEY_SMART_SEARCH_ALIASES_ENABLED, value) }

	var isAutoCaptureAliasesOnAddEnabled: Boolean
		get() = prefs.getBoolean(KEY_AUTO_CAPTURE_ALIASES_ON_ADD, true)
		set(value) = prefs.edit { putBoolean(KEY_AUTO_CAPTURE_ALIASES_ON_ADD, value) }

	var isDbBackupBeforeCompactEnabled: Boolean
		get() = prefs.getBoolean(KEY_DB_BACKUP_BEFORE_COMPACT, true)
		set(value) = prefs.edit { putBoolean(KEY_DB_BACKUP_BEFORE_COMPACT, value) }

	fun getMangaListBadges(): Int {
		val raw = prefs.getStringSet(KEY_MANGA_LIST_BADGES, mangaListBadgesDefault).orEmpty()
		var result = 0
		for (item in raw) {
			result = result or item.toInt()
		}
		return result
	}

	fun subscribe(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
		prefs.registerOnSharedPreferenceChangeListener(listener)
	}

	fun unsubscribe(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
		prefs.unregisterOnSharedPreferenceChangeListener(listener)
	}

	fun observeChanges(): Flow<String?> = merge(prefs.observeChanges(), secretChanges)

	fun observe(vararg keys: String): Flow<String?> = observeChanges()
		.filter { key -> key == null || key in keys }
		.onStart { emit(null) }
		.flowOn(Dispatchers.IO)

	fun getAllValues(): Map<String, *> = prefs.all

	// NOTE: intentionally does NOT clear() existing prefs. A restore should merge the backed-up
	// values over the current ones, not wipe everything first — clearing dropped local-only prefs
	// (e.g. the per-install onboarding state) and sent the app back to the welcome screen.
	fun upsertAll(m: Map<String, *>) = prefs.edit {
		putAll(m.filterKeys { it != KEY_PROXY_PASSWORD && it != KEY_DISCORD_TOKEN })
	}

	private fun isBackgroundNetworkRestricted(): Boolean {
		return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
			connectivityManager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
		} else {
			false
		}
	}

	/**
	 * The UI scale slider used to be the only way to cure the oversized layout on a narrow screen, and
	 * it now multiplies with the automatic baseline that cures it for everyone — so an old value would
	 * stack on top of the baseline and render about a third too small. Hand the slider back to its
	 * default exactly once, on every screen, so what everyone sees after updating is the scaling the
	 * layouts are actually designed around.
	 */
	private fun migrateUiScale() {
		if (prefs.contains(KEY_UI_SCALE_RESET)) {
			return
		}
		prefs.edit {
			putBoolean(KEY_UI_SCALE_RESET, true)
			remove(KEY_UI_SCALE)
		}
	}

	private fun migrateBackdropBlur() {
		val oldKey = "details_backdrop_blur"
		if (!prefs.contains(oldKey)) return
		prefs.edit {
			if (!prefs.contains(KEY_DETAILS_BACKDROP_BLUR_AMOUNT))
				putInt(KEY_DETAILS_BACKDROP_BLUR_AMOUNT, if (prefs.getBoolean(oldKey, true)) 60 else 0)
			remove(oldKey)
		}
	}

	init {
		migrateBackdropBlur()
		migrateUiScale()
	}

	fun editPrefs(block: SharedPreferences.Editor.() -> Unit) = prefs.edit(action = block)

	companion object {

		/**
		 * Default User-Agent for Mihon extensions. Kept in sync with Mihon's own default so that
		 * sources gated behind UA-based anti-bot checks (e.g. Kagane) behave identically.
		 */
		const val DEFAULT_MIHON_USER_AGENT =
			"Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36"

		const val TRACK_HISTORY = "history"
		const val TRACK_FAVOURITES = "favourites"

		const val SMART_UPDATE_SKIP_COMPLETED = "completed"
		const val SMART_UPDATE_SKIP_UNSTARTED = "unstarted"
		const val SMART_UPDATE_SKIP_UNREAD = "unread"

		const val KEY_ADBLOCK = "adblock"
		const val KEY_LIST_MODE = "list_mode_2"
		const val KEY_TITLE_OVER_COVER = "title_over_cover"
		const val KEY_TITLE_TAP_TO_READ = "title_tap_to_read"
		const val KEY_LIST_CHECKPOINT = "list_checkpoint"
		const val KEY_CHECK_DUPLICATES = "check_duplicates"
		const val KEY_MIGRATE_DUPLICATE_PROGRESS = "migrate_duplicate_progress"
		const val KEY_GRID_SPACING_INCREASED = "grid_spacing_increased"
		const val KEY_LIST_MODE_HISTORY = "list_mode_history"
		const val KEY_LIST_MODE_FAVORITES = "list_mode_favorites"
		const val KEY_LIST_MODE_SUGGESTIONS = "list_mode_suggestions"
		const val KEY_THEME = "theme"
		const val KEY_COLOR_THEME = "color_theme"
		const val KEY_APP_ICON = "app_icon"
		const val KEY_THEME_AMOLED = "amoled_theme"
		const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
		const val KEY_HAPTIC_STRENGTH = "nemuri_haptic_strength"
		const val KEY_HIDE_STATUS_BAR = "hide_status_bar"
		const val KEY_OFFLINE_DISABLED = "no_offline"
		const val KEY_PAGES_CACHE_CLEAR = "pages_cache_clear"
		const val KEY_HTTP_CACHE_CLEAR = "http_cache_clear"
		const val KEY_COOKIES_CLEAR = "cookies_clear"
		const val KEY_CHAPTERS_CLEAR = "chapters_clear"
		const val KEY_CHAPTERS_CLEAR_AUTO = "chapters_clear_auto"
		const val KEY_CHAPTERS_CLEAR_KEEP = "chapters_clear_keep"
		const val KEY_THUMBS_CACHE_CLEAR = "thumbs_cache_clear"
		const val KEY_SEARCH_HISTORY_CLEAR = "search_history_clear"
		const val KEY_UPDATES_FEED_CLEAR = "updates_feed_clear"
		const val KEY_GRID_SIZE = "grid_size"
		const val KEY_UI_SCALE = "ui_scale"
		// Bumped from "ui_scale_migrated": that pass skipped wide screens, so the reset has to run once
		// more to reach the phones it left alone.
		const val KEY_UI_SCALE_RESET = "ui_scale_reset_v2"
		const val KEY_GRID_SIZE_PAGES = "grid_size_pages"
		const val KEY_LOCAL_STORAGE = "local_storage"
		const val KEY_READER_DOUBLE_PAGES = "reader_double_pages"
		const val KEY_READER_DOUBLE_PAGES_SENSITIVITY = "reader_double_pages_sensitivity_2"
		const val KEY_READER_DOUBLE_FOLDABLE = "reader_double_foldable"
		const val KEY_READER_ZOOM_BUTTONS = "reader_zoom_buttons"
		const val KEY_READER_CONTROL_LTR = "reader_taps_ltr"
		const val KEY_READER_NAVIGATION_INVERTED = "reader_navigation_inverted"
		const val KEY_READER_FULLSCREEN = "reader_fullscreen"
		const val KEY_READER_VOLUME_BUTTONS = "reader_volume_buttons"
		const val KEY_READER_ORIENTATION = "reader_orientation"
		const val KEY_TRACKER_ENABLED = "tracker_enabled"
		const val KEY_TRACKER_WIFI_ONLY = "tracker_wifi"
		const val KEY_TRACKER_FREQUENCY = "tracker_freq"
		const val KEY_TRACK_SOURCES = "track_sources"
		const val KEY_TRACKER_NO_NSFW = "tracker_no_nsfw"
		const val KEY_TRACKER_FAILURE_NOTIFICATION = "tracker_failed_notification"
		const val KEY_TRACKER_SMART_UPDATE = "tracker_smart_update"
		const val KEY_FEED_SWIPE_GESTURES = "feed_swipe_gestures"
		const val KEY_FEED_COUNTER_DOT = "feed_counter_dot"
		const val KEY_FEED_UNREAD_ONLY = "feed_unread_only"
		const val KEY_TRACKER_DOWNLOAD = "tracker_download"
		const val KEY_READER_ANIMATION = "reader_animation2"
		const val KEY_READER_CONTROLS = "reader_controls_order"
		private const val KEY_READER_CONTROLS_LEGACY = "reader_controls"
		const val KEY_READER_MODE = "reader_mode"
		const val KEY_EXPLORE_NOVEL_TAB_FIRST = "explore_novel_tab_first"
		const val KEY_EXPLORE_SINGLE_KIND = "explore_single_kind"
		const val KEY_EPUB_FONT_SIZE = "epub_font_size"
		const val KEY_EPUB_FONT_FAMILY = "epub_font_family"
		const val KEY_EPUB_LINE_HEIGHT = "epub_line_height"
		const val KEY_EPUB_PARAGRAPH_SPACING = "epub_paragraph_spacing"
		const val KEY_EPUB_HORIZONTAL_PADDING = "epub_horizontal_padding"
		const val KEY_EPUB_VERTICAL_PADDING = "epub_vertical_padding"
		const val KEY_EPUB_TEXT_ALIGN = "epub_text_align"
		const val KEY_EPUB_READING_MODE = "epub_reading_mode"
		const val KEY_EPUB_RTL = "epub_rtl"
		const val KEY_EPUB_PAGED_TAP_GESTURES = "epub_paged_tap_gestures"
		const val KEY_EPUB_TTS_SPEED = "epub_tts_speed"
		const val KEY_EPUB_TTS_VOICE = "epub_tts_voice_index"
		const val KEY_EPUB_TTS_SLOT_VOICES = "epub_tts_slot_voices_"
		const val KEY_EPUB_TTS_PITCH = "epub_tts_pitch"
		const val KEY_EPUB_PUBLISHER_STYLE = "epub_publisher_style"
		const val KEY_EPUB_BIONIC_READING = "epub_bionic_reading"
		const val KEY_EPUB_CHAPTER_DIVIDER = "epub_chapter_divider"
		const val KEY_EPUB_THEME = "epub_theme"
		const val KEY_EPUB_CUSTOM_BACKGROUND_COLOR = "epub_custom_background_color"
		const val KEY_EPUB_CUSTOM_TEXT_COLOR = "epub_custom_text_color"
		const val KEY_EPUB_CUSTOM_HIGHLIGHT_COLOR = "epub_custom_highlight_color"
		const val KEY_EPUB_CUSTOM_FONT_NAME = "epub_custom_font_name"
		const val KEY_EPUB_CUSTOM_FONT_REVISION = "epub_custom_font_revision"
		const val EPUB_CUSTOM_FONT_FILE = "epub_custom_font"
		const val KEY_READER_MODE_DETECT = "reader_mode_detect"
		const val KEY_READER_CROP = "reader_crop"
		const val KEY_READER_ROTATE_WIDE = "reader_rotate_wide"
		const val KEY_READER_ROTATE_WIDE_INVERT = "reader_rotate_wide_invert"
		const val KEY_READER_WIDE_SPLIT = "reader_wide_split"
		const val KEY_READER_WIDE_SPLIT_MANUAL = "reader_wide_split_manual"
		const val KEY_READER_DOUBLE_TAP_FILL = "reader_double_tap_fill"
		const val KEY_READER_SEAMLESS_STITCH = "reader_seamless_stitch"
		const val KEY_READER_TAP_ZONE_MODE = "reader_tap_zone_mode"
		const val KEY_MANGA_CARD_STYLE = "ui_manga_card_style"
		const val KEY_GRID_COLUMNS_PORTRAIT = "ui_grid_cols_portrait"
		const val KEY_GRID_COLUMNS_LANDSCAPE = "ui_grid_cols_landscape"
		const val KEY_CARD_CORNER_RADIUS_DP = "ui_card_corner_radius_dp"
		const val KEY_GRID_GUTTER_DENSITY = "ui_grid_gutter_density"
		const val KEY_COVER_ASPECT_RATIO = "ui_cover_aspect_ratio"
		const val KEY_BADGE_UNREAD = "ui_badge_unread"
		const val KEY_BADGE_DOWNLOADED = "ui_badge_downloaded"
		const val KEY_BADGE_SOURCE = "ui_badge_source"
		const val KEY_BADGE_PROGRESS_BAR = "ui_badge_progress_bar"
		const val KEY_NAV_COMPACT_HEIGHT = "ui_nav_compact_height"
		const val KEY_NAV_LABEL_VISIBILITY = "ui_nav_label_visibility"
		const val KEY_SWIPE_ACTIONS_ENABLED = "ui_swipe_actions_enabled"
		const val KEY_SELECTION_MENU_STYLE = "ui_selection_menu_style"
		const val KEY_READER_SCRUBBER_EDGE = "reader_scrubber_edge"
		const val KEY_DUPLICATE_WINNER_STRATEGY = "duplicate_winner_strategy"
		const val KEY_IGNORED_DUPLICATE_PAIRS = "duplicate_ignored_pairs"
		const val KEY_FEED_MODE = "feed_screen_mode"
		const val KEY_FEED_UPDATES_GRID_VIEW = "feed_updates_grid_view"
		const val KEY_HIDDEN_HUB_SECTIONS = "feed_hidden_hub_sections"
		const val KEY_SOURCE_BROWSE_GRID = "source_browse_grid"
		const val KEY_PROTECT_APP = "protect_app"
		const val KEY_PROTECT_APP_TIMEOUT = "protect_app_timeout"
		const val KEY_APP_PASSWORD = "app_password"
		const val KEY_APP_PASSWORD_SALT = "app_password_salt"
		private const val KEY_APP_PASSWORD_NUMERIC_OLD = "app_password_num"
		private const val KEY_PROTECT_APP_BIOMETRIC_OLD = "protect_app_bio"
		const val KEY_ZOOM_MODE = "zoom_mode"
		const val KEY_HISTORY_GROUPING = "history_grouping"
		const val KEY_UPDATED_GROUPING = "updated_grouping"
		const val KEY_PROGRESS_INDICATORS = "reading_indicator_enabled"
		const val KEY_DETAILS_UI = "details_ui"
		const val KEY_REVERSE_CHAPTERS = "reverse_chapters"
		const val KEY_GRID_VIEW_CHAPTERS = "grid_view_chapters"
		const val KEY_SORT_CHAPTERS_BY_NAME = "sort_chapters_by_name_"
		const val KEY_SORT_CHAPTERS_BY_DATE = "sort_chapters_by_date_"
		const val KEY_DEFAULT_BROWSE_SORT = "default_browse_sort"
		const val KEY_INCOGNITO_NSFW = "incognito_nsfw"
		const val KEY_PAGES_NUMBERS = "pages_numbers"
		const val KEY_SCREENSHOTS_POLICY = "screenshots_policy"
		const val KEY_SUGGESTIONS = "suggestions"
		const val KEY_SUGGESTIONS_WIFI_ONLY = "suggestions_wifi"
		const val KEY_SUGGESTIONS_EXCLUDE_NSFW = "suggestions_exclude_nsfw"
		const val KEY_SUGGESTIONS_EXCLUDE_NOVELS = "suggestions_exclude_novels"
		const val KEY_SUGGESTIONS_EXCLUDE_TAGS = "suggestions_exclude_tags"
		const val KEY_SUGGESTIONS_NOTIFICATIONS = "suggestions_notifications"
		const val KEY_DOWNLOADS_METERED_NETWORK = "downloads_metered_network"
		const val KEY_DOWNLOADS_FORMAT = "downloads_format"
		const val KEY_ALL_FAVOURITES_VISIBLE = "all_favourites_visible"
		const val KEY_DOH = "doh"
		const val KEY_MIHON_USER_AGENT = "mihon_user_agent"
		const val KEY_EXIT_CONFIRM = "exit_confirm"
		const val KEY_INCOGNITO_MODE = "incognito"
		const val KEY_READER_MULTITASK = "reader_multitask"
		const val KEY_READER_BAR = "reader_bar"
		const val KEY_CHAPTER_JUMP_DIALOG = "chapter_jump_dialog"
		const val KEY_READER_BACKGROUND = "reader_background"
		const val KEY_READER_SCREEN_ON = "reader_screen_on"
		const val KEY_SHORTCUTS = "dynamic_shortcuts"
		const val KEY_READER_OPTIMIZE = "reader_optimize"
		const val KEY_READER_UPSCALE = "reader_upscale"
		const val KEY_READER_SHADER_MODE = "reader_shader_mode"
		const val KEY_READER_SHADER_DESCREEN = "reader_shader_descreen"
		const val KEY_READER_SHADER_INK_LEVELS = "reader_shader_ink_levels"
		const val KEY_READER_SHADER_STRENGTH = "reader_shader_strength"
		const val KEY_FEED_HUB_MODE = "feed_hub_mode"
		const val KEY_EXPLORE_HOME_SOURCE = "explore_home_source"
		const val KEY_AI_MODE = "ai_mode"
		const val KEY_AI_REMOTE_URL = "ai_remote_url"
		const val KEY_AI_REMOTE_ENABLED = "ai_remote_enabled"
		const val KEY_AI_REMOTE_MODEL = "ai_remote_model"
		const val KEY_AI_GEMINI_MODEL = "ai_gemini_model"
		const val KEY_AI_SHOW_RECAP_CARD = "ai_show_recap_card"
		const val KEY_AI_INCLUDE_NOVEL_EXCERPT = "ai_include_novel_excerpt"
		const val KEY_AI_RECAP_DEPTH = "ai_recap_depth"
		const val KEY_AI_LOCAL_MODEL_ID = "ai_local_model_id"
		const val KEY_AI_LOCAL_ACCELERATOR = "ai_local_accelerator"
		const val KEY_AI_OCR_SOURCE_SCRIPT = "ai_ocr_source_script"
		const val KEY_AI_OCR_TARGET_LANGUAGE = "ai_ocr_target_language"
		const val KEY_NEURAL_UPSCALE_ENABLED = "neural_upscale_enabled"
		const val KEY_NEURAL_UPSCALE_MODEL_ID = "neural_upscale_model_id"
		const val KEY_NEURAL_UPSCALE_ACCELERATOR = "neural_upscale_accelerator"
		const val KEY_NEURAL_UPSCALE_PRELOAD = "neural_upscale_preload"
		const val KEY_LOCAL_LIST_ORDER = "local_order"
		const val KEY_HISTORY_ORDER = "history_order"
		const val KEY_FAVORITES_ORDER = "fav_order"
		const val KEY_CATEGORY_DEFAULT_ORDER = "category_default_order"
		const val KEY_CATEGORIES_ORDER = "categories_order"
		const val KEY_FAVORITES_PINNED = "fav_pinned_order_"
		const val KEY_FAVOURITES_DEFAULT_CATEGORY = "fav_default_category"
		const val KEY_FAVOURITES_QUICK_ADD = "fav_quick_add"
		const val KEY_WEBTOON_GAPS = "webtoon_gaps"
		const val KEY_WEBTOON_ZOOM = "webtoon_zoom"
		const val KEY_WEBTOON_ZOOM_OUT = "webtoon_zoom_out"
		const val KEY_WEBTOON_PULL_GESTURE = "webtoon_pull_gesture"
		const val KEY_PREFETCH_CONTENT = "prefetch_content"
		const val KEY_APP_LOCALE = "app_locale"
		const val KEY_SOURCES_GRID = "sources_grid"
		const val KEY_SOURCES_GRID_COLUMNS = "sources_grid_columns"
		const val KEY_TIPS_CLOSED = "tips_closed"

		/** One-time note in the favourite category picker for people updating: quick add went off and became opt-in. */
		const val TIP_QUICK_ADD = "quick_add_note"
		const val KEY_SSL_BYPASS = "ssl_bypass"
		const val DEFAULT_AUTOSCROLL_SPEED = 0.5f
		const val DEFAULT_AUTOSCROLL_PAGE_DELAY = 5

		const val KEY_READER_AUTOSCROLL_SPEED = "as_speed"
		const val KEY_READER_AUTOSCROLL_PAGE_DELAY = "as_page_delay"
		const val KEY_READER_AUTOSCROLL_FAB = "as_fab"
		const val KEY_READER_TTS_FAB = "tts_fab"
		const val KEY_PROXY_TYPE = "proxy_type_2"
		const val KEY_PROXY_ADDRESS = "proxy_address"
		const val KEY_PROXY_PORT = "proxy_port"
		const val KEY_PROXY_LOGIN = "proxy_login"
		const val KEY_PROXY_PASSWORD = "proxy_password"
		const val KEY_IMAGES_PROXY = "images_proxy_2"
		const val KEY_LOCAL_MANGA_DIRS = "local_manga_dirs"
		const val KEY_CONTENT_FILTER = "content_filter"
		const val KEY_DISABLE_NSFW_LEGACY = "no_nsfw"
		const val KEY_RELATED_MANGA = "related_manga"
		const val KEY_SCROBBLING_PROGRESS_SYNC = "scrobbling_progress_sync"
		const val KEY_NAV_MAIN = "nav_main"
		const val KEY_NAV_LABELS = "nav_labels"
		const val KEY_NAV_PINNED = "nav_pinned"
		const val KEY_NAV_LEGACY = "nav_legacy"
		const val KEY_BAR_BLUR = "bar_blur"
		const val KEY_MAIN_FAB = "main_fab"
		const val KEY_UPDATE_PROMPT_DISMISSED = "update_prompt_dismissed"
		const val KEY_32BIT_COLOR = "enhanced_colors"
		const val KEY_SOURCES_ORDER = "sources_sort_order"
		const val KEY_MIHON_PER_EXT_ACTIVE_LANG = "mihon_per_ext_active_lang"
		const val KEY_MIHON_HIDDEN_PACKAGES = "mihon_hidden_packages"
		const val KEY_HIDDEN_SOURCE_LANGUAGES = "hidden_source_languages"
		const val KEY_LN_HIDDEN_PLUGINS = "ln_hidden_plugins"
		const val KEY_EXTERNAL_EXTENSIONS_REPO_URL = "external_extensions_repo_url"
		const val KEY_MIHON_EXTENSION_REPOS = "mihon_extension_repos"
		const val KEY_MIHON_REPO_INFOS = "mihon_repo_infos"
		const val KEY_EXTENSION_STORE_REGISTRY = "extension_store_registry"
		const val KEY_EXTENSION_STORE_MIGRATED = "extension_store_migrated"
		const val KEY_CF_BRIGHTNESS = "cf_brightness"
		const val KEY_CF_CONTRAST = "cf_contrast"
		const val KEY_CF_INVERTED = "cf_inverted"
		const val KEY_CF_GRAYSCALE = "cf_grayscale"
		const val KEY_CF_BOOK = "cf_book"
		const val KEY_CF_WARMTH = "reader_cf_warmth"
		const val KEY_PAGES_TAB = "pages_tab"
		const val KEY_DETAILS_TAB = "details_tab"
		const val KEY_DETAILS_LAST_TAB = "details_last_tab"
		const val KEY_DETAILS_BACKDROP = "details_backdrop"
		const val KEY_DETAILS_BACKDROP_BLUR_AMOUNT = "details_backdrop_blur_amount"
		const val KEY_VERBOSE_LOGGING = "verbose_logging"
		const val KEY_READING_TIME = "reading_time"
		const val KEY_EYE_REMINDER = "eye_reminder"
		const val KEY_EYE_REMINDER_INTERVAL = "eye_reminder_interval"
		const val EYE_REMINDER_DEFAULT_INTERVAL = 20 * 60
		const val KEY_PAGES_SAVE_DIR = "pages_dir"
		const val KEY_PAGES_SAVE_ASK = "pages_dir_ask"
		const val KEY_STATS_ENABLED = "stats_on"
		const val KEY_SEARCH_SUGGESTION_TYPES = "search_suggest_types"
		const val KEY_SEARCH_QUICK_TAGS = "search_quick_tags"

		/** Genre names most extensions have as a filter, so a chip usually maps onto a real one. */
		private val DEFAULT_SEARCH_QUICK_TAGS = listOf(
			"Action", "Romance", "Comedy", "Fantasy", "Drama",
			"Adventure", "Isekai", "Slice of Life", "Horror", "Mystery",
		)
		const val KEY_QUICK_FILTER = "quick_filter"
		const val KEY_COLLAPSE_DESCRIPTION = "description_collapse"
		const val KEY_MANGA_LIST_BADGES = "manga_list_badges"
		const val KEY_NOVEL_SOURCE_IDS = "novel_source_ids"
		const val KEY_GLOBAL_SEARCH_NOVEL_SCOPE = "global_search_novel_scope"
		const val KEY_SEARCH_PINNED_ONLY = "search_pinned_only"
		const val KEY_SEARCH_LOCAL_ONLY = "search_local_only"
		const val KEY_SHIZUKU_INSTALLER = "shizuku_installer"
		const val KEY_PRIVATE_INSTALLER = "private_installer"
		const val KEY_AUTO_UPDATE_EXTENSIONS = "auto_update_extensions"
		const val KEY_EXTENSION_UPDATE_NOTIFICATIONS = "extension_update_notifications"
		const val KEY_EXTENSION_UPDATES_AVAILABLE = "extension_updates_available"
		const val KEY_LAST_EXTENSION_UPDATE_NOTIFICATION_TIME = "last_extension_update_notification_time"
		const val KEY_DISCORD_RPC = "discord_rpc"
		const val KEY_DISCORD_RPC_SKIP_NSFW = "discord_rpc_skip_nsfw"
		const val KEY_DISCORD_TOKEN = "discord_token"
		const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
		const val KEY_ONBOARDING_INSTALL_ID = "onboarding_install_id"
		const val KEY_READER_PAGES_COLUMNS = "reader_pages_grid_columns"
		const val KEY_FEED_GRID_COLUMNS_OVERRIDE = "feed_grid_columns_override"
		const val KEY_LIST_FAST_SCROLL = "ui_list_fast_scroll"
		const val KEY_LIST_FAST_SCROLL_LEFT = "ui_list_fast_scroll_left"
		const val KEY_QUICK_SCROLL_BUTTONS = "ui_quick_scroll_buttons"
		const val KEY_LAST_POSITION_PILL = "ui_last_position_pill"
		const val KEY_TRACKER_INTERVAL = "tracker_interval_v2"
		const val KEY_SUGGESTIONS_PROMPT_HANDLED = "suggestions_prompt_handled"
		const val KEY_DISMISSED_UPDATE_ID = "dismissed_github_update_id"
		const val KEY_LAST_UPDATE_CHECK_AT = "last_github_update_check_at"
		const val KEY_VISIBLE_NAV_TABS = "ui_visible_nav_tabs"
		const val KEY_AI_AUTO_UNLOAD_ON_READER = "ai_auto_unload_on_reader"
		const val KEY_NEURAL_MANGA_MODEL_ID = "neural_manga_default_model"
		const val KEY_NEURAL_WEBTOON_MODEL_ID = "neural_webtoon_default_model"
		const val KEY_READER_AMOLED_NIGHT = "reader_amoled_night"
		const val KEY_READER_AMBIENT_GLOW = "reader_ambient_glow"
		const val KEY_READER_DOUBLE_SHIFT_COVER = "reader_double_shift_cover"
		const val KEY_READER_STATUS_HUD_ENABLED = "reader_status_hud_enabled"
		const val KEY_READER_STATUS_HUD_PINNED = "reader_status_hud_pinned"
		const val KEY_READER_TOP_INFO_STRIP = "reader_top_info_strip"
		const val KEY_HIATUS_MONITOR_ENABLED = "hiatus_monitor_enabled"
		const val KEY_HIATUS_RETURNS_JSON = "hiatus_returns_json"
		const val KEY_AI_RESONANCE_ENABLED = "ai_resonance_enabled"
		const val KEY_AI_CHARACTER_CODEX_ENABLED = "ai_character_codex_enabled"
		const val KEY_AI_OCR_LENS_ENABLED = "ai_ocr_lens_enabled"
		const val KEY_GEMINI_ZERO_THINKING = "gemini_zero_thinking_enabled"
		const val KEY_NPU_LOOKAHEAD_PAGES = "npu_upscale_lookahead_pages"
		const val KEY_NPU_HIRES_POLICY = "npu_upscale_hires_policy"
		const val KEY_NPU_RAM_RESIDENCY = "npu_upscale_ram_residency"
		const val KEY_LOCAL_LLM_RAM_RESIDENCY = "local_llm_ram_residency"
		const val KEY_WHERE_WAS_I_PREFETCH_MODE = "where_was_i_prefetch_mode"
		const val KEY_CROSSWALK_LAST_SYNC_MS = "crosswalk_last_sync_ms"
		const val KEY_SMART_SEARCH_ALIASES_ENABLED = "smart_search_aliases_enabled"
		const val KEY_AUTO_CAPTURE_ALIASES_ON_ADD = "auto_capture_aliases_on_add"
		const val KEY_DB_BACKUP_BEFORE_COMPACT = "db_backup_before_compact"
		const val KEY_MIGRATION_TARGET_ORDER = "nemuri_migration_target_order"

		val DEFAULT_VISIBLE_NAV_TABS: Set<String> = setOf("LIBRARY", "HISTORY", "FEED", "EXPLORE", "ENHANCE")

		private const val SECRET_PROXY_PASSWORD = "proxy_password_enc"
		private const val SECRET_DISCORD_TOKEN = "discord_token_enc"

		/**
		 * Keys that must never leave the device: credentials, app-lock state and per-install ids.
		 * Stripped from local backups and cloud sync, both when writing and when applying.
		 */
		val SENSITIVE_BACKUP_KEYS = setOf(
			KEY_APP_PASSWORD,
			KEY_APP_PASSWORD_SALT,
			KEY_APP_PASSWORD_NUMERIC_OLD,
			KEY_PROTECT_APP,
			KEY_PROTECT_APP_TIMEOUT,
			KEY_PROTECT_APP_BIOMETRIC_OLD,
			KEY_PROXY_PASSWORD,
			KEY_PROXY_LOGIN,
			KEY_DISCORD_TOKEN,
			KEY_INCOGNITO_MODE,
			KEY_ONBOARDING_COMPLETED,
			KEY_ONBOARDING_INSTALL_ID,
		)

		/**
		 * Kept out of local backups (and sync, through [SYNC_LOCAL_KEYS]): folder access and installers that
		 * only work on this device, a font file the backup doesn't carry, a login token and install state.
		 */
		val BACKUP_LOCAL_KEYS = setOf(
			KEY_LOCAL_STORAGE,
			KEY_LOCAL_MANGA_DIRS,
			KEY_PAGES_SAVE_DIR,
			KEY_EPUB_CUSTOM_FONT_NAME,
			KEY_EPUB_CUSTOM_FONT_REVISION,
			KEY_BACKUP_PERIODICAL_ENABLED,
			KEY_BACKUP_PERIODICAL_OUTPUT,
			KEY_SHIZUKU_INSTALLER,
			KEY_PRIVATE_INSTALLER,
			KEY_DISCORD_TOKEN,
			KEY_EXTENSION_UPDATES_AVAILABLE,
			KEY_LAST_EXTENSION_UPDATE_NOTIFICATION_TIME,
			KEY_APP_VERSION,
			KEY_AI_LOCAL_MODEL_ID,
			KEY_AI_LOCAL_ACCELERATOR,
			KEY_GRID_COLUMNS_PORTRAIT,
			KEY_GRID_COLUMNS_LANDSCAPE,
			KEY_UI_SCALE,
			KEY_NEURAL_UPSCALE_ENABLED,
			KEY_NEURAL_UPSCALE_MODEL_ID,
			KEY_NEURAL_UPSCALE_ACCELERATOR,
			KEY_NEURAL_UPSCALE_PRELOAD,
		)

		/**
		 * Kept out of Drive sync (but not backups, except [BACKUP_LOCAL_KEYS]): every user-facing setting syncs except app lock
		 * ([SENSITIVE_BACKUP_KEYS]). What stays here only makes sense on this device (storage folders,
		 * installer capabilities, a font file) or is written by the app itself (caches, one-shot flags),
		 * where syncing would make background writes look like user edits.
		 */
		private val SYNC_LOCAL_KEYS = setOf(
			KEY_UI_SCALE_RESET,
			KEY_NAV_PINNED_RESET,
			KEY_SEARCH_SUGGESTIONS_RESET,
			KEY_FAVOURITES_QUICK_ADD_RESET,
			KEY_LOCAL_STORAGE,
			KEY_LOCAL_MANGA_DIRS,
			KEY_PAGES_SAVE_DIR,
			KEY_EPUB_CUSTOM_FONT_NAME,
			KEY_EPUB_CUSTOM_FONT_REVISION,
			KEY_BACKUP_PERIODICAL_ENABLED,
			KEY_BACKUP_PERIODICAL_OUTPUT,
			KEY_BACKUP_PERIODICAL_FREQ,
			KEY_BACKUP_PERIODICAL_TRIM,
			KEY_BACKUP_PERIODICAL_COUNT,
			KEY_SHIZUKU_INSTALLER,
			KEY_PRIVATE_INSTALLER,
			KEY_WEBTOON_ZOOM_OUT, // depends on the screen size
			KEY_FAVOURITES_DEFAULT_CATEGORY, // a category id, which is different on every device
			KEY_FAVOURITES_QUICK_ADD, // goes with the category above
			KEY_DISCORD_TOKEN,
			KEY_EXTENSION_UPDATES_AVAILABLE,
			KEY_LAST_EXTENSION_UPDATE_NOTIFICATION_TIME,
			KEY_MIHON_REPO_INFOS,
			KEY_EXTENSION_STORE_REGISTRY, // synced store by store instead (SyncedStores)
			KEY_EXTENSION_STORE_MIGRATED,
			KEY_NOVEL_SOURCE_IDS,
			KEY_DETAILS_LAST_TAB,
			KEY_APP_VERSION,
			KEY_UPDATE_PROMPT_DISMISSED,
			KEY_PRELOAD_POLICIES_RESET,
			KEY_AI_MODE,
			KEY_AI_REMOTE_URL,
			KEY_AI_REMOTE_MODEL,
			KEY_AI_GEMINI_MODEL,
			KEY_AI_LOCAL_MODEL_ID,
			KEY_AI_LOCAL_ACCELERATOR,
			KEY_GRID_COLUMNS_PORTRAIT,
			KEY_GRID_COLUMNS_LANDSCAPE,
			KEY_UI_SCALE,
			KEY_NEURAL_UPSCALE_ENABLED,
			KEY_NEURAL_UPSCALE_MODEL_ID,
			KEY_NEURAL_UPSCALE_ACCELERATOR,
			KEY_NEURAL_UPSCALE_PRELOAD,
		)

		fun isSyncableKey(key: String): Boolean = key !in SENSITIVE_BACKUP_KEYS &&
			key !in SYNC_LOCAL_KEYS &&
			!key.startsWith(KEY_LIST_CHECKPOINT + '_') // per-list scroll positions

		// keys for non-persistent preferences
		const val KEY_APP_VERSION = "app_version"
		const val KEY_CLEAR_MANGA_DATA = "manga_data_clear"
		const val KEY_WEBVIEW_CLEAR = "webview_clear"
		const val KEY_BACKUP_PERIODICAL_ENABLED = "backup_periodic"
		const val KEY_BACKUP_PERIODICAL_OUTPUT = "backup_periodic_output"
		const val KEY_BACKUP_PERIODICAL_FREQ = "backup_periodic_freq"
		const val KEY_BACKUP_PERIODICAL_TRIM = "backup_periodic_trim"
		const val KEY_BACKUP_PERIODICAL_COUNT = "backup_periodic_count"

		// old keys are for migration only
		private const val KEY_IMAGES_PROXY_OLD = "images_proxy"
		private const val KEY_PRELOAD_POLICIES_RESET = "preload_policies_reset_v1"
		private const val KEY_NAV_PINNED_RESET = "nav_pinned_reset_v1"
		private const val KEY_SEARCH_SUGGESTIONS_RESET = "search_suggestions_reset_v1"
		private const val KEY_FAVOURITES_QUICK_ADD_RESET = "fav_quick_add_reset_v1"

		// values
		private const val READER_CROP_PAGED = 1
		private const val READER_CROP_WEBTOON = 2
	}
}
