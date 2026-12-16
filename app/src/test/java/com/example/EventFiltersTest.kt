package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CalendarRepository
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.GoogleTasksRepository
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CalendarEventFilter
import com.example.domain.model.TaskItem
import com.example.domain.model.orderEditableCalendars
import com.example.domain.model.shouldIgnoreCalendarEvent
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaViewModel
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EventFiltersTest {

  @Test
  fun `shouldIgnoreCalendarEvent matches title, location, and description only for matching calendar`() {
    val today = LocalDate.of(2026, 12, 14)
    val startMillis = today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val endMillis = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val workHold = CalendarEvent(
      id = 1L,
      calendarId = 10L,
      calendarName = "Work",
      title = "Calendar HOLD",
      description = "",
      location = "",
      startMillis = startMillis,
      endMillis = endMillis,
      allDay = false,
      colorInt = 0xFF1B5E7A.toInt(),
    )
    val workRoomMatch = workHold.copy(
      id = 2L,
      title = "Weekly Sync",
      location = "Room 4B - Overflow",
    )
    val workDescMatch = workHold.copy(
      id = 3L,
      title = "Architecture Review",
      description = "Optional: skip if busy",
    )
    val personalHold = workHold.copy(
      id = 4L,
      calendarId = 20L,
      calendarName = "Personal",
    )

    val filters = listOf(
      CalendarEventFilter(id = "f1", calendarId = 10L, text = "hold"),
      CalendarEventFilter(id = "f2", calendarId = 10L, text = "overflow"),
      CalendarEventFilter(id = "f3", calendarId = 10L, text = "optional"),
      CalendarEventFilter(id = "f4", calendarId = 20L, text = "   "),
    )

    assertTrue(shouldIgnoreCalendarEvent(workHold, filters))
    assertTrue(shouldIgnoreCalendarEvent(workRoomMatch, filters))
    assertTrue(shouldIgnoreCalendarEvent(workDescMatch, filters))
    assertFalse(shouldIgnoreCalendarEvent(personalHold, filters))
  }

  @Test
  fun `user preferences repository adds, updates, and removes per-calendar filters`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = UserPreferencesRepository(context)

    withTimeout(10_000) {
      repo.preferences.first().eventFilters.forEach { repo.removeCalendarEventFilter(it.id) }

      val filterId = repo.addCalendarEventFilter(calendarId = 2L, text = "")
      var stored = repo.preferences.first().eventFilters
      assertEquals(1, stored.size)
      assertEquals(2L, stored.first().calendarId)
      assertEquals("", stored.first().text)

      repo.updateCalendarEventFilter(filterId = filterId, calendarId = 5L, text = "OOO")
      stored = repo.preferences.first().eventFilters
      assertEquals(1, stored.size)
      assertEquals(5L, stored.first().calendarId)
      assertEquals("OOO", stored.first().text)

      repo.removeCalendarEventFilter(filterId)
      stored = repo.preferences.first().eventFilters
      assertTrue(stored.isEmpty())
    }
  }

  @Test
  fun `user preferences repository persists useOriginalCalendarColors option`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = UserPreferencesRepository(context)

    withTimeout(10_000) {
      assertFalse(repo.preferences.first().useOriginalCalendarColors)

      repo.setUseOriginalCalendarColors(true)
      assertTrue(repo.preferences.first().useOriginalCalendarColors)

      repo.setUseOriginalCalendarColors(false)
      assertFalse(repo.preferences.first().useOriginalCalendarColors)
    }
  }

  @Test
  fun `user preferences persists defaultCalendarId and orderEditableCalendars excludes subscribed calendars`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = UserPreferencesRepository(context)

    withTimeout(10_000) {
      repo.setDefaultCalendarId(null)
      assertEquals(null, repo.preferences.first().defaultCalendarId)

      repo.setDefaultCalendarId(22L)
      assertEquals(22L, repo.preferences.first().defaultCalendarId)
    }

    val subscribed = CalendarAccountInfo(1L, "Holidays", "", 0, canEdit = false)
    val secondary = CalendarAccountInfo(2L, "Family", "", 0, isPrimary = false, canEdit = true)
    val personal = CalendarAccountInfo(3L, "Personal", "", 0, isPrimary = true, canEdit = true)

    // API primary wins over manual default and excludes subscribed calendars
    val apiPrimaryOrdered = orderEditableCalendars(
      calendars = listOf(subscribed, secondary, personal),
      defaultCalendarId = 2L,
    )
    assertEquals(listOf(3L, 2L), apiPrimaryOrdered.map { it.id })

    // When API provides no primary calendar, manual default moves to first
    val manualDefaultOrdered = orderEditableCalendars(
      calendars = listOf(subscribed, secondary, personal.copy(isPrimary = false)),
      defaultCalendarId = 3L,
    )
    assertEquals(listOf(3L, 2L), manualDefaultOrdered.map { it.id })
  }

  @Test
  fun `agenda view model ignores matching events per calendar and restores when removed`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    try {
      runBlocking {
        withTimeout(10_000) {
          val context = ApplicationProvider.getApplicationContext<Context>()
          val prefsRepo = UserPreferencesRepository(context)
          prefsRepo.preferences.first().eventFilters.forEach { prefsRepo.removeCalendarEventFilter(it.id) }

          val today = LocalDate.now()
          val startMillis = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
          val endMillis = today.atTime(11, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

          val workCalendar = CalendarAccountInfo(1L, "Work", "w@corp.com", 0xFF1B5E7A.toInt())
          val personalCalendar = CalendarAccountInfo(2L, "Personal", "p@gmail.com", 0xFF2E7D32.toInt())

          val workHold = CalendarEvent(
            id = 100L,
            calendarId = 1L,
            calendarName = "Work",
            title = "Desk Hold",
            description = "",
            location = "",
            startMillis = startMillis,
            endMillis = endMillis,
            allDay = false,
            colorInt = 0xFF1B5E7A.toInt(),
          )
          val workStandup = workHold.copy(id = 101L, title = "Team Standup")
          val personalHold = workHold.copy(id = 102L, calendarId = 2L, calendarName = "Personal")

          val fakeCalendarRepo = object : CalendarRepository {
            override fun hasCalendarPermission(): Boolean = true
            override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
              listOf(workCalendar, personalCalendar)
            override suspend fun loadEvents(
              startDate: LocalDate,
              endDate: LocalDate,
              hiddenCalendarIds: Set<Long>,
            ): List<CalendarEvent> = listOf(workHold, workStandup, personalHold)
            override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
          }
          val fakeTaskRepo = object : TaskRepository {
            override fun observeTasks(): Flow<List<TaskItem>> = MutableStateFlow(emptyList())
            override suspend fun upsertTask(task: TaskItem): Long = 1L
            override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
            override suspend fun deleteTask(taskId: Long) = Unit
          }
          val fakeGoogleTasksRepo = object : GoogleTasksRepository {
            override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> = Result.success(emptyList())
            override suspend fun setTaskCompleted(
              accessToken: String,
              listId: String,
              taskId: String,
              completed: Boolean,
            ): Result<Unit> = Result.success(Unit)
            override suspend fun deleteTask(
              accessToken: String,
              listId: String,
              taskId: String,
            ): Result<Unit> = Result.success(Unit)
            override suspend fun createTask(
              accessToken: String,
              title: String,
              notes: String,
              dueDate: LocalDate?,
              listId: String,
              parentTaskId: String?,
              listName: String?,
            ): Result<TaskItem> = Result.failure(UnsupportedOperationException())
          }

          val smartExtractor = SmartActionExtractor()
          val vm = AgendaViewModel(
            calendarRepository = fakeCalendarRepo,
            taskRepository = fakeTaskRepo,
            googleTasksRepository = fakeGoogleTasksRepo,
            preferencesRepository = prefsRepo,
            smartActionExtractor = smartExtractor,
            initialContactsPermission = false,
          )

          val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }
          try {
            val initialState = vm.uiState.first { it.eventsByDate[today]?.size == 3 }
            assertEquals(3, initialState.eventsByDate[today]?.size)

            vm.addCalendarEventFilter(calendarId = 1L, text = "hold")
            val filteredState = vm.uiState.first { state ->
              state.preferences.eventFilters.size == 1 &&
                state.eventsByDate[today]?.size == 2
            }
            val remainingIds = filteredState.eventsByDate[today].orEmpty().map { it.id }
            assertFalse(remainingIds.contains(100L))
            assertTrue(remainingIds.contains(101L))
            assertTrue(remainingIds.contains(102L))

            val addedId = filteredState.preferences.eventFilters.first().id
            vm.removeCalendarEventFilter(addedId)
            val restoredState = vm.uiState.first { state ->
              state.preferences.eventFilters.isEmpty() &&
                state.eventsByDate[today]?.size == 3
            }
            assertEquals(3, restoredState.eventsByDate[today]?.size)
          } finally {
            collectJob.cancel()
          }
        }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun `agenda view model restores a saved time when Google Tasks sync returns date only`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    try {
      runBlocking {
        withTimeout(10_000) {
          val context = ApplicationProvider.getApplicationContext<Context>()
          val prefsRepo = UserPreferencesRepository(context)
          val dueTime = LocalTime.of(9, 15)
          val scheduledTimes = MutableStateFlow(mapOf(("list_work" to "task_123") to dueTime))
          val syncedTask = TaskItem(
            id = -123L,
            title = "Scheduled Google task",
            notes = "",
            dueDate = LocalDate.of(2026, 12, 14),
            dueTime = null,
            isCompleted = false,
            listName = "Work",
            createdAtMillis = 100L,
            remoteTaskId = "task_123",
            remoteListId = "list_work",
          )

          val fakeCalendarRepo = object : CalendarRepository {
            override fun hasCalendarPermission(): Boolean = false
            override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> = emptyList()
            override suspend fun loadEvents(
              startDate: LocalDate,
              endDate: LocalDate,
              hiddenCalendarIds: Set<Long>,
            ): List<CalendarEvent> = emptyList()
            override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
          }
          val fakeTaskRepo = object : TaskRepository {
            override fun observeTasks(): Flow<List<TaskItem>> = MutableStateFlow(emptyList())
            override fun observeGoogleTaskDueTimes() = scheduledTimes
            override suspend fun upsertTask(task: TaskItem): Long = 1L
            override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
            override suspend fun deleteTask(taskId: Long) = Unit
          }
          val fakeGoogleTasksRepo = object : GoogleTasksRepository {
            override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> =
              Result.success(listOf(syncedTask))
            override suspend fun setTaskCompleted(
              accessToken: String,
              listId: String,
              taskId: String,
              completed: Boolean,
            ): Result<Unit> = Result.success(Unit)
            override suspend fun deleteTask(
              accessToken: String,
              listId: String,
              taskId: String,
            ): Result<Unit> = Result.success(Unit)
            override suspend fun createTask(
              accessToken: String,
              title: String,
              notes: String,
              dueDate: LocalDate?,
              listId: String,
              parentTaskId: String?,
              listName: String?,
            ): Result<TaskItem> = Result.failure(UnsupportedOperationException())
          }
          val smartExtractor = SmartActionExtractor()
          val vm = AgendaViewModel(
            calendarRepository = fakeCalendarRepo,
            taskRepository = fakeTaskRepo,
            googleTasksRepository = fakeGoogleTasksRepo,
            preferencesRepository = prefsRepo,
            smartActionExtractor = smartExtractor,
            initialContactsPermission = false,
          )

          vm.onGoogleTasksTokenReceived("fake-token")
          val state = vm.uiState.first { current ->
            current.tasks.any { it.remoteTaskId == "task_123" && it.dueTime == dueTime }
          }
          assertEquals(dueTime, state.tasks.first { it.remoteTaskId == "task_123" }.dueTime)
        }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }
}
