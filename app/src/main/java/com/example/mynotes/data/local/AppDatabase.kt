package com.example.mynotes.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.mynotes.domain.model.PageTemplate

class AppDatabaseConverters {
    @TypeConverter
    fun fromPageTemplate(value: PageTemplate): String = value.name

    @TypeConverter
    fun toPageTemplate(value: String): PageTemplate =
        runCatching { PageTemplate.valueOf(value) }.getOrDefault(PageTemplate.BLANK)
}

@Database(
    entities = [
        FolderEntity::class,
        NotebookEntity::class,
        PageEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(AppDatabaseConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun notebookDao(): NotebookDao
    abstract fun pageDao(): PageDao

    companion object {
        private const val DATABASE_NAME = "mynotes.db"

        /**
         * Preserves existing notebooks and pages when upgrading from v1 -> v2 by adding
         * `is_bookmarked` with default value 0 (false).
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE pages ADD COLUMN is_bookmarked INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * Preserves existing notebooks and pages when upgrading from v2 -> v3 by creating the
         * `folders` table and adding `is_favorite`, `folder_id` (FK to `folders.id` with
         * ON DELETE SET NULL), `is_trashed`, and the `folder_id` index to `notebooks`.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folders` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN is_favorite INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN folder_id TEXT REFERENCES `folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL",
                )
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN is_trashed INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_notebooks_folder_id` ON `notebooks` (`folder_id`)",
                )
            }
        }

        /**
         * Preserves existing folders, notebooks, and pages when upgrading from v3 -> v4 by adding
         * nullable `parent_id` and its index to `folders` for nested subfolder support.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE folders ADD COLUMN parent_id TEXT")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_folders_parent_id` ON `folders` (`parent_id`)",
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}
