package org.nemuri.app.reader

import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import org.koitharu.kotatsu.core.util.ext.isZipUri

internal object NovelHtmlParser {

	private val HTML_COMMENT_REGEX = Regex("(?is)<!--.*?-->")
	private val HTML_STRIP_HEAD_REGEX = Regex("(?is)<(head|style|script|title)[^>]*>.*?</\\1>")
	private val HTML_BODY_REGEX = Regex("(?is)<body[^>]*>(.*?)</body>")
	private val HTML_BLOCK_PATTERN = Regex(
		"(?is)<(h[1-6]|p|blockquote|li|pre|div)[^>]*>(.*?)</\\1>|<hr[^>]*/?>|<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>|<image[^>]+(?:xlink:href|href)\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>",
	)
	private val HTML_NESTED_IMG_REGEX = Regex("(?is)<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']")
	private val PARAGRAPH_SPLIT_REGEX = Regex("\\n{2,}")
	private val HTML_TRAILING_SPACES_REGEX = Regex("[ \t]+\\n")
	private val HTML_MULTI_NEWLINE_REGEX = Regex("\\n{3,}")

	fun parseHtmlToBlocks(rawHtml: String, chapterUrl: String): List<NovelBlock> {
		if (rawHtml.isBlank()) {
			return listOf(NovelBlock.Paragraph("empty", "Chapter content is empty."))
		}
		val cleaned = rawHtml
			.replace(HTML_COMMENT_REGEX, "")
			.replace(HTML_STRIP_HEAD_REGEX, "")

		val body = HTML_BODY_REGEX.find(cleaned)?.groupValues?.get(1) ?: cleaned

		val baseZipUrl = chapterUrl.toUri().takeIf {
			it.isZipUri() || chapterUrl.substringBefore('#').endsWith(".epub", ignoreCase = true)
		}
		val zipPath = baseZipUrl?.let {
			it.path?.takeIf { p -> p.isNotBlank() } ?: it.schemeSpecificPart.substringBefore('#').removePrefix("//")
		}
		val entryDir = baseZipUrl?.fragment?.removePrefix("/")?.substringBeforeLast('/', "")

		val result = ArrayList<NovelBlock>()
		var lastIndex = 0
		var seq = 0
		for (match in HTML_BLOCK_PATTERN.findAll(body)) {
			val prefixRaw = body.substring(lastIndex, match.range.first)
			val prefixText = htmlToPlain(prefixRaw)
			if (prefixText.isNotBlank()) {
				prefixText.split(PARAGRAPH_SPLIT_REGEX).forEach { part ->
					val trimmed = part.trim()
					if (trimmed.isNotEmpty()) {
						result.add(NovelBlock.Paragraph("p_${seq++}", trimmed))
					}
				}
			}
			lastIndex = match.range.last + 1

			val whole = match.value.lowercase()
			when {
				whole.startsWith("<hr") -> result.add(NovelBlock.Divider("hr_${seq++}"))
				whole.startsWith("<img") || whole.startsWith("<image") -> {
					val src = (match.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }
						?: match.groupValues.getOrNull(4)?.takeIf { it.isNotBlank() })
					if (!src.isNullOrBlank()) {
						val resolvedSrc = resolveAssetUrl(src, zipPath, entryDir)
						if (resolvedSrc != null) {
							result.add(NovelBlock.Image("img_${seq++}", resolvedSrc))
						}
					}
				}
				else -> {
					val tag = match.groupValues[1].lowercase()
					val inner = match.groupValues[2]
					val nestedImg = HTML_NESTED_IMG_REGEX.find(inner)
					if (nestedImg != null) {
						val resolved = resolveAssetUrl(nestedImg.groupValues[1], zipPath, entryDir)
						if (resolved != null) {
							result.add(NovelBlock.Image("img_${seq++}", resolved))
						}
					}
					val text = htmlToPlain(inner)
					if (text.isNotBlank()) {
						if (tag.startsWith("h")) {
							val level = tag.drop(1).toIntOrNull()?.coerceIn(1, 6) ?: 2
							result.add(NovelBlock.Heading("h_${seq++}", text, level))
						} else {
							result.add(NovelBlock.Paragraph("p_${seq++}", text))
						}
					}
				}
			}
		}

		if (lastIndex < body.length) {
			val tailText = htmlToPlain(body.substring(lastIndex))
			if (tailText.isNotBlank()) {
				tailText.split(PARAGRAPH_SPLIT_REGEX).forEach { part ->
					val trimmed = part.trim()
					if (trimmed.isNotEmpty()) {
						result.add(NovelBlock.Paragraph("p_${seq++}", trimmed))
					}
				}
			}
		}

		return if (result.isEmpty()) {
			val plain = htmlToPlain(body)
			if (plain.isBlank()) {
				listOf(NovelBlock.Paragraph("empty", "Chapter has no readable text."))
			} else {
				plain.split(PARAGRAPH_SPLIT_REGEX).mapIndexed { i, p -> NovelBlock.Paragraph("p_$i", p.trim()) }
			}
		} else {
			result
		}
	}

	fun htmlToPlain(fragment: String): String {
		if (fragment.isBlank()) return ""
		return HtmlCompat.fromHtml(fragment, HtmlCompat.FROM_HTML_MODE_COMPACT)
			.toString()
			.replace('\u00A0', ' ')
			.replace(HTML_TRAILING_SPACES_REGEX, "\n")
			.replace(HTML_MULTI_NEWLINE_REGEX, "\n\n")
			.trim()
	}

	fun resolveAssetUrl(src: String, zipPath: String?, entryDir: String?): String? {
		if (src.startsWith("http://", ignoreCase = true) || src.startsWith("https://", ignoreCase = true)) {
			return src
		}
		if (zipPath == null) return null
		val segments = ArrayList<String>()
		if (!entryDir.isNullOrEmpty() && !src.startsWith('/')) {
			segments.addAll(entryDir.split('/'))
		}
		src.substringBefore('#').trimStart('/').split('/').forEach { part ->
			when (part) {
				"", "." -> Unit
				".." -> segments.removeLastOrNull()
				else -> segments.add(part)
			}
		}
		val resolvedPath = segments.joinToString("/")
		return if (resolvedPath.isNotEmpty()) "file+zip://$zipPath#$resolvedPath" else null
	}
}
