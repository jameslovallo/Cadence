package com.example

import com.example.data.calendar.GoogleCalendarAuthorizationException
import com.example.data.calendar.RestGoogleCalendarRepository
import com.example.domain.model.CalendarEvent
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
      listOf("Timed occurrence", "Cancelled", "All-day event", "Subscribed event"),
      events.map { it.title },
    )
    assertEquals(3, events.count { it.googleCalendarId == PRIMARY_CALENDAR })
    assertEquals(SUBSCRIBED_CALENDAR, events.last().googleCalendarId)
    assertEquals("instance_1", events.first().googleEventId)
    assertFalse(events.first().isCancelled)
    assertEquals("cancelled_1", events[1].googleEventId)
    assertTrue(events[1].isCancelled)
    assertEquals("https://calendar.google.com/event/instance_1", events.first().googleHtmlLink)
    assertEquals(listOf("guest@example.com"), events.first().attendees)
    assertTrue(events[2].allDay)
    assertEquals(
      LocalDate.of(2026, 5, 5).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      events[2].startMillis,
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
            """{"error":{"errors":[{"reason":"insufficientPermissions"}]}}"""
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
              {"id":"cancelled_1","summary":"Cancelled","status":"cancelled","start":{"dateTime":"2026-05-04T11:00:00Z"},"end":{"dateTime":"2026-05-04T11:30:00Z"}}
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