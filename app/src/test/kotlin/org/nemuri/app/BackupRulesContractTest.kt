package org.nemuri.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class BackupRulesContractTest {

	private val requiredCloudExclusions = setOf(
		"db_safety_backups",
		"ai_models",
		"upscale_models",
		"cover_vault",
		"logs",
		"manga",
		"backups",
		"exts",
		"where_was_i_cache.json",
		"download_queue.json",
	)

	private val requiredTransferExclusions = setOf(
		"db_safety_backups",
		"ai_models",
		"upscale_models",
		"cover_vault",
		"logs",
		"where_was_i_cache.json",
	)

	@Test
	fun `backup_rules excludes bulky and transient files`() {
		val file = resolveResXml("backup_rules.xml")
		val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
		val excludes = doc.getElementsByTagName("exclude")
		val paths = buildSet {
			for (i in 0 until excludes.length) {
				val node = excludes.item(i).attributes
				if (node.getNamedItem("domain")?.nodeValue == "file") {
					node.getNamedItem("path")?.nodeValue?.let(::add)
				}
			}
		}
		assertTrue("Missing cloud backup exclusions: ${requiredCloudExclusions - paths}", paths.containsAll(requiredCloudExclusions))
	}

	@Test
	fun `data_extraction_rules excludes bulky and transient files for cloud and transfer`() {
		val file = resolveResXml("data_extraction_rules.xml")
		val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)

		fun filePathsIn(sectionTag: String): Set<String> {
			val section = doc.getElementsByTagName(sectionTag).item(0)
			val children = section.childNodes
			return buildSet {
				for (i in 0 until children.length) {
					val node = children.item(i)
					if (node.nodeName == "exclude" && node.attributes.getNamedItem("domain")?.nodeValue == "file") {
						node.attributes.getNamedItem("path")?.nodeValue?.let(::add)
					}
				}
			}
		}

		val cloudPaths = filePathsIn("cloud-backup")
		val transferPaths = filePathsIn("device-transfer")
		assertTrue("Missing cloud-backup exclusions: ${requiredCloudExclusions - cloudPaths}", cloudPaths.containsAll(requiredCloudExclusions))
		assertTrue("Missing device-transfer exclusions: ${requiredTransferExclusions - transferPaths}", transferPaths.containsAll(requiredTransferExclusions))
	}

	private fun resolveResXml(name: String): File {
		val direct = File("src/main/res/xml/$name")
		if (direct.isFile) return direct
		return File("app/src/main/res/xml/$name")
	}
}
