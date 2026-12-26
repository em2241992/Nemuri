package org.koitharu.kotatsu.ai.domain

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.util.Base64
import org.koitharu.kotatsu.core.cache.MemoryTrimmableRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.core.ai.AiPromptVault
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class NormalizedRectF(
	val left: Float,
	val top: Float,
	val right: Float,
	val bottom: Float,
)

data class SpotOcrTranslation(
	val originalText: String,
	val pronunciation: String,
	val translatedText: String,
	val engineUsed: String,
)

data class PageTextOverlayBlock(
	val box: NormalizedRectF,
	val originalText: String,
	val translatedText: String,
)

data class FullPageOcrResult(
	val chapterId: Long,
	val pageIndex: Int,
	val blocks: List<PageTextOverlayBlock>,
	val engineUsed: String,
)

/**
 * Dual-flavor (`github` & `fdroid`) Touch-First OCR Translation & SFX Lens Engine.
 * - Uses reflective ML Kit Text Recognition when bundled on-device (`Class.forName` with zero
 *   proprietary Gradle compile dependencies so F-Droid builds remain 100% reproducible), then
 *   routes OCR text through [NemuriAiRouter] for SFX pronunciation & natural translation.
 * - Seamlessly falls back to multimodal Vision LLM (`generateWithImage`) when configured,
 *   caching full-page overlays in an in-memory LRU keyed by `(chapterId, pageIndex)`.
 */
