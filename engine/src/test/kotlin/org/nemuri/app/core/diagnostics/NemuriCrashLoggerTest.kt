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
	val tempFolder = TemporaryFolder()

	@Test
	fun writeReportAndParseFilePreservesMetadataAndCapsFramesAt35() {
		val logFile = File(tempFolder.root, NemuriCrashLogger.LOG_FILE_NAME)
		val synthetic = IllegalStateException("Boom during page decode")
		synthetic.stackTrace = Array(60) { index ->
			StackTraceElement("org.nemuri.TestClass", "step$index", "TestClass.kt", 10 + index)
		}

		val written = NemuriCrashLogger.writeReport(
			targetFile = logFile,
			threadName = "ReaderDecodeThread",
			throwable = synthetic,
			versionLabel = "1.0.0 (release)",
			timestampMs = 1_700_000_000_000L,
			freeHeapMb = 128L,
		)

		assertTrue(written)
		val parsed = NemuriCrashLogger.parseReportFile(logFile)
		assertNotNull(parsed)
		assertEquals(1_700_000_000_000L, parsed!!.timestampMs)
		assertEquals("1.0.0 (release)", parsed.versionLabel)
		assertEquals("ReaderDecodeThread", parsed.threadName)
		assertEquals(128L, parsed.freeHeapMb)
		assertEquals("IllegalStateException: Boom during page decode", parsed.summaryLine)
		val frameLines = parsed.fullReport.lineSequence().count { it.startsWith("\tat ") }
		assertEquals(NemuriCrashLogger.MAX_STACK_FRAMES, frameLines)
	}

	@Test
	fun parseReportFileReturnsNullWhenMissingOrBlank() {
		val missing = File(tempFolder.root, "missing.log")
		assertNull(NemuriCrashLogger.parseReportFile(missing))

		val blank = File(tempFolder.root, "blank.log").apply { writeText("   \n") }
		assertNull(NemuriCrashLogger.parseReportFile(blank))
	}
}
