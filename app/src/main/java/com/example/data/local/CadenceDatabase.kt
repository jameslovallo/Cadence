package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    TaskEntity::class,
    CalendarEventEntity::class,
    GoogleTaskScheduleEntity::class,
    GoogleTaskCacheEntity::class,
    GoogleTaskListCacheEntity::class,
    CalendarAccountEntity::class,
  ],
  version = 13,
  exportSchema = false,
)
abstract class CadenceDatabase : RoomDatabase() {
  abstract fun taskDao(): TaskDao
  abstract fun calendarEventDao(): CalendarEventDao
  abstract fun googleTaskScheduleDao(): GoogleTaskScheduleDao
  abstract fun googleTaskCacheDao(): GoogleTaskCacheDao
  abstract fun calendarAccountDao(): CalendarAccountDao

  companion object {
    @Volatile private var instance: CadenceDatabase? = null

    fun getInstance(context: Context): CadenceDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          CadenceDatabase::class.java,
          "cadence.db",
        ).addMigrations(
          MIGRATION_1_2,
          MIGRATION_2_3,
          MIGRATION_3_4,
          MIGRATION_4_5,
          MIGRATION_5_6,
          MIGRATION_6_7,
          MIGRATION_7_8,
          MIGRATION_8_9,
          MIGRATION_9_10,
          MIGRATION_10_11,
          MIGRATION_11_12,
          MIGRATION_12_13,
        ).build().also { instance = it }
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

    private val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """CREATE TABLE IF NOT EXISTS `google_task_schedules` (
            `remoteListId` TEXT NOT NULL,
            `remoteTaskId` TEXT NOT NULL,
            `dueTimeSecondOfDay` INTEGER NOT NULL,
            PRIMARY KEY(`remoteListId`, `remoteTaskId`)
          )""".trimIndent()
        )
      }
    }

    private val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `googleCalendarId` TEXT")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `googleEventId` TEXT")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `googleHtmlLink` TEXT")
        db.execSQL("DELETE FROM `calendar_events`")
      }
    }

    private val MIGRATION_6_7 = object : Migration(6, 7) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `attendeesJson` TEXT NOT NULL DEFAULT '[]'")
      }
    }

    private val MIGRATION_7_8 = object : Migration(7, 8) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """CREATE TABLE IF NOT EXISTS `google_task_cache` (
            `remoteListId` TEXT NOT NULL,
            `remoteTaskId` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `notes` TEXT NOT NULL,
            `dueDateEpochDay` INTEGER,
            `dueTimeSecondOfDay` INTEGER,
            `isCompleted` INTEGER NOT NULL,
            `listName` TEXT NOT NULL,
            `createdAtMillis` INTEGER NOT NULL,
            `remoteWebLink` TEXT,
            `remoteParentTaskId` TEXT,
            `remotePosition` TEXT,
            `recurrenceRule` TEXT,
            `lastCompletedDateEpochDay` INTEGER,
            `streakCount` INTEGER NOT NULL,
            PRIMARY KEY(`remoteListId`, `remoteTaskId`)
          )""".trimIndent()
        )
        db.execSQL(
          """CREATE TABLE IF NOT EXISTS `google_task_lists` (
            `remoteListId` TEXT NOT NULL,
            `name` TEXT NOT NULL,
            PRIMARY KEY(`remoteListId`)
          )""".trimIndent()
        )
      }
    }

    private val MIGRATION_8_9 = object : Migration(8, 9) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `recurrenceRule` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `colorId` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `timeZoneId` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `visibility` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `transparency` TEXT DEFAULT NULL")
      }
    }

    private val MIGRATION_9_10 = object : Migration(9, 10) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `isCancelled` INTEGER NOT NULL DEFAULT 0")
      }
    }

    private val MIGRATION_10_11 = object : Migration(10, 11) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """CREATE TABLE IF NOT EXISTS `calendar_accounts` (
            `id` INTEGER NOT NULL,
            `displayName` TEXT NOT NULL,
            `accountName` TEXT NOT NULL,
            `colorInt` INTEGER NOT NULL,
            `googleCalendarId` TEXT,
            `isPrimary` INTEGER NOT NULL,
            `canEdit` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )""".trimIndent()
        )
      }
    }

    private val MIGRATION_11_12 = object : Migration(11, 12) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `isInvitation` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `selfAttendeeEmail` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `selfResponseStatus` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `attendeeResponseStatusesJson` TEXT NOT NULL DEFAULT '{}'")
      }
    }

    private val MIGRATION_12_13 = object : Migration(12, 13) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `google_task_cache`")
        db.execSQL(
          """CREATE TABLE IF NOT EXISTS `google_task_cache` (
            `remoteListId` TEXT NOT NULL,
            `remoteTaskId` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `notes` TEXT NOT NULL,
            `dueDateEpochDay` INTEGER,
            `dueTimeSecondOfDay` INTEGER,
            `isCompleted` INTEGER NOT NULL,
            `listName` TEXT NOT NULL,
            `createdAtMillis` INTEGER NOT NULL,
            `remoteWebLink` TEXT,
            `remoteParentTaskId` TEXT,
            `remotePosition` TEXT,
            `recurrenceRule` TEXT,
            `lastCompletedDateEpochDay` INTEGER,
            `streakCount` INTEGER NOT NULL,
            PRIMARY KEY(`remoteListId`, `remoteTaskId`)
          )""".trimIndent()
        )
      }
    }
  }
}
