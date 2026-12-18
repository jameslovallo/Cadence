package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CalendarEventEntity
import com.example.data.local.CadenceDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalendarEventCacheTest {

  @Test
  fun `calendar events are persisted by occurrence and replaced for refreshed range`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val dao = database.calendarEventDao()
      val firstOccurrence = CalendarEventEntity(
        id = 42L,
        startMillis = 1_000L,
        calendarId = 3L,
        calendarName = "Work",
        title = "Planning",
        description = "",
        location = "",
        endMillis = 2_000L,
        allDay = false,
        colorInt = 0xFF123456.toInt(),
        cachedAtMillis = 10L,
        attendeesJson = """["guest@example.com"]""",
      )
      val secondOccurrence = firstOccurrence.copy(
        startMillis = 3_000L,
        endMillis = 4_000L,
        isCancelled = true,
      )

      dao.replaceEventsBetween(
        startMillis = 1_000L,
        endMillis = 5_000L,
        events = listOf(firstOccurrence, secondOccurrence),
        expirationCutoffMillis = 0L,
      )

      assertEquals(
        listOf(firstOccurrence, secondOccurrence),
        dao.loadEventsBetween(1_000L, 5_000L),
      )
      assertEquals(listOf("guest@example.com"), firstOccurrence.toDomain().attendees)
      assertEquals(firstOccurrence, CalendarEventEntity.fromDomain(firstOccurrence.toDomain(), 10L))
      assertTrue(secondOccurrence.toDomain().isCancelled)

      val invitationEntity = firstOccurrence.copy(
        isInvitation = true,
        selfAttendeeEmail = "me@example.com",
        selfResponseStatus = "needsAction",
        attendeeResponseStatusesJson = """{"me@example.com":"needsAction"}""",
      )
      val invitationDomain = invitationEntity.toDomain()
      assertTrue(invitationDomain.isAwaitingInvitationResponse)
      assertEquals("me@example.com", invitationDomain.selfAttendeeEmail)
      assertEquals(mapOf("me@example.com" to "needsAction"), invitationDomain.attendeeResponseStatuses)

      val canceledPrefix = firstOccurrence.copy(
        title = "Canceled: Weekly Review",
        isCancelled = false,
      )
      assertEquals("Weekly Review", canceledPrefix.toDomain().title)
      assertTrue(canceledPrefix.toDomain().isCancelled)

      dao.replaceEventsBetween(
        startMillis = 1_000L,
        endMillis = 5_000L,
        events = emptyList(),
        expirationCutoffMillis = 0L,
      )

      assertTrue(dao.loadEventsBetween(1_000L, 5_000L).isEmpty())

      val legacyPrefixed = firstOccurrence.copy(
        title = "Cancelled: Weekly Review",
        isCancelled = false,
      )
      assertEquals("Weekly Review", legacyPrefixed.toDomain().title)
      assertTrue(legacyPrefixed.toDomain().isCancelled)

      val accountDao = database.calendarAccountDao()
      accountDao.replaceAll(
        listOf(
          com.example.data.local.CalendarAccountEntity(
            id = 3L,
            displayName = "Work",
            accountName = "Google Calendar",
            colorInt = 0xFF039BE5.toInt(),
            googleCalendarId = "work@example.com",
            isPrimary = true,
            canEdit = true,
          ),
        ),
      )
      assertEquals("Work", accountDao.loadCalendars().single().displayName)
    } finally {
      database.close()
    }
  }
}