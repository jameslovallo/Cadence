package com.example.domain.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val INVITEE_EMAIL_REGEX = Regex("^[^@\\s,;]+@[^@\\s,;]+\\.[^@\\s,;]+$")

const val INVALID_INVITEE_MESSAGE = "Enter a valid email address."

sealed interface InviteeSubmission {
  data object Ignored : InviteeSubmission
  data object Invalid : InviteeSubmission
  data class Accepted(val attendees: List<String>) : InviteeSubmission
}

data class ScheduleTimeRange(
  val startMillis: Long,
  val endMillis: Long,
)

sealed interface TaskSaveAction {
  data class SaveTask(
    val id: Long,
    val title: String,
    val notes: String,
    val dueDate: LocalDate?,
    val dueTime: LocalTime?,
    val listName: String,
    val recurrenceRule: String?,
  ) : TaskSaveAction

  data class SaveNewWithSubtasks(
    val title: String,
    val notes: String,
    val dueDate: LocalDate?,
    val dueTime: LocalTime?,
    val listName: String,
    val pendingSubtasks: List<String>,
    val recurrenceRule: String?,
  ) : TaskSaveAction
}

fun splitInviteeInput(input: String): List<String> =
  input.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }

fun isValidInviteeEmail(email: String): Boolean = INVITEE_EMAIL_REGEX.matches(email)

fun resolveInviteeSubmission(
  existing: List<String>,
  input: String,
): InviteeSubmission {
  val entered = splitInviteeInput(input)
  if (entered.isEmpty()) return InviteeSubmission.Ignored
  if (entered.any { !isValidInviteeEmail(it) }) return InviteeSubmission.Invalid
  return InviteeSubmission.Accepted((existing + entered).distinctBy { it.lowercase() })
}

fun resolveSelectedCalendar(
  event: CalendarEvent?,
  calendars: List<CalendarAccountInfo>,
  orderedEditableCalendars: List<CalendarAccountInfo>,
  selectedCalendarId: Long?,
): CalendarAccountInfo? {
  if (event != null) {
    orderedEditableCalendars.firstOrNull { it.id == selectedCalendarId }?.let { return it }
    return calendars.firstOrNull { it.id == event.calendarId }
      ?: CalendarAccountInfo(
        id = event.calendarId,
        displayName = event.calendarName.ifBlank { "Calendar" },
        accountName = "",
        colorInt = event.colorInt,
        googleCalendarId = event.googleCalendarId,
      )
  }
  return orderedEditableCalendars.firstOrNull { it.id == selectedCalendarId }
    ?: orderedEditableCalendars.firstOrNull()
}

fun resolveEventTargetCalendar(
  selectedCalendar: CalendarAccountInfo?,
  orderedEditableCalendars: List<CalendarAccountInfo>,
): CalendarAccountInfo? = selectedCalendar ?: orderedEditableCalendars.firstOrNull()

fun fallbackEventCalendar(): CalendarAccountInfo = CalendarAccountInfo(
  id = 0L,
  displayName = "Calendar",
  accountName = "",
  colorInt = 0,
  googleCalendarId = null,
)

fun resolveSelectableTaskLists(
  taskLists: List<TaskListInfo>,
  selectedListName: String,
): List<TaskListInfo> {
  val base = if (taskLists.isEmpty()) {
    listOf(TaskListInfo(name = selectedListName.ifBlank { "My Tasks" }))
  } else {
    taskLists
  }
  return if (base.any { it.name.equals(selectedListName, ignoreCase = true) }) {
    base
  } else {
    base + TaskListInfo(name = selectedListName)
  }
}

fun resolveEventZone(event: CalendarEvent?, systemZone: ZoneId): ZoneId =
  event?.timeZoneId?.let { id -> runCatching { ZoneId.of(id) }.getOrNull() } ?: systemZone

