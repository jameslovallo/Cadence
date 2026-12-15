package com.example.domain.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class TaskNotesMetadata(
  val dueTime: LocalTime? = null,
  val recurrenceRule: String? = null,
  val lastCompletedDate: LocalDate? = null,
  val lastFailedDate: LocalDate? = null,
) {
  val isEmpty: Boolean
    get() = dueTime == null &&
      recurrenceRule.isNullOrBlank() &&
      lastCompletedDate == null &&
      lastFailedDate == null
}

data class ParsedTaskNotes(
  val userNotes: String,
  val metadata: TaskNotesMetadata,
)

object TaskNotesCodec {
  const val METADATA_HEADER = "--- cadence-metadata ---"
  private const val KEY_TIME = "time"
  private const val KEY_RECURRENCE = "recurrence"
  private const val KEY_STREAK = "streak"
  private const val KEY_LAST_COMPLETED = "lastCompleted"
  private const val KEY_LAST_FAILED = "lastFailed"
  private val TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm")

  fun parse(rawNotes: String?): ParsedTaskNotes {
    val raw = rawNotes.orEmpty()
    if (raw.isBlank()) {
      return ParsedTaskNotes(userNotes = "", metadata = TaskNotesMetadata())
    }
    val headerIndex = raw.indexOf(METADATA_HEADER)
    if (headerIndex < 0) {
      return ParsedTaskNotes(userNotes = raw.trim(), metadata = TaskNotesMetadata())
    }
    val userPart = raw.substring(0, headerIndex).trimEnd()
    val metaPart = raw.substring(headerIndex + METADATA_HEADER.length).trim()
    val jsonStart = metaPart.indexOf('{')
    val jsonEnd = metaPart.lastIndexOf('}')
    if (jsonStart < 0 || jsonEnd < jsonStart) {
      return ParsedTaskNotes(userNotes = userPart.trim(), metadata = TaskNotesMetadata())
    }
    val jsonSlice = metaPart.substring(jsonStart, jsonEnd + 1)
    val metadata = runCatching {
      val root = JsonReader(jsonSlice).readObject()
      val parsedTime = (root[KEY_TIME] as? String)?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let {
          runCatching { LocalTime.parse(it, TIME_FORMATTER) }.getOrNull()
            ?: runCatching { LocalTime.parse(it) }.getOrNull()
        }
      val parsedRecurrence = (root[KEY_RECURRENCE] as? String)?.trim()
        ?.takeIf { it.isNotEmpty() }
      @Suppress("UNCHECKED_CAST")
      val streakObj = root[KEY_STREAK] as? Map<String, Any?>
      val lastCompleted = (streakObj?.get(KEY_LAST_COMPLETED) as? String)?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
      val lastFailed = (streakObj?.get(KEY_LAST_FAILED) as? String)?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
      TaskNotesMetadata(
        dueTime = parsedTime,
        recurrenceRule = parsedRecurrence,
        lastCompletedDate = lastCompleted,
        lastFailedDate = lastFailed,
      )
    }.getOrDefault(TaskNotesMetadata())

    return ParsedTaskNotes(
      userNotes = userPart.trim(),
      metadata = metadata,
    )
  }

  fun compose(userNotes: String, metadata: TaskNotesMetadata): String {
    val cleanUserNotes = parse(userNotes).userNotes
    if (metadata.isEmpty) {
      return cleanUserNotes
    }

    val topFields = mutableListOf<String>()
    metadata.dueTime?.let {
      topFields.add("  \"$KEY_TIME\": \"${escapeJson(it.format(TIME_FORMATTER))}\"")
    }
    metadata.recurrenceRule?.trim()?.takeIf { it.isNotEmpty() }?.let {
      topFields.add("  \"$KEY_RECURRENCE\": \"${escapeJson(it)}\"")
    }
    if (metadata.lastCompletedDate != null || metadata.lastFailedDate != null) {
      val streakFields = mutableListOf<String>()
      metadata.lastCompletedDate?.let {
        streakFields.add("    \"$KEY_LAST_COMPLETED\": \"${escapeJson(it.toString())}\"")
      }
      metadata.lastFailedDate?.let {
        streakFields.add("    \"$KEY_LAST_FAILED\": \"${escapeJson(it.toString())}\"")
      }
      topFields.add(
        "  \"$KEY_STREAK\": {\n${streakFields.joinToString(",\n")}\n  }",
      )
    }

    val formattedJson = "{\n${topFields.joinToString(",\n")}\n}"
    return if (cleanUserNotes.isEmpty()) {
      "$METADATA_HEADER\n$formattedJson"
    } else {
      "$cleanUserNotes\n\n$METADATA_HEADER\n$formattedJson"
    }
  }

  private fun escapeJson(value: String): String = buildString(value.length) {
    for (ch in value) {
      when (ch) {
        '\\' -> append("\\\\")
        '"' -> append("\\\"")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> append(ch)
      }
    }
  }

  private class JsonReader(private val input: String) {
    private var pos = 0

