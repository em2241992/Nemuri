package org.nemuri.app.core.crosswalk

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.koitharu.kotatsu.core.db.migrations.Migration41To42
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import java.util.Locale
import java.util.zip.GZIPOutputStream

class CrosswalkSnapshotImportTest {

	@get:Rule
	val tempFolder = TemporaryFolder()

	@Test
	fun gzipSnapshotUnpack_attachesToRoomSchemaAndRebuildsFts4() {
		// 1. Build a pre-populated Crosswalk SQLite snapshot matching Room v42 DDL
		val rawSnapFile = tempFolder.newFile("source_snap.db")
		createSnapshotDb(rawSnapFile)

		val gzFile = tempFolder.newFile("crosswalk_snapshot.db.gz")
		FileInputStream(rawSnapFile).use { input ->
			GZIPOutputStream(FileOutputStream(gzFile)).use { gzip ->
				input.copyTo(gzip)
			}
		}

		// 2. Test unpackSnapshotStream (gzipped magic bytes -> SQLite format 3 header check)
		val unpackedSnap = File(tempFolder.root, "unpacked.db")
		FileInputStream(gzFile).use { stream ->
			CrosswalkResolver.unpackSnapshotStream(stream, unpackedSnap)
		}
		assertTrue("Unpacked snapshot DB should exist", unpackedSnap.isFile && unpackedSnap.length() > 100L)

		// 3. Create active Room v42 database via Migration41To42 on real SQLite
		val mainDbFile = tempFolder.newFile("main_room.db")
		openJdbcSupportDb(mainDbFile).use { mainDb ->
			Migration41To42().migrate(mainDb.supportDb)

			val imported = CrosswalkResolver.attachPrebuiltSnapshotToDb(mainDb.supportDb, unpackedSnap)
			assertEquals(2, imported)

			// Verify dim_master_crosswalk rows
			val totalRows = mainDb.supportDb.query("SELECT COUNT(*) FROM dim_master_crosswalk").use { c ->
				assertTrue(c.moveToFirst())
				c.getInt(0)
			}
			assertEquals(2, totalRows)

			val alId = mainDb.supportDb.query(
				"SELECT anilist_id, mal_id, mangaupdates_id FROM dim_master_crosswalk WHERE title_slug = 'sololeveling'",
			).use { c ->
				assertTrue("Solo Leveling row should exist", c.moveToFirst())
				Triple(c.getLong(0), c.getLong(1), c.getString(2))
			}
			assertEquals(105398L, alId.first)
			assertEquals(121496L, alId.second)
			assertEquals("151801", alId.third)

			// Verify standalone FTS4 table was synced and rebuilt cleanly
			val ftsHits = mainDb.supportDb.query(
				"SELECT DISTINCT master_work_id FROM dim_master_crosswalk_fts WHERE dim_master_crosswalk_fts MATCH 'sololeveling*'",
			).use { c ->
				buildList {
					while (c.moveToNext()) add(c.getLong(0))
				}
			}
			assertEquals(1, ftsHits.size)

			val altHits = mainDb.supportDb.query(
				"SELECT DISTINCT master_work_id FROM dim_master_crosswalk_fts WHERE dim_master_crosswalk_fts MATCH 'na honjaman*'",
			).use { c ->
				buildList {
					while (c.moveToNext()) add(c.getLong(0))
				}
			}
			assertEquals(ftsHits, altHits)
		}
	}

