package org.nemuri.app.core.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheQuotaTrimmerTest {

	@get:Rule
	val tmpFolder = TemporaryFolder()

	private fun createSizedFile(dir: File, name: String, bytes: Int, lastModifiedMs: Long): File {
		val file = File(dir, name)
		file.parentFile?.mkdirs()
		file.writeBytes(ByteArray(bytes) { 0x42 })
		file.setLastModified(lastModifiedMs)
		return file
	}

	@Test
	fun trimDirectoryToQuotaReturnsZeroWhenUnderQuota() {
		val dir = tmpFolder.newFolder("under_quota")
		val now = 1_000_000_000L
		createSizedFile(dir, "a.jpg", 1024, now - 60_000L)
		createSizedFile(dir, "b.jpg", 1024, now - 120_000L)

		val freed = CacheQuotaTrimmer.trimDirectoryToQuota(
			dir = dir,
			maxBytes = 4096L,
			nowMs = now,
			graceMs = 0L,
		)

		assertEquals(0L, freed)
		assertTrue(File(dir, "a.jpg").exists())
		assertTrue(File(dir, "b.jpg").exists())
	}

	@Test
	fun trimDirectoryToQuotaEvictsOldestFirstAndSparesRecentGraceWindow() {
		val dir = tmpFolder.newFolder("lru_evict")
		val now = 2_000_000_000L
		val grace = 30L * 60L * 1000L
		val oldest = createSizedFile(dir, "oldest.jpg", 1000, now - grace - 300_000L)
		val older = createSizedFile(dir, "older.jpg", 1000, now - grace - 100_000L)
		val recent = createSizedFile(dir, "recent_active.jpg", 1500, now - 60_000L)

		// Total = 3500, max = 2000. Oldest two total 2000, recent (1500) must be spared by grace window.
		val freed = CacheQuotaTrimmer.trimDirectoryToQuota(
			dir = dir,
			maxBytes = 2000L,
			nowMs = now,
			graceMs = grace,
		)

		assertEquals(2000L, freed)
		assertFalse(oldest.exists())
		assertFalse(older.exists())
		assertTrue(recent.exists())
	}

	@Test
	fun trimOrphanCoversOlderThanSparesProtectedAndFreshCovers() {
		val dir = tmpFolder.newFolder("covers")
		val now = 5_000_000_000L
		val maxAge = 14L * 24L * 60L * 60L * 1000L

		val staleOrphan = createSizedFile(dir, "orphan_hash.webp", 512, now - maxAge - 10_000L)
		val staleProtected = createSizedFile(dir, "fav_hash.webp", 768, now - maxAge - 10_000L)
		val freshOrphan = createSizedFile(dir, "fresh_hash.webp", 640, now - 60_000L)

		val freed = CacheQuotaTrimmer.trimOrphanCoversOlderThan(
			coverDir = dir,
			protectedHashes = setOf("fav_hash"),
			maxAgeMs = maxAge,
			nowMs = now,
			graceMs = 0L,
		)

		assertEquals(512L, freed)
		assertFalse(staleOrphan.exists())
		assertTrue(staleProtected.exists())
		assertTrue(freshOrphan.exists())
	}
}