    fun readObject(): Map<String, Any?> {
      skipWhitespace()
      if (pos >= input.length || input[pos] != '{') error("Expected '{'")
      pos++
      val result = linkedMapOf<String, Any?>()
      skipWhitespace()
      if (pos < input.length && input[pos] == '}') {
        pos++
        return result
      }
      while (pos < input.length) {
        skipWhitespace()
        val key = readString()
        skipWhitespace()
        if (pos >= input.length || input[pos] != ':') error("Expected ':'")
        pos++
        val value = readValue()
        result[key] = value
        skipWhitespace()
        if (pos < input.length && input[pos] == ',') {
          pos++
          continue
        }
        if (pos < input.length && input[pos] == '}') {
          pos++
          return result
        }
        error("Expected ',' or '}'")
      }
      return result
    }

    private fun readValue(): Any? {
      skipWhitespace()
      if (pos >= input.length) return null
      return when (input[pos]) {
        '{' -> readObject()
        '"' -> readString()
        '[' -> readArray()
        else -> readPrimitive()
      }
    }

    private fun readArray(): List<Any?> {
      pos++
      val list = mutableListOf<Any?>()
      skipWhitespace()
      if (pos < input.length && input[pos] == ']') {
        pos++
        return list
      }
      while (pos < input.length) {
        list.add(readValue())
        skipWhitespace()
        if (pos < input.length && input[pos] == ',') {
          pos++
          continue
        }
        if (pos < input.length && input[pos] == ']') {
          pos++
          return list
        }
        error("Expected ',' or ']'")
      }
      return list
    }

    private fun readString(): String {
      skipWhitespace()
      if (pos >= input.length || input[pos] != '"') error("Expected '\"'")
      pos++
      val sb = StringBuilder()
      while (pos < input.length) {
        val ch = input[pos++]
        when (ch) {
          '"' -> return sb.toString()
          '\\' -> {
            if (pos >= input.length) break
            when (val esc = input[pos++]) {
              '"', '\\', '/' -> sb.append(esc)
              'n' -> sb.append('\n')
              'r' -> sb.append('\r')
              't' -> sb.append('\t')
              'b' -> sb.append('\b')
              'f' -> sb.append('\u000C')
              'u' -> {
                if (pos + 4 <= input.length) {
                  val hex = input.substring(pos, pos + 4)
                  sb.append(hex.toInt(16).toChar())
                  pos += 4
                }
              }
              else -> sb.append(esc)
            }
          }
          else -> sb.append(ch)
        }
      }
      return sb.toString()
    }

    private fun readPrimitive(): Any? {
      val start = pos
      while (pos < input.length && input[pos] !in charArrayOf(',', '}', ']', ' ', '\t', '\n', '\r')) {
        pos++
      }
      val token = input.substring(start, pos)
      return when (token) {
        "null" -> null
        "true" -> true
        "false" -> false
        else -> token.toLongOrNull() ?: token.toDoubleOrNull() ?: token
      }
    }

    private fun skipWhitespace() {
      while (pos < input.length && input[pos].isWhitespace()) {
        pos++
      }
    }
  }
}

fun isDailyRecurrence(recurrenceRule: String?): Boolean {
  val label = formatRecurrenceLabel(recurrenceRule) ?: return false
  return label.equals("Daily", ignoreCase = true)
}

fun computeDailyStreak(
  recurrenceRule: String?,
  lastCompletedDate: LocalDate?,
  lastFailedDate: LocalDate?,
  today: LocalDate,
): Int {
  if (!isDailyRecurrence(recurrenceRule)) return 0
  if (lastCompletedDate == null) return 0
  if (lastCompletedDate.isBefore(today.minusDays(1))) return 0
  val baselineFailed = lastFailedDate ?: lastCompletedDate.minusDays(1)
  if (!lastCompletedDate.isAfter(baselineFailed)) return 0
  return ChronoUnit.DAYS.between(baselineFailed, lastCompletedDate).toInt().coerceAtLeast(1)
}

fun updateDailyStreakDates(
  recurrenceRule: String?,
  previousLastCompleted: LocalDate?,
  previousLastFailed: LocalDate?,
  targetCompleted: Boolean,
  today: LocalDate,
): Pair<LocalDate?, LocalDate?> {
  if (!isDailyRecurrence(recurrenceRule)) {
    return previousLastCompleted to previousLastFailed
  }
  return if (targetCompleted) {
    val streakWasAlive = previousLastCompleted != null &&
      !previousLastCompleted.isBefore(today.minusDays(1)) &&
      (previousLastFailed == null || previousLastCompleted.isAfter(previousLastFailed))
    val nextLastFailed = if (streakWasAlive) {
      previousLastFailed ?: previousLastCompleted!!.minusDays(1)
    } else {
      val yesterday = today.minusDays(1)
      if (previousLastFailed != null && previousLastFailed.isAfter(yesterday)) {
        previousLastFailed
      } else {
        yesterday
      }
    }
    today to nextLastFailed
  } else {
    if (previousLastCompleted == today) {
      val yesterday = today.minusDays(1)
      if (previousLastFailed != null && previousLastFailed.isBefore(yesterday)) {
        yesterday to previousLastFailed
      } else {
        null to previousLastFailed
      }
    } else {
      val yesterday = today.minusDays(1)
      val nextFailed = if (previousLastFailed != null && previousLastFailed.isAfter(yesterday)) {
        previousLastFailed
      } else {
        yesterday
      }
      previousLastCompleted to nextFailed
    }
  }
}

fun TaskItem.metadata(): TaskNotesMetadata = TaskNotesMetadata(
  dueTime = dueTime,
  recurrenceRule = recurrenceRule,
  lastCompletedDate = lastCompletedDate,
  lastFailedDate = lastFailedDate,
)
