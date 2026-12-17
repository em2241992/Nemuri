package org.koitharu.kotatsu.core.db.migrations

import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class Migration42To43SchemaTest {

	private val json = Json { ignoreUnknownKeys = true }

	private fun locateSchemaFile(version: Int): File {
		val candidates = listOf(
			File("schemas/org.koitharu.kotatsu.core.db.MangaDatabase/$version.json"),
			File("engine/schemas/org.koitharu.kotatsu.core.db.MangaDatabase/$version.json"),
		)
		return candidates.firstOrNull { it.isFile }
			?: error("Could not locate Room schema $version.json from ${File(".").absolutePath}")
	}

	private fun normalizeSql(raw: String): String =
		raw.replace(Regex("\\s+"), " ")
			.replace("( ", "(")
			.replace(" )", ")")
			.trim()

	private fun loadIndicesByName(version: Int): Map<String, String> {
		val root = json.parseToJsonElement(locateSchemaFile(version).readText()).jsonObject
		val entities = root["database"]!!.jsonObject["entities"]!!.jsonArray
		val result = LinkedHashMap<String, String>()
		for (element in entities) {
			val entityObj = element.jsonObject
			val tableName = entityObj["tableName"]!!.jsonPrimitive.content
			val indices = entityObj["indices"]?.jsonArray.orEmpty()
			for (idxElement in indices) {
				val idxObj = idxElement.jsonObject
				val name = idxObj["name"]!!.jsonPrimitive.content
				val createSql = idxObj["createSql"]!!.jsonPrimitive.content
					.replace("\${TABLE_NAME}", tableName)
				result[name] = normalizeSql(createSql)
			}
		}
		return result
	}

	@Test
	fun migration42To43_matchesRoom43IndicesCharacterForCharacter() {
		val indices42 = loadIndicesByName(42)
		val indices43 = loadIndicesByName(43)

		val removedNames = indices42.keys - indices43.keys
		val addedNames = indices43.keys - indices42.keys

		assertTrue("Migration 42->43 should drop redundant indices", removedNames.isNotEmpty())
		assertTrue("Migration 42->43 should add hot-path indices", addedNames.isNotEmpty())

		val executedSql = mutableListOf<String>()
		val proxyDb = Proxy.newProxyInstance(
			SupportSQLiteDatabase::class.java.classLoader,
			arrayOf(SupportSQLiteDatabase::class.java),
		) { _, method, args ->
			when (method.name) {
				"execSQL" -> {
					val sql = args?.firstOrNull() as? String
					if (sql != null) executedSql += normalizeSql(sql)
					Unit
				}
				"isOpen", "inTransaction", "isReadOnly", "isWriteAheadLoggingEnabled" -> false
				"getVersion" -> 42
				"getMaximumSize", "getPageSize", "setMaximumSize" -> 0L
				else -> when (method.returnType) {
					Boolean::class.javaPrimitiveType -> false
					Int::class.javaPrimitiveType -> 0
					Long::class.javaPrimitiveType -> 0L
					else -> null
				}
			}
		} as SupportSQLiteDatabase

		Migration42To43().migrate(proxyDb)

		val executedSet = executedSql.toSet()
		for (name in removedNames) {
			assertTrue(
				"Migration42To43 must drop redundant index $name",
				normalizeSql("DROP INDEX IF EXISTS `$name`") in executedSet,
			)
		}
		for (name in addedNames) {
			assertTrue(
				"Migration42To43 must create index $name",
				indices43.getValue(name) in executedSet,
			)
		}

		// Verify 43.json entity tables match mihon_chapter_memos, FKs, and external-content FTS4
		val entities43 = json.parseToJsonElement(locateSchemaFile(43).readText())
			.jsonObject["database"]!!.jsonObject["entities"]!!.jsonArray
			.associateBy { it.jsonObject["tableName"]!!.jsonPrimitive.content }

		val memosSql = entities43.getValue("mihon_chapter_memos").jsonObject["createSql"]!!.jsonPrimitive.content
			.replace("\${TABLE_NAME}", "mihon_chapter_memos")
		assertTrue(
			"Migration42To43 must create mihon_chapter_memos matching 43.json",
			normalizeSql(memosSql) in executedSet,
		)

		val ftsObj = entities43.getValue("dim_master_crosswalk_fts").jsonObject
		val ftsSql = ftsObj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", "dim_master_crosswalk_fts")
		assertTrue(
			"Migration42To43 must recreate dim_master_crosswalk_fts as external-content FTS4",
			normalizeSql(ftsSql) in executedSet,
		)
		val syncTriggers = ftsObj["contentSyncTriggers"]?.jsonArray.orEmpty()
		assertEquals("Expected 4 Room FTS content-sync triggers", 4, syncTriggers.size)
		for (trig in syncTriggers) {
			assertTrue(
				"Migration42To43 must create FTS sync trigger",
				normalizeSql(trig.jsonPrimitive.content) in executedSet,
			)
		}

		assertTrue(
			"Migration42To43 must rebuild external-content FTS4 index",
			normalizeSql("INSERT INTO `dim_master_crosswalk_fts`(`dim_master_crosswalk_fts`) VALUES('rebuild')") in executedSet,
		)
		assertTrue("Migration42To43 must run ANALYZE", "ANALYZE" in executedSet)
	}
}
