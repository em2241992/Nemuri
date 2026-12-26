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
}
