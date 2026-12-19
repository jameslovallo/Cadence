package com.example.domain.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class TaskNotesMetadata(
  val dueTime: LocalTime? = null,
  val recurrenceRule: String? = null,
  val lastCompletedDate: LocalDate? = null,
  val streakCount: Int = 0,
) {
  val isEmpty: Boolean
    get() = dueTime == null &&
      recurrenceRule.isNullOrBlank() &&
      lastCompletedDate == null &&
      streakCount <= 0
}

data class ParsedTaskNotes(
  val userNotes: String,
  val metadata: TaskNotesMetadata,
)

object TaskNotesCodec {
  private const val FIELD_SEPARATOR = " • "
  private const val LAST_COMPLETED_PREFIX = "Completed: "
  private const val STREAK_PREFIX = "🔥"
  private val TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm")
  private val RECURRENCE_LABELS = setOf(
    "Daily",
    "Weekdays",
    "Weekly",
    "Monthly",
    "Yearly",
    "Recurring",
  )

  fun parse(rawNotes: String?): ParsedTaskNotes {
    val raw = rawNotes.orEmpty()
    if (raw.isBlank()) {
      return ParsedTaskNotes(userNotes = "", metadata = TaskNotesMetadata())
    }
    val lines = raw.lines()
    val metadataLineIndex = lines.indexOfLast { it.isNotBlank() }
    if (metadataLineIndex < 0) {
      return ParsedTaskNotes(userNotes = raw.trim(), metadata = TaskNotesMetadata())
    }
    val metadata = parseMetadataLine(lines[metadataLineIndex].trim())
      ?: return ParsedTaskNotes(userNotes = raw.trim(), metadata = TaskNotesMetadata())
    val userNotes = lines.subList(0, metadataLineIndex).joinToString("\n").trim()
    return ParsedTaskNotes(userNotes = userNotes, metadata = metadata)
  }

  fun compose(userNotes: String, metadata: TaskNotesMetadata): String {
    val cleanUserNotes = parse(userNotes).userNotes
    val fields = mutableListOf<String>()
    metadata.dueTime?.let { fields.add(it.format(TIME_FORMATTER)) }
    formatRecurrenceLabel(metadata.recurrenceRule)?.let { fields.add(it) }
    metadata.lastCompletedDate?.let { date ->
      fields.add("$LAST_COMPLETED_PREFIX$date")
      if (metadata.streakCount > 0) {
        fields.add("$STREAK_PREFIX ${metadata.streakCount}")
      }
    }
    if (fields.isEmpty()) {
      return cleanUserNotes
    }
    val metadataLine = fields.joinToString(FIELD_SEPARATOR)
    return if (cleanUserNotes.isEmpty()) {
      metadataLine
    } else {
      "$cleanUserNotes\n\n$metadataLine"
    }
  }

  private fun parseMetadataLine(line: String): TaskNotesMetadata? {
    val tokens = line.split(FIELD_SEPARATOR).map { it.trim() }
    if (tokens.isEmpty() || tokens.any { it.isEmpty() }) return null
    var dueTime: LocalTime? = null
    var recurrenceRule: String? = null
    var lastCompletedDate: LocalDate? = null
    var streakCount: Int? = null
    var stage = 0

    for (token in tokens) {
      when {
        stage <= 0 && parseTimeToken(token) != null -> {
          dueTime = parseTimeToken(token)
          stage = 1
        }
        stage <= 1 && isRecurrenceToken(token) -> {
          recurrenceRule = if (token.equals("None", ignoreCase = true)) {
            null
          } else {
            formatRecurrenceLabel(token)
          }
          stage = 2
        }
        stage <= 2 && token.startsWith(LAST_COMPLETED_PREFIX, ignoreCase = true) -> {
          val dateRaw = token.substring(LAST_COMPLETED_PREFIX.length).trim()
          lastCompletedDate = runCatching { LocalDate.parse(dateRaw) }.getOrNull() ?: return null
          stage = 3
        }
        stage <= 3 && token.startsWith(STREAK_PREFIX) -> {
          val countRaw = token.removePrefix(STREAK_PREFIX).trim()
          streakCount = countRaw.toIntOrNull()?.takeIf { it > 0 } ?: return null
          stage = 4
        }
        else -> return null
      }
    }

    if (lastCompletedDate == null && streakCount != null) return null
    val metadata = TaskNotesMetadata(
      dueTime = dueTime,
      recurrenceRule = recurrenceRule,
      lastCompletedDate = lastCompletedDate,
      streakCount = streakCount ?: if (lastCompletedDate != null) 1 else 0,
    )
    return metadata.takeIf { !it.isEmpty }
  }

  private fun parseTimeToken(token: String): LocalTime? =
    runCatching { LocalTime.parse(token, TIME_FORMATTER) }.getOrNull()
      ?: runCatching { LocalTime.parse(token) }.getOrNull()

  private fun isRecurrenceToken(token: String): Boolean {
    if (token.equals("None", ignoreCase = true)) return true
    return formatRecurrenceLabel(token)?.let { it in RECURRENCE_LABELS } == true
  }
}

fun isDailyRecurrence(recurrenceRule: String?): Boolean {
  val label = formatRecurrenceLabel(recurrenceRule) ?: return false
  return label.equals("Daily", ignoreCase = true)
}

fun computeDailyStreak(
  recurrenceRule: String?,
  lastCompletedDate: LocalDate?,
  streakCount: Int,
  today: LocalDate,
): Int {
  if (!isDailyRecurrence(recurrenceRule)) return 0
  if (lastCompletedDate == null) return 0
  if (lastCompletedDate.isBefore(today.minusDays(1))) return 0
  if (streakCount <= 0) return 0
  return streakCount
}

fun updateDailyStreak(
  recurrenceRule: String?,
  previousLastCompleted: LocalDate?,
  previousStreakCount: Int,
  targetCompleted: Boolean,
  today: LocalDate,
): Pair<LocalDate?, Int> {
  if (!isDailyRecurrence(recurrenceRule)) {
    return previousLastCompleted to previousStreakCount
  }
  val yesterday = today.minusDays(1)
  val currentCount = previousStreakCount.coerceAtLeast(0)
  return if (targetCompleted) {
    when {
      previousLastCompleted == today -> today to currentCount.coerceAtLeast(1)
      previousLastCompleted != null &&
        !previousLastCompleted.isBefore(yesterday) &&
        currentCount > 0 -> today to currentCount + 1
      else -> today to 1
    }
  } else {
    when {
      previousLastCompleted == today -> {
        if (currentCount > 1) {
          yesterday to (currentCount - 1)
        } else {
          null to 0
        }
      }
      previousLastCompleted != null && previousLastCompleted.isBefore(today) -> {
        // Reopening a daily task completed on an earlier day is not a missed day.
        // Keep the existing streak dates so completing it today continues the streak.
        previousLastCompleted to currentCount
      }
      else -> previousLastCompleted to currentCount
    }
  }
}

fun TaskItem.metadata(): TaskNotesMetadata = TaskNotesMetadata(
  dueTime = dueTime,
  recurrenceRule = recurrenceRule,
  lastCompletedDate = lastCompletedDate,
  streakCount = streakCount,
)
