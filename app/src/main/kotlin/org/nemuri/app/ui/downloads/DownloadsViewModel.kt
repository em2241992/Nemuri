package org.nemuri.app.ui.downloads

import android.text.format.DateUtils
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.download.domain.DownloadState
import org.koitharu.kotatsu.download.ui.worker.DownloadQueueManager
import org.koitharu.kotatsu.download.ui.worker.DownloadWorker
import org.koitharu.kotatsu.download.ui.worker.QueuedDownload
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.ui.components.NemuriToastManager
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class DownloadSection(val title: String) {
	ACTIVE("Active"),
	QUEUED("Queued"),
	FINISHED("History"),
}

@Immutable
data class DownloadEntryItem(
	val id: UUID,
	val manga: Manga?,
	val mangaTitle: String,
	val workState: WorkInfo.State,
	val section: DownloadSection,
	val progress: Int,
	val max: Int,
	val isPaused: Boolean,
	val isIndeterminate: Boolean,
	val error: String?,
	val etaMillis: Long,
	val downloadedChapters: Int,
	val statusLabel: String,
	val timestamp: Long = 0L,
)

@Immutable
data class DownloadsUiState(
	val activeItems: List<DownloadEntryItem> = emptyList(),
	val queuedItems: List<DownloadEntryItem> = emptyList(),
	val historyItems: List<DownloadEntryItem> = emptyList(),
	val hasCancelableWork: Boolean = false,
	val hasCompletedWork: Boolean = false,
	val canPauseAny: Boolean = false,
	val canResumeAny: Boolean = false,
	val isLoaded: Boolean = false,
)

@HiltViewModel
class DownloadsViewModel @Inject constructor(
	private val scheduler: DownloadWorker.Scheduler,
	private val mangaDataRepository: MangaDataRepository,
	private val toastManager: NemuriToastManager,
) : ViewModel() {

	private val mangaCache = ConcurrentHashMap<Long, Manga>()

	val uiState: StateFlow<DownloadsUiState> = combine(
		scheduler.observeWorks(),
		scheduler.observeQueued(),
	) { works, queuedDownloads ->
		val seenIds = HashSet<UUID>(works.size)
		val entries = ArrayList<DownloadEntryItem>(works.size + queuedDownloads.size)
		for (info in works) {
			seenIds.add(info.id)
			mapWorkInfo(info)?.let(entries::add)
		}
		for (queued in queuedDownloads) {
			if (queued.id !in seenIds) {
				entries.add(mapQueued(queued))
			}
		}

		val (active, queued, finished) = sortDownloadEntries(entries)

		DownloadsUiState(
			activeItems = active,
			queuedItems = queued,
			historyItems = finished,
			hasCancelableWork = active.isNotEmpty() || queued.isNotEmpty(),
			hasCompletedWork = finished.isNotEmpty(),
			canPauseAny = active.any { !it.isPaused } || queued.any { !it.isPaused },
			canResumeAny = active.any { it.isPaused } || queued.any { it.isPaused },
			isLoaded = true,
		)
	}
		.flowOn(Dispatchers.IO)
		.stateIn(
			scope = viewModelScope,
			started = SharingStarted.WhileSubscribed(60_000L),
			initialValue = DownloadsUiState(),
		)

	fun pause(id: UUID) {
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.pause(setOf(id))
		}
	}

	fun resume(id: UUID) {
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.resume(setOf(id))
		}
	}

	fun pauseAll() {
		val snapshot = uiState.value
		val ids = (snapshot.activeItems + snapshot.queuedItems)
			.asSequence()
			.filter { !it.isPaused }
			.mapTo(HashSet()) { it.id }
		if (ids.isEmpty()) return
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.pause(ids)
			toastManager.show("Paused downloads")
		}
	}

	fun resumeAll() {
		val snapshot = uiState.value
		val ids = (snapshot.activeItems + snapshot.queuedItems)
			.asSequence()
			.filter { it.isPaused }
			.mapTo(HashSet()) { it.id }
		if (ids.isEmpty()) return
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.resume(ids)
			toastManager.show("Resumed downloads")
		}
	}

	fun skip(id: UUID) {
		scheduler.skip(id)
	}

	fun skipAll(id: UUID) {
		scheduler.skipAll(id)
	}

	fun cancel(id: UUID) {
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.cancel(id)
			toastManager.show("Cancelled download")
		}
	}

	fun retry(id: UUID) {
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.retry(id)
			toastManager.show("Retrying download…")
		}
	}

	fun deleteEntry(id: UUID) {
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.delete(id)
		}
	}

	fun cancelAll() {
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.cancelAll()
			toastManager.show("Cancelled active downloads")
		}
	}

	fun clearCompleted() {
		viewModelScope.launch(Dispatchers.IO) {
			scheduler.removeCompleted()
			toastManager.show("Cleared download history")
		}
	}

	private suspend fun getCachedManga(mangaId: Long): Manga? {
		if (mangaId == 0L) return null
		return mangaCache[mangaId] ?: runCatchingCancellable {
			mangaDataRepository.findMangaById(mangaId, withChapters = false)
		}.getOrNull()?.also { mangaCache[mangaId] = it }
	}

	private suspend fun mapQueued(entry: QueuedDownload): DownloadEntryItem {
		val manga = getCachedManga(entry.task.mangaId)
		val isPaused = entry.task.isPaused
		return DownloadEntryItem(
			id = entry.id,
			manga = manga,
			mangaTitle = manga?.title ?: "Manga #${entry.task.mangaId}",
			workState = WorkInfo.State.ENQUEUED,
			section = DownloadSection.QUEUED,
			progress = 0,
			max = 0,
			isPaused = isPaused,
			isIndeterminate = false,
			error = null,
			etaMillis = -1L,
			downloadedChapters = 0,
			statusLabel = formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.ENQUEUED,
				isWaitingToResume = false,
				isPaused = isPaused,
				isIndeterminate = false,
				progress = 0,
				max = 0,
				error = null,
				etaEpochMs = -1L,
				downloadedChapters = 0,
				nowMs = System.currentTimeMillis(),
			),
			timestamp = entry.timestamp,
		)
	}

	private suspend fun mapWorkInfo(info: WorkInfo): DownloadEntryItem? {
		val data = info.outputData.takeUnless { it.keyValueMap.isEmpty() }
			?: info.progress.takeUnless { it.keyValueMap.isEmpty() }
			?: scheduler.getInputData(info.id)
			?: return null

		val mangaId = DownloadState.getMangaId(data)
		val manga = getCachedManga(mangaId)

		val isWaitingToResume = info.state == WorkInfo.State.RUNNING && DownloadState.isQueued(data)
		val effectiveState = if (isWaitingToResume) WorkInfo.State.ENQUEUED else info.state
		val isPaused = info.state == WorkInfo.State.RUNNING && !isWaitingToResume && DownloadState.isPaused(data)
		val isIndeterminate = DownloadState.isIndeterminate(data)
		val max = DownloadState.getMax(data)
		val progress = if (max > 0) DownloadState.getProgress(data).coerceIn(0, max) else 0
		// Stopped/enqueued work can retain progress from its previous run, so ignore stale errors.
		val error = DownloadState.getError(data).takeIf { info.state != WorkInfo.State.ENQUEUED }
		val eta = DownloadState.getEta(data)
		val downloadedChapters = DownloadState.getDownloadedChapters(data)
		val timestamp = DownloadQueueManager.extractTimestamp(info)
			?: DownloadState.getTimestamp(data).toEpochMilli().takeIf { it > 0L }
			?: 0L

		val section = when (effectiveState) {
			WorkInfo.State.RUNNING -> DownloadSection.ACTIVE
			WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadSection.QUEUED
			else -> DownloadSection.FINISHED
		}

		val statusLabel = formatDownloadStatusLabel(
			effectiveState = effectiveState,
			isWaitingToResume = isWaitingToResume,
			isPaused = isPaused,
			isIndeterminate = isIndeterminate,
			progress = progress,
			max = max,
			error = error,
			etaEpochMs = eta,
			downloadedChapters = downloadedChapters,
			nowMs = System.currentTimeMillis(),
		)

		return DownloadEntryItem(
			id = info.id,
			manga = manga,
			mangaTitle = manga?.title ?: "Manga #$mangaId",
			workState = effectiveState,
			section = section,
			progress = progress,
			max = max,
			isPaused = isPaused,
			isIndeterminate = isIndeterminate,
			error = error,
			etaMillis = eta,
			downloadedChapters = downloadedChapters,
			statusLabel = statusLabel,
			timestamp = timestamp,
		)
	}
}

