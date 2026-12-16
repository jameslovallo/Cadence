package com.example

import com.example.data.calendar.GoogleCalendarAuthorizationException
import com.example.data.calendar.RestGoogleCalendarRepository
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
    assertEquals("Subscribed override", calendars.first { it.googleCalendarId == SUBSCRIBED_CALENDAR }.displayName)
    assertTrue(calendars.first { it.googleCalendarId == SUBSCRIBED_CALENDAR }.isVisible)
    assertTrue(calendars.any { it.googleCalendarId == HIDDEN_CALENDAR })

    val events = repository.loadEvents(
      startDate = LocalDate.of(2026, 5, 4),
      endDate = LocalDate.of(2026, 5, 10),
      hiddenCalendarIds = emptySet(),
    )
    assertEquals(listOf("Timed occurrence", "All-day event", "Subscribed event"), events.map { it.title })
    assertEquals(2, events.count { it.googleCalendarId == PRIMARY_CALENDAR })
    assertEquals(SUBSCRIBED_CALENDAR, events.last().googleCalendarId)
    assertEquals("instance_1", events.first().googleEventId)
    assertEquals("https://calendar.google.com/event/instance_1", events.first().googleHtmlLink)
    assertTrue(events[1].allDay)
    assertEquals(
      LocalDate.of(2026, 5, 5).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      events[1].startMillis,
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
          {"id":"$PRIMARY_CALENDAR","summary":"Primary","backgroundColor":"#112233","selected":true},
          {"id":"$SUBSCRIBED_CALENDAR","summary":"Subscribed","summaryOverride":"Subscribed override","selected":false,"hidden":true,"backgroundColor":"#445566"}
        ],"nextPageToken":"calendar-page-2"}
      """.trimIndent()
      path.endsWith("calendarList") -> """
        {"items":[{"id":"$HIDDEN_CALENDAR","summary":"Hidden","selected":false,"hidden":true}]}
      """.trimIndent()
      path.endsWith("/events") -> when {
        request.url.pathSegments.getOrNull(3) == PRIMARY_CALENDAR &&
          request.url.queryParameter("pageToken") == null -> """
            {"items":[
              {"id":"instance_1","summary":"Timed occurrence","status":"confirmed","start":{"dateTime":"2026-05-04T10:00:00Z"},"end":{"dateTime":"2026-05-04T10:30:00Z"},"htmlLink":"https://calendar.google.com/event/instance_1"},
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