package org.koitharu.kotatsu.reader.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.image.BitmapDecoderCompat
import org.koitharu.kotatsu.core.util.MimeTypes
import org.koitharu.kotatsu.core.util.ext.isPdfUri
import org.koitharu.kotatsu.core.util.ext.isZipUri
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.reader.ui.pager.ReaderPage
import org.nemuri.app.core.config.NemuriTuningDefaults
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Reassembles unevenly chopped or orphan-sliver manga/webtoon slices into seamless single
 * logical pages before rendering and upscaling, preserving exact chapter progress and bookmarks.
 */
@Singleton
class PageStitcher @Inject constructor(
	@ApplicationContext private val context: Context,
) {

	private val cacheDir: File
		get() = File(context.cacheDir, "stitched_pages").apply { mkdirs() }

	private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Pair<Uri, Size>?>>()

	/**
	 * Groups adjacent same-chapter slices cleanly:
	 * - Webtoon mode NEVER collapses or removes pages (`1:1` slots preserved).
	 * - Paged mode ONLY absorbs `N+1` as a trailing bottom sliver onto `N` when BOTH have valid
	 *   positive dimensions, `N+1` is a short horizontal strip (`h / w <= 0.65f`), and scaled
	 *   `h2 <= 0.45f * h1` within the `4096px` GPU texture cap.
	 */
	suspend fun groupChapterSlices(
		chapterId: Long,
		rawPages: List<MangaPage>,
		isWebtoon: Boolean,
		boundsProvider: suspend (MangaPage) -> Size?,
	): List<ReaderPage> {
		if (isWebtoon || rawPages.size <= 1) {
			return rawPages.mapIndexed { idx, p -> ReaderPage(p, idx, chapterId) }
		}

		// Inspect header dimensions with bounded parallelism to keep chapter load snappy.
		val semaphore = Semaphore(BOUNDS_CONCURRENCY)
		val boundsList: List<Pair<Int, Int>?> = coroutineScope {
			rawPages.map { page ->
				async(Dispatchers.IO) {
					semaphore.withPermit {
						runCatching { boundsProvider(page) }.getOrNull()
							?.let { sz -> sz.width to sz.height }
					}
				}
			}.awaitAll()
		}
		return groupChapterSlicesPure(
			chapterId = chapterId,
			rawPages = rawPages,
			boundsList = boundsList,
			isWebtoon = false,
		)
	}

	/**
	 * Composites adjacent [sliceUris] vertically in full (expanding canvas height to `H_1 + H_2_scaled`
	 * with zero bottom-edge cropping) into a single lossless WebP file in `cacheDir/stitched_pages/`.
	 */
	suspend fun compositeSlices(
		sliceUris: List<Uri>,
		cacheKeySeed: String,
		knownSizes: List<Size?> = emptyList(),
	): Pair<Uri, Size>? = withContext(Dispatchers.IO) {
		if (sliceUris.size < 2 || sliceUris.any { it.isPdfUri() }) {
			return@withContext null
		}
		val rawKey = buildString {
			append(cacheKeySeed)
			sliceUris.forEach {
				append('|')
				append(it.toString())
			}
		}
		val key = sha256(rawKey)
		val cachedFile = File(cacheDir, "$key.webp")
		if (cachedFile.isFile && cachedFile.length() > MIN_VALID_CACHE_BYTES) {
			cachedFile.setLastModified(System.currentTimeMillis())
			readBoundsOnly(cachedFile.toUri())?.let { size ->
				return@withContext cachedFile.toUri() to size
			}
		}

		inFlight[key]?.let { existing ->
			return@withContext runCatching { existing.await() }.getOrNull()
		}
		val ownDeferred = CompletableDeferred<Pair<Uri, Size>?>()
		val winner = inFlight.putIfAbsent(key, ownDeferred)
		if (winner != null) {
			return@withContext runCatching { winner.await() }.getOrNull()
		}

		val tmpFile = File(cacheDir, "$key.tmp")
		var composite: Bitmap? = null
		val decodedBitmaps = ArrayList<Bitmap>(sliceUris.size)
		try {
			for (uri in sliceUris) {
				val bmp = decodeSliceBitmap(uri)
				if (bmp == null || bmp.width <= 0 || bmp.height <= 0) {
					bmp?.recycle()
					ownDeferred.complete(null)
					return@withContext null
				}
				decodedBitmaps += bmp
			}
			val layout = computeStitchedLayout(decodedBitmaps.map { it.width to it.height })
			if (layout == null) {
				ownDeferred.complete(null)
				return@withContext null
			}

			composite = Bitmap.createBitmap(layout.width, layout.height, Bitmap.Config.ARGB_8888)
			val canvas = Canvas(composite)
			val paint = Paint(Paint.FILTER_BITMAP_FLAG)
			for (idx in decodedBitmaps.indices) {
				val sliceBmp = decodedBitmaps[idx]
				val (topY, sliceH) = layout.sliceRects[idx]
				val srcRect = Rect(0, 0, sliceBmp.width, sliceBmp.height)
				val dstRect = Rect(0, topY, layout.width, topY + sliceH)
				canvas.drawBitmap(sliceBmp, srcRect, dstRect, paint)
			}
			decodedBitmaps.forEach { it.recycle() }
			decodedBitmaps.clear()

			val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
				Bitmap.CompressFormat.WEBP_LOSSLESS
			} else {
				@Suppress("DEPRECATION")
				Bitmap.CompressFormat.WEBP
			}
			tmpFile.delete()
			FileOutputStream(tmpFile).use { out ->
				composite.compress(format, 95, out)
				out.flush()
			}
			composite.recycle()
			composite = null

			if (cachedFile.exists()) cachedFile.delete()
			if (!tmpFile.renameTo(cachedFile)) {
				tmpFile.copyTo(cachedFile, overwrite = true)
				tmpFile.delete()
			}
			trimCacheIfNeeded()
			val outPair = cachedFile.toUri() to Size(layout.width, layout.height)
			ownDeferred.complete(outPair)
			outPair
		} catch (_: Throwable) {
			tmpFile.delete()
			ownDeferred.complete(null)
			null
		} finally {
			decodedBitmaps.forEach { if (!it.isRecycled) it.recycle() }
			composite?.recycle()
			inFlight.remove(key, ownDeferred)
		}
	}

	/**
	 * Safely trims strictly uniform solid white/black padding margin rows (`maxChannelDelta <= 4` across 99%
	 * of row width, capped at 16px) for Webtoon seamless strips without touching artwork.
	 */
	suspend fun computeSafeWebtoonTrimBounds(uri: Uri, rawBounds: Rect?): Rect? = withContext(Dispatchers.IO) {
		if (uri.isPdfUri()) return@withContext rawBounds
		val bmp = decodeSliceBitmap(uri) ?: return@withContext rawBounds
		try {
			val w = bmp.width
			val h = bmp.height
			if (w <= 0 || h <= MAX_SOLID_SEAM_TRIM_PX * 2) return@withContext rawBounds
			val inspectRows = minOf(MAX_SOLID_SEAM_TRIM_PX, h / 4)
			if (inspectRows <= 0) return@withContext rawBounds
			val topBuf = IntArray(w * inspectRows)
			bmp.getPixels(topBuf, 0, w, 0, 0, w, inspectRows)
			val topTrim = countSafeSolidSeamTrimRows(topBuf, w, inspectRows, fromBottom = false, maxTrimPx = inspectRows)
			val botStart = (h - inspectRows).coerceAtLeast(0)
			val botBuf = IntArray(w * inspectRows)
			bmp.getPixels(botBuf, 0, w, 0, botStart, w, inspectRows)
			val bottomTrim = countSafeSolidSeamTrimRows(botBuf, w, inspectRows, fromBottom = true, maxTrimPx = inspectRows)
			if (topTrim == 0 && bottomTrim == 0) {
				rawBounds
			} else {
				val trimmedTop = topTrim.coerceIn(0, h - 1)
				val trimmedBottom = (h - bottomTrim).coerceIn(trimmedTop + 1, h)
				Rect(0, trimmedTop, w, trimmedBottom)
			}
		} finally {
			if (!bmp.isRecycled) bmp.recycle()
		}
	}

	private fun readBoundsOnly(uri: Uri): Size? = runCatching {
		val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		if (uri.isZipUri()) {
			val zipPath = uri.schemeSpecificPart ?: return@runCatching null
			val entryName = uri.fragment ?: return@runCatching null
			ZipFile(zipPath).use { zip ->
				val entry = zip.getEntry(entryName) ?: return@runCatching null
				zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, opts) }
			}
		} else {
			context.contentResolver.openInputStream(uri)?.use {
				BitmapFactory.decodeStream(it, null, opts)
			}
		}
		if (opts.outWidth > 0 && opts.outHeight > 0) {
			Size(opts.outWidth, opts.outHeight)
		} else {
			// Fallback for AVIF/JXL/non-BitmapFactory formats supported by BitmapDecoderCompat.
			decodeSliceBitmap(uri)?.let { bmp ->
				try {
					if (bmp.width > 0 && bmp.height > 0) Size(bmp.width, bmp.height) else null
				} finally {
					bmp.recycle()
				}
			}
		}
	}.getOrNull()

	private fun decodeSliceBitmap(uri: Uri): Bitmap? = runCatching {
		if (uri.isZipUri()) {
			val zipPath = uri.schemeSpecificPart ?: return@runCatching null
			val entryName = uri.fragment ?: return@runCatching null
			ZipFile(zipPath).use { zip ->
				val entry = zip.getEntry(entryName) ?: return@runCatching null
				zip.getInputStream(entry).use { stream ->
					BitmapDecoderCompat.decode(stream, MimeTypes.getMimeTypeFromExtension(entry.name))
				}
			}
		} else {
			context.contentResolver.openInputStream(uri)?.use { stream ->
				BitmapDecoderCompat.decode(stream, null)
			}
		}
	}.getOrNull()

	private fun trimCacheIfNeeded() {
		val files = cacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".webp") } ?: return
		var total = files.sumOf { it.length() }
		if (total <= MAX_DISK_CACHE_BYTES) return
		val sorted = files.sortedBy { it.lastModified() }
		for (f in sorted) {
			if (total <= TARGET_AFTER_TRIM_BYTES) break
			val len = f.length()
			if (f.delete()) {
				total -= len
			}
		}
	}

	private fun sha256(raw: String): String {
		val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
		return buildString(digest.size * 2) {
			for (b in digest) {
				append(((b.toInt() ushr 4) and 0xF).toString(16))
				append((b.toInt() and 0xF).toString(16))
			}
		}
	}

	data class StitchedCanvasLayout(
		val width: Int,
		val height: Int,
		val sliceRects: List<Pair<Int, Int>>,
	)

	companion object {
		private const val BOUNDS_CONCURRENCY = 6
		private const val MAX_CHAIN_LENGTH = 8
		private const val WIDTH_TOLERANCE_RATIO = 0.02f
		private const val SLIVER_HEIGHT_RATIO = NemuriTuningDefaults.SLIVER_MAX_ASPECT_RATIO
		private const val SLIVER_MAX_RELATIVE_HEIGHT = 0.45f
		private const val MAX_SOLID_SEAM_TRIM_PX = 16
		private const val SOLID_ROW_MIN_COVERAGE = 0.99f
		private const val SOLID_ROW_MAX_CHANNEL_DELTA = 4
		private const val MAX_TARGET_WIDTH = 2200
		const val MAX_GPU_TEXTURE_HEIGHT = 4096
		private const val MIN_VALID_CACHE_BYTES = 1_024L
		private const val MAX_DISK_CACHE_BYTES = 150L * 1024L * 1024L
		private const val TARGET_AFTER_TRIM_BYTES = 110L * 1024L * 1024L

		/**
		 * Pure-Kotlin slice grouping entry point shared with unit tests.
		 */
		fun groupChapterSlicesPure(
			chapterId: Long,
			rawPages: List<MangaPage>,
			boundsList: List<Pair<Int, Int>?>,
			isWebtoon: Boolean,
		): List<ReaderPage> {
			if (isWebtoon || rawPages.size <= 1) {
				return rawPages.mapIndexed { idx, p -> ReaderPage(p, idx, chapterId) }
			}
			val result = ArrayList<ReaderPage>(rawPages.size)
			var i = 0
			while (i < rawPages.size) {
				val basePage = rawPages[i]
				val baseSize = boundsList.getOrNull(i)
				if (baseSize == null ||
					baseSize.first <= 0 ||
					baseSize.second <= 0 ||
					baseSize.second >= MAX_GPU_TEXTURE_HEIGHT ||
					basePage.url.endsWith(".pdf", ignoreCase = true)
				) {
					result += ReaderPage(basePage, i, chapterId)
					i++
					continue
				}

				val chain = ArrayList<MangaPage>(MAX_CHAIN_LENGTH)
				chain += basePage // Primary page N is always index 0 (top)
				val w0 = baseSize.first
				val h0 = baseSize.second
				var accumulatedH = h0
				var j = i + 1

				while (j < rawPages.size && chain.size < MAX_CHAIN_LENGTH) {
					val nextPage = rawPages[j]
					if (nextPage.url.endsWith(".pdf", ignoreCase = true)) break
					val nextSize = boundsList.getOrNull(j) ?: break
					val nw = nextSize.first
					val nh = nextSize.second
					if (!isAbsorbableSliver(w0, h0, nw, nh)) {
						break
					}
					val scaledNextH = ((nh.toLong() * w0) / nw).toInt().coerceAtLeast(1)
					val combinedH = accumulatedH + scaledNextH
					if (combinedH > MAX_GPU_TEXTURE_HEIGHT) break

					chain += nextPage
					accumulatedH = combinedH
					j++
				}

				if (chain.size <= 1) {
					result += ReaderPage(basePage, index = i, chapterId = chapterId)
				} else {
					result += ReaderPage(
						id = basePage.id,
						url = basePage.url,
						preview = basePage.preview,
						chapterId = chapterId,
						index = i,
						source = basePage.source,
						isSecondHalf = false,
						endIndex = j - 1,
						stitchedPages = chain,
					)
				}
				i = j
			}
			return result
		}

		/**
		 * Pure-Kotlin pixel buffer compositor matching [compositeSlices] geometry for deterministic unit tests.
		 */
		fun compositePixelSlices(
			slices: List<Triple<IntArray, Int, Int>>,
			maxTargetWidth: Int = MAX_TARGET_WIDTH,
			maxCanvasHeight: Int = MAX_GPU_TEXTURE_HEIGHT,
		): Pair<IntArray, Pair<Int, Int>>? {
			val layout = computeStitchedLayout(
				sliceDimensions = slices.map { it.second to it.third },
				maxTargetWidth = maxTargetWidth,
				maxCanvasHeight = maxCanvasHeight,
			) ?: return null
			val out = IntArray(layout.width * layout.height)
			for (idx in slices.indices) {
				val (srcPixels, sw, sh) = slices[idx]
				val (topY, dstH) = layout.sliceRects[idx]
				for (dy in 0 until dstH) {
					val sy = ((dy.toLong() * sh) / dstH).toInt().coerceIn(0, sh - 1)
					val srcRow = sy * sw
					val dstRow = (topY + dy) * layout.width
					for (dx in 0 until layout.width) {
						val sx = ((dx.toLong() * sw) / layout.width).toInt().coerceIn(0, sw - 1)
						out[dstRow + dx] = srcPixels[srcRow + sx]
					}
				}
			}
			return out to (layout.width to layout.height)
		}

		/**
		 * Returns true ONLY when both pages have real positive dimensions, matching widths (`<= 2%`),
		 * the trailing page is a short horizontal strip (`h2 / w2 <= 0.65f` and never vertical `h2 >= w2`),
		 * and its width-normalized height is `<= 0.45f * primaryHeight`.
		 */
		fun isAbsorbableSliver(
			primaryWidth: Int,
			primaryHeight: Int,
			nextWidth: Int,
			nextHeight: Int,
		): Boolean {
			if (primaryWidth <= 0 || primaryHeight <= 0 || nextWidth <= 0 || nextHeight <= 0) {
				return false
			}
			if (nextHeight >= nextWidth) {
				return false
			}
			val widthDiffRatio = abs(nextWidth - primaryWidth).toFloat() / maxOf(nextWidth, primaryWidth).toFloat()
			if (widthDiffRatio > WIDTH_TOLERANCE_RATIO) {
				return false
			}
			val aspect = nextHeight.toFloat() / nextWidth.toFloat()
			if (aspect > SLIVER_HEIGHT_RATIO) {
				return false
			}
			val scaledNextHeight = ((nextHeight.toLong() * primaryWidth) / nextWidth).toInt().coerceAtLeast(1)
			return scaledNextHeight.toFloat() <= (primaryHeight.toFloat() * SLIVER_MAX_RELATIVE_HEIGHT)
		}

		/**
		 * Computes the stacked full-canvas geometry (`W_1 x (H_1 + H_2_scaled)`), expanding canvas height so
		 * primary slice 0 sits in full at `(0, 0)` and trailing sliver slices follow below with zero crop.
		 * If combined height ever exceeds [maxCanvasHeight], scales width & heights uniformly to fit safely.
		 */
		fun computeStitchedLayout(
			sliceDimensions: List<Pair<Int, Int>>,
			maxTargetWidth: Int = MAX_TARGET_WIDTH,
			maxCanvasHeight: Int = MAX_GPU_TEXTURE_HEIGHT,
		): StitchedCanvasLayout? {
			if (sliceDimensions.size < 2 || sliceDimensions.any { it.first <= 0 || it.second <= 0 }) {
				return null
			}
			var targetW = sliceDimensions.first().first.coerceIn(1, maxTargetWidth)
			var sliceHeights = sliceDimensions.map { (w, h) ->
				((h.toLong() * targetW) / w).toInt().coerceAtLeast(1)
			}
			var totalH = sliceHeights.sum()
			if (totalH > maxCanvasHeight) {
				val scale = maxCanvasHeight.toDouble() / totalH.toDouble()
				targetW = (targetW * scale).toInt().coerceAtLeast(1)
				sliceHeights = sliceDimensions.map { (w, h) ->
					((h.toLong() * targetW) / w).toInt().coerceAtLeast(1)
				}
				totalH = sliceHeights.sum()
			}
			if (totalH <= 0 || totalH > maxCanvasHeight) {
				return null
			}
			val rects = ArrayList<Pair<Int, Int>>(sliceHeights.size)
			var curY = 0
			for (h in sliceHeights) {
				rects += curY to h
				curY += h
			}
			return StitchedCanvasLayout(
				width = targetW,
				height = totalH,
				sliceRects = rects,
			)
		}

		fun isUniformSolidBorderRow(pixels: IntArray, rowOffset: Int, width: Int): Boolean {
			if (width <= 0 || rowOffset < 0 || rowOffset + width > pixels.size) return false
			val p0 = pixels[rowOffset]
			val r0 = (p0 ushr 16) and 0xFF
			val g0 = (p0 ushr 8) and 0xFF
			val b0 = p0 and 0xFF
			val isNearWhite = r0 >= 244 && g0 >= 244 && b0 >= 244
			val isNearBlack = r0 <= 16 && g0 <= 16 && b0 <= 16
			if (!isNearWhite && !isNearBlack) return false
			var matches = 0
			for (x in 0 until width) {
				val p = pixels[rowOffset + x]
				val r = (p ushr 16) and 0xFF
				val g = (p ushr 8) and 0xFF
				val b = p and 0xFF
				if (abs(r - r0) <= SOLID_ROW_MAX_CHANNEL_DELTA &&
					abs(g - g0) <= SOLID_ROW_MAX_CHANNEL_DELTA &&
					abs(b - b0) <= SOLID_ROW_MAX_CHANNEL_DELTA
				) {
					matches++
				}
			}
			return (matches.toFloat() / width.toFloat()) >= SOLID_ROW_MIN_COVERAGE
		}

		fun countSafeSolidSeamTrimRows(
			pixels: IntArray,
			width: Int,
			height: Int,
			fromBottom: Boolean,
			maxTrimPx: Int = MAX_SOLID_SEAM_TRIM_PX,
		): Int {
			if (width <= 0 || height <= 0 || pixels.size < width * height) return 0
			val limit = minOf(maxTrimPx, height)
			var trimmed = 0
			for (step in 0 until limit) {
				val row = if (fromBottom) (height - 1 - step) else step
				if (!isUniformSolidBorderRow(pixels, row * width, width)) {
					break
				}
				trimmed++
			}
			return trimmed
		}
	}
}
