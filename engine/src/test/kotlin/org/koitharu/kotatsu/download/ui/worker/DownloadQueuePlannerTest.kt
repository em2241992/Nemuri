package org.koitharu.kotatsu.download.ui.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.core.model.MissingMangaSource
import org.koitharu.kotatsu.core.prefs.DownloadFormat
import org.koitharu.kotatsu.download.domain.DownloadState
import org.koitharu.kotatsu.list.domain.ReadingProgress
import org.koitharu.kotatsu.parsers.model.Manga
import java.io.File
import java.util.UUID

class DownloadQueuePlannerTest {

	private fun task(
		mangaId: Long,
		isPaused: Boolean = false,
		isSilent: Boolean = false,
		chaptersIds: LongArray? = null,
		destination: File? = null,
		format: DownloadFormat? = null,
		allowMeteredNetwork: Boolean = true,
	) = DownloadTask(
		mangaId = mangaId,
		isPaused = isPaused,
		isSilent = isSilent,
		chaptersIds = chaptersIds,
		destination = destination,
		format = format,
		allowMeteredNetwork = allowMeteredNetwork,
	)

	private fun queued(
		mangaId: Long,
		sourceName: String,
		timestamp: Long,
		isPaused: Boolean = false,
	) = QueuedDownload(
		id = UUID.randomUUID(),
		sourceName = sourceName,
		task = task(mangaId = mangaId, isPaused = isPaused),
		timestamp = timestamp,
	)

	private fun activeWork(
		mangaId: Long,
		sourceName: String,
		id: UUID = UUID.randomUUID(),
		isFinished: Boolean = false,
		isRunning: Boolean = true,
		isPausedProgress: Boolean = false,
		isQueuedProgress: Boolean = false,
		hasError: Boolean = false,
		isOfflineError: Boolean = false,
	) = DownloadQueuePlanner.ActiveWorkRecord(
		id = id,
		mangaId = mangaId,
		sourceName = sourceName,
		isFinished = isFinished,
		isRunning = isRunning,
		isPausedProgress = isPausedProgress,
		isQueuedProgress = isQueuedProgress,
		hasError = hasError,
		isOfflineError = isOfflineError,
	)

	private fun testManga(id: Long = 1L) = Manga(
		id = id,
		title = "Manga $id",
		altTitles = emptySet(),
		url = "/manga/$id",
		publicUrl = "https://example.org/manga/$id",
		rating = 0f,
		contentRating = null,
		coverUrl = null,
		tags = emptySet(),
		state = null,
		authors = emptySet(),
		description = null,
		source = MissingMangaSource("test"),
	)

	@Test
	fun enforcesGlobalCapOfSixActiveDownloads() {
		val items = (1..10).map { i ->
			queued(mangaId = i.toLong(), sourceName = "src_$i", timestamp = i.toLong())
		}
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = emptyList(),
			finishingWorkIds = emptySet(),
			waitingResumeIds = emptySet(),
			resumeGrants = emptySet(),
			isOnline = true,
		)

