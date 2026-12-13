package com.example.domain.model

import java.time.LocalDate
import java.time.LocalTime

enum class MeetingProvider(val displayName: String) {
  GOOGLE_MEET("Meet"),
  ZOOM("Zoom"),
  TEAMS("Teams"),
  WEBEX("Webex"),
  VIDEO_CALL("Join"),
}

sealed interface SmartAction {
  val id: String
  val label: String

  data class JoinMeeting(
    override val id: String,
    val url: String,
    val provider: MeetingProvider,
    override val label: String = provider.displayName,
  ) : SmartAction

  data class NavigateLocation(
    override val id: String,
    val address: String,
    override val label: String = "Navigate",
  ) : SmartAction

  data class SendEmail(
    override val id: String,
    val email: String,
    override val label: String = "Email",
  ) : SmartAction

  data class DialPhone(
    override val id: String,
    val phoneNumber: String,
    override val label: String = "Call",
  ) : SmartAction

  data class OpenContact(
    override val id: String,
    val queryName: String,
    val contactLookupUri: String? = null,
    val resolvedName: String? = null,
    val resolvedPhone: String? = null,
    val resolvedEmail: String? = null,
    override val label: String = resolvedName ?: queryName,
  ) : SmartAction

  data class OpenWebLink(
    override val id: String,
    val url: String,
    override val label: String = "Open link",
  ) : SmartAction
}

data class CalendarAccountInfo(
  val id: Long,
  val displayName: String,
  val accountName: String,
  val colorInt: Int,
  val isVisible: Boolean = true,
)

data class CalendarEvent(
  val id: Long,
  val calendarId: Long,
  val calendarName: String,
  val title: String,
  val description: String,
  val location: String,
  val startMillis: Long,
  val endMillis: Long,
  val allDay: Boolean,
  val colorInt: Int,
  val smartActions: List<SmartAction> = emptyList(),
)

data class TaskItem(
  val id: Long,
  val title: String,
  val notes: String,
  val dueDate: LocalDate?,
  val dueTime: LocalTime?,
  val isCompleted: Boolean,
  val listName: String,
  val createdAtMillis: Long,
  val smartActions: List<SmartAction> = emptyList(),
  val remoteTaskId: String? = null,
  val remoteListId: String? = null,
  val remoteWebLink: String? = null,
) {
  val isGoogleTask: Boolean get() = remoteTaskId != null
}

data class NaturalLanguageDraft(
  val title: String,
  val isTask: Boolean,
  val date: LocalDate,
  val startTime: LocalTime?,
  val endTime: LocalTime?,
  val location: String?,
  val smartActions: List<SmartAction>,
)

sealed interface AgendaEntry {
  val stableKey: String
  val sortMillis: Long

  data class EventEntry(val event: CalendarEvent) : AgendaEntry {
    override val stableKey: String = "event_${event.id}_${event.startMillis}"
    override val sortMillis: Long = event.startMillis
  }

  data class TaskEntry(val task: TaskItem, override val sortMillis: Long) : AgendaEntry {
    override val stableKey: String = "task_${task.id}"
  }
}
