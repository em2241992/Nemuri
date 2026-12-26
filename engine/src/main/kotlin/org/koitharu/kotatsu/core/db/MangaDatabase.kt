package org.koitharu.kotatsu.core.db

import android.content.Context
import androidx.room.Database
import androidx.room.InvalidationTracker
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.ai.data.MangaAiRecapDao
import org.koitharu.kotatsu.ai.data.MangaAiRecapEntity
import org.koitharu.kotatsu.mihon.data.MihonChapterMemoDao
import org.koitharu.kotatsu.mihon.data.MihonChapterMemoEntity
import org.koitharu.kotatsu.bookmarks.data.BookmarkEntity
import org.koitharu.kotatsu.bookmarks.data.BookmarksDao
import org.koitharu.kotatsu.core.db.dao.ChaptersDao
import org.koitharu.kotatsu.core.db.dao.MangaDao
import org.koitharu.kotatsu.core.db.dao.MangaSourcesDao
import org.koitharu.kotatsu.core.db.dao.PreferencesDao
import org.koitharu.kotatsu.core.db.dao.TagsDao
import org.koitharu.kotatsu.core.db.dao.TrackLogsDao
import org.koitharu.kotatsu.core.db.entity.ChapterEntity
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.core.db.entity.MangaPrefsEntity
import org.koitharu.kotatsu.core.db.entity.MangaSourceEntity
import org.koitharu.kotatsu.core.db.entity.MangaTagsEntity
import org.koitharu.kotatsu.core.db.entity.TagEntity
import org.koitharu.kotatsu.core.db.migrations.Migration10To11
import org.koitharu.kotatsu.core.db.migrations.Migration11To12
import org.koitharu.kotatsu.core.db.migrations.Migration12To13
import org.koitharu.kotatsu.core.db.migrations.Migration13To14
import org.koitharu.kotatsu.core.db.migrations.Migration14To15
import org.koitharu.kotatsu.core.db.migrations.Migration15To16
import org.koitharu.kotatsu.core.db.migrations.Migration16To17
import org.koitharu.kotatsu.core.db.migrations.Migration17To18
import org.koitharu.kotatsu.core.db.migrations.Migration18To19
import org.koitharu.kotatsu.core.db.migrations.Migration19To20
import org.koitharu.kotatsu.core.db.migrations.Migration1To2
import org.koitharu.kotatsu.core.db.migrations.Migration20To21
import org.koitharu.kotatsu.core.db.migrations.Migration21To22
import org.koitharu.kotatsu.core.db.migrations.Migration22To23
import org.koitharu.kotatsu.core.db.migrations.Migration23To24
import org.koitharu.kotatsu.core.db.migrations.Migration24To25
import org.koitharu.kotatsu.core.db.migrations.Migration25To26
import org.koitharu.kotatsu.core.db.migrations.Migration26To27
import org.koitharu.kotatsu.core.db.migrations.Migration27To28
import org.koitharu.kotatsu.core.db.migrations.Migration28To29
import org.koitharu.kotatsu.core.db.migrations.Migration29To30
import org.koitharu.kotatsu.core.db.migrations.Migration30To31
import org.koitharu.kotatsu.core.db.migrations.Migration31To32
import org.koitharu.kotatsu.core.db.migrations.Migration32To33
import org.koitharu.kotatsu.core.db.migrations.Migration33To34
import org.koitharu.kotatsu.core.db.migrations.Migration34To35
import org.koitharu.kotatsu.core.db.migrations.Migration35To36
import org.koitharu.kotatsu.core.db.migrations.Migration36To37
import org.koitharu.kotatsu.core.db.migrations.Migration37To38
import org.koitharu.kotatsu.core.db.migrations.Migration38To39
import org.koitharu.kotatsu.core.db.migrations.Migration39To40
import org.koitharu.kotatsu.core.db.migrations.Migration40To41
import org.koitharu.kotatsu.core.db.migrations.Migration41To42
import org.koitharu.kotatsu.core.db.migrations.Migration42To43
import org.koitharu.kotatsu.core.db.migrations.Migration43To44
import org.koitharu.kotatsu.core.db.migrations.Migration44To45
import org.koitharu.kotatsu.core.db.migrations.Migration2To3
import org.koitharu.kotatsu.core.db.migrations.Migration3To4
import org.koitharu.kotatsu.core.db.migrations.Migration4To5
import org.koitharu.kotatsu.core.db.migrations.Migration5To6
import org.koitharu.kotatsu.core.db.migrations.Migration6To7
import org.koitharu.kotatsu.core.db.migrations.Migration7To8
import org.koitharu.kotatsu.core.db.migrations.Migration8To9
import org.koitharu.kotatsu.core.db.migrations.Migration9To10
import org.koitharu.kotatsu.core.util.ext.processLifecycleScope
import org.koitharu.kotatsu.favourites.data.FavouriteCategoriesDao
import org.koitharu.kotatsu.favourites.data.FavouriteCategoryEntity
import org.koitharu.kotatsu.favourites.data.FavouriteEntity
import org.koitharu.kotatsu.favourites.data.FavouritesDao
import org.koitharu.kotatsu.history.data.HistoryDao
import org.koitharu.kotatsu.history.data.HistoryEntity
import org.koitharu.kotatsu.local.data.index.LocalMangaIndexDao
import org.koitharu.kotatsu.local.data.index.LocalMangaIndexEntity
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingDao
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingEntity
import org.koitharu.kotatsu.stats.data.StatsDao
import org.koitharu.kotatsu.stats.data.StatsEntity
import org.koitharu.kotatsu.suggestions.data.SuggestionDao
import org.koitharu.kotatsu.suggestions.data.SuggestionEntity
import org.koitharu.kotatsu.sync.data.db.SyncDao
import org.koitharu.kotatsu.sync.data.db.SyncPrefEntity
import org.koitharu.kotatsu.sync.data.db.SyncRemoteEntity
import org.koitharu.kotatsu.sync.data.db.SyncRowEntity
import org.koitharu.kotatsu.tracker.data.TrackEntity
import org.koitharu.kotatsu.tracker.data.TrackLogEntity
import org.koitharu.kotatsu.tracker.data.TracksDao
import org.nemuri.app.core.config.NemuriTuningDefaults
import org.nemuri.app.core.crosswalk.BridgeSourceMangaEntity
import org.nemuri.app.core.crosswalk.CrosswalkDao
import org.nemuri.app.core.crosswalk.MangaAltTitleEntity
import org.nemuri.app.core.crosswalk.MasterCrosswalkEntity
import org.nemuri.app.core.crosswalk.MasterCrosswalkFtsEntity
import org.nemuri.app.core.crosswalk.TitleAliasCacheEntity