internal fun sortDownloadEntries(
	entries: List<DownloadEntryItem>,
): Triple<List<DownloadEntryItem>, List<DownloadEntryItem>, List<DownloadEntryItem>> {
	// Active earliest-started first, queued FIFO (next to start first), finished most-recent first.
	val active = entries.filter { it.section == DownloadSection.ACTIVE }.sortedBy { it.timestamp }
	val queued = entries.filter { it.section == DownloadSection.QUEUED }.sortedBy { it.timestamp }
	val finished = entries.filter { it.section == DownloadSection.FINISHED }.sortedByDescending { it.timestamp }
	return Triple(active, queued, finished)
}

internal fun computeRemainingEtaSeconds(etaEpochMs: Long, nowMs: Long): Long =
	if (etaEpochMs > nowMs) ((etaEpochMs - nowMs) / 1000L).coerceAtLeast(0L) else 0L

internal fun formatDownloadStatusLabel(
	effectiveState: WorkInfo.State,
	isWaitingToResume: Boolean,
	isPaused: Boolean,
	isIndeterminate: Boolean,
	progress: Int,
	max: Int,
	error: String?,
	etaEpochMs: Long,
	downloadedChapters: Int,
	nowMs: Long,
	formatElapsed: (Long) -> String = DateUtils::formatElapsedTime,
): String = when {
	isWaitingToResume -> "Waiting for slot…"
	effectiveState == WorkInfo.State.RUNNING -> when {
		isPaused -> when {
			error != null -> "Paused • $error"
			max > 0 && !isIndeterminate -> "Paused • $progress / $max"
			else -> "Paused"
		}
		max > 0 && !isIndeterminate -> {
			val remainingSec = computeRemainingEtaSeconds(etaEpochMs, nowMs)
			val etaSuffix = if (remainingSec > 0L) " • ${formatElapsed(remainingSec)}" else ""
			"Downloading $progress / $max$etaSuffix"
		}
		else -> "Preparing download…"
	}
	effectiveState == WorkInfo.State.ENQUEUED || effectiveState == WorkInfo.State.BLOCKED -> {
		if (isPaused) "Paused in queue" else "Waiting in queue…"
	}
	effectiveState == WorkInfo.State.SUCCEEDED -> {
		if (downloadedChapters > 0) "Completed • $downloadedChapters chapter(s)" else "Completed"
	}
	effectiveState == WorkInfo.State.FAILED -> error ?: "Download failed"
	else -> "Cancelled"
}
