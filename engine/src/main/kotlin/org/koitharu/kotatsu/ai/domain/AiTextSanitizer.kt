package org.koitharu.kotatsu.ai.domain

/**
 * Strips chain-of-thought wrapper blocks (both complete `<think>...</think>`, `<thought>...</thought>`,
 * `<|thought|>...<|end_thought|>` pairs and unclosed trailing thought prefixes when output hits a
 * tight maxTokens limit) so reasoning traces never leak into summaries, OCR, or codex cards.
 */
object AiTextSanitizer {

	private val CLOSED_THINK_REGEX = Regex(
		"""<(?:think|thought)\b[^>]*>[\s\S]*?</(?:think|thought)>|<\|thought\|>[\s\S]*?<\|end_thought\|>""",
		setOf(RegexOption.IGNORE_CASE),
	)

	private val UNCLOSED_THINK_REGEX = Regex(
		"""<(?:think|thought)\b[^>]*>[\s\S]*$|<\|thought\|>[\s\S]*$""",
		setOf(RegexOption.IGNORE_CASE),
	)

	fun stripThinkingBlocks(raw: String): String {
		if (raw.isBlank()) return ""
		var cleaned = CLOSED_THINK_REGEX.replace(raw, "")
		cleaned = UNCLOSED_THINK_REGEX.replace(cleaned, "")
		return cleaned.trim()
	}
}
