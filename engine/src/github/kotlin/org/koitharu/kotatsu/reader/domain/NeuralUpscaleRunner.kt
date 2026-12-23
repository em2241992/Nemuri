package org.koitharu.kotatsu.reader.domain

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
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
import java.nio.ShortBuffer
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
	private var cachedOrtTileSize: Int = 0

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
	private var poolInputShortByteBuffer: ByteBuffer? = null
	private var poolInputShortBuffer: ShortBuffer? = null
	private var poolInFloatArray: FloatArray? = null
	private var poolInShortArray: ShortArray? = null
	private var poolInByteArray: ByteArray? = null
	private var poolOutFloatArray: FloatArray? = null
	private var poolOutShortArray: ShortArray? = null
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
		expectedScale: Int = 2,
		priorityProvider: () -> UpscalePriority = { priority },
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

		try {
			val isTflite = modelFile.name.endsWith(".tflite", ignoreCase = true)
			val isVisible = priorityProvider() == UpscalePriority.VISIBLE_NOW || priority == UpscalePriority.VISIBLE_NOW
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
					val srcPixels = srcPixelPool.acquire(srcW * srcH)
					val outPixels = dstPixelPool.acquire(dstW * dstH)
					try {
						argb.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
						if (argb !== source && !argb.isRecycled) {
							argb.recycle()
						}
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
								priorityProvider = priorityProvider,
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
								expectedScale = expectedScale,
								priorityProvider = priorityProvider,
							)
						}
						Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888).apply {
							setPixels(outPixels, 0, dstW, 0, 0, dstW, dstH)
						}
					} finally {
						srcPixelPool.release(srcPixels)
						dstPixelPool.release(outPixels)
						scheduleIdleCloseLocked(ramResidency)
					}
				}
			} finally {
				if (isVisible) {
					activeVisibleWaiters.decrementAndGet()
				}
			}
		} finally {
			if (argb !== source && !argb.isRecycled) {
				argb.recycle()
			}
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
		val isRealMemoryPressure = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
			level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
			level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
		if (isRealMemoryPressure) {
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

	suspend fun warmSession(
		modelFile: File,
		accelerator: NeuralAccelerator,
		expectedScale: Int = 2,
	) {
		if (!modelFile.isFile) return
		withContext(Dispatchers.IO) {
			sessionMutex.withLock {
				coroutineContext.ensureActive()
				idleCloseJob?.cancel()
				if (modelFile.name.endsWith(".tflite", ignoreCase = true)) {
					getOrCreateLitertLocked(modelFile, accelerator)
				} else {
					val env = cachedOrtEnv ?: OrtEnvironment.getEnvironment().also { cachedOrtEnv = it }
					val scaleHint = inferOnnxScale(null, modelFile, expectedScale)
					getOrCreateOrtSessionLocked(
						env = env,
						modelFile = modelFile,
						accelerator = accelerator,
						forceCpu = false,
						tileSize = preferredTileSize(scaleHint),
					)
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
		expectedScale: Int = 2,
		priorityProvider: () -> UpscalePriority = { priority },
	) {
		val env = cachedOrtEnv ?: OrtEnvironment.getEnvironment().also { cachedOrtEnv = it }
		val initialScale = inferOnnxScale(null, modelFile, expectedScale)
		val initialTileSize = preferredTileSize(initialScale)
		var session = getOrCreateOrtSessionLocked(env, modelFile, accelerator, forceCpu = false, tileSize = initialTileSize)
		var inputName = session.inputNames.firstOrNull() ?: "input"
		val sessionScale = inferOnnxScale(session, modelFile, initialScale)
		val desiredTile = preferredTileSize(sessionScale)
		val inTensorType = (session.inputInfo[inputName]?.info as? TensorInfo)?.type ?: OnnxJavaType.FLOAT
		val isInputFp16 = inTensorType == OnnxJavaType.FLOAT16

		val pad = DEFAULT_PAD
		val coreTile = (desiredTile - pad * 2).coerceAtLeast(128)
		val planeSize = desiredTile * desiredTile
		val floatBuf = if (!isInputFp16) obtainDirectFloatBuffer(planeSize * 3) else null
		val shortBuf = if (isInputFp16) obtainDirectShortBuffer(planeSize * 3) else null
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
				if (priorityProvider() == UpscalePriority.LOOKAHEAD && activeVisibleWaiters.get() > 0) {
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

				// Populate fixed desiredTile x desiredTile NCHW planar buffer (FP16 or FP32)
				if (isInputFp16) {
					val sBuf = shortBuf!!
					sBuf.clear()
					val sByteBuf = poolInputShortByteBuffer
					val packedNative = sByteBuf != null && NativeTileOps.packArgbToNchwHalf(
						srcPixels = srcPixels,
						srcW = srcW,
						srcH = srcH,
						x0 = x0,
						y0 = y0,
						pad = pad,
						tileSize = desiredTile,
						outDirectByteBuffer = sByteBuf,
					)
					if (!packedNative) {
						val inArr = obtainInShortArray(planeSize * 3)
						var idx = 0
						val planeG = planeSize
						val planeB = planeSize * 2
						val lut = BYTE_TO_HALF_LUT
						for (py in 0 until desiredTile) {
							val sy = reflectCoord(y0 - pad + py, srcH)
							val rowOffset = sy * srcW
							for (px in 0 until desiredTile) {
								val sx = reflectCoord(x0 - pad + px, srcW)
								val pixel = srcPixels[rowOffset + sx]
								inArr[idx] = lut[(pixel ushr 16) and 0xFF]
								inArr[planeG + idx] = lut[(pixel ushr 8) and 0xFF]
								inArr[planeB + idx] = lut[pixel and 0xFF]
								idx++
							}
						}
						sBuf.put(inArr, 0, planeSize * 3)
					}
					sBuf.limit(planeSize * 3)
					sBuf.rewind()
				} else {
					val fBuf = floatBuf!!
					fBuf.clear()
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
						val inArr = obtainInFloatArray(planeSize * 3)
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
						fBuf.put(inArr, 0, planeSize * 3)
					}
					fBuf.limit(planeSize * 3)
					fBuf.rewind()
				}

				var tileDone = false
				var retriedCpu = false
				while (!tileDone) {
					val inputTensor = if (isInputFp16) {
						OnnxTensor.createTensor(env, shortBuf!!, shape, OnnxJavaType.FLOAT16)
					} else {
						OnnxTensor.createTensor(env, floatBuf!!, shape)
					}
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
							val scaleDiv = (modelScale / TARGET_SCALE).coerceAtLeast(1)
							val supportsFeather = modelScale == TARGET_SCALE || modelScale == TARGET_SCALE * 2
							val featherX = if (tx > 0 && supportsFeather) {
								FEATHER_OUT_PX.coerceAtMost(coreStartX / scaleDiv)
							} else {
								0
							}
							val featherY = if (ty > 0 && supportsFeather) {
								FEATHER_OUT_PX.coerceAtMost(coreStartY / scaleDiv)
							} else {
								0
							}
							if (outTensor.info.type == OnnxJavaType.FLOAT16) {
								val directHalfOut = outTensor.shortBuffer
								val unpackedDirect = directHalfOut.isDirect && NativeTileOps.unpackNchwDirectHalfToArgb(
									outDirectShortBuffer = directHalfOut,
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
									dstH = dstH,
									targetScale = TARGET_SCALE,
									featherX = featherX,
									featherY = featherY,
									dstPixels = dstPixels,
								)
								if (!unpackedDirect) {
									val outHalf = obtainOutShortArray(outPlane * 3)
									directHalfOut.apply {
										rewind()
										get(outHalf, 0, outPlane * 3)
									}
									writeNchwHalfTileIntoDestination(
										outHalf = outHalf,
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
										dstH = dstH,
										featherX = featherX,
										featherY = featherY,
										dstPixels = dstPixels,
									)
								}
							} else {
								val directOut = outTensor.floatBuffer
								val unpackedDirect = directOut.isDirect && NativeTileOps.unpackNchwDirectFloatToArgb(
									outDirectFloatBuffer = directOut,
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
									dstH = dstH,
									targetScale = TARGET_SCALE,
									featherX = featherX,
									featherY = featherY,
									dstPixels = dstPixels,
								)
								if (!unpackedDirect) {
									val outFloat = obtainOutFloatArray(outPlane * 3)
									directOut.apply {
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
										dstH = dstH,
										featherX = featherX,
										featherY = featherY,
										dstPixels = dstPixels,
									)
								}
							}
						}
						tileDone = true
					} catch (t: Throwable) {
						if (!retriedCpu && cachedOrtUsingHw) {
							retriedCpu = true
							closeSessionLocked()
							session = getOrCreateOrtSessionLocked(env, modelFile, accelerator, forceCpu = true, tileSize = desiredTile)
							inputName = session.inputNames.firstOrNull() ?: "input"
							_activeDelegateLabel.value = "Active: CPU (XNNPACK • Fallback)"
							shortBuf?.rewind()
							floatBuf?.rewind()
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
		tileSize: Int = preferredTileSize(),
	): OrtSession {
		val mod = modelFile.lastModified()
		val existing = cachedOrtSession
		if (existing != null &&
			cachedModelPath == modelFile.absolutePath &&
			cachedModelModified == mod &&
			cachedAccel == accelerator &&
			cachedOrtTileSize == tileSize &&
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
					val ctxFile = File(ctxCacheDir, "${modelFile.nameWithoutExtension}_${mod}_${tileSize}.onnx")
					val qnnProviderOpts = mapOf(
						"backend_path" to htpLib.absolutePath,
						"htp_performance_mode" to "burst",
						"htp_graph_finalization_optimization_mode" to "3",
						"enable_htp_fp16_precision" to "1",
					)
					fun createQnnSession(useContextBinary: Boolean): OrtSession? = runCatching {
						val opts = OrtSession.SessionOptions().apply {
							setIntraOpNumThreads(threads)
							setInterOpNumThreads(1)
							setMemoryPatternOptimization(true)
							addQnn(qnnProviderOpts)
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
		cachedOrtTileSize = tileSize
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
		priorityProvider: () -> UpscalePriority = { priority },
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
				if (priorityProvider() == UpscalePriority.LOOKAHEAD && activeVisibleWaiters.get() > 0) {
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

				val coreStartX = pad * spec.scaleFactor
				val coreStartY = pad * spec.scaleFactor
				val scaleDiv = (spec.scaleFactor / TARGET_SCALE).coerceAtLeast(1)
				val supportsFeather = spec.scaleFactor == TARGET_SCALE || spec.scaleFactor == TARGET_SCALE * 2
				val featherX = if (tx > 0 && supportsFeather) FEATHER_OUT_PX.coerceAtMost(coreStartX / scaleDiv) else 0
				val featherY = if (ty > 0 && supportsFeather) FEATHER_OUT_PX.coerceAtMost(coreStartY / scaleDiv) else 0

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
						coreStartX = coreStartX,
						coreStartY = coreStartY,
						cw = cw,
						ch = ch,
						dstX0 = x0 * TARGET_SCALE,
						dstY0 = y0 * TARGET_SCALE,
						dstW = dstW,
						dstH = dstH,
						featherX = featherX,
						featherY = featherY,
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
						coreStartX = coreStartX,
						coreStartY = coreStartY,
						cw = cw,
						ch = ch,
						dstX0 = x0 * TARGET_SCALE,
						dstY0 = y0 * TARGET_SCALE,
						dstW = dstW,
						dstH = dstH,
						featherX = featherX,
						featherY = featherY,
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
			val tentativeScale = if (!dynamic && rawH > 0) {
				val outHStatic = if (isNchw) outShape.getOrElse(2) { rawH * 2 } else outShape.getOrElse(1) { rawH * 2 }
				detectScale(rawH, outHStatic)
			} else {
				2
			}
			val preferred = preferredTileSize(tentativeScale)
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
		cachedOrtTileSize = 0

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
		poolInputShortBuffer = null
		poolInputShortByteBuffer = null
		poolInFloatArray = null
		poolInShortArray = null
		poolInByteArray = null
		poolOutFloatArray = null
		poolOutShortArray = null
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
			var px = minX + (py and 1)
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
				px += 2
			}
		}
		return minLuma >= 246 || maxLuma <= 12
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

	private fun preferredTileSize(expectedScale: Int = 2): Int =
		preferredTileSizeForScale(highRam = deviceHasHighRam, expectedScale = expectedScale)

	private fun inferOnnxScale(session: OrtSession?, modelFile: File, expectedScale: Int): Int {
		if (expectedScale >= 4) return 4
		if (session != null) {
			val inShape = (session.inputInfo.values.firstOrNull()?.info as? TensorInfo)?.shape
			val outShape = (session.outputInfo.values.firstOrNull()?.info as? TensorInfo)?.shape
			val inH = inShape?.getOrNull(2)?.toInt() ?: -1
			val outH = outShape?.getOrNull(2)?.toInt() ?: -1
			if (inH > 0 && outH > 0) {
				return detectScale(inH, outH)
			}
		}
		val lower = modelFile.name.lowercase()
		if ("4x" in lower || "x4" in lower || "up4x" in lower || "animevideov3" in lower) {
			return 4
		}
		return expectedScale.coerceAtLeast(2)
	}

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

	private fun obtainDirectShortBuffer(shortCount: Int): ShortBuffer {
		val neededBytes = shortCount * 2
		val existingByteBuf = poolInputShortByteBuffer
		val existingShortBuf = poolInputShortBuffer
		if (existingByteBuf != null && existingShortBuf != null && existingByteBuf.capacity() >= neededBytes) {
			existingShortBuf.clear()
			return existingShortBuf
		}
		val byteBuf = ByteBuffer.allocateDirect(neededBytes).order(ByteOrder.nativeOrder())
		val sBuf = byteBuf.asShortBuffer()
		poolInputShortByteBuffer = byteBuf
		poolInputShortBuffer = sBuf
		return sBuf
	}

	private fun obtainInFloatArray(size: Int): FloatArray {
		val cur = poolInFloatArray
		if (cur != null && cur.size == size) return cur
		return FloatArray(size).also { poolInFloatArray = it }
	}

	private fun obtainInShortArray(size: Int): ShortArray {
		val cur = poolInShortArray
		if (cur != null && cur.size == size) return cur
		return ShortArray(size).also { poolInShortArray = it }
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

	private fun obtainOutShortArray(minSize: Int): ShortArray {
		val cur = poolOutShortArray
		if (cur != null && cur.size >= minSize) return cur
		return ShortArray(minSize).also { poolOutShortArray = it }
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
		dstH: Int,
		featherX: Int = 0,
		featherY: Int = 0,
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
				dstH = dstH,
				targetScale = TARGET_SCALE,
				featherX = featherX,
				featherY = featherY,
				dstPixels = dstPixels,
			)
		) {
			return
		}
		writeNchwTileIntoDestinationCompat(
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
			dstH = dstH,
			featherX = featherX,
			featherY = featherY,
			dstPixels = dstPixels,
		)
	}

	private fun writeNchwHalfTileIntoDestination(
		outHalf: ShortArray,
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
		dstH: Int,
		featherX: Int = 0,
		featherY: Int = 0,
		dstPixels: IntArray,
	) {
		if (NativeTileOps.unpackNchwHalfToArgb(
				outHalf = outHalf,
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
				dstH = dstH,
				targetScale = TARGET_SCALE,
				featherX = featherX,
				featherY = featherY,
				dstPixels = dstPixels,
			)
		) {
			return
		}
		writeNchwHalfTileCompat(
			outHalf = outHalf,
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
			dstH = dstH,
			targetScale = TARGET_SCALE,
			dstPixels = dstPixels,
			featherX = featherX,
			featherY = featherY,
		)
	}

	private fun writeNchwTileIntoDestinationCompat(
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
		dstH: Int,
		featherX: Int = 0,
		featherY: Int = 0,
		dstPixels: IntArray,
	) {
		val outTileW = min(cw * TARGET_SCALE, dstW - dstX0)
		val outTileH = min(ch * TARGET_SCALE, dstH - dstY0)
		if (outTileW <= 0 || outTileH <= 0) return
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
				featherNchwTileFallback(
					outFloat, outW, outH, planeG, planeB, scaleStep = 1,
					coreStartX, coreStartY, outTileW, outTileH, dstX0, dstY0, dstW, featherX, featherY, dstPixels,
				)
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
				featherNchwTileFallback(
					outFloat, outW, outH, planeG, planeB, scaleStep = 2,
					coreStartX, coreStartY, outTileW, outTileH, dstX0, dstY0, dstW, featherX, featherY, dstPixels,
				)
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

	private fun featherNchwTileFallback(
		outFloat: FloatArray,
		outW: Int,
		outH: Int,
		planeG: Int,
		planeB: Int,
		scaleStep: Int,
		coreStartX: Int,
		coreStartY: Int,
		outTileW: Int,
		outTileH: Int,
		dstX0: Int,
		dstY0: Int,
		dstW: Int,
		featherX: Int,
		featherY: Int,
		dstPixels: IntArray,
	) {
		val fx = if (dstX0 > 0 && coreStartX >= scaleStep) min(featherX, min(dstX0, coreStartX / scaleStep)) else 0
		val fy = if (dstY0 > 0 && coreStartY >= scaleStep) min(featherY, min(dstY0, coreStartY / scaleStep)) else 0
		fun samplePackedRgb(ox: Int, oy: Int): Int = if (scaleStep == 2) {
			val sy0 = (coreStartY + oy * 2).coerceIn(0, outH - 1)
			val sy1 = (sy0 + 1).coerceIn(0, outH - 1)
			val sx0 = (coreStartX + ox * 2).coerceIn(0, outW - 1)
			val sx1 = (sx0 + 1).coerceIn(0, outW - 1)
			val i00 = sy0 * outW + sx0
			val i01 = sy0 * outW + sx1
			val i10 = sy1 * outW + sx0
			val i11 = sy1 * outW + sx1
			val r = ((outFloat[i00] + outFloat[i01] + outFloat[i10] + outFloat[i11]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
			val g = ((outFloat[planeG + i00] + outFloat[planeG + i01] + outFloat[planeG + i10] + outFloat[planeG + i11]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
			val b = ((outFloat[planeB + i00] + outFloat[planeB + i01] + outFloat[planeB + i10] + outFloat[planeB + i11]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
			(r shl 16) or (g shl 8) or b
		} else {
			val sy = (coreStartY + oy).coerceIn(0, outH - 1)
			val sx = (coreStartX + ox).coerceIn(0, outW - 1)
			val idx = sy * outW + sx
			val r = (outFloat[idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
			val g = (outFloat[planeG + idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
			val b = (outFloat[planeB + idx] * 255f + 0.5f).toInt().coerceIn(0, 255)
			(r shl 16) or (g shl 8) or b
		}

		if (fx > 0) {
			val denomX = (fx + 1).toFloat()
			for (oy in 0 until outTileH) {
				val dstRow = (dstY0 + oy) * dstW
				for (ox in -fx until 0) {
					val rgb = samplePackedRgb(ox, oy)
					val r = (rgb ushr 16) and 0xFF
					val g = (rgb ushr 8) and 0xFF
					val b = rgb and 0xFF
					val w = (ox + fx + 1) / denomX
					dstPixels[dstRow + dstX0 + ox] = blendArgbCompat(dstPixels[dstRow + dstX0 + ox], r, g, b, w)
				}
			}
		}
		if (fy > 0) {
			val denomY = (fy + 1).toFloat()
			val denomX = (fx + 1).toFloat()
			for (oy in -fy until 0) {
				val dstRow = (dstY0 + oy) * dstW
				val wy = (oy + fy + 1) / denomY
				for (ox in -fx until outTileW) {
					val rgb = samplePackedRgb(ox, oy)
					val r = (rgb ushr 16) and 0xFF
					val g = (rgb ushr 8) and 0xFF
					val b = rgb and 0xFF
					val wx = if (ox < 0 && fx > 0) (ox + fx + 1) / denomX else 1f
					dstPixels[dstRow + dstX0 + ox] = blendArgbCompat(dstPixels[dstRow + dstX0 + ox], r, g, b, wy * wx)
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
		featherX: Int = 0,
		featherY: Int = 0,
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
				featherX = featherX,
				featherY = featherY,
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
			featherX = featherX,
			featherY = featherY,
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
		private const val DEFAULT_PAD = 24
		private const val FEATHER_OUT_PX = 8
		private const val TARGET_SCALE = 2
		private const val INV_255 = 1f / 255f
		private const val IDLE_SESSION_CLOSE_MS = 180_000L
		private const val TTL_5_MIN_SESSION_CLOSE_MS = 300_000L

		/**
		 * Pure-Kotlin fallback helper for tile sizing when running 4x models (`256px` cap saves 4x output RAM).
		 */
		fun preferredTileSizeForScale(highRam: Boolean, expectedScale: Int): Int =
			if (expectedScale >= 4) LOW_RAM_TILE_SIZE else if (highRam) HIGH_RAM_TILE_SIZE else LOW_RAM_TILE_SIZE

		private val BYTE_TO_HALF_LUT: ShortArray by lazy {
			ShortArray(256) { floatToHalfBits(it * INV_255) }
		}

		fun floatToHalfBits(value: Float): Short {
			val fBits = java.lang.Float.floatToRawIntBits(value)
			val sign = (fBits ushr 16) and 0x8000
			var mant = fBits and 0x007FFFFF
			val exp = (fBits ushr 23) and 0xFF
			if (exp == 0xFF) {
				return (sign or 0x7C00 or if (mant != 0) 0x0200 else 0).toShort()
			}
			var halfExp = exp - 127 + 15
			if (halfExp >= 31) {
				return (sign or 0x7C00).toShort()
			}
			if (halfExp <= 0) {
				if (halfExp < -10) return sign.toShort()
				mant = mant or 0x00800000
				val shift = 14 - halfExp
				var sub = mant ushr shift
				if (((mant ushr (shift - 1)) and 1) != 0) sub += 1
				return (sign or sub).toShort()
			}
			var halfMant = mant ushr 13
			if ((mant and 0x00001000) != 0) {
				halfMant += 1
				if ((halfMant and 0x0400) != 0) {
					halfMant = 0
					halfExp += 1
					if (halfExp >= 31) return (sign or 0x7C00).toShort()
				}
			}
			return (sign or (halfExp shl 10) or (halfMant and 0x03FF)).toShort()
		}

		fun halfBitsToFloat(bits: Short): Float {
			val h = bits.toInt() and 0xFFFF
			val sign = (h and 0x8000) shl 16
			val exp = (h ushr 10) and 0x1F
			val mant = h and 0x03FF
			val fBits = when (exp) {
				0 -> if (mant == 0) {
					sign
				} else {
					var m = mant
					var e = 127 - 15 + 1
					while ((m and 0x0400) == 0) {
						m = m shl 1
						e--
					}
					m = m and 0x03FF
					sign or (e shl 23) or (m shl 13)
				}
				31 -> sign or 0x7F800000 or (mant shl 13)
				else -> sign or ((exp - 15 + 127) shl 23) or (mant shl 13)
			}
			return java.lang.Float.intBitsToFloat(fBits)
		}

		/**
		 * Pure Kotlin NCHW FP16 tile unpacker supporting both 2x native models and 4x -> 2x box-averaging.
		 */
		fun writeNchwHalfTileCompat(
			outHalf: ShortArray,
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
			dstH: Int,
			targetScale: Int,
			dstPixels: IntArray,
			featherX: Int = 0,
			featherY: Int = 0,
		) {
			val outTileW = min(cw * targetScale, dstW - dstX0)
			val outTileH = min(ch * targetScale, dstH - dstY0)
			if (outTileW <= 0 || outTileH <= 0) return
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
							val r = (halfBitsToFloat(outHalf[idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
							val g = (halfBitsToFloat(outHalf[planeG + idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
							val b = (halfBitsToFloat(outHalf[planeB + idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
							dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
						}
					}
					featherNchwHalfCompat(
						outHalf, outW, outH, planeG, planeB, scaleStep = 1,
						coreStartX, coreStartY, outTileW, outTileH, dstX0, dstY0, dstW, featherX, featherY, dstPixels,
					)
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
							val r = ((halfBitsToFloat(outHalf[i00]) + halfBitsToFloat(outHalf[i01]) + halfBitsToFloat(outHalf[i10]) + halfBitsToFloat(outHalf[i11])) * 63.75f + 0.5f)
								.toInt().coerceIn(0, 255)
							val g = ((halfBitsToFloat(outHalf[planeG + i00]) + halfBitsToFloat(outHalf[planeG + i01]) + halfBitsToFloat(outHalf[planeG + i10]) + halfBitsToFloat(outHalf[planeG + i11])) * 63.75f + 0.5f)
								.toInt().coerceIn(0, 255)
							val b = ((halfBitsToFloat(outHalf[planeB + i00]) + halfBitsToFloat(outHalf[planeB + i01]) + halfBitsToFloat(outHalf[planeB + i10]) + halfBitsToFloat(outHalf[planeB + i11])) * 63.75f + 0.5f)
								.toInt().coerceIn(0, 255)
							dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
						}
					}
					featherNchwHalfCompat(
						outHalf, outW, outH, planeG, planeB, scaleStep = 2,
						coreStartX, coreStartY, outTileW, outTileH, dstX0, dstY0, dstW, featherX, featherY, dstPixels,
					)
				}
				else -> {
					for (oy in 0 until outTileH) {
						val sy = (coreStartY + oy / targetScale).coerceIn(0, outH - 1)
						val outRow = sy * outW
						val dstRow = (dstY0 + oy) * dstW + dstX0
						for (ox in 0 until outTileW) {
							val sx = (coreStartX + ox / targetScale).coerceIn(0, outW - 1)
							val idx = outRow + sx
							val r = (halfBitsToFloat(outHalf[idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
							val g = (halfBitsToFloat(outHalf[planeG + idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
							val b = (halfBitsToFloat(outHalf[planeB + idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
							dstPixels[dstRow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
						}
					}
				}
			}
		}

		private fun featherNchwHalfCompat(
			outHalf: ShortArray,
			outW: Int,
			outH: Int,
			planeG: Int,
			planeB: Int,
			scaleStep: Int,
			coreStartX: Int,
			coreStartY: Int,
			outTileW: Int,
			outTileH: Int,
			dstX0: Int,
			dstY0: Int,
			dstW: Int,
			featherX: Int,
			featherY: Int,
			dstPixels: IntArray,
		) {
			val fx = if (dstX0 > 0 && coreStartX >= scaleStep) min(featherX, min(dstX0, coreStartX / scaleStep)) else 0
			val fy = if (dstY0 > 0 && coreStartY >= scaleStep) min(featherY, min(dstY0, coreStartY / scaleStep)) else 0
			fun samplePackedRgb(ox: Int, oy: Int): Int = if (scaleStep == 2) {
				val sy0 = (coreStartY + oy * 2).coerceIn(0, outH - 1)
				val sy1 = (sy0 + 1).coerceIn(0, outH - 1)
				val sx0 = (coreStartX + ox * 2).coerceIn(0, outW - 1)
				val sx1 = (sx0 + 1).coerceIn(0, outW - 1)
				val i00 = sy0 * outW + sx0
				val i01 = sy0 * outW + sx1
				val i10 = sy1 * outW + sx0
				val i11 = sy1 * outW + sx1
				val r = ((halfBitsToFloat(outHalf[i00]) + halfBitsToFloat(outHalf[i01]) + halfBitsToFloat(outHalf[i10]) + halfBitsToFloat(outHalf[i11])) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
				val g = ((halfBitsToFloat(outHalf[planeG + i00]) + halfBitsToFloat(outHalf[planeG + i01]) + halfBitsToFloat(outHalf[planeG + i10]) + halfBitsToFloat(outHalf[planeG + i11])) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
				val b = ((halfBitsToFloat(outHalf[planeB + i00]) + halfBitsToFloat(outHalf[planeB + i01]) + halfBitsToFloat(outHalf[planeB + i10]) + halfBitsToFloat(outHalf[planeB + i11])) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
				(r shl 16) or (g shl 8) or b
			} else {
				val sy = (coreStartY + oy).coerceIn(0, outH - 1)
				val sx = (coreStartX + ox).coerceIn(0, outW - 1)
				val idx = sy * outW + sx
				val r = (halfBitsToFloat(outHalf[idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
				val g = (halfBitsToFloat(outHalf[planeG + idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
				val b = (halfBitsToFloat(outHalf[planeB + idx]) * 255f + 0.5f).toInt().coerceIn(0, 255)
				(r shl 16) or (g shl 8) or b
			}
			if (fx > 0) {
				val denomX = (fx + 1).toFloat()
				for (oy in 0 until outTileH) {
					val dstRow = (dstY0 + oy) * dstW
					for (ox in -fx until 0) {
						val rgb = samplePackedRgb(ox, oy)
						val r = (rgb ushr 16) and 0xFF
						val g = (rgb ushr 8) and 0xFF
						val b = rgb and 0xFF
						val w = (ox + fx + 1) / denomX
						dstPixels[dstRow + dstX0 + ox] = blendArgbCompat(dstPixels[dstRow + dstX0 + ox], r, g, b, w)
					}
				}
			}
			if (fy > 0) {
				val denomY = (fy + 1).toFloat()
				val denomX = (fx + 1).toFloat()
				for (oy in -fy until 0) {
					val dstRow = (dstY0 + oy) * dstW
					val wy = (oy + fy + 1) / denomY
					for (ox in -fx until outTileW) {
						val rgb = samplePackedRgb(ox, oy)
						val r = (rgb ushr 16) and 0xFF
						val g = (rgb ushr 8) and 0xFF
						val b = rgb and 0xFF
						val wx = if (ox < 0 && fx > 0) (ox + fx + 1) / denomX else 1f
						dstPixels[dstRow + dstX0 + ox] = blendArgbCompat(dstPixels[dstRow + dstX0 + ox], r, g, b, wy * wx)
					}
				}
			}
		}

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

		private fun blendArgbCompat(existing: Int, r: Int, g: Int, b: Int, weightNew: Float): Int {
			val wOld = 1f - weightNew
			val er = (existing ushr 16) and 0xFF
			val eg = (existing ushr 8) and 0xFF
			val eb = existing and 0xFF
			val mr = (er * wOld + r * weightNew + 0.5f).toInt().coerceIn(0, 255)
			val mg = (eg * wOld + g * weightNew + 0.5f).toInt().coerceIn(0, 255)
			val mb = (eb * wOld + b * weightNew + 0.5f).toInt().coerceIn(0, 255)
			return (0xFF shl 24) or (mr shl 16) or (mg shl 8) or mb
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
			featherX: Int = 0,
			featherY: Int = 0,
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

			val step = if (modelScale == 4) 2 else 1
			val fx = if (dstX0 > 0 && coreStartX >= step) min(featherX, min(dstX0, coreStartX / step)) else 0
			val fy = if (dstY0 > 0 && coreStartY >= step) min(featherY, min(dstY0, coreStartY / step)) else 0
			fun sampleNhwcPackedRgb(ox: Int, oy: Int): Int = if (modelScale == 4) {
				val sy0 = (coreStartY + oy * 2).coerceIn(0, outH - 1)
				val sy1 = (sy0 + 1).coerceIn(0, outH - 1)
				val sx0 = (coreStartX + ox * 2).coerceIn(0, outW - 1)
				val sx1 = (sx0 + 1).coerceIn(0, outW - 1)
				val b00 = (sy0 * outW + sx0) * 3
				val b01 = (sy0 * outW + sx1) * 3
				val b10 = (sy1 * outW + sx0) * 3
				val b11 = (sy1 * outW + sx1) * 3
				if (outFloat != null) {
					val r = ((outFloat[b00] + outFloat[b01] + outFloat[b10] + outFloat[b11]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
					val g = ((outFloat[b00 + 1] + outFloat[b01 + 1] + outFloat[b10 + 1] + outFloat[b11 + 1]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
					val b = ((outFloat[b00 + 2] + outFloat[b01 + 2] + outFloat[b10 + 2] + outFloat[b11 + 2]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
					(r shl 16) or (g shl 8) or b
				} else {
					val bArr = outBytes!!
					val lut = outDequantLut!!
					val r = ((lut[bArr[b00].toInt() and 0xFF] + lut[bArr[b01].toInt() and 0xFF] + lut[bArr[b10].toInt() and 0xFF] + lut[bArr[b11].toInt() and 0xFF]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
					val g = ((lut[bArr[b00 + 1].toInt() and 0xFF] + lut[bArr[b01 + 1].toInt() and 0xFF] + lut[bArr[b10 + 1].toInt() and 0xFF] + lut[bArr[b11 + 1].toInt() and 0xFF]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
					val b = ((lut[bArr[b00 + 2].toInt() and 0xFF] + lut[bArr[b01 + 2].toInt() and 0xFF] + lut[bArr[b10 + 2].toInt() and 0xFF] + lut[bArr[b11 + 2].toInt() and 0xFF]) * 63.75f + 0.5f).toInt().coerceIn(0, 255)
					(r shl 16) or (g shl 8) or b
				}
			} else {
				val sy = (coreStartY + oy).coerceIn(0, outH - 1)
				val sx = (coreStartX + ox).coerceIn(0, outW - 1)
				val base = (sy * outW + sx) * 3
				if (outFloat != null) {
					val r = (outFloat[base] * 255f + 0.5f).toInt().coerceIn(0, 255)
					val g = (outFloat[base + 1] * 255f + 0.5f).toInt().coerceIn(0, 255)
					val b = (outFloat[base + 2] * 255f + 0.5f).toInt().coerceIn(0, 255)
					(r shl 16) or (g shl 8) or b
				} else {
					val bArr = outBytes!!
					val lut = outDequantLut!!
					val r = (lut[bArr[base].toInt() and 0xFF] * 255f + 0.5f).toInt().coerceIn(0, 255)
					val g = (lut[bArr[base + 1].toInt() and 0xFF] * 255f + 0.5f).toInt().coerceIn(0, 255)
					val b = (lut[bArr[base + 2].toInt() and 0xFF] * 255f + 0.5f).toInt().coerceIn(0, 255)
					(r shl 16) or (g shl 8) or b
				}
			}

			if (fx > 0) {
				val denomX = (fx + 1).toFloat()
				for (oy in 0 until outTileH) {
					val dstRow = (dstY0 + oy) * dstW
					for (ox in -fx until 0) {
						val rgb = sampleNhwcPackedRgb(ox, oy)
						val r = (rgb ushr 16) and 0xFF
						val g = (rgb ushr 8) and 0xFF
						val b = rgb and 0xFF
						val w = (ox + fx + 1) / denomX
						dstPixels[dstRow + dstX0 + ox] = blendArgbCompat(dstPixels[dstRow + dstX0 + ox], r, g, b, w)
					}
				}
			}
			if (fy > 0) {
				val denomY = (fy + 1).toFloat()
				val denomX = (fx + 1).toFloat()
				for (oy in -fy until 0) {
					val dstRow = (dstY0 + oy) * dstW
					val wy = (oy + fy + 1) / denomY
					for (ox in -fx until outTileW) {
						val rgb = sampleNhwcPackedRgb(ox, oy)
						val r = (rgb ushr 16) and 0xFF
						val g = (rgb ushr 8) and 0xFF
						val b = rgb and 0xFF
						val wx = if (ox < 0 && fx > 0) (ox + fx + 1) / denomX else 1f
						dstPixels[dstRow + dstX0 + ox] = blendArgbCompat(dstPixels[dstRow + dstX0 + ox], r, g, b, wy * wx)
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
