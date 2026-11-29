package org.koitharu.kotatsu.ai.domain

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.nemuri.app.core.ai.AiPromptVault
import java.io.ByteArrayOutputStream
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

	private val pageOverlayCache = object : LinkedHashMap<String, FullPageOcrResult>(32, 0.75f, true) {
		override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FullPageOcrResult>?): Boolean =
			size > MAX_CACHED_PAGES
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
			val mlKitBlocks = tryReflectiveMlKitOcr(crop, sourceScript)
			val rawText = mlKitBlocks.joinToString(" ") { it.first }.trim()
			if (rawText.isNotBlank()) {
				if (aiRouter.isAiEnabled()) {
					val (sys, usr) = AiPromptVault.buildOcrTranslationPrompt(
						rawExtractedText = rawText,
						isSpotSfx = true,
						targetLanguage = targetLanguage,
					)
					val aiRes = withTimeoutOrNull(24_000L) {
						runCatchingCancellable { aiRouter.generate(sys, usr, maxTokens = 96).getOrNull() }.getOrNull()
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

			// Vision LLM direct fallback (handles stylized SFX brushes and works on F-Droid when remote/Gemini key set)
			val jpegBase64 = encodeJpegBase64(crop, maxDim = 960)
			val (visSys, visUsr) = AiPromptVault.buildVisionOcrPrompt(
				isSpotSfx = true,
				targetLanguage = targetLanguage,
			)
			val visionRes = withTimeoutOrNull(22_000L) {
				runCatchingCancellable { aiRouter.generateWithImage(visSys, visUsr, jpegBase64, maxTokens = 120).getOrNull() }.getOrNull()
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
							originalText = "(Recognized)",
							pronunciation = reading,
							translatedText = meaning,
							engineUsed = visionRes.engineUsed,
						)
					}
				}
			}

			SpotOcrTranslation(
				originalText = "(No text recognized)",
				pronunciation = "",
				translatedText = "Configure Gemini/Vision AI in Enhance Hub -> Text & Vision AI for stylized SFX & handwriting.",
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
	): FullPageOcrResult = withContext(Dispatchers.Default) {
		if (!forceRefresh) {
			getCachedFullPage(chapterId, pageIndex)?.let { return@withContext it }
		}

		val sourceScript = settings.aiOcrSourceScript
		val targetLanguage = settings.aiOcrTargetLanguage
		val ocrBlocks = tryReflectiveMlKitOcr(pageBitmap, sourceScript)
		val outBlocks = ArrayList<PageTextOverlayBlock>()
		var usedEngine = "OCR Lens"

		if (ocrBlocks.isNotEmpty()) {
			usedEngine = "On-Device ML Kit OCR"
			if (aiRouter.isAiEnabled()) {
				val joined = ocrBlocks.mapIndexed { i, (txt, _) -> "[${i + 1}] $txt" }.joinToString("\n")
				val (sys, usr) = AiPromptVault.buildOcrTranslationPrompt(
					rawExtractedText = joined,
					isSpotSfx = false,
					targetLanguage = targetLanguage,
				)
				val aiRes = withTimeoutOrNull(28_000L) {
					runCatchingCancellable { aiRouter.generate(sys, usr, maxTokens = 450).getOrNull() }.getOrNull()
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
			// Vision LLM full-page detection fallback
			val jpegBase64 = encodeJpegBase64(pageBitmap, maxDim = 1280)
			val (visSys, visUsr) = AiPromptVault.buildVisionOcrPrompt(
				isSpotSfx = false,
				targetLanguage = targetLanguage,
			)
			val visionRes = withTimeoutOrNull(24_000L) {
				runCatchingCancellable { aiRouter.generateWithImage(visSys, visUsr, jpegBase64, maxTokens = 650).getOrNull() }.getOrNull()
			}
			if (visionRes != null) {
				usedEngine = visionRes.engineUsed
				outBlocks.addAll(parseVisionJsonBlocks(visionRes.text))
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
	): List<Pair<String, NormalizedRectF>> {
		val scriptsToTry = when (sourceScript.uppercase()) {
			"JAPANESE", "JA" -> listOf("JAPANESE", "LATIN")
			"KOREAN", "KO" -> listOf("KOREAN", "LATIN")
			"CHINESE", "ZH" -> listOf("CHINESE", "LATIN")
			"LATIN", "EN" -> listOf("LATIN")
			else -> listOf("JAPANESE", "KOREAN", "CHINESE", "LATIN")
		}
		var best: List<Pair<String, NormalizedRectF>> = emptyList()
		for (script in scriptsToTry) {
			val found = runSingleScriptMlKitOcr(bitmap, script)
			if (found.isNotEmpty()) {
				val foundChars = found.sumOf { it.first.length }
				val bestChars = best.sumOf { it.first.length }
				if (foundChars > bestChars) {
					best = found
				}
				// Stop immediately if explicit script succeeded or AUTO found substantial text
				if (sourceScript.uppercase() != "AUTO" || foundChars >= 4) {
					return best
				}
			}
		}
		return best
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

	private suspend fun runSingleScriptMlKitOcr(
		bitmap: Bitmap,
		script: String,
	): List<Pair<String, NormalizedRectF>> =
		runCatchingCancellable {
			val textRecClass = Class.forName("com.google.mlkit.vision.text.TextRecognition")
			val optInterface = Class.forName("com.google.mlkit.vision.text.TextRecognizerOptionsInterface")
			val options = createMlKitOptionsReflective(script) ?: return@runCatchingCancellable emptyList()
			val client = textRecClass.getMethod("getClient", optInterface).invoke(null, options)
			try {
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
			} finally {
				runCatching { client.javaClass.getMethod("close").invoke(client) }
			}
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
		val clean = raw.trim().lineSequence().firstOrNull().orEmpty()
		val sep = clean.indexOf('—').takeIf { it > 0 } ?: clean.indexOf('-').takeIf { it > 0 } ?: -1
		return if (sep > 0) {
			clean.substring(0, sep).trim() to clean.substring(sep + 1).trim()
		} else {
			"" to clean
		}
	}

	private fun parseNumberedLines(raw: String): Map<Int, String> {
		val map = HashMap<Int, String>()
		val regex = Regex("""^\[?(\d+)\]?[:.\s-]+(.+)$""")
		raw.lineSequence().forEach { line ->
			val m = regex.find(line.trim()) ?: return@forEach
			val idx = m.groupValues[1].toIntOrNull() ?: return@forEach
			map[idx] = m.groupValues[2].trim()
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
	}
}
