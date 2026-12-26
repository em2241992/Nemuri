package org.koitharu.kotatsu.alternatives.domain

import android.net.Uri
import androidx.room.withTransaction
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.MangaPrefsEntity
import org.koitharu.kotatsu.core.model.getPreferredBranch
import org.koitharu.kotatsu.core.model.isBroken
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.details.domain.ProgressUpdateUseCase
import org.koitharu.kotatsu.history.data.HistoryEntity
import org.koitharu.kotatsu.history.data.toMangaHistory
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingEntity
import org.koitharu.kotatsu.scrobbling.common.domain.Scrobbler
import org.koitharu.kotatsu.tracker.data.TrackEntity
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import kotlin.math.abs

data class MigrationOptions(
	val keepOldEntry: Boolean = false,
	val migrateHistory: Boolean = true,
	val migrateBookmarks: Boolean = true,
	val migrateCategories: Boolean = true,
	val migrateTrackers: Boolean = true,
	val migratePrefsAndCover: Boolean = true,
	val syncRemoteScrobblers: Boolean = false,
)

class MigrateUseCase
@Inject
constructor(
	private val mangaRepositoryFactory: MangaRepository.Factory,
	private val mangaDataRepository: MangaDataRepository,
	private val database: MangaDatabase,
	private val progressUpdateUseCase: ProgressUpdateUseCase,
	private val scrobblersProvider: Provider<Set<@JvmSuppressWildcards Scrobbler>>,
	private val settings: AppSettings,
) {
	suspend operator fun invoke(
		oldManga: Manga,
		newManga: Manga,
		migrateProgress: Boolean = true,
	) = invoke(
		oldManga = oldManga,
		newManga = newManga,
		options = MigrationOptions(
			keepOldEntry = false,
			migrateHistory = migrateProgress,
			migrateBookmarks = migrateProgress,
			migrateCategories = true,
			migrateTrackers = migrateProgress,
			migratePrefsAndCover = true,
		),
	)

	suspend operator fun invoke(
		oldManga: Manga,
		newManga: Manga,
		options: MigrationOptions,
	) {
		if (oldManga.id == newManga.id) return

		// First fall back to locally cached chapters in Room (works even when oldManga.source is broken/uninstalled).
		val cachedOld = if (oldManga.chapters.isNullOrEmpty() && (options.migrateHistory || options.migrateBookmarks)) {
			mangaDataRepository.findMangaById(oldManga.id, withChapters = true) ?: oldManga
		} else {
			oldManga
		}
		val needsOldNetworkChapters = (options.migrateHistory || options.migrateBookmarks) &&
			cachedOld.chapters.isNullOrEmpty() &&
			!cachedOld.source.isBroken
		val oldDetails = if (needsOldNetworkChapters) {
			runCatchingCancellable {
				mangaRepositoryFactory.create(cachedOld.source).getDetails(cachedOld)
			}.getOrDefault(cachedOld)
		} else {
			cachedOld
		}

		val newDetails = if (newManga.chapters.isNullOrEmpty()) {
			mangaRepositoryFactory.create(newManga.source).getDetails(newManga)
		} else {
			newManga
		}
		mangaDataRepository.storeManga(newDetails, replaceExisting = true)

		val chapterIdMap = if (!oldDetails.chapters.isNullOrEmpty() && !newDetails.chapters.isNullOrEmpty()) {
			mapChapterIds(oldDetails, newDetails)
		} else {
			emptyMap()
		}

		var persistedHistory: HistoryEntity? = null
		var migratedCategoryIds: List<Long> = emptyList()

		database.withTransaction {
			// Favourites: Move (delete old + insert new) or Copy (retain old + add new)
			val favoritesDao = database.getFavouritesDao()
			val oldFavourites = favoritesDao.findAllRaw(oldDetails.id)
			if (oldFavourites.isNotEmpty() && options.migrateCategories) {
				migratedCategoryIds = oldFavourites.map { it.categoryId }.distinct()
				val existingNewCats = favoritesDao.findAllRaw(newDetails.id).associateBy { it.categoryId }
				if (!options.keepOldEntry) {
					favoritesDao.delete(oldDetails.id)
				}
				for (f in oldFavourites) {
					val existing = existingNewCats[f.categoryId]
					if (existing == null) {
						favoritesDao.upsert(f.copy(mangaId = newDetails.id, deletedAt = 0L))
					} else if (existing.deletedAt != 0L || (!existing.isPinned && f.isPinned)) {
						favoritesDao.upsert(
							existing.copy(
								deletedAt = 0L,
								isPinned = existing.isPinned || f.isPinned,
							),
						)
					}
				}
			} else if (!options.keepOldEntry && oldFavourites.isNotEmpty()) {
				favoritesDao.delete(oldDetails.id)
			}

			// Per-manga preferences: safely merge overrides without wiping keep's existing overrides or copying stale branch names
			val preferencesDao = database.getPreferencesDao()
			if (options.migratePrefsAndCover) {
				preferencesDao.find(oldDetails.id)?.let { oldPrefs ->
					val existingNewPrefs = preferencesDao.find(newDetails.id)
					val resolvedCover = resolveCoverForMigration(
						coverUrl = oldPrefs.coverUrlOverride,
						oldMangaId = oldDetails.id,
						newMangaId = newDetails.id,
						keepOldEntry = options.keepOldEntry,
					)
					val mergedScanlators = if (oldDetails.source == newDetails.source) oldPrefs.mergedScanlators else null
					val mergeFlag = if (oldDetails.source == newDetails.source) oldPrefs.mergeScanlators else false
					val merged = if (existingNewPrefs != null) {
						MangaPrefsEntity(
							mangaId = newDetails.id,
							mode = if (existingNewPrefs.mode != 0) existingNewPrefs.mode else oldPrefs.mode,
							cfBrightness = if (existingNewPrefs.cfBrightness != 0f) existingNewPrefs.cfBrightness else oldPrefs.cfBrightness,
							cfContrast = if (existingNewPrefs.cfContrast != 0f) existingNewPrefs.cfContrast else oldPrefs.cfContrast,
							cfInvert = existingNewPrefs.cfInvert || oldPrefs.cfInvert,
							cfGrayscale = existingNewPrefs.cfGrayscale || oldPrefs.cfGrayscale,
							cfBookEffect = existingNewPrefs.cfBookEffect || oldPrefs.cfBookEffect,
							titleOverride = existingNewPrefs.titleOverride ?: oldPrefs.titleOverride,
							coverUrlOverride = existingNewPrefs.coverUrlOverride ?: resolvedCover,
							descriptionOverride = existingNewPrefs.descriptionOverride ?: oldPrefs.descriptionOverride,
							contentRatingOverride = existingNewPrefs.contentRatingOverride ?: oldPrefs.contentRatingOverride,
							mergeScanlators = existingNewPrefs.mergeScanlators || mergeFlag,
							mergedScanlators = existingNewPrefs.mergedScanlators ?: mergedScanlators,
						)
					} else {
						oldPrefs.copy(
							mangaId = newDetails.id,
							coverUrlOverride = resolvedCover,
							mergeScanlators = mergeFlag,
							mergedScanlators = mergedScanlators,
						)
					}
					if (!options.keepOldEntry) {
						preferencesDao.delete(oldDetails.id)
					}
					preferencesDao.upsert(merged)
				}
			} else if (!options.keepOldEntry) {
				preferencesDao.delete(oldDetails.id)
			}

			// Crosswalk bridge transfer without leaving active duplicate ghost rows
			val crosswalkDao = database.getCrosswalkDao()
			crosswalkDao.findBridgeByMangaId(oldDetails.id)?.let { oldBridge ->
				crosswalkDao.upsertBridge(
					oldBridge.copy(
						mangaId = newDetails.id,
						sourceName = newDetails.source.name,
						sourceUrl = newDetails.url,
						title = newDetails.title,
						isPrimary = true,
						isOrphaned = false,
						linkedAt = System.currentTimeMillis(),
					),
				)
				if (!options.keepOldEntry) {
					crosswalkDao.upsertBridge(
						oldBridge.copy(
							isPrimary = false,
							isOrphaned = true,
						),
					)
					crosswalkDao.markPrimaryForMaster(oldBridge.masterWorkId, newDetails.id)
				}
			}

			// Bookmarks, re-pointed safely (never wipe bookmarks when old source had no cached chapters)
			val bookmarksDao = database.getBookmarksDao()
			if (options.migrateBookmarks) {
				val oldBookmarks = bookmarksDao.findAll(oldDetails.id)
				if (oldBookmarks.isNotEmpty() && !oldDetails.chapters.isNullOrEmpty()) {
					val migrated = oldBookmarks.mapNotNull { bookmark ->
						val newChapterId = chapterIdMap[bookmark.chapterId] ?: return@mapNotNull null
						bookmark.copy(mangaId = newDetails.id, chapterId = newChapterId)
					}
					if (!options.keepOldEntry) {
						bookmarksDao.deleteAll(oldDetails.id)
					}
					if (migrated.isNotEmpty()) {
						bookmarksDao.upsert(migrated)
					}
				}
			} else if (!options.keepOldEntry) {
				bookmarksDao.deleteAll(oldDetails.id)
			}

			// History
			val historyDao = database.getHistoryDao()
			if (options.migrateHistory) {
				val oldHistory = historyDao.find(oldDetails.id)
				if (oldHistory != null) {
					val newHistory = makeNewHistory(oldDetails, newDetails, oldHistory)
					if (!options.keepOldEntry) {
						historyDao.delete(oldDetails.id)
					}
					historyDao.upsert(newHistory)
					persistedHistory = newHistory
				}
			} else if (!options.keepOldEntry) {
				historyDao.delete(oldDetails.id)
			}

			// Reading stats (must follow HistoryEntity upsert because StatsEntity FK references history.manga_id)
			if (options.migrateHistory) {
				val statsDao = database.getStatsDao()
				for (stat in statsDao.findAll(oldDetails.id)) {
					statsDao.upsert(stat.copy(mangaId = newDetails.id))
				}
			}

			// Where Was I? AI recap preservation
			val recapDao = database.getMangaAiRecapDao()
			if (recapDao.find(newDetails.id) == null) {
				recapDao.find(oldDetails.id)?.let { oldRecap ->
					val mappedLastChapterId = chapterIdMap[oldRecap.lastChapterId]
						?: persistedHistory?.chapterId
						?: oldRecap.lastChapterId
					recapDao.upsert(
						oldRecap.copy(
							mangaId = newDetails.id,
							lastChapterId = mappedLastChapterId,
						),
					)
				}
			}
			if (!options.keepOldEntry) {
				recapDao.delete(oldDetails.id)
			}

			// Update tracker row + Feed logs
			val tracksDao = database.getTracksDao()
			val trackLogsDao = database.getTrackLogsDao()
			if (options.migrateTrackers) {
				val oldTrack = tracksDao.find(oldDetails.id)
				if (oldTrack != null) {
					val preferredBranch = newDetails.getPreferredBranch(null)
					val branchChapters = newDetails.getChapters(preferredBranch).ifEmpty { newDetails.chapters.orEmpty() }
					val lastChapter = branchChapters.lastOrNull()
					val newTrack = TrackEntity(
						mangaId = newDetails.id,
						lastChapterId = lastChapter?.id ?: 0L,
						newChapters = 0,
						lastCheckTime = System.currentTimeMillis(),
						lastChapterDate = lastChapter?.uploadDate ?: 0L,
						lastResult = TrackEntity.RESULT_EXTERNAL_MODIFICATION,
						lastError = null,
					)
					if (!options.keepOldEntry) {
						tracksDao.delete(oldDetails.id)
					}
					tracksDao.upsert(newTrack)
				}
				if (!options.keepOldEntry) {
					trackLogsDao.migrateMangaId(oldDetails.id, newDetails.id)
				}
			} else if (!options.keepOldEntry) {
				tracksDao.delete(oldDetails.id)
			}

			// Scrobblings: re-key locally in SQLite so offline/429 errors never destroy tracker links
			val scrobblingDao = database.getScrobblingDao()
			val oldScrobblings = scrobblingDao.findAll(oldDetails.id)
			if (options.migrateTrackers && oldScrobblings.isNotEmpty()) {
				val existingNewScrobbles = scrobblingDao.findAll(newDetails.id).mapTo(HashSet()) { it.scrobbler }
				for (s in oldScrobblings) {
					if (s.scrobbler !in existingNewScrobbles) {
						scrobblingDao.upsert(
							ScrobblingEntity(
								scrobbler = s.scrobbler,
								id = s.id,
								mangaId = newDetails.id,
								targetId = s.targetId,
								status = s.status,
								chapter = s.chapter,
								comment = s.comment,
								rating = s.rating,
							),
						)
					}
					if (!options.keepOldEntry) {
						scrobblingDao.delete(s.scrobbler, oldDetails.id)
					}
				}
			} else if (!options.keepOldEntry) {
				for (s in oldScrobblings) {
					scrobblingDao.delete(s.scrobbler, oldDetails.id)
				}
			}
		}

		// Transfer SharedPreferences-backed pins and per-manga chapter sort order
		if (options.migrateCategories && !options.keepOldEntry) {
			for (catId in migratedCategoryIds) {
				val pinned = settings.getPinnedFavourites(catId)
				if (oldDetails.id in pinned) {
					val updatedPins = pinned.map { id -> if (id == oldDetails.id) newDetails.id else id }.distinct()
					settings.setPinnedFavourites(catId, updatedPins)
				}
			}
		}
		if (options.migratePrefsAndCover && settings.getChaptersSortOrder(newDetails.id) == ChaptersSortOrder.SOURCE) {
			val oldSort = settings.getChaptersSortOrder(oldDetails.id)
			if (oldSort != ChaptersSortOrder.SOURCE) {
				settings.setChaptersSortOrder(newDetails.id, oldSort)
			}
		}

		// Optional remote tracker progress push (non-destructive; never unlinks local scrobblings on failure)
		if (options.migrateTrackers && options.syncRemoteScrobblers && persistedHistory != null) {
			val enabledScrobblers = scrobblersProvider.get().filter { it.isEnabled }
			for (scrobbler in enabledScrobblers) {
				runCatchingCancellable {
					scrobbler.scrobble(manga = newDetails, chapterId = persistedHistory.chapterId)
				}
			}
		}

		progressUpdateUseCase(newDetails)
	}

	private fun resolveCoverForMigration(
		coverUrl: String?,
		oldMangaId: Long,
		newMangaId: Long,
		keepOldEntry: Boolean,
	): String? {
		if (coverUrl.isNullOrBlank() || !keepOldEntry) return coverUrl
		val path = runCatching { Uri.parse(coverUrl).path }.getOrNull() ?: return coverUrl
		val srcFile = File(path)
		val prefix = "cover_${oldMangaId}_"
		if (!srcFile.isFile || !srcFile.name.startsWith(prefix)) return coverUrl
		val ext = srcFile.extension.ifBlank { "webp" }
		val destFile = File(srcFile.parentFile, "cover_${newMangaId}_${System.currentTimeMillis()}.$ext")
		return runCatching {
			srcFile.copyTo(destFile, overwrite = true)
			Uri.fromFile(destFile).toString()
		}.getOrDefault(coverUrl)
	}

	private fun makeNewHistory(
		oldManga: Manga,
		newManga: Manga,
		history: HistoryEntity,
	): HistoryEntity {
		check(!newManga.chapters.isNullOrEmpty()) { "${newManga.title} has no chapters on the new source" }
		if (oldManga.chapters.isNullOrEmpty()) {
			val branch = newManga.getPreferredBranch(null)
			val chapters = newManga.getChapters(branch).ifEmpty { newManga.chapters.orEmpty() }
			val currentChapter =
				if (history.percent in 0f..1f) {
					chapters[(chapters.lastIndex * history.percent).toInt().coerceIn(0, chapters.lastIndex)]
				} else {
					chapters.first()
				}
			return HistoryEntity(
				mangaId = newManga.id,
				createdAt = history.createdAt,
				updatedAt = history.updatedAt,
				chapterId = currentChapter.id,
				page = history.page,
				scroll = history.scroll,
				percent = history.percent,
				deletedAt = 0,
				chaptersCount = chapters.count { it.branch == currentChapter.branch },
			)
		}
		val branch = oldManga.getPreferredBranch(history.toMangaHistory())
		val oldChapters = oldManga.getChapters(branch).ifEmpty { oldManga.chapters.orEmpty() }
		var index = oldChapters.indexOfFirst { it.id == history.chapterId }
		if (index < 0) {
			index = if (history.percent in 0f..1f) {
				(oldChapters.lastIndex * history.percent).toInt().coerceIn(0, oldChapters.lastIndex)
			} else {
				0
			}
		}
		val newChapters = newManga.chapters.orEmpty().groupBy { it.branch }
		val newBranch = if (newChapters.containsKey(branch)) branch else newManga.getPreferredBranch(null)
		val branchChapters = newChapters[newBranch].orEmpty().ifEmpty { newManga.chapters.orEmpty() }
		val oldChapter = oldChapters[index]
		val matchedChapter = branchChapters.findBestMatch(oldChapter)
			?: branchChapters.findNearestLeq(oldChapter.number)
			?: branchChapters.getOrNull(index.coerceAtMost(branchChapters.lastIndex))
			?: branchChapters.first()

		return HistoryEntity(
			mangaId = newManga.id,
			createdAt = history.createdAt,
			updatedAt = history.updatedAt,
			chapterId = matchedChapter.id,
			page = history.page,
			scroll = history.scroll,
			percent = history.percent,
			deletedAt = 0,
			chaptersCount = branchChapters.size,
		)
	}

	private fun mapChapterIds(
		oldManga: Manga,
		newManga: Manga,
	): Map<Long, Long> {
		val newChapters = newManga.chapters
		if (newChapters.isNullOrEmpty()) return emptyMap()

		val preferredBranch = newManga.getPreferredBranch(null)
		val orderedNew = newChapters.sortedBy { it.branch != preferredBranch }
		val byVolAndNum = HashMap<Pair<Int, Float>, Long>(orderedNew.size)
		val byNumberOnly = HashMap<Float, Long>(orderedNew.size)
		val byNormalizedTitle = HashMap<String, Long>(orderedNew.size)

		for (chapter in orderedNew) {
			if (chapter.number >= 0f) {
				byVolAndNum.putIfAbsent(chapter.volume to chapter.number, chapter.id)
				byNumberOnly.putIfAbsent(chapter.number, chapter.id)
			}
			val normTitle = normalizeChapterTitle(chapter.title)
			if (normTitle.length >= 3) {
				byNormalizedTitle.putIfAbsent(normTitle, chapter.id)
			}
		}
		val oldChapters = oldManga.chapters ?: return emptyMap()
		val result = HashMap<Long, Long>(oldChapters.size)
		for (chapter in oldChapters) {
			val mapped = (if (chapter.number >= 0f) byVolAndNum[chapter.volume to chapter.number] ?: byNumberOnly[chapter.number] else null)
				?: normalizeChapterTitle(chapter.title).takeIf { it.length >= 3 }?.let(byNormalizedTitle::get)
			mapped?.let { result[chapter.id] = it }
		}
		return result
	}

	private fun List<MangaChapter>.findBestMatch(target: MangaChapter): MangaChapter? {
		findMatchingChapter(this, target.volume, target.number)?.let { return it }
		val targetTitle = normalizeChapterTitle(target.title)
		if (targetTitle.length >= 3) {
			firstOrNull { normalizeChapterTitle(it.title) == targetTitle }?.let { return it }
		}
		return null
	}

	private fun List<MangaChapter>.findNearestLeq(targetNumber: Float): MangaChapter? {
		if (targetNumber < 0f) return null
		val numbered = filter { it.number >= 0f }
		return numbered.filter { it.number <= targetNumber }
			.minByOrNull { abs(targetNumber - it.number) }
	}

	private fun normalizeChapterTitle(raw: String?): String =
		raw.orEmpty().trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, " ")

	companion object {
		private val WHITESPACE_REGEX = Regex("\\s+")

		internal fun findMatchingChapter(
			chapters: List<MangaChapter>,
			volume: Int,
			number: Float,
		): MangaChapter? {
			if (number < 0f) return null
			return chapters.firstOrNull { it.volume == volume && it.number == number }
				?: chapters.firstOrNull { it.number == number }
		}
	}
}
