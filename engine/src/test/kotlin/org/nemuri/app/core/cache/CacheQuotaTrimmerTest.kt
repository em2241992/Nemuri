package org.nemuri.app.core.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CacheQuotaTrimmerTest {

	@Test
	fun `trimDirectoryToQuota evicts oldest files first until total size is at or below maxBytes`() {
		val tempDir = Files.createTempDirectory("trim_lru_test").toFile()
		try {
			val nowMs = 1_700_000_000_000L
			val old1 = writeSizedFile(tempDir, "old1.webp", 400, lastModified = nowMs - 10 * 3_600_000L)
			val old2 = writeSizedFile(tempDir, "old2.webp", 400, lastModified = nowMs - 8 * 3_600_000L)
			val mid = writeSizedFile(tempDir, "mid.webp", 300, lastModified = nowMs - 4 * 3_600_000L)
			val newer = writeSizedFile(tempDir, "newer.webp", 300, lastModified = nowMs - 2 * 3_600_000L)

			// Total = 1400 bytes, maxBytes = 650 bytes -> must delete old1 (400) + old2 (400) = 800, leaving 600 <= 650
			val freed = CacheQuotaTrimmer.trimDirectoryToQuota(
				dir = tempDir,
				maxBytes = 650L,
				nowMs = nowMs,
			)

			assertEquals(800L, freed)
			assertFalse(old1.exists())
			assertFalse(old2.exists())
			assertTrue(mid.exists())
			assertTrue(newer.exists())
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun `trimDirectoryToQuota never deletes files modified within 30 minute grace window`() {
		val tempDir = Files.createTempDirectory("trim_grace_test").toFile()
		try {
			val nowMs = 1_700_000_000_000L
			val oldExpired = writeSizedFile(tempDir, "old_expired.bin", 300, lastModified = nowMs - 45 * 60_000L)
			val recentActive = writeSizedFile(tempDir, "recent_active.bin", 500, lastModified = nowMs - 5 * 60_000L)
			val justCreated = writeSizedFile(tempDir, "just_created.bin", 400, lastModified = nowMs - 60_000L)

			// Even with maxBytes = 100L, recent files within 30 minutes MUST NOT be deleted.
			val freed = CacheQuotaTrimmer.trimDirectoryToQuota(
				dir = tempDir,
				maxBytes = 100L,
				nowMs = nowMs,
			)

			assertEquals(300L, freed)
			assertFalse(oldExpired.exists())
			assertTrue(recentActive.exists())
			assertTrue(justCreated.exists())
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun `trimOrphanCoversOlderThan spares protected hashes and fresh covers while removing 14 day orphans`() {
		val tempDir = Files.createTempDirectory("trim_covers_test").toFile()
		try {
			val nowMs = 1_700_000_000_000L
			val shard = File(tempDir, "ab").apply { mkdirs() }
			val favOld = writeSizedFile(shard, "hash_fav.webp", 250, lastModified = nowMs - 20 * 86_400_000L)
			val orphanFresh = writeSizedFile(shard, "hash_fresh.webp", 250, lastModified = nowMs - 5 * 86_400_000L)
			val orphanStale = writeSizedFile(shard, "hash_orphan_stale.webp", 350, lastModified = nowMs - 15 * 86_400_000L)

			val freed = CacheQuotaTrimmer.trimOrphanCoversOlderThan(
				coverDir = tempDir,
				protectedHashes = setOf("hash_fav"),
				nowMs = nowMs,
			)

			assertEquals(350L, freed)
			assertTrue(favOld.exists())
			assertTrue(orphanFresh.exists())
			assertFalse(orphanStale.exists())
		} finally {
			tempDir.deleteRecursively()
		}
	}

	private fun writeSizedFile(dir: File, name: String, bytes: Int, lastModified: Long): File {
		val f = File(dir, name)
		f.writeBytes(ByteArray(bytes) { 0x41 })
		f.setLastModified(lastModified)
		return f
	}
}
