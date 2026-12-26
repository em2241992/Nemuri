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

class Migration43To44SchemaTest {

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
	fun migration43To44_matchesRoom44IndicesCharacterForCharacter() {
		val indices43 = loadIndicesByName(43)
		val indices44 = loadIndicesByName(44)

		val addedNames = indices44.keys - indices43.keys
		assertTrue("Migration 43->44 should add index_chapters_chapter_id", "index_chapters_chapter_id" in addedNames)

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
				"getVersion" -> 43
				"getMaximumSize", "getPageSize", "setMaximumSize" -> 0L
				else -> when (method.returnType) {
					Boolean::class.javaPrimitiveType -> false
					Int::class.javaPrimitiveType -> 0
					Long::class.javaPrimitiveType -> 0L
					else -> null
				}
			}
		} as SupportSQLiteDatabase

		Migration43To44().migrate(proxyDb)

		val executedSet = executedSql.toSet()
		for (name in addedNames) {
			assertTrue(
				"Migration43To44 must create index $name",
				indices44.getValue(name) in executedSet,
			)
		}
	}
}