	@Test
	fun mergeExistingLibraryMaster_preservesMasterWorkIdForBridges() {
		val rawSnapFile = tempFolder.newFile("merge_snap.db")
		createSnapshotDb(rawSnapFile)

		val mainDbFile = tempFolder.newFile("existing_room.db")
		openJdbcSupportDb(mainDbFile).use { mainDb ->
			Migration41To42().migrate(mainDb.supportDb)

			// Pre-seed a local library work (without MU/MAL IDs) that matches Solo Leveling by slug
			mainDb.supportDb.execSQL(
				"""
				INSERT INTO dim_master_crosswalk (
					master_work_id, anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
					title_canonical, title_slug, title_english, title_romaji, title_native,
					normalized_aliases_fts, updated_at
				) VALUES (
					42, NULL, NULL, NULL, NULL, NULL,
					'Solo Leveling', 'sololeveling', NULL, NULL, NULL,
					'solo leveling sololeveling', 1000
				)
				""".trimIndent(),
			)
			mainDb.supportDb.execSQL(
				"""
				INSERT INTO bridge_source_manga (
					master_work_id, manga_id, source_name, source_url, title, is_primary, is_orphaned, linked_at
				) VALUES (42, 9001, 'ASURA', '/manga/solo-leveling', 'Solo Leveling', 1, 0, 1000)
				""".trimIndent(),
			)

			val imported = CrosswalkResolver.attachPrebuiltSnapshotToDb(mainDb.supportDb, rawSnapFile)
			assertEquals(2, imported)

			// Verify master_work_id=42 was preserved and enriched in-place rather than replaced with new autoincrement ID
			mainDb.supportDb.query(
				"SELECT master_work_id, anilist_id, mal_id, mangaupdates_id FROM dim_master_crosswalk WHERE title_slug = 'sololeveling'",
			).use { c ->
				assertTrue(c.moveToFirst())
				assertEquals(42L, c.getLong(0))
				assertEquals(105398L, c.getLong(1))
				assertEquals(121496L, c.getLong(2))
				assertEquals("151801", c.getString(3))
			}

			val ftsMasterId = mainDb.supportDb.query(
				"SELECT master_work_id FROM dim_master_crosswalk_fts WHERE dim_master_crosswalk_fts MATCH 'oredakelevelupnaken*'",
			).use { c ->
				assertTrue(c.moveToFirst())
				c.getLong(0)
			}
			assertEquals(42L, ftsMasterId)
		}
	}

	@Test(expected = IOException::class)
	fun unpackSnapshotStream_rejectsInvalidBytes() {
		val invalidBytes = "not a sqlite or gzip payload".toByteArray()
		val outFile = File(tempFolder.root, "invalid.db")
		CrosswalkResolver.unpackSnapshotStream(ByteArrayInputStream(invalidBytes), outFile)
	}

	@Test
	fun normalizeMangaUpdatesId_handlesNumericAndLegacyBase36() {
		assertEquals("151801", CrosswalkResolver.normalizeMangaUpdatesId("151801"))
		// Legacy base-36 slug with alphanumeric characters: "1a" -> 36 + 10 = 46, "2x" -> 72 + 33 = 105
		assertEquals("46", CrosswalkResolver.normalizeMangaUpdatesId("1a"))
		assertEquals("105", CrosswalkResolver.normalizeMangaUpdatesId("2x"))
		assertEquals(null, CrosswalkResolver.normalizeMangaUpdatesId("   "))
	}

	private fun createSnapshotDb(targetFile: File) {
		openJdbcSupportDb(targetFile).use { snapDb ->
			Migration41To42().migrate(snapDb.supportDb)
			snapDb.supportDb.execSQL(
				"""
				INSERT INTO dim_master_crosswalk (
					anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
					title_canonical, title_slug, title_english, title_romaji, title_native,
					normalized_aliases_fts, updated_at
				) VALUES (
					105398, 121496, '151801', 42001, '32d76d19-8a05-430b-9d2e-6461e0e7e680',
					'Solo Leveling', 'sololeveling', 'Solo Leveling', 'Ore dake Level Up na Ken', '俺だけレベルアップな件',
					'solo leveling sololeveling only i level up na honjaman ore dake ken oredakelevelupnaken',
					1700000000000
				)
				""".trimIndent(),
			)
			snapDb.supportDb.execSQL(
				"""
				INSERT INTO dim_master_crosswalk (
					anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
					title_canonical, title_slug, title_english, title_romaji, title_native,
					normalized_aliases_fts, updated_at
				) VALUES (
					114745, 124405, '161955', NULL, '771f8d2f-3b5c-4c31-91f2-11a7c45f2c90',
					'Omniscient Reader''s Viewpoint', 'omniscientreadersviewpoint', 'Omniscient Reader', 'Jeonjijeok Dokja Sijeom', '전지적 독자 시점',
					'omniscient reader readers viewpoint omniscientreadersviewpoint orv jeonjijeok dokja sijeom',
					1700000000000
				)
				""".trimIndent(),
			)
		}
	}

