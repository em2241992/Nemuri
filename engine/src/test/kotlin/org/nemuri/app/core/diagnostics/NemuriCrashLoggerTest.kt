package org.nemuri.app.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NemuriCrashLoggerTest {

	@get:Rule
	val tmpFolder = TemporaryFolder()

	@Test
	fun parseReportFileReturnsNullForMissingOrEmptyFile() {
		val missing = File(tmpFolder.root, "missing.log")
		assertNull(NemuriCrashLogger.parseReportFile(missing))

		val empty = tmpFolder.newFile("empty.log")
		assertNull(NemuriCrashLogger.parseReportFile(empty))
	}

	@Test
	fun writeReportAndParseReportFileRoundTripMetadataAndCause() {
		val target = File(tmpFolder.root, NemuriCrashLogger.LOG_FILE_NAME)
		val root = IllegalArgumentException("bad argument value")
		val top = IllegalStateException("outer failure\nsecond line", root)

		val ok = NemuriCrashLogger.writeReport(
			targetFile = target,
			threadName = "RenderThread-1",
			throwable = top,
			versionLabel = "0.2.1-beta (githubRelease)",
			timestampMs = 1_735_689_600_000L,
			freeHeapMb = 412L,
		)

		assertTrue(ok)
		val parsed = NemuriCrashLogger.parseReportFile(target)
		assertNotNull(parsed)
		requireNotNull(parsed)
		assertEquals(1_735_689_600_000L, parsed.timestampMs)
		assertEquals("0.2.1-beta (githubRelease)", parsed.versionLabel)
		assertEquals("RenderThread-1", parsed.threadName)
		assertEquals(412L, parsed.freeHeapMb)
		assertEquals("IllegalStateException: outer failure second line", parsed.summaryLine)
		assertTrue(parsed.fullReport.contains("Caused by: IllegalArgumentException: bad argument value"))
	}
}
