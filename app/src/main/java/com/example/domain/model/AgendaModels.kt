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
  val googleCalendarId: String? = null,
  val isPrimary: Boolean = false,
  val canEdit: Boolean = true,
)

fun orderEditableCalendars(
  calendars: List<CalendarAccountInfo>,
  defaultCalendarId: Long? = null,
): List<CalendarAccountInfo> {
  val editable = calendars.filter { it.canEdit }
  if (editable.size <= 1) return editable
  val effectiveDefaultId = editable.firstOrNull { it.isPrimary }?.id
    ?: defaultCalendarId?.takeIf { id -> editable.any { it.id == id } }
    ?: return editable
  val defaultCalendar = editable.first { it.id == effectiveDefaultId }
  return listOf(defaultCalendar) + editable.filterNot { it.id == effectiveDefaultId }
}

const val INVITATION_STATUS_NEEDS_ACTION = "needsAction"
const val INVITATION_STATUS_ACCEPTED = "accepted"
const val INVITATION_STATUS_DECLINED = "declined"
const val INVITATION_STATUS_TENTATIVE = "tentative"

enum class InvitationResponse(val apiValue: String) {
  ACCEPTED(INVITATION_STATUS_ACCEPTED),
  DECLINED(INVITATION_STATUS_DECLINED),
}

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
  val googleCalendarId: String? = null,
  val googleEventId: String? = null,
  val googleHtmlLink: String? = null,
  val attendees: List<String> = emptyList(),
  val recurrenceRule: String? = null,
  val colorId: String? = null,
  val timeZoneId: String? = null,
  val visibility: String? = null,
  val transparency: String? = null,
  val isCancelled: Boolean = false,
  val isInvitation: Boolean = false,
  val selfAttendeeEmail: String? = null,
  val selfResponseStatus: String? = null,
  val attendeeResponseStatuses: Map<String, String> = emptyMap(),
) {
  val isAwaitingInvitationResponse: Boolean
    get() = isInvitation &&
      selfResponseStatus != INVITATION_STATUS_ACCEPTED &&
      selfResponseStatus != INVITATION_STATUS_DECLINED
}

private val CANCELLED_TITLE_PREFIXES = listOf("Canceled: ", "Cancelled: ")
private val CANCELLED_TITLE_BARE = listOf("Canceled:", "Cancelled:")

fun resolveCancelledEventTitle(
  rawTitle: String,
  isStatusCancelled: Boolean = false,
): Pair<String, Boolean> {
  val trimmed = rawTitle.trim()
  val titlePrefix = CANCELLED_TITLE_PREFIXES.firstOrNull {
    trimmed.startsWith(it, ignoreCase = true)
  }
  val hasBarePrefix = CANCELLED_TITLE_BARE.any { trimmed.equals(it, ignoreCase = true) }
  val hasPrefix = titlePrefix != null || hasBarePrefix
  val cleanTitle = when {
    titlePrefix != null -> trimmed.drop(titlePrefix.length).trimStart()
    hasBarePrefix -> ""
    else -> trimmed
  }
  return cleanTitle.ifBlank { "(No title)" } to (isStatusCancelled || hasPrefix)
}

data class EventTitlePresentation(
  val emoji: String?,
  val title: String,
)

data class AgendaEventPresentation(
  val emoji: String?,
  val title: String,
  val calendarName: String,
)

private const val ZERO_WIDTH_JOINER = 0x200D
private const val COMBINING_ENCLOSING_KEYCAP = 0x20E3
private const val VARIATION_SELECTOR_16 = 0xFE0F
private const val TEXT_VARIATION_SELECTOR = 0xFE0E
private const val REGIONAL_INDICATOR_START = 0x1F1E6
private const val REGIONAL_INDICATOR_END = 0x1F1FF
private const val SKIN_TONE_START = 0x1F3FB
private const val SKIN_TONE_END = 0x1F3FF
private const val TAG_CHAR_START = 0xE0020
private const val TAG_CHAR_END = 0xE007F

/**
 * Splits a leading emoji from an event title.
 *
 * When [rawTitle] starts with an emoji, the result contains that emoji and the title with the
 * emoji and any leading whitespace removed. Otherwise the emoji is null and the title is unchanged.
 */
fun presentEventTitle(rawTitle: String): EventTitlePresentation {
  val withoutLeadingWhitespace = rawTitle.trimStart()
  val emojiEnd = leadingEmojiEndIndex(withoutLeadingWhitespace)
  if (emojiEnd == 0) return EventTitlePresentation(emoji = null, title = rawTitle)
  return EventTitlePresentation(
    emoji = withoutLeadingWhitespace.substring(0, emojiEnd),
    title = withoutLeadingWhitespace.substring(emojiEnd).trimStart(),
  )
}

/**
 * Resolves the leading indicator for an agenda event row.
 *
 * The emoji comes from the event title first, then from the calendar title. If neither has a
 * leading emoji, the emoji is null and the row falls back to the colored dot. The leading emoji
 * is removed from the displayed title and calendar name.
 */
