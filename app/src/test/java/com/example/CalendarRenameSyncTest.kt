package com.example

import android.Manifest
import android.app.Application
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.DeviceCalendarRepository
import com.example.domain.parser.SmartActionExtractor
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboCursor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalendarRenameSyncTest {

  private lateinit var app: Application

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
  }

  @Test
  fun `loadEvents resolves latest renamed calendar name from Calendars table`() = runTest {
    val today = LocalDate.of(2026, 12, 13)
    val zone = ZoneId.systemDefault()
    val startMillis = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
    val endMillis = today.atTime(11, 0).atZone(zone).toInstant().toEpochMilli()

    val contentResolver = shadowOf(app.contentResolver)
    val calendarsCursorFactory = {
      RoboCursor().apply {
        setColumnNames(
          listOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
          )
        )
        setResults(
          arrayOf<Array<Any?>>(
            arrayOf<Any?>(7L, "Renamed Family Calendar", "user@gmail.com", 0xFF1B5E7A.toInt(), 1),
          )
        )
      }
    }
    contentResolver.setCursor(CalendarContract.Calendars.CONTENT_URI, calendarsCursorFactory())

    val instancesBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
    val qStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val qEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    android.content.ContentUris.appendId(instancesBuilder, qStart)
    android.content.ContentUris.appendId(instancesBuilder, qEnd)

    contentResolver.setCursor(
      instancesBuilder.build(),
      RoboCursor().apply {
        setColumnNames(
          listOf(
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
        )
        setResults(
          arrayOf<Array<Any?>>(
            arrayOf<Any?>(
              100L,
              7L,
              "Old Calendar Name",
              "Weekly Check-in",
              "",
              "",
              startMillis,
              endMillis,
              0,
              0xFF1B5E7A.toInt(),
            )
          )
        )
      },
    )

    val repo = DeviceCalendarRepository(app, SmartActionExtractor())
    val calendars = repo.loadCalendars(emptySet())
    // Provide a fresh cursor for the next query (mimicking real Android ContentResolver.query)
    contentResolver.setCursor(CalendarContract.Calendars.CONTENT_URI, calendarsCursorFactory())
    val events = repo.loadEvents(today, today, emptySet())

    assertEquals("Renamed Family Calendar", calendars.single().displayName)
    assertEquals("Renamed Family Calendar", events.single().calendarName)
  }
}
