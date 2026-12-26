package org.nemuri.app.ui.enhance

import org.junit.Assert.assertEquals
import org.junit.Test

class EnhanceHubFormattersTest {

	@Test
	fun formatStorageMbHandlesZeroKbAndMb() {
		assertEquals("0 MB", formatStorageMb(0L))
		assertEquals("0.5 MB", formatStorageMb(512L * 1024L))
		assertEquals("24 MB", formatStorageMb(24L * 1024L * 1024L))
	}

	@Test
	fun formatHubDurationFormatsMinutesAndHours() {
		assertEquals("0m", formatHubDuration(0L))
		assertEquals("45m", formatHubDuration(45L * 60_000L))
		assertEquals("2h 0m", formatHubDuration(120L * 60_000L))
		assertEquals("2h 15m", formatHubDuration(135L * 60_000L))
	}
}
