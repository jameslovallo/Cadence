package com.example.data.calendar

import android.graphics.Color
import com.example.data.local.CalendarAccountDao
import com.example.data.local.CalendarAccountEntity
import com.example.data.local.CalendarEventDao
import com.example.data.local.CalendarEventEntity
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.GoogleCalendarColors
import com.example.domain.model.GoogleCalendarEventColors
import com.example.domain.model.INVITATION_STATUS_NEEDS_ACTION
import com.example.domain.model.InvitationResponse
import com.example.domain.model.resolveCancelledEventTitle
import com.example.domain.parser.SmartActionExtractor
import com.example.domain.time.AppClock
import com.example.domain.time.SystemAppClock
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GoogleCalendarAuthorizationException(message: String) : IOException(message)
class GoogleCalendarRequestException(val statusCode: Int, message: String) : IOException(message)

class RestGoogleCalendarRepository(
  private val smartActionExtractor: SmartActionExtractor,
  private val calendarEventDao: CalendarEventDao? = null,
  private val client: OkHttpClient = OkHttpClient(),
  private val calendarAccountDao: CalendarAccountDao? = null,
  private val appClock: AppClock = SystemAppClock,
) : CalendarRepository {

  @Volatile private var accessToken: String? = null
  @Volatile private var lastLoadedCalendars: List<CalendarAccountInfo> = emptyList()

  override fun setAccessToken(accessToken: String?) {
    if (this.accessToken != accessToken) lastLoadedCalendars = emptyList()
    this.accessToken = accessToken
  }

  override fun hasCalendarPermission(): Boolean = !accessToken.isNullOrBlank()

  override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()

  override suspend fun loadCachedCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
    withContext(Dispatchers.IO) {
      val dao = calendarAccountDao ?: return@withContext emptyList()
      dao.loadCalendars().map { entity ->
        entity.toDomain(isVisible = entity.id !in hiddenCalendarIds)
      }
    }

  override suspend fun cacheCalendars(calendars: List<CalendarAccountInfo>) {
    val dao = calendarAccountDao ?: return
    withContext(Dispatchers.IO) {
      dao.replaceAll(calendars.map { CalendarAccountEntity.fromDomain(it) })
    }
  }

  override suspend fun updateCachedCalendarNames(calendars: List<CalendarAccountInfo>) {
    val dao = calendarEventDao ?: return
    withContext(Dispatchers.IO) {
      for (calendar in calendars) {
        if (calendar.displayName.isNotBlank()) {
          dao.updateCalendarName(calendar.id, calendar.displayName)
        }
        dao.updateDefaultCalendarColor(calendar.id, calendar.colorInt)
      }
    }
  }

  override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
    withContext(Dispatchers.IO) {
      val token = accessToken ?: return@withContext emptyList()
      val calendars = fetchCalendarList(token)
      lastLoadedCalendars = calendars
      runCatching { calendarAccountDao?.replaceAll(calendars.map { CalendarAccountEntity.fromDomain(it) }) }
      runCatching { updateCachedCalendarNames(calendars) }
      calendars.map { calendar ->
        calendar.copy(isVisible = calendar.id !in hiddenCalendarIds)
      }
    }

  override suspend fun renameCalendar(
    calendar: CalendarAccountInfo,
    title: String,
  ): CalendarAccountInfo = withContext(Dispatchers.IO) {
    val token = accessToken ?: throw GoogleCalendarAuthorizationException(
      "Connect Google Calendar to rename calendars.",
    )
    val googleCalendarId = calendar.googleCalendarId?.takeIf { it.isNotBlank() }
      ?: throw IllegalArgumentException("This calendar does not have a Google Calendar ID.")
    val cleanTitle = title.trim()
    require(cleanTitle.isNotEmpty()) { "Calendar name cannot be empty." }
    // summaryOverride is the display name in the user's calendar list. It works for
    // subscribed and other read-only calendars too, without changing the source calendar.
    val url = CALENDAR_LIST_URL.toHttpUrl().newBuilder()
      .addPathSegment(googleCalendarId)
      .build()
    val payload = JSONObject().put("summaryOverride", cleanTitle)
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $token")
      .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
      .build()
    val renamedCalendar = client.newCall(request).execute().use { response ->
      handleMutationError("rename calendar", response)
      val body = response.body?.string().orEmpty()
      val responseJson = runCatching { JSONObject(body) }.getOrNull()
      val summaryOverride = responseJson?.let { json ->
        if (json.has("summaryOverride") && !json.isNull("summaryOverride")) {
          json.optString("summaryOverride").trim().takeIf { it.isNotEmpty() }
        } else {
          null
        }
      } ?: cleanTitle
      calendar.copy(displayName = summaryOverride)
    }
    lastLoadedCalendars = lastLoadedCalendars.map { loaded ->
      if (loaded.googleCalendarId == googleCalendarId) loaded.copy(displayName = renamedCalendar.displayName) else loaded
    }
    runCatching { calendarAccountDao?.upsert(CalendarAccountEntity.fromDomain(renamedCalendar)) }
    runCatching { calendarEventDao?.updateCalendarName(calendar.id, renamedCalendar.displayName) }
    renamedCalendar
  }

  override suspend fun deleteCalendar(calendar: CalendarAccountInfo): Unit =
    withContext(Dispatchers.IO) {
      val token = accessToken ?: throw GoogleCalendarAuthorizationException(
        "Connect Google Calendar to delete calendars.",
      )
      val googleCalendarId = calendar.googleCalendarId?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("This calendar does not have a Google Calendar ID.")
      // Owned calendars are deleted for everyone; subscribed calendars are removed from the
      // user's calendar list.
      val baseUrl = if (calendar.canEdit) EVENTS_BASE_URL else CALENDAR_LIST_URL
      val url = baseUrl.toHttpUrl().newBuilder()
        .addPathSegment(googleCalendarId)
        .build()
      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .delete()
        .build()
      client.newCall(request).execute().use { response ->
        if (response.code != 404 && response.code != 410) {
          handleMutationError("delete calendar", response)
        }
      }
      lastLoadedCalendars = lastLoadedCalendars.filterNot {
        it.googleCalendarId == googleCalendarId
      }
      runCatching { calendarAccountDao?.deleteById(calendar.id) }
      runCatching { calendarEventDao?.deleteByCalendarId(calendar.id) }
      Unit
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

  override suspend fun loadEvents(
    startDate: LocalDate,
    endDate: LocalDate,
    hiddenCalendarIds: Set<Long>,
  ): List<CalendarEvent> = withContext(Dispatchers.IO) {
    val token = accessToken ?: return@withContext emptyList()
    val calendars = lastLoadedCalendars.ifEmpty {
      fetchCalendarList(token).also { fetched ->
        lastLoadedCalendars = fetched
        runCatching { calendarAccountDao?.replaceAll(fetched.map { CalendarAccountEntity.fromDomain(it) }) }
        runCatching { updateCachedCalendarNames(fetched) }
      }
    }
    val start = startDate.atStartOfDay(ZoneId.systemDefault()).toInstant()
    val end = endDate.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()
    val startText = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(start.atZone(ZoneId.systemDefault()))
    val endText = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(end.atZone(ZoneId.systemDefault()))
    val visibleCalendars = calendars.filter { it.id !in hiddenCalendarIds && it.googleCalendarId != null }
    val events = coroutineScope {
      visibleCalendars.map { calendar ->
        async {
          fetchEventsForCalendar(
            calendar = calendar,
            startText = startText,
            endText = endText,
            token = token,
          )
        }
      }.awaitAll().flatten()
    }
    events.sortedBy { it.startMillis }
  }

  private suspend fun fetchEventsForCalendar(
    calendar: CalendarAccountInfo,
    startText: String,
    endText: String,
    token: String,
  ): List<CalendarEvent> {
    val googleCalendarId = calendar.googleCalendarId ?: return emptyList()
    val events = mutableListOf<CalendarEvent>()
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
            val isStatusCancelled = item.optString("status").equals("cancelled", ignoreCase = true)
            val eventId = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            val startObject = item.optJSONObject("start") ?: continue
            val endObject = item.optJSONObject("end") ?: continue
            val startMillis = parseTime(startObject)
            val endMillis = parseTime(endObject)
            val (title, isCancelled) = resolveCancelledEventTitle(
              rawTitle = item.optString("summary"),
              isStatusCancelled = isStatusCancelled,
            )
            val description = item.optString("description")
            val location = item.optString("location")
            val eventColorId = item.optString("colorId").takeIf { it.isNotBlank() }
            val resolvedColorInt = GoogleCalendarEventColors.findById(eventColorId)?.colorInt
              ?: calendar.colorInt
            val recurrenceRule = item.optJSONArray("recurrence")?.let { rules ->
              (0 until rules.length()).firstNotNullOfOrNull { idx ->
                rules.optString(idx).takeIf { it.startsWith("RRULE:", ignoreCase = true) }
              }
            }
            val startTimeZone = startObject.optString("timeZone").takeIf { it.isNotBlank() }
            val visibility = item.optString("visibility").takeIf { it.isNotBlank() }
            val transparency = item.optString("transparency").takeIf { it.isNotBlank() }
            val currentUserEmail = lastLoadedCalendars.firstOrNull { it.isPrimary }
              ?.googleCalendarId
              ?.trim()
              ?.takeIf { it.contains("@") }
            val organizer = item.optJSONObject("organizer")
            val organizerEmail = organizer?.optString("email")?.trim()?.takeIf { it.isNotBlank() }
            val attendeeObjects = item.optJSONArray("attendees")
            val attendeeEmails = mutableListOf<String>()
            val attendeeStatuses = linkedMapOf<String, String>()
            var selfEmail: String? = null
            if (attendeeObjects != null) {
              for (attendeeIndex in 0 until attendeeObjects.length()) {
                val attendee = attendeeObjects.optJSONObject(attendeeIndex) ?: continue
                val email = attendee.optString("email").trim().takeIf { it.isNotBlank() } ?: continue
                attendeeEmails.add(email)
                val status = attendee.optString("responseStatus").trim().takeIf { it.isNotBlank() }
                if (status != null) attendeeStatuses[email] = status
                val isSelfAttendee = attendee.optBoolean("self", false) ||
                  (currentUserEmail != null && email.equals(currentUserEmail, ignoreCase = true))
                if (isSelfAttendee && selfEmail == null) selfEmail = email
              }
            }
            val organizerIsSelf = organizer?.optBoolean("self", false) == true ||
              (organizerEmail != null && (
                organizerEmail.equals(selfEmail, ignoreCase = true) ||
                  (currentUserEmail != null && organizerEmail.equals(currentUserEmail, ignoreCase = true))
                ))
            val isInvitation = selfEmail != null && !organizerIsSelf
            val selfResponseStatus = if (isInvitation) {
              attendeeStatuses.entries.firstOrNull { it.key.equals(selfEmail, ignoreCase = true) }
                ?.value
                ?: INVITATION_STATUS_NEEDS_ACTION
            } else {
              null
            }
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
                colorInt = resolvedColorInt,
                smartActions = smartActionExtractor.extractForEventWithSystemAi(
                  title = title,
                  location = location,
                  description = description,
                ),
                googleCalendarId = googleCalendarId,
                googleEventId = eventId,
                googleHtmlLink = item.optString("htmlLink").takeIf { it.isNotBlank() },
                attendees = attendeeEmails.distinct(),
                recurrenceRule = recurrenceRule,
                colorId = eventColorId,
                timeZoneId = startTimeZone,
                visibility = visibility,
                transparency = transparency,
                isCancelled = isCancelled,
                isInvitation = isInvitation,
                selfAttendeeEmail = if (isInvitation) selfEmail else null,
                selfResponseStatus = selfResponseStatus,
                attendeeResponseStatuses = attendeeStatuses,
              ),
            )
          }
        }
        pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
      } while (pageToken != null)
    } catch (error: GoogleCalendarRequestException) {
      if (error.statusCode != 403 && error.statusCode != 404) throw error
    }
    return events
  }

  override suspend fun createCalendar(title: String): CalendarAccountInfo =
    withContext(Dispatchers.IO) {
      val token = accessToken ?: throw GoogleCalendarAuthorizationException(
        "Connect Google Calendar to create calendars.",
      )
      val cleanTitle = title.trim()
      val body = JSONObject()
        .put("summary", cleanTitle)
        .put("timeZone", ZoneId.systemDefault().id)
      val request = Request.Builder()
        .url(EVENTS_BASE_URL.toHttpUrl())
        .header("Authorization", "Bearer $token")
        .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { response ->
        handleMutationError("create calendar", response)
        val responseJson = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
        val createdId = responseJson?.optString("id")?.takeIf { it.isNotBlank() }
          ?: "cal_${appClock.nowMillis()}"
        val summary = responseJson?.optString("summary")?.takeIf { it.isNotBlank() } ?: cleanTitle
        val created = CalendarAccountInfo(
          id = stableId("calendar:$createdId"),
          displayName = summary,
          accountName = "Google Calendar",
          colorInt = 0xFF039BE5.toInt(),
          isVisible = true,
          googleCalendarId = createdId,
          isPrimary = false,
          canEdit = true,
        )
        lastLoadedCalendars = (lastLoadedCalendars + created).distinctBy { it.id }
        runCatching { calendarAccountDao?.upsert(CalendarAccountEntity.fromDomain(created)) }
        created
      }
    }

  override suspend fun createEvent(
    googleCalendarId: String,
    newEvent: CalendarEvent,
  ): CalendarEvent = withContext(Dispatchers.IO) {
    val token = accessToken ?: throw GoogleCalendarAuthorizationException(
      "Connect Google Calendar to create events.",
    )
    val body = buildEventJsonBody(newEvent)
    val url = EVENTS_BASE_URL.toHttpUrl().newBuilder()
      .addPathSegment(googleCalendarId)
      .addPathSegment("events")
      .addQueryParameter("sendUpdates", "all")
      .build()
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $token")
      .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
      .build()
    client.newCall(request).execute().use { response ->
      handleMutationError("create event", response)
      val responseJson = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
      val createdId = responseJson?.optString("id")?.takeIf { it.isNotBlank() }
        ?: "local_${appClock.nowMillis()}"
      val htmlLink = responseJson?.optString("htmlLink")?.takeIf { it.isNotBlank() }
      newEvent.copy(
        id = stableId("event:$googleCalendarId:$createdId"),
        googleCalendarId = googleCalendarId,
        googleEventId = createdId,
        googleHtmlLink = htmlLink,
      )
    }
  }

  override suspend fun updateEvent(event: CalendarEvent, updatedEvent: CalendarEvent) =
    withContext(Dispatchers.IO) {
      val token = accessToken ?: throw GoogleCalendarAuthorizationException(
        "Connect Google Calendar to edit events.",
      )
      val sourceCalendarId = event.googleCalendarId
        ?: throw IllegalArgumentException("This event does not have a Google Calendar ID.")
      val eventId = event.googleEventId
        ?: throw IllegalArgumentException("This event does not have a Google event ID.")
      val destinationCalendarId = updatedEvent.googleCalendarId
        ?.takeIf { it.isNotBlank() && it != sourceCalendarId }
      val targetCalendarId = destinationCalendarId ?: sourceCalendarId
      val targetEventId = if (destinationCalendarId != null) {
        moveEvent(token, sourceCalendarId, eventId, destinationCalendarId)
      } else {
        eventId
      }
      val body = buildEventJsonBody(updatedEvent)
      if (updatedEvent.recurrenceRule.isNullOrBlank() && !event.recurrenceRule.isNullOrBlank()) {
        body.put("recurrence", JSONArray())
      }
      val url = EVENTS_BASE_URL.toHttpUrl().newBuilder()
        .addPathSegment(targetCalendarId)
        .addPathSegment("events")
        .addPathSegment(targetEventId)
        .addQueryParameter("sendUpdates", "all")
        .build()
      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .patch(body.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { response ->
        handleMutationError("update event", response)
      }
    }

  private fun moveEvent(
    token: String,
    sourceCalendarId: String,
    eventId: String,
    destinationCalendarId: String,
  ): String {
    val url = EVENTS_BASE_URL.toHttpUrl().newBuilder()
      .addPathSegment(sourceCalendarId)
      .addPathSegment("events")
      .addPathSegment(eventId)
      .addPathSegment("move")
      .addQueryParameter("destination", destinationCalendarId)
      .addQueryParameter("sendUpdates", "all")
      .build()
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $token")
      .post("{}".toRequestBody(JSON_MEDIA_TYPE))
      .build()
    client.newCall(request).execute().use { response ->
      handleMutationError("move event", response)
      val responseJson = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
      return responseJson?.optString("id")?.takeIf { it.isNotBlank() } ?: eventId
    }
  }

  override suspend fun deleteEvent(event: CalendarEvent) =
    withContext(Dispatchers.IO) {
      val token = accessToken ?: throw GoogleCalendarAuthorizationException(
        "Connect Google Calendar to delete events.",
      )
      val calendarId = event.googleCalendarId
        ?: throw IllegalArgumentException("This event does not have a Google Calendar ID.")
      val eventId = event.googleEventId
        ?: throw IllegalArgumentException("This event does not have a Google event ID.")
      val url = EVENTS_BASE_URL.toHttpUrl().newBuilder()
        .addPathSegment(calendarId)
        .addPathSegment("events")
        .addPathSegment(eventId)
        .addQueryParameter("sendUpdates", "all")
        .build()
      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .delete()
        .build()
      client.newCall(request).execute().use { response ->
        if (response.code != 404 && response.code != 410) {
          handleMutationError("delete event", response)
        }
      }
    }

  override suspend fun respondToInvitation(event: CalendarEvent, response: InvitationResponse) =
    withContext(Dispatchers.IO) {
      val token = accessToken ?: throw GoogleCalendarAuthorizationException(
        "Connect Google Calendar to respond to invitations.",
      )
      val calendarId = event.googleCalendarId
        ?: throw IllegalArgumentException("This event does not have a Google Calendar ID.")
      val eventId = event.googleEventId
        ?: throw IllegalArgumentException("This event does not have a Google event ID.")
      val selfEmail = event.selfAttendeeEmail?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("This event does not identify your invitation email.")
      val attendeesJson = JSONArray()
      var selfIncluded = false
      event.attendees.distinctBy { it.lowercase() }.forEach { email ->
        val attendee = JSONObject().put("email", email)
        val status = if (email.equals(selfEmail, ignoreCase = true)) {
          selfIncluded = true
          response.apiValue
        } else {
          event.attendeeResponseStatuses.entries
            .firstOrNull { it.key.equals(email, ignoreCase = true) }
            ?.value
        }
        if (!status.isNullOrBlank()) attendee.put("responseStatus", status)
        attendeesJson.put(attendee)
      }
      if (!selfIncluded) {
        attendeesJson.put(
          JSONObject()
            .put("email", selfEmail)
            .put("responseStatus", response.apiValue),
        )
      }
      val body = JSONObject().put("attendees", attendeesJson)
      val url = EVENTS_BASE_URL.toHttpUrl().newBuilder()
        .addPathSegment(calendarId)
        .addPathSegment("events")
        .addPathSegment(eventId)
        .addQueryParameter("sendUpdates", "all")
        .build()
      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .patch(body.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { httpResponse ->
        handleMutationError("respond to invitation", httpResponse)
      }
    }

  private fun buildEventJsonBody(event: CalendarEvent): JSONObject {
    val zone = event.timeZoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() }
      ?: ZoneId.systemDefault()

    fun eventTime(millis: Long): JSONObject = JSONObject()
      .put(
        "dateTime",
        DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(millis).atZone(zone)),
      )
      .put("timeZone", zone.id)

    val start = if (event.allDay) {
      JSONObject().put(
        "date",
        Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate().toString(),
      )
    } else {
      eventTime(event.startMillis)
    }
    val end = if (event.allDay) {
      JSONObject().put(
        "date",
        Instant.ofEpochMilli(event.endMillis).atZone(zone).toLocalDate().toString(),
      )
    } else {
      eventTime(event.endMillis)
    }
    return JSONObject()
      .put("summary", event.title)
      .put("description", event.description)
      .put("location", event.location)
      .put("start", start)
      .put("end", end)
      .put(
        "attendees",
        JSONArray().apply {
          event.attendees.distinctBy { it.lowercase() }.forEach { email ->
            val attendee = JSONObject().put("email", email)
            val status = event.attendeeResponseStatuses.entries
              .firstOrNull { it.key.equals(email, ignoreCase = true) }
              ?.value
            if (!status.isNullOrBlank()) attendee.put("responseStatus", status)
            put(attendee)
          }
        },
      )
      .apply {
        val rrule = normalizeEventRrule(event.recurrenceRule)
        if (rrule != null) {
          put("recurrence", JSONArray().put(rrule))
        }
        event.colorId?.takeIf { it.isNotBlank() }?.let { put("colorId", it) }
        event.visibility?.takeIf { it.isNotBlank() && it != "default" }?.let { put("visibility", it) }
        event.transparency?.takeIf { it.isNotBlank() }?.let { put("transparency", it) }
      }
  }

  private fun normalizeEventRrule(rule: String?): String? {
    val raw = rule?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (raw.uppercase().startsWith("RRULE:")) return raw.uppercase()
    return when (raw.lowercase()) {
      "daily" -> "RRULE:FREQ=DAILY"
      "weekdays" -> "RRULE:FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
      "weekly" -> "RRULE:FREQ=WEEKLY"
      "monthly" -> "RRULE:FREQ=MONTHLY"
      "yearly" -> "RRULE:FREQ=YEARLY"
      else -> if (raw.uppercase().contains("FREQ=")) "RRULE:${raw.uppercase()}" else null
    }
  }

  private fun handleMutationError(operation: String, response: okhttp3.Response) {
    if (response.isSuccessful) return
    if (response.code == 401) throw requestError(operation, response.code)
    val errorBody = response.body?.string().orEmpty()
    val apiError = runCatching { JSONObject(errorBody).optJSONObject("error") }.getOrNull()
    val apiMessage = apiError?.optString("message")?.takeIf { it.isNotBlank() }
    if (response.code == 403) {
      val errorReason = runCatching {
        apiError?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason")
      }.getOrNull()?.takeIf { it.isNotBlank() }
      if (errorReason == "insufficientPermissions") {
        throw GoogleCalendarAuthorizationException(
          apiMessage ?: "Google Calendar edit access is required. Reconnect your Google account to continue.",
        )
      }
      throw GoogleCalendarRequestException(
        statusCode = response.code,
        message = "Google Calendar cannot $operation (403)${(apiMessage ?: errorReason)?.let { ": $it" } ?: "."}",
      )
    }
    throw GoogleCalendarRequestException(
      statusCode = response.code,
      message = "Google Calendar $operation failed (${response.code})${apiMessage?.let { ": $it" } ?: "."}",
    )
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
          val isPrimary = item.optBoolean("primary", false)
          val accessRole = item.optString("accessRole").trim().lowercase()
          val canEdit = when (accessRole) {
            "reader", "freebusyreader" -> false
            else -> !isSubscribedCalendarId(googleCalendarId)
          }
          calendars.add(
            CalendarAccountInfo(
              id = stableId("calendar:$googleCalendarId"),
              displayName = displayName,
              accountName = "Google Calendar",
              colorInt = GoogleCalendarColors.findById(item.optString("colorId"))?.colorInt
                ?: parseColor(item.optString("backgroundColor")),
              googleCalendarId = googleCalendarId,
              isPrimary = isPrimary,
              canEdit = canEdit,
            ),
          )
        }
      }
      pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
    } while (pageToken != null)
    return calendars
  }

  private fun isSubscribedCalendarId(calendarId: String): Boolean {
    val lower = calendarId.trim().lowercase()
    return lower.contains("#group.v.calendar.google.com") ||
      lower.contains("holiday.calendar.google.com") ||
      lower.contains("import.calendar.google.com") ||
      lower.startsWith("addressbook#")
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
    const val GOOGLE_CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar"
    const val GOOGLE_CALENDAR_LIST_SCOPE = "https://www.googleapis.com/auth/calendar.calendarlist.readonly"
    const val GOOGLE_CALENDAR_EVENTS_SCOPE = "https://www.googleapis.com/auth/calendar.events"
    private const val CALENDAR_LIST_URL = "https://www.googleapis.com/calendar/v3/users/me/calendarList"
    private const val EVENTS_BASE_URL = "https://www.googleapis.com/calendar/v3/calendars"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}