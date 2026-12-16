package com.example

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CalendarRepository
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.GoogleTasksRepository
import com.example.data.tasks.GoogleTasksSyncResult
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaUiState
import com.example.ui.agenda.AgendaViewModel
import com.example.ui.components.isCalendarEventEditable
import com.example.ui.components.isTaskEditable
import com.example.ui.screens.CadenceRootScreen
import com.example.ui.theme.CadenceTheme
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LargeScreenDragDropTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `editability helpers exclude read-only calendars, offline accounts, and subtasks`() {
    val editableCalendar = CalendarAccountInfo(
      id = 1L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@gmail.com",
      canEdit = true,
    )
    val subscribedCalendar = CalendarAccountInfo(
      id = 2L,
      displayName = "Holidays",
      accountName = "Google Calendar",
      colorInt = 0xFF0B8043.toInt(),
      googleCalendarId = "en.usa#holiday@group.v.calendar.google.com",
      canEdit = false,
    )
    val editableEvent = CalendarEvent(
      id = 10L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Sync",
      description = "",
      location = "",
      startMillis = 1_000L,
      endMillis = 2_000L,
      allDay = false,
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@gmail.com",
      googleEventId = "evt_10",
    )
    val subscribedEvent = editableEvent.copy(
      id = 11L,
      calendarId = 2L,
      calendarName = "Holidays",
      googleCalendarId = subscribedCalendar.googleCalendarId,
    )

    assertTrue(isCalendarEventEditable(editableEvent, listOf(editableCalendar, subscribedCalendar), hasCalendarPermission = true))
    assertFalse(isCalendarEventEditable(editableEvent, listOf(editableCalendar), hasCalendarPermission = false))
    assertFalse(isCalendarEventEditable(editableEvent.copy(googleEventId = null), listOf(editableCalendar), hasCalendarPermission = true))
    assertFalse(isCalendarEventEditable(subscribedEvent, listOf(editableCalendar, subscribedCalendar), hasCalendarPermission = true))

    val localTask = TaskItem(
      id = 1L,
      title = "Local",
      notes = "",
      dueDate = null,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 100L,
    )
    val googleTask = localTask.copy(id = -2L, remoteTaskId = "gt_2", remoteListId = "list_1")
    val subtask = localTask.copy(id = 3L, parentTaskId = 1L)

    assertTrue(isTaskEditable(localTask, isGoogleTasksConnected = false))
    assertTrue(isTaskEditable(googleTask, isGoogleTasksConnected = true))
    assertFalse(isTaskEditable(googleTask, isGoogleTasksConnected = false))
    assertFalse(isTaskEditable(subtask, isGoogleTasksConnected = true))
  }

  @Test
  fun `viewModel reschedules events and tasks across days and back to anytime`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    try {
      runBlocking {
        withTimeout(10_000) {
          val context = ApplicationProvider.getApplicationContext<Context>()
          val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
          val prefsFile = File(context.filesDir, "drag_drop_vm_${UUID.randomUUID()}.preferences_pb")
          val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile }
          val prefsRepo = UserPreferencesRepository(dataStore)
          val viewModelStore = ViewModelStore()

          val today = LocalDate.of(2026, 12, 16)
          val targetDay = LocalDate.of(2026, 12, 19)
          val zone = ZoneId.systemDefault()
          val calendar = CalendarAccountInfo(
            id = 1L,
            displayName = "Work",
            accountName = "Google Calendar",
            colorInt = 0xFF039BE5.toInt(),
            googleCalendarId = "work@gmail.com",
            canEdit = true,
          )
          val initialEvent = CalendarEvent(
            id = 50L,
            calendarId = 1L,
            calendarName = "Work",
            title = "Team Planning",
            description = "",
            location = "",
            startMillis = today.atTime(10, 30).atZone(zone).toInstant().toEpochMilli(),
            endMillis = today.atTime(11, 45).atZone(zone).toInstant().toEpochMilli(),
            allDay = false,
            colorInt = 0xFF039BE5.toInt(),
            googleCalendarId = "work@gmail.com",
            googleEventId = "evt_50",
          )

          var currentRemoteEvent = initialEvent
          val updatedEvents = mutableListOf<CalendarEvent>()
          val fakeCalendarRepo = object : CalendarRepository {
            var token: String? = null
            override fun setAccessToken(accessToken: String?) { token = accessToken }
            override fun hasCalendarPermission(): Boolean = !token.isNullOrBlank()
            override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
            override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>) = listOf(calendar)
            override suspend fun loadEvents(startDate: LocalDate, endDate: LocalDate, hiddenCalendarIds: Set<Long>) =
              listOf(currentRemoteEvent)
            override suspend fun updateEvent(event: CalendarEvent, updatedEvent: CalendarEvent) {
              updatedEvents.add(updatedEvent)
              currentRemoteEvent = updatedEvent
            }
          }

          val localTask = TaskItem(
            id = 77L,
            title = "Draft proposal",
            notes = "",
            dueDate = today,
            dueTime = LocalTime.of(14, 0),
            isCompleted = false,
            listName = "My Tasks",
            createdAtMillis = 100L,
          )
          val localTasksFlow = MutableStateFlow(listOf(localTask))
          val fakeTaskRepo = object : TaskRepository {
            override fun observeTasks(): Flow<List<TaskItem>> = localTasksFlow
            override suspend fun upsertTask(task: TaskItem): Long {
              localTasksFlow.value = localTasksFlow.value.map { if (it.id == task.id) task else it }
              return task.id
            }
            override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
            override suspend fun deleteTask(taskId: Long) = Unit
          }

          val fakeGoogleTasksRepo = object : GoogleTasksRepository {
            override suspend fun fetchTasks(accessToken: String) = Result.success(emptyList<TaskItem>())
            override suspend fun fetchTasksAndLists(accessToken: String) =
              Result.success(GoogleTasksSyncResult(emptyList(), listOf(TaskListInfo(id = "l1", name = "My Tasks"))))
            override suspend fun setTaskCompleted(accessToken: String, listId: String, taskId: String, completed: Boolean) =
              Result.success(Unit)
            override suspend fun deleteTask(accessToken: String, listId: String, taskId: String) = Result.success(Unit)
            override suspend fun createTask(
              accessToken: String,
              title: String,
              notes: String,
              dueDate: LocalDate?,
              listId: String,
              parentTaskId: String?,
              listName: String?,
            ) = Result.failure<TaskItem>(UnsupportedOperationException())
          }

          try {
            val viewModel = AgendaViewModel(
              calendarRepository = fakeCalendarRepo,
              taskRepository = fakeTaskRepo,
              googleTasksRepository = fakeGoogleTasksRepo,
              preferencesRepository = prefsRepo,
              smartActionExtractor = SmartActionExtractor(),
              initialContactsPermission = false,
            )
            viewModelStore.put("test", viewModel)
            viewModel.selectDate(today)
            viewModel.onGoogleCalendarTokenReceived("cal-token", "work@gmail.com")
            viewModel.uiState.first { state ->
              state.eventsByDate[today]?.any { it.id == 50L } == true
            }

            viewModel.rescheduleEvent(initialEvent, today, targetDay)

            val movedState = viewModel.uiState.first { state ->
              state.eventsByDate[targetDay]?.any { it.id == 50L } == true
            }
            assertTrue(movedState.eventsByDate[today].orEmpty().none { it.id == 50L })
            assertEquals(1, updatedEvents.size)
            val movedStart = Instant.ofEpochMilli(updatedEvents.first().startMillis).atZone(zone)
            val movedEnd = Instant.ofEpochMilli(updatedEvents.first().endMillis).atZone(zone)
            assertEquals(targetDay, movedStart.toLocalDate())
            assertEquals(LocalTime.of(10, 30), movedStart.toLocalTime())
            assertEquals(LocalTime.of(11, 45), movedEnd.toLocalTime())

            // Reschedule task to another day preserving dueTime
            viewModel.rescheduleTask(localTask, targetDay)
            val movedTask = localTasksFlow.value.first { it.id == 77L }
            assertEquals(targetDay, movedTask.dueDate)
            assertEquals(LocalTime.of(14, 0), movedTask.dueTime)

            // Unschedule task back to Anytime Tasks clears dueDate and dueTime
            viewModel.rescheduleTask(movedTask, null)
            val anytimeTask = localTasksFlow.value.first { it.id == 77L }
            assertNull(anytimeTask.dueDate)
            assertNull(anytimeTask.dueTime)
          } finally {
            viewModelStore.clear()
            dataStoreScope.cancel()
            prefsFile.delete()
          }
        }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  @Config(qualifiers = "w1280dp-h800dp")
  fun `large screen drags editable event between calendar days and skips non-editable events`() {
    val today = LocalDate.of(2026, 12, 16)
    val targetDate = LocalDate.of(2026, 12, 18)
    val zone = ZoneId.systemDefault()
    val editableCalendar = CalendarAccountInfo(
      id = 1L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@gmail.com",
      canEdit = true,
    )
    val readOnlyCalendar = CalendarAccountInfo(
      id = 2L,
      displayName = "US Holidays",
      accountName = "Google Calendar",
      colorInt = 0xFF0B8043.toInt(),
      googleCalendarId = "holiday@group.v.calendar.google.com",
      canEdit = false,
    )
    val editableEvent = CalendarEvent(
      id = 501L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Roadmap Sync",
      description = "",
      location = "",
      startMillis = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
      endMillis = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
      allDay = false,
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@gmail.com",
      googleEventId = "evt_501",
    )
    val readOnlyEvent = CalendarEvent(
      id = 502L,
      calendarId = 2L,
      calendarName = "US Holidays",
      title = "Company Holiday",
      description = "",
      location = "",
      startMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
      endMillis = today.atTime(13, 0).atZone(zone).toInstant().toEpochMilli(),
      allDay = false,
      colorInt = 0xFF0B8043.toInt(),
      googleCalendarId = "holiday@group.v.calendar.google.com",
      googleEventId = "evt_502",
    )

    val rescheduled = mutableListOf<Triple<CalendarEvent, LocalDate, LocalDate>>()
    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            visibleMonth = YearMonth.from(today),
            hasCalendarPermission = true,
            calendars = listOf(editableCalendar, readOnlyCalendar),
            eventsByDate = mapOf(today to listOf(editableEvent, readOnlyEvent)),
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = {},
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onOpenGoogleTasks = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onRescheduleEvent = { evt, src, dst -> rescheduled.add(Triple(evt, src, dst)) },
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    val targetCenter = composeTestRule
      .onNodeWithTag("large_calendar_day_$targetDate")
      .getUnclippedBoundsInRoot()
      .let { bounds ->
        Offset(
          x = (bounds.left.value + bounds.right.value) / 2f,
          y = (bounds.top.value + bounds.bottom.value) / 2f,
        )
      }

    // Attempt to drag read-only event -> must not reschedule
    val readOnlyBounds = composeTestRule
      .onNodeWithTag("large_calendar_event_${today}_${readOnlyEvent.id}", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    composeTestRule
      .onNodeWithTag("large_calendar_event_${today}_${readOnlyEvent.id}", useUnmergedTree = true)
      .performTouchInput {
        val localTarget = Offset(
          x = (targetCenter.x - readOnlyBounds.left.value) * density,
          y = (targetCenter.y - readOnlyBounds.top.value) * density,
        )
        down(center)
        advanceEventTime(600)
        moveTo(localTarget)
        up()
      }
    composeTestRule.waitForIdle()
    assertTrue("Read-only event must not reschedule", rescheduled.isEmpty())

    // Drag editable event from Dec 16 to Dec 18 -> must reschedule
    val editableBounds = composeTestRule
      .onNodeWithTag("large_calendar_event_${today}_${editableEvent.id}", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    composeTestRule
      .onNodeWithTag("large_calendar_event_${today}_${editableEvent.id}", useUnmergedTree = true)
      .performTouchInput {
        val localTarget = Offset(
          x = (targetCenter.x - editableBounds.left.value) * density,
          y = (targetCenter.y - editableBounds.top.value) * density,
        )
        down(center)
        advanceEventTime(600)
        moveTo(localTarget)
        up()
      }
    composeTestRule.waitForIdle()
    assertEquals(listOf(Triple(editableEvent, today, targetDate)), rescheduled)
  }

  @Test
  @Config(qualifiers = "w1280dp-h800dp")
  fun `large screen drags tasks between calendar days and the sidebar`() {
    val today = LocalDate.of(2026, 12, 16)
    val tomorrow = LocalDate.of(2026, 12, 17)
    val calendarTask = TaskItem(
      id = 801L,
      title = "Send invoice",
      notes = "",
      dueDate = today,
      dueTime = LocalTime.of(11, 0),
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 100L,
    )
    val anytimeTask = TaskItem(
      id = 802L,
      title = "Buy coffee beans",
      notes = "",
      dueDate = null,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 90L,
    )

    val rescheduledTasks = mutableListOf<Pair<TaskItem, LocalDate?>>()
    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            visibleMonth = YearMonth.from(today),
            tasks = listOf(calendarTask, anytimeTask),
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = {},
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onOpenGoogleTasks = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onRescheduleTask = { task, targetDate -> rescheduledTasks.add(task to targetDate) },
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()

    // 1. Drag Anytime Task from sidebar onto tomorrow's day cell in the large calendar
    val tomorrowCellBounds = composeTestRule
      .onNodeWithTag("large_calendar_day_$tomorrow")
      .getUnclippedBoundsInRoot()
    val anytimeBounds = composeTestRule
      .onNodeWithTag("task_row_${anytimeTask.id}", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    composeTestRule
      .onNodeWithTag("task_row_${anytimeTask.id}", useUnmergedTree = true)
      .performTouchInput {
        val targetX = (tomorrowCellBounds.left.value + tomorrowCellBounds.right.value) / 2f
        val targetY = (tomorrowCellBounds.top.value + tomorrowCellBounds.bottom.value) / 2f
        val localTarget = Offset(
          x = (targetX - anytimeBounds.left.value) * density,
          y = (targetY - anytimeBounds.top.value) * density,
        )
        down(center)
        advanceEventTime(600)
        moveTo(localTarget)
        up()
      }
    composeTestRule.waitForIdle()
    assertEquals(listOf(anytimeTask to tomorrow), rescheduledTasks)

    // 2. Drag scheduled task from calendar day cell back to the Anytime Tasks section in the sidebar
    rescheduledTasks.clear()
    val anytimeSectionBounds = composeTestRule
      .onNodeWithTag("anytime_tasks_section")
      .getUnclippedBoundsInRoot()
    val calendarTaskBounds = composeTestRule
      .onNodeWithTag("large_calendar_task_${today}_${calendarTask.id}", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    composeTestRule
      .onNodeWithTag("large_calendar_task_${today}_${calendarTask.id}", useUnmergedTree = true)
      .performTouchInput {
        val targetX = (anytimeSectionBounds.left.value + anytimeSectionBounds.right.value) / 2f
        val targetY = (anytimeSectionBounds.top.value + anytimeSectionBounds.bottom.value) / 2f
        val localTarget = Offset(
          x = (targetX - calendarTaskBounds.left.value) * density,
          y = (targetY - calendarTaskBounds.top.value) * density,
        )
        down(center)
        advanceEventTime(600)
        moveTo(localTarget)
        up()
      }
    composeTestRule.waitForIdle()
    assertEquals(listOf(calendarTask to null), rescheduledTasks)
  }

  @Test
  fun `compact phone layout does not enable drag and drop`() {
    val today = LocalDate.of(2026, 12, 16)
    val zone = ZoneId.systemDefault()
    val editableCalendar = CalendarAccountInfo(
      id = 1L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@gmail.com",
      canEdit = true,
    )
    val event = CalendarEvent(
      id = 900L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Phone Call",
      description = "",
      location = "",
      startMillis = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
      endMillis = today.atTime(11, 0).atZone(zone).toInstant().toEpochMilli(),
      allDay = false,
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@gmail.com",
      googleEventId = "evt_900",
    )
    val rescheduled = mutableListOf<Triple<CalendarEvent, LocalDate, LocalDate>>()

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            visibleMonth = YearMonth.from(today),
            hasCalendarPermission = true,
            calendars = listOf(editableCalendar),
            eventsByDate = mapOf(today to listOf(event)),
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = {},
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onOpenGoogleTasks = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onRescheduleEvent = { evt, src, dst -> rescheduled.add(Triple(evt, src, dst)) },
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("full_month_calendar").assertDoesNotExist()
    composeTestRule.onNodeWithTag("event_row_${event.id}", useUnmergedTree = true).performTouchInput {
      down(center)
      advanceEventTime(600)
      moveBy(Offset(0f, 120f))
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("drag_preview_overlay").assertDoesNotExist()
    composeTestRule.onNodeWithTag("event_row_${event.id}", useUnmergedTree = true).performTouchInput {
      up()
    }
    assertTrue(rescheduled.isEmpty())
  }
}
