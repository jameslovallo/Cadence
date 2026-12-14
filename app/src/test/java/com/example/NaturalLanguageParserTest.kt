package com.example

import com.example.domain.model.SmartAction
import com.example.domain.parser.NaturalLanguageParser
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalLanguageParserTest {

  private val parser = NaturalLanguageParser()
  private val refDate = LocalDate.of(2026, 12, 13)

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
}
