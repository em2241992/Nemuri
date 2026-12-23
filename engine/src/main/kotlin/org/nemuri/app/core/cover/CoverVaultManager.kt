package org.nemuri.app.core.cover

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.allowConversionToBitmap
import coil3.request.allowHardware
import coil3.size.Size
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.toManga
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.ui.model.MangaOverride
import org.koitharu.kotatsu.core.util.ext.mangaExtra
import org.koitharu.kotatsu.core.util.ext.stableMangaCoverKey
import org.koitharu.kotatsu.core.util.ext.toBitmapOrNull
import org.koitharu.kotatsu.favourites.data.toManga
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.reader.domain.NeuralAccelerator
import org.koitharu.kotatsu.reader.domain.NeuralUpscaleModelManager
import org.koitharu.kotatsu.reader.domain.NeuralUpscaleRunner
import org.koitharu.kotatsu.reader.domain.ReaderShaderConfig
import org.koitharu.kotatsu.reader.domain.ReaderShaderPreset
import org.koitharu.kotatsu.reader.domain.UpscaleEffect
import org.nemuri.app.core.config.NemuriTuningDefaults
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class CoverVaultStats(
	val shelfThumbBytes: Long = 0L,
	val shelfThumbCount: Int = 0,
	val heroCacheBytes: Long = 0L,
	val heroCacheCount: Int = 0,
)

data class CoverOptimizeResult(
	val createdCount: Int,
	val dedupedRemovedCount: Int,
	val stats: CoverVaultStats,
)

data class CoverRestoreResult(
	val bitmap: Bitmap,
	val tierLabel: String,
	val backendLabel: String,
)

/**
 * 2-Tier WebP Cover Vault & 4-Tier Hardware-Fallback Cover Restorer:
 * - Tier 1 (Shelf Micro-Thumbs): Sharded into 2-char hex subdirectories inside `filesDir/cover_vault/thumbs`,
 *   encoded as `360 x 520` WebP lossy Q78 (~20 KB) with extracted 2-color vertical gradient placeholders
 *   (`primaryHex`, `secondaryHex`) for 0ms shelf frame rendering.
 * - Tier 2 (Hero LRU Cache): Full-resolution Details / Lightbox covers capped at 100 MB LRU inside
 *   `cacheDir/cover_vault/hero_lru`.
 * - 4-Tier `✨ 2x Restore`: NPU QNN/LiteRT -> GPU Vulkan/OpenCL -> Zero-Download AGSL GPU Shader -> CPU Floor.
 */