@Singleton
class PageOcrTranslationEngine @Inject constructor(
	private val aiRouter: NemuriAiRouter,
	private val settings: AppSettings,
) {

	private val recognizerClients = ConcurrentHashMap<String, Any>()

	init {
		MemoryTrimmableRegistry.register(
			object : MemoryTrimmableRegistry.Listener {
				override fun onTrimMemory(level: Int) = this@PageOcrTranslationEngine.onTrimMemory(level)
				override fun onLowMemory() = release()
			},
		)
	}

	private val pageOverlayCache = object : LinkedHashMap<String, FullPageOcrResult>(32, 0.75f, true) {
		override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FullPageOcrResult>?): Boolean =
			size > MAX_CACHED_PAGES
	}

	fun release() {
		recognizerClients.values.forEach { client ->
			runCatching { client.javaClass.getMethod("close").invoke(client) }
		}
		recognizerClients.clear()
	}

	@Suppress("DEPRECATION")
	fun onTrimMemory(level: Int) {
		if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
			release()
			clearOverlayCache()
		}
	}

	@Synchronized
	private fun clearOverlayCache() {
		pageOverlayCache.clear()
	}

	@Synchronized
	fun getCachedFullPage(chapterId: Long, pageIndex: Int): FullPageOcrResult? =
		pageOverlayCache[cacheKey(chapterId, pageIndex)]

	@Synchronized
	private fun putCachedFullPage(result: FullPageOcrResult) {
		pageOverlayCache[cacheKey(result.chapterId, result.pageIndex)] = result
	}

	suspend fun translateRegion(
		pageBitmap: Bitmap,
		normalizedCropRect: NormalizedRectF,
		sourceLocale: String? = null,
	): SpotOcrTranslation = withContext(Dispatchers.Default) {
		val crop = cropNormalizedBitmap(pageBitmap, normalizedCropRect)
			?: return@withContext SpotOcrTranslation(
				originalText = "",
				pronunciation = "",
				translatedText = "Select a larger region on the page.",
				engineUsed = "OCR Lens",
			)
		try {
			val sourceScript = settings.aiOcrSourceScript
			val targetLanguage = settings.aiOcrTargetLanguage
			val mlKitBlocks = tryReflectiveMlKitOcr(crop, sourceScript, sourceLocale)
			val rawText = mlKitBlocks.joinToString(" ") { it.first }.trim()
			val preferVision = aiRouter.hasVisionBackendAvailable() &&
				(rawText.isBlank() || shouldPreferVisionFallback(mlKitBlocks.map { it.first to it.second }))
			if (rawText.isNotBlank() && !preferVision) {
				if (aiRouter.isAiEnabled()) {
					val (sys, usr) = AiPromptVault.buildOcrTranslationPrompt(
						rawExtractedText = rawText,
						isSpotSfx = true,
						targetLanguage = targetLanguage,
					)
					val aiRes = withTimeoutOrNull(24_000L) {
						runCatchingCancellable { aiRouter.generate(sys, usr, maxTokens = 140).getOrNull() }.getOrNull()
					}
					if (aiRes != null) {
						val (reading, translation) = parseSpotLine(aiRes.text)
						return@withContext SpotOcrTranslation(
							originalText = rawText,
							pronunciation = reading,
							translatedText = translation,
							engineUsed = "ML Kit OCR + ${aiRes.engineUsed}",
						)
					}
				}
				return@withContext SpotOcrTranslation(
					originalText = rawText,
					pronunciation = "",
					translatedText = rawText,
					engineUsed = "On-Device ML Kit OCR",
				)
			}

			// Vision LLM direct fallback (handles stylized SFX brushes, garbled OCR, and F-Droid remote/Gemini)
			val jpegBase64 = encodeJpegBase64(crop, maxDim = 960)
			val (visSys, visUsr) = AiPromptVault.buildVisionOcrPrompt(
				isSpotSfx = true,
				targetLanguage = targetLanguage,
			)
			val visionRes = withTimeoutOrNull(28_000L) {
				runCatchingCancellable { aiRouter.generateWithImage(visSys, visUsr, jpegBase64, maxTokens = 160).getOrNull() }.getOrNull()
			}
			if (visionRes != null) {
				val parts = visionRes.text.split('|').map { it.trim() }
				return@withContext when {
					parts.size >= 3 -> SpotOcrTranslation(
						originalText = parts[0],
						pronunciation = parts[1],
						translatedText = parts[2],
						engineUsed = visionRes.engineUsed,
					)
					parts.size == 2 -> SpotOcrTranslation(
						originalText = parts[0],
						pronunciation = "",
						translatedText = parts[1],
						engineUsed = visionRes.engineUsed,
					)
					else -> {
						val (reading, meaning) = parseSpotLine(visionRes.text)
						SpotOcrTranslation(
							originalText = rawText.ifBlank { "(Recognized)" },
							pronunciation = reading,
							translatedText = meaning,
							engineUsed = visionRes.engineUsed,
						)
					}
				}
			}

			if (rawText.isNotBlank()) {
				return@withContext SpotOcrTranslation(
					originalText = rawText,
					pronunciation = "",
					translatedText = rawText,
					engineUsed = "On-Device ML Kit OCR",
				)
			}

			SpotOcrTranslation(
				originalText = "(No text recognized)",
				pronunciation = "",
				translatedText = "Download Gemma 4 E2B or configure Gemini/Vision AI in Enhance Hub -> Text & Vision AI for stylized SFX & handwriting.",
				engineUsed = "OCR Lens",
			)
		} finally {
			if (crop !== pageBitmap && !crop.isRecycled) {
				crop.recycle()
			}
		}
	}

	suspend fun translateFullPage(
		chapterId: Long,
		pageIndex: Int,
		pageBitmap: Bitmap,
		forceRefresh: Boolean = false,
		sourceLocale: String? = null,
	): FullPageOcrResult = withContext(Dispatchers.Default) {
		if (!forceRefresh) {
			getCachedFullPage(chapterId, pageIndex)?.let { return@withContext it }
		}

		val sourceScript = settings.aiOcrSourceScript
		val targetLanguage = settings.aiOcrTargetLanguage
		val ocrBlocks = tryReflectiveMlKitOcr(pageBitmap, sourceScript, sourceLocale)
		val outBlocks = ArrayList<PageTextOverlayBlock>()
		var usedEngine = "OCR Lens"
		val preferVision = aiRouter.hasVisionBackendAvailable() &&
			(ocrBlocks.isEmpty() || shouldPreferVisionFallback(ocrBlocks))

		if (!preferVision && ocrBlocks.isNotEmpty()) {
			usedEngine = "On-Device ML Kit OCR"
			if (aiRouter.isAiEnabled()) {
				val joined = ocrBlocks.mapIndexed { i, (txt, _) -> "[${i + 1}] $txt" }.joinToString("\n")
				val (sys, usr) = AiPromptVault.buildOcrTranslationPrompt(
					rawExtractedText = joined,
					isSpotSfx = false,
					targetLanguage = targetLanguage,
				)
				val aiRes = withTimeoutOrNull(35_000L) {
					runCatchingCancellable { aiRouter.generate(sys, usr, maxTokens = 1024).getOrNull() }.getOrNull()
				}
				val translatedMap = if (aiRes != null) {
					usedEngine = "ML Kit OCR + ${aiRes.engineUsed}"
					parseNumberedLines(aiRes.text)
				} else {
					emptyMap()
				}
				ocrBlocks.forEachIndexed { idx, (rawTxt, box) ->
					outBlocks += PageTextOverlayBlock(
						box = box,
						originalText = rawTxt,
						translatedText = translatedMap[idx + 1] ?: rawTxt,
					)
				}
			} else {
				ocrBlocks.forEach { (rawTxt, box) ->
					outBlocks += PageTextOverlayBlock(box = box, originalText = rawTxt, translatedText = rawTxt)
				}
			}
		} else {
			// Vision LLM full-page detection fallback (or garbled OCR recovery)
			val jpegBase64 = encodeJpegBase64(pageBitmap, maxDim = 1280)
			val (visSys, visUsr) = AiPromptVault.buildVisionOcrPrompt(
				isSpotSfx = false,
				targetLanguage = targetLanguage,
			)
			val visionRes = withTimeoutOrNull(35_000L) {
				runCatchingCancellable { aiRouter.generateWithImage(visSys, visUsr, jpegBase64, maxTokens = 1200).getOrNull() }.getOrNull()
			}
			if (visionRes != null) {
				usedEngine = visionRes.engineUsed
				outBlocks.addAll(parseVisionJsonBlocks(visionRes.text))
			}
			if (outBlocks.isEmpty() && ocrBlocks.isNotEmpty()) {
				usedEngine = "On-Device ML Kit OCR"
				ocrBlocks.forEach { (rawTxt, box) ->
					outBlocks += PageTextOverlayBlock(box = box, originalText = rawTxt, translatedText = rawTxt)
				}
			}
		}

		val result = FullPageOcrResult(
			chapterId = chapterId,
			pageIndex = pageIndex,
			blocks = outBlocks,
			engineUsed = usedEngine,
		)
		if (outBlocks.isNotEmpty()) {
			putCachedFullPage(result)
		}
		result
	}

	/**
	 * Attempts reflective invocation of Google ML Kit Text Recognition (`TextRecognition.getClient`)
	 * so `github` builds with bundled recognizer classes run offline 0-network OCR while `fdroid` builds
	 * stay 100% FOSS without missing-symbol failures.
	 */
	private suspend fun tryReflectiveMlKitOcr(
		bitmap: Bitmap,
		sourceScript: String = "AUTO",
		sourceLocale: String? = null,
	): List<Pair<String, NormalizedRectF>> {
		val normalizedExplicit = sourceScript.uppercase()
		val localeMappedScript = mapLocaleToScript(sourceLocale)
		val scriptsToTry = when (normalizedExplicit) {
			"JAPANESE", "JA" -> listOf("JAPANESE", "LATIN")
			"KOREAN", "KO" -> listOf("KOREAN", "LATIN")
			"CHINESE", "ZH" -> listOf("CHINESE", "LATIN")
			"LATIN", "EN" -> listOf("LATIN")
			else -> buildList {
				localeMappedScript?.let(::add)
				for (candidate in listOf("JAPANESE", "KOREAN", "CHINESE", "LATIN")) {
					if (candidate !in this) add(candidate)
				}
			}
		}
		var best: List<Pair<String, NormalizedRectF>> = emptyList()
		var bestScore = Int.MIN_VALUE
		for (script in scriptsToTry) {
			val found = runSingleScriptMlKitOcr(bitmap, script)
			if (found.isNotEmpty()) {
				val score = scoreScriptBlocks(found, script)
				if (score > bestScore) {
					bestScore = score
					best = found
				}
				val nativeHits = countNativeScriptChars(found, script)
				if (normalizedExplicit != "AUTO" || (script == localeMappedScript && nativeHits >= 4)) {
					return best
				}
			}
		}
		return best
	}

	private fun mapLocaleToScript(locale: String?): String? {
		val code = locale?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_') ?: return null
		return when (code) {
			"ja", "jp" -> "JAPANESE"
			"ko", "kr" -> "KOREAN"
			"zh", "cn", "tw", "hk" -> "CHINESE"
			"en", "es", "fr", "de", "it", "pt", "id", "vi", "pl", "tr", "tl" -> "LATIN"
			else -> null
		}
	}

	private fun countNativeScriptChars(blocks: List<Pair<String, NormalizedRectF>>, script: String): Int {
		var count = 0
		for ((txt, _) in blocks) {
			for (ch in txt) {
				val code = ch.code
				val match = when (script) {
					"JAPANESE" -> (code in 0x3040..0x30FF) || (code in 0x31F0..0x31FF)
					"KOREAN" -> (code in 0xAC00..0xD7AF) || (code in 0x1100..0x11FF) || (code in 0x3130..0x318F)
					"CHINESE" -> code in 0x4E00..0x9FFF
					else -> ch.isLetter() && code < 0x0250
				}
				if (match) count++
			}
		}
		return count
	}

	private fun scoreScriptBlocks(blocks: List<Pair<String, NormalizedRectF>>, script: String): Int {
		val totalLetters = blocks.sumOf { (txt, _) -> txt.count { it.isLetter() } }
		val nativeChars = countNativeScriptChars(blocks, script)
		val totalPunct = blocks.sumOf { (txt, _) -> txt.count { !it.isLetterOrDigit() && !it.isWhitespace() } }
		// Strongly reward native-script hits (e.g. Kana for JP, Hangul for KR, Hanzi for ZH) and penalize pure punctuation noise
		return nativeChars * 4 + totalLetters - totalPunct
	}

	private fun shouldPreferVisionFallback(blocks: List<Pair<String, NormalizedRectF>>): Boolean {
		if (blocks.isEmpty()) return true
		val joined = blocks.joinToString("") { it.first }
		if (joined.isBlank()) return true
		val avgLen = joined.length.toFloat() / blocks.size.coerceAtLeast(1)
		val symbolCount = joined.count { !it.isLetterOrDigit() && !it.isWhitespace() }
		val nonSpaceCount = joined.count { !it.isWhitespace() }.coerceAtLeast(1)
		return avgLen <= 1.2f || (symbolCount.toFloat() / nonSpaceCount.toFloat()) > 0.60f
	}

	private fun createMlKitOptionsReflective(script: String): Any? = runCatching {
		when (script) {
			"JAPANESE" -> {
				val builderClass = Class.forName("com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions\$Builder")
				val builder = builderClass.getDeclaredConstructor().newInstance()
				builderClass.getMethod("build").invoke(builder)
			}
			"KOREAN" -> {
				val builderClass = Class.forName("com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions\$Builder")
				val builder = builderClass.getDeclaredConstructor().newInstance()
				builderClass.getMethod("build").invoke(builder)
			}
			"CHINESE" -> {
				val builderClass = Class.forName("com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions\$Builder")
				val builder = builderClass.getDeclaredConstructor().newInstance()
				builderClass.getMethod("build").invoke(builder)
			}
			else -> {
				val defaultOptsClass = Class.forName("com.google.mlkit.vision.text.latin.TextRecognizerOptions")
				defaultOptsClass.getField("DEFAULT_OPTIONS").get(null)
			}
		}
	}.getOrNull()

	private fun getOrCreateRecognizerClient(script: String): Any? {
		recognizerClients[script]?.let { return it }
		val options = createMlKitOptionsReflective(script) ?: return null
		val textRecClass = Class.forName("com.google.mlkit.vision.text.TextRecognition")
		val optInterface = Class.forName("com.google.mlkit.vision.text.TextRecognizerOptionsInterface")
		val created = textRecClass.getMethod("getClient", optInterface).invoke(null, options) ?: return null
		return recognizerClients.putIfAbsent(script, created) ?: created
	}

	private suspend fun runSingleScriptMlKitOcr(
		bitmap: Bitmap,
		script: String,
	): List<Pair<String, NormalizedRectF>> =
		runCatchingCancellable {
			val client = getOrCreateRecognizerClient(script) ?: return@runCatchingCancellable emptyList()
			val inputImageClass = Class.forName("com.google.mlkit.vision.common.InputImage")
			val inputImage = inputImageClass
				.getMethod("fromBitmap", Bitmap::class.java, Int::class.javaPrimitiveType)
				.invoke(null, bitmap, 0)
			val processMethod = client.javaClass.getMethod("process", inputImageClass)
			val task = processMethod.invoke(client, inputImage) ?: return@runCatchingCancellable emptyList()

			val textObj = awaitGmsTaskReflective(task) ?: return@runCatchingCancellable emptyList()
			val blocksList = textObj.javaClass.getMethod("getTextBlocks").invoke(textObj) as? List<*> ?: return@runCatchingCancellable emptyList()
			val bw = bitmap.width.toFloat().coerceAtLeast(1f)
			val bh = bitmap.height.toFloat().coerceAtLeast(1f)
			val out = ArrayList<Pair<String, NormalizedRectF>>(blocksList.size)
			for (block in blocksList) {
				if (block == null) continue
				val txt = (block.javaClass.getMethod("getText").invoke(block) as? String)?.trim().orEmpty()
				val rect = block.javaClass.getMethod("getBoundingBox").invoke(block) as? android.graphics.Rect ?: continue
				if (txt.isEmpty()) continue
				val norm = NormalizedRectF(
					left = (rect.left / bw).coerceIn(0f, 1f),
					top = (rect.top / bh).coerceIn(0f, 1f),
					right = (rect.right / bw).coerceIn(0f, 1f),
					bottom = (rect.bottom / bh).coerceIn(0f, 1f),
				)
				out += txt to norm
			}
			out
		}.getOrDefault(emptyList())

	private suspend fun awaitGmsTaskReflective(task: Any): Any? =
		suspendCancellableCoroutine { cont ->
			runCatching {
				val onSuccessListenerClass = Class.forName("com.google.android.gms.tasks.OnSuccessListener")
				val onFailureListenerClass = Class.forName("com.google.android.gms.tasks.OnFailureListener")
				val successProxy = java.lang.reflect.Proxy.newProxyInstance(
					onSuccessListenerClass.classLoader,
					arrayOf(onSuccessListenerClass),
				) { _, _, args ->
					if (cont.isActive) cont.resume(args?.firstOrNull())
					null
				}
				val failureProxy = java.lang.reflect.Proxy.newProxyInstance(
					onFailureListenerClass.classLoader,
					arrayOf(onFailureListenerClass),
				) { _, _, _ ->
					if (cont.isActive) cont.resume(null)
					null
				}
				task.javaClass.getMethod("addOnSuccessListener", onSuccessListenerClass).invoke(task, successProxy)
				task.javaClass.getMethod("addOnFailureListener", onFailureListenerClass).invoke(task, failureProxy)
			}.onFailure {
				if (cont.isActive) cont.resume(null)
			}
		}

	private fun cropNormalizedBitmap(source: Bitmap, norm: NormalizedRectF): Bitmap? {
		if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
		val l = (norm.left.coerceIn(0f, 1f) * source.width).roundToInt().coerceIn(0, source.width - 1)
		val t = (norm.top.coerceIn(0f, 1f) * source.height).roundToInt().coerceIn(0, source.height - 1)
		val r = (norm.right.coerceIn(0f, 1f) * source.width).roundToInt().coerceIn(l + 1, source.width)
		val b = (norm.bottom.coerceIn(0f, 1f) * source.height).roundToInt().coerceIn(t + 1, source.height)
		val w = r - l
		val h = b - t
		if (w < 8 || h < 8) return null
		return Bitmap.createBitmap(source, l, t, w, h)
	}

	private fun encodeJpegBase64(bitmap: Bitmap, maxDim: Int): String {
		val maxSide = maxOf(bitmap.width, bitmap.height)
		val scaled = if (maxSide > maxDim && maxSide > 0) {
			val ratio = maxDim.toFloat() / maxSide.toFloat()
			Bitmap.createScaledBitmap(
				bitmap,
				(bitmap.width * ratio).roundToInt().coerceAtLeast(1),
				(bitmap.height * ratio).roundToInt().coerceAtLeast(1),
				true,
			)
		} else {
			bitmap
		}
		return try {
			val baos = ByteArrayOutputStream()
			scaled.compress(Bitmap.CompressFormat.JPEG, 86, baos)
			Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
		} finally {
			if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
		}
	}

	private fun parseSpotLine(raw: String): Pair<String, String> {
		val clean = AiTextSanitizer.stripThinkingBlocks(raw)
			.lineSequence()
			.map { it.trim() }
			.firstOrNull { it.isNotEmpty() && !it.startsWith("```") }
			.orEmpty()
		val emIdx = clean.indexOf('—')
		if (emIdx > 0) {
			return clean.substring(0, emIdx).trim() to clean.substring(emIdx + 1).trim()
		}
		val enIdx = clean.indexOf(" – ")
		if (enIdx > 0) {
			return clean.substring(0, enIdx).trim() to clean.substring(enIdx + 3).trim()
		}
		val hyphenIdx = clean.indexOf(" - ")
		if (hyphenIdx > 0) {
			return clean.substring(0, hyphenIdx).trim() to clean.substring(hyphenIdx + 3).trim()
		}
		return "" to clean
	}

	private fun parseNumberedLines(raw: String): Map<Int, String> {
		val cleaned = AiTextSanitizer.stripThinkingBlocks(raw)
			.replace(CODE_FENCE_REGEX, "")
			.replace("```", "")
		val map = HashMap<Int, String>()
		val regex = NUMBERED_LINE_REGEX
		var currentIdx = -1
		cleaned.lineSequence().forEach { line ->
			val trimmed = line.trim()
			if (trimmed.isEmpty()) return@forEach
			val m = regex.find(trimmed)
			if (m != null) {
				val idx = m.groupValues[1].toIntOrNull()
				if (idx != null) {
					currentIdx = idx
					map[idx] = m.groupValues[2].trim()
				}
			} else if (currentIdx > 0) {
				val prev = map[currentIdx].orEmpty()
				map[currentIdx] = if (prev.isEmpty()) trimmed else "$prev $trimmed"
			}
		}
		return map
	}

	private fun parseVisionJsonBlocks(raw: String): List<PageTextOverlayBlock> {
		val start = raw.indexOf('[')
		val end = raw.lastIndexOf(']')
		if (start < 0 || end <= start) return emptyList()
		return runCatching {
			val arr = JSONArray(raw.substring(start, end + 1))
			buildList(arr.length()) {
				for (i in 0 until arr.length()) {
					val o = arr.optJSONObject(i) ?: continue
					val translation = o.optString("translation").trim()
					if (translation.isEmpty()) continue
					val left = o.optDouble("left", 0.1).toFloat().coerceIn(0f, 0.92f)
					val top = o.optDouble("top", 0.1).toFloat().coerceIn(0f, 0.92f)
					val right = o.optDouble("right", (left + 0.25f).toDouble()).toFloat().coerceIn(left + 0.05f, 1f)
					val bottom = o.optDouble("bottom", (top + 0.10f).toDouble()).toFloat().coerceIn(top + 0.04f, 1f)
					add(
						PageTextOverlayBlock(
							box = NormalizedRectF(left, top, right, bottom),
							originalText = o.optString("original").trim(),
							translatedText = translation,
						),
					)
				}
			}
		}.getOrDefault(emptyList())
	}

	private fun cacheKey(chapterId: Long, pageIndex: Int): String = "$chapterId:$pageIndex"

	private companion object {
		const val MAX_CACHED_PAGES = 24
		val CODE_FENCE_REGEX = Regex("```[a-zA-Z]*\\s*")
		val NUMBERED_LINE_REGEX = Regex("""^\[?(\d+)\]?[:.)\s-]+(.+)$""")
	}
}