const val DATABASE_VERSION = 45

@Database(
	entities = [
		MangaEntity::class, TagEntity::class, HistoryEntity::class, MangaTagsEntity::class, ChapterEntity::class,
		FavouriteCategoryEntity::class, FavouriteEntity::class, MangaPrefsEntity::class, TrackEntity::class,
		TrackLogEntity::class, SuggestionEntity::class, BookmarkEntity::class, ScrobblingEntity::class,
		MangaSourceEntity::class, StatsEntity::class, LocalMangaIndexEntity::class,
		SyncRowEntity::class, SyncPrefEntity::class, SyncRemoteEntity::class, MangaAiRecapEntity::class,
		MasterCrosswalkEntity::class, MasterCrosswalkFtsEntity::class, BridgeSourceMangaEntity::class,
		MihonChapterMemoEntity::class, MangaAltTitleEntity::class, TitleAliasCacheEntity::class,
	],
	version = DATABASE_VERSION,
)
abstract class MangaDatabase : RoomDatabase() {

	abstract fun getHistoryDao(): HistoryDao

	abstract fun getTagsDao(): TagsDao

	abstract fun getMangaDao(): MangaDao

	abstract fun getFavouritesDao(): FavouritesDao

	abstract fun getPreferencesDao(): PreferencesDao

	abstract fun getFavouriteCategoriesDao(): FavouriteCategoriesDao

	abstract fun getTracksDao(): TracksDao

	abstract fun getTrackLogsDao(): TrackLogsDao

	abstract fun getSuggestionDao(): SuggestionDao

	abstract fun getBookmarksDao(): BookmarksDao

	abstract fun getScrobblingDao(): ScrobblingDao

	abstract fun getSourcesDao(): MangaSourcesDao

