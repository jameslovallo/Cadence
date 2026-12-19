package com.example.domain.parser

import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.NaturalLanguageDraft
import com.example.domain.model.TaskListInfo
import java.time.DayOfWeek
import com.example.domain.time.SystemAppClock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

class NaturalLanguageParser(
  private val smartActionExtractor: SmartActionExtractor = SmartActionExtractor(),
) {

  private enum class TargetKindHint {
    ANY,
    CALENDAR,
    LIST,
  }

  private data class ExtractedTarget(
    val rawToken: String,
    val kindHint: TargetKindHint,
    val matchRange: IntRange,
  )

  fun parse(
    input: String,
    referenceDate: LocalDate = SystemAppClock.today(),
    forceIsTask: Boolean? = null,
    availableCalendars: List<CalendarAccountInfo> = emptyList(),
    availableTaskLists: List<TaskListInfo> = emptyList(),
  ): NaturalLanguageDraft {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) {
      return NaturalLanguageDraft(
        title = "",
        isTask = forceIsTask ?: false,
        date = referenceDate,
        startTime = null,
        endTime = null,
        location = null,
        smartActions = emptyList(),
      )
    }

    var working = trimmed
    var parsedDate = referenceDate
    var parsedStartTime: LocalTime? = null
    var parsedEndTime: LocalTime? = null
    var parsedLocation: String? = null
    var parsedRecurrence: String? = null
    var extractedTarget: ExtractedTarget? = null

    val knownNames = buildKnownTargetNames(availableCalendars, availableTaskLists)

    // 1. Parse explicit target calendar/list markers (/Name, #Name, calendar: Name, list: Name, in/on/to Name calendar|list)
    extractedTarget = extractExplicitTarget(working, knownNames)
    if (extractedTarget != null) {
      working = working.removeRange(extractedTarget.matchRange)
    }

    // 1b. Parse recurrence ("every day", "every week", trailing "daily"/"weekly"/"monthly"/"yearly")
    extractRecurrence(working)?.let { (rule, range) ->
      parsedRecurrence = rule
      working = working.removeRange(range)
    }

    // 2. Parse relative dates
    when {
      TOMORROW_REGEX.containsMatchIn(working) -> {
        parsedDate = referenceDate.plusDays(1)
        working = TOMORROW_REGEX.replace(working, " ")
      }
      TODAY_REGEX.containsMatchIn(working) -> {
        parsedDate = referenceDate
        working = TODAY_REGEX.replace(working, " ")
      }
      else -> {
        WEEKDAY_REGEX.find(working)?.let { match ->
          val dayStr = match.groupValues[1].lowercase()
          val targetDow = dayOfWeekFromName(dayStr)
          if (targetDow != null) {
            parsedDate = referenceDate.with(TemporalAdjusters.next(targetDow))
            working = working.removeRange(match.range)
          }
        }
      }
    }

    // 3. Parse time (e.g., "at 2:30pm", "14:00", "9am", "at 3")
    TIME_PHRASE_REGEX.find(working)?.let { match ->
      val hourRaw = (match.groupValues[1].ifEmpty {
        match.groupValues[4].ifEmpty { match.groupValues[7] }
      }).toIntOrNull()
      val minRaw = (match.groupValues[2].ifEmpty { match.groupValues[5] }).toIntOrNull() ?: 0
      val amPm = (match.groupValues[3].ifEmpty {
        match.groupValues[6].ifEmpty { match.groupValues[8] }
      }).lowercase()
      if (hourRaw != null && minRaw in 0..59) {
        val hour24 = when {
          amPm == "pm" && hourRaw in 1..11 -> hourRaw + 12
          amPm == "am" && hourRaw == 12 -> 0
          amPm.isEmpty() && hourRaw in 0..23 -> hourRaw
          amPm == "am" && hourRaw in 1..11 -> hourRaw
          amPm == "pm" && hourRaw == 12 -> 12
          else -> null
        }
        if (hour24 != null) {
          parsedStartTime = LocalTime.of(hour24, minRaw)
          parsedEndTime = parsedStartTime?.plusHours(1)
          working = working.removeRange(match.range)
        }
      }
    }

    // 4. Parse bare prepositional known calendar/list names (e.g. "on Family", "in Personal", "to Work")
    if (extractedTarget == null && knownNames.isNotEmpty()) {
      extractedTarget = extractPrepositionalKnownTarget(working, knownNames)
      if (extractedTarget != null) {
        working = working.removeRange(extractedTarget.matchRange)
      }
    }

    // 5. Parse location ("at Blue Bottle", "in Room 4B") after time and target are stripped
    LOCATION_PHRASE_REGEX.find(working)?.let { match ->
      val loc = match.groupValues[1].trim().trimEnd(',', '.')
      if (loc.isNotBlank()) {
        parsedLocation = loc
        working = working.removeRange(match.range)
      }
    }

    val cleanTitle = working
      .replace(Regex("\\s{2,}"), " ")
      .trim()
      .ifBlank { trimmed }
      .replaceFirstChar { it.uppercase() }

    val matchedCalendar = extractedTarget?.let { target ->
      if (target.kindHint == TargetKindHint.LIST) null
      else matchCalendar(target.rawToken, availableCalendars)
    }
    val matchedList = extractedTarget?.let { target ->
      if (target.kindHint == TargetKindHint.CALENDAR) null
      else matchTaskList(target.rawToken, availableTaskLists)
    }

    val inferredIsTask = forceIsTask ?: inferIsTask(
      fullInput = trimmed,
      extractedTarget = extractedTarget,
      matchedCalendar = matchedCalendar,
      matchedList = matchedList,
    )

    val formattedFallbackName = extractedTarget?.rawToken?.trim()?.takeIf { it.isNotEmpty() }
      ?.replaceFirstChar { it.uppercase() }

    val resolvedCalendarId = matchedCalendar?.id
    val resolvedCalendarName = matchedCalendar?.displayName
      ?: if (extractedTarget?.kindHint == TargetKindHint.CALENDAR) formattedFallbackName else null

    val resolvedTaskListId = matchedList?.id
    val resolvedTaskListName = matchedList?.name
      ?: if (extractedTarget != null &&
        (extractedTarget.kindHint == TargetKindHint.LIST ||
          (extractedTarget.kindHint == TargetKindHint.ANY && matchedCalendar == null))
      ) {
        formattedFallbackName
      } else {
        null
      }

    val actions = if (inferredIsTask) {
      smartActionExtractor.extractForTask(cleanTitle, "")
    } else {
      smartActionExtractor.extractForEvent(cleanTitle, parsedLocation.orEmpty(), "")
    }

    return NaturalLanguageDraft(
      title = cleanTitle,
      isTask = inferredIsTask,
      date = parsedDate,
      startTime = parsedStartTime,
      endTime = parsedEndTime,
      location = parsedLocation,
      smartActions = actions,
      calendarId = resolvedCalendarId,
      calendarName = resolvedCalendarName,
      taskListId = resolvedTaskListId,
      taskListName = resolvedTaskListName,
      recurrenceRule = parsedRecurrence,
    )
  }

  private fun extractRecurrence(text: String): Pair<String, IntRange>? {
    EVERY_RECURRENCE_REGEX.find(text)?.let { match ->
      val unit = match.groupValues[1].lowercase()
      val label = when (unit) {
        "day" -> "Daily"
        "weekday" -> "Weekdays"
        "week" -> "Weekly"
        "month" -> "Monthly"
        "year" -> "Yearly"
        else -> "Recurring"
      }
      return label to match.range
    }
    TRAILING_RECURRENCE_REGEX.find(text)?.let { match ->
      val adverb = match.groupValues[1].lowercase()
      val label = when (adverb) {
        "daily" -> "Daily"
        "weekdays" -> "Weekdays"
        "weekly" -> "Weekly"
        "monthly" -> "Monthly"
        "yearly" -> "Yearly"
        else -> "Recurring"
      }
      return label to match.range
    }
    return null
  }

  private fun inferIsTask(
    fullInput: String,
    extractedTarget: ExtractedTarget?,
    matchedCalendar: CalendarAccountInfo?,
    matchedList: TaskListInfo?,
  ): Boolean {
    val hasTaskPrefix = TASK_PREFIX_REGEX.containsMatchIn(fullInput)
    val hasEventHint = EVENT_HINT_REGEX.containsMatchIn(fullInput)

    if (extractedTarget != null) {
      when (extractedTarget.kindHint) {
        TargetKindHint.CALENDAR -> return false
        TargetKindHint.LIST -> return true
        TargetKindHint.ANY -> {
          if (matchedCalendar != null && matchedList == null) {
            return hasTaskPrefix && !hasEventHint
          }
          if (matchedList != null && matchedCalendar == null) {
            return !hasEventHint
          }
        }
      }
    }

    return hasTaskPrefix && !hasEventHint
  }

  private fun buildKnownTargetNames(
    calendars: List<CalendarAccountInfo>,
    taskLists: List<TaskListInfo>,
  ): List<String> {
    return (calendars.map { it.displayName.trim() } + taskLists.map { it.name.trim() })
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .sortedByDescending { it.length }
  }

  private fun extractExplicitTarget(
    text: String,
    knownNames: List<String>,
  ): ExtractedTarget? {
    // 1. Key-value syntax: "calendar: Work" or "list: Groceries"
    KEY_VALUE_TARGET_REGEX.find(text)?.let { match ->
      val key = match.groupValues[1].lowercase()
      val value = match.groupValues[2].trim().trimEnd(',', '.')
      if (value.isNotEmpty()) {
        val kind = if (key == "calendar") TargetKindHint.CALENDAR else TargetKindHint.LIST
        return ExtractedTarget(value, kind, match.range)
      }
    }

    // 2. Slash or Hash matching a multi-word known name first (e.g. "/Family Calendar" or "#My Tasks")
    for (name in knownNames) {
      val escaped = Regex.escape(name)
      val knownSymbolRegex = Regex(
        """(?<=^|\s)([/#])$escaped(?=$|\s|,|\.)""",
        RegexOption.IGNORE_CASE,
      )
      knownSymbolRegex.find(text)?.let { match ->
        val symbol = match.groupValues[1]
        val kind = if (symbol == "#") TargetKindHint.LIST else TargetKindHint.ANY
        // Wait: if the symbol is # or / and a known calendar matches too, keep ANY unless unmatched
        val hasCalendar = name.isNotEmpty()
        return ExtractedTarget(
          rawToken = name,
          kindHint = if (hasCalendar) TargetKindHint.ANY else kind,
          matchRange = match.range,
        )
      }
    }

    // 3. Explicit "on/in/to/for <Name> calendar|list"
    EXPLICIT_SUFFIX_REGEX.find(text)?.let { match ->
      val rawName = match.groupValues[1].trim()
      val suffix = match.groupValues[2].lowercase()
      val fullWithSuffix = "$rawName ${match.groupValues[2]}".trim()
      val kind = if (suffix == "calendar") TargetKindHint.CALENDAR else TargetKindHint.LIST
      val matchedExactFull = knownNames.any { it.equals(fullWithSuffix, ignoreCase = true) }
      val token = if (matchedExactFull) fullWithSuffix else rawName
      if (token.isNotBlank()) {
        return ExtractedTarget(token, kind, match.range)
      }
    }

    // 4. Generic single-token slash: "/Work", "/Groceries"
    SLASH_TOKEN_REGEX.find(text)?.let { match ->
      val token = match.groupValues[1].trim()
      if (token.isNotEmpty()) {
        return ExtractedTarget(token, TargetKindHint.ANY, match.range)
      }
    }

    // 5. Generic single-token hash: "#Groceries", "#Personal"
    HASH_TOKEN_REGEX.find(text)?.let { match ->
      val token = match.groupValues[1].trim()
      if (token.isNotEmpty()) {
        return ExtractedTarget(token, TargetKindHint.ANY, match.range)
      }
    }

    return null
  }

  private fun extractPrepositionalKnownTarget(
    text: String,
    knownNames: List<String>,
  ): ExtractedTarget? {
    for (name in knownNames) {
      val escaped = Regex.escape(name)
      val prepRegex = Regex(
        """(?<=^|\s)(?:in|on|to)\s+$escaped(?=$|\s|,|\.)""",
        RegexOption.IGNORE_CASE,
      )
      prepRegex.find(text)?.let { match ->
        return ExtractedTarget(name, TargetKindHint.ANY, match.range)
      }
    }
    return null
  }

  private fun matchCalendar(
    token: String,
    calendars: List<CalendarAccountInfo>,
  ): CalendarAccountInfo? {
    val clean = token.trim()
    if (clean.isEmpty()) return null
    calendars.firstOrNull { it.displayName.equals(clean, ignoreCase = true) }?.let { return it }
    val prefixMatches = calendars.filter {
      it.displayName.startsWith(clean, ignoreCase = true) &&
        (it.displayName.length == clean.length || it.displayName[clean.length] == ' ')
    }
    return if (prefixMatches.size == 1) prefixMatches.first() else null
  }

  private fun matchTaskList(
    token: String,
    taskLists: List<TaskListInfo>,
  ): TaskListInfo? {
    val clean = token.trim()
    if (clean.isEmpty()) return null
    taskLists.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let { return it }
    val prefixMatches = taskLists.filter {
      it.name.startsWith(clean, ignoreCase = true) &&
        (it.name.length == clean.length || it.name[clean.length] == ' ')
    }
    return if (prefixMatches.size == 1) prefixMatches.first() else null
  }

  private fun dayOfWeekFromName(name: String): DayOfWeek? = when {
    name.startsWith("mon") -> DayOfWeek.MONDAY
    name.startsWith("tue") -> DayOfWeek.TUESDAY
    name.startsWith("wed") -> DayOfWeek.WEDNESDAY
    name.startsWith("thu") -> DayOfWeek.THURSDAY
    name.startsWith("fri") -> DayOfWeek.FRIDAY
    name.startsWith("sat") -> DayOfWeek.SATURDAY
    name.startsWith("sun") -> DayOfWeek.SUNDAY
    else -> null
  }

  companion object {
    private val TODAY_REGEX = Regex("""\btoday\b""", RegexOption.IGNORE_CASE)
    private val TOMORROW_REGEX = Regex("""\btomorrow\b""", RegexOption.IGNORE_CASE)
    private val WEEKDAY_REGEX = Regex(
      """\b(?:next\s+|on\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|wed|thu|fri|sat|sun)\b""",
      RegexOption.IGNORE_CASE,
    )
    private val TIME_PHRASE_REGEX = Regex(
      """(?<!\+)\b(?:at\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?|(\d{1,2}):(\d{2})\s*(am|pm)?|(\d{1,2})\s*(am|pm))\b(?=\s|$|,)""",
      RegexOption.IGNORE_CASE,
    )
    private val KEY_VALUE_TARGET_REGEX = Regex(
      """(?<=^|\s)(calendar|list):\s*([A-Za-z0-9][A-Za-z0-9\s,'\-&]{0,30}?)(?=\s+(?:today|tomorrow|at|on|in|to|next)\b|$|,)""",
      RegexOption.IGNORE_CASE,
    )
    private val EXPLICIT_SUFFIX_REGEX = Regex(
      """(?<=^|\s)(?:in|on|to|for)\s+([A-Za-z0-9][A-Za-z0-9\s,'\-&]{0,30}?)\s+(calendar|list)\b(?=$|\s|,|\.)""",
      RegexOption.IGNORE_CASE,
    )
    private val SLASH_TOKEN_REGEX = Regex(
      """(?<=^|\s)/([A-Za-z0-9][A-Za-z0-9_-]{0,30})(?=$|\s|,|\.)""",
    )
    private val HASH_TOKEN_REGEX = Regex(
      """(?<=^|\s)#([A-Za-z][A-Za-z0-9_-]{0,30})(?=$|\s|,|\.)""",
    )
    private val LOCATION_PHRASE_REGEX = Regex(
      """\b(?:at|in)\s+([A-Za-z0-9][A-Za-z0-9\s,'\-&.#]{1,40})$""",
      RegexOption.IGNORE_CASE,
    )
    private val TASK_PREFIX_REGEX = Regex(
      """^(?:call|email|e-mail|mail|text|send|buy|pay|submit|fix|finish|review|todo|remind|follow\s+up)\b""",
      RegexOption.IGNORE_CASE,
    )
    private val EVENT_HINT_REGEX = Regex(
      """\b(?:meeting|coffee|lunch|dinner|sync|appointment|flight|call with|1:1)\b""",
      RegexOption.IGNORE_CASE,
    )
    private val EVERY_RECURRENCE_REGEX = Regex(
      """(?<=^|\s)every\s+(day|weekday|week|month|year)\b""",
      RegexOption.IGNORE_CASE,
    )
    private val TRAILING_RECURRENCE_REGEX = Regex(
      """(?:,\s*|\s+)(daily|weekdays|weekly|monthly|yearly)\s*$""",
      RegexOption.IGNORE_CASE,
    )
  }
}
