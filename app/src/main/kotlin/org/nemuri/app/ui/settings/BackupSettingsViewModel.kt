package org.nemuri.app.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.backup.MihonBackupExporter
import org.koitharu.kotatsu.backup.MihonBackupManager
import org.koitharu.kotatsu.backup.local.data.LocalBackupRepository
import org.koitharu.kotatsu.backup.local.domain.BackupSection
import org.koitharu.kotatsu.backup.local.domain.BackupUtils
import org.koitharu.kotatsu.backup.local.domain.ExternalBackupStorage
import org.koitharu.kotatsu.backup.local.ui.periodical.PeriodicalBackupWorker
import org.koitharu.kotatsu.core.db.DatabaseMaintenanceManager
import org.koitharu.kotatsu.core.db.SafetyBackupEntry
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.kotatsumigration.domain.KotatsuMigrationUseCase
import org.koitharu.kotatsu.kotatsumigration.ui.KotatsuMigrationService
import org.nemuri.app.ui.components.NemuriToastManager
import java.io.IOException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Provider

@androidx.compose.runtime.Immutable
data class MihonBackupPreview(
	val uri: Uri,
	val report: MihonBackupManager.RestoreReport,
)

@androidx.compose.runtime.Immutable
data class BackupSettingsUiState(
	val isWorking: Boolean = false,
	val workingMessage: String? = null,
	val progressFraction: Float? = null,
	val lastSummary: String? = null,
	val isErrorSummary: Boolean = false,
	val pendingNemuriRestoreUri: Uri? = null,
	val pendingMihonPreview: MihonBackupPreview? = null,
	val isPeriodicalEnabled: Boolean = false,
	val periodicalDirText: String? = null,
	val periodicalFrequencyIndex: Int = 3,
	val isPeriodicalTrimEnabled: Boolean = true,
	val periodicalKeepCount: Int = 10,
	val safetyBackups: List<SafetyBackupEntry> = emptyList(),
)