@Singleton
class CoverVaultManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val databaseProvider: Provider<MangaDatabase>,
	private val imageLoaderProvider: Provider<ImageLoader>,
	private val mangaDataRepositoryProvider: Provider<MangaDataRepository>,
	private val modelManagerProvider: Provider<NeuralUpscaleModelManager>,
	private val runnerProvider: Provider<NeuralUpscaleRunner>,
) {

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
	private val paletteLock = Mutex()
	private val passiveInFlight = ConcurrentHashMap.newKeySet<String>()
	private val paletteCache = ConcurrentHashMap<String, Pair<Int, Int>>()
	private val thumbIndex = ConcurrentHashMap<String, File>()
	private val sha256Cache = object : LruCache<String, String>(4096) {}
	private val debounceLock = Any()
	@Volatile
	private var passiveFlushJob: Job? = null

	private val vaultRoot: File
		get() = File(context.filesDir, "cover_vault").apply { mkdirs() }

	private val thumbsRoot: File
		get() = File(vaultRoot, "thumbs").apply { mkdirs() }

	private val heroCacheRoot: File
		get() = File(context.cacheDir, "cover_vault/hero_lru").apply { mkdirs() }

	private val paletteFile: File
		get() = File(vaultRoot, "palettes.txt")

	private val _stats = MutableStateFlow(CoverVaultStats())
	val stats: StateFlow<CoverVaultStats> = _stats.asStateFlow()

	init {
		scope.launch {
			loadPalettesIntoMemory()
			refreshStats()
		}
	}

	fun getShelfThumbFile(coverUrl: String?): File? {
		val url = coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
		return thumbIndex[sha256Hex(url)]
	}

	fun getCoverGradient(coverUrl: String?): Pair<Int, Int>? {
		val url = coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
		return paletteCache[sha256Hex(url)]
	}

	fun getShelfThumbAndGradient(coverUrl: String?, useShelfThumb: Boolean): Pair<File?, Pair<Int, Int>?> {
		val url = coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null to null
		val hash = sha256Hex(url)
		val thumb = if (useShelfThumb) thumbIndex[hash] else null
		return thumb to paletteCache[hash]
	}

	fun schedulePassiveThumbTranscode(manga: Manga, coverUrl: String?) {
		val url = coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return
		val hash = sha256Hex(url)
		if (thumbIndex.containsKey(hash) && paletteCache.containsKey(hash)) {
			return
		}
		if (!passiveInFlight.add(hash)) return
		scope.launch {
			try {
				val existing = thumbFileForHash(hash)
				if (existing.isFile && existing.length() > MIN_VALID_BYTES) {
					thumbIndex[hash] = existing
					if (paletteCache.containsKey(hash)) return@launch
				}
				if (transcodeShelfThumbInternal(manga, url, hash, persistNow = false)) {
					schedulePassiveFlush()
				}
			} finally {
				passiveInFlight.remove(hash)
			}
		}
	}

	private fun schedulePassiveFlush() {
		synchronized(debounceLock) {
			passiveFlushJob?.cancel()
			passiveFlushJob = scope.launch {
				delay(2_500L)
				persistPalettesSnapshot()
			}
		}
	}

	suspend fun loadHeroCover(manga: Manga?, coverUrl: String?): File? = withContext(Dispatchers.IO) {
		val url = coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null
		val hash = sha256Hex("hero|$url")
		val cached = File(heroCacheRoot, "$hash.webp")
		if (cached.isFile && cached.length() > MIN_VALID_BYTES) {
			cached.setLastModified(System.currentTimeMillis())
			return@withContext cached
		}

		val request = ImageRequest.Builder(context)
			.data(url)
			.size(Size.ORIGINAL)
			.allowHardware(false)
			.allowConversionToBitmap(true)
			.apply { if (manga != null) mangaExtra(manga) }
			.build()
		val bmp = runCatchingCancellable { imageLoaderProvider.get().execute(request).toBitmapOrNull() }.getOrNull()
			?: return@withContext null

		val tmp = File(heroCacheRoot, "$hash.tmp")
		val saved = runCatching {
			FileOutputStream(tmp).use { out ->
				val format = webpFormat()
				bmp.compress(format, 92, out)
				out.flush()
			}
			if (cached.exists()) cached.delete()
			if (!tmp.renameTo(cached)) {
				tmp.copyTo(cached, overwrite = true)
				tmp.delete()
			}
			trimHeroCacheIfNeeded()
			refreshStats()
			cached
		}.onFailure {
			tmp.delete()
		}.getOrNull()
		saved
	}

	suspend fun optimizeAndDedupeLibraryCovers(): CoverOptimizeResult = withContext(Dispatchers.IO) {
		val favourites = databaseProvider.get().getFavouritesDao().findAll()
		val activeHashes = HashSet<String>(favourites.size)
		var created = 0
		val seenMangaIds = HashSet<Long>(favourites.size)
		for (fav in favourites) {
			if (!seenMangaIds.add(fav.manga.id)) continue
			val full = fav.toManga()
			val url = full.coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: continue
			val hash = sha256Hex(url)
			activeHashes.add(hash)
			val existing = thumbFileForHash(hash)
			if (!existing.isFile || existing.length() <= MIN_VALID_BYTES) {
				if (transcodeShelfThumbInternal(full, url, hash)) {
					created++
				}
			}
		}

		// Dedupe & purge orphan shelf thumbs not referenced by any library work.
		var removed = 0
		thumbsRoot.listFiles()?.forEach { shard ->
			if (shard.isDirectory) {
				shard.listFiles()?.forEach { file ->
					val hash = file.name.substringBeforeLast('.')
					if (file.isFile && hash !in activeHashes && file.delete()) {
						paletteCache.remove(hash)
						thumbIndex.remove(hash)
						removed++
					}
				}
				if (shard.listFiles().isNullOrEmpty()) {
					shard.delete()
				}
			}
		}
		persistPalettesSnapshot()
		trimHeroCacheIfNeeded()
		val currentStats = refreshStats()
		CoverOptimizeResult(createdCount = created, dedupedRemovedCount = removed, stats = currentStats)
	}

	/**
	 * Runs the 4-Tier Hardware-Fallback 2x cover restoration chain:
	 * 1. NPU (QNN / LiteRT NPU) via Waifu2x CUNet Art 2x / Real-CUGAN 2x
	 * 2. GPU Compute (LiteRT GPU / Vulkan) via SPAN 2x / QuickSRNet FP16
	 * 3. Zero-Download GPU Shader Fallback via API 33+ AGSL ArtCNN + Crisp Ink
	 * 4. CPU Floor via XNNPACK INT8 or Lanczos-3 + Unsharp Mask (works on 100% of devices)
	 */
	suspend fun restoreCover2x(sourceFile: File): CoverRestoreResult? = withContext(Dispatchers.Default) {
		val decoded = decodeBoundedCover(sourceFile, MAX_RESTORE_INPUT_SIDE) ?: return@withContext null
		try {
			val runner = runnerProvider.get()
			val modelManager = modelManagerProvider.get()
			// Tier 1: NPU
			if (runner.isSupported) {
				val npuModel = findDownloadedModel(
					modelManager,
					listOf("span_2x_manga", "waifu2x_cunet_art_2x", "real_cugan_2x_conservative", "swin_unet_art_scan_2x"),
				)
					?: modelManager.resolveActiveReadyModel(isWebtoon = false)
				if (npuModel != null) {
					val out = runCatchingCancellable {
						runner.upscaleBitmap2x(
							decoded,
							npuModel.second,
							NeuralAccelerator.NPU,
							expectedScale = npuModel.first.nativeScale,
						)
					}.getOrNull()
					if (out != null) {
						return@withContext CoverRestoreResult(
							bitmap = out,
							tierLabel = "Tier 1 • NPU 2x",
							backendLabel = npuModel.first.title,
						)
					}
				}

				// Tier 2: GPU Compute
				val gpuModel = findDownloadedModel(
					modelManager,
					listOf("span_2x_manga", "waifu2x_cunet_art_2x", "real_cugan_2x_conservative"),
				)
					?: modelManager.resolveActiveReadyModel(isWebtoon = false)
				if (gpuModel != null) {
					val out = runCatchingCancellable {
						runner.upscaleBitmap2x(
							decoded,
							gpuModel.second,
							NeuralAccelerator.GPU,
							expectedScale = gpuModel.first.nativeScale,
						)
					}.getOrNull()
					if (out != null) {
						return@withContext CoverRestoreResult(
							bitmap = out,
							tierLabel = "Tier 2 • GPU Compute 2x",
							backendLabel = gpuModel.first.title,
						)
					}
				}
			}

			// Tier 3: Zero-Download AGSL GPU Shader Fallback (API 33+)
			if (UpscaleEffect.isSupported) {
				val shaderOut = tryRenderShader2x(decoded)
				if (shaderOut != null) {
					return@withContext CoverRestoreResult(
						bitmap = shaderOut,
						tierLabel = "Tier 3 • GPU Shader 2x",
						backendLabel = "ArtCNN 2x",
					)
				}
			}

			// Tier 4: CPU Floor (neural model if present, else Lanczos-3 + Unsharp Mask)
			if (runner.isSupported) {
				val cpuModel = findDownloadedModel(
					modelManager,
					listOf("span_2x_manga", "real_cugan_2x_conservative", "waifu2x_cunet_art_2x"),
				)
				if (cpuModel != null) {
					val cpuNeuralOut = runCatchingCancellable {
						runner.upscaleBitmap2x(
							decoded,
							cpuModel.second,
							NeuralAccelerator.CPU,
							expectedScale = cpuModel.first.nativeScale,
						)
					}.getOrNull()
					if (cpuNeuralOut != null) {
						return@withContext CoverRestoreResult(
							bitmap = cpuNeuralOut,
							tierLabel = "Tier 4 • CPU Neural 2x",
							backendLabel = cpuModel.first.title,
						)
					}
				}
			}

			val lanczos = lanczos3Upscale2x(decoded)
			val sharpened = applyUnsharpMask(lanczos, amount = 0.45f)
			if (sharpened !== lanczos) lanczos.recycle()
			CoverRestoreResult(
				bitmap = sharpened,
				tierLabel = "Tier 4 • CPU Lanczos-3 2x",
				backendLabel = "Lanczos-3 + USM",
			)
		} finally {
			decoded.recycle()
		}
	}

	suspend fun saveBitmapToGallery(bitmap: Bitmap, title: String): Result<Uri> = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val sanitized = title.replace(Regex("[^a-zA-Z0-9._ -]+"), "_").trim('_').ifEmpty { "Nemuri_Cover" }
			val fileName = "${sanitized}_${System.currentTimeMillis()}.png"
			val resolver = context.contentResolver
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
				val values = ContentValues().apply {
					put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
					put(MediaStore.Images.Media.MIME_TYPE, "image/png")
					put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Nemuri")
					put(MediaStore.Images.Media.IS_PENDING, 1)
				}
				val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)) {
					"MediaStore insert returned null"
				}
				resolver.openOutputStream(uri)?.use { out ->
					bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
					out.flush()
				} ?: error("Failed to open output stream")
				values.clear()
				values.put(MediaStore.Images.Media.IS_PENDING, 0)
				resolver.update(uri, values, null, null)
				uri
			} else {
				@Suppress("DEPRECATION")
				val dir = File(
					Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
					"Nemuri",
				).apply { mkdirs() }
				val outFile = File(dir, fileName)
				FileOutputStream(outFile).use { out ->
					bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
					out.flush()
				}
				outFile.toUri()
			}
		}
	}

	suspend fun setBitmapAsLibraryCover(manga: Manga, bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val coversDir = File(context.filesDir, "custom_covers").apply { mkdirs() }
			coversDir.listFiles()
				?.filter { it.name.startsWith("cover_${manga.id}_") }
				?.forEach { runCatching { it.delete() } }
			val destFile = File(coversDir, "cover_${manga.id}_${System.currentTimeMillis()}.webp")
			FileOutputStream(destFile).use { out ->
				bitmap.compress(webpFormat(), 92, out)
				out.flush()
			}
			val coverUri = destFile.toUri().toString()
			val repo = mangaDataRepositoryProvider.get()
			val existing = repo.getOverride(manga.id)
			repo.setOverride(
				manga = manga,
				override = MangaOverride(
					coverUrl = coverUri,
					title = existing?.title,
					description = existing?.description,
					contentRating = existing?.contentRating,
				),
			)
			val hash = sha256Hex(coverUri)
			writeShelfThumbAndPalette(bitmap, hash)
			refreshStats()
			coverUri
		}
	}

	suspend fun refreshStats(): CoverVaultStats = withContext(Dispatchers.IO) {
		var shelfBytes = 0L
		var shelfCount = 0
		val discoveredHashes = HashSet<String>()
		thumbsRoot.listFiles()?.forEach { shard ->
			if (shard.isDirectory) {
				shard.listFiles()?.forEach { file ->
					if (file.isFile && file.name.endsWith(".webp") && file.length() > MIN_VALID_BYTES) {
						val hash = file.name.substringBeforeLast('.')
						discoveredHashes.add(hash)
						thumbIndex[hash] = file
						shelfBytes += file.length()
						shelfCount++
					}
				}
			}
		}
		thumbIndex.keys.retainAll(discoveredHashes)
		var heroBytes = 0L
		var heroCount = 0
		heroCacheRoot.listFiles()?.forEach { file ->
			if (file.isFile && !file.name.endsWith(".tmp")) {
				heroBytes += file.length()
				heroCount++
			}
		}
		CoverVaultStats(
			shelfThumbBytes = shelfBytes,
			shelfThumbCount = shelfCount,
			heroCacheBytes = heroBytes,
			heroCacheCount = heroCount,
		).also { _stats.value = it }
	}

	private suspend fun transcodeShelfThumbInternal(
		manga: Manga,
		coverUrl: String,
		hash: String,
		persistNow: Boolean = true,
	): Boolean {
		val request = ImageRequest.Builder(context)
			.data(coverUrl)
			.size(NemuriTuningDefaults.COVER_THUMB_WIDTH, NemuriTuningDefaults.COVER_THUMB_HEIGHT)
			.allowHardware(false)
			.allowConversionToBitmap(true)
			.mangaExtra(manga)
			.stableMangaCoverKey(manga, coverUrl)
			.build()
		val bmp = runCatchingCancellable { imageLoaderProvider.get().execute(request).toBitmapOrNull() }.getOrNull()
			?: return false
		return writeShelfThumbAndPalette(bmp, hash, persistNow = persistNow)
	}

	private suspend fun writeShelfThumbAndPalette(
		source: Bitmap,
		hash: String,
		persistNow: Boolean = true,
	): Boolean {
		if (source.isRecycled || source.width <= 0 || source.height <= 0) return false
		val targetW = NemuriTuningDefaults.COVER_THUMB_WIDTH
		val targetH = NemuriTuningDefaults.COVER_THUMB_HEIGHT
		val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
		val rgb565 = if (scaled.config == Bitmap.Config.RGB_565) scaled else scaled.copy(Bitmap.Config.RGB_565, false)
		val dest = thumbFileForHash(hash)
		dest.parentFile?.mkdirs()
		val tmp = File(dest.parentFile, "$hash.tmp")
		val prevFile = thumbIndex[hash]
		val prevBytes = prevFile?.takeIf { it.isFile }?.length() ?: 0L
		return try {
			val palette = extractVerticalGradient(scaled)
			FileOutputStream(tmp).use { out ->
				rgb565.compress(webpFormat(), NemuriTuningDefaults.COVER_THUMB_WEBP_QUALITY, out)
				out.flush()
			}
			if (dest.exists()) dest.delete()
			if (!tmp.renameTo(dest)) {
				tmp.copyTo(dest, overwrite = true)
				tmp.delete()
			}
			val newBytes = dest.length()
			thumbIndex[hash] = dest
			paletteCache[hash] = palette
			_stats.update { s ->
				s.copy(
					shelfThumbBytes = (s.shelfThumbBytes - prevBytes + newBytes).coerceAtLeast(0L),
					shelfThumbCount = if (prevFile == null) s.shelfThumbCount + 1 else s.shelfThumbCount,
				)
			}
			if (persistNow) {
				persistPalettesSnapshot()
			}
			true
		} catch (_: Throwable) {
			tmp.delete()
			false
		} finally {
			if (rgb565 !== scaled && !rgb565.isRecycled) rgb565.recycle()
			if (scaled !== source && !scaled.isRecycled) scaled.recycle()
		}
	}

	private fun extractVerticalGradient(bitmap: Bitmap): Pair<Int, Int> {
		val w = bitmap.width
		val h = bitmap.height
		val topEndY = (h / 3).coerceAtLeast(1)
		val botStartY = ((h * 2) / 3).coerceIn(0, h - 1)
		val stepX = (w / 10).coerceAtLeast(1)
		val stepY = (h / 16).coerceAtLeast(1)

		fun averageRegion(yStart: Int, yEnd: Int): Int {
			var rSum = 0L
			var gSum = 0L
			var bSum = 0L
			var count = 0L
			var y = yStart
			while (y < yEnd) {
				var x = 0
				while (x < w) {
					val c = bitmap.getPixel(x, y)
					rSum += Color.red(c)
					gSum += Color.green(c)
					bSum += Color.blue(c)
					count++
					x += stepX
				}
				y += stepY
			}
			if (count == 0L) return 0xFF141824.toInt()
			// Damp bright whites slightly so card badges and text stay legible on 0ms placeholders.
			val r = ((rSum / count) * 0.45f).roundToInt().coerceIn(10, 140)
			val g = ((gSum / count) * 0.45f).roundToInt().coerceIn(12, 140)
			val b = ((bSum / count) * 0.45f).roundToInt().coerceIn(16, 155)
			return Color.rgb(r, g, b)
		}

		return averageRegion(0, topEndY) to averageRegion(botStartY, h)
	}

	private fun loadPalettesIntoMemory() {
		if (!paletteFile.isFile) return
		runCatching {
			paletteFile.forEachLine { line ->
				val parts = line.split('|')
				if (parts.size == 3) {
					val hash = parts[0]
					val c1 = parts[1].toIntOrNull()
					val c2 = parts[2].toIntOrNull()
					if (c1 != null && c2 != null) {
						paletteCache[hash] = c1 to c2
					}
				}
			}
		}
	}

	private suspend fun persistPalettesSnapshot() = paletteLock.withLock {
		runCatching {
			val tmp = File(vaultRoot, "palettes.tmp")
			tmp.bufferedWriter().use { writer ->
				for ((hash, pair) in paletteCache) {
					writer.write("$hash|${pair.first}|${pair.second}\n")
				}
			}
			if (!tmp.renameTo(paletteFile)) {
				tmp.copyTo(paletteFile, overwrite = true)
				tmp.delete()
			}
		}
	}

	private fun trimHeroCacheIfNeeded() {
		val files = heroCacheRoot.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
		var total = files.sumOf { it.length() }
		if (total <= NemuriTuningDefaults.COVER_HERO_CACHE_LIMIT_BYTES) return
		val target = (NemuriTuningDefaults.COVER_HERO_CACHE_LIMIT_BYTES * 8L) / 10L
		for (f in files.sortedBy { it.lastModified() }) {
			if (total <= target) break
			val len = f.length()
			if (f.delete()) total -= len
		}
	}

	private fun findDownloadedModel(modelManager: NeuralUpscaleModelManager, candidateIds: List<String>) =
		candidateIds.firstNotNullOfOrNull { id ->
			val entry = modelManager.catalog.firstOrNull { it.id == id } ?: return@firstNotNullOfOrNull null
			val file = modelManager.getModelFile(id) ?: return@firstNotNullOfOrNull null
			entry to file
		}

	private fun decodeBoundedCover(file: File, maxSide: Int): Bitmap? = runCatching {
		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		BitmapFactory.decodeFile(file.absolutePath, bounds)
		var sample = 1
		while ((bounds.outWidth / sample) > maxSide || (bounds.outHeight / sample) > maxSide) {
			sample *= 2
		}
		val opts = BitmapFactory.Options().apply {
			inSampleSize = sample
			inPreferredConfig = Bitmap.Config.ARGB_8888
		}
		BitmapFactory.decodeFile(file.absolutePath, opts)
	}.getOrNull()

	@SuppressLint("WrongConstant")
	private fun tryRenderShader2x(source: Bitmap): Bitmap? {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
		val targetW = source.width * 2
		val targetH = source.height * 2
		if (targetW <= 0 || targetH <= 0 || targetW.toLong() * targetH.toLong() > MAX_RESTORED_PIXELS) return null
		val effect = UpscaleEffect.create(
			scale = 2.0f,
			config = ReaderShaderConfig(preset = ReaderShaderPreset.ARTCNN, inkLevels = false, strength = 0.65f),
		) ?: return null
		val argb = if (source.config == Bitmap.Config.ARGB_8888) {
			source
		} else {
			source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
		}
		val scaledSrc = Bitmap.createScaledBitmap(argb, targetW, targetH, true)
		var imageReader: ImageReader? = null
		var renderer: HardwareRenderer? = null
		var latestImage: android.media.Image? = null
		return try {
			imageReader = ImageReader.newInstance(
				targetW,
				targetH,
				PixelFormat.RGBA_8888,
				2,
				HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_OFTEN,
			)
			val renderNode = RenderNode("cover_restore_2x").apply {
				setPosition(0, 0, targetW, targetH)
				setRenderEffect(effect)
				val canvas = beginRecording(targetW, targetH)
				canvas.drawBitmap(scaledSrc, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
				endRecording()
			}
			renderer = HardwareRenderer().apply {
				setSurface(imageReader.surface)
				setContentRoot(renderNode)
				createRenderRequest().setWaitForPresent(true).syncAndDraw()
			}
			latestImage = imageReader.acquireLatestImage() ?: return null
			val plane = latestImage.planes[0]
			val pixelStride = plane.pixelStride
			val rowStride = plane.rowStride
			val outWidth = if (pixelStride > 0) rowStride / pixelStride else targetW
			val padded = Bitmap.createBitmap(outWidth, targetH, Bitmap.Config.ARGB_8888)
			padded.copyPixelsFromBuffer(plane.buffer)
			if (outWidth == targetW) {
				padded
			} else {
				Bitmap.createBitmap(padded, 0, 0, targetW, targetH).also { padded.recycle() }
			}
		} catch (_: Throwable) {
			null
		} finally {
			runCatching { latestImage?.close() }
			runCatching { renderer?.destroy() }
			runCatching { imageReader?.close() }
			if (scaledSrc !== argb && !scaledSrc.isRecycled) scaledSrc.recycle()
			if (argb !== source && !argb.isRecycled) argb.recycle()
		}
	}

	private fun lanczosKernel(x: Double): Double {
		val ax = abs(x)
		if (ax < 1e-6) return 1.0
		if (ax >= 3.0) return 0.0
		val piX = PI * x
		val piX3 = piX / 3.0
		return (sin(piX) / piX) * (sin(piX3) / piX3)
	}

	private fun lanczos3Upscale2x(source: Bitmap): Bitmap {
		val sw = source.width
		val sh = source.height
		val dw = sw * 2
		val dh = sh * 2
		val src = IntArray(sw * sh)
		source.getPixels(src, 0, sw, 0, 0, sw, sh)
		val horiz = IntArray(dw * sh)
		val out = IntArray(dw * dh)

		// Precompute 2x Lanczos weights per subpixel phase (0.0 vs 0.5 source offset -> -0.25 vs +0.25 around pixel centers).
		for (y in 0 until sh) {
			val rowOff = y * sw
			val dstRowOff = y * dw
			for (dx in 0 until dw) {
				val sx = (dx + 0.5) * 0.5 - 0.5
				val center = kotlin.math.floor(sx).toInt()
				var r = 0.0
				var g = 0.0
				var b = 0.0
				var wSum = 0.0
				for (k in -2..3) {
					val ix = (center + k).coerceIn(0, sw - 1)
					val w = lanczosKernel(sx - (center + k))
					val px = src[rowOff + ix]
					r += ((px ushr 16) and 0xFF) * w
					g += ((px ushr 8) and 0xFF) * w
					b += (px and 0xFF) * w
					wSum += w
				}
				val inv = if (wSum != 0.0) 1.0 / wSum else 1.0
				horiz[dstRowOff + dx] = Color.rgb(
					(r * inv).roundToInt().coerceIn(0, 255),
					(g * inv).roundToInt().coerceIn(0, 255),
					(b * inv).roundToInt().coerceIn(0, 255),
				)
			}
		}

		for (dy in 0 until dh) {
			val sy = (dy + 0.5) * 0.5 - 0.5
			val center = kotlin.math.floor(sy).toInt()
			val dstRowOff = dy * dw
			val weights = DoubleArray(6) { idx -> lanczosKernel(sy - (center + idx - 2)) }
			val wSum = weights.sum().let { if (it != 0.0) 1.0 / it else 1.0 }
			val yIndices = IntArray(6) { idx -> (center + idx - 2).coerceIn(0, sh - 1) * dw }
			for (dx in 0 until dw) {
				var r = 0.0
				var g = 0.0
				var b = 0.0
				for (k in 0..5) {
					val px = horiz[yIndices[k] + dx]
					val w = weights[k]
					r += ((px ushr 16) and 0xFF) * w
					g += ((px ushr 8) and 0xFF) * w
					b += (px and 0xFF) * w
				}
				out[dstRowOff + dx] = Color.rgb(
					(r * wSum).roundToInt().coerceIn(0, 255),
					(g * wSum).roundToInt().coerceIn(0, 255),
					(b * wSum).roundToInt().coerceIn(0, 255),
				)
			}
		}

		return Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888).apply {
			setPixels(out, 0, dw, 0, 0, dw, dh)
		}
	}

	private fun applyUnsharpMask(source: Bitmap, amount: Float): Bitmap {
		val w = source.width
		val h = source.height
		if (w < 3 || h < 3) return source
		val src = IntArray(w * h)
		val out = IntArray(w * h)
		source.getPixels(src, 0, w, 0, 0, w, h)
		System.arraycopy(src, 0, out, 0, src.size)
		for (y in 1 until (h - 1)) {
			val row = y * w
			for (x in 1 until (w - 1)) {
				val c = src[row + x]
				val n = src[row - w + x]
				val s = src[row + w + x]
				val e = src[row + x + 1]
				val wPx = src[row + x - 1]
				val cR = (c ushr 16) and 0xFF
				val cG = (c ushr 8) and 0xFF
				val cB = c and 0xFF
				val blurR = (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) + ((e ushr 16) and 0xFF) + ((wPx ushr 16) and 0xFF)) * 0.25f
				val blurG = (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) + ((e ushr 8) and 0xFF) + ((wPx ushr 8) and 0xFF)) * 0.25f
				val blurB = ((n and 0xFF) + (s and 0xFF) + (e and 0xFF) + (wPx and 0xFF)) * 0.25f
				val outR = (cR + amount * (cR - blurR)).roundToInt().coerceIn(0, 255)
				val outG = (cG + amount * (cG - blurG)).roundToInt().coerceIn(0, 255)
				val outB = (cB + amount * (cB - blurB)).roundToInt().coerceIn(0, 255)
				out[row + x] = Color.rgb(outR, outG, outB)
			}
		}
		return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
			setPixels(out, 0, w, 0, 0, w, h)
		}
	}

	private fun thumbFileForHash(hash: String): File {
		val shard = hash.take(2).ifEmpty { "00" }
		return File(File(thumbsRoot, shard), "$hash.webp")
	}

	private fun sha256Hex(raw: String): String {
		synchronized(sha256Cache) {
			sha256Cache.get(raw)?.let { return it }
		}
		val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
		val hex = buildString(digest.size * 2) {
			for (b in digest) {
				append(((b.toInt() ushr 4) and 0xF).toString(16))
				append((b.toInt() and 0xF).toString(16))
			}
		}
		synchronized(sha256Cache) {
			sha256Cache.put(raw, hex)
		}
		return hex
	}

	private fun webpFormat(): Bitmap.CompressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
		Bitmap.CompressFormat.WEBP_LOSSY
	} else {
		@Suppress("DEPRECATION")
		Bitmap.CompressFormat.WEBP
	}

	private companion object {
		const val MIN_VALID_BYTES = 512L
		const val MAX_RESTORE_INPUT_SIDE = 1400
		const val MAX_RESTORED_PIXELS = 12_000_000L
	}
}
