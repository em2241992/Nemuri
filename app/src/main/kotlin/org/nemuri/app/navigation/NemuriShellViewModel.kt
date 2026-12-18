package org.nemuri.app.navigation

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ColorScheme
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreManager
import org.koitharu.kotatsu.tracker.domain.TrackingRepository
import org.nemuri.app.core.cache.ChapterPageManifestCache
import org.nemuri.app.core.cache.MangaSeedCache
import org.nemuri.app.core.cover.CoverVaultManager
import org.nemuri.app.ui.components.NemuriToastManager
import javax.inject.Inject
import javax.inject.Provider

@Immutable
data class NemuriShellUiState(
	val themeMode: Int,
	val isAmoled: Boolean,
	val colorScheme: ColorScheme,
	val isIncognito: Boolean,
	val isOnboardingCompleted: Boolean = true,
	val unreadFeedCount: Int = 0,
	val hasExtensionUpdates: Boolean = false,
	val recentReads: List<Manga> = emptyList(),
)

private data class ThemeAndBehaviorPrefs(
	val themeMode: Int,
	val isAmoled: Boolean,
	val colorScheme: ColorScheme,
	val isIncognito: Boolean,
	val isOnboardingCompleted: Boolean,
)

@HiltViewModel
class NemuriShellViewModel @Inject constructor(
	@ApplicationContext private val appContext: Context,
	private val settings: AppSettings,
	private val mangaDataRepository: MangaDataRepository,
	private val coverVaultManagerProvider: Provider<CoverVaultManager>,
	trackingRepository: TrackingRepository,
	extensionStoreManager: ExtensionStoreManager,
	historyRepository: HistoryRepository,
	favouritesRepositoryProvider: Provider<FavouritesRepository>,
	val toastManager: NemuriToastManager,
) : ViewModel() {

	val navController = NemuriNavController()
	private val destinationStores = HashMap<String, ViewModelStore>()
	private val onboardingGuardResolved = MutableStateFlow(settings.hasOnboardingDecisionRecorded)

	fun getOrCreateDestinationStore(key: String): ViewModelStore =
		destinationStores.getOrPut(key) { ViewModelStore() }

	fun clearDestinationStore(key: String) {
		destinationStores.remove(key)?.clear()
	}

	override fun onCleared() {
		destinationStores.values.forEach { it.clear() }
		destinationStores.clear()
		super.onCleared()
	}

	init {
		viewModelScope.launch(Dispatchers.IO) {
			if (!settings.hasOnboardingDecisionRecorded) {
				val hasExistingUserLibraryOrHistory = runCatching {
					val favCount = favouritesRepositoryProvider.get().observeMangaCount().first()
					val hasHistory = historyRepository.observeAll(1).first().isNotEmpty()
					favCount > 0 || hasHistory
				}.getOrDefault(false)
				if (hasExistingUserLibraryOrHistory) {
					settings.isOnboardingCompleted = true
				}
				onboardingGuardResolved.value = true
			}
		}
	}

	private val prefStateFlow = combine(
		settings.observeChanges()
			.filter { key ->
				key == null ||
					key == AppSettings.KEY_THEME ||
					key == AppSettings.KEY_THEME_AMOLED ||
					key == AppSettings.KEY_COLOR_THEME ||
					key == AppSettings.KEY_INCOGNITO_MODE ||
					key == AppSettings.KEY_ONBOARDING_COMPLETED ||
					key == AppSettings.KEY_ONBOARDING_INSTALL_ID
			}
			.onStart { emit(null) },
		onboardingGuardResolved,
	) { _, guardResolved ->
		val effectiveOnboardingCompleted = if (guardResolved || settings.hasOnboardingDecisionRecorded) {
			settings.isOnboardingCompleted
		} else {
			true
		}
		ThemeAndBehaviorPrefs(
			themeMode = settings.theme,
			isAmoled = settings.isAmoledTheme,
			colorScheme = settings.colorScheme,
			isIncognito = settings.isIncognitoModeEnabled,
			isOnboardingCompleted = effectiveOnboardingCompleted,
		)
	}

	private val contentStatsFlow = combine(
		trackingRepository.observeUnreadUpdatesCount(),
		extensionStoreManager.hasUpdates,
		historyRepository.observeAll(4),
	) { unreadFeed, hasUpdates, recent ->
		ContentTelemetry(
			unreadFeedCount = unreadFeed,
			hasExtensionUpdates = hasUpdates,
			recentReads = recent,
		)
	}

	val uiState: StateFlow<NemuriShellUiState> = combine(
		prefStateFlow,
		contentStatsFlow,
	) { prefs, content ->
		NemuriShellUiState(
			themeMode = prefs.themeMode,
			isAmoled = prefs.isAmoled,
			colorScheme = prefs.colorScheme,
			isIncognito = prefs.isIncognito,
			isOnboardingCompleted = prefs.isOnboardingCompleted,
			unreadFeedCount = content.unreadFeedCount,
			hasExtensionUpdates = content.hasExtensionUpdates,
			recentReads = content.recentReads,
		)
	}
		.flowOn(Dispatchers.IO)
		.stateIn(
			scope = viewModelScope,
			started = SharingStarted.WhileSubscribed(5_000L),
			initialValue = NemuriShellUiState(
				themeMode = settings.theme,
				isAmoled = settings.isAmoledTheme,
				colorScheme = settings.colorScheme,
				isIncognito = settings.isIncognitoModeEnabled,
				isOnboardingCompleted = if (settings.hasOnboardingDecisionRecorded) {
					settings.isOnboardingCompleted
				} else {
					true
				},
			),
		)

	fun completeOnboarding() {
		settings.isOnboardingCompleted = true
	}

	fun toggleIncognito() {
		val next = !settings.isIncognitoModeEnabled
		settings.isIncognitoModeEnabled = next
		if (!next) {
			ChapterPageManifestCache.clear()
			MangaSeedCache.clear()
		}
		toastManager.show(if (next) "Incognito mode enabled" else "Incognito mode disabled")
	}

	fun showToast(message: String) {
		toastManager.show(message)
	}

	suspend fun resolveShortcutManga(mangaId: Long): Manga? {
		if (mangaId == 0L) return null
		uiState.value.recentReads.firstOrNull { it.id == mangaId }?.let { return it }
		return withContext(Dispatchers.IO) {
			runCatching { mangaDataRepository.findMangaById(mangaId, withChapters = false) }.getOrNull()
		}
	}

	init {
		viewModelScope.launch(Dispatchers.IO) {
			uiState
				.map { state -> state.recentReads.take(3).map { it.id } to state.isIncognito }
				.distinctUntilChanged()
				.collect { (_, isIncognito) ->
					NemuriLauncherShortcuts.syncRecentReadShortcuts(
						context = appContext,
						recentReads = uiState.value.recentReads,
						isIncognito = isIncognito,
						resolveCoverFile = { manga -> coverVaultManagerProvider.get().getShelfThumbFile(manga.coverUrl) },
					)
				}
		}
	}

	private data class ContentTelemetry(
		val unreadFeedCount: Int,
		val hasExtensionUpdates: Boolean,
		val recentReads: List<Manga>,
	)
}
