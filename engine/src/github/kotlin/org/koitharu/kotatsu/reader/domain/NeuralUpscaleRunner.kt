package org.koitharu.kotatsu.reader.domain

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.providers.NNAPIFlags
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Process
import android.system.Os
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.min

/**
 * Hardware-accelerated super-resolution runner (GitHub flavor) supporting:
 * - `.onnx` models via ONNX Runtime (NNAPI FP16 NPU/GPU -> XNNPACK CPU)
 * - `.tflite` models via LiteRT (`Accelerator.NPU` / `GPU` FP16 / `CPU` XNNPACK, with 64-bit QNN/NPU guards)
 * - Reusable direct `ByteBuffer` & typed array scratch pools (zero per-tile heap churn)
 * - RAM-adaptive fixed tile sizes (`512x512` on >= 8 GB RAM, `256x256` on < 8 GB RAM) with feathered blending
 * - Live active hardware delegate telemetry via [activeDelegateLabel]
 */
@Singleton
class NeuralUpscaleRunner @Inject constructor(
	@ApplicationContext private val context: Context,
) {

	val isSupported: Boolean
		get() = true

	private val is64BitNpuSoC: Boolean by lazy {
		val is64 = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() && runCatching { Process.is64Bit() }.getOrDefault(true)
		val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.orEmpty().uppercase() else ""
		is64 && (
			soc.startsWith("SM8") ||
				soc.startsWith("SM7") ||
				soc.contains("TENSOR") ||
				soc.startsWith("MT68") ||
				soc.startsWith("MT69") ||
				soc.startsWith("S5E")
			)
	}

	private val initialIdleLabel: String by lazy {
		if (is64BitNpuSoC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MODEL.isNotBlank()) {
			"Idle • NPU Ready (${Build.SOC_MODEL})"
		} else {
			"Idle (Ready)"
		}
	}

	private val _activeDelegateLabel = MutableStateFlow(initialIdleLabel)
	val activeDelegateLabel: StateFlow<String> = _activeDelegateLabel.asStateFlow()

	@Volatile
	private var qnnEnvInitialized = false

	/**
	 * Configures Qualcomm Hexagon cDSP search paths (`ADSP_LIBRARY_PATH` / `LD_LIBRARY_PATH`) so
	 * `libQnnHtpV79Skel.so` / `libQnnHtp.so` extracted into `nativeLibraryDir` can be loaded on
	 * Snapdragon 8 Elite (`SM8750`) and other Snapdragon QNN devices.
	 */
	private fun ensureQnnRuntimeEnvironment() {
		if (qnnEnvInitialized) return
		val nativeDir = context.applicationInfo.nativeLibraryDir.orEmpty()
		if (nativeDir.isNotBlank()) {
			runCatching {
				Os.setenv(
					"ADSP_LIBRARY_PATH",
					"$nativeDir;/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp;/system/lib/rfsa/adsp;/dsp",
					true,
				)
			}
			runCatching {
				val existing = Os.getenv("LD_LIBRARY_PATH").orEmpty()
				val merged = if (existing.isBlank()) {
					"$nativeDir:/vendor/lib64:/system/lib64"
				} else if (nativeDir in existing) {
					existing
				} else {
					"$nativeDir:$existing"
				}
				Os.setenv("LD_LIBRARY_PATH", merged, true)
			}
		}
		qnnEnvInitialized = true
	}

	private val sessionMutex = Mutex()
	private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private var idleCloseJob: Job? = null
	private val activeVisibleWaiters = AtomicInteger(0)
	private val upscaleEpoch = AtomicInteger(0)

	// ONNX Runtime state
	private var cachedOrtEnv: OrtEnvironment? = null
	private var cachedOrtSession: OrtSession? = null
	private var cachedOrtUsingHw: Boolean = false

	// LiteRT state
	private var cachedLitertModel: CompiledModel? = null
	private var cachedLitertSpec: TfliteSpec? = null
	private var cachedLitertInputs: List<TensorBuffer>? = null
	private var cachedLitertOutputs: List<TensorBuffer>? = null

	// Shared session metadata
	private var cachedModelPath: String? = null
	private var cachedModelModified: Long = 0L
	private var cachedAccel: NeuralAccelerator? = null
	private val tfliteSpecCache = ConcurrentHashMap<String, TfliteSpec>()

	// Reusable scratch pool (guarded by sessionMutex)
	private var poolInputByteBuffer: ByteBuffer? = null
	private var poolInputFloatBuffer: FloatBuffer? = null
	private var poolInFloatArray: FloatArray? = null
	private var poolInByteArray: ByteArray? = null
	private var poolOutFloatArray: FloatArray? = null
	private var poolOutByteArray: ByteArray? = null

	// Thread-safe per-page pixel array pools (allocated outside sessionMutex for decode/extract overlap)
	private val srcPixelPool = NpuPixelBufferPool(maxEntries = 2, maxElements = 5_000_000)
	private val dstPixelPool = NpuPixelBufferPool(maxEntries = 2, maxElements = 20_000_000)

	private val deviceHasHighRam: Boolean by lazy {
		runCatching {
			val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching false
			if (am.isLowRamDevice) return@runCatching false
			val info = ActivityManager.MemoryInfo()
			am.getMemoryInfo(info)
			info.totalMem >= HIGH_RAM_THRESHOLD_BYTES
		}.getOrDefault(false)
	}

	private data class TfliteSpec(
		val isNchw: Boolean,
		val fixedH: Int,
		val fixedW: Int,
		val inDataType: DataType,
		val outDataType: DataType,
		val inScale: Float,
		val inZeroPoint: Int,
		val outScale: Float,
		val outZeroPoint: Int,
		val scaleFactor: Int,
		val hasDynamicShape: Boolean,
	)

	suspend fun upscaleBitmap2x(
		source: Bitmap,
		modelFile: File,
		accelerator: NeuralAccelerator,
		priority: UpscalePriority = UpscalePriority.VISIBLE_NOW,
		ramResidency: NpuRamResidency = NpuRamResidency.READER_OPEN,
	): Bitmap = withContext(Dispatchers.Default) {
		val argb = if (source.config == Bitmap.Config.ARGB_8888) {
			source
		} else {
			source.copy(Bitmap.Config.ARGB_8888, false)
		}
		val srcW = argb.width
		val srcH = argb.height
		val dstW = srcW * TARGET_SCALE
		val dstH = srcH * TARGET_SCALE
		val srcPixels = srcPixelPool.acquire(srcW * srcH)
		val outPixels = dstPixelPool.acquire(dstW * dstH)

		try {
			argb.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
			if (argb !== source) {
				argb.recycle()
			}

			val isTflite = modelFile.name.endsWith(".tflite", ignoreCase = true)
			val isVisible = priority == UpscalePriority.VISIBLE_NOW
			val expectedEpoch = upscaleEpoch.get()
			if (isVisible) {
				activeVisibleWaiters.incrementAndGet()
			}
			try {
				sessionMutex.withLock {
					coroutineContext.ensureActive()
					if (upscaleEpoch.get() != expectedEpoch) {
						throw CancellationException("NPU upscaling cancelled")
					}
					idleCloseJob?.cancel()
					try {
						if (isTflite) {
							runTflitePaged2x(
								srcPixels = srcPixels,
								srcW = srcW,
								srcH = srcH,
								dstW = dstW,
								dstH = dstH,
								outPixels = outPixels,
								modelFile = modelFile,
								accelerator = accelerator,
								priority = priority,
								expectedEpoch = expectedEpoch,
							)
						} else {
							runOnnxPaged2x(
								srcPixels = srcPixels,
								srcW = srcW,
								srcH = srcH,
								dstW = dstW,
								dstH = dstH,
								dstPixels = outPixels,
								modelFile = modelFile,
								accelerator = accelerator,
								priority = priority,
								expectedEpoch = expectedEpoch,
							)
						}
					} finally {
						scheduleIdleCloseLocked(ramResidency)
					}
				}
			} finally {
				if (isVisible) {
					activeVisibleWaiters.decrementAndGet()
				}
			}

			Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888).apply {
				setPixels(outPixels, 0, dstW, 0, 0, dstW, dstH)
			}
		} finally {
			srcPixelPool.release(srcPixels)
			dstPixelPool.release(outPixels)
		}
	}

	suspend fun onReaderOpened() {
		withContext(Dispatchers.IO) {
			sessionMutex.withLock {
				idleCloseJob?.cancel()
			}
		}
	}

	suspend fun onReaderClosed(ramResidency: NpuRamResidency) {
		when (ramResidency) {
			NpuRamResidency.READER_OPEN -> closeSession()
			NpuRamResidency.TTL_5_MIN -> withContext(Dispatchers.IO) {
				sessionMutex.withLock {
					if (hasLoadedSessionLocked()) {
						scheduleIdleCloseLocked(NpuRamResidency.TTL_5_MIN)
					}
				}
			}
			NpuRamResidency.PINNED -> withContext(Dispatchers.IO) {
				sessionMutex.withLock {
					idleCloseJob?.cancel()
				}
			}
		}
	}

	@Suppress("DEPRECATION")
	fun onTrimMemory(level: Int) {
		if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
			srcPixelPool.clear()
			dstPixelPool.clear()
			idleScope.launch {
				closeSession()
			}
		}
	}

	fun cancelAllUpscales() {
		upscaleEpoch.incrementAndGet()
	}

	suspend fun warmSession(modelFile: File, accelerator: NeuralAccelerator) {
		if (!modelFile.isFile) return
		withContext(Dispatchers.IO) {
			sessionMutex.withLock {
				coroutineContext.ensureActive()
				idleCloseJob?.cancel()
				if (modelFile.name.endsWith(".tflite", ignoreCase = true)) {
					getOrCreateLitertLocked(modelFile, accelerator)
				} else {
					val env = cachedOrtEnv ?: OrtEnvironment.getEnvironment().also { cachedOrtEnv = it }
					getOrCreateOrtSessionLocked(env, modelFile, accelerator, forceCpu = false)
				}
			}
		}
	}

	suspend fun closeSession() {
		withContext(Dispatchers.IO) {
			sessionMutex.withLock {
				idleCloseJob?.cancel()
				closeSessionLocked()
			}
		}
	}

	// --- ONNX Runtime Pipeline ---

	private suspend fun runOnnxPaged2x(
		srcPixels: IntArray,
		srcW: Int,
		srcH: Int,
		dstW: Int,
		dstH: Int,
		dstPixels: IntArray,
		modelFile: File,
		accelerator: NeuralAccelerator,
		priority: UpscalePriority,
		expectedEpoch: Int,
	) {
		val env = cachedOrtEnv ?: OrtEnvironment.getEnvironment().also { cachedOrtEnv = it }
		var session = getOrCreateOrtSessionLocked(env, modelFile, accelerator, forceCpu = false)
		var inputName = session.inputNames.firstOrNull() ?: "input"

		val desiredTile = preferredTileSize()
		val pad = DEFAULT_PAD
		val coreTile = (desiredTile - pad * 2).coerceAtLeast(128)
		val planeSize = desiredTile * desiredTile
		val floatBuf = obtainDirectFloatBuffer(planeSize * 3)
		val inArr = obtainInFloatArray(planeSize * 3)
		val shape = longArrayOf(1L, 3L, desiredTile.toLong(), desiredTile.toLong())

		val tilesX = (srcW + coreTile - 1) / coreTile
		val tilesY = (srcH + coreTile - 1) / coreTile

		for (ty in 0 until tilesY) {
			val y0 = ty * coreTile
			val ch = (srcH - y0).coerceAtMost(coreTile)
			for (tx in 0 until tilesX) {
				coroutineContext.ensureActive()
				if (upscaleEpoch.get() != expectedEpoch) {
					throw CancellationException("NPU upscaling cancelled")
				}
				if (priority == UpscalePriority.LOOKAHEAD && activeVisibleWaiters.get() > 0) {
					throw CancellationException("Yielding NPU to active visible page")
				}
				val x0 = tx * coreTile
				val cw = (srcW - x0).coerceAtMost(coreTile)

				if (isFlatTileRegion(srcPixels, srcW, srcH, x0, y0, cw, ch)) {
					val sample = srcPixels[(y0 + ch / 2) * srcW + (x0 + cw / 2)] or 0xFF000000.toInt()
					fillSolid2xTile(
						dstPixels = dstPixels,
						dstX0 = x0 * TARGET_SCALE,
						dstY0 = y0 * TARGET_SCALE,
						outTileW = cw * TARGET_SCALE,
						outTileH = ch * TARGET_SCALE,
						dstW = dstW,
						dstH = dstH,
						fillArgb = sample,
					)
					continue
				}

				// Populate fixed desiredTile x desiredTile NCHW planar RGB buffer (zero edge recompilation)
				floatBuf.clear()
				val byteBuf = poolInputByteBuffer
				val packedNative = byteBuf != null && NativeTileOps.packArgbToNchwFloat(
					srcPixels = srcPixels,
					srcW = srcW,
					srcH = srcH,
					x0 = x0,
					y0 = y0,
					pad = pad,
					tileSize = desiredTile,
					outDirectByteBuffer = byteBuf,
				)
				if (!packedNative) {
					var idx = 0
					val planeG = planeSize
					val planeB = planeSize * 2
					for (py in 0 until desiredTile) {
						val sy = reflectCoord(y0 - pad + py, srcH)
						val rowOffset = sy * srcW
						for (px in 0 until desiredTile) {
							val sx = reflectCoord(x0 - pad + px, srcW)
							val pixel = srcPixels[rowOffset + sx]
							inArr[idx] = ((pixel ushr 16) and 0xFF) * INV_255
							inArr[planeG + idx] = ((pixel ushr 8) and 0xFF) * INV_255
							inArr[planeB + idx] = (pixel and 0xFF) * INV_255
							idx++
						}
					}
					floatBuf.put(inArr, 0, planeSize * 3)
				} else {
					floatBuf.limit(planeSize * 3)
				}
				floatBuf.rewind()

				var tileDone = false
				var retriedCpu = false
				while (!tileDone) {
					val inputTensor = OnnxTensor.createTensor(env, floatBuf, shape)
					try {
						session.run(Collections.singletonMap(inputName, inputTensor)).use { results ->
							val outTensor = results.iterator().next().value as? OnnxTensor
								?: error("Model output is not an OnnxTensor")
							val outShape = outTensor.info.shape
							val outH = outShape.getOrNull(2)?.toInt() ?: (desiredTile * TARGET_SCALE)
							val outW = outShape.getOrNull(3)?.toInt() ?: (desiredTile * TARGET_SCALE)
							val modelScale = detectScale(desiredTile, outH)
							val cropX = ((desiredTile * modelScale - outW) / 2).coerceAtLeast(0)
							val cropY = ((desiredTile * modelScale - outH) / 2).coerceAtLeast(0)
							val coreStartX = (pad * modelScale - cropX).coerceAtLeast(0)
							val coreStartY = (pad * modelScale - cropY).coerceAtLeast(0)

							val outPlane = outW * outH
							val outFloat = obtainOutFloatArray(outPlane * 3)
							outTensor.floatBuffer.apply {
								rewind()
								get(outFloat, 0, outPlane * 3)
							}

							writeNchwTileIntoDestination(
								outFloat = outFloat,
								outW = outW,
								outH = outH,
								outPlane = outPlane,
								modelScale = modelScale,
								coreStartX = coreStartX,
								coreStartY = coreStartY,
								cw = cw,
								ch = ch,
								dstX0 = x0 * TARGET_SCALE,
								dstY0 = y0 * TARGET_SCALE,
								dstW = dstW,
								dstPixels = dstPixels,
							)
						}
						tileDone = true
					} catch (t: Throwable) {
						if (!retriedCpu && cachedOrtUsingHw) {
							retriedCpu = true
							closeSessionLocked()
							session = getOrCreateOrtSessionLocked(env, modelFile, accelerator, forceCpu = true)
							inputName = session.inputNames.firstOrNull() ?: "input"
							_activeDelegateLabel.value = "Active: CPU (XNNPACK • Fallback)"
							floatBuf.rewind()
						} else {
							throw t
						}
					} finally {
						runCatching { inputTensor.close() }
					}
				}
			}
		}
	}

	private fun getOrCreateOrtSessionLocked(
		env: OrtEnvironment,
		modelFile: File,
		accelerator: NeuralAccelerator,
		forceCpu: Boolean,
	): OrtSession {
		val mod = modelFile.lastModified()
		val existing = cachedOrtSession
		if (existing != null &&
			cachedModelPath == modelFile.absolutePath &&
			cachedModelModified == mod &&
			cachedAccel == accelerator &&
			(!forceCpu || !cachedOrtUsingHw)
		) {
			return existing
		}
		closeSessionLocked()

		val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
		val allowHw = !forceCpu && accelerator != NeuralAccelerator.CPU
		var usedHw = false
		var delegateText = "Active: CPU (XNNPACK)"

		val session = if (allowHw) {
			ensureQnnRuntimeEnvironment()
			val qnnAttempt = if (accelerator == NeuralAccelerator.NPU || accelerator == NeuralAccelerator.AUTO) {
				val htpLib = File(context.applicationInfo.nativeLibraryDir.orEmpty(), "libQnnHtp.so")
				if (htpLib.isFile) {
					val ctxCacheDir = File(context.cacheDir, "qnn_ctx_cache").apply { mkdirs() }
					val ctxFile = File(ctxCacheDir, "${modelFile.nameWithoutExtension}_${mod}_${preferredTileSize()}.onnx")
					val qnnProviderOpts = mapOf(
						"backend_path" to htpLib.absolutePath,
						"htp_performance_mode" to "burst",
						"htp_graph_finalization_optimization_mode" to "3",
						"enable_htp_fp16_precision" to "1",
					)
					val addQnnMethod = runCatching {
						OrtSession.SessionOptions::class.java.getMethod("addQnn", Map::class.java)
					}.getOrNull()
					fun createQnnSession(useContextBinary: Boolean): OrtSession? = runCatching {
						val opts = OrtSession.SessionOptions().apply {
							setIntraOpNumThreads(threads)
							setInterOpNumThreads(1)
							setMemoryPatternOptimization(true)
							addQnnMethod?.invoke(this, qnnProviderOpts) ?: error("addQnn unavailable")
							if (useContextBinary) {
								addConfigEntry("ep.context_enable", "1")
								addConfigEntry("ep.context_file_path", ctxFile.absolutePath)
							}
							addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
						}
						val targetModelPath = if (useContextBinary && ctxFile.isFile && ctxFile.length() > 1024L) {
							ctxFile.absolutePath
						} else {
							modelFile.absolutePath
						}
						usedHw = true
						val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MODEL.isNotBlank()) " ${Build.SOC_MODEL}" else ""
						delegateText = "Active: NPU (QNN HTP FP16$soc)"
						opts.use { env.createSession(targetModelPath, it) }
					}.getOrNull()

					createQnnSession(useContextBinary = true) ?: createQnnSession(useContextBinary = false)
				} else {
					null
				}
			} else {
				null
			}

			qnnAttempt ?: run {
				val nnapiAttempt = runCatching {
					val opts = OrtSession.SessionOptions().apply {
						setIntraOpNumThreads(threads)
						setInterOpNumThreads(1)
						setMemoryPatternOptimization(true)
						// Request FP16 NNAPI acceleration; keep CPU partition fallback active unless CPU-only fails
						val flags = EnumSet.of(NNAPIFlags.USE_FP16)
						addNnapi(flags)
						addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
					}
					usedHw = true
					delegateText = when (accelerator) {
						NeuralAccelerator.NPU, NeuralAccelerator.AUTO -> "Active: NPU/GPU (NNAPI FP16)"
						NeuralAccelerator.GPU -> "Active: GPU (NNAPI FP16)"
						NeuralAccelerator.CPU -> "Active: CPU (XNNPACK)"
					}
					opts.use { env.createSession(modelFile.absolutePath, it) }
				}
				nnapiAttempt.getOrElse {
					usedHw = false
					delegateText = "Active: CPU (XNNPACK • Fallback)"
					createOrtCpuSession(env, modelFile, threads)
				}
			}
		} else {
			createOrtCpuSession(env, modelFile, threads)
		}

		cachedOrtSession = session
		cachedOrtUsingHw = usedHw
		cachedModelPath = modelFile.absolutePath
		cachedModelModified = mod
		cachedAccel = accelerator
		_activeDelegateLabel.value = delegateText
		return session
	}

	private fun createOrtCpuSession(
		env: OrtEnvironment,
		modelFile: File,
		threads: Int,
	): OrtSession {
		val opts = OrtSession.SessionOptions().apply {
			setIntraOpNumThreads(threads)
			setInterOpNumThreads(1)
			setMemoryPatternOptimization(true)
			runCatching { addXnnpack(mapOf("intra_op_num_threads" to threads.toString())) }
		}
		return opts.use { env.createSession(modelFile.absolutePath, it) }
	}

	// --- LiteRT (.tflite) Pipeline (NPU -> GPU FP16 -> CPU XNNPACK) ---

	private suspend fun runTflitePaged2x(
		srcPixels: IntArray,
		srcW: Int,
		srcH: Int,
		dstW: Int,
		dstH: Int,
		outPixels: IntArray,
		modelFile: File,
		accelerator: NeuralAccelerator,
		priority: UpscalePriority,
		expectedEpoch: Int,
	) {
		val (compiled, spec, inBufs, outBufs) = getOrCreateLitertLocked(modelFile, accelerator)
		val inBuffer = inBufs.first()
		val outBuffer = outBufs.first()

		val tileH = spec.fixedH
		val tileW = spec.fixedW
		val pad = if (tileH <= 160) 16 else DEFAULT_PAD
		val coreW = (tileW - pad * 2).coerceAtLeast(32)
		val coreH = (tileH - pad * 2).coerceAtLeast(32)

		val inElements = tileH * tileW * 3
		val outH = tileH * spec.scaleFactor
		val outW = tileW * spec.scaleFactor
		val outElements = outH * outW * 3

		val isByteInput = spec.inDataType == DataType.UINT8 || spec.inDataType == DataType.INT8
		val isByteOutput = spec.outDataType == DataType.UINT8 || spec.outDataType == DataType.INT8
		val inFloatArr = if (!isByteInput) obtainInFloatArray(inElements) else null
		val inByteArr = if (isByteInput) obtainInByteArray(inElements) else null
		val inQuantLut = if (isByteInput) buildQuantLut(spec.inDataType, spec.inScale, spec.inZeroPoint) else null
		val outDequantLut = if (isByteOutput) buildDequantLut(spec.outDataType, spec.outScale, spec.outZeroPoint) else null

		val tilesX = (srcW + coreW - 1) / coreW
		val tilesY = (srcH + coreH - 1) / coreH

		for (ty in 0 until tilesY) {
			val y0 = ty * coreH
			val ch = (srcH - y0).coerceAtMost(coreH)
			for (tx in 0 until tilesX) {
				coroutineContext.ensureActive()
				if (upscaleEpoch.get() != expectedEpoch) {
					throw CancellationException("NPU upscaling cancelled")
				}
				if (priority == UpscalePriority.LOOKAHEAD && activeVisibleWaiters.get() > 0) {
					throw CancellationException("Yielding NPU to active visible page")
				}
				val x0 = tx * coreW
				val cw = (srcW - x0).coerceAtMost(coreW)

				if (isFlatTileRegion(srcPixels, srcW, srcH, x0, y0, cw, ch)) {
					val sample = srcPixels[(y0 + ch / 2) * srcW + (x0 + cw / 2)] or 0xFF000000.toInt()
					fillSolid2xTile(
						dstPixels = outPixels,
						dstX0 = x0 * TARGET_SCALE,
						dstY0 = y0 * TARGET_SCALE,
						outTileW = cw * TARGET_SCALE,
						outTileH = ch * TARGET_SCALE,
						dstW = dstW,
						dstH = dstH,
						fillArgb = sample,
					)
					continue
				}

				if (spec.isNchw) {
					val planeSize = tileH * tileW
					var idx = 0
					for (py in 0 until tileH) {
						val sy = reflectCoord(y0 - pad + py, srcH)
						val rowOff = sy * srcW
						for (px in 0 until tileW) {
							val sx = reflectCoord(x0 - pad + px, srcW)
							val pixel = srcPixels[rowOff + sx]
							val r = (pixel ushr 16) and 0xFF
							val g = (pixel ushr 8) and 0xFF
							val b = pixel and 0xFF
							if (inFloatArr != null) {
								inFloatArr[idx] = r * INV_255
								inFloatArr[planeSize + idx] = g * INV_255
								inFloatArr[planeSize * 2 + idx] = b * INV_255
							} else if (inByteArr != null && inQuantLut != null) {
								inByteArr[idx] = inQuantLut[r]
								inByteArr[planeSize + idx] = inQuantLut[g]
								inByteArr[planeSize * 2 + idx] = inQuantLut[b]
							}
							idx++
						}
					}
				} else {
					var idx = 0
					for (py in 0 until tileH) {
						val sy = reflectCoord(y0 - pad + py, srcH)
						val rowOff = sy * srcW
						for (px in 0 until tileW) {
							val sx = reflectCoord(x0 - pad + px, srcW)
							val pixel = srcPixels[rowOff + sx]
							val r = (pixel ushr 16) and 0xFF
							val g = (pixel ushr 8) and 0xFF
							val b = pixel and 0xFF
							if (inFloatArr != null) {
								inFloatArr[idx++] = r * INV_255
								inFloatArr[idx++] = g * INV_255
								inFloatArr[idx++] = b * INV_255
							} else if (inByteArr != null && inQuantLut != null) {
								inByteArr[idx++] = inQuantLut[r]
								inByteArr[idx++] = inQuantLut[g]
								inByteArr[idx++] = inQuantLut[b]
							}
						}
					}
				}

				if (inFloatArr != null) {
					inBuffer.writeFloat(inFloatArr)
				} else if (inByteArr != null) {
					inBuffer.writeInt8(inByteArr)
				}

				compiled.run(inBufs, outBufs)

				val outFloat: FloatArray?
				val outBytes: ByteArray?
				if (isByteOutput) {
					outFloat = null
					outBytes = outBuffer.readInt8()
				} else {
					outBytes = null
					outFloat = outBuffer.readFloat()
				}

				if (spec.isNchw) {
					val resolvedNchwFloat = if (outFloat != null && outFloat.size >= outElements) {
						outFloat
					} else {
						val converted = obtainOutFloatArray(outElements)
						if (outFloat != null) {
							val count = min(outFloat.size, converted.size)
							System.arraycopy(outFloat, 0, converted, 0, count)
						} else if (outBytes != null && outDequantLut != null) {
							val count = min(outBytes.size, converted.size)
							for (k in 0 until count) {
								converted[k] = outDequantLut[outBytes[k].toInt() and 0xFF]
							}
						}
						converted
					}
					writeNchwTileIntoDestination(
						outFloat = resolvedNchwFloat,
						outW = outW,
						outH = outH,
						outPlane = outW * outH,
						modelScale = spec.scaleFactor,
						coreStartX = pad * spec.scaleFactor,
						coreStartY = pad * spec.scaleFactor,
						cw = cw,
						ch = ch,
						dstX0 = x0 * TARGET_SCALE,
						dstY0 = y0 * TARGET_SCALE,
						dstW = dstW,
						dstPixels = outPixels,
					)
				} else {
					writeNhwcTileIntoDestination(
						outFloat = outFloat,
						outBytes = outBytes,
						outDequantLut = outDequantLut,
						outW = outW,
						outH = outH,
						modelScale = spec.scaleFactor,
						coreStartX = pad * spec.scaleFactor,
						coreStartY = pad * spec.scaleFactor,
						cw = cw,
						ch = ch,
						dstX0 = x0 * TARGET_SCALE,
						dstY0 = y0 * TARGET_SCALE,
						dstW = dstW,
						dstH = dstH,
						dstPixels = outPixels,
					)
				}
			}
		}
	}

	private data class LitertBundle(
		val model: CompiledModel,
		val spec: TfliteSpec,
		val inputs: List<TensorBuffer>,
		val outputs: List<TensorBuffer>,
	)

	private fun getOrCreateLitertLocked(
		modelFile: File,
		accelerator: NeuralAccelerator,
	): LitertBundle {
		val mod = modelFile.lastModified()
		val existingModel = cachedLitertModel
		val existingSpec = cachedLitertSpec
		val existingIn = cachedLitertInputs
		val existingOut = cachedLitertOutputs
		if (existingModel != null &&
			existingSpec != null &&
			existingIn != null &&
			existingOut != null &&
			cachedModelPath == modelFile.absolutePath &&
			cachedModelModified == mod &&
			cachedAccel == accelerator
		) {
			return LitertBundle(existingModel, existingSpec, existingIn, existingOut)
		}
		closeSessionLocked()

		val spec = inspectTfliteSpec(modelFile)
		val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() && Process.is64Bit()
		ensureQnnRuntimeEnvironment()

		val candidates = when (accelerator) {
			NeuralAccelerator.AUTO -> listOfNotNull(
				Accelerator.NPU.takeIf { is64Bit },
				Accelerator.GPU,
				Accelerator.CPU,
			)
			NeuralAccelerator.NPU -> listOfNotNull(
				Accelerator.NPU.takeIf { is64Bit },
				Accelerator.GPU,
				Accelerator.CPU,
			)
			NeuralAccelerator.GPU -> listOf(Accelerator.GPU, Accelerator.CPU)
			NeuralAccelerator.CPU -> listOf(Accelerator.CPU)
		}

		var compiled: CompiledModel? = null
		var activeLabel = "Active: CPU (XNNPACK)"
		var lastError: Throwable? = null

		fun tryCreateLitert(opts: CompiledModel.Options): Result<Triple<CompiledModel, List<TensorBuffer>, List<TensorBuffer>>> =
			runCatching {
				val model = CompiledModel.create(modelFile.absolutePath, opts)
				if (spec.hasDynamicShape) {
					val targetShape = if (spec.isNchw) {
						intArrayOf(1, 3, spec.fixedH, spec.fixedW)
					} else {
						intArrayOf(1, spec.fixedH, spec.fixedW, 3)
					}
					runCatching { model.resizeInputTensor(0.toString(), targetShape) }
				}
				val inBufs = model.createInputBuffers()
				val outBufs = model.createOutputBuffers()
				Triple(model, inBufs, outBufs)
			}

		for ((idx, candidate) in candidates.withIndex()) {
			val attempt = when (candidate) {
				Accelerator.NPU -> {
					val burstOpts = CompiledModel.Options(Accelerator.NPU).apply {
						qualcommOptions = CompiledModel.QualcommOptions(
							htpPerformanceMode = CompiledModel.QualcommOptions.HtpPerformanceMode.BURST,
							useConvHmx = true,
							useFoldRelu = true,
						)
					}
					val burstResult = tryCreateLitert(burstOpts)
					if (burstResult.isSuccess) {
						burstResult
					} else {
						// Retry with default NPU options in case a specific model op rejects HMX/BURST
						tryCreateLitert(CompiledModel.Options(Accelerator.NPU))
					}
				}
				Accelerator.GPU -> {
					val gpuOpts = CompiledModel.Options(Accelerator.GPU).apply {
						gpuOptions = CompiledModel.GpuOptions(
							precision = CompiledModel.GpuOptions.Precision.FP16,
						)
					}
					tryCreateLitert(gpuOpts)
				}
				else -> tryCreateLitert(CompiledModel.Options(Accelerator.CPU))
			}
			if (attempt.isSuccess) {
				val (m, inB, outB) = attempt.getOrThrow()
				compiled = m
				cachedLitertInputs = inB
				cachedLitertOutputs = outB
				val fallbackTag = if (idx > 0 && accelerator != NeuralAccelerator.AUTO) " • Fallback" else ""
				activeLabel = when (candidate) {
					Accelerator.NPU -> {
						val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MODEL.isNotBlank()) {
							" ${Build.SOC_MODEL}"
						} else {
							""
						}
						"Active: NPU (QNN/LiteRT$soc)$fallbackTag"
					}
					Accelerator.GPU -> "Active: GPU (LiteRT FP16)$fallbackTag"
					else -> "Active: CPU (LiteRT XNNPACK)$fallbackTag"
				}
				break
			} else {
				lastError = attempt.exceptionOrNull()
			}
		}

		val readyModel = compiled ?: throw (lastError ?: IllegalStateException("Unable to initialize LiteRT model"))
		val readyIn = cachedLitertInputs ?: error("LiteRT input buffers unavailable")
		val readyOut = cachedLitertOutputs ?: error("LiteRT output buffers unavailable")

		cachedLitertModel = readyModel
		cachedLitertSpec = spec
		cachedModelPath = modelFile.absolutePath
		cachedModelModified = mod
		cachedAccel = accelerator
		_activeDelegateLabel.value = activeLabel
		return LitertBundle(readyModel, spec, readyIn, readyOut)
	}

	private fun inspectTfliteSpec(modelFile: File): TfliteSpec {
		val cacheKey = "${modelFile.absolutePath}|${modelFile.lastModified()}"
		tfliteSpecCache[cacheKey]?.let { return it }
		val opts = Interpreter.Options().setNumThreads(1).setUseXNNPACK(false)
		val interp = Interpreter(modelFile, opts)
		try {
			val inTensor = interp.getInputTensor(0)
			val outTensor = interp.getOutputTensor(0)
			val inShape = inTensor.shape()
			val outShape = outTensor.shape()
			val isNchw = inShape.size == 4 && inShape[1] == 3 && inShape[3] != 3
			val rawH = if (isNchw) inShape.getOrElse(2) { -1 } else inShape.getOrElse(1) { -1 }
			val rawW = if (isNchw) inShape.getOrElse(3) { -1 } else inShape.getOrElse(2) { -1 }
			val sig = inTensor.shapeSignature()
			val dynamic = rawH <= 0 || rawW <= 0 || sig.any { it <= 0 }
			val preferred = preferredTileSize()
			val fixedH = if (rawH > 16 && !dynamic) rawH else preferred
			val fixedW = if (rawW > 16 && !dynamic) rawW else preferred
			val rawOutH = if (isNchw) outShape.getOrElse(2) { fixedH * 2 } else outShape.getOrElse(1) { fixedH * 2 }
			val scale = if (rawOutH > 0 && rawH > 0) detectScale(rawH, rawOutH) else 2
			val inQ = inTensor.quantizationParams()
			val outQ = outTensor.quantizationParams()
			return TfliteSpec(
				isNchw = isNchw,
				fixedH = fixedH,
				fixedW = fixedW,
				inDataType = inTensor.dataType(),
				outDataType = outTensor.dataType(),
				inScale = inQ.scale,
				inZeroPoint = inQ.zeroPoint,
				outScale = outQ.scale,
				outZeroPoint = outQ.zeroPoint,
				scaleFactor = scale.coerceIn(2, 4),
				hasDynamicShape = dynamic,
			).also { tfliteSpecCache[cacheKey] = it }
		} finally {
			runCatching { interp.close() }
		}
	}

	private fun closeSessionLocked() {
		runCatching { cachedOrtSession?.close() }
		cachedOrtSession = null
		cachedOrtUsingHw = false

		cachedLitertInputs?.forEach { runCatching { it.close() } }
		cachedLitertOutputs?.forEach { runCatching { it.close() } }
		runCatching { cachedLitertModel?.close() }
		cachedLitertInputs = null
		cachedLitertOutputs = null
		cachedLitertModel = null
		cachedLitertSpec = null

		cachedModelPath = null
		cachedModelModified = 0L
		cachedAccel = null

		poolInputFloatBuffer = null
		poolInputByteBuffer = null
		poolInFloatArray = null
		poolInByteArray = null
		poolOutFloatArray = null
		poolOutByteArray = null
		srcPixelPool.clear()
		dstPixelPool.clear()
	}

	private fun hasLoadedSessionLocked(): Boolean =
		cachedOrtSession != null || cachedLitertModel != null

	private fun scheduleIdleCloseLocked(ramResidency: NpuRamResidency) {
		idleCloseJob?.cancel()
		val delayMs = when (ramResidency) {
			NpuRamResidency.PINNED -> return
			NpuRamResidency.TTL_5_MIN -> TTL_5_MIN_SESSION_CLOSE_MS
			NpuRamResidency.READER_OPEN -> IDLE_SESSION_CLOSE_MS
		}
		idleCloseJob = idleScope.launch {
			delay(delayMs)
			sessionMutex.withLock {
				closeSessionLocked()
			}
		}
	}

	private fun isFlatTileRegion(
		srcPixels: IntArray,
		srcW: Int,
		srcH: Int,
		x0: Int,
		y0: Int,
		cw: Int,
		ch: Int,
	): Boolean {
		val minX = (x0 - FLAT_TILE_MARGIN_PX).coerceAtLeast(0)
		val maxX = (x0 + cw + FLAT_TILE_MARGIN_PX).coerceAtMost(srcW)
		val minY = (y0 - FLAT_TILE_MARGIN_PX).coerceAtLeast(0)
		val maxY = (y0 + ch + FLAT_TILE_MARGIN_PX).coerceAtMost(srcH)
		var minLuma = 255
		var maxLuma = 0
		var minR = 255
		var maxR = 0
		var minG = 255
		var maxG = 0
		var minB = 255
		var maxB = 0
		for (py in minY until maxY) {
			val rowOffset = py * srcW
			var px = minX + (py and 3)
			while (px < maxX) {
				val p = srcPixels[rowOffset + px]
				val r = (p ushr 16) and 0xFF
				val g = (p ushr 8) and 0xFF
				val b = p and 0xFF
				val luma = (r * 77 + g * 150 + b * 29) ushr 8
				if (luma < minLuma) minLuma = luma
				if (luma > maxLuma) maxLuma = luma
				if (r < minR) minR = r
				if (r > maxR) maxR = r
				if (g < minG) minG = g
				if (g > maxG) maxG = g
				if (b < minB) minB = b
				if (b > maxB) maxB = b
				if ((maxLuma - minLuma) > FLAT_TILE_LUMA_THRESHOLD ||
					(maxR - minR) > FLAT_TILE_LUMA_THRESHOLD ||
					(maxG - minG) > FLAT_TILE_LUMA_THRESHOLD ||
					(maxB - minB) > FLAT_TILE_LUMA_THRESHOLD
				) {
					return false
				}
				px += 4
			}
		}
		return true
	}

	private fun fillSolid2xTile(
		dstPixels: IntArray,
		dstX0: Int,
		dstY0: Int,
		outTileW: Int,
		outTileH: Int,
		dstW: Int,
		dstH: Int,
		fillArgb: Int,
	) {
		val maxOy = min(outTileH, dstH - dstY0)
		val maxOx = min(outTileW, dstW - dstX0)
		if (maxOy <= 0 || maxOx <= 0) return
		for (oy in 0 until maxOy) {
			val dstRow = (dstY0 + oy) * dstW + dstX0
			dstPixels.fill(fillArgb, dstRow, dstRow + maxOx)
		}
	}

	// --- Reusable Direct & Typed Buffer Pool ---

	private fun preferredTileSize(): Int =
		if (deviceHasHighRam) HIGH_RAM_TILE_SIZE else LOW_RAM_TILE_SIZE

	private fun obtainDirectFloatBuffer(floatCount: Int): FloatBuffer {
		val neededBytes = floatCount * 4
		val existingByteBuf = poolInputByteBuffer
		val existingFloatBuf = poolInputFloatBuffer
		if (existingByteBuf != null && existingFloatBuf != null && existingByteBuf.capacity() >= neededBytes) {
			existingFloatBuf.clear()
			return existingFloatBuf
		}
		val byteBuf = ByteBuffer.allocateDirect(neededBytes).order(ByteOrder.nativeOrder())
		val fBuf = byteBuf.asFloatBuffer()
		poolInputByteBuffer = byteBuf
		poolInputFloatBuffer = fBuf
		return fBuf
	}

	private fun obtainInFloatArray(size: Int): FloatArray {
		val cur = poolInFloatArray
		if (cur != null && cur.size == size) return cur
		return FloatArray(size).also { poolInFloatArray = it }
	}

	private fun obtainInByteArray(size: Int): ByteArray {
		val cur = poolInByteArray
		if (cur != null && cur.size == size) return cur
		return ByteArray(size).also { poolInByteArray = it }
	}

	private fun obtainOutFloatArray(minSize: Int): FloatArray {
		val cur = poolOutFloatArray
		if (cur != null && cur.size >= minSize) return cur
		return FloatArray(minSize).also { poolOutFloatArray = it }
	}

	private fun buildQuantLut(type: DataType, scale: Float, zeroPoint: Int): ByteArray =
		buildQuantLutCompat(isSignedInt8 = type == DataType.INT8, scale = scale, zeroPoint = zeroPoint)

	private fun buildDequantLut(type: DataType, scale: Float, zeroPoint: Int): FloatArray =
		buildDequantLutCompat(isSignedInt8 = type == DataType.INT8, scale = scale, zeroPoint = zeroPoint)

	private fun writeNchwTileIntoDestination(
		outFloat: FloatArray,
		outW: Int,
		outH: Int,
		outPlane: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstPixels: IntArray,
	) {
		if (NativeTileOps.unpackNchwFloatToArgb(
				outFloat = outFloat,
				outW = outW,
				outH = outH,
				outPlane = outPlane,
				modelScale = modelScale,
				coreStartX = coreStartX,
				coreStartY = coreStartY,
				cw = cw,
				ch = ch,
				dstX0 = dstX0,
				dstY0 = dstY0,
				dstW = dstW,
				targetScale = TARGET_SCALE,
				dstPixels = dstPixels,
			)
		) {
			return
		}
		val outTileW = cw * TARGET_SCALE
		val outTileH = ch * TARGET_SCALE
		val planeG = outPlane
		val planeB = outPlane * 2

		when (modelScale) {
			2 -> {
				for (oy in 0 until outTileH) {
					val sy = (coreStartY + oy).coerceIn(0, outH - 1)
					val outRow = sy * outW
					val dstRow = (dstY0 + oy) * dstW + dstX0
					for (ox in 0 until outTileW) {
						val sx = (coreStartX + ox).coerceIn(0, outW - 1)
						val idx = outRow + sx
						val r = (outFloat[idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
						val g = (outFloat[planeG + idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
						val b = (outFloat[planeB + idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
						dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
					}
				}
			}

			4 -> {
				for (oy in 0 until outTileH) {
					val sy0 = (coreStartY + oy * 2).coerceIn(0, outH - 1)
					val sy1 = (sy0 + 1).coerceIn(0, outH - 1)
					val dstRow = (dstY0 + oy) * dstW + dstX0
					for (ox in 0 until outTileW) {
						val sx0 = (coreStartX + ox * 2).coerceIn(0, outW - 1)
						val sx1 = (sx0 + 1).coerceIn(0, outW - 1)
						val i00 = sy0 * outW + sx0
						val i01 = sy0 * outW + sx1
						val i10 = sy1 * outW + sx0
						val i11 = sy1 * outW + sx1

						val r = ((outFloat[i00] + outFloat[i01] + outFloat[i10] + outFloat[i11]) * 63.75f + 0.5f)
							.toInt().coerceIn(0, 255)
						val g = ((outFloat[planeG + i00] + outFloat[planeG + i01] + outFloat[planeG + i10] + outFloat[planeG + i11]) * 63.75f + 0.5f)
							.toInt().coerceIn(0, 255)
						val b = ((outFloat[planeB + i00] + outFloat[planeB + i01] + outFloat[planeB + i10] + outFloat[planeB + i11]) * 63.75f + 0.5f)
							.toInt().coerceIn(0, 255)
						dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
					}
				}
			}

			else -> {
				for (oy in 0 until outTileH) {
					val sy = (coreStartY + oy / TARGET_SCALE).coerceIn(0, outH - 1)
					val outRow = sy * outW
					val dstRow = (dstY0 + oy) * dstW + dstX0
					for (ox in 0 until outTileW) {
						val sx = (coreStartX + ox / TARGET_SCALE).coerceIn(0, outW - 1)
						val idx = outRow + sx
						val r = (outFloat[idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
						val g = (outFloat[planeG + idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
						val b = (outFloat[planeB + idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
						dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
					}
				}
			}
		}
	}

	private fun writeNhwcTileIntoDestination(
		outFloat: FloatArray?,
		outBytes: ByteArray?,
		outDequantLut: FloatArray?,
		outW: Int,
		outH: Int,
		modelScale: Int,
		coreStartX: Int,
		coreStartY: Int,
		cw: Int,
		ch: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		dstH: Int,
		dstPixels: IntArray,
	) {
		if (outFloat != null &&
			NativeTileOps.unpackNhwcFloatToArgb(
				outFloat = outFloat,
				outW = outW,
				outH = outH,
				modelScale = modelScale,
				coreStartX = coreStartX,
				coreStartY = coreStartY,
				cw = cw,
				ch = ch,
				dstX0 = dstX0,
				dstY0 = dstY0,
				dstW = dstW,
				dstH = dstH,
				targetScale = TARGET_SCALE,
				dstPixels = dstPixels,
			)
		) {
			return
		}
		writeNhwcTileCompat(
			outFloat = outFloat,
			outBytes = outBytes,
			outDequantLut = outDequantLut,
			outW = outW,
			outH = outH,
			modelScale = modelScale,
			coreStartX = coreStartX,
			coreStartY = coreStartY,
			cw = cw,
			ch = ch,
			dstX0 = dstX0,
			dstY0 = dstY0,
			dstW = dstW,
			dstH = dstH,
			targetScale = TARGET_SCALE,
			dstPixels = dstPixels,
		)
	}

	private fun detectScale(inH: Int, outH: Int): Int {
		val approx = (outH + inH / 2) / inH
		return when {
			approx >= 3 -> 4
			approx >= 2 -> 2
			else -> 1
		}
	}

	private fun reflectCoord(coord: Int, size: Int): Int {
		if (size <= 1) return 0
		var c = coord
		if (c < 0) c = -c
		if (c >= size) c = (2 * size - 2 - c).coerceIn(0, size - 1)
		return c.coerceIn(0, size - 1)
	}

	companion object {
		const val FLAT_TILE_LUMA_THRESHOLD = 6
		private const val FLAT_TILE_MARGIN_PX = 8
		private const val HIGH_RAM_TILE_SIZE = 512
		private const val LOW_RAM_TILE_SIZE = 256
		private const val HIGH_RAM_THRESHOLD_BYTES = 7_500L * 1024L * 1024L
		private const val DEFAULT_PAD = 16
		private const val TARGET_SCALE = 2
		private const val INV_255 = 1f / 255f
		private const val IDLE_SESSION_CLOSE_MS = 180_000L
		private const val TTL_5_MIN_SESSION_CLOSE_MS = 300_000L

		/**
		 * Builds a 256-entry input quantization LUT mapping `[0..255]` pixel channels to UINT8/INT8 bytes.
		 */
		fun buildQuantLutCompat(isSignedInt8: Boolean, scale: Float, zeroPoint: Int): ByteArray {
			val lut = ByteArray(256)
			for (c in 0 until 256) {
				val norm = c * INV_255
				val q = if (scale > 0f) kotlin.math.round(norm / scale).toInt() + zeroPoint else c
				lut[c] = if (isSignedInt8) q.coerceIn(-128, 127).toByte() else q.coerceIn(0, 255).toByte()
			}
			return lut
		}

		/**
		 * Builds a 256-entry output dequantization LUT mapping unsigned byte indices `[0..255]` to normalized floats.
		 */
		fun buildDequantLutCompat(isSignedInt8: Boolean, scale: Float, zeroPoint: Int): FloatArray {
			val lut = FloatArray(256)
			for (raw in 0 until 256) {
				val signed = if (isSignedInt8) raw.toByte().toInt() else raw
				lut[raw] = if (scale > 0f) (signed - zeroPoint) * scale else signed * INV_255
			}
			return lut
		}

		/**
		 * Pure Kotlin NHWC tile writer with 2x2 box-averaging when downsampling 4x models to 2x.
		 */
		fun writeNhwcTileCompat(
			outFloat: FloatArray?,
			outBytes: ByteArray?,
			outDequantLut: FloatArray?,
			outW: Int,
			outH: Int,
			modelScale: Int,
			coreStartX: Int,
			coreStartY: Int,
			cw: Int,
			ch: Int,
			dstX0: Int,
			dstY0: Int,
			dstW: Int,
			dstH: Int,
			targetScale: Int,
			dstPixels: IntArray,
		) {
			val outTileW = min(cw * targetScale, dstW - dstX0)
			val outTileH = min(ch * targetScale, dstH - dstY0)
			if (outTileW <= 0 || outTileH <= 0) return

			if (modelScale == 4) {
				for (oy in 0 until outTileH) {
					val sy0 = (coreStartY + oy * 2).coerceIn(0, outH - 1)
					val sy1 = (sy0 + 1).coerceIn(0, outH - 1)
					val row0 = sy0 * outW
					val row1 = sy1 * outW
					val dstRow = (dstY0 + oy) * dstW + dstX0
					for (ox in 0 until outTileW) {
						val sx0 = (coreStartX + ox * 2).coerceIn(0, outW - 1)
						val sx1 = (sx0 + 1).coerceIn(0, outW - 1)
						val b00 = (row0 + sx0) * 3
						val b01 = (row0 + sx1) * 3
						val b10 = (row1 + sx0) * 3
						val b11 = (row1 + sx1) * 3
						val r: Int
						val g: Int
						val b: Int
						if (outFloat != null) {
							r = ((outFloat[b00] + outFloat[b01] + outFloat[b10] + outFloat[b11]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
							g = ((outFloat[b00 + 1] + outFloat[b01 + 1] + outFloat[b10 + 1] + outFloat[b11 + 1]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
							b = ((outFloat[b00 + 2] + outFloat[b01 + 2] + outFloat[b10 + 2] + outFloat[b11 + 2]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
						} else {
							val bArr = outBytes!!
							val lut = outDequantLut!!
							val rAvg = lut[bArr[b00].toInt() and 0xFF] + lut[bArr[b01].toInt() and 0xFF] + lut[bArr[b10].toInt() and 0xFF] + lut[bArr[b11].toInt() and 0xFF]
							val gAvg = lut[bArr[b00 + 1].toInt() and 0xFF] + lut[bArr[b01 + 1].toInt() and 0xFF] + lut[bArr[b10 + 1].toInt() and 0xFF] + lut[bArr[b11 + 1].toInt() and 0xFF]
							val bAvg = lut[bArr[b00 + 2].toInt() and 0xFF] + lut[bArr[b01 + 2].toInt() and 0xFF] + lut[bArr[b10 + 2].toInt() and 0xFF] + lut[bArr[b11 + 2].toInt() and 0xFF]
							r = (rAvg * 63.75f + 0.5f).toInt().coerceIn(0, 255)
							g = (gAvg * 63.75f + 0.5f).toInt().coerceIn(0, 255)
							b = (bAvg * 63.75f + 0.5f).toInt().coerceIn(0, 255)
						}
						dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
					}
				}
			} else {
				for (oy in 0 until outTileH) {
					val sy = (coreStartY + oy).coerceIn(0, outH - 1)
					val rowOffset = sy * outW
					val dstRow = (dstY0 + oy) * dstW + dstX0
					for (ox in 0 until outTileW) {
						val sx = (coreStartX + ox).coerceIn(0, outW - 1)
						val base = (rowOffset + sx) * 3
						val r: Int
						val g: Int
						val b: Int
						if (outFloat != null) {
							r = (outFloat[base] * 255f + 0.5f).toInt().coerceIn(0, 255)
							g = (outFloat[base + 1] * 255f + 0.5f).toInt().coerceIn(0, 255)
							b = (outFloat[base + 2] * 255f + 0.5f).toInt().coerceIn(0, 255)
						} else {
							val bArr = outBytes!!
							val lut = outDequantLut!!
							r = (lut[bArr[base].toInt() and 0xFF] * 255f + 0.5f).toInt().coerceIn(0, 255)
							g = (lut[bArr[base + 1].toInt() and 0xFF] * 255f + 0.5f).toInt().coerceIn(0, 255)
							b = (lut[bArr[base + 2].toInt() and 0xFF] * 255f + 0.5f).toInt().coerceIn(0, 255)
						}
						dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
					}
				}
			}
		}

		/**
		 * Pure Kotlin 4-pixel-stride uniformity detector usable without Android Bitmap dependencies.
		 */
		fun isFlatTilePixels(tilePixels: IntArray, maxDelta: Int = FLAT_TILE_LUMA_THRESHOLD): Boolean {
			if (tilePixels.isEmpty()) return true
			var minLuma = 255
			var maxLuma = 0
			var minR = 255
			var maxR = 0
			var minG = 255
			var maxG = 0
			var minB = 255
			var maxB = 0
			var idx = 0
			while (idx < tilePixels.size) {
				val p = tilePixels[idx]
				val r = (p ushr 16) and 0xFF
				val g = (p ushr 8) and 0xFF
				val b = p and 0xFF
				val luma = (r * 77 + g * 150 + b * 29) ushr 8
				if (luma < minLuma) minLuma = luma
				if (luma > maxLuma) maxLuma = luma
				if (r < minR) minR = r
				if (r > maxR) maxR = r
				if (g < minG) minG = g
				if (g > maxG) maxG = g
				if (b < minB) minB = b
				if (b > maxB) maxB = b
				if ((maxLuma - minLuma) > maxDelta ||
					(maxR - minR) > maxDelta ||
					(maxG - minG) > maxDelta ||
					(maxB - minB) > maxDelta
				) {
					return false
				}
				idx += 4
			}
			return true
		}
	}
}