fun presentAgendaEvent(
  rawTitle: String,
  rawCalendarName: String,
): AgendaEventPresentation {
  val titlePresentation = presentEventTitle(rawTitle)
  val calendarPresentation = presentEventTitle(rawCalendarName)
  return AgendaEventPresentation(
    emoji = titlePresentation.emoji ?: calendarPresentation.emoji,
    title = titlePresentation.title,
    calendarName = calendarPresentation.title,
  )
}

private fun leadingEmojiEndIndex(text: String): Int {
  if (text.isEmpty()) return 0
  val first = text.codePointAt(0)
  if (!isEmojiCodePoint(first)) return 0
  var index = Character.charCount(first)

  if (isRegionalIndicator(first)) {
    if (index < text.length) {
      val second = text.codePointAt(index)
      if (isRegionalIndicator(second)) {
        index += Character.charCount(second)
      }
    }
    return index
  }

  while (index < text.length) {
    val codePoint = text.codePointAt(index)
    if (isEmojiJoinerOrModifier(codePoint)) {
      index += Character.charCount(codePoint)
      continue
    }
    if (codePoint == ZERO_WIDTH_JOINER) {
      val nextIndex = index + Character.charCount(codePoint)
      if (nextIndex < text.length) {
        val nextCodePoint = text.codePointAt(nextIndex)
        if (isEmojiCodePoint(nextCodePoint)) {
          index = nextIndex + Character.charCount(nextCodePoint)
          continue
        }
      }
    }
    break
  }
  return index
}

private fun isRegionalIndicator(codePoint: Int): Boolean =
  codePoint in REGIONAL_INDICATOR_START..REGIONAL_INDICATOR_END

private fun isEmojiJoinerOrModifier(codePoint: Int): Boolean =
  codePoint == VARIATION_SELECTOR_16 ||
    codePoint == TEXT_VARIATION_SELECTOR ||
    codePoint == COMBINING_ENCLOSING_KEYCAP ||
    codePoint in SKIN_TONE_START..SKIN_TONE_END ||
    codePoint in TAG_CHAR_START..TAG_CHAR_END

private fun isEmojiCodePoint(codePoint: Int): Boolean =
  codePoint in 0x1F000..0x1FAFF ||
    codePoint in 0x2600..0x27BF ||
    codePoint in 0x2300..0x23FF ||
    codePoint in 0x2B00..0x2BFF ||
    codePoint == 0x3030 ||
    codePoint == 0x303D ||
    codePoint == 0x3297 ||
    codePoint == 0x3299

enum class CreationMode {
  EVENT,
  TASK,
}

data class CalendarEventColorOption(
  val id: String,
  val name: String,
  val colorInt: Int,
)

object GoogleCalendarEventColors {
  val options = listOf(
    CalendarEventColorOption("1", "Lavender", 0xFF7986CB.toInt()),
    CalendarEventColorOption("2", "Sage", 0xFF33B679.toInt()),
    CalendarEventColorOption("3", "Grape", 0xFF8E24AA.toInt()),
    CalendarEventColorOption("4", "Flamingo", 0xFFE67C73.toInt()),
    CalendarEventColorOption("5", "Banana", 0xFFF6BF26.toInt()),
    CalendarEventColorOption("6", "Tangerine", 0xFFF4511E.toInt()),
    CalendarEventColorOption("7", "Peacock", 0xFF039BE5.toInt()),
    CalendarEventColorOption("8", "Graphite", 0xFF616161.toInt()),
    CalendarEventColorOption("9", "Blueberry", 0xFF3F51B5.toInt()),
    CalendarEventColorOption("10", "Basil", 0xFF0B8043.toInt()),
    CalendarEventColorOption("11", "Tomato", 0xFFD50000.toInt()),
  )

  fun findById(colorId: String?): CalendarEventColorOption? {
    val clean = colorId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return options.firstOrNull { it.id == clean }
  }
}

object GoogleCalendarColors {
  val options = listOf(
    CalendarEventColorOption("1", "Cocoa", 0xFF795548.toInt()),
    CalendarEventColorOption("2", "Flamingo", 0xFFE67C73.toInt()),
    CalendarEventColorOption("3", "Tomato", 0xFFD50000.toInt()),
    CalendarEventColorOption("4", "Tangerine", 0xFFF4511E.toInt()),
    CalendarEventColorOption("5", "Pumpkin", 0xFFEF6C00.toInt()),
    CalendarEventColorOption("6", "Mango", 0xFFF09300.toInt()),
    CalendarEventColorOption("7", "Eucalyptus", 0xFF009688.toInt()),
    CalendarEventColorOption("8", "Basil", 0xFF0B8043.toInt()),
    CalendarEventColorOption("9", "Pistachio", 0xFF7CB342.toInt()),
    CalendarEventColorOption("10", "Avocado", 0xFFC0CA33.toInt()),
    CalendarEventColorOption("11", "Citron", 0xFFE4C441.toInt()),
    CalendarEventColorOption("12", "Banana", 0xFFF6BF26.toInt()),
    CalendarEventColorOption("13", "Sage", 0xFF33B679.toInt()),
    CalendarEventColorOption("14", "Peacock", 0xFF039BE5.toInt()),
    CalendarEventColorOption("15", "Cobalt", 0xFF4285F4.toInt()),
    CalendarEventColorOption("16", "Blueberry", 0xFF3F51B5.toInt()),
    CalendarEventColorOption("17", "Lavender", 0xFF7986CB.toInt()),
    CalendarEventColorOption("18", "Wisteria", 0xFFB39DDB.toInt()),
    CalendarEventColorOption("19", "Graphite", 0xFF616161.toInt()),
    CalendarEventColorOption("20", "Birch", 0xFFA79B8E.toInt()),
    CalendarEventColorOption("21", "Radicchio", 0xFFAD1457.toInt()),
    CalendarEventColorOption("22", "Cherry Blossom", 0xFFD81B60.toInt()),
    CalendarEventColorOption("23", "Grape", 0xFF8E24AA.toInt()),
    CalendarEventColorOption("24", "Amethyst", 0xFF9E69AF.toInt()),
  )

