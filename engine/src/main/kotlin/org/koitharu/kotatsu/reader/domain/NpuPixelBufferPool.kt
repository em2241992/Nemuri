package org.koitharu.kotatsu.reader.domain

/**
 * Thread-safe bounded `IntArray` scratch buffer pool used by [NeuralUpscaleRunner] to eliminate
 * repeated multi-megabyte `srcPixels` / `outPixels` allocations and GC stalls during rapid page flips.
 */
internal class NpuPixelBufferPool(
	private val maxEntries: Int = 2,
	private val maxElements: Int = 20_000_000,
) {

	private val lock = Any()
	private val pool = ArrayList<IntArray>(maxEntries)

	fun acquire(minSize: Int): IntArray {
		require(minSize >= 0) { "Buffer size must be non-negative: $minSize" }
		if (minSize == 0) return IntArray(0)
		val maxAcceptableSize = maxOf(minSize * 2, minSize + SLACK_ELEMENTS)
		synchronized(lock) {
			var bestIdx = -1
			var bestSize = Int.MAX_VALUE
			for (i in pool.indices) {
				val candidate = pool[i]
				if (candidate.size in minSize..maxAcceptableSize && candidate.size < bestSize) {
					bestIdx = i
					bestSize = candidate.size
				}
			}
			if (bestIdx >= 0) {
				return pool.removeAt(bestIdx)
			}
		}
		return IntArray(minSize)
	}

	fun release(buffer: IntArray) {
		if (buffer.isEmpty() || buffer.size > maxElements) return
		synchronized(lock) {
			if (pool.any { it === buffer }) return
			if (pool.size >= maxEntries) {
				// Evict the smallest pooled buffer so larger/common page buffers stay warm.
				var smallestIdx = 0
				for (i in 1 until pool.size) {
					if (pool[i].size < pool[smallestIdx].size) {
						smallestIdx = i
					}
				}
				pool.removeAt(smallestIdx)
			}
			pool.add(buffer)
		}
	}

	fun clear() {
		synchronized(lock) {
			pool.clear()
		}
	}

	private companion object {
		const val SLACK_ELEMENTS = 65_536
	}
}
