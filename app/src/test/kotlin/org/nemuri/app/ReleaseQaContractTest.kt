package org.nemuri.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.core.db.DatabaseHealthSnapshot
import org.nemuri.app.core.diagnostics.QaCheckStatus
import org.nemuri.app.core.diagnostics.ReleaseQaSelfCheck
import java.io.File

class ReleaseQaContractTest {

	@Test
	fun `all interactive Hilt activities mount DatabaseMaintenanceLockOverlay`() {
		val requiredActivities = listOf(
			"src/main/kotlin/org/nemuri/app/MainActivity.kt",
			"src/main/kotlin/org/nemuri/app/reader/ReaderActivity.kt",
			"src/main/kotlin/org/nemuri/app/browser/CloudFlareActivity.kt",
			"src/main/kotlin/org/nemuri/app/browser/NemuriBrowserActivity.kt",
		)
		requiredActivities.forEach { relPath ->
			val file = resolveFile(relPath)
			assertTrue("Missing activity file: $relPath", file.isFile)
			val text = file.readText()
			assertTrue(
				"$relPath must mount DatabaseMaintenanceLockOverlay",
				text.contains("DatabaseMaintenanceLockOverlay("),
			)
			assertTrue(
				"$relPath must observe dbMaintenanceRunState",
				text.contains("dbMaintenanceRunState"),
			)
			assertTrue(
				"$relPath must keep screen on while compacting",
				text.contains("FLAG_KEEP_SCREEN_ON"),
			)
		}

		// CrashReportActivity must stay standalone without Hilt/DB dependencies
		val crashText = resolveFile("src/main/kotlin/org/nemuri/app/crash/CrashReportActivity.kt").readText()
		assertFalse(
			"CrashReportActivity must not depend on DatabaseMaintenanceManager",
			crashText.contains("DatabaseMaintenanceManager"),
		)
	}

	@Test
	fun `proguard rules keep native JNI and AI runtimes`() {
		val rules = resolveFile("proguard-rules.pro").readText()
		val requiredKeeps = listOf(
			"native <methods>;",
			"org.koitharu.kotatsu.core.image.JxlDecoder",
			"com.google.mlkit.**",
			"com.google.ai.edge.litertlm.**",
			"ai.onnxruntime.**",
			"com.qualcomm.**",
			"app.cash.quickjs.**",
			"org.nemuri.app.crash.**",
			"org.nemuri.app.core.diagnostics.**",
			"org.nemuri.app.core.crosswalk.**",
		)
		requiredKeeps.forEach { token ->
			assertTrue("proguard-rules.pro missing keep rule for: $token", rules.contains(token))
		}
	}

	@Test
	fun `manifest wires backup rules and worker enforces safety constraints`() {
		val manifest = resolveFile("src/main/AndroidManifest.xml").readText()
		assertTrue(manifest.contains("android:allowBackup=\"true\""))
		assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
		assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))

		val worker = resolveRepoFile("engine/src/main/kotlin/org/koitharu/kotatsu/core/db/DatabaseMaintenanceWorker.kt").readText()
		assertTrue(worker.contains(".setRequiresDeviceIdle(true)"))
		assertTrue(worker.contains(".setRequiresBatteryNotLow(true)"))
		assertTrue(worker.contains(".setRequiresStorageNotLow(true)"))
		assertTrue(worker.contains("lockAppUi = false"))
	}

	@Test
	fun `evaluateStorageItem reports WARN unmeasured, FAIL insufficient, and PASS sufficient`() {
		val mb = 1024L * 1024L
		val unmeasured = ReleaseQaSelfCheck.evaluateStorageItem(
			DatabaseHealthSnapshot(totalBytes = 20L * mb),
			includeBackup = true,
		)
		assertEquals(QaCheckStatus.WARN, unmeasured.status)

		val low = ReleaseQaSelfCheck.evaluateStorageItem(
			DatabaseHealthSnapshot(totalBytes = 20L * mb, availableStorageBytes = 32L * mb),
			includeBackup = true,
		)
		assertEquals(QaCheckStatus.FAIL, low.status)

		val ok = ReleaseQaSelfCheck.evaluateStorageItem(
			DatabaseHealthSnapshot(totalBytes = 20L * mb, availableStorageBytes = 512L * mb),
			includeBackup = true,
		)
		assertEquals(QaCheckStatus.PASS, ok.status)
	}

	private fun resolveFile(appRelativePath: String): File {
		val direct = File(appRelativePath)
		if (direct.isFile) return direct
		return File("app/$appRelativePath")
	}

	private fun resolveRepoFile(repoRelativePath: String): File {
		val direct = File(repoRelativePath)
		if (direct.isFile) return direct
		return File("../$repoRelativePath")
	}
}