	private fun openJdbcSupportDb(file: File): JdbcSupportDbHandle {
		val conn = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")
		var txSuccess = false
		val supportDb = Proxy.newProxyInstance(
			SupportSQLiteDatabase::class.java.classLoader,
			arrayOf(SupportSQLiteDatabase::class.java),
		) { _, method, args ->
			when (method.name) {
				"execSQL" -> {
					val sql = args?.firstOrNull() as? String ?: ""
					conn.createStatement().use { stmt -> stmt.execute(sql) }
					Unit
				}
				"query" -> {
					val sql = args?.firstOrNull() as? String ?: error("Expected SQL query")
					executeCursorQuery(conn, sql)
				}
				"beginTransaction", "beginTransactionNonExclusive" -> {
					conn.autoCommit = false
					txSuccess = false
					Unit
				}
				"setTransactionSuccessful" -> {
					txSuccess = true
					Unit
				}
				"endTransaction" -> {
					try {
						if (txSuccess) conn.commit() else conn.rollback()
					} finally {
						txSuccess = false
						conn.autoCommit = true
					}
					Unit
				}
				"inTransaction" -> !conn.autoCommit
				"isOpen" -> !conn.isClosed
				"isReadOnly", "isWriteAheadLoggingEnabled" -> false
				"close" -> {
					conn.close()
					Unit
				}
				else -> when (method.returnType) {
					Boolean::class.javaPrimitiveType -> false
					Int::class.javaPrimitiveType -> 0
					Long::class.javaPrimitiveType -> 0L
					else -> null
				}
			}
		} as SupportSQLiteDatabase
		return JdbcSupportDbHandle(conn, supportDb)
	}

	private fun executeCursorQuery(conn: Connection, sql: String): Cursor {
		val colNames = ArrayList<String>()
		val rows = ArrayList<Array<Any?>>()
		conn.createStatement().use { stmt ->
			stmt.executeQuery(sql).use { rs ->
				val meta = rs.metaData
				val colCount = meta.columnCount
				for (i in 1..colCount) {
					colNames += meta.getColumnName(i).lowercase(Locale.ROOT)
				}
				while (rs.next()) {
					rows += Array(colCount) { idx -> rs.getObject(idx + 1) }
				}
			}
		}
		var pos = -1
		var closed = false
		return Proxy.newProxyInstance(
			Cursor::class.java.classLoader,
			arrayOf(Cursor::class.java),
		) { _, method, args ->
			when (method.name) {
				"moveToFirst" -> {
					if (rows.isEmpty()) {
						pos = -1
						false
					} else {
						pos = 0
						true
					}
				}
				"moveToNext" -> {
					if (pos + 1 < rows.size) {
						pos++
						true
					} else {
						pos = rows.size
						false
					}
				}
				"getCount" -> rows.size
				"getColumnIndex" -> colNames.indexOf((args?.firstOrNull() as? String)?.lowercase(Locale.ROOT))
				"getInt" -> {
					val idx = args!![0] as Int
					(rows[pos][idx] as? Number)?.toInt() ?: 0
				}
				"getLong" -> {
					val idx = args!![0] as Int
					(rows[pos][idx] as? Number)?.toLong() ?: 0L
				}
				"getString" -> {
					val idx = args!![0] as Int
					rows[pos][idx]?.toString()
				}
				"isNull" -> {
					val idx = args!![0] as Int
					rows[pos][idx] == null
				}
				"isClosed" -> closed
				"close" -> {
					closed = true
					Unit
				}
				else -> when (method.returnType) {
					Boolean::class.javaPrimitiveType -> false
					Int::class.javaPrimitiveType -> -1
					Long::class.javaPrimitiveType -> 0L
					else -> null
				}
			}
		} as Cursor
	}

	private class JdbcSupportDbHandle(
		private val conn: Connection,
		val supportDb: SupportSQLiteDatabase,
	) : AutoCloseable {
		override fun close() {
			if (!conn.isClosed) conn.close()
		}
	}
}
