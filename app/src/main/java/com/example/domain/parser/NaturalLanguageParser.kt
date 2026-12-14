package com.example.domain.parser

import com.example.domain.model.NaturalLanguageDraft
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

class NaturalLanguageParser(
  private val smartActionExtractor: SmartActionExtractor = SmartActionExtractor(),
) {

  fun parse(
    input: String,
    referenceDate: LocalDate = LocalDate.now(),
    forceIsTask: Boolean? = null,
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

    // 1. Parse relative dates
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

    // 2. Parse time (e.g., "at 2:30pm", "14:00", "9am", "at 3")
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

    // 3. Parse location ("at Blue Bottle", "in Room 4B") after time is stripped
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

    val inferredIsTask = forceIsTask ?: (
      TASK_PREFIX_REGEX.containsMatchIn(trimmed) &&
        !EVENT_HINT_REGEX.containsMatchIn(trimmed)
      )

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
    )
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
  }
}
