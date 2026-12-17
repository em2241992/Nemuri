package org.nemuri.app.core.ai

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.ai.domain.RecapDepth
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Self-contained persistent LRU cache for "Where Was I?" recaps keyed cleanly on
 * `(mangaId, lastReadChapterId, isDetailed)` without modifying Room's database schema.
 */
@Singleton
class WhereWasICacheStore internal constructor(
	private val cacheFile: File,
	private val maxEntries: Int = MAX_ENTRIES,
) {

	@Inject
	constructor(@ApplicationContext context: Context) : this(
		cacheFile = File(context.filesDir, CACHE_FILE_NAME),
		maxEntries = MAX_ENTRIES,
	)

	@Serializable
	data class CachedRecapEntry(
		val mangaId: Long,
		val lastReadChapterId: Long,
		val isDetailed: Boolean,
		val chaptersReadCount: Int,
		val summaryText: String,
		val engineUsed: String,
		val isAiGenerated: Boolean,
		val updatedAt: Long,
		val lastAccessedAt: Long,
		val promptVersion: String = "",
	)

	private val lock = Any()
	private var loaded = false
	private val entries = object : LinkedHashMap<String, CachedRecapEntry>(16, 0.75f, true) {
		override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedRecapEntry>): Boolean {
			return size > maxEntries
		}
	}

	private val json = Json {
		ignoreUnknownKeys = true
		encodeDefaults = true
	}

	fun get(
		mangaId: Long,
		lastReadChapterId: Long,
		isDetailed: Boolean,
	): MangaAiRecapEntity? = synchronized(lock) {
		ensureLoadedLocked()
		val key = buildKey(mangaId, lastReadChapterId, isDetailed)
		val existing = entries[key] ?: return@synchronized null
		val refreshed = existing.copy(lastAccessedAt = System.currentTimeMillis())
		entries[key] = refreshed
		refreshed.toEntity()
	}

	fun peek(
		mangaId: Long,
		lastReadChapterId: Long,
		isDetailed: Boolean,
	): MangaAiRecapEntity? = synchronized(lock) {
		ensureLoadedLocked()
		val key = buildKey(mangaId, lastReadChapterId, isDetailed)
		entries[key]?.toEntity()
	}

	fun findAnyForChapter(
		mangaId: Long,
		lastReadChapterId: Long,
	): MangaAiRecapEntity? = synchronized(lock) {
		ensureLoadedLocked()
		entries[buildKey(mangaId, lastReadChapterId, isDetailed = true)]?.toEntity()
			?: entries[buildKey(mangaId, lastReadChapterId, isDetailed = false)]?.toEntity()
	}

	fun put(entity: MangaAiRecapEntity, isDetailed: Boolean, persistToDisk: Boolean = true) = synchronized(lock) {
		ensureLoadedLocked()
		val key = buildKey(entity.mangaId, entity.lastChapterId, isDetailed)
		val now = System.currentTimeMillis()
		val depth = if (isDetailed) RecapDepth.DETAILED else RecapDepth.BRIEF
		val normalizedEngine = if (entity.parsedDepth() == depth) {
			entity.engineUsed
		} else {
			MangaAiRecapEntity.encodeEngineWithDepth(entity.displayEngineLabel(), depth)
		}
		entries[key] = CachedRecapEntry(
			mangaId = entity.mangaId,
			lastReadChapterId = entity.lastChapterId,
			isDetailed = isDetailed,
			chaptersReadCount = entity.chaptersReadCount,
			summaryText = entity.summaryText,
			engineUsed = normalizedEngine,
			isAiGenerated = entity.isAiGenerated,
			updatedAt = entity.updatedAt,
			lastAccessedAt = now,
			promptVersion = PROMPT_SCHEMA_VERSION,
		)
		if (persistToDisk) {
			persistLocked()
		}
	}

	fun invalidateManga(mangaId: Long) = synchronized(lock) {
		ensureLoadedLocked()
		val versionedPrefix = "$PROMPT_SCHEMA_VERSION:$mangaId:"
		val legacyPrefix = "$mangaId:"
		val removed = entries.keys.removeAll { it.startsWith(versionedPrefix) || it.startsWith(legacyPrefix) }
		if (removed) {
			persistLocked()
		}
	}

	fun remove(
		mangaId: Long,
		lastReadChapterId: Long,
		isDetailed: Boolean,
	) = synchronized(lock) {
		ensureLoadedLocked()
		val removed = entries.remove(buildKey(mangaId, lastReadChapterId, isDetailed)) != null
		if (removed) {
			persistLocked()
		}
	}

	fun clearAll() = synchronized(lock) {
		ensureLoadedLocked()
		if (entries.isNotEmpty()) {
			entries.clear()
		}
		persistLocked()
	}

	fun size(): Int = synchronized(lock) {
		ensureLoadedLocked()
		entries.size
	}

	private fun ensureLoadedLocked() {
		if (loaded) return
		loaded = true
		if (!cacheFile.exists() || cacheFile.length() == 0L) return
		val parsed = runCatching {
			json.decodeFromString<List<CachedRecapEntry>>(cacheFile.readText())
		}.getOrElse { emptyList() }
		parsed
			.filter { it.promptVersion == PROMPT_SCHEMA_VERSION }
			.sortedBy { it.lastAccessedAt }
			.forEach { item ->
				entries[buildKey(item.mangaId, item.lastReadChapterId, item.isDetailed)] = item
			}
	}

	private fun persistLocked() {
		runCatching {
			cacheFile.parentFile?.mkdirs()
			val payload = json.encodeToString<List<CachedRecapEntry>>(entries.values.toList())
			val tmpFile = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
			tmpFile.writeText(payload)
			if (!tmpFile.renameTo(cacheFile)) {
				tmpFile.copyTo(cacheFile, overwrite = true)
				tmpFile.delete()
			}
		}
	}

	private fun CachedRecapEntry.toEntity(): MangaAiRecapEntity = MangaAiRecapEntity(
		mangaId = mangaId,
		lastChapterId = lastReadChapterId,
		chaptersReadCount = chaptersReadCount,
		summaryText = summaryText,
		engineUsed = engineUsed,
		isAiGenerated = isAiGenerated,
		updatedAt = updatedAt,
	)

	private fun buildKey(mangaId: Long, lastReadChapterId: Long, isDetailed: Boolean): String =
		"$PROMPT_SCHEMA_VERSION:$mangaId:$lastReadChapterId:$isDetailed"

	companion object {
		const val MAX_ENTRIES = 500
		const val PROMPT_SCHEMA_VERSION = "v3_grounded_cast"
		private const val CACHE_FILE_NAME = "where_was_i_cache.json"
	}
}
