package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface CalendarEventDao {
  @Query(
    "SELECT * FROM calendar_events " +
      "WHERE endMillis > :startMillis AND startMillis < :endMillis " +
      "ORDER BY startMillis ASC"
  )
  suspend fun loadEventsBetween(startMillis: Long, endMillis: Long): List<CalendarEventEntity>

  @Query("DELETE FROM calendar_events WHERE endMillis > :startMillis AND startMillis < :endMillis")
  suspend fun deleteEventsOverlapping(startMillis: Long, endMillis: Long)

  @Query("DELETE FROM calendar_events WHERE cachedAtMillis < :cutoffMillis")
  suspend fun deleteExpiredEvents(cutoffMillis: Long)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(events: List<CalendarEventEntity>)

  @Query("DELETE FROM calendar_events WHERE calendarId = :calendarId")
  suspend fun deleteByCalendarId(calendarId: Long)

  @Query("UPDATE calendar_events SET calendarName = :calendarName WHERE calendarId = :calendarId AND calendarName != :calendarName")
  suspend fun updateCalendarName(calendarId: Long, calendarName: String)

  @Query("UPDATE calendar_events SET colorInt = :colorInt WHERE calendarId = :calendarId AND colorId IS NULL AND colorInt != :colorInt")
  suspend fun updateDefaultCalendarColor(calendarId: Long, colorInt: Int)

  @Transaction
  suspend fun replaceEventsBetween(
    startMillis: Long,
    endMillis: Long,
    events: List<CalendarEventEntity>,
    expirationCutoffMillis: Long,
  ) {
    deleteEventsOverlapping(startMillis, endMillis)
    if (events.isNotEmpty()) insertAll(events)
    deleteExpiredEvents(expirationCutoffMillis)
  }
}