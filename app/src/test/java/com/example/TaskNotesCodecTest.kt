package com.example

import com.example.domain.model.TaskNotesCodec
import com.example.domain.model.TaskNotesMetadata
import com.example.domain.model.computeDailyStreak
import com.example.domain.model.updateDailyStreak
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskNotesCodecTest {

  @Test
  fun `compose formats one line metadata with fields in sequence`() {
    val composed = TaskNotesCodec.compose(
      userNotes = "Bring notebook and badge",
      metadata = TaskNotesMetadata(
        dueTime = LocalTime.of(8, 0),
        recurrenceRule = "Daily",
        lastCompletedDate = LocalDate.of(2026, 12, 14),
        streakCount = 3,
      ),
    )

    assertEquals(
      "Bring notebook and badge\n\n08:00 • Daily • Completed: 2026-12-14 • 🔥 3",
      composed,
    )

    val parsed = TaskNotesCodec.parse(composed)
    assertEquals("Bring notebook and badge", parsed.userNotes)
    assertEquals(LocalTime.of(8, 0), parsed.metadata.dueTime)
    assertEquals("Daily", parsed.metadata.recurrenceRule)
    assertEquals(LocalDate.of(2026, 12, 14), parsed.metadata.lastCompletedDate)
    assertEquals(3, parsed.metadata.streakCount)
  }

  @Test
  fun `compose omits missing metadata fields and parse keeps order`() {
    assertEquals(
      "08:00 • Weekly",
      TaskNotesCodec.compose(
        userNotes = "",
        metadata = TaskNotesMetadata(
          dueTime = LocalTime.of(8, 0),
          recurrenceRule = "RRULE:FREQ=WEEKLY",
        ),
      ),
    )
    assertEquals(
      "Completed: 2026-12-14 • 🔥 2",
      TaskNotesCodec.compose(
        userNotes = "",
        metadata = TaskNotesMetadata(
          lastCompletedDate = LocalDate.of(2026, 12, 14),
          streakCount = 2,
        ),
      ),
    )
    assertEquals(
      "Plain reminder",
      TaskNotesCodec.compose("Plain reminder", TaskNotesMetadata()),
    )

    val notesOnly = TaskNotesCodec.parse("Plain reminder")
    assertEquals("Plain reminder", notesOnly.userNotes)
    assertEquals(TaskNotesMetadata(), notesOnly.metadata)

    val parsed = TaskNotesCodec.parse("Read a chapter\n\n08:00 • Daily • Completed: 2026-12-14 • 🔥 3")
    assertEquals("Read a chapter", parsed.userNotes)
    assertEquals("Daily", parsed.metadata.recurrenceRule)
    assertEquals(LocalDate.of(2026, 12, 14), parsed.metadata.lastCompletedDate)
    assertEquals(3, parsed.metadata.streakCount)
  }

  @Test
  fun `daily streak count updates on completion transitions`() {
    val today = LocalDate.of(2026, 12, 14)

    // Initial completion starts a 1-day streak
    val (firstCompleted, firstCount) = updateDailyStreak(
      recurrenceRule = "Daily",
      previousLastCompleted = null,
      previousStreakCount = 0,
      targetCompleted = true,
      today = today,
    )
    assertEquals(today, firstCompleted)
    assertEquals(1, firstCount)
    assertEquals(1, computeDailyStreak("Daily", firstCompleted, firstCount, today))

    // Completing on the next day advances the streak to 2
    val tomorrow = today.plusDays(1)
    val (secondCompleted, secondCount) = updateDailyStreak(
      recurrenceRule = "Daily",
      previousLastCompleted = firstCompleted,
      previousStreakCount = firstCount,
      targetCompleted = true,
      today = tomorrow,
    )
    assertEquals(tomorrow, secondCompleted)
    assertEquals(2, secondCount)
    assertEquals(2, computeDailyStreak("Daily", secondCompleted, secondCount, tomorrow))

    // Uncompleting today's completion rolls back to yesterday
    val (revertedCompleted, revertedCount) = updateDailyStreak(
      recurrenceRule = "Daily",
      previousLastCompleted = secondCompleted,
      previousStreakCount = secondCount,
      targetCompleted = false,
      today = tomorrow,
    )
    assertEquals(today, revertedCompleted)
    assertEquals(1, revertedCount)
    assertEquals(1, computeDailyStreak("Daily", revertedCompleted, revertedCount, tomorrow))

    // Uncompleting the first day clears the streak
    val (clearedCompleted, clearedCount) = updateDailyStreak(
      recurrenceRule = "Daily",
      previousLastCompleted = firstCompleted,
      previousStreakCount = firstCount,
      targetCompleted = false,
      today = today,
    )
    assertNull(clearedCompleted)
    assertEquals(0, clearedCount)

    // Reopening a daily task completed on an earlier day keeps the streak intact
    val nextDay = tomorrow.plusDays(1)
    val (reopenedCompleted, reopenedCount) = updateDailyStreak(
      recurrenceRule = "Daily",
      previousLastCompleted = secondCompleted,
      previousStreakCount = secondCount,
      targetCompleted = false,
      today = nextDay,
    )
    assertEquals(secondCompleted, reopenedCompleted)
    assertEquals(secondCount, reopenedCount)
    assertEquals(2, computeDailyStreak("Daily", reopenedCompleted, reopenedCount, nextDay))

    // Completing it later that day continues the streak instead of resetting it
    val (thirdCompleted, thirdCount) = updateDailyStreak(
      recurrenceRule = "Daily",
      previousLastCompleted = reopenedCompleted,
      previousStreakCount = reopenedCount,
      targetCompleted = true,
      today = nextDay,
    )
    assertEquals(nextDay, thirdCompleted)
    assertEquals(3, thirdCount)
    assertEquals(3, computeDailyStreak("Daily", thirdCompleted, thirdCount, nextDay))

    // Missing yesterday breaks the displayed streak, and the next completion restarts at 1
    assertEquals(0, computeDailyStreak("Daily", today.minusDays(2), 5, today))
    val (restartedCompleted, restartedCount) = updateDailyStreak(
      recurrenceRule = "Daily",
      previousLastCompleted = today.minusDays(2),
      previousStreakCount = 5,
      targetCompleted = true,
      today = today,
    )
    assertEquals(today, restartedCompleted)
    assertEquals(1, restartedCount)

    // Non-daily tasks leave streak fields untouched
    val (unchangedCompleted, unchangedCount) = updateDailyStreak(
      recurrenceRule = "Weekly",
      previousLastCompleted = null,
      previousStreakCount = 0,
      targetCompleted = true,
      today = today,
    )
    assertNull(unchangedCompleted)
    assertEquals(0, unchangedCount)
  }
}
