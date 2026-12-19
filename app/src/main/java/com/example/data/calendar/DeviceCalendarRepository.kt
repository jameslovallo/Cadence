package com.example.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.data.local.CalendarEventDao
import com.example.data.local.CalendarEventEntity
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.InvitationResponse
import com.example.domain.model.resolveCancelledEventTitle
import com.example.domain.parser.SmartActionExtractor
import com.example.domain.time.AppClock
import com.example.domain.time.SystemAppClock
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

interface CalendarRepository {
  fun hasCalendarPermission(): Boolean
  fun setAccessToken(accessToken: String?) = Unit
  suspend fun loadCachedCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> = emptyList()
  suspend fun cacheCalendars(calendars: List<CalendarAccountInfo>) = Unit
  suspend fun updateCachedCalendarNames(calendars: List<CalendarAccountInfo>) = Unit
  suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo>
  suspend fun loadCachedEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    hiddenCalendarIds: Set<Long>,
  ): List<CalendarEvent> = emptyList()
  suspend fun cacheEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    events: List<CalendarEvent>,
  ) = Unit
  suspend fun loadEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    hiddenCalendarIds: Set<Long>,
  ): List<CalendarEvent>
  suspend fun createCalendar(title: String): CalendarAccountInfo {
    throw UnsupportedOperationException("Calendar creation is not supported by this provider.")
  }
  suspend fun renameCalendar(calendar: CalendarAccountInfo, title: String): CalendarAccountInfo {
    throw UnsupportedOperationException("Calendar renaming is not supported by this provider.")
  }
  suspend fun deleteCalendar(calendar: CalendarAccountInfo) {
    throw UnsupportedOperationException("Calendar deletion is not supported by this provider.")
  }
  suspend fun createEvent(googleCalendarId: String, newEvent: CalendarEvent): CalendarEvent {
    throw UnsupportedOperationException("Calendar event creation is not supported by this provider.")
  }
  suspend fun updateEvent(event: CalendarEvent, updatedEvent: CalendarEvent): Unit {
    throw UnsupportedOperationException("Calendar event editing is not supported by this provider.")
  }
  suspend fun deleteEvent(event: CalendarEvent): Unit {
    throw UnsupportedOperationException("Calendar event deletion is not supported by this provider.")
  }
  suspend fun respondToInvitation(event: CalendarEvent, response: InvitationResponse) {
    throw UnsupportedOperationException("Responding to invitations is not supported by this provider.")
  }
  fun observeCalendarChanges(): Flow<Unit>
}

