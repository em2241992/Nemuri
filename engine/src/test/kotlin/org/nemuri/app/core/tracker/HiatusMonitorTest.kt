package org.nemuri.app.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.MangaState
import java.time.Instant
import java.time.temporal.ChronoUnit

class HiatusMonitorTest {

	@Test
	fun `triggers after 90+ days dormancy when new chapters release`() {
		val now = Instant.parse("2026-11-28T00:00:00Z")
		val lastChapter = now.minus(120, ChronoUnit.DAYS)
		val days = HiatusMonitor.evaluateReturnFromHiatus(
			previousState = MangaState.ONGOING,
			newState = MangaState.ONGOING,
			lastChapterInstant = lastChapter,
			newChaptersCount = 2,
			now = now,
		)
		assertEquals(120, days)
	}

	@Test
	fun `triggers immediately on PAUSED to ONGOING status transition`() {
		val now = Instant.parse("2026-11-28T00:00:00Z")
		val lastChapter = now.minus(15, ChronoUnit.DAYS)
		val days = HiatusMonitor.evaluateReturnFromHiatus(
			previousState = MangaState.PAUSED,
			newState = MangaState.ONGOING,
			lastChapterInstant = lastChapter,
			newChaptersCount = 1,
			now = now,
		)
		assertEquals(15, days)
	}

	@Test
	fun `does not trigger for normal recent updates or empty chapter list`() {
		val now = Instant.parse("2026-11-28T00:00:00Z")
		assertNull(
			HiatusMonitor.evaluateReturnFromHiatus(
				previousState = MangaState.ONGOING,
				newState = MangaState.ONGOING,
				lastChapterInstant = now.minus(7, ChronoUnit.DAYS),
				newChaptersCount = 1,
				now = now,
			),
		)
		assertNull(
			HiatusMonitor.evaluateReturnFromHiatus(
				previousState = MangaState.PAUSED,
				newState = MangaState.ONGOING,
				lastChapterInstant = now.minus(200, ChronoUnit.DAYS),
				newChaptersCount = 0,
				now = now,
			),
		)
	}
}
