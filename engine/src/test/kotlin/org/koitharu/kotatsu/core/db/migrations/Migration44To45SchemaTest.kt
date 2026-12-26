package org.koitharu.kotatsu.core.db.migrations

import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class Migration44To45SchemaTest {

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

	private fun loadTablesByName(version: Int): Map<String, String> {
		val root = json.parseToJsonElement(locateSchemaFile(version).readText()).jsonObject
		val entities = root["database"]!!.jsonObject["entities"]!!.jsonArray
		val result = LinkedHashMap<String, String>()
		for (element in entities) {
			val entityObj = element.jsonObject
			val tableName = entityObj["tableName"]!!.jsonPrimitive.content
			val createSql = entityObj["createSql"]!!.jsonPrimitive.content
				.replace("\${TABLE_NAME}", tableName)
			result[tableName] = normalizeSql(createSql)
		}
		return result
	}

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
	fun migration44To45_matchesRoom45TablesAndIndicesCharacterForCharacter() {
		val tables44 = loadTablesByName(44)
		val tables45 = loadTablesByName(45)
		val addedTables = tables45.keys - tables44.keys
		assertTrue("Expected manga_alt_titles table", "manga_alt_titles" in addedTables)
		assertTrue("Expected title_alias_cache table", "title_alias_cache" in addedTables)

		val indices44 = loadIndicesByName(44)
		val indices45 = loadIndicesByName(45)
		val addedIndices = indices45.keys - indices44.keys
		assertTrue("Expected 4 added indices, found: $addedIndices", addedIndices.size == 4)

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
				"getVersion" -> 44
				"getMaximumSize", "getPageSize", "setMaximumSize" -> 0L
				else -> when (method.returnType) {
					Boolean::class.javaPrimitiveType -> false
					Int::class.javaPrimitiveType -> 0
					Long::class.javaPrimitiveType -> 0L
					else -> null
				}
			}
		} as SupportSQLiteDatabase

		Migration44To45().migrate(proxyDb)

		val executedSet = executedSql.toSet()
		for (table in addedTables) {
			assertTrue(
				"Migration44To45 must create table $table with exact SQL:\nexpected: ${tables45.getValue(table)}\nactual: $executedSet",
				tables45.getValue(table) in executedSet,
			)
		}
		for (index in addedIndices) {
			assertTrue(
				"Migration44To45 must create index $index with exact SQL:\nexpected: ${indices45.getValue(index)}\nactual: $executedSet",
				indices45.getValue(index) in executedSet,
			)
		}
	}
}