		val promoted = DownloadQueuePlanner.selectQueuedToPromote(items, snapshot)
		assertEquals(6, promoted.size)
		assertEquals((1L..6L).toList(), promoted.map { it.task.mangaId })
	}

	@Test
	fun enforcesPerSourceCapOfTwo() {
		val items = (1..5).map { i ->
			queued(mangaId = i.toLong(), sourceName = "src_a", timestamp = i.toLong())
		} + (6..7).map { i ->
			queued(mangaId = i.toLong(), sourceName = "src_b", timestamp = i.toLong())
		}
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = emptyList(),
			finishingWorkIds = emptySet(),
			waitingResumeIds = emptySet(),
			resumeGrants = emptySet(),
			isOnline = true,
		)

		val promoted = DownloadQueuePlanner.selectQueuedToPromote(items, snapshot)
		assertEquals(listOf(1L, 2L, 6L, 7L), promoted.map { it.task.mangaId })
	}

	@Test
	fun neverPromotesDuplicateMangaWhileActive() {
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = listOf(activeWork(mangaId = 42L, sourceName = "src_a")),
			finishingWorkIds = emptySet(),
			waitingResumeIds = emptySet(),
			resumeGrants = emptySet(),
			isOnline = true,
		)
		val items = listOf(
			queued(mangaId = 42L, sourceName = "src_b", timestamp = 1L),
			queued(mangaId = 99L, sourceName = "src_b", timestamp = 2L),
		)

		val promoted = DownloadQueuePlanner.selectQueuedToPromote(items, snapshot)
		assertEquals(listOf(99L), promoted.map { it.task.mangaId })
	}

	@Test
	fun enforcesLiveWorkerCeiling() {
		val pausedWorks = (1..6).map { i ->
			activeWork(mangaId = i.toLong(), sourceName = "p_$i", isPausedProgress = true)
		}
		val runningWorks = (7..11).map { i ->
			activeWork(mangaId = i.toLong(), sourceName = "r_$i")
		}
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = pausedWorks + runningWorks,
			finishingWorkIds = emptySet(),
			waitingResumeIds = emptySet(),
			resumeGrants = emptySet(),
			isOnline = true,
		)
		assertEquals(5, snapshot.activeTotal)
		assertEquals(11, snapshot.liveWorkCount)

		val items = listOf(
			queued(mangaId = 100L, sourceName = "new_1", timestamp = 1L),
			queued(mangaId = 101L, sourceName = "new_2", timestamp = 2L),
		)
		val promoted = DownloadQueuePlanner.selectQueuedToPromote(items, snapshot)
		assertEquals(listOf(100L), promoted.map { it.task.mangaId })
	}

	@Test
	fun userPausedWorkFreesGlobalAndSourceSlots() {
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = listOf(
				activeWork(mangaId = 1L, sourceName = "src_a", isPausedProgress = true),
				activeWork(mangaId = 2L, sourceName = "src_a", isPausedProgress = true),
			),
			finishingWorkIds = emptySet(),
			waitingResumeIds = emptySet(),
			resumeGrants = emptySet(),
			isOnline = true,
		)

		assertEquals(0, snapshot.activeTotal)
		assertEquals(null, snapshot.activeCountBySource["src_a"])
		assertEquals(2, snapshot.liveWorkCount)
	}

	@Test
	fun offlineErrorPauseKeepsGlobalAndSourceSlots() {
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = listOf(
				activeWork(
					mangaId = 1L,
					sourceName = "src_a",
					isPausedProgress = true,
					hasError = true,
					isOfflineError = true,
				),
				activeWork(
					mangaId = 2L,
					sourceName = "src_b",
					isPausedProgress = true,
					hasError = true,
					isOfflineError = false,
				),
			),
			finishingWorkIds = emptySet(),
			waitingResumeIds = emptySet(),
			resumeGrants = emptySet(),
			isOnline = false,
		)

		assertEquals(2, snapshot.activeTotal)
		assertEquals(1, snapshot.activeCountBySource["src_a"])
		assertEquals(1, snapshot.activeCountBySource["src_b"])
	}

	@Test
	fun captchaErrorPauseFreesGlobalSlotButBlocksSource() {
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = listOf(
				activeWork(
					mangaId = 1L,
					sourceName = "src_a",
					isPausedProgress = true,
					hasError = true,
					isOfflineError = false,
				),
			),
			finishingWorkIds = emptySet(),
			waitingResumeIds = emptySet(),
			resumeGrants = emptySet(),
			isOnline = true,
		)

		assertEquals(0, snapshot.activeTotal)
		assertEquals(1, snapshot.activeCountBySource["src_a"])
	}

	@Test
	fun resumedDownloadsReclaimSlotsBeforeNewQueuedTitles() {
		val waiter1 = UUID.randomUUID()
		val waiter2 = UUID.randomUUID()
		val runningWorks = (1..5).map { i ->
			activeWork(mangaId = i.toLong(), sourceName = "src_$i")
		}
		val waitingWorks = listOf(
			activeWork(id = waiter1, mangaId = 10L, sourceName = "src_w1", isQueuedProgress = true),
			activeWork(id = waiter2, mangaId = 11L, sourceName = "src_w2", isQueuedProgress = true),
		)
		val snapshot = DownloadQueuePlanner.computeActiveSnapshot(
			works = runningWorks + waitingWorks,
			finishingWorkIds = emptySet(),
			waitingResumeIds = setOf(waiter1, waiter2),
			resumeGrants = emptySet(),
			isOnline = true,
		)
		val granted = DownloadQueuePlanner.selectWaitingResumesToGrant(
			waitingResumes = listOf(
				DownloadQueuePlanner.WaitingResumeRecord(waiter1, "src_w1"),
				DownloadQueuePlanner.WaitingResumeRecord(waiter2, "src_w2"),
			),
			snapshot = snapshot,
		)
		assertEquals(listOf(waiter1), granted)

		val newItems = listOf(queued(mangaId = 20L, sourceName = "src_new", timestamp = 1L))
		val promoted = DownloadQueuePlanner.selectQueuedToPromote(newItems, snapshot)
		assertTrue(promoted.isEmpty())
	}

	@Test
	fun pausedQueuedEntriesStayHeldBackUntilResumed() {
		val paused = queued(mangaId = 1L, sourceName = "src_a", timestamp = 1L, isPaused = true)
		val waiting = queued(mangaId = 2L, sourceName = "src_b", timestamp = 2L, isPaused = false)
		val snapshot1 = DownloadQueuePlanner.computeActiveSnapshot(emptyList(), emptySet(), emptySet(), emptySet(), isOnline = true)
		val first = DownloadQueuePlanner.selectQueuedToPromote(listOf(paused, waiting), snapshot1)
		assertEquals(listOf(2L), first.map { it.task.mangaId })

		val unpaused = paused.copy(task = paused.task.copy(isPaused = false))
		val snapshot2 = DownloadQueuePlanner.computeActiveSnapshot(emptyList(), emptySet(), emptySet(), emptySet(), isOnline = true)
		val second = DownloadQueuePlanner.selectQueuedToPromote(listOf(unpaused, waiting), snapshot2)
		assertEquals(listOf(1L, 2L), second.map { it.task.mangaId })
	}

	@Test
	fun queueSerializationRoundTripsAllFields() {
		val id = UUID.randomUUID()
		val original = listOf(
			QueuedDownload(
				id = id,
				sourceName = "MangaDex",
				timestamp = 1_700_000_000_123L,
				task = task(
					mangaId = 987654321L,
					isPaused = true,
					isSilent = true,
					chaptersIds = longArrayOf(11L, 22L, 33L),
					destination = File("/tmp/downloads"),
					format = DownloadFormat.SINGLE_CBZ,
					allowMeteredNetwork = false,
				),
			),
		)

		val encoded = DownloadQueuePlanner.serializeQueue(original)
		val decoded = DownloadQueuePlanner.deserializeQueue(encoded)
		assertEquals(1, decoded.size)
		val entry = decoded.single()
		assertEquals(id, entry.id)
		assertEquals("MangaDex", entry.sourceName)
		assertEquals(1_700_000_000_123L, entry.timestamp)
		assertEquals(original.single().task, entry.task)
	}

	@Test
	fun downloadStateProgressBoundsPreventZeroPercentAndOverflow() {
		val empty = DownloadState(manga = testManga(), isIndeterminate = false, totalChapters = 0, totalPages = 0)
		assertEquals(0, empty.max)
		assertEquals(0, empty.progress)
		assertEquals(ReadingProgress.PROGRESS_NONE, empty.percent, 0f)
		assertFalse(empty.isParticularProgress)

		val overflow = DownloadState(
			manga = testManga(),
			isIndeterminate = false,
			totalChapters = 2,
			totalPages = 10,
			currentChapter = 2,
			currentPage = 5,
		)
		assertEquals(20, overflow.max)
		assertEquals(20, overflow.progress)
		assertEquals(1f, overflow.percent, 0f)
		assertTrue(overflow.isParticularProgress)

		val queued = overflow.copy(isQueued = true)
		assertFalse(queued.isParticularProgress)
	}
}
