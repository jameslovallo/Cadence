package com.example.data.calendar

import android.graphics.Color
import com.example.data.local.CalendarEventDao
import com.example.data.local.CalendarEventEntity
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.parser.SmartActionExtractor
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class GoogleCalendarAuthorizationException(message: String) : IOException(message)
class GoogleCalendarRequestException(val statusCode: Int, message: String) : IOException(message)

class RestGoogleCalendarRepository(
  private val smartActionExtractor: SmartActionExtractor,
  private val calendarEventDao: CalendarEventDao? = null,
  private val client: OkHttpClient = OkHttpClient(),
) : CalendarRepository {

  @Volatile private var accessToken: String? = null
  @Volatile private var lastLoadedCalendars: List<CalendarAccountInfo> = emptyList()

  override fun setAccessToken(accessToken: String?) {
    if (this.accessToken != accessToken) lastLoadedCalendars = emptyList()
    this.accessToken = accessToken
  }

  override fun hasCalendarPermission(): Boolean = !accessToken.isNullOrBlank()

  override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()

  override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
    withContext(Dispatchers.IO) {
      val token = accessToken ?: return@withContext emptyList()
      val calendars = fetchCalendarList(token)
      lastLoadedCalendars = calendars
      calendars.map { calendar ->
        calendar.copy(isVisible = calendar.id !in hiddenCalendarIds)
      }
    }

  override suspend fun loadCachedEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    hiddenCalendarIds: Set<Long>,
  ): List<CalendarEvent> = withContext(Dispatchers.IO) {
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
    val now = System.currentTimeMillis()
    withContext(Dispatchers.IO) {
      dao.replaceEventsBetween(
        startMillis = startMillis,
        endMillis = endMillis,
        events = events.map { CalendarEventEntity.fromDomain(it, now) },
        expirationCutoffMillis = now - ChronoUnit.DAYS.duration.toMillis() * 60,
      )
    }
  }

  override suspend fun loadEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    hiddenCalendarIds: Set<Long>,
  ): List<CalendarEvent> = withContext(Dispatchers.IO) {
    val token = accessToken ?: return@withContext emptyList()
    val calendars = lastLoadedCalendars.ifEmpty { fetchCalendarList(token) }
    val start = startDate.atStartOfDay(ZoneId.systemDefault()).toInstant()
    val end = endDate.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()
    val startText = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(start.atZone(ZoneId.systemDefault()))
    val endText = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(end.atZone(ZoneId.systemDefault()))
    val events = mutableListOf<CalendarEvent>()
    for (calendar in calendars) {
      if (calendar.id in hiddenCalendarIds) continue
      val googleCalendarId = calendar.googleCalendarId ?: continue
      var pageToken: String? = null
      try {
        do {
          val json = executeGet(
            eventsUrl(googleCalendarId, startText, endText, pageToken),
            token,
          )
          val items = json.optJSONArray("items")
          if (items != null) {
            for (index in 0 until items.length()) {
              val item = items.optJSONObject(index) ?: continue
              if (item.optString("status") == "cancelled") continue
              val eventId = item.optString("id").takeIf { it.isNotBlank() } ?: continue
              val startObject = item.optJSONObject("start") ?: continue
              val endObject = item.optJSONObject("end") ?: continue
              val startMillis = parseTime(startObject)
              val endMillis = parseTime(endObject)
              val title = item.optString("summary").ifBlank { "(No title)" }
              val description = item.optString("description")
              val location = item.optString("location")
              events.add(
                CalendarEvent(
                  id = stableId("event:${googleCalendarId}:$eventId"),
                  calendarId = calendar.id,
                  calendarName = calendar.displayName,
                  title = title,
                  description = description,
                  location = location,
                  startMillis = startMillis,
                  endMillis = endMillis,
                  allDay = startObject.has("date") && !startObject.has("dateTime"),
                  colorInt = calendar.colorInt,
                  smartActions = smartActionExtractor.extractForEventWithSystemAi(
                    title = title,
                    location = location,
                    description = description,
                  ),
                  googleCalendarId = googleCalendarId,
                  googleEventId = eventId,
                  googleHtmlLink = item.optString("htmlLink").takeIf { it.isNotBlank() },
                ),
              )
            }
          }
          pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
      } catch (error: GoogleCalendarRequestException) {
        if (error.statusCode != 403 && error.statusCode != 404) throw error
      }
    }
    events.sortedBy { it.startMillis }
  }

  private fun fetchCalendarList(token: String): List<CalendarAccountInfo> {
    val calendars = mutableListOf<CalendarAccountInfo>()
    var pageToken: String? = null
    do {
      val url = CALENDAR_LIST_URL.toHttpUrl().newBuilder()
        .addQueryParameter("showHidden", "true")
        .addQueryParameter("maxResults", "250")
        .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
        .build()
      val json = executeGet(url, token)
      val items = json.optJSONArray("items")
      if (items != null) {
        for (index in 0 until items.length()) {
          val item = items.optJSONObject(index) ?: continue
          val googleCalendarId = item.optString("id").takeIf { it.isNotBlank() } ?: continue
          val displayName = item.optString("summaryOverride")
            .ifBlank { item.optString("summary") }
            .ifBlank { googleCalendarId }
          calendars.add(
            CalendarAccountInfo(
              id = stableId("calendar:$googleCalendarId"),
              displayName = displayName,
              accountName = "Google Calendar",
              colorInt = parseColor(item.optString("backgroundColor")),
              googleCalendarId = googleCalendarId,
            ),
          )
        }
      }
      pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
    } while (pageToken != null)
    return calendars
  }

  private fun executeGet(url: HttpUrl, token: String): JSONObject {
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $token")
      .get()
      .build()
    client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) throw requestError("read calendar data", response.code)
      return JSONObject(response.body?.string().orEmpty())
    }
  }

  private fun eventsUrl(
    calendarId: String,
    startTime: String,
    endTime: String,
    pageToken: String?,
  ): HttpUrl = EVENTS_BASE_URL.toHttpUrl().newBuilder()
    .addPathSegment(calendarId)
    .addPathSegment("events")
    .addQueryParameter("timeMin", startTime)
    .addQueryParameter("timeMax", endTime)
    .addQueryParameter("singleEvents", "true")
    .addQueryParameter("orderBy", "startTime")
    .addQueryParameter("maxResults", "2500")
    .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
    .build()

  private fun requestError(operation: String, statusCode: Int): IOException =
    if (statusCode == 401) {
      GoogleCalendarAuthorizationException(
        "Google Calendar access expired or was revoked. Reconnecting to Google…",
      )
    } else {
      GoogleCalendarRequestException(statusCode, "Google Calendar $operation failed ($statusCode).")
    }

  private fun parseTime(value: JSONObject): Long {
    val allDayDate = value.optString("date").takeIf { it.isNotBlank() }
    if (allDayDate != null) {
      return LocalDate.parse(allDayDate).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    val rawDateTime = value.optString("dateTime")
    val instant = runCatching { Instant.parse(rawDateTime) }.getOrNull()
      ?: runCatching { OffsetDateTime.parse(rawDateTime).toInstant() }.getOrNull()
      ?: LocalDateTime.parse(rawDateTime).atZone(
        runCatching { ZoneId.of(value.optString("timeZone")) }.getOrDefault(ZoneId.systemDefault()),
      ).toInstant()
    return instant.toEpochMilli()
  }

  private fun parseColor(value: String): Int =
    runCatching { Color.parseColor(value) }.getOrDefault(Color.GRAY)

  private fun stableId(value: String): Long {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return ByteBuffer.wrap(digest).long
  }

  companion object {
    const val GOOGLE_CALENDAR_LIST_SCOPE = "https://www.googleapis.com/auth/calendar.calendarlist.readonly"
    const val GOOGLE_CALENDAR_EVENTS_SCOPE = "https://www.googleapis.com/auth/calendar.events.readonly"
    private const val CALENDAR_LIST_URL = "https://www.googleapis.com/calendar/v3/users/me/calendarList"
    private const val EVENTS_BASE_URL = "https://www.googleapis.com/calendar/v3/calendars"
  }
}