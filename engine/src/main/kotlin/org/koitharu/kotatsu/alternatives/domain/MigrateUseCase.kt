package org.koitharu.kotatsu.alternatives.domain

import androidx.room.withTransaction
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.model.getPreferredBranch
import org.koitharu.kotatsu.core.model.isBroken
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.details.domain.ProgressUpdateUseCase
import org.koitharu.kotatsu.history.data.HistoryEntity
import org.koitharu.kotatsu.history.data.toMangaHistory
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.Scrobbler
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingStatus
import org.koitharu.kotatsu.tracker.data.TrackEntity
import javax.inject.Inject
import javax.inject.Provider

data class MigrationOptions(
	val keepOldEntry: Boolean = false,
	val migrateHistory: Boolean = true,
	val migrateBookmarks: Boolean = true,
	val migrateCategories: Boolean = true,
	val migrateTrackers: Boolean = true,
	val migratePrefsAndCover: Boolean = true,
)

class MigrateUseCase
@Inject
constructor(
	private val mangaRepositoryFactory: MangaRepository.Factory,
	private val mangaDataRepository: MangaDataRepository,
	private val database: MangaDatabase,
	private val progressUpdateUseCase: ProgressUpdateUseCase,
	private val scrobblersProvider: Provider<Set<@JvmSuppressWildcards Scrobbler>>,
) {
	/**
	 * @param migrateProgress when false the new manga simply takes the old one's place in the library:
	 * favourites and per-manga preferences still move, but reading history, bookmarks, the update
	 * tracker and scrobbler links are dropped along with the entry being replaced.
	 */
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
		val needsOldChapters = (options.migrateHistory || options.migrateBookmarks) &&
			oldManga.chapters.isNullOrEmpty() &&
			!oldManga.source.isBroken
		val oldDetails = if (needsOldChapters) {
			runCatchingCancellable {
				mangaRepositoryFactory.create(oldManga.source).getDetails(oldManga)
			}.getOrDefault(oldManga)
		} else {
			oldManga
		}
		val newDetails = if (newManga.chapters.isNullOrEmpty()) {
			mangaRepositoryFactory.create(newManga.source).getDetails(newManga)
		} else {
			newManga
		}
		mangaDataRepository.storeManga(newDetails, replaceExisting = true)

		// Snapshot scrobbling state outside the SQLite transaction so slow/failing remote HTTP calls
		// never hold the Room write lock or roll back the local migration.
		val enabledScrobblers = scrobblersProvider.get().filter { it.isEnabled }
		val prevScrobbles = ArrayList<Pair<Scrobbler, ScrobblingInfo?>>(enabledScrobblers.size)
		for (scrobbler in enabledScrobblers) {
			val prev = if (options.migrateTrackers) {
				runCatchingCancellable { scrobbler.getScrobblingInfoOrNull(oldDetails.id) }.getOrNull()
			} else {
				null
			}
			prevScrobbles += scrobbler to prev
		}

		var persistedHistory: HistoryEntity? = null
		database.withTransaction {
			// Favourites: Move (delete old + insert new) or Copy (retain old + add new)
			val favoritesDao = database.getFavouritesDao()
			val oldFavourites = favoritesDao.findAllRaw(oldDetails.id)
			if (oldFavourites.isNotEmpty() && options.migrateCategories) {
				if (!options.keepOldEntry) {
					favoritesDao.delete(oldDetails.id)
				}
				for (f in oldFavourites) {
					favoritesDao.upsert(f.copy(mangaId = newDetails.id))
				}
			} else if (!options.keepOldEntry && oldFavourites.isNotEmpty()) {
				favoritesDao.delete(oldDetails.id)
			}

			// Per-manga preferences: reading mode, colour filter, title/cover overrides
			val preferencesDao = database.getPreferencesDao()
			if (options.migratePrefsAndCover) {
				preferencesDao.find(oldDetails.id)?.let { prefs ->
					if (!options.keepOldEntry) {
						preferencesDao.delete(oldDetails.id)
					}
					preferencesDao.upsert(prefs.copy(mangaId = newDetails.id))
				}
			} else if (!options.keepOldEntry) {
				preferencesDao.delete(oldDetails.id)
			}

			// Crosswalk bridge transfer so library canonical mapping follows the new source entry
			val crosswalkDao = database.getCrosswalkDao()
			crosswalkDao.findBridgeByMangaId(oldDetails.id)?.let { oldBridge ->
				crosswalkDao.upsertBridge(
					oldBridge.copy(
						mangaId = newDetails.id,
						sourceName = newDetails.source.name,
						sourceUrl = newDetails.url,
						title = newDetails.title,
						isOrphaned = false,
						linkedAt = System.currentTimeMillis(),
					),
				)
				if (!options.keepOldEntry) {
					crosswalkDao.markPrimaryForMaster(oldBridge.masterWorkId, newDetails.id)
				}
			}

			// Bookmarks, re-pointed at the matching chapter of the new source
			val bookmarksDao = database.getBookmarksDao()
			if (options.migrateBookmarks) {
				val oldBookmarks = bookmarksDao.findAll(oldDetails.id)
				if (oldBookmarks.isNotEmpty()) {
					val chapterIds = mapChapterIds(oldDetails, newDetails)
					val migrated = oldBookmarks.mapNotNull { bookmark ->
						val newChapterId = chapterIds[bookmark.chapterId] ?: return@mapNotNull null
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

			// Update tracker row
			val tracksDao = database.getTracksDao()
			if (options.migrateTrackers) {
				val oldTrack = tracksDao.find(oldDetails.id)
				if (oldTrack != null) {
					val lastChapter = newDetails.chapters?.lastOrNull()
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
			} else if (!options.keepOldEntry) {
				tracksDao.delete(oldDetails.id)
			}
		}

		// Sync remote scrobblers cleanly outside the SQLite transaction
		for ((scrobbler, prevInfo) in prevScrobbles) {
			runCatchingCancellable {
				if (!options.migrateTrackers) {
					if (!options.keepOldEntry) {
						scrobbler.unregisterScrobbling(oldDetails.id)
					}
					return@runCatchingCancellable
				}
				if (prevInfo == null) return@runCatchingCancellable
				val status = prevInfo.status ?: when {
					persistedHistory == null -> ScrobblingStatus.PLANNED
					persistedHistory.percent == 1f -> ScrobblingStatus.COMPLETED
					else -> ScrobblingStatus.READING
				}
				if (!options.keepOldEntry) {
					scrobbler.unregisterScrobbling(oldDetails.id)
				}
				scrobbler.linkManga(newDetails.id, prevInfo.targetId, status)
				scrobbler.updateScrobblingInfo(
					mangaId = newDetails.id,
					rating = prevInfo.rating,
					status = status,
					comment = prevInfo.comment,
				)
				persistedHistory?.let { nh ->
					scrobbler.scrobble(
						manga = newDetails,
						chapterId = nh.chapterId,
					)
				}
			}
		}
		progressUpdateUseCase(newDetails)
	}

	private fun makeNewHistory(
		oldManga: Manga,
		newManga: Manga,
		history: HistoryEntity,
	): HistoryEntity {
		// Nothing to point the progress at: fail the migration (the transaction rolls back and the old
		// entry stays intact) rather than migrating it with its reading history silently dropped.
		check(!newManga.chapters.isNullOrEmpty()) { "${newManga.title} has no chapters on the new source" }
		if (oldManga.chapters.isNullOrEmpty()) { // probably broken manga/source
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
			index =
				if (history.percent in 0f..1f) {
					(oldChapters.lastIndex * history.percent).toInt().coerceIn(0, oldChapters.lastIndex)
				} else {
					0
				}
		}
		val newChapters = newManga.chapters.orEmpty().groupBy { it.branch }
		val newBranch =
			if (newChapters.containsKey(branch)) {
				branch
			} else {
				newManga.getPreferredBranch(null)
			}
		val branchChapters = newChapters[newBranch].orEmpty().ifEmpty { newManga.chapters.orEmpty() }
		val oldChapter = oldChapters[index]
		val newChapterId = (branchChapters.findByNumber(oldChapter.volume, oldChapter.number)
			?: branchChapters.getOrNull(index)
			?: branchChapters.last()).id

		return HistoryEntity(
			mangaId = newManga.id,
			createdAt = history.createdAt,
			updatedAt = history.updatedAt,
			chapterId = newChapterId,
			page = history.page,
			scroll = history.scroll,
			// Keep the progress the reader already earned; the equivalent chapter was just found above,
			// so resetting it here would wipe the progress bar for no reason.
			percent = history.percent,
			deletedAt = 0,
			chaptersCount = branchChapters.size,
		)
	}

	/**
	 * Old chapter id -> new chapter id, matched by volume and chapter number across every branch.
	 * Chapters with no counterpart are simply absent, so callers drop whatever hangs off them.
	 */
	private fun mapChapterIds(
		oldManga: Manga,
		newManga: Manga,
	): Map<Long, Long> {
		val newChapters = newManga.chapters
		if (newChapters.isNullOrEmpty()) {
			return emptyMap()
		}
		val byVolAndNum = HashMap<Pair<Int, Float>, Long>(newChapters.size)
		val byNumberOnly = HashMap<Float, Long>(newChapters.size)
		for (chapter in newChapters) {
			if (chapter.number > 0f) {
				byVolAndNum.putIfAbsent(chapter.volume to chapter.number, chapter.id)
				byNumberOnly.putIfAbsent(chapter.number, chapter.id)
			}
		}
		val oldChapters = oldManga.chapters ?: return emptyMap()
		val result = HashMap<Long, Long>(oldChapters.size)
		for (chapter in oldChapters) {
			val mapped = byVolAndNum[chapter.volume to chapter.number]
				?: if (chapter.number > 0f) byNumberOnly[chapter.number] else null
			mapped?.let { result[chapter.id] = it }
		}
		return result
	}

	private fun List<MangaChapter>.findByNumber(
		volume: Int,
		number: Float,
	): MangaChapter? = findMatchingChapter(this, volume, number)

	companion object {
		internal fun findMatchingChapter(
			chapters: List<MangaChapter>,
			volume: Int,
			number: Float,
		): MangaChapter? {
			if (number <= 0f) return null
			return chapters.firstOrNull { it.volume == volume && it.number == number }
				?: chapters.firstOrNull { it.number == number }
		}
	}
}
