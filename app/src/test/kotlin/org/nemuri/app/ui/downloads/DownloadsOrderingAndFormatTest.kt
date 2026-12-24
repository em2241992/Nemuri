package org.nemuri.app.ui.downloads

import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class DownloadsOrderingAndFormatTest {

	private fun entry(
		section: DownloadSection,
		timestamp: Long,
		state: WorkInfo.State = WorkInfo.State.RUNNING,
		isPaused: Boolean = false,
	) = DownloadEntryItem(
		id = UUID.randomUUID(),
		manga = null,
		mangaTitle = "Title $timestamp",
		workState = state,
		section = section,
		progress = 0,
		max = 0,
		isPaused = isPaused,
		isIndeterminate = false,
		error = null,
		etaMillis = -1L,
		downloadedChapters = 0,
		statusLabel = "",
		timestamp = timestamp,
	)

	@Test
	fun sortsActiveEarliestFirstQueuedFifoAndFinishedNewestFirst() {
		val entries = listOf(
			entry(DownloadSection.ACTIVE, 300L),
			entry(DownloadSection.ACTIVE, 100L),
			entry(DownloadSection.QUEUED, 500L, WorkInfo.State.ENQUEUED),
			entry(DownloadSection.QUEUED, 200L, WorkInfo.State.ENQUEUED),
			entry(DownloadSection.FINISHED, 10L, WorkInfo.State.SUCCEEDED),
			entry(DownloadSection.FINISHED, 40L, WorkInfo.State.FAILED),
		)

		val (active, queued, finished) = sortDownloadEntries(entries)
		assertEquals(listOf(100L, 300L), active.map { it.timestamp })
		assertEquals(listOf(200L, 500L), queued.map { it.timestamp })
		assertEquals(listOf(40L, 10L), finished.map { it.timestamp })
	}

	@Test
	fun computeRemainingEtaSecondsNeverExposesRawEpoch() {
		val now = 1_700_000_000_000L
		assertEquals(125L, computeRemainingEtaSeconds(etaEpochMs = now + 125_400L, nowMs = now))
		assertEquals(0L, computeRemainingEtaSeconds(etaEpochMs = now, nowMs = now))
		assertEquals(0L, computeRemainingEtaSeconds(etaEpochMs = now - 60_000L, nowMs = now))
		assertEquals(0L, computeRemainingEtaSeconds(etaEpochMs = -1L, nowMs = now))
	}

	@Test
	fun statusLabelHandlesWaitingPausedAndZeroMaxCleanly() {
		val now = 1_700_000_000_000L
		assertEquals(
			"Waiting for slot…",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.ENQUEUED,
				isWaitingToResume = true,
				isPaused = false,
				isIndeterminate = false,
				progress = 3,
				max = 10,
				error = null,
				etaEpochMs = -1L,
				downloadedChapters = 0,
				nowMs = now,
			),
		)
		assertEquals(
			"Paused • Network error",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.RUNNING,
				isWaitingToResume = false,
				isPaused = true,
				isIndeterminate = false,
				progress = 2,
				max = 10,
				error = "Network error",
				etaEpochMs = -1L,
				downloadedChapters = 0,
				nowMs = now,
			),
		)
		assertEquals(
			"Paused",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.RUNNING,
				isWaitingToResume = false,
				isPaused = true,
				isIndeterminate = false,
				progress = 1,
				max = 0,
				error = null,
				etaEpochMs = -1L,
				downloadedChapters = 0,
				nowMs = now,
			),
		)
		assertEquals(
			"Preparing download…",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.RUNNING,
				isWaitingToResume = false,
				isPaused = false,
				isIndeterminate = false,
				progress = 0,
				max = 0,
				error = null,
				etaEpochMs = -1L,
				downloadedChapters = 0,
				nowMs = now,
			),
		)
	}

	@Test
	fun statusLabelFormatsRunningEtaAndTerminalStates() {
		val now = 1_700_000_000_000L
		assertEquals(
			"Downloading 4 / 20 • 01:30",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.RUNNING,
				isWaitingToResume = false,
				isPaused = false,
				isIndeterminate = false,
				progress = 4,
				max = 20,
				error = null,
				etaEpochMs = now + 90_000L,
				downloadedChapters = 0,
				nowMs = now,
				formatElapsed = { sec -> "%02d:%02d".format(sec / 60, sec % 60) },
			),
		)
		assertEquals(
			"Paused in queue",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.ENQUEUED,
				isWaitingToResume = false,
				isPaused = true,
				isIndeterminate = false,
				progress = 0,
				max = 0,
				error = null,
				etaEpochMs = -1L,
				downloadedChapters = 0,
				nowMs = now,
			),
		)
		assertEquals(
			"Completed • 3 chapter(s)",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.SUCCEEDED,
				isWaitingToResume = false,
				isPaused = false,
				isIndeterminate = false,
				progress = 30,
				max = 30,
				error = null,
				etaEpochMs = -1L,
				downloadedChapters = 3,
				nowMs = now,
			),
		)
		assertEquals(
			"HTTP 403",
			formatDownloadStatusLabel(
				effectiveState = WorkInfo.State.FAILED,
				isWaitingToResume = false,
				isPaused = false,
				isIndeterminate = false,
				progress = 0,
				max = 0,
				error = "HTTP 403",
				etaEpochMs = -1L,
				downloadedChapters = 0,
				nowMs = now,
			),
		)
	}
}
