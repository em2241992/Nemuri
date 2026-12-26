package org.nemuri.app.navigation

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import org.koitharu.kotatsu.core.db.DatabaseMaintenanceManager
import org.koitharu.kotatsu.core.db.DatabaseMaintenanceRunState
import org.koitharu.kotatsu.core.github.AppUpdateRepository
import org.koitharu.kotatsu.core.github.AppVersion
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
	private val favouritesRepositoryProvider: Provider<FavouritesRepository>,
	private val appUpdateRepository: AppUpdateRepository,
	databaseMaintenanceManager: DatabaseMaintenanceManager,
	val toastManager: NemuriToastManager,
) : ViewModel() {

	val dbMaintenanceRunState: StateFlow<DatabaseMaintenanceRunState> = databaseMaintenanceManager.runState
	val navController = NemuriNavController()
	private val destinationStores = HashMap<String, ViewModelStore>()
	private val onboardingGuardResolved = MutableStateFlow(settings.hasOnboardingDecisionRecorded)

	fun getOrCreateDestinationStore(key: String): ViewModelStore =
		destinationStores.getOrPut(key) { ViewModelStore() }

	fun clearDestinationStore(key: String) {
		destinationStores.remove(key)?.clear()
	}

	fun pruneDestinationStores(activeKeys: Set<String>) {
		val iterator = destinationStores.entries.iterator()
		while (iterator.hasNext()) {
			val entry = iterator.next()
			if (entry.key !in activeKeys) {
				entry.value.clear()
				iterator.remove()
			}
		}
	}

	override fun onCleared() {
		destinationStores.values.forEach { it.clear() }
		destinationStores.clear()
		super.onCleared()
	}

	val updatePromptVersion: StateFlow<AppVersion?> = appUpdateRepository.observeUpdatePromptVersion()
	val isDownloadingAppUpdate: StateFlow<Boolean> = appUpdateRepository.observeIsDownloading()
	val appUpdateDownloadProgress: StateFlow<Float?> = appUpdateRepository.observeDownloadProgress()
	val appUpdateDownloadedBytes: StateFlow<Long> = appUpdateRepository.observeDownloadedBytes()
	val pendingAppInstall: StateFlow<Pair<AppVersion, File>?> = appUpdateRepository.observePendingInstall()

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
		viewModelScope.launch(Dispatchers.IO) {
			delay(1_800L)
			appUpdateRepository.fetchUpdateResult(force = false)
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

	private val lastSyncedShortcutKey = AtomicReference<Pair<List<Long>, Boolean>?>(null)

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
		.onEach { state ->
			val key = state.recentReads.take(3).map { it.id } to state.isIncognito
			if (lastSyncedShortcutKey.getAndSet(key) != key) {
				NemuriLauncherShortcuts.syncRecentReadShortcuts(
					context = appContext,
					recentReads = state.recentReads,
					isIncognito = state.isIncognito,
					resolveCoverFile = { manga -> coverVaultManagerProvider.get().getShelfThumbFile(manga.coverUrl) },
				)
			}
		}
		.flowOn(Dispatchers.IO)
		.stateIn(
			scope = viewModelScope,
			started = SharingStarted.WhileSubscribed(60_000L),
			initialValue = NemuriShellUiState(
				themeMode = settings.theme,
				isAmoled = settings.isAmoledTheme,
				colorScheme = settings.colorScheme,
				isIncognito = settings.isIncognitoModeEnabled,
				isOnboardingCompleted = if (settings.hasOnboardingDecisionRecorded) settings.isOnboardingCompleted else true,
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

	fun checkAppUpdateIfDue() {
		viewModelScope.launch(Dispatchers.IO) {
			appUpdateRepository.fetchUpdateResult(force = false)
		}
	}

	fun isUpdateApkCached(version: AppVersion): Boolean = appUpdateRepository.isApkCachedAndValid(version)

	fun startAppUpdateInstall(version: AppVersion) {
		viewModelScope.launch(Dispatchers.IO) {
			appUpdateRepository.downloadAndInstallUpdate(version).onFailure { err ->
				if (err !is CancellationException) {
					toastManager.show(err.localizedMessage ?: "Failed to download update")
				}
			}
		}
	}

	fun cancelAppUpdateDownload() {
		appUpdateRepository.cancelDownload()
	}

	fun snoozeAppUpdatePrompt() {
		appUpdateRepository.snoozeUpdatePrompt()
	}

	fun skipAppUpdateVersion(version: AppVersion) {
		appUpdateRepository.dismissUpdate(version.id)
	}

	fun consumePendingAppInstall() {
		appUpdateRepository.consumePendingInstall()
	}

	suspend fun resolveShortcutManga(mangaId: Long): Manga? {
		if (mangaId == 0L) return null
		uiState.value.recentReads.firstOrNull { it.id == mangaId }?.let { return it }
		return withContext(Dispatchers.IO) {
			runCatching { mangaDataRepository.findMangaById(mangaId, withChapters = false) }.getOrNull()
		}
	}

	private data class ContentTelemetry(
		val unreadFeedCount: Int,
		val hasExtensionUpdates: Boolean,
		val recentReads: List<Manga>,
	)
}
