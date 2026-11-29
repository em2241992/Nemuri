package org.nemuri.app.core.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.parsers.model.MangaState
import org.nemuri.app.core.config.NemuriTuningDefaults
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

data class HiatusReturnEntry(
	val mangaId: Long,
	val title: String,
	val sourceName: String,
	val dormantDays: Int,
	val newChaptersCount: Int,
	val detectedAtMs: Long,
)

data class HiatusSummary(
	val trackedCount: Int = 0,
	val dormantCount: Int = 0,
	val pausedCount: Int = 0,
	val recentReturns: List<HiatusReturnEntry> = emptyList(),
)

/**
 * Monitors tracked library series for returns after extended dormancy ([NemuriTuningDefaults.HIATUS_DORMANT_DAYS] = 90+ days)
 * or explicit `PAUSED` (Hiatus) -> `ONGOING` status transitions when new chapters land.
 */
@Singleton
class HiatusMonitor @Inject constructor(
	private val databaseProvider: Provider<MangaDatabase>,
	private val settings: AppSettings,
) {

	private val _recentReturns = MutableStateFlow(loadPersistedReturns())
	val recentReturns: StateFlow<List<HiatusReturnEntry>> = _recentReturns.asStateFlow()

	/**
	 * Evaluates whether a chapter update constitutes a "Back from Hiatus" event.
	 *
	 * @return non-null dormant day count (>= 0) if triggered, or `null` otherwise.
	 */
	fun evaluateReturnFromHiatus(
		previousState: MangaState?,
		newState: MangaState?,
		lastChapterInstant: Instant?,
		newChaptersCount: Int,
		now: Instant = Instant.now(),
	): Int? = Companion.evaluateReturnFromHiatus(
		previousState = previousState,
		newState = newState,
		lastChapterInstant = lastChapterInstant,
		newChaptersCount = newChaptersCount,
		now = now,
	)

	@Synchronized
	fun recordReturn(entry: HiatusReturnEntry) {
		val updated = buildList {
			add(entry)
			for (item in _recentReturns.value) {
				if (item.mangaId != entry.mangaId) add(item)
				if (size >= MAX_PERSISTED_RETURNS) break
			}
		}
		_recentReturns.value = updated
		savePersistedReturns(updated)
	}

	suspend fun scanDormantLibrarySeries(): HiatusSummary = withContext(Dispatchers.IO) {
		val tracks = databaseProvider.get().getTracksDao().findAll(0, 1_000)
		val nowMs = System.currentTimeMillis()
		val thresholdMs = NemuriTuningDefaults.HIATUS_DORMANT_DAYS * DAY_MS
		var dormant = 0
		var paused = 0
		for (row in tracks) {
			val lastDate = row.track.lastChapterDate
			val isDormant = lastDate > 0L && (nowMs - lastDate) >= thresholdMs
			val isPaused = row.manga.state == MangaState.PAUSED.name
			if (isDormant) dormant++
			if (isPaused) paused++
		}
		HiatusSummary(
			trackedCount = tracks.size,
			dormantCount = dormant,
			pausedCount = paused,
			recentReturns = _recentReturns.value,
		)
	}

	private fun loadPersistedReturns(): List<HiatusReturnEntry> {
		val raw = settings.hiatusReturnsJson
		if (raw.isBlank()) return emptyList()
		return runCatching {
			val arr = JSONArray(raw)
			buildList(arr.length()) {
				for (i in 0 until arr.length()) {
					val o = arr.optJSONObject(i) ?: continue
					val id = o.optLong("mangaId", 0L)
					val title = o.optString("title")
					if (id == 0L || title.isBlank()) continue
					add(
						HiatusReturnEntry(
							mangaId = id,
							title = title,
							sourceName = o.optString("sourceName"),
							dormantDays = o.optInt("dormantDays", 0),
							newChaptersCount = o.optInt("newChaptersCount", 1),
							detectedAtMs = o.optLong("detectedAtMs", 0L),
						),
					)
				}
			}
		}.getOrDefault(emptyList())
	}

	private fun savePersistedReturns(entries: List<HiatusReturnEntry>) {
		val arr = JSONArray()
		for (e in entries) {
			arr.put(
				JSONObject().apply {
					put("mangaId", e.mangaId)
					put("title", e.title)
					put("sourceName", e.sourceName)
					put("dormantDays", e.dormantDays)
					put("newChaptersCount", e.newChaptersCount)
					put("detectedAtMs", e.detectedAtMs)
				},
			)
		}
		settings.hiatusReturnsJson = arr.toString()
	}

	companion object {
		private const val DAY_MS = 24L * 60L * 60L * 1000L
		private const val MAX_PERSISTED_RETURNS = 25

		fun evaluateReturnFromHiatus(
			previousState: MangaState?,
			newState: MangaState?,
			lastChapterInstant: Instant?,
			newChaptersCount: Int,
			now: Instant = Instant.now(),
		): Int? {
			if (newChaptersCount <= 0) return null
			val dormantDays = if (lastChapterInstant != null) {
				Duration.between(lastChapterInstant, now).toDays().toInt().coerceAtLeast(0)
			} else {
				0
			}
			val transitionedFromPaused = previousState == MangaState.PAUSED && newState == MangaState.ONGOING
			val exceededDormancy = lastChapterInstant != null && dormantDays >= NemuriTuningDefaults.HIATUS_DORMANT_DAYS
			return if (transitionedFromPaused || exceededDormancy) dormantDays else null
		}
	}
}
