package org.koitharu.kotatsu.core.db

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseMaintenancePolicyTest {

	@Test
	fun `shouldAutoVacuum triggers when reclaimable exceeds 4MB or 12 percent`() {
		// Under both thresholds -> false
		assertFalse(DatabaseMaintenanceManager.shouldAutoVacuum(totalBytes = 20L * 1024 * 1024, reclaimableBytes = 1L * 1024 * 1024))
		// >= 4 MB reclaimable even on huge 200 MB DB -> true
		assertTrue(DatabaseMaintenanceManager.shouldAutoVacuum(totalBytes = 200L * 1024 * 1024, reclaimableBytes = 4L * 1024 * 1024))
		// >= 12% ratio on smaller DB -> true
		assertTrue(DatabaseMaintenanceManager.shouldAutoVacuum(totalBytes = 10L * 1024 * 1024, reclaimableBytes = 2L * 1024 * 1024))
		// Zero total bytes -> false
		assertFalse(DatabaseMaintenanceManager.shouldAutoVacuum(totalBytes = 0L, reclaimableBytes = 0L))
	}

	@Test
	fun `DatabaseMaintenanceResult calculates non-negative reclaimedBytes`() {
		val shrunk = DatabaseMaintenanceResult(beforeBytes = 12_000_000L, afterBytes = 8_500_000L)
		assertTrue(shrunk.reclaimedBytes == 3_500_000L)

		val unchanged = DatabaseMaintenanceResult(beforeBytes = 5_000_000L, afterBytes = 5_200_000L)
		assertTrue(unchanged.reclaimedBytes == 0L)
	}

	@Test
	fun `calculateRequiredStorageBytes enforces floors and scales with DB size`() {
		val mb = 1024L * 1024L
		// Small DB / zero / negative use minimum floors
		assertTrue(DatabaseMaintenanceManager.calculateRequiredStorageBytes(0L, includeBackup = true) == 160L * mb)
		assertTrue(DatabaseMaintenanceManager.calculateRequiredStorageBytes(0L, includeBackup = false) == 128L * mb)
		assertTrue(DatabaseMaintenanceManager.calculateRequiredStorageBytes(-1024L, includeBackup = true) == 160L * mb)
		assertTrue(DatabaseMaintenanceManager.calculateRequiredStorageBytes(10L * mb, includeBackup = true) == 160L * mb)
		assertTrue(DatabaseMaintenanceManager.calculateRequiredStorageBytes(10L * mb, includeBackup = false) == 128L * mb)
		// Large 300 MB DB scales above minimum floors:
		// with backup: 3 * 300 + 96 = 996 MB
		// without backup: 2.5 * 300 + 64 = 814 MB
		assertTrue(DatabaseMaintenanceManager.calculateRequiredStorageBytes(300L * mb, includeBackup = true) == 996L * mb)
		assertTrue(DatabaseMaintenanceManager.calculateRequiredStorageBytes(300L * mb, includeBackup = false) == 814L * mb)
	}

	@Test
	fun `DatabaseHealthSnapshot distinguishes unmeasured sentinel and enforces exact storage boundary`() {
		val mb = 1024L * 1024L
		val unmeasured = DatabaseHealthSnapshot(totalBytes = 20L * mb)
		assertFalse(unmeasured.isStorageMeasured)
		assertFalse(unmeasured.hasEnoughStorage(includeBackup = false))
		assertFalse(unmeasured.hasEnoughStorage(includeBackup = true))

		val measuredZero = DatabaseHealthSnapshot(totalBytes = 20L * mb, availableStorageBytes = 0L)
		assertTrue(measuredZero.isStorageMeasured)
		assertFalse(measuredZero.hasEnoughStorage(includeBackup = false))

		val needWithBackup = DatabaseMaintenanceManager.calculateRequiredStorageBytes(200L * mb, includeBackup = true)
		val needWithoutBackup = DatabaseMaintenanceManager.calculateRequiredStorageBytes(200L * mb, includeBackup = false)

		val shortByOneWithBackup = DatabaseHealthSnapshot(totalBytes = 200L * mb, availableStorageBytes = needWithBackup - 1L)
		assertFalse(shortByOneWithBackup.hasEnoughStorage(includeBackup = true))
		assertTrue(shortByOneWithBackup.hasEnoughStorage(includeBackup = false))

		val exactWithBackup = DatabaseHealthSnapshot(totalBytes = 200L * mb, availableStorageBytes = needWithBackup)
		assertTrue(exactWithBackup.hasEnoughStorage(includeBackup = true))

		val shortByOneNoBackup = DatabaseHealthSnapshot(totalBytes = 200L * mb, availableStorageBytes = needWithoutBackup - 1L)
		assertFalse(shortByOneNoBackup.hasEnoughStorage(includeBackup = false))

		val exactNoBackup = DatabaseHealthSnapshot(totalBytes = 200L * mb, availableStorageBytes = needWithoutBackup)
		assertTrue(exactNoBackup.hasEnoughStorage(includeBackup = false))
	}

	@Test
	fun `DatabaseMaintenanceResult defaults failure flags to false and preserves explicit failures`() {
		val ok = DatabaseMaintenanceResult(compacted = true)
		assertFalse(ok.skippedInsufficientStorage)
		assertFalse(ok.backupFailed)
		assertTrue(ok.errorMessage == null)

		val skipped = DatabaseMaintenanceResult(
			compacted = false,
			skippedInsufficientStorage = true,
			availableStorageBytes = 50L,
			requiredStorageBytes = 100L,
		)
		assertTrue(skipped.skippedInsufficientStorage)
		assertFalse(skipped.compacted)

		val backupFail = DatabaseMaintenanceResult(
			compacted = false,
			backupFailed = true,
			errorMessage = "backup failed",
		)
		assertTrue(backupFail.backupFailed)
		assertTrue(backupFail.errorMessage == "backup failed")
	}

	@Test
	fun `isSafeBackupFile blocks path traversal and non-bk-zip files`() {
		val root = kotlin.io.path.createTempDirectory("nemuri-vault-test").toFile()
		try {
			val vaultDir = java.io.File(root, "db_safety_backups").apply { mkdirs() }
			val validBackup = java.io.File(vaultDir, "nemuri-precompact-1.bk.zip").apply { writeText("ok") }
			val wrongExt = java.io.File(vaultDir, "notes.txt").apply { writeText("no") }
			val outside = java.io.File(root, "evil.bk.zip").apply { writeText("no") }
			val traversal = java.io.File(vaultDir, "../evil.bk.zip")
			val subDir = java.io.File(vaultDir, "nested.bk.zip").apply { mkdirs() }

			assertTrue(DatabaseMaintenanceManager.isSafeBackupFile(vaultDir, validBackup))
			assertFalse(DatabaseMaintenanceManager.isSafeBackupFile(vaultDir, wrongExt))
			assertFalse(DatabaseMaintenanceManager.isSafeBackupFile(vaultDir, outside))
			assertFalse(DatabaseMaintenanceManager.isSafeBackupFile(vaultDir, traversal))
			assertFalse(DatabaseMaintenanceManager.isSafeBackupFile(vaultDir, subDir))
		} finally {
			root.deleteRecursively()
		}
	}
}