class DeviceCalendarRepository(
  private val context: Context,
  private val smartActionExtractor: SmartActionExtractor,
  private val calendarEventDao: CalendarEventDao? = null,
  private val appClock: AppClock = SystemAppClock,
) : CalendarRepository {

  override fun hasCalendarPermission(): Boolean {
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.READ_CALENDAR,
    ) == PackageManager.PERMISSION_GRANTED
  }

  override fun observeCalendarChanges(): Flow<Unit> = callbackFlow {
    if (!hasCalendarPermission()) {
      close()
      return@callbackFlow
    }
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) {
        trySend(Unit)
      }
    }
    context.contentResolver.registerContentObserver(
      CalendarContract.Events.CONTENT_URI,
      true,
      observer,
    )
    context.contentResolver.registerContentObserver(
      CalendarContract.Calendars.CONTENT_URI,
      true,
      observer,
    )
    awaitClose {
      context.contentResolver.unregisterContentObserver(observer)
    }
  }

  override suspend fun loadCachedEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    hiddenCalendarIds: Set<Long>,
  ): List<CalendarEvent> = withContext(Dispatchers.IO) {
    if (!hasCalendarPermission()) return@withContext emptyList()
    val dao = calendarEventDao ?: return@withContext emptyList()
    val zone = ZoneId.systemDefault()
    val startMillis = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val endMillis = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    dao.loadEventsBetween(startMillis, endMillis)
      .asSequence()
      .filterNot { it.calendarId in hiddenCalendarIds }
      .map { entity ->
        entity.toDomain().let { event ->
          event.copy(
            smartActions = smartActionExtractor.extractForEvent(
              title = event.title,
              location = event.location,
              description = event.description,
            ),
          )
        }
      }
      .toList()
  }

  override suspend fun cacheEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    events: List<CalendarEvent>,
  ) {
    val dao = calendarEventDao ?: return
    val zone = ZoneId.systemDefault()
    val startMillis = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val endMillis = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val now = appClock.nowMillis()
    withContext(Dispatchers.IO) {
      dao.replaceEventsBetween(
        startMillis = startMillis,
        endMillis = endMillis,
        events = events.map { CalendarEventEntity.fromDomain(it, now) },
        expirationCutoffMillis = now - ChronoUnit.DAYS.duration.toMillis() * 60,
      )
    }
  }

  private fun queryCalendarDisplayNames(): Map<Long, String> {
    if (!hasCalendarPermission()) return emptyMap()
    val projection = arrayOf(
      CalendarContract.Calendars._ID,
      CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
    )
    val names = mutableMapOf<Long, String>()
    runCatching {
      context.contentResolver.query(
        CalendarContract.Calendars.CONTENT_URI,
        projection,
        null,
        null,
        null,
      )?.use { cursor ->
        val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
        val nameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
        while (cursor.moveToNext()) {
          val id = cursor.getLong(idIdx)
          val displayName = cursor.getString(nameIdx).orEmpty().trim()
          if (displayName.isNotEmpty()) {
            names[id] = displayName
          }
        }
      }
    }
    return names
  }

  override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
    withContext(Dispatchers.IO) {
      if (!hasCalendarPermission()) return@withContext emptyList()

      val projection = arrayOf(
        CalendarContract.Calendars._ID,
        CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
        CalendarContract.Calendars.ACCOUNT_NAME,
        CalendarContract.Calendars.CALENDAR_COLOR,
        CalendarContract.Calendars.VISIBLE,
        CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
        CalendarContract.Calendars.IS_PRIMARY,
      )
      val calendars = mutableListOf<CalendarAccountInfo>()
      runCatching {
        context.contentResolver.query(
          CalendarContract.Calendars.CONTENT_URI,
          projection,
          null,
          null,
          "${CalendarContract.Calendars.ACCOUNT_NAME} ASC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC",
        )?.use { cursor ->
          val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
          val nameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
          val accountIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
          val colorIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_COLOR)
          val visibleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.VISIBLE)
          val accessIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
          val primaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)

          while (cursor.moveToNext()) {
            val id = cursor.getLong(idIdx)
            val systemVisible = cursor.getInt(visibleIdx) == 1
            if (systemVisible) {
              val accessLevel = if (accessIdx >= 0) {
                cursor.getInt(accessIdx)
              } else {
                CalendarContract.Calendars.CAL_ACCESS_OWNER
              }
              val isPrimary = primaryIdx >= 0 && cursor.getInt(primaryIdx) == 1
              calendars.add(
                CalendarAccountInfo(
                  id = id,
                  displayName = cursor.getString(nameIdx).orEmpty().ifBlank { "Calendar" },
                  accountName = cursor.getString(accountIdx).orEmpty(),
                  colorInt = cursor.getInt(colorIdx),
                  isVisible = id !in hiddenCalendarIds,
                  isPrimary = isPrimary,
                  canEdit = accessLevel >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                )
              )
            }
          }
        }
      }
      calendars
    }

  override suspend fun deleteCalendar(calendar: CalendarAccountInfo) {
    throw UnsupportedOperationException("Connect Google Calendar to delete calendars.")
  }

  override suspend fun loadEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    hiddenCalendarIds: Set<Long>,
  ): List<CalendarEvent> = withContext(Dispatchers.IO) {
    if (!hasCalendarPermission()) return@withContext emptyList()

    val freshCalendarNames = queryCalendarDisplayNames()
    val zone = ZoneId.systemDefault()
    val startMillis = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val endMillis = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
    ContentUris.appendId(builder, startMillis)
    ContentUris.appendId(builder, endMillis)

    val projection = arrayOf(
      CalendarContract.Instances.EVENT_ID,
      CalendarContract.Instances.CALENDAR_ID,
      CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
      CalendarContract.Instances.TITLE,
      CalendarContract.Instances.DESCRIPTION,
      CalendarContract.Instances.EVENT_LOCATION,
      CalendarContract.Instances.BEGIN,
      CalendarContract.Instances.END,
      CalendarContract.Instances.ALL_DAY,
      CalendarContract.Instances.DISPLAY_COLOR,
    )

    val events = mutableListOf<CalendarEvent>()
    runCatching {
      context.contentResolver.query(
        builder.build(),
        projection,
        "${CalendarContract.Instances.VISIBLE} = 1",
        null,
        "${CalendarContract.Instances.BEGIN} ASC",
      )?.use { cursor ->
        val eventIdIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
        val calIdIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
        val calNameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
        val titleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
        val descIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.DESCRIPTION)
        val locIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_LOCATION)
        val beginIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
        val endIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
        val allDayIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
        val colorIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.DISPLAY_COLOR)

        while (cursor.moveToNext()) {
          val calendarId = cursor.getLong(calIdIdx)
          if (calendarId in hiddenCalendarIds) continue

          val (title, isCancelled) = resolveCancelledEventTitle(cursor.getString(titleIdx).orEmpty())
          val description = cursor.getString(descIdx).orEmpty()
          val location = cursor.getString(locIdx).orEmpty()
          val calendarName = freshCalendarNames[calendarId] ?: cursor.getString(calNameIdx).orEmpty()
          val actions = smartActionExtractor.extractForEventWithSystemAi(
            title = title,
            location = location,
            description = description,
          )

          events.add(
            CalendarEvent(
              id = cursor.getLong(eventIdIdx),
              calendarId = calendarId,
              calendarName = calendarName,
              title = title,
              description = description,
              location = location,
              startMillis = cursor.getLong(beginIdx),
              endMillis = cursor.getLong(endIdx),
              allDay = cursor.getInt(allDayIdx) == 1,
              colorInt = cursor.getInt(colorIdx),
              smartActions = actions,
              isCancelled = isCancelled,
            )
          )
        }
      }
    }
    events
  }
}
