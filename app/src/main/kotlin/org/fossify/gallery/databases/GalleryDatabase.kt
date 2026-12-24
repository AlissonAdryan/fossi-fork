package org.fossify.gallery.databases

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.fossify.gallery.interfaces.DateTakensDao
import org.fossify.gallery.interfaces.DirectoryDao
import org.fossify.gallery.interfaces.FavoritesDao
import org.fossify.gallery.interfaces.FileHashDao
import org.fossify.gallery.interfaces.MediumDao
import org.fossify.gallery.interfaces.WidgetsDao
import org.fossify.gallery.models.DateTaken
import org.fossify.gallery.models.Directory
import org.fossify.gallery.models.Favorite
import org.fossify.gallery.models.FileHash
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.MediumFts
import org.fossify.gallery.models.Widget

@Database(
    entities = [
        Directory::class,
        Medium::class,
        MediumFts::class,
        Widget::class,
        DateTaken::class,
        Favorite::class,
        FileHash::class
    ],
    version = 12,
    exportSchema = false
)
abstract class GalleryDatabase : RoomDatabase() {

    abstract fun DirectoryDao(): DirectoryDao

    abstract fun MediumDao(): MediumDao

    abstract fun WidgetsDao(): WidgetsDao

    abstract fun DateTakensDao(): DateTakensDao

    abstract fun FavoritesDao(): FavoritesDao

    abstract fun FileHashDao(): FileHashDao

