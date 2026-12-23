package org.koitharu.kotatsu.reader.domain

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Size
import org.koitharu.kotatsu.core.cache.MemoryTrimmableRegistry
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.image.BitmapDecoderCompat
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.MimeTypes
import org.koitharu.kotatsu.core.util.ext.isPdfUri
import org.koitharu.kotatsu.core.util.ext.isZipUri
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Opt-in 2x neural reader page upscaling coordinator featuring:
 * - Pre-decode bounds check (`height > 4096` Webtoon strips skip bitmap decode and route directly to real-time GPU shaders)
 * - Scope-isolated in-flight deduplication + instant stale lookahead cancellation when flipping past pages
 * - LRU disk cache, Battery Saver pause, and low-RAM OOM guard
 * - Live active hardware delegate reporting ([activeDelegateLabel])
 */
@Singleton
class PageUpscaleEngine @Inject constructor(
	@ApplicationContext private val context: Context,
	private val settings: AppSettings,
	private val modelManager: NeuralUpscaleModelManager,
	private val runner: NeuralUpscaleRunner,
) {

	val isSupported: Boolean
		get() = runner.isSupported

	val activeDelegateLabel: StateFlow<String>
		get() = runner.activeDelegateLabel

	private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

	private val cacheDir: File
		get() = File(context.cacheDir, "neural_upscale").apply { mkdirs() }

	private val _cacheBytesFlow = MutableStateFlow(0L)
	val cacheBytesFlow: StateFlow<Long> = _cacheBytesFlow.asStateFlow()
	private val cachedSizeBytes = AtomicLong(0L)

	init {
		MemoryTrimmableRegistry.register(
			object : MemoryTrimmableRegistry.Listener {
				override fun onTrimMemory(level: Int) = this@PageUpscaleEngine.onTrimMemory(level)
			},
		)
		engineScope.launch {
			val initial = computeCacheSizeBytes()
			cachedSizeBytes.set(initial)
			_cacheBytesFlow.value = initial
		}
	}

	private val inFlight = ConcurrentHashMap<String, InFlightTask>()
	private val activeAuxiliaryJobs = ConcurrentHashMap.newKeySet<Job>()
	@Volatile
	private var warmJob: Job? = null
	private val idleTimerLock = Any()
	@Volatile
	private var idleEvictionJob: Job? = null
	private val preDecodeLock = Any()
	private var preDecodedSlot: PreDecodedSlot? = null
	@Volatile
	private var preDecodeJob: Job? = null

	private data class PreDecodedSlot(
		val key: String,
		val bitmap: Bitmap,
	)

	private fun clearPreDecodedSlot() {
		preDecodeJob?.cancel()
		preDecodeJob = null
		val old = synchronized(preDecodeLock) {
			preDecodedSlot.also { preDecodedSlot = null }
		}
		if (old != null && !old.bitmap.isRecycled) {
			old.bitmap.recycle()
		}
	}

	private fun consumePreDecodedBitmap(key: String): Bitmap? {
		val slot = synchronized(preDecodeLock) {
			val current = preDecodedSlot
			if (current != null && current.key == key) {
				preDecodedSlot = null
				current
			} else {
				null
			}
		}
		return slot?.bitmap?.takeUnless { it.isRecycled }
	}

	private fun cancelIdleEviction() {
		synchronized(idleTimerLock) {
			idleEvictionJob?.cancel()
			idleEvictionJob = null
		}
	}

	private fun scheduleIdleEvictionIfIdle() {
		if (!runner.isSupported || inFlight.isNotEmpty()) return
		synchronized(idleTimerLock) {
			idleEvictionJob?.cancel()
			idleEvictionJob = engineScope.launch {
				delay(IDLE_SESSION_TIMEOUT_MS)
				if (inFlight.isEmpty()) {
					clearPreDecodedSlot()
					val residency = NpuRamResidency.fromKey(settings.npuRamResidencyKey)
					if (residency == NpuRamResidency.READER_OPEN) {
						runCatching { runner.closeSession() }
					}
				}
			}
		}
	}

	private data class InFlightTask(
		val pageIndex: Int,
		val deferred: CompletableDeferred<Uri?>,
		@Volatile var priority: UpscalePriority = UpscalePriority.LOOKAHEAD,
		var job: Job? = null,
	)

	fun peekCachedUri(sourceUri: Uri, isWebtoon: Boolean = false): Uri? {
		if (!runner.isSupported || !settings.isNeuralUpscaleEnabled) return null
		if (sourceUri.isPdfUri()) return null
		val resolvedModel = modelManager.resolveActiveReadyModel(isWebtoon = isWebtoon) ?: return null
		val hiResPolicy = NpuHiResPolicy.fromKey(settings.npuHiResPolicyKey)
		val (modelEntry, modelFile) = resolvedModel
		val key = cacheKey("${sourceUri}|${modelEntry.id}|${modelFile.length()}|${hiResPolicy.key}")
		val jpgFile = File(cacheDir, "$key.jpg")
		if (jpgFile.isFile && jpgFile.length() > MIN_VALID_CACHE_BYTES) {
			return jpgFile.toUri()
		}
		val webpFile = File(cacheDir, "$key.webp")
		if (webpFile.isFile && webpFile.length() > MIN_VALID_CACHE_BYTES) {
			return webpFile.toUri()
		}
		return null
	}

	fun peekCachedResult(sourceUri: Uri, cropBounds: Rect?, isWebtoon: Boolean = false): Pair<Uri, Rect?>? {
		val cachedUri = peekCachedUri(sourceUri, isWebtoon) ?: return null
		val hiResPolicy = NpuHiResPolicy.fromKey(settings.npuHiResPolicyKey)
		val preBounds = if (cropBounds != null) readBoundsOnly(sourceUri) else null
		return cachedUri to scaleCropBoundsForResult(cropBounds, preBounds, cachedUri, hiResPolicy)
	}

	fun cancelAllInFlightUpscales() {
		runner.cancelAllUpscales()
		warmJob?.cancel()
		warmJob = null
		clearPreDecodedSlot()
		activeAuxiliaryJobs.forEach { it.cancel() }
		activeAuxiliaryJobs.clear()
		inFlight.values.forEach { task ->
			task.job?.cancel()
			task.deferred.complete(null)
		}
		inFlight.clear()
	}

	/**
	 * Pre-decodes a single upcoming page bitmap on `Dispatchers.IO` into a bounded 1-slot buffer
	 * so disk/archive decoding overlaps with active NPU inference on the preceding page.
	 */
	fun preDecodePageAsync(sourceUri: Uri, isWebtoon: Boolean = false) {
		if (!runner.isSupported || !settings.isNeuralUpscaleEnabled) return
		if (sourceUri.isPdfUri() || isBatterySaverOrLowRam()) return
		val resolvedModel = modelManager.resolveActiveReadyModel(isWebtoon = isWebtoon) ?: return
		val hiResPolicy = NpuHiResPolicy.fromKey(settings.npuHiResPolicyKey)
		val (modelEntry, modelFile) = resolvedModel
		val key = cacheKey("${sourceUri}|${modelEntry.id}|${modelFile.length()}|${hiResPolicy.key}")
		val jpgFile = File(cacheDir, "$key.jpg")
		val webpFile = File(cacheDir, "$key.webp")
		if ((jpgFile.isFile && jpgFile.length() > MIN_VALID_CACHE_BYTES) ||
			(webpFile.isFile && webpFile.length() > MIN_VALID_CACHE_BYTES) ||
			inFlight.containsKey(key)
		) {
			return
		}
		val alreadySlotted = synchronized(preDecodeLock) {
			val cur = preDecodedSlot
			cur != null && cur.key == key && !cur.bitmap.isRecycled
		}
		if (alreadySlotted) return

		preDecodeJob?.cancel()
		preDecodeJob = engineScope.launch {
			val preBounds = readBoundsOnly(sourceUri)
			val prepared = decodeAndPrepareSourceBitmap(
				sourceUri = sourceUri,
				preBounds = preBounds,
				hiResPolicy = hiResPolicy,
				isWebtoon = isWebtoon,
			) ?: return@launch
			val displaced = synchronized(preDecodeLock) {
				if (!settings.isNeuralUpscaleEnabled || inFlight.containsKey(key)) {
					null to prepared
				} else {
					val prev = preDecodedSlot
					preDecodedSlot = PreDecodedSlot(key = key, bitmap = prepared)
					prev to null
				}
			}
			displaced.first?.bitmap?.let { if (!it.isRecycled) it.recycle() }
			displaced.second?.let { if (!it.isRecycled) it.recycle() }
		}
	}

	fun cancelInFlightJobs() = cancelAllInFlightUpscales()

	fun warmSessionAsync(isWebtoon: Boolean = false) {
		if (!runner.isSupported || !settings.isNeuralUpscaleEnabled) return
		val resolvedModel = modelManager.resolveActiveReadyModel(isWebtoon = isWebtoon) ?: return
		if (isBatterySaverOrLowRam()) return
		val accel = NeuralAccelerator.fromKey(settings.neuralUpscaleAccelerator)
		cancelIdleEviction()
		warmJob?.cancel()
		warmJob = engineScope.launch {
			runCatching {
				runner.warmSession(resolvedModel.second, accel, expectedScale = resolvedModel.first.nativeScale)
			}
			scheduleIdleEvictionIfIdle()
		}
	}

	/**
	 * Immediately cancels queued/running neural lookahead tasks whose raw/logical page index
	 * falls outside [keepRange] (e.g. pages already skipped behind the user).
	 */
	fun cancelStaleLookahead(activeIndex: Int, keepRange: IntRange = (activeIndex - 1)..(activeIndex + 2)) {
		if (activeIndex < 0) return
		inFlight.values.forEach { task ->
			if (task.pageIndex >= 0 && task.pageIndex !in keepRange) {
				task.job?.cancel()
				task.deferred.complete(null)
			}
		}
	}

	fun prewarmPageAsync(
		sourceUri: Uri,
		isWebtoon: Boolean = false,
		pageIndex: Int = 0,
	) {
		if (!runner.isSupported || !settings.isNeuralUpscaleEnabled) return
		val job = engineScope.launch {
			runCatching {
				upscalePageIfEnabled(
					sourceUri = sourceUri,
					cropBounds = null,
					isWebtoon = isWebtoon,
					pageIndex = pageIndex,
					priority = UpscalePriority.LOOKAHEAD,
				)
			}
		}
		activeAuxiliaryJobs.add(job)
		job.invokeOnCompletion { activeAuxiliaryJobs.remove(job) }
	}

	suspend fun onReaderOpened() {
		runner.onReaderOpened()
	}

	suspend fun onReaderClosed() {
		inFlight.values.forEach { task ->
			if (task.priority == UpscalePriority.LOOKAHEAD) {
				task.job?.cancel()
				task.deferred.complete(null)
			}
		}
		val residency = NpuRamResidency.fromKey(settings.npuRamResidencyKey)
		if (!settings.isNeuralUpscaleEnabled || residency == NpuRamResidency.READER_OPEN) {
			releaseSession()
		} else {
			clearPreDecodedSlot()
			runner.onReaderClosed(residency)
		}
	}

	@Suppress("DEPRECATION")
	fun onTrimMemory(level: Int) {
		val isRealMemoryPressure = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
			level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
			level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
		if (isRealMemoryPressure) {
			clearPreDecodedSlot()
		}
		runner.onTrimMemory(level)
	}

	suspend fun upscalePageIfEnabled(
		sourceUri: Uri,
		cropBounds: Rect?,
		isWebtoon: Boolean,
		pageIndex: Int = -1,
		priority: UpscalePriority = UpscalePriority.VISIBLE_NOW,
	): Pair<Uri, Rect?> = withContext(Dispatchers.IO) {
		if (!runner.isSupported || !settings.isNeuralUpscaleEnabled) {
			return@withContext sourceUri to cropBounds
		}
		if (sourceUri.isPdfUri()) {
			return@withContext sourceUri to cropBounds
		}
		val resolvedModel = modelManager.resolveActiveReadyModel(isWebtoon = isWebtoon)
			?: return@withContext sourceUri to cropBounds
		if (isBatterySaverOrLowRam()) {
			return@withContext sourceUri to cropBounds
		}

		val hiResPolicy = NpuHiResPolicy.fromKey(settings.npuHiResPolicyKey)
		val ramResidency = NpuRamResidency.fromKey(settings.npuRamResidencyKey)

		// Header-only dimension check BEFORE allocating any Bitmap in memory.
		// Ultra-tall Webtoon strips (> 4096px) or high-res pages under SKIP_1400PX bypass decode cleanly.
		val preBounds = readBoundsOnly(sourceUri)
		if (preBounds != null && !isSafeDimensions(preBounds.width, preBounds.height, isWebtoon)) {
			return@withContext sourceUri to cropBounds
		}
		if (hiResPolicy == NpuHiResPolicy.SKIP_1400PX && preBounds != null && preBounds.width >= HI_RES_SKIP_WIDTH_PX) {
			return@withContext sourceUri to cropBounds
		}

		val (modelEntry, modelFile) = resolvedModel
		val accel = NeuralAccelerator.fromKey(settings.neuralUpscaleAccelerator)
		val key = cacheKey("${sourceUri}|${modelEntry.id}|${modelFile.length()}|${hiResPolicy.key}")
		val cachedFile = File(cacheDir, "$key.webp")
		val legacyJpgFile = File(cacheDir, "$key.jpg")

		val existingCachedFile = when {
			cachedFile.isFile && cachedFile.length() > MIN_VALID_CACHE_BYTES -> cachedFile
			legacyJpgFile.isFile && legacyJpgFile.length() > MIN_VALID_CACHE_BYTES -> legacyJpgFile
			else -> null
		}
		if (existingCachedFile != null) {
			existingCachedFile.setLastModified(System.currentTimeMillis())
			val cachedUri = existingCachedFile.toUri()
			return@withContext cachedUri to scaleCropBoundsForResult(cropBounds, preBounds, cachedUri, hiResPolicy)
		}

		if (priority == UpscalePriority.VISIBLE_NOW) {
			inFlight.values.forEach { task ->
				if (task.priority == UpscalePriority.LOOKAHEAD && task.pageIndex != pageIndex) {
					task.job?.cancel()
					task.deferred.complete(null)
				}
			}
		}

		inFlight[key]?.let { existingTask ->
			if (priority == UpscalePriority.VISIBLE_NOW) {
				existingTask.priority = UpscalePriority.VISIBLE_NOW
			}
			val existingUri = runCatching { existingTask.deferred.await() }.getOrNull()
			if (existingUri != null) {
				return@withContext existingUri to scaleCropBoundsForResult(cropBounds, preBounds, existingUri, hiResPolicy)
			}
		}

		val ownTask = InFlightTask(
			pageIndex = pageIndex,
			deferred = CompletableDeferred(),
			priority = priority,
		)
		val raceWinner = inFlight.putIfAbsent(key, ownTask)
		if (raceWinner != null) {
			if (priority == UpscalePriority.VISIBLE_NOW) {
				raceWinner.priority = UpscalePriority.VISIBLE_NOW
			}
			val existingUri = runCatching { raceWinner.deferred.await() }.getOrNull()
			return@withContext if (existingUri != null) {
				existingUri to scaleCropBoundsForResult(cropBounds, preBounds, existingUri, hiResPolicy)
			} else {
				sourceUri to cropBounds
			}
		}

		// Execute actual upscale on internal engineScope so cancelling a lookahead coroutine
		// when advancing onto page N+1 never aborts the active N+1 job that display awaits.
		val workerJob = engineScope.launch {
			var decoded: Bitmap? = null
			var upscaled: Bitmap? = null
			val tmpFile = File(cacheDir, "$key.tmp")
			try {
				decoded = consumePreDecodedBitmap(key) ?: decodeAndPrepareSourceBitmap(
					sourceUri = sourceUri,
					preBounds = preBounds,
					hiResPolicy = hiResPolicy,
					isWebtoon = isWebtoon,
				)
				if (decoded == null) {
					ownTask.deferred.complete(null)
					return@launch
				}

				cancelIdleEviction()
				upscaled = upscaleBitmapWithBandsIfNeeded(
					source = decoded,
					modelFile = modelFile,
					accelerator = accel,
					priority = ownTask.priority,
					ramResidency = ramResidency,
					isWebtoon = isWebtoon,
					expectedScale = modelEntry.nativeScale,
					priorityProvider = { ownTask.priority },
				) ?: run {
					ownTask.deferred.complete(null)
					return@launch
				}
				decoded.recycle()
				decoded = null
				if (!settings.isNeuralUpscaleEnabled) {
					ownTask.deferred.complete(null)
					return@launch
				}

				tmpFile.delete()
				val exceedsWebpMax = upscaled.width > WEBP_MAX_DIMENSION || upscaled.height > WEBP_MAX_DIMENSION
				val targetFile = if (exceedsWebpMax) legacyJpgFile else cachedFile
				val compressed = FileOutputStream(tmpFile).use { out ->
					val ok = if (exceedsWebpMax) {
						upscaled.compress(Bitmap.CompressFormat.JPEG, JPEG_FALLBACK_QUALITY, out)
					} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
						upscaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_LOSSY_QUALITY, out)
					} else {
						@Suppress("DEPRECATION")
						upscaled.compress(Bitmap.CompressFormat.WEBP, WEBP_LEGACY_QUALITY, out)
					}
					out.flush()
					ok
				}
				upscaled.recycle()
				upscaled = null
				if (!compressed || !tmpFile.isFile || tmpFile.length() <= MIN_VALID_CACHE_BYTES) {
					tmpFile.delete()
					ownTask.deferred.complete(null)
					return@launch
				}

				val replacedBytes = if (targetFile.exists()) {
					val len = targetFile.length()
					if (targetFile.delete()) len else 0L
				} else {
					0L
				}
				if (!tmpFile.renameTo(targetFile)) {
					tmpFile.copyTo(targetFile, overwrite = true)
					tmpFile.delete()
				}
				val writtenBytes = targetFile.length()
				if (writtenBytes <= MIN_VALID_CACHE_BYTES) {
					targetFile.delete()
					ownTask.deferred.complete(null)
					return@launch
				}
				val updatedTotal = (cachedSizeBytes.addAndGet(writtenBytes - replacedBytes)).coerceAtLeast(0L)
				_cacheBytesFlow.value = updatedTotal
				ownTask.deferred.complete(targetFile.toUri())
				if (updatedTotal > MAX_DISK_CACHE_BYTES) {
					engineScope.launch {
						trimCacheIfNeeded()
					}
				}
			} catch (_: Throwable) {
				tmpFile.delete()
				ownTask.deferred.complete(null)
			} finally {
				decoded?.recycle()
				upscaled?.recycle()
				inFlight.remove(key, ownTask)
				scheduleIdleEvictionIfIdle()
			}
		}
		ownTask.job = workerJob

		val resultUri = runCatching { ownTask.deferred.await() }.getOrNull()
		if (resultUri != null) {
			resultUri to scaleCropBoundsForResult(cropBounds, preBounds, resultUri, hiResPolicy)
		} else {
			sourceUri to cropBounds
		}
	}

	fun computeCacheSizeBytes(): Long =
		cacheDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

	suspend fun clearCache() = withContext(Dispatchers.IO) {
		cancelIdleEviction()
		clearPreDecodedSlot()
		inFlight.values.forEach {
			it.job?.cancel()
			it.deferred.complete(null)
		}
		inFlight.clear()
		cacheDir.listFiles()?.forEach { it.delete() }
		runner.closeSession()
		cachedSizeBytes.set(0L)
		_cacheBytesFlow.value = 0L
	}

	suspend fun releaseSession() {
		cancelIdleEviction()
		clearPreDecodedSlot()
		inFlight.values.forEach {
			it.job?.cancel()
			it.deferred.complete(null)
		}
		inFlight.clear()
		runner.closeSession()
	}

	private fun decodeAndPrepareSourceBitmap(
		sourceUri: Uri,
		preBounds: Size?,
		hiResPolicy: NpuHiResPolicy,
		isWebtoon: Boolean,
	): Bitmap? {
		if (preBounds != null && !isSafeDimensions(preBounds.width, preBounds.height, isWebtoon)) {
			return null
		}
		if (hiResPolicy == NpuHiResPolicy.SKIP_1400PX && preBounds != null && preBounds.width >= HI_RES_SKIP_WIDTH_PX) {
			return null
		}
		val preClampTarget = if (hiResPolicy == NpuHiResPolicy.CLAMP_1000PX_RECONSTRUCT &&
			preBounds != null &&
			preBounds.width > HI_RES_CLAMP_WIDTH_PX
		) {
			val targetW = HI_RES_CLAMP_WIDTH_PX
			val targetH = ((preBounds.height.toLong() * targetW) / preBounds.width).toInt().coerceAtLeast(1)
			targetW to targetH
		} else {
			0 to 0
		}
		var decoded = decodeSourceBitmap(
			uri = sourceUri,
			targetWidth = preClampTarget.first,
			targetHeight = preClampTarget.second,
		) ?: return null

		if (!isSafeDimensions(decoded.width, decoded.height, isWebtoon) ||
			(hiResPolicy == NpuHiResPolicy.SKIP_1400PX && decoded.width >= HI_RES_SKIP_WIDTH_PX)
		) {
			decoded.recycle()
			return null
		}
		if (hiResPolicy == NpuHiResPolicy.CLAMP_1000PX_RECONSTRUCT && decoded.width > HI_RES_CLAMP_WIDTH_PX) {
			val targetW = HI_RES_CLAMP_WIDTH_PX
			val targetH = ((decoded.height.toLong() * targetW) / decoded.width).toInt().coerceAtLeast(1)
			val clamped = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
			if (clamped !== decoded) {
				decoded.recycle()
				decoded = clamped
			}
		}
		return decoded
	}

	private fun readBoundsOnly(uri: Uri): Size? = runCatching {
		if (uri.isZipUri()) {
			val zipPath = uri.schemeSpecificPart ?: return@runCatching null
			val entryName = uri.fragment ?: return@runCatching null
			ZipFile(zipPath).use { zip ->
				val entry = zip.getEntry(entryName) ?: return@runCatching null
				zip.getInputStream(entry).use { BitmapDecoderCompat.decodeBounds(it) }
			}
		} else {
			context.contentResolver.openInputStream(uri)?.use {
				BitmapDecoderCompat.decodeBounds(it)
			}
		}
	}.getOrNull()

	private fun decodeSourceBitmap(
		uri: Uri,
		targetWidth: Int = 0,
		targetHeight: Int = 0,
	): Bitmap? = runCatching {
		if (uri.isZipUri()) {
			val zipPath = uri.schemeSpecificPart ?: return@runCatching null
			val entryName = uri.fragment ?: return@runCatching null
			ZipFile(zipPath).use { zip ->
				val entry = zip.getEntry(entryName) ?: return@runCatching null
				zip.getInputStream(entry).use { stream ->
					BitmapDecoderCompat.decode(
						stream = stream,
						type = MimeTypes.getMimeTypeFromExtension(entry.name),
						isMutable = false,
						softwareOnly = true,
						targetWidth = targetWidth,
						targetHeight = targetHeight,
					)
				}
			}
		} else {
			context.contentResolver.openInputStream(uri)?.use { stream ->
				BitmapDecoderCompat.decode(
					stream = stream,
					type = null,
					isMutable = false,
					softwareOnly = true,
					targetWidth = targetWidth,
					targetHeight = targetHeight,
				)
			}
		}
	}.getOrNull()

	private suspend fun upscaleBitmapWithBandsIfNeeded(
		source: Bitmap,
		modelFile: File,
		accelerator: NeuralAccelerator,
		priority: UpscalePriority,
		ramResidency: NpuRamResidency,
		isWebtoon: Boolean,
		expectedScale: Int,
		priorityProvider: () -> UpscalePriority = { priority },
	): Bitmap? {
		val srcPixelsCount = source.width.toLong() * source.height.toLong()
		if (!isWebtoon || (source.height <= MAX_WEBTOON_HEIGHT && srcPixelsCount <= MAX_SOURCE_PIXELS)) {
			return runner.upscaleBitmap2x(
				source = source,
				modelFile = modelFile,
				accelerator = accelerator,
				priority = priority,
				ramResidency = ramResidency,
				expectedScale = expectedScale,
				priorityProvider = priorityProvider,
			)
		}
		// Slice tall Webtoon strips (>4096px) into overlapping horizontal bands so pixel pools never overflow or skip
		val dstW = source.width * 2
		val dstH = source.height * 2
		val assembled = try {
			Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
		} catch (_: OutOfMemoryError) {
			return null
		}
		val overlapOutPx = 16
		var bandY0 = 0
		val dstBandPixels = IntArray(dstW * WEBTOON_BAND_HEIGHT * 2)
		val overlapBandRow = IntArray(dstW)
		val prevRowPixels = IntArray(dstW)
		val curRowPixels = IntArray(dstW)
		try {
			while (bandY0 < source.height) {
				val bandEnd = (bandY0 + WEBTOON_BAND_HEIGHT).coerceAtMost(source.height)
				val sliceTop = (bandY0 - WEBTOON_BAND_OVERLAP).coerceAtLeast(0)
				val sliceBottom = (bandEnd + WEBTOON_BAND_OVERLAP).coerceAtMost(source.height)
				val sliceH = sliceBottom - sliceTop
				val bandSrc = Bitmap.createBitmap(source, 0, sliceTop, source.width, sliceH)
				var bandOut: Bitmap? = null
				try {
					bandOut = runner.upscaleBitmap2x(
						source = bandSrc,
						modelFile = modelFile,
						accelerator = accelerator,
						priority = priority,
						ramResidency = ramResidency,
						expectedScale = expectedScale,
						priorityProvider = priorityProvider,
					)
					val copySrcY = (bandY0 - sliceTop) * 2
					val copyH = (bandEnd - bandY0) * 2
					val dstY0 = bandY0 * 2
					if (bandY0 > 0) {
						val blendRows = overlapOutPx.coerceAtMost(copySrcY).coerceAtMost(dstY0)
						val denom = (blendRows + 1).toFloat()
						for (ry in 0 until blendRows) {
							val assembledY = dstY0 - blendRows + ry
							val bandY = copySrcY - blendRows + ry
							assembled.getPixels(prevRowPixels, 0, dstW, 0, assembledY, dstW, 1)
							bandOut.getPixels(overlapBandRow, 0, dstW, 0, bandY, dstW, 1)
							val wNew = (ry + 1) / denom
							val wOld = 1f - wNew
							for (x in 0 until dstW) {
								val oldPx = prevRowPixels[x]
								val newPx = overlapBandRow[x]
								val r = (((oldPx ushr 16) and 0xFF) * wOld + ((newPx ushr 16) and 0xFF) * wNew + 0.5f).toInt().coerceIn(0, 255)
								val g = (((oldPx ushr 8) and 0xFF) * wOld + ((newPx ushr 8) and 0xFF) * wNew + 0.5f).toInt().coerceIn(0, 255)
								val b = ((oldPx and 0xFF) * wOld + (newPx and 0xFF) * wNew + 0.5f).toInt().coerceIn(0, 255)
								curRowPixels[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
							}
							assembled.setPixels(curRowPixels, 0, dstW, 0, assembledY, dstW, 1)
						}
					}
					bandOut.getPixels(dstBandPixels, 0, dstW, 0, copySrcY, dstW, copyH)
					assembled.setPixels(dstBandPixels, 0, dstW, 0, dstY0, dstW, copyH)
				} finally {
					bandSrc.recycle()
					bandOut?.recycle()
				}
				bandY0 = bandEnd
			}
			return assembled
		} catch (t: Throwable) {
			assembled.recycle()
			throw t
		}
	}

	private fun isSafeDimensions(width: Int, height: Int, isWebtoon: Boolean): Boolean {
		if (width <= 0 || height <= 0) return false
		val pixelCount = width.toLong() * height.toLong()
		return if (isWebtoon) {
			width <= MAX_PAGED_WIDTH && height <= MAX_WEBTOON_STRIP_HEIGHT && pixelCount <= MAX_WEBTOON_STRIP_PIXELS
		} else {
			pixelCount <= MAX_SOURCE_PIXELS && width <= MAX_PAGED_WIDTH && height <= MAX_PAGED_HEIGHT
		}
	}

	private fun isBatterySaverOrLowRam(): Boolean {
		val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
		if (pm?.isPowerSaveMode == true) return true
		val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
		if (am.isLowRamDevice) return true
		val memInfo = ActivityManager.MemoryInfo()
		am.getMemoryInfo(memInfo)
		return memInfo.lowMemory || memInfo.availMem < MIN_FREE_RAM_BYTES
	}

	private fun trimCacheIfNeeded() {
		val allFiles = cacheDir.listFiles()?.filter { it.isFile } ?: return
		val staleTmpCutoff = System.currentTimeMillis() - 10 * 60 * 1000L
		val activeFiles = ArrayList<File>(allFiles.size)
		for (file in allFiles) {
			if (file.name.endsWith(".tmp") && file.lastModified() < staleTmpCutoff) {
				file.delete()
			} else {
				activeFiles += file
			}
		}
		var total = activeFiles.sumOf { it.length() }
		if (total > MAX_DISK_CACHE_BYTES) {
			val sorted = activeFiles.sortedBy { it.lastModified() }
			for (f in sorted) {
				if (total <= TARGET_AFTER_TRIM_BYTES) break
				val len = f.length()
				if (f.delete()) {
					total -= len
				}
			}
		}
		cachedSizeBytes.set(total)
		_cacheBytesFlow.value = total
	}

	private fun scaleCropBoundsForResult(
		rect: Rect?,
		sourceBounds: Size?,
		resultUri: Uri,
		policy: NpuHiResPolicy,
	): Rect? {
		if (rect == null) return null
		if (policy == NpuHiResPolicy.CLAMP_1000PX_RECONSTRUCT &&
			sourceBounds != null &&
			sourceBounds.width > HI_RES_CLAMP_WIDTH_PX
		) {
			val outBounds = readBoundsOnly(resultUri)
			if (outBounds != null && sourceBounds.height > 0) {
				val sx = outBounds.width.toDouble() / sourceBounds.width.toDouble()
				val sy = outBounds.height.toDouble() / sourceBounds.height.toDouble()
				return Rect(
					kotlin.math.round(rect.left * sx).toInt(),
					kotlin.math.round(rect.top * sy).toInt(),
					kotlin.math.round(rect.right * sx).toInt(),
					kotlin.math.round(rect.bottom * sy).toInt(),
				)
			}
		}
		return scaleBoundsBy2(rect)
	}

	private fun scaleBoundsBy2(rect: Rect?): Rect? = rect?.let {
		Rect(it.left * 2, it.top * 2, it.right * 2, it.bottom * 2)
	}

	private fun cacheKey(raw: String): String {
		val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
		return buildString(digest.size * 2) {
			for (b in digest) {
				append(((b.toInt() ushr 4) and 0xF).toString(16))
				append((b.toInt() and 0xF).toString(16))
			}
		}
	}

	companion object {
		private const val HI_RES_SKIP_WIDTH_PX = 1400
		private const val HI_RES_CLAMP_WIDTH_PX = 1000
		private const val MIN_VALID_CACHE_BYTES = 1_024L
		private const val MIN_FREE_RAM_BYTES = 500L * 1024L * 1024L
		private const val WEBP_LOSSY_QUALITY = 92
		private const val WEBP_LEGACY_QUALITY = 92
		private const val JPEG_FALLBACK_QUALITY = 92
		private const val WEBP_MAX_DIMENSION = 16_383
		private const val MAX_PAGED_WIDTH = 2200
		private const val MAX_PAGED_HEIGHT = 4096
		private const val MAX_WEBTOON_HEIGHT = 4096
		private const val MAX_WEBTOON_STRIP_HEIGHT = 16_384
		private const val WEBTOON_BAND_HEIGHT = 2048
		private const val WEBTOON_BAND_OVERLAP = 32
		private const val MAX_SOURCE_PIXELS = 4_800_000L
		private const val MAX_WEBTOON_STRIP_PIXELS = 24_000_000L
		private const val MAX_DISK_CACHE_BYTES = 250L * 1024L * 1024L
		private const val TARGET_AFTER_TRIM_BYTES = 180L * 1024L * 1024L
		private const val IDLE_SESSION_TIMEOUT_MS = 180_000L
	}
}
