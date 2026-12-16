package com.example

import com.example.domain.model.MeetingProvider
import com.example.domain.model.SmartAction
import com.example.domain.parser.ContactMatcher
import com.example.domain.parser.ResolvedContact
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.components.actionVisualSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
  fun `deduplicates Teams invite links and keeps the primary join link`() {
    val joinUrl = "https://teams.microsoft.com/meet/275269943450380?p=qhkZ1JyvX66LyAnjvS"
    val actions = extractor.extractForEvent(
      title = "Microsoft Teams meeting",
      location = "",
      description = """
        Join: $joinUrl
        System reference <https://teams.microsoft.com/l/meetup-join/19%3ameeting_ZDk4NjUwOGItOTQxNy00ZGQyLTg3MzMtMDdlYjJjYTgwNDFl%40thread.v2?context=example>
        For organizers: Meeting options <https://teams.microsoft.com/meetingOptions/?organizerId=example>
      """.trimIndent(),
    )

    val meetings = actions.filterIsInstance<SmartAction.JoinMeeting>()
    assertEquals(1, meetings.size)
    assertEquals(MeetingProvider.TEAMS, meetings.single().provider)
    assertEquals(joinUrl, meetings.single().url)
  }

  @Test
  fun `deduplicates meeting links in task notes without exposing duplicates as web links`() {
    val actions = extractor.extractForTask(
      title = "Review meeting",
      notes = """
        Join: https://teams.microsoft.com/meet/123
        System reference: https://teams.microsoft.com/l/meetup-join/19%3ameeting_example
      """.trimIndent(),
    )

    assertEquals(1, actions.filterIsInstance<SmartAction.JoinMeeting>().size)
    assertTrue(actions.none { it is SmartAction.OpenWebLink })
  }

  @Test
  fun `does not offer directions for blacklisted meeting and virtual locations`() {
    listOf(" Microsoft Teams Meeting. ", "Conference Room 4B", "Online").forEach { location ->
      val actions = extractor.extractForEvent(
        title = "Team sync",
        location = location,
        description = "Join: https://teams.microsoft.com/meet/123",
      )

      assertTrue(
        "Unexpected directions action for '$location'",
        actions.none { it is SmartAction.NavigateLocation },
      )
      assertEquals(1, actions.filterIsInstance<SmartAction.JoinMeeting>().size)
    }
  }

  @Test
  fun `offers directions for a useful location without requiring street address format`() {
    val location = "North entrance beside the river"
    val actions = extractor.extractForEvent(
      title = "Meet at the entrance",
      location = location,
      description = "",
    )

    assertTrue(
      actions.any { it is SmartAction.NavigateLocation && it.address == location },
    )
  }

  @Test
  fun `video call action uses an icon without a service label`() {
    val action = SmartAction.JoinMeeting(
      id = "meet_teams",
      url = "https://teams.microsoft.com/meet/123",
      provider = MeetingProvider.TEAMS,
    )

    assertNull(actionVisualSpec(action).compactLabel)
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
  fun `does not show unverified contact action when not in contacts list`() {
    val actions = extractor.extractForTask(
      title = "Call Liberty Mutual about policy",
      notes = "",
    )

    val contacts = actions.filterIsInstance<SmartAction.OpenContact>()
    assertEquals(0, contacts.size)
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