    companion object {
        @Volatile
        private var db: GalleryDatabase? = null

        private val PRAGMAS = arrayOf(
            "PRAGMA synchronous = NORMAL",
            "PRAGMA temp_store = MEMORY",
            "PRAGMA cache_size = -4000",
            "PRAGMA recursive_triggers = ON"
        )

        private val WAL_CALLBACK = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                for (pragma in PRAGMAS) {
                    try {
                        db.query(pragma).use { it.moveToFirst() }
                    } catch (_: Exception) {
                    }
                }
            }
        }

        fun getInstance(context: Context): GalleryDatabase {
            return db ?: synchronized(GalleryDatabase::class) {
                db ?: Room.databaseBuilder(
                    context.applicationContext,
                    GalleryDatabase::class.java,
                    "gallery.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addCallback(WAL_CALLBACK)
                    .fallbackToDestructiveMigration()
                    .addMigrations(
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12
                    )
                    .build()
                    .also { db = it }
            }
        }

        fun destroyInstance() {
            if (db?.isOpen == true) {
                db?.close()
            }
            db = null
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE media ADD COLUMN video_duration INTEGER default 0 NOT NULL")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `widgets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                        "`widget_id` INTEGER NOT NULL, `folder_path` TEXT NOT NULL)"
                )
                database.execSQL("CREATE UNIQUE INDEX `index_widgets_widget_id` ON `widgets` (`widget_id`)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `date_takens` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                        "`full_path` TEXT NOT NULL, `filename` TEXT NOT NULL, `parent_path` TEXT NOT NULL, " +
                        "`date_taken` INTEGER NOT NULL, `last_fixed` INTEGER NOT NULL)"
                )
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorites` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                        "`full_path` TEXT NOT NULL, `filename` TEXT NOT NULL, `parent_path` TEXT NOT NULL)"
                )

                database.execSQL("CREATE UNIQUE INDEX `index_date_takens_full_path` ON `date_takens` (`full_path`)")
                database.execSQL("CREATE UNIQUE INDEX `index_favorites_full_path` ON `favorites` (`full_path`)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE directories ADD COLUMN sort_value TEXT default '' NOT NULL")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE date_takens ADD COLUMN last_modified INTEGER default 0 NOT NULL")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE media ADD COLUMN media_store_id INTEGER default 0 NOT NULL")
            }
        }

        private const val DB_VERSION_10 = 10
        private const val DB_VERSION_11 = 11
        private const val DB_VERSION_12 = 12

        private val MIGRATION_10_11 = object : Migration(DB_VERSION_10, DB_VERSION_11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                rebuildMediaTable(database)
                rebuildDirectoriesTable(database)
                rebuildDateTakensTable(database)
                rebuildFavoritesTable(database)
                createMediaFtsTableAndTriggers(database)
            }
        }

        private val MIGRATION_11_12 = object : Migration(DB_VERSION_11, DB_VERSION_12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `file_hashes` (`full_path` TEXT NOT NULL COLLATE NOCASE, " +
                        "`size` INTEGER NOT NULL, `last_modified` INTEGER NOT NULL, " +
                        "`last_changed` INTEGER NOT NULL, `quick_hash` TEXT NOT NULL, `full_hash` TEXT, " +
                        "PRIMARY KEY(`full_path`))"
                )
            }
        }

        private fun rebuildMediaTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `media_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "`filename` TEXT NOT NULL, `full_path` TEXT NOT NULL COLLATE NOCASE, " +
                    "`parent_path` TEXT NOT NULL COLLATE NOCASE, `last_modified` INTEGER NOT NULL, " +
                    "`date_taken` INTEGER NOT NULL, `size` INTEGER NOT NULL, `type` INTEGER NOT NULL, " +
                    "`video_duration` INTEGER NOT NULL, `is_favorite` INTEGER NOT NULL, " +
                    "`deleted_ts` INTEGER NOT NULL, `media_store_id` INTEGER NOT NULL)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `media_new` (`id`, `filename`, `full_path`, `parent_path`, " +
                    "`last_modified`, `date_taken`, `size`, `type`, `video_duration`, `is_favorite`, " +
                    "`deleted_ts`, `media_store_id`) " +
                    "SELECT `id`, `filename`, `full_path`, `parent_path`, `last_modified`, `date_taken`, " +
                    "`size`, `type`, `video_duration`, `is_favorite`, `deleted_ts`, `media_store_id` FROM `media`"
            )
            db.execSQL("DROP TABLE `media`")
            db.execSQL("ALTER TABLE `media_new` RENAME TO `media`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_media_full_path` ON `media` (`full_path`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_media_deleted_parent_taken` " +
                    "ON `media` (`deleted_ts`, `parent_path`, `date_taken` DESC)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_media_deleted_favorite` " +
                    "ON `media` (`deleted_ts`, `is_favorite`)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_store_id` ON `media` (`media_store_id`)")
        }

        private fun rebuildDirectoriesTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `directories_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "`path` TEXT NOT NULL COLLATE NOCASE, `thumbnail` TEXT NOT NULL, `filename` TEXT NOT NULL, " +
                    "`media_count` INTEGER NOT NULL, `last_modified` INTEGER NOT NULL, " +
                    "`date_taken` INTEGER NOT NULL, `size` INTEGER NOT NULL, `location` INTEGER NOT NULL, " +
                    "`media_types` INTEGER NOT NULL, `sort_value` TEXT NOT NULL)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `directories_new` (`id`, `path`, `thumbnail`, `filename`, " +
                    "`media_count`, `last_modified`, `date_taken`, `size`, `location`, `media_types`, `sort_value`) " +
                    "SELECT `id`, `path`, `thumbnail`, `filename`, `media_count`, `last_modified`, " +
                    "`date_taken`, `size`, `location`, `media_types`, `sort_value` FROM `directories`"
            )
            db.execSQL("DROP TABLE `directories`")
            db.execSQL("ALTER TABLE `directories_new` RENAME TO `directories`")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_directories_path` ON `directories` (`path`)"
            )
        }

        private fun rebuildDateTakensTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `date_takens_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "`full_path` TEXT NOT NULL COLLATE NOCASE, `filename` TEXT NOT NULL, " +
                    "`parent_path` TEXT NOT NULL COLLATE NOCASE, `date_taken` INTEGER NOT NULL, " +
                    "`last_fixed` INTEGER NOT NULL, `last_modified` INTEGER NOT NULL)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `date_takens_new` (`id`, `full_path`, `filename`, `parent_path`, " +
                    "`date_taken`, `last_fixed`, `last_modified`) " +
                    "SELECT `id`, `full_path`, `filename`, `parent_path`, `date_taken`, " +
                    "`last_fixed`, `last_modified` FROM `date_takens`"
            )
            db.execSQL("DROP TABLE `date_takens`")
            db.execSQL("ALTER TABLE `date_takens_new` RENAME TO `date_takens`")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_date_takens_full_path` ON `date_takens` (`full_path`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_date_takens_parent_path` ON `date_takens` (`parent_path`)"
            )
        }

        private fun rebuildFavoritesTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `favorites_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "`full_path` TEXT NOT NULL COLLATE NOCASE, `filename` TEXT NOT NULL, " +
                    "`parent_path` TEXT NOT NULL COLLATE NOCASE)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `favorites_new` (`id`, `full_path`, `filename`, `parent_path`) " +
                    "SELECT `id`, `full_path`, `filename`, `parent_path` FROM `favorites`"
            )
            db.execSQL("DROP TABLE `favorites`")
            db.execSQL("ALTER TABLE `favorites_new` RENAME TO `favorites`")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_favorites_full_path` ON `favorites` (`full_path`)"
            )
        }

        private fun createMediaFtsTableAndTriggers(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE VIRTUAL TABLE IF NOT EXISTS `media_fts` USING FTS4(" +
                    "`filename` TEXT NOT NULL, `parent_path` TEXT NOT NULL, " +
                    "tokenize=unicode61, content=`media`)"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_fts_BEFORE_UPDATE " +
                    "BEFORE UPDATE ON `media` BEGIN " +
                    "DELETE FROM `media_fts` WHERE `docid`=OLD.`rowid`; END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_fts_BEFORE_DELETE " +
                    "BEFORE DELETE ON `media` BEGIN " +
                    "DELETE FROM `media_fts` WHERE `docid`=OLD.`rowid`; END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_fts_AFTER_UPDATE " +
                    "AFTER UPDATE ON `media` BEGIN " +
                    "INSERT INTO `media_fts`(`docid`, `filename`, `parent_path`) " +
                    "VALUES (NEW.`rowid`, NEW.`filename`, NEW.`parent_path`); END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_fts_AFTER_INSERT " +
                    "AFTER INSERT ON `media` BEGIN " +
                    "INSERT INTO `media_fts`(`docid`, `filename`, `parent_path`) " +
                    "VALUES (NEW.`rowid`, NEW.`filename`, NEW.`parent_path`); END"
            )
            db.execSQL("INSERT INTO `media_fts`(`media_fts`) VALUES('rebuild')")
        }
    }
}
