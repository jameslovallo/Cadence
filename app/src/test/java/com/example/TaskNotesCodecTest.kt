package com.example

import com.example.domain.model.TaskNotesCodec
import com.example.domain.model.TaskNotesMetadata
import com.example.domain.model.computeDailyStreak
import com.example.domain.model.updateDailyStreakDates
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskNotesCodecTest {

  @Test
  fun `compose formats structured json with two-space indent and separates user notes`() {
    val composed = TaskNotesCodec.compose(
      userNotes = "Bring notebook and badge",
      metadata = TaskNotesMetadata(
        dueTime = LocalTime.of(9, 30),
        recurrenceRule = "Daily",
        lastCompletedDate = LocalDate.of(2026, 12, 14),
        lastFailedDate = LocalDate.of(2026, 12, 10),
      ),
    )

    assertTrue(composed.startsWith("Bring notebook and badge\n\n${TaskNotesCodec.METADATA_HEADER}\n{"))
    assertTrue(composed.contains("\n  \"time\": \"09:30\""))
    assertTrue(composed.contains("\n  \"recurrence\": \"Daily\""))
    assertTrue(composed.contains("\n  \"streak\": {"))
    assertTrue(composed.contains("\n    \"lastCompleted\": \"2026-12-14\""))
    assertTrue(composed.contains("\n    \"lastFailed\": \"2026-12-10\""))

    val parsed = TaskNotesCodec.parse(composed)
    assertEquals("Bring notebook and badge", parsed.userNotes)
    assertEquals(LocalTime.of(9, 30), parsed.metadata.dueTime)
    assertEquals("Daily", parsed.metadata.recurrenceRule)
    assertEquals(LocalDate.of(2026, 12, 14), parsed.metadata.lastCompletedDate)
    assertEquals(LocalDate.of(2026, 12, 10), parsed.metadata.lastFailedDate)
  }

  @Test
  fun `compose omits metadata header when metadata is empty`() {
    val composed = TaskNotesCodec.compose("Plain reminder", TaskNotesMetadata())
    assertEquals("Plain reminder", composed)
    assertFalse(composed.contains(TaskNotesCodec.METADATA_HEADER))
  }

  @Test
  fun `daily streak calculation and completion transitions update dates properly`() {
    val today = LocalDate.of(2026, 12, 14)

    // Initial completion starts a 1-day streak with lastFailed = yesterday
    val (firstCompleted, firstFailed) = updateDailyStreakDates(
      recurrenceRule = "Daily",
      previousLastCompleted = null,
      previousLastFailed = null,
      targetCompleted = true,
      today = today,
    )
    assertEquals(today, firstCompleted)
    assertEquals(today.minusDays(1), firstFailed)
    assertEquals(1, computeDailyStreak("Daily", firstCompleted, firstFailed, today))

    // Completing on consecutive day advances streak to 2 days
    val tomorrow = today.plusDays(1)
    val (secondCompleted, secondFailed) = updateDailyStreakDates(
      recurrenceRule = "Daily",
      previousLastCompleted = firstCompleted,
      previousLastFailed = firstFailed,
      targetCompleted = true,
      today = tomorrow,
    )
    assertEquals(tomorrow, secondCompleted)
    assertEquals(firstFailed, secondFailed)
    assertEquals(2, computeDailyStreak("Daily", secondCompleted, secondFailed, tomorrow))

    // Uncompleting today rolls streak back to yesterday
    val (revertedCompleted, revertedFailed) = updateDailyStreakDates(
      recurrenceRule = "Daily",
      previousLastCompleted = secondCompleted,
      previousLastFailed = secondFailed,
      targetCompleted = false,
      today = tomorrow,
    )
    assertEquals(today, revertedCompleted)
    assertEquals(firstFailed, revertedFailed)
    assertEquals(1, computeDailyStreak("Daily", revertedCompleted, revertedFailed, tomorrow))

    // Missing yesterday breaks streak
    assertEquals(0, computeDailyStreak("Daily", today.minusDays(2), today.minusDays(5), today))

    // Non-daily task leaves dates untouched
    val (unchangedComp, unchangedFail) = updateDailyStreakDates(
      recurrenceRule = "Weekly",
      previousLastCompleted = null,
      previousLastFailed = null,
      targetCompleted = true,
      today = today,
    )
    assertNull(unchangedComp)
    assertNull(unchangedFail)
  }
}
