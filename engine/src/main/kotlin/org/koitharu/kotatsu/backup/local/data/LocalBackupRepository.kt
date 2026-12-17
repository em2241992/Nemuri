package org.koitharu.kotatsu.backup.local.data

import android.content.Context
import androidx.core.content.edit
import androidx.room.withTransaction
import dagger.Reusable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.serializer
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.backup.local.data.model.BackupIndex
import org.koitharu.kotatsu.backup.local.data.model.BackupPrimitive
import org.koitharu.kotatsu.backup.local.data.model.BookmarkBackup
import org.koitharu.kotatsu.backup.local.data.model.CategoryBackup
import org.koitharu.kotatsu.backup.local.data.model.ChapterBackup
import org.koitharu.kotatsu.backup.local.data.model.FavouriteBackup
import org.koitharu.kotatsu.backup.local.data.model.FeedBackup
import org.koitharu.kotatsu.backup.local.data.model.FeedLogBackup
import org.koitharu.kotatsu.backup.local.data.model.HistoryBackup
import org.koitharu.kotatsu.backup.local.data.model.MangaBackup
import org.koitharu.kotatsu.backup.local.data.model.MangaPrefsBackup
import org.koitharu.kotatsu.backup.local.data.model.MangaPrefsDataBackup
import org.koitharu.kotatsu.backup.local.data.model.MangaWithChaptersBackup
import org.koitharu.kotatsu.backup.local.data.model.ScrobblingBackup
import org.koitharu.kotatsu.backup.local.data.model.SourceSettingsBackup
import org.koitharu.kotatsu.backup.local.data.model.StatsBackup
import org.koitharu.kotatsu.backup.local.data.model.TrackBackup
import org.koitharu.kotatsu.backup.local.domain.BackupSection
import org.koitharu.kotatsu.backup.local.domain.CustomCoverCodec
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.MangaPrefsEntity
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.SourceSettings
import org.koitharu.kotatsu.core.util.CompositeResult
import org.koitharu.kotatsu.core.util.progress.Progress
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.reader.data.TapGridSettings
import org.koitharu.kotatsu.sync.data.db.SyncTriggers
import org.koitharu.kotatsu.sync.data.model.FeedKeys
import org.nemuri.app.core.crosswalk.BridgeSourceMangaEntity
import org.nemuri.app.core.crosswalk.MasterCrosswalkEntity
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject

