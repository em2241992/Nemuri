package org.koitharu.kotatsu.ai.domain

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import org.koitharu.kotatsu.core.cache.MemoryTrimmableRegistry
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.EmbeddingEngine
import com.google.ai.edge.litertlm.EmbeddingEngineConfig
import com.google.ai.edge.litertlm.InputData
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.ai.data.LocalModelManager
import java.io.File
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

/**
 * On-device text embedding engine powered by LiteRT-LM [EmbeddingEngine] (EmbeddingGemma 2),
 * backing semantic Story Resonance search with a bounded LRU vector cache.
 */
@Singleton
class LocalEmbeddingClient @Inject constructor(
	@ApplicationContext private val context: Context,
	private val modelManager: LocalModelManager,
) {

	val isSupported: Boolean
		get() = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() && Process.is64Bit()

	private val engineMutex = Mutex()
	private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private var loadedEngine: EmbeddingEngine? = null
	private var loadedModelPath: String? = null

	init {
		MemoryTrimmableRegistry.register(
			object : MemoryTrimmableRegistry.Listener {
				override fun onTrimMemory(level: Int) = this@LocalEmbeddingClient.onTrimMemory(level)
				override fun onLowMemory() = release()
			},
		)
	}

	private val vectorCache = Collections.synchronizedMap(
		object : LinkedHashMap<String, FloatArray>(128, 0.75f, true) {
			override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean =
				size > MAX_CACHED_VECTORS
		},
	)

	fun isReady(): Boolean =
		isSupported && modelManager.resolveReadyEmbeddingModel()?.isFile == true

	suspend fun embedQuery(text: String): FloatArray? = embedWithPrefix("query: ", text)

	suspend fun embedDocument(text: String): FloatArray? = embedWithPrefix("text: ", text)

	fun release() {
		cleanupScope.launch {
			releaseNow()
		}
	}

	suspend fun releaseNow() = withContext(Dispatchers.IO) {
		engineMutex.withLock {
			releaseLocked()
		}
		vectorCache.clear()
	}

	@Suppress("DEPRECATION")
	fun onTrimMemory(level: Int) {
		if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
			vectorCache.clear()
			cleanupScope.launch {
				releaseNow()
			}
		}
	}

	private fun releaseLocked() {
		runCatching { loadedEngine?.close() }
		loadedEngine = null
		loadedModelPath = null
	}

	private suspend fun embedWithPrefix(prefix: String, text: String): FloatArray? = withContext(Dispatchers.IO) {
		val clean = text.trim()
		if (clean.isEmpty() || !isSupported) return@withContext null
		val modelFile = modelManager.resolveReadyEmbeddingModel()?.takeIf { it.isFile } ?: return@withContext null
		val cacheKey = "$prefix${clean.hashCode()}:${clean.length}:${modelFile.length()}"
		vectorCache[cacheKey]?.let { return@withContext it }

		engineMutex.withLock {
			vectorCache[cacheKey]?.let { return@withContext it }
			val engine = getOrInitLocked(modelFile) ?: return@withContext null
			val raw = runCatching {
				engine.computeEmbedding(listOf(InputData.Text("$prefix$clean"))).embedding
			}.onFailure { err ->
				Log.w(LOG_TAG, "Embedding computation failed cleanly: ${err.message}")
				releaseLocked()
			}.getOrNull() ?: return@withContext null
			val normalized = l2Normalize(raw)
			vectorCache[cacheKey] = normalized
			normalized
		}
	}

	private fun getOrInitLocked(modelFile: File): EmbeddingEngine? {
		val existing = loadedEngine
		if (existing != null && loadedModelPath == modelFile.absolutePath) {
			return existing
		}
		releaseLocked()
		val cacheDir = File(context.cacheDir, "litertlm_embed_cache").apply { mkdirs() }
		val cfg = EmbeddingEngineConfig(
			modelPath = modelFile.absolutePath,
			backend = Backend.CPU(),
			cacheDir = cacheDir.absolutePath,
		)
		return runCatching {
			EmbeddingEngine(cfg).apply { initialize() }.also {
				loadedEngine = it
				loadedModelPath = modelFile.absolutePath
			}
		}.onFailure { err ->
			Log.w(LOG_TAG, "EmbeddingEngine init failed for ${modelFile.name}: ${err.message}", err)
			releaseLocked()
		}.getOrNull()
	}

	companion object {
		private const val LOG_TAG = "NemuriLocalEmbed"
		private const val MAX_CACHED_VECTORS = 512

		fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
			if (a.isEmpty() || a.size != b.size) return 0f
			var dot = 0.0
			for (i in a.indices) {
				dot += (a[i] * b[i]).toDouble()
			}
			return dot.toFloat().coerceIn(-1f, 1f)
		}

		private fun l2Normalize(v: FloatArray): FloatArray {
			var normSq = 0.0
			for (x in v) normSq += (x * x).toDouble()
			val norm = sqrt(normSq)
			if (norm <= 1e-12) return v
			val out = FloatArray(v.size)
			val inv = (1.0 / norm).toFloat()
			for (i in v.indices) out[i] = v[i] * inv
			return out
		}
	}
}
