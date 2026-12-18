package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import com.example.domain.model.CalendarEvent
import com.example.domain.model.resolveCancelledEventTitle
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "calendar_events", primaryKeys = ["id", "startMillis"])
data class CalendarEventEntity(
  val id: Long,
  val startMillis: Long,
  val calendarId: Long,
  val calendarName: String,
  val title: String,
  val description: String,
  val location: String,
  val endMillis: Long,
  val allDay: Boolean,
  val colorInt: Int,
  val cachedAtMillis: Long,
  val googleCalendarId: String? = null,
  val googleEventId: String? = null,
  val googleHtmlLink: String? = null,
  @ColumnInfo(defaultValue = "'[]'") val attendeesJson: String = "[]",
  @ColumnInfo(defaultValue = "NULL") val recurrenceRule: String? = null,
  @ColumnInfo(defaultValue = "NULL") val colorId: String? = null,
  @ColumnInfo(defaultValue = "NULL") val timeZoneId: String? = null,
  @ColumnInfo(defaultValue = "NULL") val visibility: String? = null,
  @ColumnInfo(defaultValue = "NULL") val transparency: String? = null,
  @ColumnInfo(defaultValue = "0") val isCancelled: Boolean = false,
  @ColumnInfo(defaultValue = "0") val isInvitation: Boolean = false,
  @ColumnInfo(defaultValue = "NULL") val selfAttendeeEmail: String? = null,
  @ColumnInfo(defaultValue = "NULL") val selfResponseStatus: String? = null,
  @ColumnInfo(defaultValue = "'{}'") val attendeeResponseStatusesJson: String = "{}",
) {
  fun toDomain(): CalendarEvent {
    val (resolvedTitle, resolvedCancelled) = resolveCancelledEventTitle(title, isCancelled)
    return CalendarEvent(
      id = id,
      calendarId = calendarId,
      calendarName = calendarName,
      title = resolvedTitle,
      description = description,
      location = location,
      startMillis = startMillis,
      endMillis = endMillis,
      allDay = allDay,
      colorInt = colorInt,
      googleCalendarId = googleCalendarId,
      googleEventId = googleEventId,
      googleHtmlLink = googleHtmlLink,
      attendees = runCatching {
        val json = JSONArray(attendeesJson)
        List(json.length()) { index -> json.optString(index) }.filter { it.isNotBlank() }
      }.getOrDefault(emptyList()),
      recurrenceRule = recurrenceRule,
      colorId = colorId,
      timeZoneId = timeZoneId,
      visibility = visibility,
      transparency = transparency,
      isCancelled = resolvedCancelled,
      isInvitation = isInvitation,
      selfAttendeeEmail = selfAttendeeEmail,
      selfResponseStatus = selfResponseStatus,
      attendeeResponseStatuses = decodeAttendeeResponseStatuses(attendeeResponseStatusesJson),
    )
  }

  companion object {
    fun fromDomain(event: CalendarEvent, cachedAtMillis: Long): CalendarEventEntity =
      CalendarEventEntity(
        id = event.id,
        startMillis = event.startMillis,
        calendarId = event.calendarId,
        calendarName = event.calendarName,
        title = event.title,
        description = event.description,
        location = event.location,
        endMillis = event.endMillis,
        allDay = event.allDay,
        colorInt = event.colorInt,
        cachedAtMillis = cachedAtMillis,
        googleCalendarId = event.googleCalendarId,
        googleEventId = event.googleEventId,
        googleHtmlLink = event.googleHtmlLink,
        attendeesJson = JSONArray(event.attendees).toString(),
        recurrenceRule = event.recurrenceRule,
        colorId = event.colorId,
        timeZoneId = event.timeZoneId,
        visibility = event.visibility,
        transparency = event.transparency,
        isCancelled = event.isCancelled,
        isInvitation = event.isInvitation,
        selfAttendeeEmail = event.selfAttendeeEmail,
        selfResponseStatus = event.selfResponseStatus,
        attendeeResponseStatusesJson = JSONObject(event.attendeeResponseStatuses).toString(),
      )

    private fun decodeAttendeeResponseStatuses(raw: String): Map<String, String> =
      runCatching {
        val json = JSONObject(raw)
        json.keys().asSequence().mapNotNull { email ->
          val status = json.optString(email).trim()
          if (status.isNotEmpty()) email to status else null
        }.toMap()
      }.getOrDefault(emptyMap())
  }
}