	abstract fun getStatsDao(): StatsDao

	abstract fun getLocalMangaIndexDao(): LocalMangaIndexDao

	abstract fun getChaptersDao(): ChaptersDao

	abstract fun getSyncDao(): SyncDao

	abstract fun getMangaAiRecapDao(): MangaAiRecapDao

	abstract fun getCrosswalkDao(): CrosswalkDao

	abstract fun getMihonChapterMemoDao(): MihonChapterMemoDao
}

fun getDatabaseMigrations(context: Context): Array<Migration> = arrayOf(
	Migration1To2(),
	Migration2To3(),
	Migration3To4(),
	Migration4To5(),
	Migration5To6(),
	Migration6To7(),
	Migration7To8(),
	Migration8To9(),
	Migration9To10(),
	Migration10To11(),
	Migration11To12(),
	Migration12To13(),
	Migration13To14(),
	Migration14To15(),
	Migration15To16(),
	Migration16To17(),
	Migration17To18(),
	Migration18To19(),
	Migration19To20(),
	Migration20To21(),
	Migration21To22(),
	Migration22To23(),
	Migration23To24(),
	Migration24To25(),
	Migration25To26(),
	Migration26To27(),
	Migration27To28(),
	Migration28To29(),
	Migration29To30(),
	Migration30To31(),
	Migration31To32(),
	Migration32To33(),
	Migration33To34(),
	Migration34To35(),
	Migration35To36(),
	Migration36To37(),
	Migration37To38(),
	Migration38To39(),
	Migration39To40(),
	Migration40To41(),
	Migration41To42(),
	Migration42To43(),
	Migration43To44(),
	Migration44To45(),
)

fun MangaDatabase(context: Context): MangaDatabase = Room
	.databaseBuilder(context, MangaDatabase::class.java, "kotatsu-db")
	.openHelperFactory(NemuriSqliteOpenHelperFactory())
	.addMigrations(*getDatabaseMigrations(context))
	.setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
	.addCallback(DatabasePrePopulateCallback(context.resources))
	.build()

/**
 * Applies SQLite PRAGMAs on connection configuration so every pooled WAL connection (and migration)
 * receives consistent memory-mapping, page cache, and busy-timeout behavior after delegating to
 * Room's own [SupportSQLiteOpenHelper.Callback.onConfigure].
 */
private class NemuriSqliteOpenHelperFactory(
	private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
) : SupportSQLiteOpenHelper.Factory {

	override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
		val origCallback = configuration.callback
		val wrappedCallback = object : SupportSQLiteOpenHelper.Callback(origCallback.version) {
			override fun onConfigure(db: SupportSQLiteDatabase) {
				origCallback.onConfigure(db)
				runCatching { db.query("PRAGMA busy_timeout = 5000").use { it.moveToFirst() } }
				runCatching { db.query("PRAGMA cache_size = -16000").use { it.moveToFirst() } }
				runCatching { db.query("PRAGMA temp_store = MEMORY").use { it.moveToFirst() } }
				runCatching {
					db.query("PRAGMA mmap_size = ${NemuriTuningDefaults.SQLITE_MMAP_SIZE_BYTES}")
						.use { it.moveToFirst() }
				}
				runCatching { db.query("PRAGMA synchronous = NORMAL").use { it.moveToFirst() } }
			}

			override fun onCreate(db: SupportSQLiteDatabase) = origCallback.onCreate(db)

			override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
				origCallback.onUpgrade(db, oldVersion, newVersion)

			override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
				origCallback.onDowngrade(db, oldVersion, newVersion)

			override fun onOpen(db: SupportSQLiteDatabase) = origCallback.onOpen(db)
		}
		val wrappedConfig = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
			.name(configuration.name)
			.callback(wrappedCallback)
			.noBackupDirectory(configuration.useNoBackupDirectory)
			.allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
			.build()
		return delegate.create(wrappedConfig)
	}
}

@OptIn(DelicateCoroutinesApi::class)
fun InvalidationTracker.removeObserverAsync(observer: InvalidationTracker.Observer) {
	val scope = processLifecycleScope
	if (scope.isActive) {
		processLifecycleScope.launch(Dispatchers.Default, CoroutineStart.ATOMIC) {
			removeObserver(observer)
		}
	}
}
