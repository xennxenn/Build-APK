package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [WatchHistoryEntity::class, SiteProfileEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun watchHistoryDao(): WatchHistoryDao
  abstract fun siteProfileDao(): SiteProfileDao

  companion object {
    @Volatile private var INSTANCE: AppDatabase? = null

    private val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `site_profiles` (
              `id` TEXT NOT NULL,
              `name` TEXT NOT NULL,
              `baseUrl` TEXT NOT NULL,
              `badgeLabel` TEXT NOT NULL,
              `isBuiltIn` INTEGER NOT NULL,
              `sortOrder` INTEGER NOT NULL,
              PRIMARY KEY(`id`)
            )
            """.trimIndent()
          )
        }
      }

    fun getInstance(context: Context): AppDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "cinebeam_tv.db",
              )
              .addMigrations(MIGRATION_1_2)
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