@HiltViewModel
class BackupSettingsViewModel @Inject constructor(
	@ApplicationContext private val context: Context,
	private val settings: AppSettings,
	private val localBackupRepositoryProvider: Provider<LocalBackupRepository>,
	private val mihonBackupManagerProvider: Provider<MihonBackupManager>,
	private val mihonBackupExporterProvider: Provider<MihonBackupExporter>,
	private val externalBackupStorageProvider: Provider<ExternalBackupStorage>,
	private val periodicalBackupScheduler: PeriodicalBackupWorker.Scheduler,
	private val kotatsuMigrationUseCaseProvider: Provider<KotatsuMigrationUseCase>,
	private val databaseMaintenanceManager: DatabaseMaintenanceManager,
	val toastManager: NemuriToastManager,
) : ViewModel() {

	private data class WorkingState(
		val isWorking: Boolean = false,
		val workingMessage: String? = null,
		val progressFraction: Float? = null,
		val lastSummary: String? = null,
		val isErrorSummary: Boolean = false,
		val pendingNemuriRestoreUri: Uri? = null,
		val pendingMihonPreview: MihonBackupPreview? = null,
	)

	private val workingState = MutableStateFlow(WorkingState())
	private val safetyBackupsFlow = MutableStateFlow<List<SafetyBackupEntry>>(emptyList())
	private var activeBackupJob: Job? = null

	init {
		refreshSafetyBackups()
	}

	fun refreshSafetyBackups() {
		viewModelScope.launch(Dispatchers.IO) {
			safetyBackupsFlow.value = databaseMaintenanceManager.listSafetyBackups()
		}
	}

	fun beginSafetyBackupRestore(entry: SafetyBackupEntry) {
		beginNemuriRestore(Uri.fromFile(entry.file))
	}

	fun exportSafetyBackup(entry: SafetyBackupEntry, destinationUri: Uri) {
		if (workingState.value.isWorking) return
		activeBackupJob = viewModelScope.launch {
			workingState.value = workingState.value.copy(
				isWorking = true,
				workingMessage = "Exporting safety backup…",
				progressFraction = null,
			)
			val result = runCatching {
				withContext(Dispatchers.IO) {
					val output = context.contentResolver.openOutputStream(destinationUri)
						?: throw IOException("Could not open destination file")
					entry.file.inputStream().use { input ->
						output.use { out -> input.copyTo(out) }
					}
				}
			}
			result.onSuccess {
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = "Safety backup exported (${entry.name}).",
					isErrorSummary = false,
				)
				toastManager.show("Safety backup exported")
			}.onFailure { err ->
				if (err is CancellationException) throw err
				val msg = err.localizedMessage ?: "Failed to export safety backup"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = msg,
					isErrorSummary = true,
				)
				toastManager.show(msg)
			}
		}
	}

	fun deleteSafetyBackup(entry: SafetyBackupEntry) {
		viewModelScope.launch(Dispatchers.IO) {
			val deleted = databaseMaintenanceManager.deleteSafetyBackup(entry.file)
			safetyBackupsFlow.value = databaseMaintenanceManager.listSafetyBackups()
			toastManager.show(
				if (deleted) "Deleted safety backup" else "Could not delete safety backup",
			)
		}
	}

	fun cancelActiveOperation() {
		activeBackupJob?.cancel()
		activeBackupJob = null
		workingState.value = workingState.value.copy(
			isWorking = false,
			workingMessage = null,
			progressFraction = null,
			lastSummary = "Backup operation cancelled.",
			isErrorSummary = false,
		)
		toastManager.show("Operation cancelled")
	}

	val uiState: StateFlow<BackupSettingsUiState> = combine(
		workingState,
		safetyBackupsFlow,
		settings.observeChanges().onStart { emit(null) },
	) { work, safetyBackups, _ ->
		BackupSettingsUiState(
			isWorking = work.isWorking,
			workingMessage = work.workingMessage,
			progressFraction = work.progressFraction,
			lastSummary = work.lastSummary,
			isErrorSummary = work.isErrorSummary,
			pendingNemuriRestoreUri = work.pendingNemuriRestoreUri,
			pendingMihonPreview = work.pendingMihonPreview,
			isPeriodicalEnabled = settings.isPeriodicalBackupEnabled,
			periodicalDirText = settings.periodicalBackupDirectory?.let(::formatBackupDirUri),
			periodicalFrequencyIndex = settings.periodicalBackupFrequencyIndex,
			isPeriodicalTrimEnabled = settings.isPeriodicalBackupTrimEnabled,
			periodicalKeepCount = settings.periodicalBackupKeepCount,
			safetyBackups = safetyBackups,
		)
	}.stateIn(
		scope = viewModelScope,
		started = SharingStarted.WhileSubscribed(60_000L),
		initialValue = BackupSettingsUiState(),
	)

	fun suggestedNemuriFileName(): String = BackupUtils.generateFileName(context)

	fun suggestedMihonFileName(): String = MihonBackupExporter.generateFileName()

	fun exportNemuriBackup(uri: Uri) {
		if (workingState.value.isWorking) return
		activeBackupJob = viewModelScope.launch {
			workingState.value = workingState.value.copy(
				isWorking = true,
				workingMessage = "Creating Nemuri backup…",
				progressFraction = null,
			)
			val result = runCatching {
				withContext(Dispatchers.IO) {
					val output = context.contentResolver.openOutputStream(uri)
						?: throw IOException("Could not open destination file")
					val collector = FlowCollector<org.koitharu.kotatsu.core.util.progress.Progress> { p ->
						workingState.value = workingState.value.copy(
							progressFraction = if (p.isIndeterminate) null else p.percent.coerceIn(0f, 1f),
						)
					}
					output.use { out ->
						ZipOutputStream(out).use { zip ->
							localBackupRepositoryProvider.get().createBackup(zip, collector)
						}
					}
				}
			}
			result.onSuccess {
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = "Nemuri backup (.bk.zip) exported successfully.",
					isErrorSummary = false,
				)
				toastManager.show("Backup exported")
			}.onFailure { err ->
				if (err is CancellationException) throw err
				val msg = err.localizedMessage ?: "Backup export failed"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = msg,
					isErrorSummary = true,
				)
				toastManager.show(msg)
			}
		}
	}

	fun beginNemuriRestore(uri: Uri) {
		workingState.value = workingState.value.copy(pendingNemuriRestoreUri = uri)
	}

	fun cancelNemuriRestore() {
		workingState.value = workingState.value.copy(pendingNemuriRestoreUri = null)
	}

	fun confirmNemuriRestore(selectedSections: Set<BackupSection>) {
		val uri = workingState.value.pendingNemuriRestoreUri ?: return
		if (workingState.value.isWorking) return
		workingState.value = workingState.value.copy(
			pendingNemuriRestoreUri = null,
			isWorking = true,
			workingMessage = "Restoring Nemuri backup…",
			progressFraction = null,
		)
		activeBackupJob = viewModelScope.launch {
			val result = runCatching {
				withContext(Dispatchers.IO) {
					val input = context.contentResolver.openInputStream(uri)
						?: throw IOException("Could not open backup archive")
					val collector = FlowCollector<org.koitharu.kotatsu.core.util.progress.Progress> { p ->
						val pct = p.percent
						workingState.value = workingState.value.copy(
							progressFraction = if (p.isIndeterminate || !pct.isFinite()) null else pct.coerceIn(0f, 1f),
						)
					}
					val sectionsToRestore = selectedSections + BackupSection.INDEX
					val composite = input.buffered().use { stream ->
						ZipInputStream(stream).use { zip ->
							localBackupRepositoryProvider.get().restoreBackup(zip, sectionsToRestore, collector)
						}
					}
					val legacyKotatsuCount = if (!composite.isAllFailed) {
						runCatching {
							val candidates = kotatsuMigrationUseCaseProvider.get().scan()
							if (candidates.isNotEmpty()) {
								KotatsuMigrationService.start(context.applicationContext)
							}
							candidates.size
						}.getOrDefault(0)
					} else {
						0
					}
					composite to legacyKotatsuCount
				}
			}
			result.onSuccess { (composite, legacyKotatsuCount) ->
				val migrationNote = if (legacyKotatsuCount > 0) {
					" Started migrating $legacyKotatsuCount legacy Kotatsu title(s) to Mihon extensions."
				} else {
					""
				}
				val summary = when {
					composite.isAllSuccess -> "Restored backup (${composite.size} entries processed).$migrationNote"
					composite.isAllFailed -> {
						val reason = composite.failures.firstOrNull()?.localizedMessage
						if (!reason.isNullOrBlank()) {
							"Restore failed: $reason"
						} else {
							"Restore failed (${composite.failures.size} error(s))."
						}
					}
					else -> "Restored with ${composite.failures.size} warning(s) out of ${composite.size} entries.$migrationNote"
				}
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = summary,
					isErrorSummary = composite.isAllFailed,
				)
				toastManager.show("Backup restore finished")
			}.onFailure { err ->
				if (err is CancellationException) throw err
				val msg = err.localizedMessage ?: "Restore failed"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = msg,
					isErrorSummary = true,
				)
				toastManager.show(msg)
			}
		}
	}

	fun exportMihonBackup(uri: Uri) {
		if (workingState.value.isWorking) return
		activeBackupJob = viewModelScope.launch {
			workingState.value = workingState.value.copy(
				isWorking = true,
				workingMessage = "Exporting Mihon backup (.tachibk)…",
				progressFraction = null,
			)
			val result = runCatching {
				withContext(Dispatchers.IO) {
					mihonBackupExporterProvider.get().export(uri)
				}
			}
			result.onSuccess { report ->
				val msg = "Exported ${report.exportedCount} title(s) to .tachibk" +
					if (report.skippedCount > 0) " (${report.skippedCount} skipped)" else ""
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					lastSummary = msg,
					isErrorSummary = false,
				)
				toastManager.show("Mihon backup exported")
			}.onFailure { err ->
				if (err is CancellationException) throw err
				val msg = err.localizedMessage ?: "Mihon export failed"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					lastSummary = msg,
					isErrorSummary = true,
				)
				toastManager.show(msg)
			}
		}
	}

	fun analyzeMihonBackup(uri: Uri) {
		if (workingState.value.isWorking) return
		activeBackupJob = viewModelScope.launch {
			workingState.value = workingState.value.copy(
				isWorking = true,
				workingMessage = "Inspecting .tachibk backup…",
				progressFraction = null,
			)
			val result = runCatching {
				withContext(Dispatchers.IO) {
					mihonBackupManagerProvider.get().analyzeBackup(uri)
				}
			}
			result.onSuccess { report ->
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					pendingMihonPreview = MihonBackupPreview(uri = uri, report = report),
				)
			}.onFailure { err ->
				if (err is CancellationException) throw err
				val msg = err.localizedMessage ?: "Could not inspect .tachibk file"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					lastSummary = msg,
					isErrorSummary = true,
				)
				toastManager.show(msg)
			}
		}
	}

	fun cancelMihonImport() {
		workingState.value = workingState.value.copy(pendingMihonPreview = null)
	}

	fun confirmMihonImport(options: MihonBackupManager.Options) {
		val preview = workingState.value.pendingMihonPreview ?: return
		if (workingState.value.isWorking) return
		workingState.value = workingState.value.copy(
			pendingMihonPreview = null,
			isWorking = true,
			workingMessage = "Importing Mihon backup…",
			progressFraction = null,
		)
		activeBackupJob = viewModelScope.launch {
			val result = runCatching {
				withContext(Dispatchers.IO) {
					mihonBackupManagerProvider.get().restoreBackup(preview.uri, options)
				}
			}
			result.onSuccess { report ->
				val missingSuffix = if (report.missingSources.isNotEmpty()) {
					"\nMissing sources (${report.missingSources.size}): ${report.missingSources.take(5).joinToString()}"
				} else {
					""
				}
				val summary = "Imported ${report.restoredMangaCount} title(s) and ${report.restoredTrackingCount} tracker link(s).$missingSuffix"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					lastSummary = summary,
					isErrorSummary = false,
				)
				toastManager.show("Imported ${report.restoredMangaCount} titles")
			}.onFailure { err ->
				if (err is CancellationException) throw err
				val msg = err.localizedMessage ?: "Mihon import failed"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					lastSummary = msg,
					isErrorSummary = true,
				)
				toastManager.show(msg)
			}
		}
	}

	// Scheduled backups
	fun setPeriodicalEnabled(enabled: Boolean) {
		settings.setPeriodicalBackupEnabled(enabled)
		viewModelScope.launch {
			runCatching {
				if (enabled && settings.periodicalBackupDirectory != null) {
					periodicalBackupScheduler.schedule()
				} else if (!enabled) {
					periodicalBackupScheduler.unschedule()
				}
			}
		}
	}

	fun setPeriodicalDirectory(uri: Uri?) {
		if (uri == null) return
		runCatching {
			context.contentResolver.takePersistableUriPermission(
				uri,
				Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
			)
		}
		settings.periodicalBackupDirectory = uri
		if (settings.isPeriodicalBackupEnabled) {
			viewModelScope.launch {
				runCatching { periodicalBackupScheduler.schedule() }
			}
		}
		toastManager.show("Backup folder updated")
	}

	fun setPeriodicalFrequencyIndex(index: Int) {
		settings.setPeriodicalBackupFrequencyIndex(index)
		if (settings.isPeriodicalBackupEnabled && settings.periodicalBackupDirectory != null) {
			viewModelScope.launch {
				runCatching { periodicalBackupScheduler.schedule() }
			}
		}
	}

	fun setPeriodicalTrim(enabled: Boolean, maxCount: Int) {
		settings.setPeriodicalBackupTrim(enabled, maxCount)
	}

	fun runPeriodicalBackupNow() {
		if (workingState.value.isWorking) return
		if (settings.periodicalBackupDirectory == null) {
			toastManager.show("Select a backup folder first")
			return
		}
		workingState.value = workingState.value.copy(
			isWorking = true,
			workingMessage = "Running scheduled backup now…",
			progressFraction = null,
		)
		activeBackupJob = viewModelScope.launch {
			val result = runCatching {
				withContext(Dispatchers.IO) {
					val tempFile = BackupUtils.createTempFile(context)
					try {
						val collector = FlowCollector<org.koitharu.kotatsu.core.util.progress.Progress> { p ->
							workingState.value = workingState.value.copy(
								progressFraction = if (p.isIndeterminate) null else p.percent.coerceIn(0f, 1f),
							)
						}
						tempFile.outputStream().use { out ->
							ZipOutputStream(out).use { zip ->
								localBackupRepositoryProvider.get().createBackup(zip, collector)
							}
						}
						val storage = externalBackupStorageProvider.get()
						storage.put(tempFile)
						if (settings.isPeriodicalBackupTrimEnabled) {
							storage.trim(settings.periodicalBackupMaxCount)
						}
					} finally {
						tempFile.delete()
					}
				}
			}
			result.onSuccess {
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = "Scheduled backup snapshot saved to folder.",
					isErrorSummary = false,
				)
				toastManager.show("Auto-backup snapshot saved")
			}.onFailure { err ->
				if (err is CancellationException) throw err
				val msg = err.localizedMessage ?: "Scheduled backup failed"
				workingState.value = workingState.value.copy(
					isWorking = false,
					workingMessage = null,
					progressFraction = null,
					lastSummary = msg,
					isErrorSummary = true,
				)
				toastManager.show(msg)
			}
		}
	}

	private fun formatBackupDirUri(uri: Uri): String {
		val last = uri.lastPathSegment ?: return uri.toString()
		return last.substringAfter(':', last).ifBlank { uri.toString() }
	}
}