@Reusable
class LocalBackupRepository @Inject constructor(
	@ApplicationContext private val context: Context,
	private val database: MangaDatabase,
	private val settings: AppSettings,
	private val tapGridSettings: TapGridSettings,
	private val coverCodec: CustomCoverCodec,
) {

	private val json = Json {
		allowSpecialFloatingPointValues = true
		coerceInputValues = true
		encodeDefaults = true
		ignoreUnknownKeys = true
		useAlternativeNames = false
		classDiscriminator = "_t"
	}

	suspend fun createBackup(
		output: ZipOutputStream,
		progress: FlowCollector<Progress>?,
	) {
		val sections = BackupSection.entries
		progress?.emit(Progress.INDETERMINATE)
		var commonProgress = Progress(0, sections.size)
		for (section in sections) {
			when (section) {
				BackupSection.INDEX -> output.writeJsonArray(
					section = BackupSection.INDEX,
					data = flowOf(BackupIndex()),
					serializer = serializer(),
				)

				BackupSection.HISTORY -> output.writeJsonArray(
					section = BackupSection.HISTORY,
					data = database.getHistoryDao().dump().map(::HistoryBackup),
					serializer = serializer(),
				)

				BackupSection.CATEGORIES -> {
					val uids = database.getSyncDao().findRows(SyncTriggers.CATEGORIES).associate { it.pk to it.syncKey }
					output.writeJsonArray(
						section = BackupSection.CATEGORIES,
						data = database.getFavouriteCategoriesDao().findAll().asFlow().map {
							CategoryBackup(it, uids[it.categoryId.toString()])
						},
						serializer = serializer(),
					)
				}

				BackupSection.FAVOURITES -> output.writeJsonArray(
					section = BackupSection.FAVOURITES,
					data = database.getFavouritesDao().dump().map(::FavouriteBackup),
					serializer = serializer(),
				)

				BackupSection.BOOKMARKS -> output.writeJsonArray(
					section = BackupSection.BOOKMARKS,
					data = database.getBookmarksDao().dump().map { (manga, bookmarks) ->
						BookmarkBackup(manga, bookmarks)
					},
					serializer = serializer(),
				)

				BackupSection.SETTINGS -> output.writeJsonObject(
					section = BackupSection.SETTINGS,
					data = dumpAppSettings(),
					serializer = serializer(),
				)

				BackupSection.SETTINGS_READER_GRID -> output.writeJsonObject(
					section = BackupSection.SETTINGS_READER_GRID,
					data = dumpReaderGridSettings(),
					serializer = serializer(),
				)

				BackupSection.SOURCE_SETTINGS -> output.writeJsonArray(
					section = BackupSection.SOURCE_SETTINGS,
					data = dumpSourceSettings().asFlow(),
					serializer = serializer(),
				)

				BackupSection.SCROBBLING -> output.writeJsonArray(
					section = BackupSection.SCROBBLING,
					data = database.getScrobblingDao().dumpEnabled().map(::ScrobblingBackup),
					serializer = serializer(),
				)

				BackupSection.STATS -> output.writeJsonArray(
					section = BackupSection.STATS,
					data = database.getStatsDao().dumpEnabled().map(::StatsBackup),
					serializer = serializer(),
				)

				BackupSection.CHAPTERS -> output.writeJsonArray(
					section = BackupSection.CHAPTERS,
					data = dumpMangaChapters(),
					serializer = serializer(),
				)

				BackupSection.FEED -> output.writeJsonObject(
					section = BackupSection.FEED,
					data = dumpFeed(),
					serializer = serializer(),
				)

				BackupSection.MANGA_PREFS -> output.writeJsonArray(
					section = BackupSection.MANGA_PREFS,
					data = dumpMangaPrefs(),
					serializer = serializer(),
				)
			}
			progress?.emit(commonProgress)
			commonProgress++
		}
		runCatchingCancellable {
			val nemuriState = dumpNemuriState()
			output.putNextEntry(ZipEntry(NEMURI_STATE_ENTRY))
			try {
				json.encodeToStream(serializer<NemuriStateBackup>(), nemuriState, output)
			} finally {
				output.closeEntry()
				output.flush()
			}
		}
		progress?.emit(commonProgress)
	}

	suspend fun restoreBackup(
		input: ZipInputStream,
		sections: Set<BackupSection>,
		progress: FlowCollector<Progress>?,
	): CompositeResult {
		progress?.emit(Progress.INDETERMINATE)
		var commonProgress = Progress(0, sections.size)
		var entry = input.nextEntry
		var result = CompositeResult.EMPTY
		while (entry != null) {
			if (entry.name.equals(NEMURI_STATE_ENTRY, ignoreCase = true)) {
				result += runCatchingCancellable {
					restoreNemuriState(input)
				}.getOrElse { CompositeResult.EMPTY + Result.failure<Unit>(it) }
				input.closeEntry()
				entry = input.nextEntry
				continue
			}
			val section = BackupSection.of(entry)
			if (section in sections) {
				// A broken section (unreadable record, bad JSON) costs only itself, never the sections after it
				result += runCatchingCancellable {
					when (section) {
						BackupSection.INDEX -> CompositeResult.EMPTY

						BackupSection.HISTORY -> input.readJsonArray<HistoryBackup>(serializer()).restoreToDb {
							upsertMangaBackup(it.manga)
							getHistoryDao().upsert(it.toEntity())
						}

						BackupSection.CATEGORIES -> input.readJsonArray<CategoryBackup>(serializer()).restoreToDb {
							getFavouriteCategoriesDao().upsert(it.toEntity())
							it.uid?.let { uid -> getSyncDao().setKey(SyncTriggers.CATEGORIES, it.categoryId.toString(), uid) }
						}

						BackupSection.FAVOURITES -> input.readJsonArray<FavouriteBackup>(serializer()).restoreToDb {
							upsertMangaBackup(it.manga)
							getFavouritesDao().upsert(it.toEntity())
						}

						BackupSection.BOOKMARKS -> input.readJsonArray<BookmarkBackup>(serializer()).restoreToDb {
							upsertMangaBackup(it.manga)
							if (it.bookmarks.isNotEmpty()) {
								getBookmarksDao().upsert(it.bookmarks.map { b -> b.toEntity() })
							}
						}

						BackupSection.SETTINGS -> restoreAppSettings(input)
						BackupSection.SETTINGS_READER_GRID -> restoreReaderGridSettings(input)

						BackupSection.SOURCE_SETTINGS -> restoreSourceSettings(input)

						BackupSection.SCROBBLING -> input.readJsonArray<ScrobblingBackup>(serializer()).restoreToDb {
							if (getMangaDao().contains(it.mangaId)) {
								getScrobblingDao().upsert(it.toEntity())
							}
						}

						BackupSection.STATS -> input.readJsonArray<StatsBackup>(serializer()).restoreToDb {
							getStatsDao().upsert(it.toEntity())
						}

						BackupSection.CHAPTERS -> input.readJsonArray<MangaWithChaptersBackup>(serializer())
							.restoreToDb {
								upsertMangaBackup(it.manga)
								getChaptersDao().replaceAll(it.manga.id, it.chapters.map { c -> c.toEntity() })
							}

						BackupSection.FEED -> restoreFeed(input)

						BackupSection.MANGA_PREFS -> restoreMangaPrefs(input)

						null -> CompositeResult.EMPTY
					}
				}.getOrElse { CompositeResult.EMPTY + Result.failure<Unit>(it) }
				progress?.emit(commonProgress)
				commonProgress++
			}
			input.closeEntry()
			entry = input.nextEntry
		}
		// Run after the whole archive is applied so favourites are already restored and the
		// emptiness check is accurate.
		if (BackupSection.CATEGORIES in sections) {
			removeEmptyReadLaterCategory()
		}
		progress?.emit(commonProgress)
		return result
	}

	private suspend fun <T> ZipOutputStream.writeJsonArray(
		section: BackupSection,
		data: Flow<T>,
		serializer: SerializationStrategy<T>,
	) {
		data.onStart {
			putNextEntry(ZipEntry(section.entryName))
			write("[")
		}.onCompletion { error ->
			if (error == null) {
				write("]")
			}
			closeEntry()
			flush()
		}.collectIndexed { index, value ->
			if (index > 0) {
				write(",")
			}
			json.encodeToStream(serializer, value, this)
		}
	}

	private fun <T> ZipOutputStream.writeJsonObject(
		section: BackupSection,
		data: T,
		serializer: SerializationStrategy<T>,
	) {
		putNextEntry(ZipEntry(section.entryName))
		try {
			json.encodeToStream(serializer, data, this)
		} finally {
			closeEntry()
			flush()
		}
	}

	private fun <T> InputStream.readJsonArray(
		serializer: DeserializationStrategy<T>,
	): Sequence<T> = json.decodeToSequence(this, serializer, DecodeSequenceMode.ARRAY_WRAPPED)

	private fun OutputStream.write(str: String) = write(str.toByteArray())

	private fun dumpAppSettings(): Map<String, BackupPrimitive> {
		val map = settings.getAllValues().toMutableMap()
		map.keys.removeAll(AppSettings.SENSITIVE_BACKUP_KEYS)
		map.keys.removeAll(AppSettings.BACKUP_LOCAL_KEYS)
		return map.mapNotNullToBackupValues()
	}

	private fun dumpReaderGridSettings(): Map<String, BackupPrimitive> {
		return tapGridSettings.getAllValues().mapNotNullToBackupValues()
	}

	private fun dumpSourceSettings(): List<SourceSettingsBackup> {
		val files = File(context.applicationInfo.dataDir, "shared_prefs").list().orEmpty()
			.map { it.removeSuffix(".xml") }
			.filter { SourceSettings.isSourcePrefsFile(it) }
			.sorted()
		return files.mapNotNull { file ->
			val map = context.getSharedPreferences(file, Context.MODE_PRIVATE).all.mapNotNullToBackupValues()
			if (map.isEmpty()) null else SourceSettingsBackup(source = file, values = map, file = file)
		}
	}

	private fun dumpMangaChapters(): Flow<MangaWithChaptersBackup> = flow {
		val mangaDao = database.getMangaDao()
		val chaptersDao = database.getChaptersDao()
		for (mangaId in chaptersDao.findLibraryMangaIds()) {
			val manga = mangaDao.find(mangaId) ?: continue
			emit(
				MangaWithChaptersBackup(
					manga = MangaBackup(manga),
					chapters = chaptersDao.findAll(mangaId).map(::ChapterBackup),
				),
			)
		}
	}

	private suspend fun dumpFeed(): FeedBackup {
		val mangaDao = database.getMangaDao()
		val mangaCache = HashMap<Long, MangaBackup?>()
		suspend fun mangaOf(id: Long): MangaBackup? =
			mangaCache.getOrPut(id) { mangaDao.find(id)?.let(::MangaBackup) }
		val tracks = database.getTracksDao().findAllForSync().mapNotNull { entity ->
			mangaOf(entity.mangaId)?.let { TrackBackup(entity, it) }
		}
		val logs = database.getTrackLogsDao().findAllForSync().mapNotNull { entity ->
			mangaOf(entity.mangaId)?.let { FeedLogBackup(entity, it) }
		}
		return FeedBackup(tracks = tracks, logs = logs)
	}

	private fun dumpMangaPrefs(): Flow<MangaPrefsBackup> = flow {
		val mangaDao = database.getMangaDao()
		for (entity in database.getPreferencesDao().findAll()) {
			val manga = mangaDao.find(entity.mangaId) ?: continue
			val cover = coverCodec.read(entity.coverUrlOverride)
			emit(
				MangaPrefsBackup(
					manga = MangaBackup(manga),
					prefs = MangaPrefsDataBackup(
						entity = entity,
						coverData = cover?.data,
						coverFileExtension = cover?.extension,
					),
				),
			)
		}
	}

	private suspend fun restoreFeed(input: InputStream): CompositeResult {
		return runCatchingCancellable {
			val backup = json.decodeFromStream<FeedBackup>(input)
			val logsDao = database.getTrackLogsDao()
			// Local log ids are per-device autoincrement, so match by the stable cross-device
			// identity (manga id + chapters) to keep repeated restores from duplicating the feed.
			val existing = logsDao.findAllForSync()
				.mapTo(HashSet()) { FeedKeys.of(it.mangaId, it.chapterIds, it.chapters) }
			database.withTransaction {
				for (track in backup.tracks) {
					database.upsertMangaBackup(track.manga)
					database.getTracksDao().upsert(track.toEntity())
				}
				for (log in backup.logs) {
					if (!existing.add(FeedKeys.of(log.mangaId, log.chapterIds, log.chapters))) {
						continue
					}
					database.upsertMangaBackup(log.manga)
					logsDao.insert(log.toEntity())
				}
			}
		}.let { CompositeResult.EMPTY + it }
	}

	private suspend fun restoreMangaPrefs(input: InputStream): CompositeResult =
		input.readJsonArray<MangaPrefsBackup>(serializer()).restoreEach { item ->
			val prefs = item.prefs
			val currentCover = database.getPreferencesDao().find(prefs.mangaId)?.coverUrlOverride
			val resolvedCover = when {
				prefs.coverData != null -> coverCodec.materialize(
					mangaId = prefs.mangaId,
					coverData = prefs.coverData,
					coverFileExtension = prefs.coverFileExtension,
					previousUrl = currentCover,
				) ?: currentCover

				// A local file path from another device is unusable here — keep what we have.
				coverCodec.isPortableCoverUrl(prefs.coverUrlOverride) -> prefs.coverUrlOverride
				else -> currentCover
			}
			database.withTransaction {
				database.upsertMangaBackup(item.manga)
				database.getPreferencesDao().upsert(prefs.toEntity(resolvedCover))
			}
		}

	// The built-in "Read later" category is pre-populated on DB creation and dumped into every
	// backup (even when empty), so a restore always brings it back. An empty read-later carries no
	// data worth keeping, so drop it after restore; a populated one is left untouched.
	private suspend fun removeEmptyReadLaterCategory() {
		runCatchingCancellable {
			val readLaterTitle = context.getString(R.string.read_later)
			val dao = database.getFavouriteCategoriesDao()
			val readLater = dao.findAll().firstOrNull { it.title == readLaterTitle } ?: return
			if (database.getFavouritesDao().findAll(readLater.categoryId.toLong()).isEmpty()) {
				dao.delete(readLater.categoryId.toLong())
			}
		}
	}

	private suspend fun MangaDatabase.upsertMangaBackup(manga: MangaBackup) {
		val tags = manga.tags.map { it.toEntity() }
		if (tags.isNotEmpty()) {
			getTagsDao().upsert(tags)
		}
		getMangaDao().upsert(manga.toEntity(), tags)
	}

	private suspend inline fun <T> Sequence<T>.restoreToDb(
		crossinline block: suspend MangaDatabase.(T) -> Unit,
	): CompositeResult {
		var acc = CompositeResult.EMPTY
		val buffer = ArrayList<T>(200)
		val decoded = runCatchingCancellable {
			for (item in this) {
				buffer += item
				if (buffer.size >= 200) {
					acc += flushRestoreBatch(buffer, block)
					buffer.clear()
				}
			}
			if (buffer.isNotEmpty()) {
				acc += flushRestoreBatch(buffer, block)
				buffer.clear()
			}
		}
		return acc + decoded
	}

	private suspend inline fun <T> flushRestoreBatch(
		batch: List<T>,
		crossinline block: suspend MangaDatabase.(T) -> Unit,
	): CompositeResult {
		var batchResult = CompositeResult.EMPTY
		val chunkOutcome = runCatchingCancellable {
			database.withTransaction {
				for (item in batch) {
					database.block(item)
				}
			}
		}
		if (chunkOutcome.isSuccess) {
			repeat(batch.size) {
				batchResult += Result.success(Unit)
			}
			return batchResult
		}
		for (item in batch) {
			batchResult += runCatchingCancellable { database.withTransaction { database.block(item) } }
		}
		return batchResult
	}

	private suspend inline fun <T> Sequence<T>.restoreEach(
		crossinline block: suspend (T) -> Unit,
	): CompositeResult {
		var acc = CompositeResult.EMPTY
		// Records are decoded one by one: a record that can't be read ends this section, keeping what came before it
		val decoded = runCatchingCancellable {
			for (item in this) {
				acc += runCatchingCancellable { block(item) }
			}
		}
		return acc + decoded
	}

	private fun restoreAppSettings(input: InputStream): CompositeResult {
		return runCatchingCancellable {
			val map = json.decodeFromStream<Map<String, BackupPrimitive>>(input)
				.toMutableMap()
			// Older backups may still carry app-lock state or per-install onboarding ids; drop them
			// on restore so a backup never brings an app lock or the welcome screen to this device.
			// Device-bound keys (folders, installers) from older backups would point at nothing here.
			map.keys.removeAll(AppSettings.SENSITIVE_BACKUP_KEYS)
			map.keys.removeAll(AppSettings.BACKUP_LOCAL_KEYS)
			settings.upsertAll(map.toRawMap())
		}.let { CompositeResult.EMPTY + it }
	}

	private fun restoreReaderGridSettings(input: InputStream): CompositeResult {
		return runCatchingCancellable {
			val map = json.decodeFromStream<Map<String, BackupPrimitive>>(input)
			tapGridSettings.upsertAll(map.toRawMap())
		}.let { CompositeResult.EMPTY + it }
	}

	private suspend fun restoreSourceSettings(input: InputStream): CompositeResult =
		input.readJsonArray<SourceSettingsBackup>(serializer()).restoreEach { entry ->
			val prefsName = entry.file?.takeIf { SourceSettings.isSourcePrefsFile(it) }
				?: SourceSettings.getStorageName(entry.source)
			val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
			prefs.edit {
				entry.values.forEach { (key, primitive) ->
					when (primitive) {
						is BackupPrimitive.StringValue -> putString(key, primitive.value)
						is BackupPrimitive.BoolValue -> putBoolean(key, primitive.value)
						is BackupPrimitive.IntValue -> putInt(key, primitive.value)
						is BackupPrimitive.LongValue -> putLong(key, primitive.value)
						is BackupPrimitive.FloatValue -> putFloat(key, primitive.value)
						is BackupPrimitive.StringSetValue -> putStringSet(key, primitive.value)
					}
				}
			}
		}

	private fun Map<String, *>.mapNotNullToBackupValues(): Map<String, BackupPrimitive> {
		val out = LinkedHashMap<String, BackupPrimitive>(size)
		for ((key, value) in this) {
			BackupPrimitive.of(value)?.let { out[key] = it }
		}
		return out
	}

	private fun Map<String, BackupPrimitive>.toRawMap(): Map<String, Any?> {
		val out = LinkedHashMap<String, Any?>(size)
		for ((key, value) in this) {
			out[key] = value.rawValue()
		}
		return out
	}

	private suspend fun dumpNemuriState(): NemuriStateBackup {
		val rawSettings = settings.getAllValues()
		val filteredSettings = LinkedHashMap<String, BackupPrimitive>()
		for (key in NEMURI_STATE_SETTING_KEYS) {
			if (key in AppSettings.SENSITIVE_BACKUP_KEYS) continue
			rawSettings[key]?.let { BackupPrimitive.of(it) }?.let { filteredSettings[key] = it }
		}
		val customCovers = database.getPreferencesDao().findAll()
			.filter { !it.coverUrlOverride.isNullOrBlank() }
			.map { entity ->
				val encoded = coverCodec.read(entity.coverUrlOverride)
				NemuriCustomCoverBackup(
					mangaId = entity.mangaId,
					coverUrlOverride = entity.coverUrlOverride,
					coverData = encoded?.data,
					coverExtension = encoded?.extension,
				)
			}
		val crosswalkDao = database.getCrosswalkDao()
		val masters = crosswalkDao.findLibraryMasters().map(::NemuriCrosswalkMasterBackup)
		val bridges = crosswalkDao.findAllBridges().map(::NemuriCrosswalkBridgeBackup)
		return NemuriStateBackup(
			version = 1,
			settings = filteredSettings,
			customCovers = customCovers,
			crosswalkMasters = masters,
			crosswalkBridges = bridges,
		)
	}

	private suspend fun restoreNemuriState(input: InputStream): CompositeResult {
		val backup = json.decodeFromStream<NemuriStateBackup>(input)
		if (backup.settings.isNotEmpty()) {
			val filtered = backup.settings.filterKeys {
				it in NEMURI_STATE_SETTING_KEYS && it !in AppSettings.SENSITIVE_BACKUP_KEYS
			}
			if (filtered.isNotEmpty()) {
				settings.upsertAll(filtered.toRawMap())
			}
		}
		if (backup.customCovers.isNotEmpty()) {
			val mangaDao = database.getMangaDao()
			val prefsDao = database.getPreferencesDao()
			for (cover in backup.customCovers) {
				if (mangaDao.find(cover.mangaId) == null) continue
				val existingPrefs = prefsDao.find(cover.mangaId)
				val currentCover = existingPrefs?.coverUrlOverride
				val resolvedCover = when {
					cover.coverData != null -> coverCodec.materialize(
						mangaId = cover.mangaId,
						coverData = cover.coverData,
						coverFileExtension = cover.coverExtension,
						previousUrl = currentCover,
					) ?: currentCover

					coverCodec.isPortableCoverUrl(cover.coverUrlOverride) -> cover.coverUrlOverride
					else -> currentCover
				}
				if (resolvedCover != null && resolvedCover != currentCover) {
					val updated = existingPrefs?.copy(coverUrlOverride = resolvedCover) ?: MangaPrefsEntity(
						mangaId = cover.mangaId,
						mode = 0,
						cfBrightness = 0f,
						cfContrast = 0f,
						cfInvert = false,
						cfGrayscale = false,
						cfBookEffect = false,
						titleOverride = null,
						coverUrlOverride = resolvedCover,
						descriptionOverride = null,
						contentRatingOverride = null,
					)
					prefsDao.upsert(updated)
				}
			}
		}
		if (backup.crosswalkMasters.isNotEmpty() || backup.crosswalkBridges.isNotEmpty()) {
			val crosswalkDao = database.getCrosswalkDao()
			val mangaDao = database.getMangaDao()
			val masterIdMap = HashMap<Long, Long>(backup.crosswalkMasters.size)
			database.withTransaction {
				for (master in backup.crosswalkMasters) {
					val existing = master.titleSlug.takeIf { it.isNotBlank() }?.let { crosswalkDao.findBySlug(it) }
					val assignedId = crosswalkDao.upsertMasterWithFts(
						MasterCrosswalkEntity(
							masterWorkId = existing?.masterWorkId ?: 0L,
							anilistId = master.anilistId,
							malId = master.malId,
							mangaUpdatesId = master.mangaUpdatesId,
							kitsuId = master.kitsuId,
							mangadexUuid = master.mangadexUuid,
							titleCanonical = master.titleCanonical,
							titleSlug = master.titleSlug,
							titleEnglish = master.titleEnglish,
							titleRomaji = master.titleRomaji,
							titleNative = master.titleNative,
							normalizedAliasesFts = master.normalizedAliasesFts,
							updatedAt = master.updatedAt,
						),
					)
					if (assignedId > 0L) {
						masterIdMap[master.masterWorkId] = assignedId
					}
				}
				for (bridge in backup.crosswalkBridges) {
					if (mangaDao.find(bridge.mangaId) == null) continue
					val resolvedMasterId = masterIdMap[bridge.masterWorkId] ?: bridge.masterWorkId
					if (resolvedMasterId <= 0L) continue
					crosswalkDao.upsertBridge(
						BridgeSourceMangaEntity(
							masterWorkId = resolvedMasterId,
							mangaId = bridge.mangaId,
							sourceName = bridge.sourceName,
							sourceUrl = bridge.sourceUrl,
							title = bridge.title,
							isPrimary = bridge.isPrimary,
							isOrphaned = bridge.isOrphaned,
							linkedAt = bridge.linkedAt,
						),
					)
				}
			}
		}
		return CompositeResult.EMPTY
	}

	@Serializable
	private data class NemuriStateBackup(
		val version: Int = 1,
		val settings: Map<String, BackupPrimitive> = emptyMap(),
		val customCovers: List<NemuriCustomCoverBackup> = emptyList(),
		val crosswalkMasters: List<NemuriCrosswalkMasterBackup> = emptyList(),
		val crosswalkBridges: List<NemuriCrosswalkBridgeBackup> = emptyList(),
	)

	@Serializable
	private data class NemuriCustomCoverBackup(
		val mangaId: Long,
		val coverUrlOverride: String? = null,
		val coverData: String? = null,
		val coverExtension: String? = null,
	)

	@Serializable
	private data class NemuriCrosswalkMasterBackup(
		val masterWorkId: Long = 0L,
		val anilistId: Long? = null,
		val malId: Long? = null,
		val mangaUpdatesId: String? = null,
		val kitsuId: Long? = null,
		val mangadexUuid: String? = null,
		val titleCanonical: String,
		val titleSlug: String,
		val titleEnglish: String? = null,
		val titleRomaji: String? = null,
		val titleNative: String? = null,
		val normalizedAliasesFts: String = "",
		val updatedAt: Long = 0L,
	) {
		constructor(entity: MasterCrosswalkEntity) : this(
			masterWorkId = entity.masterWorkId,
			anilistId = entity.anilistId,
			malId = entity.malId,
			mangaUpdatesId = entity.mangaUpdatesId,
			kitsuId = entity.kitsuId,
			mangadexUuid = entity.mangadexUuid,
			titleCanonical = entity.titleCanonical,
			titleSlug = entity.titleSlug,
			titleEnglish = entity.titleEnglish,
			titleRomaji = entity.titleRomaji,
			titleNative = entity.titleNative,
			normalizedAliasesFts = entity.normalizedAliasesFts,
			updatedAt = entity.updatedAt,
		)
	}

	@Serializable
	private data class NemuriCrosswalkBridgeBackup(
		val masterWorkId: Long,
		val mangaId: Long,
		val sourceName: String,
		val sourceUrl: String,
		val title: String,
		val isPrimary: Boolean = true,
		val isOrphaned: Boolean = false,
		val linkedAt: Long = 0L,
	) {
		constructor(entity: BridgeSourceMangaEntity) : this(
			masterWorkId = entity.masterWorkId,
			mangaId = entity.mangaId,
			sourceName = entity.sourceName,
			sourceUrl = entity.sourceUrl,
			title = entity.title,
			isPrimary = entity.isPrimary,
			isOrphaned = entity.isOrphaned,
			linkedAt = entity.linkedAt,
		)
	}

	private companion object {
		const val NEMURI_STATE_ENTRY = "nemuri_state.json"

		val NEMURI_STATE_SETTING_KEYS: Set<String> = setOf(
			AppSettings.KEY_HAPTIC_FEEDBACK,
			AppSettings.KEY_HAPTIC_STRENGTH,
			AppSettings.KEY_READER_SHADER_MODE,
			AppSettings.KEY_READER_SHADER_DESCREEN,
			AppSettings.KEY_READER_SHADER_INK_LEVELS,
			AppSettings.KEY_READER_SHADER_STRENGTH,
			AppSettings.KEY_READER_AMOLED_NIGHT,
			AppSettings.KEY_READER_AMBIENT_GLOW,
			AppSettings.KEY_READER_SEAMLESS_STITCH,
			AppSettings.KEY_READER_WIDE_SPLIT,
			AppSettings.KEY_READER_WIDE_SPLIT_MANUAL,
			AppSettings.KEY_READER_TOP_INFO_STRIP,
			AppSettings.KEY_READER_STATUS_HUD_ENABLED,
			AppSettings.KEY_READER_STATUS_HUD_PINNED,
			AppSettings.KEY_NEURAL_UPSCALE_ENABLED,
			AppSettings.KEY_NEURAL_UPSCALE_MODEL_ID,
			AppSettings.KEY_NEURAL_UPSCALE_ACCELERATOR,
			AppSettings.KEY_NEURAL_UPSCALE_PRELOAD,
			AppSettings.KEY_NEURAL_MANGA_MODEL_ID,
			AppSettings.KEY_NEURAL_WEBTOON_MODEL_ID,
			AppSettings.KEY_NPU_LOOKAHEAD_PAGES,
			AppSettings.KEY_NPU_HIRES_POLICY,
			AppSettings.KEY_NPU_RAM_RESIDENCY,
			AppSettings.KEY_AI_MODE,
			AppSettings.KEY_AI_REMOTE_URL,
			AppSettings.KEY_AI_REMOTE_ENABLED,
			AppSettings.KEY_AI_REMOTE_MODEL,
			AppSettings.KEY_AI_GEMINI_MODEL,
			AppSettings.KEY_GEMINI_ZERO_THINKING,
			AppSettings.KEY_AI_LOCAL_MODEL_ID,
			AppSettings.KEY_AI_LOCAL_ACCELERATOR,
			AppSettings.KEY_LOCAL_LLM_RAM_RESIDENCY,
			AppSettings.KEY_AI_AUTO_UNLOAD_ON_READER,
			AppSettings.KEY_AI_SHOW_RECAP_CARD,
			AppSettings.KEY_AI_INCLUDE_NOVEL_EXCERPT,
			AppSettings.KEY_AI_RECAP_DEPTH,
			AppSettings.KEY_WHERE_WAS_I_PREFETCH_MODE,
			AppSettings.KEY_AI_RESONANCE_ENABLED,
			AppSettings.KEY_AI_CHARACTER_CODEX_ENABLED,
			AppSettings.KEY_AI_OCR_LENS_ENABLED,
			AppSettings.KEY_AI_OCR_SOURCE_SCRIPT,
			AppSettings.KEY_AI_OCR_TARGET_LANGUAGE,
			AppSettings.KEY_HIATUS_MONITOR_ENABLED,
		)
	}
}
