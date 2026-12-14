package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [TaskEntity::class, CalendarEventEntity::class], version = 4, exportSchema = false)
abstract class CadenceDatabase : RoomDatabase() {
  abstract fun taskDao(): TaskDao
  abstract fun calendarEventDao(): CalendarEventDao

  companion object {
    @Volatile private var instance: CadenceDatabase? = null

    fun getInstance(context: Context): CadenceDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          CadenceDatabase::class.java,
          "cadence.db",
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
      }
    }

    private val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """CREATE TABLE IF NOT EXISTS `calendar_events` (
            `id` INTEGER NOT NULL,
            `startMillis` INTEGER NOT NULL,
            `calendarId` INTEGER NOT NULL,
            `calendarName` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `description` TEXT NOT NULL,
            `location` TEXT NOT NULL,
            `endMillis` INTEGER NOT NULL,
            `allDay` INTEGER NOT NULL,
            `colorInt` INTEGER NOT NULL,
            `cachedAtMillis` INTEGER NOT NULL,
            PRIMARY KEY(`id`, `startMillis`)
          )""".trimIndent()
        )
      }
    }

    private val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `parentTaskId` INTEGER DEFAULT NULL")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_parentTaskId` ON `tasks` (`parentTaskId`)")
      }
    }

    private val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `recurrenceRule` TEXT DEFAULT NULL")
      }
    }
  }
}
