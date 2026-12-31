package com.example

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CadenceDatabase
import com.example.data.local.RoomTaskRepository
import com.example.data.prefs.UserPreferences
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CalendarEventFilter
import com.example.domain.model.CreationMode
import com.example.domain.model.MeetingProvider
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.shouldIgnoreCalendarEvent
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaUiState
import com.example.ui.agenda.AppSection
import com.example.ui.components.MultiDayPosition
import com.example.ui.components.ScheduleEditorBottomSheet
import com.example.ui.components.TaskAgendaRow
import com.example.ui.components.agendaSortTimeOn
import com.example.ui.components.formatEventTimeSummary
import com.example.ui.components.multiDayPositionOn
import com.example.ui.screens.CadenceRootScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.CadenceTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "h915dp")
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Cadence", appName)
  }

  @Test
  fun `floating action button opens Google Calendar style modal for current section`() {
    val today = LocalDate.of(2026, 12, 13)
    var currentSection by mutableStateOf(AppSection.AGENDA)
    var openedMode: CreationMode? = null

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = currentSection,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            creationMode = openedMode,
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = { currentSection = it },
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenCreationModal = { openedMode = it },
          onOpenTaskEditor = {},
          onCloseEditor = { openedMode = null },
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_fab").performClick()
    assertEquals(CreationMode.EVENT, openedMode)

    composeTestRule.runOnUiThread {
      openedMode = null
      currentSection = AppSection.TASKS
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_fab").performClick()
    assertEquals(CreationMode.TASK, openedMode)
  }

  @Test
  fun `agenda renders events and google tasks without all-events-tasks filter`() {
    val today = LocalDate.of(2026, 12, 13)
    val startMillis = today.atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val endMillis = today.atTime(10, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val sampleEvent = CalendarEvent(
      id = 42L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Product Architecture Sync",
      description = "https://meet.google.com/abc-defg-hij",
      location = "HQ Building 4",
      startMillis = startMillis,
      endMillis = endMillis,
      allDay = false,
      colorInt = 0xFF1B5E7A.toInt(),
      smartActions = listOf(
        SmartAction.JoinMeeting("meet_1", "https://meet.google.com/abc-defg-hij", MeetingProvider.GOOGLE_MEET),
        SmartAction.NavigateLocation("nav_1", "HQ Building 4", "HQ Building 4"),
      ),
    )
    val overnightShift = CalendarEvent(
      id = 43L,
      calendarId = 1L,
      calendarName = "Personal",
      title = "Overnight shift",
      description = "",
      location = "",
      startMillis = today.minusDays(1).atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      endMillis = today.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      allDay = false,
      colorInt = 0xFF1B5E7A.toInt(),
    )

    val syncedGoogleTask = TaskItem(
      id = -99L,
      title = "Email alex@company.com about Q1",
      notes = "",
      dueDate = today,
      dueTime = LocalTime.of(9, 0),
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 1000L,
      smartActions = listOf(
        SmartAction.SendEmail("email_1", "alex@company.com", "alex@company.com")
      ),
      remoteTaskId = "gt_1",
      remoteListId = "list_1",
    )
    val laterGoogleTask = syncedGoogleTask.copy(
      id = -100L,
      title = "Prepare agenda",
      dueTime = LocalTime.of(10, 0),
      smartActions = emptyList(),
      remoteTaskId = "gt_2",
    )

    var lastAction: SmartAction? = null
    var previousMonthRequests = 0
    var nextMonthRequests = 0

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        var expanded by remember { mutableStateOf(false) }
        var selectedDate by remember { mutableStateOf(today) }
        val state = AgendaUiState(
          today = today,
          selectedDate = selectedDate,
          isMonthExpanded = expanded,
          hasCalendarPermission = true,
          isGoogleTasksConnected = true,
          eventsByDate = mapOf(today to listOf(sampleEvent, overnightShift)),
          tasks = listOf(syncedGoogleTask, laterGoogleTask),
        )
        CadenceRootScreen(
          uiState = state,
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = {},
          onSelectDate = { selectedDate = it },
          onJumpToToday = {},
          onPreviousMonth = { previousMonthRequests++ },
          onNextMonth = { nextMonthRequests++ },
          onToggleMonthExpanded = { expanded = !expanded },
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = { lastAction = it },
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()

    val rootBounds = composeTestRule.onRoot().getUnclippedBoundsInRoot()
    val weekStripBounds = composeTestRule.onNodeWithTag("week_strip").getUnclippedBoundsInRoot()
    assertEquals(rootBounds.left.value, weekStripBounds.left.value, 0.5f)
    assertEquals(rootBounds.right.value, weekStripBounds.right.value, 0.5f)

    // Filter row removed from home page
    composeTestRule.onNodeWithTag("agenda_filter_row").assertDoesNotExist()

    composeTestRule.onNodeWithText("Product Architecture Sync").assertIsDisplayed()
    composeTestRule.onNodeWithText("Email alex@company.com about Q1").assertIsDisplayed()
    composeTestRule.onNodeWithText("Prepare agenda").assertIsDisplayed()
    composeTestRule.onNodeWithTag("task_due_-99", useUnmergedTree = true).assert(hasText("9:00 AM"))
    composeTestRule.onNodeWithTag("task_due_-100", useUnmergedTree = true).assert(hasText("10:00 AM"))
    val taskRowTop = composeTestRule.onNodeWithTag("task_row_-99").getUnclippedBoundsInRoot().top.value
    val eventRowTop = composeTestRule.onNodeWithTag("event_row_42").getUnclippedBoundsInRoot().top.value
    val overnightShiftTop = composeTestRule.onNodeWithTag("event_row_43").getUnclippedBoundsInRoot().top.value
    val laterTaskRowTop = composeTestRule.onNodeWithTag("task_row_-100").getUnclippedBoundsInRoot().top.value
    assertTrue("An overnight shift ending at 8:00 should precede a task due at 9:00", overnightShiftTop < taskRowTop)
    assertTrue("A task due at 9:00 should precede the 9:30 event", taskRowTop < eventRowTop)
    assertTrue("A task due at 10:00 should follow the 9:30 event", eventRowTop < laterTaskRowTop)
    composeTestRule.onNodeWithTag("event_time_43", useUnmergedTree = true).assert(hasText("Ends at 8:00 AM"))

    composeTestRule.onNodeWithTag("smart_action_meet_1").performClick()
    assertEquals("meet_1", lastAction?.id)

    // Directions button should match other icon-only action buttons (no "Map" label)
    composeTestRule.onNodeWithText("Map").assertDoesNotExist()
    composeTestRule.onNodeWithTag("smart_action_nav_1").performClick()
    assertEquals("nav_1", lastAction?.id)

    // Event action buttons should align with the divider edge (16.dp inside the edge-to-edge
    // row), not touch the screen edge or overhang it.
    val eventRowBounds = composeTestRule.onNodeWithTag("event_row_42").getUnclippedBoundsInRoot()
    val actionButtonBounds = composeTestRule.onNodeWithTag("smart_action_nav_1").getUnclippedBoundsInRoot()
    assertEquals(eventRowBounds.right.value - 16f, actionButtonBounds.right.value, 0.5f)

    composeTestRule.onNodeWithTag("smart_action_email_1").performClick()
    assertEquals("email_1", lastAction?.id)

    val tickerSelection = today.plusDays(1)
    composeTestRule.onNodeWithTag("week_day_$tickerSelection").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("day_header_$tickerSelection").assertIsDisplayed()

    // Pull down on week ticker to open month picker, then pull up to collapse
    composeTestRule.onNodeWithTag("week_strip").performTouchInput { swipeDown(durationMillis = 50) }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("week_strip").assertDoesNotExist()
    composeTestRule.onNodeWithTag("previous_month_button", useUnmergedTree = true).assertIsDisplayed()
    val monthGridBounds = composeTestRule.onNodeWithTag("month_grid").getUnclippedBoundsInRoot()
    assertEquals(rootBounds.left.value, monthGridBounds.left.value, 0.5f)
    assertEquals(rootBounds.right.value, monthGridBounds.right.value, 0.5f)

    composeTestRule.onNodeWithTag("month_grid").performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals(1, nextMonthRequests)

    composeTestRule.onNodeWithTag("month_grid").performTouchInput { swipeRight() }
    composeTestRule.waitForIdle()
    assertEquals(1, previousMonthRequests)

    val monthSelection = today.plusDays(9)
    composeTestRule.onNodeWithTag("month_day_$monthSelection").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("day_header_$monthSelection").assertIsDisplayed()

    composeTestRule.onNodeWithTag("month_grid").performTouchInput { swipeUp() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("week_strip").assertIsDisplayed()
  }

  @Test
  fun `screen titles align with the agenda day header and floating controls persist across pages`() {
    val today = LocalDate.of(2026, 12, 13)
    val currentSection = mutableStateOf(AppSection.AGENDA)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = currentSection.value,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = { currentSection.value = it },
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    val agendaTitle = composeTestRule.onNodeWithTag("screen_title_box").getUnclippedBoundsInRoot()
    val dayHeader = composeTestRule
      .onNodeWithTag("day_header_$today")
      .getUnclippedBoundsInRoot()
    val agendaStream = composeTestRule.onNodeWithTag("agenda_stream").getUnclippedBoundsInRoot()
    val navigationCapsule = composeTestRule.onNodeWithTag("navigation_capsule").getUnclippedBoundsInRoot()
    composeTestRule.onNodeWithTag("navigation_capsule").assertIsDisplayed()
    composeTestRule.onNodeWithTag("floating_controls_scrim").assertIsDisplayed()
    composeTestRule.onNodeWithTag("create_fab").assertIsDisplayed()
    assertTrue(
      "Agenda scroll viewport should end at the navigation capsule's bottom edge",
      agendaStream.bottom.value <= navigationCapsule.bottom.value + 0.5f,
    )
    composeTestRule.onNodeWithText("Quick Add").assertDoesNotExist()
    composeTestRule.runOnIdle { currentSection.value = AppSection.TASKS }
    val tasksTitle = composeTestRule.onNodeWithTag("screen_title_box").getUnclippedBoundsInRoot()
    composeTestRule.onNodeWithTag("navigation_capsule").assertIsDisplayed()
    composeTestRule.onNodeWithTag("create_fab").assertIsDisplayed()
    composeTestRule.runOnIdle { currentSection.value = AppSection.SETTINGS }
    val settingsTitle = composeTestRule.onNodeWithTag("screen_title_box").getUnclippedBoundsInRoot()
    composeTestRule.onNodeWithTag("navigation_capsule").assertIsDisplayed()
    composeTestRule.onNodeWithTag("navigation_settings").assertIsDisplayed()
    composeTestRule.onNodeWithTag("create_fab").assertIsDisplayed()

    assertEquals(dayHeader.left.value, agendaTitle.left.value, 0.5f)
    assertEquals(agendaTitle.left.value, tasksTitle.left.value, 0.5f)
    assertEquals(agendaTitle.top.value, tasksTitle.top.value, 0.5f)
    assertEquals(agendaTitle.left.value, settingsTitle.left.value, 0.5f)
    assertEquals(agendaTitle.top.value, settingsTitle.top.value, 0.5f)
  }

  @Test
  fun `task details show a due time without the due date label`() {
    val task = TaskItem(
      id = 104L,
      title = "Timed task",
      notes = "Bring project brief",
      dueDate = LocalDate.of(2026, 12, 13),
      dueTime = LocalTime.of(9, 0),
      isCompleted = false,
      listName = "Work",
      createdAtMillis = 1L,
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        TaskAgendaRow(
          task = task,
          today = LocalDate.of(2026, 12, 13),
          use24HourFormat = false,
          isSelected = false,
          onToggleComplete = {},
          onClick = {},
          onSmartAction = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("task_due_104", useUnmergedTree = true).assert(hasText("9:00 AM"))
    val dueBounds = composeTestRule
      .onNodeWithTag("task_due_104", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val listBounds = composeTestRule
      .onNodeWithTag("task_list_104", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val notesBounds = composeTestRule
      .onNodeWithTag("task_notes_104", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    assertTrue("Configured time should appear before the task list", dueBounds.right.value < listBounds.left.value)
    assertTrue("The task list should appear before remaining details", listBounds.right.value < notesBounds.left.value)
  }

  @Test
  fun `tasks share list cards and completed tasks can be swiped to delete`() {
    val today = LocalDate.of(2026, 12, 13)
    var deletedTaskId: Long? = null
    var renamedTaskList: String? = null
    val tasks = listOf(
      TaskItem(
        id = 101L,
        title = "Open work task",
        notes = "",
        dueDate = null,
        dueTime = null,
        isCompleted = false,
        listName = "Work",
        createdAtMillis = 1L,
      ),
      TaskItem(
        id = 102L,
        title = "Completed work task",
        notes = "",
        dueDate = null,
        dueTime = null,
        isCompleted = true,
        listName = "Work",
        createdAtMillis = 2L,
      ),
      TaskItem(
        id = 103L,
        title = "Personal task",
        notes = "",
        dueDate = null,
        dueTime = null,
        isCompleted = false,
        listName = "Personal",
        createdAtMillis = 3L,
      ),
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        TasksScreen(
          uiState = AgendaUiState(
            today = today,
            tasks = tasks,
            taskLists = listOf(
              TaskListInfo(id = "work", name = "Work"),
              TaskListInfo(id = "personal", name = "Personal"),
            ),
            preferences = UserPreferences(showCompletedTasks = true),
          ),
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onRefreshGoogleTasks = {},
          onExecuteSmartAction = {},
          onDeleteCompletedTask = { deletedTaskId = it.id },
          onRenameTaskList = { _, name -> renamedTaskList = name },
        )
      }
    }

    val workCard = composeTestRule.onNodeWithTag("task_list_card_Work")
    workCard.assertIsDisplayed()
    workCard.assert(hasAnyDescendant(hasTestTag("task_row_101")))
    workCard.assert(hasAnyDescendant(hasTestTag("task_row_102")))
    composeTestRule.onNodeWithTag("task_list_101", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("task_details_101", useUnmergedTree = true).assertDoesNotExist()
    val taskRowBounds = composeTestRule
      .onNodeWithTag("task_row_101", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val taskTitleBounds = composeTestRule
      .onNodeWithTag("task_title_101", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    assertEquals(
      (taskRowBounds.top.value + taskRowBounds.bottom.value) / 2f,
      (taskTitleBounds.top.value + taskTitleBounds.bottom.value) / 2f,
      1f,
    )

    // Robolectric cannot render composables, so assert the swipe affordance through semantics
    // instead of comparing captured pixels.
    composeTestRule.onNodeWithTag("task_swipe_container_102")
      .assert(hasAnyDescendant(hasContentDescription("Delete completed task")))
    composeTestRule.onNodeWithTag("task_swipe_container_101").assertDoesNotExist()

    val personalCard = composeTestRule.onNodeWithTag("task_list_card_Personal")
    personalCard.assertIsDisplayed()
    personalCard.assert(hasAnyDescendant(hasTestTag("task_row_103")))
    assertTrue(
      "Task lists should follow the Google Tasks list order",
      workCard.getUnclippedBoundsInRoot().top.value < personalCard.getUnclippedBoundsInRoot().top.value,
    )

    composeTestRule.onNodeWithTag("task_row_102").performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals(102L, deletedTaskId)

    composeTestRule.runOnIdle { deletedTaskId = null }
    composeTestRule.onNodeWithTag("task_row_101").performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertEquals(null, deletedTaskId)

    composeTestRule.onNodeWithTag("rename_task_list_Work").performClick()
    composeTestRule.onNodeWithTag("rename_task_list_name_input").performTextClearance()
    composeTestRule.onNodeWithTag("rename_task_list_name_input").performTextInput("Projects")
    composeTestRule.onNodeWithTag("rename_task_list_confirm_button").performClick()
    assertEquals("Projects", renamedTaskList)
  }

  @Test
  fun `settings exposes rename actions for all calendars including subscribed calendars`() {
    var renamedCalendar: CalendarAccountInfo? = null
    var renamedName: String? = null
    val primaryCalendar = CalendarAccountInfo(
      id = 1L,
      displayName = "Work",
      accountName = "user@example.com",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "work@example.com",
      isPrimary = true,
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
    val secondaryCalendar = CalendarAccountInfo(
      id = 3L,
      displayName = "Family",
      accountName = "user@example.com",
      colorInt = 0xFF7986CB.toInt(),
      googleCalendarId = "family@group.calendar.google.com",
      canEdit = true,
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        SettingsScreen(
          uiState = AgendaUiState(
            hasCalendarPermission = true,
            calendars = listOf(primaryCalendar, subscribedCalendar, secondaryCalendar),
          ),
          onConnectGoogleCalendar = {},
          onRequestContactsPermission = {},
          onConnectGoogleTasks = {},
          onSyncGoogleAccounts = {},
          onRenameCalendar = { calendar, name ->
            renamedCalendar = calendar
            renamedName = name
          },
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("rename_calendar_1").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("rename_calendar_2").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("rename_calendar_3").performScrollTo().assertIsDisplayed()

    // Subscribed calendars can get a personal display name override.
    composeTestRule.onNodeWithTag("rename_calendar_2").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("rename_calendar_name_input").assert(hasText("Holidays"))
    composeTestRule
      .onNodeWithText("Changes only how this calendar appears in your calendar list.")
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("rename_calendar_name_input").performTextClearance()
    composeTestRule.onNodeWithTag("rename_calendar_name_input").performTextInput("Family Holidays")
    composeTestRule.onNodeWithTag("rename_calendar_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(subscribedCalendar, renamedCalendar)
    assertEquals("Family Holidays", renamedName)

    // Editable calendars use the same rename flow.
    composeTestRule.onNodeWithTag("rename_calendar_3").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("rename_calendar_name_input").performTextClearance()
    composeTestRule.onNodeWithTag("rename_calendar_name_input").performTextInput("Family Projects")
    composeTestRule.onNodeWithTag("rename_calendar_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(secondaryCalendar, renamedCalendar)
    assertEquals("Family Projects", renamedName)
  }

  @Test
  fun `week ticker indicates exact event and task counts and overflow`() {
    val today = LocalDate.of(2026, 12, 13)
    val startMillis = today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val endMillis = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val events = (1..3).map { idx ->
      CalendarEvent(
        id = idx.toLong(),
        calendarId = 1L,
        calendarName = "Work",
        title = "Event $idx",
        description = "",
        location = "",
        startMillis = startMillis,
        endMillis = endMillis,
        allDay = false,
        colorInt = 0xFF1B5E7A.toInt(),
      )
    }
    val tasks = listOf(
      TaskItem(1L, "Due today 1", "", today, null, false, "My Tasks", 1L),
      TaskItem(2L, "Due today 2", "", today, null, false, "My Tasks", 2L),
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            eventsByDate = mapOf(today to events),
            tasks = tasks,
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("week_day_$today")
      .assertContentDescriptionContains("3 events, 2 tasks", substring = true)
    // 5 total items on maxVisibleDots=4 shows 3 dots + "+2" overflow indicator
    composeTestRule.onNodeWithText("+2").assertIsDisplayed()
  }

  @Test
  fun `all overdue incomplete tasks appear in current day agenda`() {
    val today = LocalDate.of(2026, 12, 13)
    val twoDaysAgo = today.minusDays(2)
    val yesterday = today.minusDays(1)

    val overdueTask = TaskItem(
      id = 10L,
      title = "Submit quarterly expenses",
      notes = "",
      dueDate = twoDaysAgo,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 100L,
    )
    val completedOldTask = TaskItem(
      id = 11L,
      title = "Already finished yesterday",
      notes = "",
      dueDate = yesterday,
      dueTime = null,
      isCompleted = true,
      listName = "My Tasks",
      createdAtMillis = 101L,
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            tasks = listOf(overdueTask, completedOldTask),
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Submit quarterly expenses").assertIsDisplayed()
    composeTestRule.onNodeWithText("Overdue • Dec 11").assertIsDisplayed()
    composeTestRule.onNodeWithText("Already finished yesterday").assertDoesNotExist()
  }

  @Test
  fun `tasks tab hides contacts prompt, uses header icon button, and displays google tasks`() {
    val today = LocalDate.of(2026, 12, 13)
    val googleTask = TaskItem(
      id = -55L,
      title = "Review tax return",
      notes = "",
      dueDate = today,
      dueTime = null,
      isCompleted = false,
      listName = "Personal",
      createdAtMillis = 500L,
      remoteTaskId = "gt_55",
      remoteListId = "list_personal",
    )
    var syncedGoogleAccounts = false

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = AppSection.TASKS,
            today = today,
            selectedDate = today,
            hasContactsPermission = false,
            isGoogleTasksConnected = true,
            tasks = listOf(googleTask),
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
          onSyncGoogleAccounts = { syncedGoogleAccounts = true },
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Contact matching").assertDoesNotExist()
    composeTestRule.onNodeWithText("Review tax return").assertIsDisplayed()
    composeTestRule.onNodeWithTag("sync_google_accounts_button").performClick()
    assertEquals(true, syncedGoogleAccounts)
    composeTestRule.onNodeWithTag("open_google_tasks_button", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun `settings tab uses calendars header with combined account actions`() {
    val today = LocalDate.of(2026, 12, 13)
    var syncedGoogleAccounts = false

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = AppSection.SETTINGS,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            isGoogleTasksConnected = true,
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
          onSyncGoogleAccounts = { syncedGoogleAccounts = true },
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Calendars").assertIsDisplayed()
    composeTestRule.onNodeWithText("Calendars & Preferences").assertDoesNotExist()
    composeTestRule.onNodeWithText("Google Calendar").assertDoesNotExist()
    composeTestRule.onNodeWithTag("sync_google_accounts_button").performClick()
    assertEquals(true, syncedGoogleAccounts)
    composeTestRule.onNodeWithTag("open_google_calendar_button", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun `swiping week ticker horizontally snaps first visible day to top of agenda`() {
    val today = LocalDate.of(2026, 12, 13)
    var selectedDate by mutableStateOf(today)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = selectedDate,
            hasCalendarPermission = true,
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = {},
          onSelectDate = { selectedDate = it },
          onJumpToToday = { selectedDate = today },
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("week_strip").performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()

    // Swiping left advances a full week so selectedDate becomes the next week's first day
    assertEquals(today.plusDays(7), selectedDate)
    composeTestRule.onNodeWithTag("day_section_$selectedDate").assertIsDisplayed()
  }

  @Test
  fun `event rows show checkbox-sized circle and times inline with details`() {
    val today = LocalDate.of(2026, 12, 13)
    val startMillis = today.atTime(8, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val endMillis = today.atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val sampleEvent = CalendarEvent(
      id = 77L,
      calendarId = 1L,
      calendarName = "Family Calendar",
      title = "Morning Sync",
      description = "",
      location = "",
      startMillis = startMillis,
      endMillis = endMillis,
      allDay = false,
      colorInt = 0xFF1B5E7A.toInt(),
    )
    val sampleTask = TaskItem(
      id = 78L,
      title = "Check agenda",
      notes = "",
      dueDate = today,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 1L,
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            eventsByDate = mapOf(today to listOf(sampleEvent)),
            tasks = listOf(sampleTask),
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    val eventCircleBounds = composeTestRule
      .onNodeWithTag("event_indicator_77_single_day", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val taskCircleBounds = composeTestRule
      .onNodeWithTag("task_checkbox_icon_78", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val eventTitleBounds = composeTestRule
      .onNodeWithTag("event_title_77", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val taskTitleBounds = composeTestRule
      .onNodeWithTag("task_title_78", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()

    // Event indicator circle matches rendered task check circle diameter (20/24 of 22.dp ≈ 18.3.dp)
    // and shares the same horizontal center and title left edge
    val expectedVisibleTaskCircleDiameter =
      (taskCircleBounds.right.value - taskCircleBounds.left.value) * (20f / 24f)
    assertEquals(
      expectedVisibleTaskCircleDiameter,
      eventCircleBounds.right.value - eventCircleBounds.left.value,
      0.5f,
    )
    assertEquals(
      (taskCircleBounds.left.value + taskCircleBounds.right.value) / 2f,
      (eventCircleBounds.left.value + eventCircleBounds.right.value) / 2f,
      0.5f,
    )
    assertEquals(taskTitleBounds.left.value, eventTitleBounds.left.value, 0.5f)

    // Event time range and calendar name share the single details line below the title
    val timeBounds = composeTestRule
      .onNodeWithText("8:30 AM – 9:30 AM", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val calendarBounds = composeTestRule
      .onNodeWithText("Family Calendar", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    assertTrue(timeBounds.top.value >= eventTitleBounds.bottom.value - 0.5f)
    assertTrue(calendarBounds.left.value > timeBounds.right.value)
    assertEquals(timeBounds.top.value, calendarBounds.top.value, 1.5f)
  }

  @Test
  fun `current day starts at first position of week ticker even mid-week`() {
    // Dec 16, 2026 is a Wednesday
    val wednesday = LocalDate.of(2026, 12, 16)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = wednesday,
            selectedDate = wednesday,
            hasCalendarPermission = true,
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    val stripBounds = composeTestRule.onNodeWithTag("week_strip").getUnclippedBoundsInRoot()
    val todayBounds = composeTestRule.onNodeWithTag("week_day_$wednesday").getUnclippedBoundsInRoot()

    // Today (Wednesday Dec 16) sits at the leftmost position (6dp content padding from strip left),
    // with 7 days starting at today through Dec 22 and yesterday scrolled off to the left.
    assertEquals(stripBounds.left.value + 6f, todayBounds.left.value, 1.5f)
    val yesterdayBounds = composeTestRule
      .onNodeWithTag("week_day_${wednesday.minusDays(1)}")
      .getUnclippedBoundsInRoot()
    assertTrue(yesterdayBounds.right.value <= todayBounds.left.value + 0.5f)
    composeTestRule.onNodeWithTag("week_day_${wednesday.plusDays(6)}").assertIsDisplayed()
  }

  @Test
  fun `week and month overviews show overdue and neutral checkmark task indicators`() {
    val today = LocalDate.of(2026, 12, 14)
    val overdueDate = today.minusDays(2) // Dec 12
    val futureDate = today.plusDays(1)   // Dec 15

    val tasks = listOf(
      TaskItem(1L, "Overdue task", "", overdueDate, null, false, "My Tasks", 1L),
      TaskItem(2L, "Today task", "", today, null, false, "My Tasks", 2L),
      TaskItem(3L, "Tomorrow task", "", futureDate, null, false, "My Tasks", 3L),
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        var expanded by remember { mutableStateOf(false) }
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            isMonthExpanded = expanded,
            hasCalendarPermission = true,
            tasks = tasks,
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
          onToggleMonthExpanded = { expanded = !expanded },
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    // Week overview: today has 1 overdue checkmark + 1 neutral checkmark; futureDate has 1 neutral checkmark
    composeTestRule.onNodeWithTag("week_day_$today")
      .assertContentDescriptionContains("2 tasks, 1 overdue", substring = true)
    composeTestRule.onNodeWithTag("week_day_indicators_$today", useUnmergedTree = true)
      .assert(hasAnyDescendant(hasTestTag("task_checkmark_overdue_${today}_0")))
    composeTestRule.onNodeWithTag("week_day_indicators_$today", useUnmergedTree = true)
      .assert(hasAnyDescendant(hasTestTag("task_checkmark_neutral_${today}_1")))
    composeTestRule.onNodeWithTag("week_day_indicators_$futureDate", useUnmergedTree = true)
      .assert(hasAnyDescendant(hasTestTag("task_checkmark_neutral_${futureDate}_0")))

    // Expand to month overview and verify overdue & neutral checkmarks there too
    composeTestRule.onNodeWithTag("month_toggle_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("month_day_$today")
      .assertContentDescriptionContains("2 tasks, 1 overdue", substring = true)
    composeTestRule.onNodeWithTag("month_day_$overdueDate")
      .assertContentDescriptionContains("1 task, 1 overdue", substring = true)
    composeTestRule.onNodeWithTag("month_day_indicators_$overdueDate", useUnmergedTree = true)
      .assert(hasAnyDescendant(hasTestTag("task_checkmark_overdue_${overdueDate}_0")))
    composeTestRule.onNodeWithTag("month_day_indicators_$today", useUnmergedTree = true)
      .assert(hasAnyDescendant(hasTestTag("task_checkmark_overdue_${today}_0")))
    composeTestRule.onNodeWithTag("month_day_indicators_$today", useUnmergedTree = true)
      .assert(hasAnyDescendant(hasTestTag("task_checkmark_neutral_${today}_1")))
  }

  @Test
  fun `permission and sync prompts appear only on settings page`() {
    val today = LocalDate.of(2026, 12, 14)
    val taskWithContact = TaskItem(
      id = 5L,
      title = "Call Alex",
      notes = "",
      dueDate = today,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 5L,
      smartActions = listOf(SmartAction.OpenContact("contact_alex", "Alex", "Alex")),
    )
    var currentSection by mutableStateOf(AppSection.AGENDA)
    var calendarRequests = 0
    var contactsRequests = 0
    var googleTasksConnects = 0

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = currentSection,
            today = today,
            selectedDate = today,
            hasCalendarPermission = false,
            hasContactsPermission = false,
            isGoogleTasksConnected = false,
            tasks = listOf(taskWithContact),
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = { currentSection = it },
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = { calendarRequests++ },
          onRequestContactsPermission = { contactsRequests++ },
          onEditEventInGoogleCalendar = {},
          onConnectGoogleTasks = { googleTasksConnects++ },
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    // Agenda view shows no permission or Google Tasks connection prompts
    composeTestRule.onNodeWithTag("calendar_permission_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("google_tasks_sync_card").assertDoesNotExist()
    composeTestRule.onNodeWithText("Connect your device calendars").assertDoesNotExist()
    composeTestRule.onNodeWithText("Resolve task contact names").assertDoesNotExist()
    composeTestRule.onNodeWithText("Sync Google Tasks").assertDoesNotExist()

    // Tasks view shows no Google Tasks or permission prompts
    composeTestRule.onNodeWithTag("navigation_tasks").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("google_tasks_sync_card").assertDoesNotExist()
    composeTestRule.onNodeWithText("Sync Google Tasks").assertDoesNotExist()
    composeTestRule.onNodeWithText("Calendar (Read-only)").assertDoesNotExist()

    // Settings view displays Calendar, Google Tasks, and Contacts prompts
    composeTestRule.onNodeWithTag("navigation_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_calendar_permission_row").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_google_tasks_row").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_contacts_permission_row").assertIsDisplayed()

    composeTestRule.onNodeWithTag("settings_allow_calendar_button").performClick()
    composeTestRule.onNodeWithTag("settings_allow_contacts_button").performClick()
    composeTestRule.onNodeWithTag("connect_google_tasks_button").performClick()
    assertEquals(1, calendarRequests)
    assertEquals(1, contactsRequests)
    assertEquals(1, googleTasksConnects)
  }

  @Test
  fun `subtasks render inset below parent task with checkbox circle aligned to parent title`() {
    val today = LocalDate.of(2026, 12, 14)
    val parentTask = TaskItem(
      id = 200L,
      title = "Plan weekend trip",
      notes = "",
      dueDate = today,
      dueTime = null,
      isCompleted = false,
      listName = "Personal",
      createdAtMillis = 10L,
    )
    val childTask = TaskItem(
      id = 201L,
      title = "Book cabin",
      notes = "",
      dueDate = null,
      dueTime = null,
      isCompleted = false,
      listName = "Personal",
      createdAtMillis = 20L,
      parentTaskId = 200L,
    )
    var currentSection by mutableStateOf(AppSection.AGENDA)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = currentSection,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            tasks = listOf(parentTask, childTask),
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = { currentSection = it },
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    // In Agenda view, subtask appears inset under parent in Today (and NOT in Anytime Tasks)
    composeTestRule.onNodeWithText("Anytime Tasks").assertDoesNotExist()
    val agendaParentTitle = composeTestRule
      .onNodeWithTag("task_title_200", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val agendaSubtaskCheckboxIcon = composeTestRule
      .onNodeWithTag("task_checkbox_icon_201", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val agendaSubtaskTitle = composeTestRule
      .onNodeWithTag("task_title_201", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()

    assertTrue(agendaSubtaskTitle.top.value > agendaParentTitle.bottom.value)
    assertEquals(agendaParentTitle.left.value, agendaSubtaskCheckboxIcon.left.value, 1.0f)

    // In Tasks view, subtask also renders inset under parent with checkbox circle aligned to parent title
    composeTestRule.onNodeWithTag("navigation_tasks").performClick()
    composeTestRule.waitForIdle()
    val tasksParentTitle = composeTestRule
      .onNodeWithTag("task_title_200", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val tasksSubtaskCheckboxIcon = composeTestRule
      .onNodeWithTag("task_checkbox_icon_201", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val tasksSubtaskTitle = composeTestRule
      .onNodeWithTag("task_title_201", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()

    assertTrue(tasksSubtaskTitle.top.value > tasksParentTitle.bottom.value)
    assertEquals(tasksParentTitle.left.value, tasksSubtaskCheckboxIcon.left.value, 1.0f)
  }

  @Test
  fun `task editor adds subtasks and Room cascades parent deletion to subtasks`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = RoomTaskRepository(database.taskDao(), SmartActionExtractor(), database.googleTaskScheduleDao())
      val parentId = repo.upsertTask(
        TaskItem(
          id = 0L,
          title = "File taxes",
          notes = "",
          dueDate = LocalDate.of(2026, 12, 14),
          dueTime = null,
          isCompleted = false,
          listName = "My Tasks",
          createdAtMillis = 100L,
        )
      )
      repo.upsertTask(
        TaskItem(
          id = 0L,
          title = "Gather W2",
          notes = "",
          dueDate = null,
          dueTime = null,
          isCompleted = false,
          listName = "My Tasks",
          createdAtMillis = 101L,
          parentTaskId = parentId,
        )
      )

      val stored = repo.observeTasks().first()
      assertEquals(2, stored.size)
      assertEquals(parentId, stored.first { it.title == "Gather W2" }.parentTaskId)

      repo.deleteTask(parentId)
      assertTrue(repo.observeTasks().first().isEmpty())
    } finally {
      database.close()
    }

    var addedSubtaskTitle: String? = null
    val parent = TaskItem(
      id = 55L,
      title = "File taxes",
      notes = "",
      dueDate = LocalDate.of(2026, 12, 14),
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 100L,
    )
    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        ScheduleEditorBottomSheet(
          initialMode = CreationMode.TASK,
          isCreatingNew = false,
          selectedDate = LocalDate.of(2026, 12, 14),
          task = parent,
          smartActionExtractor = SmartActionExtractor(),
          onDismiss = {},
          onSaveTask = { _, _, _, _, _, _, _ -> },
          onSaveNewTaskWithSubtasks = { _, _, _, _, _, _, _ -> },
          subtasks = emptyList(),
          onAddSubtask = { _, title -> addedSubtaskTitle = title },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("subtask_input").performTextInput("Download 1099")
    composeTestRule.onNodeWithTag("add_subtask_button").performClick()
    assertEquals("Download 1099", addedSubtaskTitle)
  }

  @Test
  fun `Google Task due times persist by list and task identity`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = RoomTaskRepository(
        database.taskDao(),
        SmartActionExtractor(),
        database.googleTaskScheduleDao(),
      )
      val dueTime = LocalTime.of(9, 15)

      repo.saveGoogleTaskDueTime("list_work", "task_1", dueTime)
      repo.saveGoogleTaskDueTime("list_personal", "task_1", LocalTime.of(10, 30))

      val savedTimes = repo.observeGoogleTaskDueTimes().first()
      assertEquals(dueTime, savedTimes["list_work" to "task_1"])
      assertEquals(LocalTime.of(10, 30), savedTimes["list_personal" to "task_1"])

      repo.saveGoogleTaskDueTime("list_work", "task_1", null)
      assertTrue(repo.observeGoogleTaskDueTimes().first().keys.none { it.first == "list_work" })
    } finally {
      database.close()
    }
  }

  @Test
  fun `schedule editor modal excludes removed fields and subscribed calendars, aligns left, and uses Google Tasks style picker`() {
    val calendars = listOf(
      CalendarAccountInfo(
        id = 1L,
        displayName = "Holidays",
        accountName = "user@gmail.com",
        colorInt = 0xFF0B8043.toInt(),
        googleCalendarId = "en.usa#holiday@group.v.calendar.google.com",
        isPrimary = false,
        canEdit = false,
      ),
      CalendarAccountInfo(
        id = 2L,
        displayName = "Work",
        accountName = "user@work.com",
        colorInt = 0xFF7986CB.toInt(),
        googleCalendarId = "work@group.calendar.google.com",
        isPrimary = false,
        canEdit = true,
      ),
      CalendarAccountInfo(
        id = 3L,
        displayName = "My calendar",
        accountName = "user@gmail.com",
        colorInt = 0xFF039BE5.toInt(),
        googleCalendarId = "primary",
        isPrimary = true,
        canEdit = true,
      ),
    )
    // Ordered just like TasksScreen (custom order: Shopping first, then My Tasks)
    val taskLists = listOf(
      TaskListInfo(id = "gt_shop", name = "Shopping"),
      TaskListInfo(id = "gt_default", name = "My Tasks"),
    )
    val refDate = LocalDate.of(2026, 12, 16)
    var createdCalendar: CalendarAccountInfo? = null
    var createdEvent: CalendarEvent? = null
    var savedTaskListName: String? = null

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        ScheduleEditorBottomSheet(
          initialMode = CreationMode.EVENT,
          isCreatingNew = true,
          selectedDate = refDate,
          calendars = calendars,
          taskLists = taskLists,
          hasCalendarPermission = true,
          smartActionExtractor = SmartActionExtractor(),
          onDismiss = {},
          onCreateEvent = { cal, event ->
            createdCalendar = cal
            createdEvent = event
          },
          onSaveTask = { _, _, _, _, _, listName, _ ->
            savedTaskListName = listName
          },
          onSaveNewTaskWithSubtasks = { _, _, _, _, _, _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    // Event and Task modes exist; Birthday mode is removed
    composeTestRule.onNodeWithTag("editor_type_event").assertIsDisplayed()
    composeTestRule.onNodeWithTag("editor_type_task").assertIsDisplayed()
    composeTestRule.onNodeWithTag("editor_type_birthday").assertDoesNotExist()

    // Timezone, color override, visibility, and busy/free rows are removed
    composeTestRule.onNodeWithTag("editor_timezone_row").assertDoesNotExist()
    composeTestRule.onNodeWithTag("editor_color_row").assertDoesNotExist()
    composeTestRule.onNodeWithTag("editor_visibility_row").assertDoesNotExist()
    composeTestRule.onNodeWithTag("editor_availability_row").assertDoesNotExist()

    // Subscribed calendar (id = 1) is excluded; API primary calendar (id = 3) is first in dropdown
    val calendarDropdown = composeTestRule.onNodeWithTag("editor_calendar_dropdown")
    calendarDropdown.assertIsDisplayed()
    val titleBounds = composeTestRule.onNodeWithTag("task_editor_title_input").getUnclippedBoundsInRoot()
    val dropdownBounds = calendarDropdown.getUnclippedBoundsInRoot()
    val typeRowBounds = composeTestRule.onNodeWithTag("editor_type_row").getUnclippedBoundsInRoot()
    assertEquals(titleBounds.left.value, dropdownBounds.left.value, 2f)
    assertTrue("Event/Task switcher should sit to the right of the dropdown", typeRowBounds.left.value >= dropdownBounds.right.value - 1f)
    assertEquals(
      (dropdownBounds.top.value + dropdownBounds.bottom.value) / 2f,
      (typeRowBounds.top.value + typeRowBounds.bottom.value) / 2f,
      4f,
    )

    calendarDropdown.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("editor_calendar_option_1").assertDoesNotExist()
    val primaryOptionBounds = composeTestRule.onNodeWithTag("editor_calendar_option_3").getUnclippedBoundsInRoot()
    val workOptionBounds = composeTestRule.onNodeWithTag("editor_calendar_option_2").getUnclippedBoundsInRoot()
    assertTrue("Primary calendar should be the first option", primaryOptionBounds.top.value < workOptionBounds.top.value)
    composeTestRule.onNodeWithTag("editor_calendar_option_3").performClick()
    composeTestRule.waitForIdle()

    // Add location appears before Add people
    val locationBounds = composeTestRule.onNodeWithTag("event_editor_location_input").performScrollTo().getUnclippedBoundsInRoot()
    val peopleBounds = composeTestRule.onNodeWithTag("editor_add_people_row").performScrollTo().getUnclippedBoundsInRoot()
    assertTrue("Add location should appear before Add people", locationBounds.bottom.value <= peopleBounds.top.value + 1f)

    // Switch to Task mode and verify flush-left Google Tasks style list selector on the same line as switcher
    composeTestRule.onNodeWithTag("editor_type_task").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("editor_calendar_dropdown").assertDoesNotExist()
    val taskListSelector = composeTestRule.onNodeWithTag("task_editor_list_selector")
    taskListSelector.assertIsDisplayed()
    val taskListBounds = taskListSelector.getUnclippedBoundsInRoot()
    val taskModeTypeRowBounds = composeTestRule.onNodeWithTag("editor_type_row").getUnclippedBoundsInRoot()
    assertEquals(titleBounds.left.value, taskListBounds.left.value, 2f)
    assertTrue(
      "Event/Task switcher should sit to the right of task list dropdown",
      taskModeTypeRowBounds.left.value >= taskListBounds.right.value - 1f,
    )
    assertEquals(
      (taskListBounds.top.value + taskListBounds.bottom.value) / 2f,
      (taskModeTypeRowBounds.top.value + taskModeTypeRowBounds.bottom.value) / 2f,
      4f,
    )

    taskListSelector.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_list_picker_sheet").assertDoesNotExist()
    val shoppingBounds = composeTestRule.onNodeWithTag("task_list_option_Shopping").getUnclippedBoundsInRoot()
    val myTasksBounds = composeTestRule.onNodeWithTag("task_list_option_My Tasks").getUnclippedBoundsInRoot()
    assertTrue("Dropdown options should follow Tasks screen order", shoppingBounds.top.value < myTasksBounds.top.value)

    composeTestRule.onNodeWithTag("task_list_option_My Tasks").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_editor_title_input").performTextInput("Buy milk")
    composeTestRule.onNodeWithTag("task_save_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("My Tasks", savedTaskListName)

    // Switch back to Event mode and save using default primary calendar
    composeTestRule.onNodeWithTag("editor_type_event").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("event_editor_location_input").performScrollTo().performTextInput("Room 4A")
    composeTestRule.onNodeWithTag("event_save_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals("My calendar", createdCalendar?.displayName)
    assertEquals("Buy milk", createdEvent?.title)
    assertEquals("Room 4A", createdEvent?.location)
  }

  @Test
  fun `editing event allows moving it to another editable calendar`() {
    val refDate = LocalDate.of(2026, 12, 16)
    val work = CalendarAccountInfo(
      id = 2L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0xFF7986CB.toInt(),
      googleCalendarId = "work@example.com",
      canEdit = true,
    )
    val personal = CalendarAccountInfo(
      id = 3L,
      displayName = "Personal",
      accountName = "Google Calendar",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "personal@example.com",
      canEdit = true,
    )
    val event = CalendarEvent(
      id = 5L,
      calendarId = work.id,
      calendarName = work.displayName,
      title = "Sync",
      description = "",
      location = "",
      startMillis = refDate.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      endMillis = refDate.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      allDay = false,
      colorInt = work.colorInt,
      googleCalendarId = work.googleCalendarId,
      googleEventId = "g-5",
    )
    var savedFrom: CalendarEvent? = null
    var savedTo: CalendarEvent? = null

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        ScheduleEditorBottomSheet(
          initialMode = CreationMode.EVENT,
          isCreatingNew = false,
          selectedDate = refDate,
          event = event,
          calendars = listOf(work, personal),
          smartActionExtractor = SmartActionExtractor(),
          onDismiss = {},
          onSaveEvent = { old, new ->
            savedFrom = old
            savedTo = new
          },
          onSaveTask = { _, _, _, _, _, _, _ -> },
          onSaveNewTaskWithSubtasks = { _, _, _, _, _, _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("editor_calendar_dropdown").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("editor_calendar_option_3").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("event_save_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(event, savedFrom)
    assertEquals(3L, savedTo?.calendarId)
    assertEquals("Personal", savedTo?.calendarName)
    assertEquals("personal@example.com", savedTo?.googleCalendarId)
    assertEquals("g-5", savedTo?.googleEventId)
  }

  @Test
  fun `subscribed calendar events open read-only and settings offers default calendar fallback only when API lacks primary`() {
    val today = LocalDate.of(2026, 12, 16)
    val subscribedCal = CalendarAccountInfo(
      id = 10L,
      displayName = "US Holidays",
      accountName = "Google Calendar",
      colorInt = 0xFF0B8043.toInt(),
      googleCalendarId = "en.usa#holiday@group.v.calendar.google.com",
      isPrimary = false,
      canEdit = false,
    )
    val workCal = CalendarAccountInfo(
      id = 20L,
      displayName = "Work",
      accountName = "Google Calendar",
      colorInt = 0xFF7986CB.toInt(),
      googleCalendarId = "work@group.calendar.google.com",
      isPrimary = false,
      canEdit = true,
    )
    val personalCal = CalendarAccountInfo(
      id = 30L,
      displayName = "Personal",
      accountName = "Google Calendar",
      colorInt = 0xFF039BE5.toInt(),
      googleCalendarId = "personal@group.calendar.google.com",
      isPrimary = false,
      canEdit = true,
    )
    val holidayEvent = CalendarEvent(
      id = 999L,
      calendarId = 10L,
      calendarName = "US Holidays",
      title = "Holiday",
      description = "",
      location = "",
      startMillis = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      endMillis = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
      allDay = true,
      colorInt = 0xFF0B8043.toInt(),
      googleCalendarId = subscribedCal.googleCalendarId,
      googleEventId = "holiday_1",
    )

    var hasPrimary by mutableStateOf(false)
    var defaultCalendarId by mutableStateOf<Long?>(null)
    var editingEvent by mutableStateOf<CalendarEvent?>(holidayEvent)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        val cals = listOf(
          subscribedCal,
          workCal,
          personalCal.copy(isPrimary = hasPrimary),
        )
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = AppSection.SETTINGS,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            calendars = cals,
            editingEvent = editingEvent,
            preferences = UserPreferences(defaultCalendarId = defaultCalendarId),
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onCloseEditor = { editingEvent = null },
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
          onSetDefaultCalendarId = { defaultCalendarId = it },
        )
      }
    }

    composeTestRule.waitForIdle()
    // Subscribed calendar event is read-only: no Save or Delete button
    composeTestRule.onNodeWithTag("editor_subscribed_readonly_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("event_save_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("event_delete_button").assertDoesNotExist()

    // Dismiss modal and pick fallback default calendar in Settings
    composeTestRule.onNodeWithTag("editor_close_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("default_calendar_dropdown").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("default_calendar_option_10").assertDoesNotExist()
    composeTestRule.onNodeWithTag("default_calendar_option_30").performClick()
    composeTestRule.waitForIdle()
    assertEquals(30L, defaultCalendarId)

    // When API reports a primary calendar, the fallback setting is hidden
    hasPrimary = true
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("default_calendar_dropdown").assertDoesNotExist()
  }

  @Test
  fun `tasks show recurrence and due day and time in both agenda and task views`() {
    val today = LocalDate.of(2026, 12, 14)
    val recurringTask = TaskItem(
      id = 301L,
      title = "Water plants",
      notes = "",
      dueDate = today.plusDays(1),
      dueTime = LocalTime.of(8, 30),
      isCompleted = false,
      listName = "Home",
      createdAtMillis = 100L,
      recurrenceRule = "RRULE:FREQ=WEEKLY",
    )
    var currentSection by mutableStateOf(AppSection.AGENDA)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = currentSection,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            tasks = listOf(recurringTask),
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = { currentSection = it },
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    // Agenda view shows due day/time + recurring indicator
    composeTestRule.onNodeWithTag("task_due_301", useUnmergedTree = true)
      .assert(androidx.compose.ui.test.hasText("8:30 AM"))
    composeTestRule.onNodeWithTag("task_recurring_301", useUnmergedTree = true)
      .assertIsDisplayed()
      .assert(hasAnyDescendant(androidx.compose.ui.test.hasText("Weekly")))

    // Tasks view also shows due day/time + recurring indicator
    composeTestRule.onNodeWithTag("navigation_tasks").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_due_301", useUnmergedTree = true)
      .assert(androidx.compose.ui.test.hasText("8:30 AM"))
    composeTestRule.onNodeWithTag("task_recurring_301", useUnmergedTree = true)
      .assertIsDisplayed()
      .assert(hasAnyDescendant(androidx.compose.ui.test.hasText("Weekly")))
  }

  @Test
  fun `settings event filters have one-line text field and calendar dropdown and filter events by calendar`() {
    val today = LocalDate.of(2026, 12, 14)
    val startMillis = today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val endMillis = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val calendars = listOf(
      CalendarAccountInfo(1L, "Personal", "p@gmail.com", 0xFF2E7D32.toInt()),
      CalendarAccountInfo(2L, "Work", "w@corp.com", 0xFF1B5E7A.toInt()),
    )
    val workHoldEvent = CalendarEvent(
      id = 501L,
      calendarId = 2L,
      calendarName = "Work",
      title = "Lunch Hold",
      description = "",
      location = "",
      startMillis = startMillis,
      endMillis = endMillis,
      allDay = false,
      colorInt = 0xFF1B5E7A.toInt(),
    )
    val personalHoldEvent = workHoldEvent.copy(
      id = 502L,
      calendarId = 1L,
      calendarName = "Personal",
      title = "Personal Hold",
    )
    val allEvents = listOf(workHoldEvent, personalHoldEvent)

    var currentSection by mutableStateOf(AppSection.SETTINGS)
    var filters by mutableStateOf<List<CalendarEventFilter>>(emptyList())
    var nextFilterNumber = 1

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        val visibleEvents = allEvents.filterNot { shouldIgnoreCalendarEvent(it, filters) }
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = currentSection,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            calendars = calendars,
            eventsByDate = if (visibleEvents.isEmpty()) emptyMap() else mapOf(today to visibleEvents),
            preferences = UserPreferences(eventFilters = filters),
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = { currentSection = it },
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
          onAddCalendarEventFilter = { calendarId, text ->
            val id = "filter_${nextFilterNumber++}"
            filters = filters + CalendarEventFilter(id = id, calendarId = calendarId, text = text)
          },
          onUpdateCalendarEventFilter = { id, calendarId, text ->
            filters = filters.map {
              if (it.id == id) it.copy(calendarId = calendarId, text = text) else it
            }
          },
          onRemoveCalendarEventFilter = { id ->
            filters = filters.filterNot { it.id == id }
          },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("add_event_filter_button").performClick()
    composeTestRule.waitForIdle()

    val inputNode = composeTestRule.onNodeWithTag("event_filter_input_filter_1")
    val dropdownNode = composeTestRule.onNodeWithTag("event_filter_calendar_dropdown_filter_1")
    inputNode.assertIsDisplayed()
    dropdownNode.assertIsDisplayed()

    // Text field and calendar dropdown sit on the same horizontal line
    val inputBounds = inputNode.getUnclippedBoundsInRoot()
    val dropdownBounds = dropdownNode.getUnclippedBoundsInRoot()
    assertTrue(dropdownBounds.left.value > inputBounds.right.value)
    assertEquals(inputBounds.top.value, dropdownBounds.top.value, 6f)

    // Type filter text and choose "Work" calendar in the dropdown
    inputNode.performTextInput("Hold")
    composeTestRule.waitForIdle()
    val textLayouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
    inputNode.fetchSemanticsNode()
      .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
      .action?.invoke(textLayouts)
    assertTrue("Event filter input should lay out typed text without clipping", textLayouts.isNotEmpty() && !textLayouts.first().didOverflowHeight)

    dropdownNode.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("event_filter_calendar_option_filter_1_2").performClick()
    composeTestRule.waitForIdle()

    // Switch to Agenda: Work "Lunch Hold" is ignored, Personal "Personal Hold" remains visible
    composeTestRule.onNodeWithTag("navigation_agenda").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Lunch Hold").assertDoesNotExist()
    composeTestRule.onNodeWithText("Personal Hold").assertIsDisplayed()

    // Return to Settings and remove the filter; Work "Lunch Hold" is visible again
    composeTestRule.onNodeWithTag("navigation_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("remove_event_filter_filter_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("event_filter_row_filter_1").assertDoesNotExist()

    composeTestRule.onNodeWithTag("navigation_agenda").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Lunch Hold").assertIsDisplayed()
  }

  @Test
  fun `multi-day and all-day events show starts at, all day, and ends at in details line`() {
    val zone = ZoneId.systemDefault()
    val day1 = LocalDate.of(2026, 12, 14)
    val day2 = day1.plusDays(1)
    val day3 = day1.plusDays(2)

    val multiDayEvent = CalendarEvent(
      id = 901L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Team Offsite",
      description = "",
      location = "Mountain Lodge",
      startMillis = day1.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
      endMillis = day3.atTime(17, 0).atZone(zone).toInstant().toEpochMilli(),
      allDay = false,
      colorInt = 0xFF1B5E7A.toInt(),
    )
    val allDayEvent = CalendarEvent(
      id = 902L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Company Holiday",
      description = "",
      location = "",
      startMillis = day1.atStartOfDay(zone).toInstant().toEpochMilli(),
      endMillis = day2.atStartOfDay(zone).toInstant().toEpochMilli(),
      allDay = true,
      colorInt = 0xFF1B5E7A.toInt(),
    )

    assertEquals(MultiDayPosition.FIRST_DAY, multiDayEvent.multiDayPositionOn(day1, zone))
    assertEquals(MultiDayPosition.MIDDLE_DAY, multiDayEvent.multiDayPositionOn(day2, zone))
    assertEquals(MultiDayPosition.LAST_DAY, multiDayEvent.multiDayPositionOn(day3, zone))
    assertEquals(LocalTime.MIN, multiDayEvent.agendaSortTimeOn(day2, zone))
    assertEquals(LocalTime.of(17, 0), multiDayEvent.agendaSortTimeOn(day3, zone))
    assertEquals("Starts at 9:00 AM", formatEventTimeSummary(multiDayEvent, day1, false, zone))
    assertEquals("All day", formatEventTimeSummary(multiDayEvent, day2, false, zone))
    assertEquals("Ends at 5:00 PM", formatEventTimeSummary(multiDayEvent, day3, false, zone))
    assertEquals("All day", formatEventTimeSummary(allDayEvent, day1, false, zone))

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = day1,
            selectedDate = day1,
            hasCalendarPermission = true,
            eventsByDate = mapOf(
              day1 to listOf(allDayEvent, multiDayEvent),
              day2 to listOf(multiDayEvent),
              day3 to listOf(multiDayEvent),
            ),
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Starts at 9:00 AM", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("Ends at 5:00 PM", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("event_time_902", useUnmergedTree = true)
      .assert(androidx.compose.ui.test.hasText("All day"))
  }

  @Test
  fun `task details always render due date and notes on a single horizontal line`() {
    val today = LocalDate.of(2026, 12, 14)
    val taskWithNotes = TaskItem(
      id = 701L,
      title = "Call Liberty Mutual",
      notes = "1-800-290-8206\nAsk about policy",
      dueDate = today,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 10L,
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            tasks = listOf(taskWithNotes),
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    val dueBounds = composeTestRule.onNodeWithTag("task_due_701", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
    val notesBounds = composeTestRule.onNodeWithTag("task_notes_701", useUnmergedTree = true)
      .getUnclippedBoundsInRoot()

    assertTrue(notesBounds.left.value > dueBounds.right.value)
    assertEquals(dueBounds.top.value, notesBounds.top.value, 1.5f)
  }

  @Test
  fun `task editor hides structured metadata json and task details show daily streak badge`() {
    val today = LocalDate.of(2026, 12, 14)
    val rawNotes = com.example.domain.model.TaskNotesCodec.compose(
      userNotes = "Read 20 pages",
      metadata = com.example.domain.model.TaskNotesMetadata(
        dueTime = LocalTime.of(20, 0),
        recurrenceRule = "Daily",
        lastCompletedDate = today,
        streakCount = 5,
      ),
    )
    val parsed = com.example.domain.model.TaskNotesCodec.parse(rawNotes)
    val streakTask = TaskItem(
      id = 801L,
      title = "Evening reading",
      notes = rawNotes,
      dueDate = today,
      dueTime = parsed.metadata.dueTime,
      isCompleted = false,
      listName = "Personal",
      createdAtMillis = 1L,
      recurrenceRule = parsed.metadata.recurrenceRule,
      lastCompletedDate = parsed.metadata.lastCompletedDate,
      streakCount = parsed.metadata.streakCount,
      remoteTaskId = "gt_801",
      remoteListId = "list_personal",
    )
    var editedTask: TaskItem? by mutableStateOf(null)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            tasks = listOf(streakTask),
            editingTask = editedTask,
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = { editedTask = it },
          onCloseEditor = { editedTask = null },
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    // Streak badge replaces the repeat icon + Daily label with the mode_heat icon + streak
    composeTestRule.onNodeWithTag("task_recurring_801", useUnmergedTree = true)
      .assertIsDisplayed()
      .assert(hasAnyDescendant(androidx.compose.ui.test.hasContentDescription("Daily streak")))
    composeTestRule.onNodeWithTag("task_streak_801", useUnmergedTree = true)
      .assertIsDisplayed()
      .assert(hasText("5"))
    composeTestRule.onNodeWithText("Daily", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("🔥", substring = true, useUnmergedTree = true).assertDoesNotExist()

    // Clicking even a Google Task opens the in-app TaskEditorBottomSheet without showing raw metadata JSON
    composeTestRule.onNodeWithTag("task_row_801").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_editor_notes_input")
      .assertIsDisplayed()
      .assert(hasText("Read 20 pages"))
    composeTestRule.onNodeWithText("Completed: 2026-12-14", substring = true).assertDoesNotExist()
  }

  @Test
  fun `tasks screen supports new task list modal, collapsing cards, and renaming task lists`() {
    val today = LocalDate.of(2026, 12, 14)
    var tasks by mutableStateOf(
      listOf(
        TaskItem(
          id = 11L,
          title = "Quarterly report",
          notes = "",
          dueDate = null,
          dueTime = null,
          isCompleted = false,
          listName = "Work",
          createdAtMillis = 1L,
        ),
      ),
    )
    var collapsedKeys by mutableStateOf(emptySet<String>())
    var lists by mutableStateOf(
      listOf(
        TaskListInfo(id = "work", name = "Work"),
        TaskListInfo(id = "personal", name = "Personal"),
      )
    )
    var isCreateOpen by mutableStateOf(false)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = AppSection.TASKS,
            today = today,
            selectedDate = today,
            tasks = tasks,
            taskLists = lists,
            isCreateTaskListOpen = isCreateOpen,
            preferences = UserPreferences(collapsedTaskLists = collapsedKeys),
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
          onOpenCreateTaskList = { isCreateOpen = true },
          onCloseCreateTaskList = { isCreateOpen = false },
          onCreateTaskList = { name ->
            lists = lists + TaskListInfo(name = name)
            isCreateOpen = false
          },
          onRenameTaskList = { taskList, name ->
            lists = lists.map { existing ->
              if (existing.stableKey == taskList.stableKey) existing.copy(name = name) else existing
            }
            tasks = tasks.map { task ->
              if (task.listName.equals(taskList.name, ignoreCase = true)) task.copy(listName = name) else task
            }
          },
          onToggleTaskListCollapsed = { key ->
            collapsedKeys = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
          },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_row_11").assertIsDisplayed()

    // Collapse Work list hides its tasks
    composeTestRule.onNodeWithTag("toggle_collapse_list_Work").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_row_11").assertDoesNotExist()

    // Expand Work list again
    composeTestRule.onNodeWithTag("toggle_collapse_list_Work").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_row_11").assertIsDisplayed()

    // Rename Personal list from its header action
    composeTestRule.onNodeWithTag("rename_task_list_Personal").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("rename_task_list_name_input").performTextClearance()
    composeTestRule.onNodeWithTag("rename_task_list_name_input").performTextInput("Personal Projects")
    composeTestRule.onNodeWithTag("rename_task_list_confirm_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_list_card_Personal Projects").assertIsDisplayed()
    composeTestRule.onNodeWithTag("task_list_card_Personal").assertDoesNotExist()

    // Open New Task List bottom sheet and create a list
    composeTestRule.onNodeWithTag("new_task_list_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("new_task_list_name_input").performTextInput("Errands")
    composeTestRule.onNodeWithTag("create_task_list_confirm_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_list_card_Errands").assertIsDisplayed()
  }

  @Test
  fun `agenda stream restores divider lines between scheduled items`() {
    val today = LocalDate.of(2026, 12, 14)
    val tasks = listOf(
      TaskItem(1L, "First task", "", today, LocalTime.of(9, 0), false, "My Tasks", 1L),
      TaskItem(2L, "Second task", "", today, LocalTime.of(10, 0), false, "My Tasks", 2L),
      TaskItem(3L, "Anytime 1", "", null, null, false, "My Tasks", 3L),
      TaskItem(4L, "Anytime 2", "", null, null, false, "My Tasks", 4L),
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            tasks = tasks,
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("agenda_divider_${today}_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("anytime_divider_1").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "w1280dp-h800dp")
  fun `larger screen displays fixed mobile sidebar alongside full month calendar`() {
    val today = LocalDate.of(2026, 12, 14)
    val startMillis = today.atTime(14, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val endMillis = today.atTime(15, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val event = CalendarEvent(
      id = 500L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Design Review",
      description = "",
      location = "",
      startMillis = startMillis,
      endMillis = endMillis,
      allDay = false,
      colorInt = 0xFF1B5E7A.toInt(),
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    val sidebarBounds = composeTestRule.onNodeWithTag("sidebar_pane").getUnclippedBoundsInRoot()
    val fullCalendarBounds = composeTestRule.onNodeWithTag("full_month_calendar").getUnclippedBoundsInRoot()

    assertTrue(
      "Full month calendar should sit to the right of the fixed sidebar",
      fullCalendarBounds.left.value >= sidebarBounds.right.value - 1f,
    )
    composeTestRule.onNodeWithTag("navigation_capsule").assertIsDisplayed()
    composeTestRule.onNodeWithTag("desktop_search_field").assertDoesNotExist()
    composeTestRule.onNodeWithTag("large_calendar_month_title").assertDoesNotExist()
    composeTestRule.onNodeWithTag("large_calendar_today_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("large_calendar_prev_month").assertDoesNotExist()
    composeTestRule.onNodeWithTag("large_calendar_next_month").assertDoesNotExist()
    composeTestRule.onNodeWithTag("large_calendar_event_${today}_500", useUnmergedTree = true)
      .assertIsDisplayed()

    val todayCellModifiers = composeTestRule
      .onNodeWithTag("large_calendar_day_$today")
      .fetchSemanticsNode()
      .layoutInfo
      .getModifierInfo()
    assertFalse(
      "Current day cell in large-screen calendar should not have a border modifier",
      todayCellModifiers.any { info ->
        info.modifier.toString().contains("Border", ignoreCase = true) ||
          info.modifier::class.java.simpleName.contains("Border", ignoreCase = true)
      },
    )
  }

  @Test
  @Config(qualifiers = "w800dp-h915dp")
  fun `screen narrower than 1200dp uses agenda layout instead of full month calendar`() {
    val today = LocalDate.of(2026, 12, 14)

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("full_month_calendar").assertDoesNotExist()
    composeTestRule.onNodeWithTag("week_strip").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "w1280dp-h800dp")
  fun `large month calendar day lists all items for vertical scrolling`() {
    val today = LocalDate.of(2026, 12, 14)
    val zone = ZoneId.systemDefault()
    val events = (1..8).map { idx ->
      CalendarEvent(
        id = 600L + idx,
        calendarId = 1L,
        calendarName = "Work",
        title = "Event $idx",
        description = "",
        location = "",
        startMillis = today.atTime(8 + idx, 0).atZone(zone).toInstant().toEpochMilli(),
        endMillis = today.atTime(9 + idx, 0).atZone(zone).toInstant().toEpochMilli(),
        allDay = false,
        colorInt = 0xFF1B5E7A.toInt(),
      )
    }

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            eventsByDate = mapOf(today to events),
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
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("large_calendar_day_items_$today", useUnmergedTree = true)
      .assertExists()
    events.forEach { event ->
      composeTestRule.onNodeWithTag("large_calendar_event_${today}_${event.id}", useUnmergedTree = true)
        .assertExists()
    }
  }

  @Test
  fun `schedule editor modal supports date, time, repeat, and all-day switch for tasks`() {
    var savedDueDate: LocalDate? = null
    var savedDueTime: LocalTime? = null
    var savedRecurrence: String? = null
    val selectedDate = LocalDate.of(2026, 12, 16)
    val task = TaskItem(
      id = 77L,
      title = "Plan sprint",
      notes = "",
      dueDate = null,
      dueTime = null,
      isCompleted = false,
      listName = "Work",
      createdAtMillis = 100L,
    )

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        ScheduleEditorBottomSheet(
          initialMode = CreationMode.TASK,
          isCreatingNew = false,
          selectedDate = selectedDate,
          task = task,
          taskLists = listOf(TaskListInfo(id = "work", name = "Work")),
          smartActionExtractor = SmartActionExtractor(),
          onDismiss = {},
          onSaveTask = { _, _, _, dueDate, dueTime, _, recurrence ->
            savedDueDate = dueDate
            savedDueTime = dueTime
            savedRecurrence = recurrence
          },
          onSaveNewTaskWithSubtasks = { _, _, _, _, _, _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    // Edit view hides the Event/Task switcher completely
    composeTestRule.onNodeWithTag("editor_type_row").assertDoesNotExist()
    composeTestRule.onNodeWithTag("editor_type_event").assertDoesNotExist()
    composeTestRule.onNodeWithTag("editor_type_task").assertDoesNotExist()
    composeTestRule.onNodeWithTag("editor_type_subtask").assertDoesNotExist()

    // Initially an existing task with null dueTime starts with All-day ON
    composeTestRule.onNodeWithTag("editor_all_day_switch").performClick()
    composeTestRule.waitForIdle()

    val startDateButton = composeTestRule.onNodeWithTag("editor_start_date_button")
    val startTimeButton = composeTestRule.onNodeWithTag("editor_start_time_button")
    val repeatRow = composeTestRule.onNodeWithTag("editor_repeat_row")

    startDateButton.assertIsDisplayed()
    startTimeButton.assertIsDisplayed()
    repeatRow.assertIsDisplayed()

    val dateBounds = startDateButton.getUnclippedBoundsInRoot()
    val timeBounds = startTimeButton.getUnclippedBoundsInRoot()
    assertEquals(dateBounds.top.value, timeBounds.top.value, 2f)
    assertTrue("Start time should sit to the right of Start date", timeBounds.left.value > dateBounds.right.value)

    // Pick date via DatePickerDialog
    startDateButton.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("editor_date_picker_confirm").performClick()
    composeTestRule.waitForIdle()

    // Pick Weekly via Repeat dialog
    repeatRow.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("editor_repeat_weekly").performClick()
    composeTestRule.waitForIdle()

    // Pick Start time via TimePicker dialog
    startTimeButton.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("editor_time_picker_confirm").performClick()
    composeTestRule.waitForIdle()

    // Save and verify all three values
    composeTestRule.onNodeWithTag("task_save_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(selectedDate, savedDueDate)
    assertEquals(LocalTime.of(9, 0), savedDueTime)
    assertEquals("Weekly", savedRecurrence)

    // Toggling All-day back ON clears saved dueTime
    composeTestRule.onNodeWithTag("editor_all_day_switch").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("task_save_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(null, savedDueTime)
  }

  @Test
  fun `display settings includes use original calendar colors toggle and propagates preference`() {
    val today = LocalDate.of(2026, 12, 14)
    val peacockInt = 0xFF039BE5.toInt()
    var useOriginalColors by mutableStateOf(false)
    var resolvedInDarkTheme: androidx.compose.ui.graphics.Color? = null

    composeTestRule.setContent {
      CadenceTheme(darkTheme = true, dynamicColor = false) {
        androidx.compose.foundation.layout.Box {
          CadenceRootScreen(
            uiState = AgendaUiState(
              currentSection = AppSection.SETTINGS,
              today = today,
              selectedDate = today,
              preferences = UserPreferences(useOriginalCalendarColors = useOriginalColors),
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
            onExecuteSmartAction = {},
            onToggleTaskCompleted = {},
            onOpenTaskEditor = {},
            onDeleteTask = {},
            onToggleCalendarVisibility = {},
            onSetShowCompletedTasks = {},
            onSetUse24HourFormat = {},
            onSetShowWeekNumbers = {},
            onSetUseOriginalCalendarColors = { useOriginalColors = it },
          )

          androidx.compose.runtime.CompositionLocalProvider(
            com.example.ui.theme.LocalUseOriginalCalendarColors provides useOriginalColors,
          ) {
            resolvedInDarkTheme = com.example.ui.theme.rememberEventAccentColor(peacockInt)
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    val adaptedColor = resolvedInDarkTheme
    assertTrue(
      "Dark theme should adapt calendar colors by default",
      adaptedColor != null && adaptedColor != androidx.compose.ui.graphics.Color(peacockInt),
    )

    composeTestRule.onNodeWithTag("settings_screen").performTouchInput { swipeUp() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("use_original_calendar_colors_switch")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    composeTestRule.waitForIdle()

    assertTrue(useOriginalColors)
    assertEquals(androidx.compose.ui.graphics.Color(peacockInt), resolvedInDarkTheme)
  }

  @Test
  fun `cancelled events render with strikethrough like completed tasks and settings creates new calendar`() {
    val today = LocalDate.of(2026, 12, 16)
    val startMillis = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val endMillis = today.atTime(11, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val cancelledEvent = CalendarEvent(
      id = 888L,
      calendarId = 1L,
      calendarName = "Work",
      title = "Cancelled Sync",
      description = "",
      location = "",
      startMillis = startMillis,
      endMillis = endMillis,
      allDay = false,
      colorInt = 0xFF039BE5.toInt(),
      isCancelled = true,
    )
    var currentSection by mutableStateOf(AppSection.AGENDA)
    var isCreateCalendarOpen by mutableStateOf(false)
    var createdCalendarName: String? = null

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        CadenceRootScreen(
          uiState = AgendaUiState(
            currentSection = currentSection,
            today = today,
            selectedDate = today,
            hasCalendarPermission = true,
            eventsByDate = mapOf(today to listOf(cancelledEvent)),
            isCreateCalendarOpen = isCreateCalendarOpen,
          ),
          smartActionExtractor = SmartActionExtractor(),
          snackbarHostState = remember { SnackbarHostState() },
          isSearchVisible = false,
          onToggleSearch = {},
          onSelectSection = { currentSection = it },
          onSelectDate = {},
          onJumpToToday = {},
          onPreviousMonth = {},
          onNextMonth = {},
          onToggleMonthExpanded = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onEditEventInGoogleCalendar = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onDeleteTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
          onOpenCreateCalendar = { isCreateCalendarOpen = true },
          onCloseCreateCalendar = { isCreateCalendarOpen = false },
          onCreateCalendar = { name ->
            createdCalendarName = name
            isCreateCalendarOpen = false
          },
        )
      }
    }

    composeTestRule.waitForIdle()
    val titleLayouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
    composeTestRule.onNodeWithTag("event_title_888", useUnmergedTree = true)
      .assertIsDisplayed()
      .fetchSemanticsNode()
      .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
      .action?.invoke(titleLayouts)
    assertEquals(
      androidx.compose.ui.text.style.TextDecoration.LineThrough,
      titleLayouts.first().layoutInput.style.textDecoration,
    )

    // Switch to Settings ("Calendars") and create a new calendar via the header action
    composeTestRule.onNodeWithTag("navigation_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("new_calendar_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("new_calendar_name_input").performTextInput("Side Projects")
    composeTestRule.onNodeWithTag("create_calendar_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("Side Projects", createdCalendarName)
  }
}
