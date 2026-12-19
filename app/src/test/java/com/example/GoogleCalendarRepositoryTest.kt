package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.GoogleCalendarAuthorizationException
import com.example.data.calendar.RestGoogleCalendarRepository
import com.example.data.local.CadenceDatabase
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.InvitationResponse
import com.example.domain.parser.SmartActionExtractor
import com.example.domain.parser.NoOpContactMatcher
import com.example.domain.parser.NoOpSystemEntityClassifier
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleCalendarRepositoryTest {

  @Test
  fun `loads hidden subscribed calendars and paginated recurring event instances`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor(calendarResponses(requests))
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")

    val calendars = repository.loadCalendars(emptySet())
    assertEquals(3, calendars.size)
    val primary = calendars.first { it.googleCalendarId == PRIMARY_CALENDAR }
    assertTrue(primary.isPrimary)
    assertTrue(primary.canEdit)
    val subscribed = calendars.first { it.googleCalendarId == SUBSCRIBED_CALENDAR }
    assertEquals("Subscribed override", subscribed.displayName)
    assertTrue(subscribed.isVisible)
    assertFalse(subscribed.isPrimary)
    assertFalse(subscribed.canEdit)
    assertTrue(calendars.any { it.googleCalendarId == HIDDEN_CALENDAR })

    val events = repository.loadEvents(
      startDate = LocalDate.of(2026, 5, 4),
      endDate = LocalDate.of(2026, 5, 10),
      hiddenCalendarIds = emptySet(),
    )
    assertEquals(
      listOf("Timed occurrence", "Cancelled", "Prefix cancelled", "All-day event", "Subscribed event"),
      events.map { it.title },
    )
    assertEquals(4, events.count { it.googleCalendarId == PRIMARY_CALENDAR })
    assertEquals(SUBSCRIBED_CALENDAR, events.last().googleCalendarId)
    assertEquals("instance_1", events.first().googleEventId)
    assertFalse(events.first().isCancelled)
    assertEquals("cancelled_1", events[1].googleEventId)
    assertTrue(events[1].isCancelled)
    assertEquals("cancelled_prefix_1", events[2].googleEventId)
    assertTrue(events[2].isCancelled)
    assertEquals("https://calendar.google.com/event/instance_1", events.first().googleHtmlLink)
    assertEquals(listOf("guest@example.com"), events.first().attendees)
    assertTrue(events[3].allDay)
    assertEquals(
      LocalDate.of(2026, 5, 5).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      events[3].startMillis,
    )

    val calendarListRequests = requests.filter { it.url.encodedPath.endsWith("calendarList") }
    assertEquals(2, calendarListRequests.size)
    assertEquals("true", calendarListRequests.first().url.queryParameter("showHidden"))
    assertEquals("calendar-page-2", calendarListRequests.last().url.queryParameter("pageToken"))
    val primaryEventRequests = requests.filter {
      it.url.pathSegments.getOrNull(3) == PRIMARY_CALENDAR && it.url.pathSegments.lastOrNull() == "events"
    }
    assertEquals(2, primaryEventRequests.size)
    assertEquals("true", primaryEventRequests.first().url.queryParameter("singleEvents"))
    assertEquals("startTime", primaryEventRequests.first().url.queryParameter("orderBy"))
    assertNotNull(primaryEventRequests.first().url.queryParameter("timeMin"))
    assertEquals("events-page-2", primaryEventRequests.last().url.queryParameter("pageToken"))
    assertTrue(requests.all { it.header("Authorization") == "Bearer calendar-token" })
  }

  @Test
  fun `loads invitations and responds through the Google Calendar API`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        val path = request.url.encodedPath
        val body = when {
          path.endsWith("calendarList") -> """
            {"items":[{"id":"me@example.com","summary":"Me","primary":true,"accessRole":"owner"}]}
          """.trimIndent()
          path.endsWith("/events") -> """
            {"items":[
              {"id":"invite_1","summary":"Design review","start":{"dateTime":"2026-05-04T10:00:00Z"},"end":{"dateTime":"2026-05-04T10:30:00Z"},"organizer":{"email":"boss@example.com"},"attendees":[{"email":"me@example.com","self":true,"responseStatus":"needsAction"},{"email":"guest@example.com","responseStatus":"accepted"}]},
              {"id":"mine_1","summary":"My event","start":{"dateTime":"2026-05-04T11:00:00Z"},"end":{"dateTime":"2026-05-04T11:30:00Z"},"organizer":{"email":"me@example.com","self":true},"attendees":[{"email":"me@example.com","self":true,"responseStatus":"accepted"},{"email":"guest@example.com"}]}
            ]}
          """.trimIndent()
          else -> "{}"
        }
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")

    val events = repository.loadEvents(
      startDate = LocalDate.of(2026, 5, 4),
      endDate = LocalDate.of(2026, 5, 10),
      hiddenCalendarIds = emptySet(),
    )
    val invitation = events.first { it.googleEventId == "invite_1" }
    assertTrue(invitation.isInvitation)
    assertTrue(invitation.isAwaitingInvitationResponse)
    assertEquals("me@example.com", invitation.selfAttendeeEmail)
    assertEquals("needsAction", invitation.selfResponseStatus)
    val ownEvent = events.first { it.googleEventId == "mine_1" }
    assertFalse(ownEvent.isInvitation)
    assertFalse(ownEvent.isAwaitingInvitationResponse)

    repository.respondToInvitation(invitation, InvitationResponse.ACCEPTED)

    val patchRequest = requests.last()
    assertEquals("PATCH", patchRequest.method)
    assertEquals("me@example.com", patchRequest.url.pathSegments[3])
    assertEquals("invite_1", patchRequest.url.pathSegments.last())
    assertEquals("all", patchRequest.url.queryParameter("sendUpdates"))
    val buffer = Buffer()
    patchRequest.body!!.writeTo(buffer)
    val body = JSONObject(buffer.readUtf8())
    val attendees = body.getJSONArray("attendees")
    assertEquals(2, attendees.length())
    assertEquals("me@example.com", attendees.getJSONObject(0).getString("email"))
    assertEquals("accepted", attendees.getJSONObject(0).getString("responseStatus"))
    assertEquals("guest@example.com", attendees.getJSONObject(1).getString("email"))
    assertEquals("accepted", attendees.getJSONObject(1).getString("responseStatus"))
    assertFalse(invitation.copy(selfResponseStatus = "accepted").isAwaitingInvitationResponse)
  }

  @Test
  fun `updates event time and attendees through the Google Calendar API`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("{}".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")
    val event = CalendarEvent(
      id = 100L,
      calendarId = 200L,
      calendarName = "Work",
      title = "Planning",
      description = "Original description",
      location = "Room 1",
      startMillis = 1_000L,
      endMillis = 2_000L,
      allDay = false,
      colorInt = 0,
      googleCalendarId = "work@example.com",
      googleEventId = "event-123",
    )
    val updatedEvent = event.copy(
      title = "Updated planning",
      description = "New description",
      location = "Room 2",
      startMillis = 1_777_777_777_000L,
      endMillis = 1_777_781_377_000L,
      attendees = listOf("guest@example.com"),
    )

    repository.updateEvent(event, updatedEvent)

    val request = requests.single()
    assertEquals("PATCH", request.method)
    assertEquals("work@example.com", request.url.pathSegments[3])
    assertEquals("event-123", request.url.pathSegments.last())
    assertEquals("all", request.url.queryParameter("sendUpdates"))
    assertEquals("Bearer calendar-token", request.header("Authorization"))
    val buffer = Buffer()
    request.body!!.writeTo(buffer)
    val body = JSONObject(buffer.readUtf8())
    assertEquals("Updated planning", body.getString("summary"))
    assertEquals("New description", body.getString("description"))
    assertEquals("Room 2", body.getString("location"))
    assertEquals("guest@example.com", body.getJSONArray("attendees").getJSONObject(0).getString("email"))
    assertTrue(body.getJSONObject("start").has("dateTime"))
    assertTrue(body.getJSONObject("end").has("dateTime"))
  }

  @Test
  fun `moving an event to another calendar calls move before patching the destination`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("{}".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")
    val event = CalendarEvent(
      id = 100L,
      calendarId = 200L,
      calendarName = "Work",
      title = "Planning",
      description = "",
      location = "",
      startMillis = 1_000L,
      endMillis = 2_000L,
      allDay = false,
      colorInt = 0,
      googleCalendarId = "work@example.com",
      googleEventId = "event-123",
    )
    val updatedEvent = event.copy(
      calendarId = 300L,
      calendarName = "Personal",
      googleCalendarId = "personal@example.com",
      title = "Moved planning",
    )

    repository.updateEvent(event, updatedEvent)

    assertEquals(2, requests.size)
    val moveRequest = requests[0]
    assertEquals("POST", moveRequest.method)
    assertEquals("work@example.com", moveRequest.url.pathSegments[3])
    assertEquals("event-123", moveRequest.url.pathSegments[5])
    assertEquals("move", moveRequest.url.pathSegments[6])
    assertEquals("personal@example.com", moveRequest.url.queryParameter("destination"))
    assertEquals("all", moveRequest.url.queryParameter("sendUpdates"))
    val patchRequest = requests[1]
    assertEquals("PATCH", patchRequest.method)
    assertEquals("personal@example.com", patchRequest.url.pathSegments[3])
    assertEquals("event-123", patchRequest.url.pathSegments.last())
    assertEquals("all", patchRequest.url.queryParameter("sendUpdates"))
    val buffer = Buffer()
    patchRequest.body!!.writeTo(buffer)
    assertEquals("Moved planning", JSONObject(buffer.readUtf8()).getString("summary"))
  }

  @Test
  fun `clearing event recurrence sends an empty recurrence array`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("{}".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")
    val event = CalendarEvent(
      id = 100L,
      calendarId = 200L,
      calendarName = "Work",
      title = "Daily standup",
      description = "",
      location = "",
      startMillis = 1_000L,
      endMillis = 2_000L,
      allDay = false,
      colorInt = 0,
      googleCalendarId = "work@example.com",
      googleEventId = "event-123",
      recurrenceRule = "RRULE:FREQ=DAILY",
    )

    repository.updateEvent(event, event.copy(recurrenceRule = null))

    val request = requests.single()
    assertEquals("PATCH", request.method)
    val buffer = Buffer()
    request.body!!.writeTo(buffer)
    val body = JSONObject(buffer.readUtf8())
    assertTrue(body.has("recurrence"))
    assertEquals(0, body.getJSONArray("recurrence").length())
  }

  @Test
  fun `renameCalendar updates the calendar list display override`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"summaryOverride":"Projects"}""".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")
    val calendar = CalendarAccountInfo(
      id = 42L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0,
      googleCalendarId = "work@example.com",
      canEdit = true,
    )

    val renamedCalendar = repository.renameCalendar(calendar, "Projects")

    assertEquals("Projects", renamedCalendar.displayName)
    val request = requests.single()
    assertEquals("PATCH", request.method)
    assertEquals("work@example.com", request.url.pathSegments.last())
    assertEquals("Bearer calendar-token", request.header("Authorization"))
    val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
    assertEquals("Projects", JSONObject(body).getString("summaryOverride"))
  }

  @Test
  fun `renameCalendar supports subscribed read-only calendars and updates cached names`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val requests = Collections.synchronizedList(mutableListOf<Request>())
      val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val request = chain.request()
          requests.add(request)
          val path = request.url.encodedPath
          val isSubscribedPatch = request.method == "PATCH" &&
            request.url.pathSegments.lastOrNull() == SUBSCRIBED_CALENDAR
          val body = when {
            request.method == "GET" && path.endsWith("calendarList") -> """
              {"items":[
                {"id":"primary@example.com","summary":"Primary","backgroundColor":"#112233","primary":true,"accessRole":"owner"},
                {"id":"$SUBSCRIBED_CALENDAR","summary":"Holidays","backgroundColor":"#0B8043","accessRole":"reader"}
              ]}
            """.trimIndent()
            isSubscribedPatch -> """
              {"id":"$SUBSCRIBED_CALENDAR","summaryOverride":"Family Holidays"}
            """.trimIndent()
            path.endsWith("/events") && request.url.pathSegments.getOrNull(3) == SUBSCRIBED_CALENDAR -> """
              {"items":[{"id":"holiday_1","summary":"Holiday","start":{"date":"2026-05-04"},"end":{"date":"2026-05-05"}}]}
            """.trimIndent()
            path.endsWith("/events") -> """{"items":[]}"""
            else -> "{}"
          }
          val code = if (request.method == "PATCH" && !isSubscribedPatch) 404 else 200
          Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 404) "Not Found" else "OK")
            .body(body.toResponseBody(JSON_MEDIA_TYPE))
            .build()
        }
        .build()
      val repository = RestGoogleCalendarRepository(
        smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
        calendarEventDao = database.calendarEventDao(),
        client = client,
        calendarAccountDao = database.calendarAccountDao(),
      )
      repository.setAccessToken("calendar-token")

      val subscribed = repository.loadCalendars(emptySet()).first { it.googleCalendarId == SUBSCRIBED_CALENDAR }
      assertFalse(subscribed.canEdit)
      assertEquals("Holidays", subscribed.displayName)
      val events = repository.loadEvents(
        startDate = LocalDate.of(2026, 5, 4),
        endDate = LocalDate.of(2026, 5, 4),
        hiddenCalendarIds = emptySet(),
      )
      repository.cacheEvents(LocalDate.of(2026, 5, 4), LocalDate.of(2026, 5, 4), events)
      assertEquals("Holidays", events.single().calendarName)

      val renamed = repository.renameCalendar(subscribed, "Family Holidays")

      assertEquals("Family Holidays", renamed.displayName)
      assertFalse(renamed.canEdit)
      assertFalse(renamed.isPrimary)
      assertEquals(subscribed.id, renamed.id)
      val request = requests.single { it.method == "PATCH" }
      assertEquals(SUBSCRIBED_CALENDAR, request.url.pathSegments.last())
      assertEquals("calendarList", request.url.pathSegments[request.url.pathSegments.size - 2])
      assertEquals("Bearer calendar-token", request.header("Authorization"))
      val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
      assertEquals("Family Holidays", JSONObject(body).getString("summaryOverride"))

      val cachedCalendars = repository.loadCachedCalendars(emptySet())
      val cachedSubscribed = cachedCalendars.first { it.id == subscribed.id }
      assertEquals("Family Holidays", cachedSubscribed.displayName)
      assertFalse(cachedSubscribed.canEdit)
      val cachedEvents = repository.loadCachedEvents(
        startDate = LocalDate.of(2026, 5, 4),
        endDate = LocalDate.of(2026, 5, 4),
        hiddenCalendarIds = emptySet(),
      )
      assertEquals("Family Holidays", cachedEvents.single().calendarName)
    } finally {
      database.close()
    }
  }

  @Test
  fun `renameCalendar falls back to trimmed title when response omits summaryOverride`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("{}".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")
    val calendar = CalendarAccountInfo(
      id = 42L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0,
      googleCalendarId = "work@example.com",
      canEdit = true,
    )

    val renamedCalendar = repository.renameCalendar(calendar, "  Projects  ")

    assertEquals("Projects", renamedCalendar.displayName)
    val request = requests.single()
    assertEquals("Projects", JSONObject(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).getString("summaryOverride"))
  }

  @Test
  fun `renameCalendar validates connection and id and surfaces API errors`() = runBlocking {
    val calendar = CalendarAccountInfo(
      id = 42L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0,
      googleCalendarId = "work@example.com",
      canEdit = true,
    )
    val disconnected = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = OkHttpClient(),
    )
    val authError = runCatching { disconnected.renameCalendar(calendar, "Projects") }.exceptionOrNull()
    assertTrue(authError is GoogleCalendarAuthorizationException)
    assertTrue(authError?.message?.contains("Connect Google Calendar") == true)

    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(400)
          .message("Bad Request")
          .body("""{"error":{"message":"Calendar cannot be renamed"}}""".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")

    val missingIdError = runCatching {
      repository.renameCalendar(calendar.copy(googleCalendarId = null), "Projects")
    }.exceptionOrNull()
    assertTrue(missingIdError is IllegalArgumentException)

    val blankTitleError = runCatching {
      repository.renameCalendar(calendar, "   ")
    }.exceptionOrNull()
    assertTrue(blankTitleError is IllegalArgumentException)

    val apiError = runCatching {
      repository.renameCalendar(calendar, "Projects")
    }.exceptionOrNull()
    assertTrue(apiError?.message?.contains("Calendar cannot be renamed") == true)
  }

  @Test
  fun `creates and deletes event with extended fields through the Google Calendar API`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        val responseBody = if (request.method == "POST") {
          """
          {"id":"created-42","summary":"Launch Review","status":"confirmed",
          "start":{"dateTime":"2026-05-04T09:00:00Z","timeZone":"America/New_York"},
          "end":{"dateTime":"2026-05-04T10:00:00Z","timeZone":"America/New_York"},
          "htmlLink":"https://calendar.google.com/event/created-42"}
          """.trimIndent()
        } else {
          ""
        }
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(if (request.method == "DELETE") 204 else 200)
          .message("OK")
          .body(responseBody.toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")

    val newEvent = CalendarEvent(
      id = 0L,
      calendarId = 200L,
      calendarName = "Work",
      title = "Launch Review",
      description = "Final checklist",
      location = "Conf B",
      startMillis = 1_777_885_200_000L,
      endMillis = 1_777_888_800_000L,
      allDay = false,
      colorInt = 0,
      attendees = listOf("alice@example.com"),
      googleCalendarId = "work@example.com",
      recurrenceRule = "Weekly",
      colorId = "9",
      timeZoneId = "America/New_York",
      visibility = "private",
      transparency = "transparent",
    )

    val created = repository.createEvent("work@example.com", newEvent)
    assertEquals("created-42", created.googleEventId)
    assertEquals("work@example.com", created.googleCalendarId)
    assertEquals("Weekly", created.recurrenceRule)
    assertEquals("9", created.colorId)
    assertEquals("America/New_York", created.timeZoneId)
    assertEquals("private", created.visibility)
    assertEquals("transparent", created.transparency)

    val postRequest = requests[0]
    assertEquals("POST", postRequest.method)
    assertEquals("work@example.com", postRequest.url.pathSegments[3])
    assertEquals("events", postRequest.url.pathSegments.last())
    assertEquals("all", postRequest.url.queryParameter("sendUpdates"))
    val buffer = Buffer()
    postRequest.body!!.writeTo(buffer)
    val body = JSONObject(buffer.readUtf8())
    assertEquals("Launch Review", body.getString("summary"))
    assertEquals("RRULE:FREQ=WEEKLY", body.getJSONArray("recurrence").getString(0))
    assertEquals("9", body.getString("colorId"))
    assertEquals("private", body.getString("visibility"))
    assertEquals("transparent", body.getString("transparency"))
    assertEquals("America/New_York", body.getJSONObject("start").getString("timeZone"))

    repository.deleteEvent(created)
    val deleteRequest = requests[1]
    assertEquals("DELETE", deleteRequest.method)
    assertEquals("work@example.com", deleteRequest.url.pathSegments[3])
    assertEquals("created-42", deleteRequest.url.pathSegments.last())
  }

  @Test
  fun `creates secondary calendar through the Google Calendar API`() = runBlocking {
    val requests = Collections.synchronizedList(mutableListOf<Request>())
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"id":"project_cal@group.calendar.google.com","summary":"Project"}""".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")

    val created = repository.createCalendar("Project")

    assertEquals("Project", created.displayName)
    assertEquals("project_cal@group.calendar.google.com", created.googleCalendarId)
    assertTrue(created.canEdit)
    assertFalse(created.isPrimary)
    val request = requests.single()
    assertEquals("POST", request.method)
    assertEquals("calendars", request.url.pathSegments.last())
    assertEquals("Bearer calendar-token", request.header("Authorization"))
    val buffer = Buffer()
    request.body!!.writeTo(buffer)
    val body = JSONObject(buffer.readUtf8())
    assertEquals("Project", body.getString("summary"))
  }

  @Test
  fun `event scope failures request Google Calendar reauthorization`() = runBlocking {
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(403)
          .message("Forbidden")
          .body(
            """{"error":{"message":"User does not have edit access","errors":[{"reason":"insufficientPermissions"}]}}"""
              .toResponseBody(JSON_MEDIA_TYPE),
          )
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")
    val event = CalendarEvent(
      id = 100L,
      calendarId = 200L,
      calendarName = "Work",
      title = "Planning",
      description = "",
      location = "",
      startMillis = 1_000L,
      endMillis = 2_000L,
      allDay = false,
      colorInt = 0,
      googleCalendarId = "work@example.com",
      googleEventId = "event-123",
    )

    val error = runCatching { repository.updateEvent(event, event) }.exceptionOrNull()

    assertTrue(error is GoogleCalendarAuthorizationException)
    assertTrue(error?.message?.contains("User does not have edit access") == true)
  }

  @Test
  fun `unauthorized calendar requests require reauthorization`() = runBlocking {
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(401)
          .message("Unauthorized")
          .body("{}".toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("expired-token")

    val error = runCatching { repository.loadCalendars(emptySet()) }.exceptionOrNull()
    assertTrue(error is GoogleCalendarAuthorizationException)
    assertFalse(error?.message.isNullOrBlank())
  }

  @Test
  fun `loadCalendars maps calendar colorId 14 to modern Peacock instead of classic backgroundColor`() = runBlocking {
    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val request = chain.request()
        val body = if (request.url.encodedPath.endsWith("calendarList")) {
          """
            {"items":[{"id":"peacock@example.com","summary":"Peacock","colorId":"14","backgroundColor":"#9fe1e7","primary":true,"accessRole":"owner"}]}
          """.trimIndent()
        } else {
          "{\"items\":[]}"
        }
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(JSON_MEDIA_TYPE))
          .build()
      }
      .build()
    val repository = RestGoogleCalendarRepository(
      smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
      client = client,
    )
    repository.setAccessToken("calendar-token")

    val calendar = repository.loadCalendars(emptySet()).single()

    assertEquals(0xFF039BE5.toInt(), calendar.colorInt)
  }

  @Test
  fun `loadCalendars caches accounts locally and refreshes stale cached event calendar names`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      var calendarSummary = "Original Work"
      val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
          val request = chain.request()
          val path = request.url.encodedPath
          val body = when {
            path.endsWith("calendarList") -> """
              {"items":[{"id":"work@example.com","summary":"$calendarSummary","backgroundColor":"#039BE5","primary":true,"accessRole":"owner"}]}
            """.trimIndent()
            path.endsWith("/events") -> """
              {"items":[{"id":"evt_1","summary":"Cancelled: Architecture Sync","status":"confirmed","start":{"dateTime":"2026-05-04T09:00:00Z"},"end":{"dateTime":"2026-05-04T10:00:00Z"}}]}
            """.trimIndent()
            else -> "{}"
          }
          Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody(JSON_MEDIA_TYPE))
            .build()
        }
        .build()

      val repository = RestGoogleCalendarRepository(
        smartActionExtractor = SmartActionExtractor(NoOpContactMatcher, NoOpSystemEntityClassifier),
        calendarEventDao = database.calendarEventDao(),
        client = client,
        calendarAccountDao = database.calendarAccountDao(),
      )
      repository.setAccessToken("calendar-token")

      val initialCalendars = repository.loadCalendars(emptySet())
      assertEquals("Original Work", initialCalendars.single().displayName)
      val events = repository.loadEvents(
        startDate = LocalDate.of(2026, 5, 1),
        endDate = LocalDate.of(2026, 5, 31),
        hiddenCalendarIds = emptySet(),
      )
      assertEquals("Architecture Sync", events.single().title)
      assertTrue(events.single().isCancelled)
      repository.cacheEvents(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), events)

      calendarSummary = "Renamed Work"
      val refreshedCalendars = repository.loadCalendars(emptySet())
      assertEquals("Renamed Work", refreshedCalendars.single().displayName)

      val cachedCalendars = repository.loadCachedCalendars(emptySet())
      assertEquals("Renamed Work", cachedCalendars.single().displayName)
      val cachedEvents = repository.loadCachedEvents(
        startDate = LocalDate.of(2026, 5, 1),
        endDate = LocalDate.of(2026, 5, 31),
        hiddenCalendarIds = emptySet(),
      )
      assertEquals("Renamed Work", cachedEvents.single().calendarName)
      assertEquals("Architecture Sync", cachedEvents.single().title)
      assertTrue(cachedEvents.single().isCancelled)
    } finally {
      database.close()
    }
  }

  private fun calendarResponses(requests: MutableList<Request>) = Interceptor { chain ->
    val request = chain.request()
    requests.add(request)
    val path = request.url.encodedPath
    val body = when {
      path.endsWith("calendarList") && request.url.queryParameter("pageToken") == null -> """
        {"items":[
          {"id":"$PRIMARY_CALENDAR","summary":"Primary","backgroundColor":"#112233","selected":true,"primary":true,"accessRole":"owner"},
          {"id":"$SUBSCRIBED_CALENDAR","summary":"Subscribed","summaryOverride":"Subscribed override","selected":false,"hidden":true,"backgroundColor":"#445566","accessRole":"reader"}
        ],"nextPageToken":"calendar-page-2"}
      """.trimIndent()
      path.endsWith("calendarList") -> """
        {"items":[{"id":"$HIDDEN_CALENDAR","summary":"Hidden","selected":false,"hidden":true,"accessRole":"freeBusyReader"}]}
      """.trimIndent()
      path.endsWith("/events") -> when {
        request.url.pathSegments.getOrNull(3) == PRIMARY_CALENDAR &&
          request.url.queryParameter("pageToken") == null -> """
            {"items":[
              {"id":"instance_1","summary":"Timed occurrence","status":"confirmed","start":{"dateTime":"2026-05-04T10:00:00Z"},"end":{"dateTime":"2026-05-04T10:30:00Z"},"htmlLink":"https://calendar.google.com/event/instance_1","attendees":[{"email":"guest@example.com"}]},
              {"id":"cancelled_1","summary":"Cancelled","status":"cancelled","start":{"dateTime":"2026-05-04T11:00:00Z"},"end":{"dateTime":"2026-05-04T11:30:00Z"}},
              {"id":"cancelled_prefix_1","summary":"Cancelled: Prefix cancelled","status":"confirmed","start":{"dateTime":"2026-05-04T12:00:00Z"},"end":{"dateTime":"2026-05-04T12:30:00Z"}}
            ],"nextPageToken":"events-page-2"}
          """.trimIndent()
        request.url.pathSegments.getOrNull(3) == PRIMARY_CALENDAR -> """
          {"items":[{"id":"all_day_1","summary":"All-day event","start":{"date":"2026-05-05"},"end":{"date":"2026-05-06"}}]}
        """.trimIndent()
        request.url.pathSegments.getOrNull(3) == SUBSCRIBED_CALENDAR -> """
          {"items":[{"id":"subscribed_event","summary":"Subscribed event","start":{"dateTime":"2026-05-06T09:00:00Z"},"end":{"dateTime":"2026-05-06T10:00:00Z"}}]}
        """.trimIndent()
        else -> """{"items":[]}"""
      }
      else -> "{}"
    }
    Response.Builder()
      .request(request)
      .protocol(Protocol.HTTP_1_1)
      .code(
        if (path.endsWith("/events") && request.url.pathSegments.getOrNull(3) == HIDDEN_CALENDAR) 403 else 200,
      )
      .message(if (path.endsWith("/events") && request.url.pathSegments.getOrNull(3) == HIDDEN_CALENDAR) "Forbidden" else "OK")
      .body(body.toResponseBody(JSON_MEDIA_TYPE))
      .build()
  }

  companion object {
    private const val PRIMARY_CALENDAR = "primary@example.com"
    private const val SUBSCRIBED_CALENDAR = "subscribed@group.calendar.google.com"
    private const val HIDDEN_CALENDAR = "hidden@group.calendar.google.com"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}