fun computeScheduleTimeRange(
  isAllDay: Boolean,
  startDate: LocalDate?,
  endDate: LocalDate,
  startTime: LocalTime?,
  endTime: LocalTime,
  selectedDate: LocalDate,
  zone: ZoneId,
): ScheduleTimeRange {
  val effectiveStartDate = startDate ?: selectedDate
  val effectiveEndDate = maxOf(endDate, effectiveStartDate)
  val effectiveStartTime = startTime ?: LocalTime.of(9, 0)
  val startMillis = if (isAllDay) {
    effectiveStartDate.atStartOfDay(zone).toInstant().toEpochMilli()
  } else {
    effectiveStartDate.atTime(effectiveStartTime).atZone(zone).toInstant().toEpochMilli()
  }
  val endMillis = if (isAllDay) {
    effectiveEndDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
  } else {
    val candidate = effectiveEndDate.atTime(endTime).atZone(zone).toInstant().toEpochMilli()
    if (candidate <= startMillis) {
      effectiveStartDate.atTime(effectiveStartTime.plusHours(1)).atZone(zone).toInstant().toEpochMilli()
    } else {
      candidate
    }
  }
  return ScheduleTimeRange(startMillis = startMillis, endMillis = endMillis)
}

fun buildSavedEvent(
  event: CalendarEvent?,
  targetCalendar: CalendarAccountInfo?,
  title: String,
  notes: String,
  location: String,
  timeRange: ScheduleTimeRange,
  allDay: Boolean,
  attendees: List<String>,
  recurrenceRule: String?,
): CalendarEvent {
  val baseEvent = event ?: CalendarEvent(
    id = 0L,
    calendarId = targetCalendar?.id ?: 0L,
    calendarName = targetCalendar?.displayName.orEmpty(),
    title = title.trim(),
    description = notes.trim(),
    location = location.trim(),
    startMillis = timeRange.startMillis,
    endMillis = timeRange.endMillis,
    allDay = allDay,
    colorInt = targetCalendar?.colorInt ?: 0,
    googleCalendarId = targetCalendar?.googleCalendarId,
  )
  return baseEvent.copy(
    calendarId = targetCalendar?.id ?: baseEvent.calendarId,
    calendarName = targetCalendar?.displayName ?: baseEvent.calendarName,
    googleCalendarId = if (targetCalendar != null) targetCalendar.googleCalendarId else baseEvent.googleCalendarId,
    title = title.trim(),
    description = notes.trim(),
    location = location.trim(),
    startMillis = timeRange.startMillis,
    endMillis = timeRange.endMillis,
    allDay = allDay,
    colorInt = targetCalendar?.colorInt ?: baseEvent.colorInt,
    attendees = attendees,
    recurrenceRule = recurrenceRule,
    colorId = event?.colorId,
    timeZoneId = if (allDay) null else event?.timeZoneId,
    visibility = event?.visibility,
    transparency = event?.transparency,
  )
}

fun buildTaskSaveAction(
  title: String,
  notes: String,
  startDate: LocalDate?,
  isAllDay: Boolean,
  startTime: LocalTime?,
  listName: String,
  recurrenceRule: String?,
  existingId: Long,
  pendingSubtasks: List<String>,
): TaskSaveAction {
  val resolvedTime = if (isAllDay) null else startTime
  return if (existingId == 0L && pendingSubtasks.isNotEmpty()) {
    TaskSaveAction.SaveNewWithSubtasks(
      title = title,
      notes = notes,
      dueDate = startDate,
      dueTime = resolvedTime,
      listName = listName,
      pendingSubtasks = pendingSubtasks,
      recurrenceRule = recurrenceRule,
    )
  } else {
    TaskSaveAction.SaveTask(
      id = existingId,
      title = title,
      notes = notes,
      dueDate = startDate,
      dueTime = resolvedTime,
      listName = listName,
      recurrenceRule = recurrenceRule,
    )
  }
}
