package org.koitharu.kotatsu.download.ui.worker

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.os.NetworkState
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.util.ext.awaitUpdateWork
import org.koitharu.kotatsu.core.util.ext.awaitWorkInfosByTag
import org.koitharu.kotatsu.core.util.ext.deleteWork
import org.koitharu.kotatsu.core.util.ext.deleteWorks
import org.koitharu.kotatsu.core.util.ext.getWorkInputData
import org.koitharu.kotatsu.core.util.ext.getWorkSpec
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.download.domain.DownloadState
import org.koitharu.kotatsu.parsers.model.Manga
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists waiting downloads and only promotes them to WorkManager as slots open up:
 * at most [MAX_CONCURRENT_DOWNLOADS] active downloads in total and [MAX_CONCURRENT_PER_SOURCE]
 * titles per extension, and never two jobs for the same manga at the same time.
 */
@Singleton
class DownloadQueueManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val workManager: WorkManager,
	private val mangaDataRepository: MangaDataRepository,
	private val networkState: NetworkState,
) {

	private class WaitingResume(
		val id: UUID,
		val sourceName: String,
		val gate: CompletableDeferred<Boolean>,
	)

	private val queueFile = File(context.filesDir, QUEUE_FILE_NAME)
	private val mutex = Mutex()
	private val queue = ArrayList<QueuedDownload>()
	// Workers call dispatch() from finally before WorkManager flips their DB row to finished;
	// tracking them here prevents two simultaneous finishes from under-counting free slots.
	private val finishingWorkIds = HashSet<UUID>()
	// Running workers that were resumed while slots were full wait here in FIFO order.
	private val waitingResumes = LinkedHashMap<UUID, WaitingResume>()
	// Workers just granted a resume slot stay counted as active until WorkManager persists their unpaused progress.
	private val resumeGrants = HashSet<UUID>()
	// Unfinished workers that gave their slot away, with whether the user paused them. Saved on disk because
	// WorkManager restarts them unpaused after a lost connection or app kill, see requeueIfYielded().
	private val yieldedWorks by lazy { context.getSharedPreferences("download_yielded", Context.MODE_PRIVATE) }
	private var isLoaded = false
	private val queuedFlow = MutableStateFlow<List<QueuedDownload>>(emptyList())

	fun observeQueued(): Flow<List<QueuedDownload>> = flow {
		mutex.withLock { ensureLoadedLocked() }
		emitAll(queuedFlow)
	}

	suspend fun getQueuedTask(workId: UUID): DownloadTask? = mutex.withLock {
		ensureLoadedLocked()
		queue.firstOrNull { it.id == workId }?.task
	}

	suspend fun enqueue(tasks: Collection<Pair<Manga, DownloadTask>>) {
		if (tasks.isEmpty()) return
		for ((manga, _) in tasks) {
			mangaDataRepository.storeManga(manga, replaceExisting = true)
		}
		mutex.withLock {
			ensureLoadedLocked()
			var ts = maxOf(System.currentTimeMillis(), (queue.maxOfOrNull { it.timestamp } ?: 0L) + 1L)
			for ((manga, task) in tasks) {
				queue.add(
					QueuedDownload(
						id = UUID.randomUUID(),
						sourceName = manga.source.name,
						task = task,
						timestamp = ts++,
					),
				)
			}
			persistLocked()
			dispatchLocked()
		}
	}

	suspend fun retry(id: UUID) {
		val queuedEntry = mutex.withLock {
			ensureLoadedLocked()
			queue.firstOrNull { it.id == id }
		}
		val task = queuedEntry?.task ?: workManager.getWorkInputData(id)?.let { DownloadTask(it) } ?: return
		val work = if (queuedEntry == null) {
			workManager.awaitWorkInfosByTag(DownloadWorker.TAG).firstOrNull { it.id == id }
		} else {
			null
		}
		val sourceName = queuedEntry?.sourceName
			?: work?.let { extractSourceName(it) }
			?: mangaDataRepository.findMangaById(task.mangaId, withChapters = false)?.source?.name
			?: UNKNOWN_SOURCE
		mutex.withLock {
			ensureLoadedLocked()
			val ts = maxOf(System.currentTimeMillis(), (queue.maxOfOrNull { it.timestamp } ?: 0L) + 1L)
			queue.removeAll { it.id == id }
			queue.add(
				QueuedDownload(
					id = UUID.randomUUID(),
					sourceName = sourceName,
					task = task.copy(isPaused = false),
					timestamp = ts,
				),
			)
			persistLocked()
			if (queuedEntry == null) {
				workManager.deleteWork(id)
			}
			dispatchLocked()
		}
	}

	suspend fun cancel(id: UUID) {
		val removedFromQueue = mutex.withLock {
			waitingResumes.remove(id)?.gate?.complete(false)
			resumeGrants.remove(id)
			setYielded(id, null)
			ensureLoadedLocked()
			val removed = queue.removeAll { it.id == id }
			if (removed) {
				persistLocked()
			}
			removed
		}
		if (!removedFromQueue) {
			workManager.cancelWorkById(id).await()
			dispatch(excludingWorkId = id)
		}
	}

	suspend fun cancelAll() {
		mutex.withLock {
			waitingResumes.values.forEach { it.gate.complete(false) }
			waitingResumes.clear()
			resumeGrants.clear()
			yieldedWorks.edit { clear() }
			ensureLoadedLocked()
			if (queue.isNotEmpty()) {
				queue.clear()
				persistLocked()
			}
		}
		workManager.cancelAllWorkByTag(DownloadWorker.TAG).await()
	}

	suspend fun delete(ids: Collection<UUID>) {
		if (ids.isEmpty()) return
		val idSet = ids.toSet()
		val remaining = mutex.withLock {
			yieldedWorks.edit {
				for (id in idSet) {
					waitingResumes.remove(id)?.gate?.complete(false)
					resumeGrants.remove(id)
					remove(id.toString())
				}
			}
			ensureLoadedLocked()
			val queuedIds = queue.mapTo(HashSet()) { it.id }
			if (queue.removeAll { it.id in idSet }) {
				persistLocked()
			}
			idSet - queuedIds
		}
		if (remaining.isNotEmpty()) {
			remaining.forEach { id -> workManager.cancelWorkById(id).await() }
			workManager.deleteWorks(remaining)
			dispatch()
		}
	}

	/** Paused entries stay in the queue without taking a slot until they are resumed. */
	suspend fun setPaused(ids: Set<UUID>, isPaused: Boolean) {
		if (ids.isEmpty()) return
		mutex.withLock {
			ensureLoadedLocked()
			if (queue.any { it.id in ids && it.task.isPaused != isPaused }) {
				queue.replaceAll { if (it.id in ids) it.copy(task = it.task.copy(isPaused = isPaused)) else it }
				persistLocked()
			}
			val works = workManager.awaitWorkInfosByTag(DownloadWorker.TAG).filter { it.id in ids }
			if (isPaused) {
				for (id in ids) {
					waitingResumes.remove(id)?.gate?.complete(false)
					resumeGrants.remove(id)
				}
				// Move WorkManager-ENQUEUED jobs (e.g. waiting for Wi-Fi) back into the paused queue
				// so they don't start automatically once the network returns.
				works.filter { it.state == WorkInfo.State.ENQUEUED }.forEach { moveToQueueLocked(it, isPaused = true) }
			} else {
				// Half-finished titles get their slots back in original queue order before anything new starts.
				val toResume = works
					.filter {
						it.state == WorkInfo.State.RUNNING && it.id !in waitingResumes &&
							DownloadState.isPaused(it.progress)
					}
					.sortedBy { extractTimestamp(it) ?: Long.MAX_VALUE }
				for (work in toResume) {
					val sourceName = resolveSourceName(work)
					tryGrantLocked(work.id, sourceName)
				}
				dispatchLocked()
			}
		}
	}

	/** Puts unfinished work back into the queue at its original place, under a new id as the old job may still be stopping. */
	@SuppressLint("RestrictedApi")
	private suspend fun moveToQueueLocked(work: WorkInfo, isPaused: Boolean) = withContext(NonCancellable) {
		val spec = workManager.getWorkSpec(work.id) ?: return@withContext
		val task = DownloadTask(spec.input)
		queue.removeAll { it.id == work.id }
		queue.add(
			QueuedDownload(
				id = UUID.randomUUID(),
				sourceName = extractSourceName(work)
					?: mangaDataRepository.findMangaById(task.mangaId, withChapters = false)?.source?.name
					?: UNKNOWN_SOURCE,
				task = task.copy(
					isPaused = isPaused,
					// updateConstraints() changes the constraint but not the input data
					allowMeteredNetwork = spec.constraints.requiredNetworkType != NetworkType.UNMETERED,
				),
				timestamp = extractTimestamp(work) ?: spec.lastEnqueueTime,
			),
		)
		queue.sortBy { it.timestamp }
		persistLocked()
		workManager.cancelWorkById(work.id).await()
		workManager.deleteWork(work.id)
		setYielded(work.id, null)
	}

	/**
	 * A worker without a slot must not simply run again after being stopped: that would undo the user's pause
	 * and exceed the limits. Returns true if it went back to the queue instead.
	 */
	suspend fun requeueIfYielded(workId: UUID): Boolean = withContext(NonCancellable) {
		mutex.withLock {
			if (!yieldedWorks.contains(workId.toString())) return@withContext false
			ensureLoadedLocked()
			val work = workManager.awaitWorkInfosByTag(DownloadWorker.TAG)
				.firstOrNull { it.id == workId && !it.state.isFinished }
				?: run {
					setYielded(workId, null)
					return@withContext false
				}
			waitingResumes.remove(workId)?.gate?.complete(false)
			resumeGrants.remove(workId)
			moveToQueueLocked(work, isPaused = yieldedWorks.getBoolean(workId.toString(), false))
			true
		}
	}

	private fun setYielded(workId: UUID, isPausedByUser: Boolean?) = yieldedWorks.edit {
		if (isPausedByUser == null) remove(workId.toString()) else putBoolean(workId.toString(), isPausedByUser)
	}

	private fun grantLocked(workId: UUID) {
		resumeGrants.add(workId)
		setYielded(workId, null)
	}

	private suspend fun tryGrantLocked(workId: UUID, sourceName: String): Boolean {
		val allWorks = workManager.awaitWorkInfosByTag(DownloadWorker.TAG)
		val records = buildActiveWorkRecords(allWorks)
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = records,
			finishingWorkIds = finishingWorkIds,
			waitingResumeIds = waitingResumes.keys,
			resumeGrants = resumeGrants,
			isOnline = networkState.isOnline(),
			excludeId = workId,
		)
		val sourceActive = snapshot.activeCountBySource[sourceName] ?: 0
		if (snapshot.activeTotal >= MAX_CONCURRENT_DOWNLOADS || sourceActive >= MAX_CONCURRENT_PER_SOURCE) {
			return false
		}
		grantLocked(workId)
		return true
	}

	suspend fun onWorkPaused(workId: UUID, isByUser: Boolean, freesSlot: Boolean) {
		mutex.withLock {
			waitingResumes.remove(workId)?.gate?.complete(false)
			resumeGrants.remove(workId)
			setYielded(workId, isByUser.takeIf { freesSlot })
			if (!freesSlot) return
			ensureLoadedLocked()
			dispatchLocked()
		}
	}

	suspend fun cancelResumeWait(workId: UUID) {
		mutex.withLock {
			waitingResumes.remove(workId)?.gate?.complete(false)
			resumeGrants.remove(workId)
		}
	}

	/**
	 * Waits until [workId] fits within the concurrency limits before resuming. Returns false if
	 * cancelled by a new pause while waiting.
	 */
	suspend fun awaitResumeSlot(
		workId: UUID,
		sourceName: String,
		onWaiting: suspend () -> Unit,
	): Boolean {
		var shouldNotifyWaiting = false
		val gate = mutex.withLock {
			if (workId in resumeGrants) return true
			waitingResumes[workId]?.gate ?: run {
				if (tryGrantLocked(workId, sourceName)) return true
				setYielded(workId, false)
				shouldNotifyWaiting = true
				CompletableDeferred<Boolean>().also { deferred ->
					waitingResumes[workId] = WaitingResume(workId, sourceName, deferred)
				}
			}
		}
		if (shouldNotifyWaiting) {
			onWaiting()
		}
		return try {
			gate.await()
		} catch (e: CancellationException) {
			withContext(NonCancellable) {
				mutex.withLock {
					if (waitingResumes[workId]?.gate === gate) {
						waitingResumes.remove(workId)
					}
					resumeGrants.remove(workId)
				}
			}
			throw e
		}
	}

	suspend fun updateConstraints(allowMeteredNetwork: Boolean) {
		mutex.withLock {
			ensureLoadedLocked()
			if (queue.isNotEmpty()) {
				queue.replaceAll { it.copy(task = it.task.copy(allowMeteredNetwork = allowMeteredNetwork)) }
				persistLocked()
			}
		}
		val constraints = createConstraints(allowMeteredNetwork)
		val works = workManager.awaitWorkInfosByTag(DownloadWorker.TAG)
		for (work in works) {
			if (work.state.isFinished) continue
			val inputData = workManager.getWorkInputData(work.id) ?: continue
			val builder = OneTimeWorkRequestBuilder<DownloadWorker>()
				.setConstraints(constraints)
				.addTag(DownloadWorker.TAG)
				.setId(work.id)
				.keepResultsForAtLeast(30, TimeUnit.DAYS)
				.setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
				.setInputData(inputData)
				.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
			work.tags.forEach { builder.addTag(it) }
			workManager.awaitUpdateWork(builder.build())
		}
	}

	/** [excludingWorkId] must really be over: work the system stopped runs again and keeps its slot. */
	suspend fun dispatch(excludingWorkId: UUID? = null) {
		mutex.withLock {
			if (excludingWorkId != null) {
				finishingWorkIds.add(excludingWorkId)
				waitingResumes.remove(excludingWorkId)?.gate?.complete(false)
				resumeGrants.remove(excludingWorkId)
			}
			ensureLoadedLocked()
			if (queue.isEmpty() && waitingResumes.isEmpty()) return
			dispatchLocked()
		}
	}

	private suspend fun dispatchLocked() {
		if (queue.isEmpty() && waitingResumes.isEmpty()) return
		val allWorks = workManager.awaitWorkInfosByTag(DownloadWorker.TAG)
		val knownWorkIds = allWorks.mapTo(HashSet(allWorks.size)) { it.id }
		var queueDirty = queue.removeAll { it.id in knownWorkIds }

		val unfinishedIds = allWorks.mapNotNullTo(HashSet(allWorks.size)) { if (it.state.isFinished) null else it.id }
		finishingWorkIds.retainAll(unfinishedIds)
		resumeGrants.retainAll(unfinishedIds)
		val staleYielded = yieldedWorks.all.keys.filter { key ->
			runCatching { UUID.fromString(key) }.getOrNull() !in unfinishedIds
		}
		if (staleYielded.isNotEmpty()) {
			yieldedWorks.edit { staleYielded.forEach(::remove) }
		}
		for (work in allWorks) {
			if (work.state == WorkInfo.State.RUNNING && work.id in resumeGrants &&
				!DownloadState.isPaused(work.progress) && !DownloadState.isQueued(work.progress)
			) {
				resumeGrants.remove(work.id)
			}
		}

		val records = buildActiveWorkRecords(allWorks)
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = records,
			finishingWorkIds = finishingWorkIds,
			waitingResumeIds = waitingResumes.keys,
			resumeGrants = resumeGrants,
			isOnline = networkState.isOnline(),
		)

		// Wake paused workers waiting to resume before starting brand-new queued titles.
		if (waitingResumes.isNotEmpty()) {
			val waiters = waitingResumes.values.map {
				DownloadQueuePlanner.WaitingResumeRecord(it.id, it.sourceName)
			}
			val grantedIds = DownloadQueuePlanner.selectWaitingResumesToGrant(waiters, snapshot)
			for (grantedId in grantedIds) {
				val waiter = waitingResumes.remove(grantedId) ?: continue
				grantLocked(waiter.id)
				waiter.gate.complete(true)
			}
		}

		if (queue.isEmpty()) {
			if (queueDirty) persistLocked()
			return
		}

		val toPromote = DownloadQueuePlanner.selectQueuedToPromote(queue, snapshot)
		if (toPromote.isNotEmpty()) {
			val requests = toPromote.map { createRequest(it) }
			workManager.enqueue(requests).await()
			val promotedIds = toPromote.mapTo(HashSet(toPromote.size)) { it.id }
			queue.removeAll { it.id in promotedIds }
			queueDirty = true
		}

		if (queueDirty) {
			persistLocked()
		}
	}

	private suspend fun buildActiveWorkRecords(allWorks: List<WorkInfo>): List<DownloadQueuePlanner.ActiveWorkRecord> {
		val records = ArrayList<DownloadQueuePlanner.ActiveWorkRecord>(allWorks.size)
		for (work in allWorks) {
			if (work.state.isFinished || work.id in finishingWorkIds) continue
			val mangaId = extractMangaId(work)
				?: workManager.getWorkInputData(work.id)?.let { DownloadTask(it).mangaId }
				?: 0L
			val sourceName = extractSourceName(work)
				?: mangaId.takeIf { it != 0L }?.let {
					mangaDataRepository.findMangaById(it, withChapters = false)?.source?.name
				}
				?: "$UNKNOWN_SOURCE:${work.id}"
			records.add(
				DownloadQueuePlanner.ActiveWorkRecord(
					id = work.id,
					mangaId = mangaId,
					sourceName = sourceName,
					isFinished = work.state.isFinished,
					isRunning = work.state == WorkInfo.State.RUNNING,
					isPausedProgress = DownloadState.isPaused(work.progress),
					isQueuedProgress = DownloadState.isQueued(work.progress),
					hasError = DownloadState.getError(work.progress) != null,
					isOfflineError = DownloadState.isOfflineError(work.progress),
				),
			)
		}
		return records
	}

	private fun createRequest(entry: QueuedDownload): OneTimeWorkRequest =
		OneTimeWorkRequestBuilder<DownloadWorker>()
			.setId(entry.id)
			.setConstraints(createConstraints(entry.task.allowMeteredNetwork))
			.addTag(DownloadWorker.TAG)
			.addTag(SOURCE_TAG_PREFIX + entry.sourceName)
			.addTag(MANGA_TAG_PREFIX + entry.task.mangaId)
			.addTag(TIME_TAG_PREFIX + entry.timestamp)
			.keepResultsForAtLeast(30, TimeUnit.DAYS)
			.setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
			.setInputData(entry.task.toData())
			.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
			.build()

	private fun createConstraints(allowMeteredNetwork: Boolean) = Constraints.Builder()
		.setRequiredNetworkType(if (allowMeteredNetwork) NetworkType.CONNECTED else NetworkType.UNMETERED)
		.build()

	private fun extractSourceName(work: WorkInfo): String? =
		work.tags.firstOrNull { it.startsWith(SOURCE_TAG_PREFIX) }?.removePrefix(SOURCE_TAG_PREFIX)

	private fun extractMangaId(work: WorkInfo): Long? =
		work.tags.firstOrNull { it.startsWith(MANGA_TAG_PREFIX) }?.removePrefix(MANGA_TAG_PREFIX)?.toLongOrNull()

	private suspend fun resolveSourceName(work: WorkInfo): String {
		extractSourceName(work)?.let { return it }
		val mangaId = extractMangaId(work)
			?: workManager.getWorkInputData(work.id)?.let { DownloadTask(it).mangaId }
			?: 0L
		return mangaId.takeIf { it != 0L }?.let {
			mangaDataRepository.findMangaById(it, withChapters = false)?.source?.name
		} ?: "$UNKNOWN_SOURCE:${work.id}"
	}

	private suspend fun ensureLoadedLocked() {
		if (isLoaded) return
		val loaded = withContext(Dispatchers.IO) { readFromDisk() }
		queue.clear()
		queue.addAll(loaded)
		isLoaded = true
		queuedFlow.value = queue.toList()
	}

	private suspend fun persistLocked() {
		val snapshot = queue.toList()
		queuedFlow.value = snapshot
		withContext(Dispatchers.IO) { writeToDisk(snapshot) }
	}

	private fun readFromDisk(): List<QueuedDownload> {
		if (!queueFile.isFile) return emptyList()
		return runCatching {
			DownloadQueuePlanner.deserializeQueue(queueFile.readText())
		}.onFailure { it.printStackTraceDebug() }.getOrDefault(emptyList())
	}

	private fun writeToDisk(items: List<QueuedDownload>) {
		runCatching {
			if (items.isEmpty()) {
				queueFile.delete()
				return
			}
			val tmp = File(queueFile.parentFile, "$QUEUE_FILE_NAME.tmp")
			tmp.writeText(DownloadQueuePlanner.serializeQueue(items))
			if (!tmp.renameTo(queueFile)) {
				tmp.copyTo(queueFile, overwrite = true)
				tmp.delete()
			}
		}.onFailure { it.printStackTraceDebug() }
	}

	companion object {

		const val MAX_CONCURRENT_DOWNLOADS = DownloadQueuePlanner.MAX_CONCURRENT_DOWNLOADS
		const val MAX_CONCURRENT_PER_SOURCE = DownloadQueuePlanner.MAX_CONCURRENT_PER_SOURCE

		private const val QUEUE_FILE_NAME = "download_queue.json"
		private const val SOURCE_TAG_PREFIX = "download_src:"
		private const val MANGA_TAG_PREFIX = "download_manga:"
		private const val TIME_TAG_PREFIX = "download_time:"
		private const val UNKNOWN_SOURCE = "unknown"

		fun extractTimestamp(work: WorkInfo): Long? =
			work.tags.firstOrNull { it.startsWith(TIME_TAG_PREFIX) }?.removePrefix(TIME_TAG_PREFIX)?.toLongOrNull()
	}
}
