package org.koitharu.kotatsu.download.ui.worker

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koitharu.kotatsu.core.prefs.DownloadFormat
import org.koitharu.kotatsu.parsers.util.find
import java.io.File
import java.util.UUID

data class QueuedDownload(
	val id: UUID,
	val sourceName: String,
	val task: DownloadTask,
	val timestamp: Long,
)

internal object DownloadQueuePlanner {

	const val MAX_CONCURRENT_DOWNLOADS = 6
	const val MAX_CONCURRENT_PER_SOURCE = 2
	// Keep a ceiling on total unfinished WorkManager workers (active + paused) well below
	// WorkManager's default 20-worker scheduler limit.
	const val MAX_LIVE_WORKERS = 12

	private val queueJson = Json { ignoreUnknownKeys = true }

	data class ActiveWorkRecord(
		val id: UUID,
		val mangaId: Long,
		val sourceName: String,
		val isFinished: Boolean,
		val isRunning: Boolean,
		val isPausedProgress: Boolean,
		val isQueuedProgress: Boolean,
		val hasError: Boolean,
		val isOfflineError: Boolean,
	)

	data class WaitingResumeRecord(
		val id: UUID,
		val sourceName: String,
	)

	class ActiveSlotSnapshot(
		var activeTotal: Int,
		var liveWorkCount: Int,
		val activeCountBySource: HashMap<String, Int>,
		val activeMangaIds: HashSet<Long>,
	)

	@Serializable
	private data class PersistedQueuedDownload(
		val id: String,
		val source: String,
		val timestamp: Long,
		val mangaId: Long,
		val paused: Boolean = false,
		val silent: Boolean = false,
		val metered: Boolean = true,
		val chapters: List<Long>? = null,
		val dest: String? = null,
		val format: String? = null,
	)

	fun computeActiveSnapshot(
		works: List<ActiveWorkRecord>,
		finishingWorkIds: Set<UUID>,
		waitingResumeIds: Set<UUID>,
		resumeGrants: Set<UUID>,
		isOnline: Boolean,
		excludeId: UUID? = null,
	): ActiveSlotSnapshot {
		var activeTotal = 0
		var liveWorkCount = 0
		val activeCountBySource = HashMap<String, Int>()
		val activeMangaIds = HashSet<Long>()

		for (work in works) {
			if (work.isFinished || work.id in finishingWorkIds) continue
			liveWorkCount++
			if (work.id == excludeId) continue

			val isWaitingResume = work.id in waitingResumeIds
			val isPaused = work.isRunning && work.id !in resumeGrants &&
				(work.isPausedProgress || work.isQueuedProgress)
			// Offline error-paused works keep their global slot so losing internet never cascades through every extension.
			val isOfflinePause = isPaused && (work.isOfflineError || (work.hasError && !isOnline))
			val freesGlobalSlot = isWaitingResume || (isPaused && !isOfflinePause)
			if (!freesGlobalSlot) activeTotal++

			// Error-paused works (captcha, rate limit, offline) keep blocking that extension.
			if (!freesGlobalSlot || (isPaused && work.hasError)) {
				activeCountBySource[work.sourceName] = (activeCountBySource[work.sourceName] ?: 0) + 1
			}
			if (work.mangaId != 0L) {
				activeMangaIds.add(work.mangaId)
			}
		}
		return ActiveSlotSnapshot(activeTotal, liveWorkCount, activeCountBySource, activeMangaIds)
	}

	fun selectWaitingResumesToGrant(
		waitingResumes: List<WaitingResumeRecord>,
		snapshot: ActiveSlotSnapshot,
	): List<UUID> {
		if (waitingResumes.isEmpty()) return emptyList()
		val granted = ArrayList<UUID>()
		for (waiter in waitingResumes) {
			if (snapshot.activeTotal >= MAX_CONCURRENT_DOWNLOADS) break
			val sourceActive = snapshot.activeCountBySource[waiter.sourceName] ?: 0
			if (sourceActive < MAX_CONCURRENT_PER_SOURCE) {
				snapshot.activeTotal++
				snapshot.activeCountBySource[waiter.sourceName] = sourceActive + 1
				granted.add(waiter.id)
			}
		}
		return granted
	}

	fun selectQueuedToPromote(
		queue: List<QueuedDownload>,
		snapshot: ActiveSlotSnapshot,
	): List<QueuedDownload> {
		if (queue.isEmpty()) return emptyList()
		val toPromote = ArrayList<QueuedDownload>()
		for (entry in queue) {
			if (snapshot.activeTotal >= MAX_CONCURRENT_DOWNLOADS || snapshot.liveWorkCount >= MAX_LIVE_WORKERS) break
			if (entry.task.isPaused || entry.task.mangaId in snapshot.activeMangaIds) continue
			val sourceActive = snapshot.activeCountBySource[entry.sourceName] ?: 0
			if (sourceActive < MAX_CONCURRENT_PER_SOURCE) {
				toPromote.add(entry)
				snapshot.activeTotal++
				snapshot.liveWorkCount++
				snapshot.activeCountBySource[entry.sourceName] = sourceActive + 1
				snapshot.activeMangaIds.add(entry.task.mangaId)
			}
		}
		return toPromote
	}

	fun serializeQueue(items: List<QueuedDownload>): String {
		val payload = items.map { entry ->
			val t = entry.task
			PersistedQueuedDownload(
				id = entry.id.toString(),
				source = entry.sourceName,
				timestamp = entry.timestamp,
				mangaId = t.mangaId,
				paused = t.isPaused,
				silent = t.isSilent,
				metered = t.allowMeteredNetwork,
				chapters = t.chaptersIds?.toList(),
				dest = t.destination?.path,
				format = t.format?.name,
			)
		}
		return queueJson.encodeToString(payload)
	}

	fun deserializeQueue(raw: String): List<QueuedDownload> {
		if (raw.isBlank()) return emptyList()
		val decoded = runCatching {
			queueJson.decodeFromString<List<PersistedQueuedDownload>>(raw)
		}.getOrElse { return emptyList() }
		return decoded.mapNotNull { item ->
			runCatching {
				val chapters = item.chapters?.toLongArray()?.takeUnless(LongArray::isEmpty)
				QueuedDownload(
					id = UUID.fromString(item.id),
					sourceName = item.source,
					timestamp = item.timestamp,
					task = DownloadTask(
						mangaId = item.mangaId,
						isPaused = item.paused,
						isSilent = item.silent,
						chaptersIds = chapters,
						destination = item.dest?.takeIf { it.isNotEmpty() }?.let { File(it) },
						format = item.format?.takeIf { it.isNotEmpty() }
							?.let { DownloadFormat.entries.find(it) },
						allowMeteredNetwork = item.metered,
					),
				)
			}.getOrNull()
		}
	}
}
