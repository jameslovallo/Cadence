package com.example

import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskListInfo
import com.example.domain.parser.NaturalLanguageParser
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalLanguageParserTest {

  private val parser = NaturalLanguageParser()
  private val refDate = LocalDate.of(2026, 12, 13)
  private val sampleCalendars = listOf(
    CalendarAccountInfo(id = 1L, displayName = "Personal", accountName = "user@gmail.com", colorInt = 0xFF1B5E7A.toInt()),
    CalendarAccountInfo(id = 2L, displayName = "Family Calendar", accountName = "user@gmail.com", colorInt = 0xFF2E7D32.toInt()),
    CalendarAccountInfo(id = 3L, displayName = "Work", accountName = "work@company.com", colorInt = 0xFF6A1B9A.toInt()),
  )
  private val sampleLists = listOf(
    TaskListInfo(id = "gt_default", name = "My Tasks"),
    TaskListInfo(id = "gt_shop", name = "Shopping"),
    TaskListInfo(id = "gt_errands", name = "Errands"),
  )

  @Test
  fun `parses event date time and location from natural input`() {
    val draft = parser.parse(
      input = "Coffee with Alex Rivera tomorrow at 10:30am at Blue Bottle",
      referenceDate = refDate,
    )

    assertFalse(draft.isTask)
    assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    assertEquals(LocalTime.of(10, 30), draft.startTime)
    assertEquals(LocalTime.of(11, 30), draft.endTime)
    assertEquals("Blue Bottle", draft.location)
    assertEquals("Coffee with Alex Rivera", draft.title)
  }

  @Test
  fun `infers task and extracts phone action`() {
    val draft = parser.parse(
      input = "Call +1 415 555 0199 today",
      referenceDate = refDate,
    )

    assertTrue(draft.isTask)
    assertEquals(refDate, draft.date)
    assertTrue(draft.smartActions.any { it is SmartAction.DialPhone && it.phoneNumber == "+14155550199" })
  }

  @Test
  fun `parsed titles always start with a capital letter`() {
    val eventDraft = parser.parse(
      input = "coffee with alex rivera tomorrow at 10:30am at Blue Bottle",
      referenceDate = refDate,
    )
    assertEquals("Coffee with alex rivera", eventDraft.title)

    val taskDraft = parser.parse(
      input = "call mom today",
      referenceDate = refDate,
    )
    assertEquals("Call mom", taskDraft.title)
  }

  @Test
  fun `parses calendar from slash, keyword, and known preposition`() {
    val slashDraft = parser.parse(
      input = "Team sync tomorrow at 2pm /Work",
      referenceDate = refDate,
      availableCalendars = sampleCalendars,
      availableTaskLists = sampleLists,
    )
    assertFalse(slashDraft.isTask)
    assertEquals(3L, slashDraft.calendarId)
    assertEquals("Work", slashDraft.calendarName)
    assertEquals("Team sync", slashDraft.title)
    assertEquals(LocalTime.of(14, 0), slashDraft.startTime)

    val keywordDraft = parser.parse(
      input = "Dentist Friday at 3pm on Family calendar",
      referenceDate = refDate,
      availableCalendars = sampleCalendars,
      availableTaskLists = sampleLists,
    )
    assertFalse(keywordDraft.isTask)
    assertEquals(2L, keywordDraft.calendarId)
    assertEquals("Family Calendar", keywordDraft.calendarName)
    assertEquals("Dentist", keywordDraft.title)

    val prepDraft = parser.parse(
      input = "Dinner with Sam tomorrow at 7pm at Bistro on Personal",
      referenceDate = refDate,
      availableCalendars = sampleCalendars,
      availableTaskLists = sampleLists,
    )
    assertFalse(prepDraft.isTask)
    assertEquals(1L, prepDraft.calendarId)
    assertEquals("Personal", prepDraft.calendarName)
    assertEquals("Bistro", prepDraft.location)
    assertEquals("Dinner with Sam", prepDraft.title)
  }

  @Test
  fun `parses task list from hash, slash, and explicit list phrase`() {
    val hashDraft = parser.parse(
      input = "Buy oat milk #Shopping tomorrow",
      referenceDate = refDate,
      availableCalendars = sampleCalendars,
      availableTaskLists = sampleLists,
    )
    assertTrue(hashDraft.isTask)
    assertEquals("gt_shop", hashDraft.taskListId)
    assertEquals("Shopping", hashDraft.taskListName)
    assertEquals("Buy oat milk", hashDraft.title)
    assertEquals(LocalDate.of(2026, 12, 14), hashDraft.date)

    val explicitListDraft = parser.parse(
      input = "Drop off package in Errands list today",
      referenceDate = refDate,
      availableCalendars = sampleCalendars,
      availableTaskLists = sampleLists,
    )
    assertTrue(explicitListDraft.isTask)
    assertEquals("gt_errands", explicitListDraft.taskListId)
    assertEquals("Errands", explicitListDraft.taskListName)
    assertEquals("Drop off package", explicitListDraft.title)
  }

  @Test
  fun `parses recurrence phrases without stripping weekly title words`() {
    val recurringTask = parser.parse(
      input = "Take vitamins every day at 8am #Shopping",
      referenceDate = refDate,
      availableCalendars = sampleCalendars,
      availableTaskLists = sampleLists,
    )
    assertEquals("Daily", recurringTask.recurrenceRule)
    assertEquals(LocalTime.of(8, 0), recurringTask.startTime)
    assertEquals("Take vitamins", recurringTask.title)

    val titledEvent = parser.parse(
      input = "Weekly sync tomorrow at 10am /Work",
      referenceDate = refDate,
      availableCalendars = sampleCalendars,
      availableTaskLists = sampleLists,
    )
    assertEquals("Weekly sync", titledEvent.title)
    assertNull(titledEvent.recurrenceRule)
  }
}
