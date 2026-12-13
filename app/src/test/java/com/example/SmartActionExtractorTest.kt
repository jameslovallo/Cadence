package com.example

import com.example.domain.model.MeetingProvider
import com.example.domain.model.SmartAction
import com.example.domain.parser.ContactMatcher
import com.example.domain.parser.ResolvedContact
import com.example.domain.parser.SmartActionExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartActionExtractorTest {

  private val extractor = SmartActionExtractor()

  @Test
  fun `extracts google meet link from event description`() {
    val actions = extractor.extractForEvent(
      title = "Design Sync",
      location = "",
      description = "Join video call: https://meet.google.com/abc-defg-hij",
    )

    assertEquals(1, actions.size)
    val meet = actions.first() as SmartAction.JoinMeeting
    assertEquals(MeetingProvider.GOOGLE_MEET, meet.provider)
    assertEquals("https://meet.google.com/abc-defg-hij", meet.url)
  }

  @Test
  fun `extracts both meeting link and physical location from event`() {
    val actions = extractor.extractForEvent(
      title = "Quarterly Review",
      location = "1600 Amphitheatre Pkwy, Mountain View, CA",
      description = "Zoom: https://zoom.us/j/98765432100",
    )

    assertTrue(actions.any { it is SmartAction.JoinMeeting && it.provider == MeetingProvider.ZOOM })
    assertTrue(
      actions.any {
        it is SmartAction.NavigateLocation && it.address == "1600 Amphitheatre Pkwy, Mountain View, CA"
      }
    )
  }

  @Test
  fun `extracts email and phone from task while ignoring dates and times`() {
    val actions = extractor.extractForTask(
      title = "Email billing@acme.com before 10:30am on 2026-12-13",
      notes = "Or call +1 (415) 555-0192",
    )

    val emails = actions.filterIsInstance<SmartAction.SendEmail>()
    val phones = actions.filterIsInstance<SmartAction.DialPhone>()

    assertEquals(1, emails.size)
    assertEquals("billing@acme.com", emails.first().email)
    assertEquals(1, phones.size)
    assertEquals("+14155550192", phones.first().phoneNumber)
  }

  @Test
  fun `extracts contact name via regex when no contacts permission`() {
    val actions = extractor.extractForTask(
      title = "Call Sarah Jenkins about Q4 roadmap",
      notes = "",
    )

    val contacts = actions.filterIsInstance<SmartAction.OpenContact>()
    assertEquals(1, contacts.size)
    assertEquals("Sarah Jenkins", contacts.first().queryName)
  }

  @Test
  fun `resolves device contact to direct call and contact card`() {
    val matcher = object : ContactMatcher {
      override fun findMatches(text: String): List<ResolvedContact> = listOf(
        ResolvedContact(
          matchedName = "Jordan",
          lookupUri = "content://com.android.contacts/contacts/lookup/123",
          displayName = "Jordan Vance",
          phone = "+14155550101",
          email = "jordan@example.com",
        )
      )
    }
    val resolvedExtractor = SmartActionExtractor(contactMatcher = matcher)

    val actions = resolvedExtractor.extractForTask(
      title = "Call Jordan about prototype",
      notes = "",
    )

    assertTrue(actions.any { it is SmartAction.OpenContact && it.resolvedName == "Jordan Vance" })
    assertTrue(actions.any { it is SmartAction.DialPhone && it.phoneNumber == "+14155550101" })
  }
}
