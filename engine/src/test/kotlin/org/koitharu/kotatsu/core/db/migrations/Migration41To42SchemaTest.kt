package org.koitharu.kotatsu.core.db.migrations

import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class Migration41To42SchemaTest {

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

	private fun loadEntitiesByTable(version: Int): Map<String, JsonObject> {
		val root = json.parseToJsonElement(locateSchemaFile(version).readText()).jsonObject
		val entities = root["database"]!!.jsonObject["entities"]!!.jsonArray
		return entities.associate { element ->
			val obj = element.jsonObject
			val tableName = obj["tableName"]!!.jsonPrimitive.content
			tableName to obj
		}
	}

	@Test
	fun migration41To42_matchesRoom42SchemaCharacterForCharacter() {
		val entities41 = loadEntitiesByTable(41)
		val entities42 = loadEntitiesByTable(42)

		assertTrue("Existing v41 tables must remain present in v42", entities42.keys.containsAll(entities41.keys))
		val addedTables = entities42.keys - entities41.keys
		assertEquals(
			setOf("dim_master_crosswalk", "dim_master_crosswalk_fts", "bridge_source_manga"),
			addedTables,
		)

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
				"getVersion" -> 41
				"getMaximumSize", "getPageSize", "setMaximumSize" -> 0L
				else -> when (method.returnType) {
					Boolean::class.javaPrimitiveType -> false
					Int::class.javaPrimitiveType -> 0
					Long::class.javaPrimitiveType -> 0L
					else -> null
				}
			}
		} as SupportSQLiteDatabase

		Migration41To42().migrate(proxyDb)

		val expectedStatements = mutableSetOf<String>()
		for (tableName in addedTables) {
			val entityObj = entities42.getValue(tableName)
			val createSql = entityObj["createSql"]!!.jsonPrimitive.content
				.replace("\${TABLE_NAME}", tableName)
			expectedStatements += normalizeSql(createSql)

			val indices = entityObj["indices"]?.jsonArray.orEmpty()
			for (idxElement in indices) {
				val idxSql = idxElement.jsonObject["createSql"]!!.jsonPrimitive.content
					.replace("\${TABLE_NAME}", tableName)
				expectedStatements += normalizeSql(idxSql)
			}
		}

		assertEquals(
			"Migration41To42 SQL statements must match Room 42.json DDL exactly",
			expectedStatements,
			executedSql.toSet(),
		)
	}
}
