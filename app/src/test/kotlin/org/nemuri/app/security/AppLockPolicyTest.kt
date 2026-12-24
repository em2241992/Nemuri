package org.nemuri.app.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockPolicyTest {

	@Test
	fun immediateTimeoutLocksImmediatelyOnBackgroundOrHome() {
		assertTrue(AppLockPolicy.shouldLockAfterBackground(elapsedAwayMs = 0L, timeoutMs = 0L))
		assertTrue(AppLockPolicy.shouldLockAfterHomeSignal(elapsedSinceLeaveMs = 0L, timeoutMs = 0L))
	}

	@Test
	fun backgroundTimeoutBoundaryIsInclusive() {
		assertFalse(AppLockPolicy.shouldLockAfterBackground(elapsedAwayMs = 9_999L, timeoutMs = 10_000L))
		assertTrue(AppLockPolicy.shouldLockAfterBackground(elapsedAwayMs = 10_000L, timeoutMs = 10_000L))
		assertTrue(AppLockPolicy.shouldLockAfterBackground(elapsedAwayMs = 25_000L, timeoutMs = 10_000L))
	}

	@Test
	fun negativeElapsedClockSkewClampsToZero() {
		assertFalse(AppLockPolicy.shouldLockAfterBackground(elapsedAwayMs = -500L, timeoutMs = 5_000L))
		assertTrue(AppLockPolicy.shouldLockAfterBackground(elapsedAwayMs = -500L, timeoutMs = 0L))
		assertFalse(AppLockPolicy.shouldLockAfterRecents(elapsedSinceRecentsMs = -100L, timeoutMs = 0L))
	}

	@Test
	fun recentsEnforcesMinimum700msGracePeriod() {
		assertFalse(AppLockPolicy.shouldLockAfterRecents(elapsedSinceRecentsMs = 699L, timeoutMs = 0L))
		assertTrue(AppLockPolicy.shouldLockAfterRecents(elapsedSinceRecentsMs = AppLockPolicy.RECENTS_GRACE_MS, timeoutMs = 0L))
		assertTrue(AppLockPolicy.shouldLockAfterRecents(elapsedSinceRecentsMs = 1_500L, timeoutMs = 0L))
	}

	@Test
	fun userTimeoutAboveGraceFloorOverrides700ms() {
		assertFalse(AppLockPolicy.shouldLockAfterRecents(elapsedSinceRecentsMs = 5_000L, timeoutMs = 30_000L))
		assertTrue(AppLockPolicy.shouldLockAfterRecents(elapsedSinceRecentsMs = 30_000L, timeoutMs = 30_000L))
	}

	@Test
	fun homeSignalRespectsConfiguredTimeout() {
		assertFalse(AppLockPolicy.shouldLockAfterHomeSignal(elapsedSinceLeaveMs = 499L, timeoutMs = 500L))
		assertTrue(AppLockPolicy.shouldLockAfterHomeSignal(elapsedSinceLeaveMs = 500L, timeoutMs = 500L))
	}
}
