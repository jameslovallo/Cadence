package com.example

import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.INVALID_INVITEE_MESSAGE
import com.example.domain.model.InviteeSubmission
import com.example.domain.model.ScheduleTimeRange
import com.example.domain.model.TaskListInfo
import com.example.domain.model.TaskSaveAction
import com.example.domain.model.buildSavedEvent
import com.example.domain.model.buildTaskSaveAction
import com.example.domain.model.computeScheduleTimeRange
import com.example.domain.model.fallbackEventCalendar
import com.example.domain.model.resolveEventTargetCalendar
import com.example.domain.model.resolveEventZone
import com.example.domain.model.resolveInviteeSubmission
import com.example.domain.model.resolveSelectableTaskLists
import com.example.domain.model.resolveSelectedCalendar
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduleEditorLogicTest {

  private val utc = ZoneId.of("UTC")

  private fun millis(date: LocalDate, time: LocalTime, zone: ZoneId = utc): Long =
    date.atTime(time).atZone(zone).toInstant().toEpochMilli()

  @Test
  fun `invitee input accepts comma and semicolon separated addresses and dedupes`() {
    val existing = listOf("Alice@Example.com")
    val result = resolveInviteeSubmission(existing, "bob@example.com; alice@example.com , carol@example.com")
    assertEquals(
      InviteeSubmission.Accepted(listOf("Alice@Example.com", "bob@example.com", "carol@example.com")),
      result,
    )
  }

  @Test
  fun `invitee input is ignored when blank`() {
    assertEquals(InviteeSubmission.Ignored, resolveInviteeSubmission(listOf("a@b.com"), "  ; , "))
  }

  @Test
  fun `invitee input rejects invalid addresses`() {
    assertEquals(InviteeSubmission.Invalid, resolveInviteeSubmission(emptyList(), "not-an-email"))
    assertEquals(
      InviteeSubmission.Invalid,
      resolveInviteeSubmission(emptyList(), "good@example.com, bad@"),
    )
    assertEquals("Enter a valid email address.", INVALID_INVITEE_MESSAGE)
  }

  @Test
  fun `selected calendar falls back to event details when calendar is missing`() {
    val event = CalendarEvent(
      id = 5L,
      calendarId = 9L,
      calendarName = "Team",
      title = "Sync",
      description = "",
      location = "",
      startMillis = 0L,
      endMillis = 0L,
      allDay = false,
      colorInt = 0xFF112233.toInt(),
      googleCalendarId = "team@example.com",
    )
    val resolved = resolveSelectedCalendar(
      event = event,
      calendars = emptyList(),
      orderedEditableCalendars = emptyList(),
      selectedCalendarId = null,
    )
    assertEquals(9L, resolved?.id)
    assertEquals("Team", resolved?.displayName)
    assertEquals(0xFF112233.toInt(), resolved?.colorInt)
    assertEquals("team@example.com", resolved?.googleCalendarId)
  }

  @Test
  fun `selected calendar uses matching calendar or first editable calendar`() {
    val work = CalendarAccountInfo(id = 2L, displayName = "Work", accountName = "", colorInt = 1)
    val personal = CalendarAccountInfo(id = 3L, displayName = "Personal", accountName = "", colorInt = 2)
    val editable = listOf(personal, work)
    assertEquals(
      work,
      resolveSelectedCalendar(null, editable, editable, selectedCalendarId = 2L),
    )
    assertEquals(
      personal,
      resolveSelectedCalendar(null, editable, editable, selectedCalendarId = 99L),
    )
    assertNull(resolveSelectedCalendar(null, emptyList(), emptyList(), selectedCalendarId = null))
  }

  @Test
  fun `selected calendar for an existing event honors a newly picked editable calendar`() {
    val event = CalendarEvent(
      id = 5L,
      calendarId = 2L,
      calendarName = "Work",
      title = "Sync",
      description = "",
      location = "",
      startMillis = 0L,
      endMillis = 0L,
      allDay = false,
      colorInt = 1,
      googleCalendarId = "work@example.com",
    )
    val work = CalendarAccountInfo(id = 2L, displayName = "Work", accountName = "", colorInt = 1, googleCalendarId = "work@example.com")
    val personal = CalendarAccountInfo(id = 3L, displayName = "Personal", accountName = "", colorInt = 2, googleCalendarId = "personal@example.com")
    val editable = listOf(work, personal)
    assertEquals(
      work,
      resolveSelectedCalendar(event, editable, editable, selectedCalendarId = 2L),
    )
    assertEquals(
      personal,
      resolveSelectedCalendar(event, editable, editable, selectedCalendarId = 3L),
    )
  }

  @Test
  fun `event target calendar prefers selection then first editable`() {
    val first = CalendarAccountInfo(id = 1L, displayName = "One", accountName = "", colorInt = 1)
    val second = CalendarAccountInfo(id = 2L, displayName = "Two", accountName = "", colorInt = 2)
    assertEquals(second, resolveEventTargetCalendar(second, listOf(first, second)))
    assertEquals(first, resolveEventTargetCalendar(null, listOf(first, second)))
    assertNull(resolveEventTargetCalendar(null, emptyList()))
    val fallback = fallbackEventCalendar()
    assertEquals(0L, fallback.id)
    assertEquals("Calendar", fallback.displayName)
  }

  @Test
  fun `selectable task lists adds the selected list when missing`() {
    val shopping = TaskListInfo(id = "gt_shop", name = "Shopping")
    assertEquals(
      listOf(shopping),
      resolveSelectableTaskLists(listOf(shopping), "shopping"),
    )
    assertEquals(
      listOf(shopping, TaskListInfo(name = "Work")),
      resolveSelectableTaskLists(listOf(shopping), "Work"),
    )
    assertEquals(
      listOf(TaskListInfo(name = "Errands")),
      resolveSelectableTaskLists(emptyList(), "Errands"),
    )
  }

  @Test
  fun `event zone uses event time zone when valid and falls back to system zone`() {
    val base = CalendarEvent(
      id = 1L,
      calendarId = 1L,
      calendarName = "Cal",
      title = "T",
      description = "",
      location = "",
      startMillis = 0L,
      endMillis = 0L,
      allDay = false,
      colorInt = 0,
      timeZoneId = "America/New_York",
    )
    assertEquals(ZoneId.of("America/New_York"), resolveEventZone(base, utc))
    assertEquals(utc, resolveEventZone(base.copy(timeZoneId = "Not/AZone"), utc))
    assertEquals(utc, resolveEventZone(null, utc))
  }

  @Test
  fun `timed event time range uses selected date and start and end times`() {
    val date = LocalDate.of(2026, 12, 16)
    val range = computeScheduleTimeRange(
      isAllDay = false,
      startDate = null,
      endDate = date,
      startTime = LocalTime.of(9, 0),
      endTime = LocalTime.of(10, 30),
      selectedDate = date,
      zone = utc,
    )
    assertEquals(millis(date, LocalTime.of(9, 0)), range.startMillis)
    assertEquals(millis(date, LocalTime.of(10, 30)), range.endMillis)
  }

  @Test
  fun `all-day event time range spans through the next day`() {
    val start = LocalDate.of(2026, 12, 16)
    val end = LocalDate.of(2026, 12, 17)
    val range = computeScheduleTimeRange(
      isAllDay = true,
      startDate = start,
      endDate = end,
      startTime = null,
      endTime = LocalTime.of(10, 0),
      selectedDate = start,
      zone = utc,
    )
    assertEquals(Instant.parse("2026-12-16T00:00:00Z").toEpochMilli(), range.startMillis)
    assertEquals(Instant.parse("2026-12-18T00:00:00Z").toEpochMilli(), range.endMillis)
  }

  @Test
  fun `all-day end date before start date clamps to the start date`() {
    val start = LocalDate.of(2026, 12, 16)
    val range = computeScheduleTimeRange(
      isAllDay = true,
      startDate = start,
      endDate = LocalDate.of(2026, 12, 10),
      startTime = null,
      endTime = LocalTime.of(10, 0),
      selectedDate = start,
      zone = utc,
    )
    assertEquals(Instant.parse("2026-12-16T00:00:00Z").toEpochMilli(), range.startMillis)
    assertEquals(Instant.parse("2026-12-17T00:00:00Z").toEpochMilli(), range.endMillis)
  }

  @Test
  fun `timed event end before start falls back to one hour after start`() {
    val date = LocalDate.of(2026, 12, 16)
    val range = computeScheduleTimeRange(
      isAllDay = false,
      startDate = date,
      endDate = date,
      startTime = LocalTime.of(10, 0),
      endTime = LocalTime.of(9, 0),
      selectedDate = date,
      zone = utc,
    )
    assertEquals(millis(date, LocalTime.of(10, 0)), range.startMillis)
    assertEquals(millis(date, LocalTime.of(11, 0)), range.endMillis)
  }

  @Test
  fun `building a new event trims fields and takes calendar color`() {
    val date = LocalDate.of(2026, 12, 16)
    val calendar = CalendarAccountInfo(
      id = 2L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@example.com",
    )
    val range = computeScheduleTimeRange(
      isAllDay = false,
      startDate = date,
      endDate = date,
      startTime = LocalTime.of(9, 0),
      endTime = LocalTime.of(10, 0),
      selectedDate = date,
      zone = utc,
    )
    val event = buildSavedEvent(
      event = null,
      targetCalendar = calendar,
      title = "  Standup  ",
      notes = "  notes  ",
      location = "  Room 4  ",
      timeRange = range,
      allDay = false,
      attendees = listOf("a@b.com"),
      recurrenceRule = "Weekly",
    )
    assertEquals(0L, event.id)
    assertEquals(2L, event.calendarId)
    assertEquals("Work", event.calendarName)
    assertEquals("Standup", event.title)
    assertEquals("notes", event.description)
    assertEquals("Room 4", event.location)
    assertEquals(range.startMillis, event.startMillis)
    assertEquals(range.endMillis, event.endMillis)
    assertEquals(calendar.colorInt, event.colorInt)
    assertEquals("work@example.com", event.googleCalendarId)
    assertEquals(listOf("a@b.com"), event.attendees)
    assertEquals("Weekly", event.recurrenceRule)
    assertNull(event.timeZoneId)
  }

  @Test
  fun `building an existing event preserves its identity and metadata`() {
    val existing = CalendarEvent(
      id = 42L,
      calendarId = 2L,
      calendarName = "Work",
      title = "Old",
      description = "old notes",
      location = "old place",
      startMillis = 1L,
      endMillis = 2L,
      allDay = false,
      colorInt = 0xFF112233.toInt(),
      googleEventId = "g-42",
      colorId = "7",
      timeZoneId = "America/New_York",
      visibility = "private",
      transparency = "opaque",
    )
    val range = ScheduleTimeRange(startMillis = 100L, endMillis = 200L)
    val updated = buildSavedEvent(
      event = existing,
      targetCalendar = null,
      title = "New",
      notes = "new notes",
      location = "new place",
      timeRange = range,
      allDay = true,
      attendees = emptyList(),
      recurrenceRule = null,
    )
    assertEquals(42L, updated.id)
    assertEquals("g-42", updated.googleEventId)
    assertEquals("7", updated.colorId)
    assertEquals("private", updated.visibility)
    assertEquals("opaque", updated.transparency)
    assertEquals(existing.colorInt, updated.colorInt)
    assertEquals("New", updated.title)
    assertEquals("new notes", updated.description)
    assertEquals("new place", updated.location)
    assertEquals(100L, updated.startMillis)
    assertEquals(200L, updated.endMillis)
    assertEquals(true, updated.allDay)
    assertNull(updated.timeZoneId)

    val timedUpdate = buildSavedEvent(
      event = existing,
      targetCalendar = null,
      title = "New",
      notes = "",
      location = "",
      timeRange = range,
      allDay = false,
      attendees = emptyList(),
      recurrenceRule = null,
    )
    assertEquals("America/New_York", timedUpdate.timeZoneId)
  }

  @Test
  fun `building an existing event for a new calendar updates its calendar assignment`() {
    val existing = CalendarEvent(
      id = 42L,
      calendarId = 2L,
      calendarName = "Work",
      title = "Old",
      description = "",
      location = "",
      startMillis = 1L,
      endMillis = 2L,
      allDay = false,
      colorInt = 0xFF112233.toInt(),
      googleCalendarId = "work@example.com",
      googleEventId = "g-42",
    )
    val target = CalendarAccountInfo(
      id = 3L,
      displayName = "Personal",
      accountName = "Google Calendar",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "personal@example.com",
    )
    val updated = buildSavedEvent(
      event = existing,
      targetCalendar = target,
      title = "New",
      notes = "",
      location = "",
      timeRange = ScheduleTimeRange(startMillis = 100L, endMillis = 200L),
      allDay = false,
      attendees = emptyList(),
      recurrenceRule = null,
    )
    assertEquals(42L, updated.id)
    assertEquals("g-42", updated.googleEventId)
    assertEquals(3L, updated.calendarId)
    assertEquals("Personal", updated.calendarName)
    assertEquals("personal@example.com", updated.googleCalendarId)
    assertEquals(target.colorInt, updated.colorInt)
  }

  @Test
  fun `task save action chooses new subtask path only for unsaved tasks with pending subtasks`() {
    val date = LocalDate.of(2026, 12, 16)
    val time = LocalTime.of(9, 15)

    val newWithSubtasks = buildTaskSaveAction(
      title = "Plan",
      notes = "",
      startDate = date,
      isAllDay = false,
      startTime = time,
      listName = "Work",
      recurrenceRule = null,
      existingId = 0L,
      pendingSubtasks = listOf("Draft", "Review"),
    )
    assertEquals(
      TaskSaveAction.SaveNewWithSubtasks("Plan", "", date, time, "Work", listOf("Draft", "Review"), null),
      newWithSubtasks,
    )

    val existingTask = buildTaskSaveAction(
      title = "Plan",
      notes = "n",
      startDate = date,
      isAllDay = true,
      startTime = time,
      listName = "Work",
      recurrenceRule = "Daily",
      existingId = 7L,
      pendingSubtasks = listOf("Draft"),
    )
    assertEquals(
      TaskSaveAction.SaveTask(7L, "Plan", "n", date, null, "Work", "Daily"),
      existingTask,
    )

    val newWithoutSubtasks = buildTaskSaveAction(
      title = "Plan",
      notes = "",
      startDate = null,
      isAllDay = false,
      startTime = time,
      listName = "Work",
      recurrenceRule = null,
      existingId = 0L,
      pendingSubtasks = emptyList(),
    )
    assertEquals(
      TaskSaveAction.SaveTask(0L, "Plan", "", null, time, "Work", null),
      newWithoutSubtasks,
    )
  }
}
