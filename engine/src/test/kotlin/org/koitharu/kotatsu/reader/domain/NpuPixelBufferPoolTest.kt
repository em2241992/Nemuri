package org.koitharu.kotatsu.reader.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NpuPixelBufferPoolTest {

	@Test
	fun acquireAndReleaseReusesPooledBufferAndRespectsClear() {
		val pool = NpuPixelBufferPool(maxEntries = 2, maxElements = 1_000_000)

		val first = pool.acquire(10_000)
		assertEquals(10_000, first.size)
		pool.release(first)

		val reused = pool.acquire(9_500)
		assertSame(first, reused)

		pool.release(reused)
		pool.clear()

		val fresh = pool.acquire(9_500)
		assertNotSame(first, fresh)
		assertEquals(9_500, fresh.size)
	}

	@Test
	fun releaseIgnoresOversizedAndDuplicateBuffersAndEvictsSmallestWhenFull() {
		val pool = NpuPixelBufferPool(maxEntries = 2, maxElements = 500_000)

		val oversized = IntArray(600_000)
		pool.release(oversized)
		val afterOversized = pool.acquire(550_000)
		assertNotSame(oversized, afterOversized)

		val small = IntArray(100_000)
		val medium = IntArray(200_000)
		val large = IntArray(300_000)
		pool.release(small)
		pool.release(small) // duplicate ignored
		pool.release(medium)
		pool.release(large) // should evict small, keeping medium and large

		assertSame(medium, pool.acquire(200_000))
		assertSame(large, pool.acquire(300_000))
		assertTrue(pool.acquire(0).isEmpty())
	}
}
