package com.example

import com.example.domain.model.presentAgendaEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgendaEventPresentationTest {

  @Test
  fun `event title emoji wins over calendar title emoji`() {
    val presentation = presentAgendaEvent(
      rawTitle = "🎉 Party",
      rawCalendarName = "🏠 Home",
    )

    assertEquals("🎉", presentation.emoji)
    assertEquals("Party", presentation.title)
    assertEquals("Home", presentation.calendarName)
  }

  @Test
  fun `calendar title emoji is used when the event title has no emoji`() {
    val presentation = presentAgendaEvent(
      rawTitle = "Dentist",
      rawCalendarName = "🏠 Home",
    )

    assertEquals("🏠", presentation.emoji)
    assertEquals("Dentist", presentation.title)
    assertEquals("Home", presentation.calendarName)
  }

  @Test
  fun `no emoji falls back to the colored dot and keeps both titles`() {
    val presentation = presentAgendaEvent(
      rawTitle = "Dentist",
      rawCalendarName = "Home",
    )

    assertNull(presentation.emoji)
    assertEquals("Dentist", presentation.title)
    assertEquals("Home", presentation.calendarName)
  }
}