  fun findById(colorId: String?): CalendarEventColorOption? {
    val clean = colorId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return options.firstOrNull { it.id == clean }
  }
}

data class CalendarEventFilter(
  val id: String,
  val calendarId: Long,
  val text: String,
)

fun shouldIgnoreCalendarEvent(
  event: CalendarEvent,
  filters: List<CalendarEventFilter>,
): Boolean {
  if (filters.isEmpty()) return false
  return filters.any { filter ->
    if (filter.calendarId != event.calendarId) return@any false
    val needle = filter.text.trim()
    needle.isNotEmpty() && (
      event.title.contains(needle, ignoreCase = true) ||
        event.location.contains(needle, ignoreCase = true) ||
        event.description.contains(needle, ignoreCase = true)
      )
  }
}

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
  val parentTaskId: Long? = null,
  val remoteParentTaskId: String? = null,
  val remotePosition: String? = null,
  val subtasks: List<TaskItem> = emptyList(),
  val recurrenceRule: String? = null,
  val lastCompletedDate: LocalDate? = null,
  val streakCount: Int = 0,
) {
  val isGoogleTask: Boolean get() = remoteTaskId != null
  val isSubtask: Boolean get() = parentTaskId != null || remoteParentTaskId != null
  val isRecurring: Boolean get() = !recurrenceRule.isNullOrBlank()

  fun isChildOf(parent: TaskItem): Boolean {
    if (remoteParentTaskId != null && parent.remoteTaskId != null) {
      return remoteParentTaskId == parent.remoteTaskId && remoteListId == parent.remoteListId
    }
    return parentTaskId != null && parentTaskId == parent.id
  }
}

fun formatRecurrenceLabel(rule: String?): String? {
  val raw = rule?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val upper = raw.uppercase()
  if (upper.contains("FREQ=")) {
    return when {
      upper.contains("FREQ=DAILY") -> "Daily"
      upper.contains("FREQ=WEEKLY") && upper.contains("BYDAY=MO,TU,WE,TH,FR") -> "Weekdays"
      upper.contains("FREQ=WEEKLY") -> "Weekly"
      upper.contains("FREQ=MONTHLY") -> "Monthly"
      upper.contains("FREQ=YEARLY") -> "Yearly"
      else -> "Recurring"
    }
  }
  return when (raw.lowercase()) {
    "true", "recurring" -> "Recurring"
    else -> raw.replaceFirstChar { it.uppercase() }
  }
}

fun organizeTasksWithSubtasks(tasks: List<TaskItem>): List<TaskItem> {
  if (tasks.isEmpty()) return emptyList()
  val topLevelCandidates = tasks.filterNot { it.isSubtask }
  val childCandidates = tasks.filter { it.isSubtask }
  val claimedIndices = mutableSetOf<Int>()

  val organizedParents = topLevelCandidates.map { parent ->
    val matchedChildren = childCandidates.withIndex()
      .filter { (index, child) ->
        if (child.isChildOf(parent)) {
          claimedIndices.add(index)
          true
        } else {
          false
        }
      }
      .map { it.value }
      .sortedWith(
        compareBy<TaskItem> { it.isCompleted }
          .thenBy { it.remotePosition ?: "" }
          .thenBy { it.createdAtMillis }
      )
    val attachedSubtasks = if (matchedChildren.isNotEmpty()) matchedChildren else parent.subtasks
    parent.copy(subtasks = attachedSubtasks)
  }

  val orphanChildren = childCandidates.withIndex()
    .filterNot { (index, _) -> index in claimedIndices }
    .map { it.value }

  return organizedParents + orphanChildren
}

data class TaskListInfo(
  val id: String? = null,
  val name: String,
  val isGoogleList: Boolean = id != null,
) {
  val stableKey: String get() = name.trim().lowercase()
}

data class NaturalLanguageDraft(
  val title: String,
  val isTask: Boolean,
  val date: LocalDate,
  val startTime: LocalTime?,
  val endTime: LocalTime?,
  val location: String?,
  val smartActions: List<SmartAction>,
  val calendarId: Long? = null,
  val calendarName: String? = null,
  val taskListId: String? = null,
  val taskListName: String? = null,
  val recurrenceRule: String? = null,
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
