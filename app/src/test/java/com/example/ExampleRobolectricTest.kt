package com.example

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.window.core.layout.WindowSizeClass
import com.example.domain.model.AgendaFilter
import com.example.domain.model.CalendarEvent
import com.example.domain.model.MeetingProvider
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaUiState
import com.example.ui.screens.CadenceRootScreen
import com.example.ui.theme.CadenceTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Cadence", appName)
  }

  @Test
  fun `agenda renders events and tasks with subtle inline action buttons`() {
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

    val sampleTask = TaskItem(
      id = 7L,
      title = "Email alex@company.com about Q1",
      notes = "",
      dueDate = today,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = 1000L,
      smartActions = listOf(
        SmartAction.SendEmail("email_1", "alex@company.com", "alex@company.com")
      ),
    )

    var lastAction: SmartAction? = null

    composeTestRule.setContent {
      CadenceTheme(dynamicColor = false) {
        var expanded by remember { mutableStateOf(false) }
        var filter by remember { mutableStateOf(AgendaFilter.ALL) }
        val state = AgendaUiState(
          today = today,
          selectedDate = today,
          isMonthExpanded = expanded,
          activeFilter = filter,
          hasCalendarPermission = true,
          eventsByDate = mapOf(today to listOf(sampleEvent)),
          tasks = listOf(sampleTask),
        )
        CadenceRootScreen(
          uiState = state,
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
          onSelectFilter = { filter = it },
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onDismissContactsPrompt = {},
          onOpenSettings = {},
          onOpenEventInGoogleCalendar = {},
          onEditEventInGoogleCalendar = {},
          onCreateEventInGoogleCalendar = {},
          onOpenGoogleTasks = {},
          onInspectItem = {},
          onExecuteSmartAction = { lastAction = it },
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onCloseTaskEditor = {},
          onSaveTask = { _, _, _, _, _, _ -> },
          onDeleteTask = {},
          onOpenQuickAdd = {},
          onCloseQuickAdd = {},
          onQuickAddInputChange = {},
          onQuickAddForceTaskChange = {},
          onSaveQuickAddTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
        )
      }
    }

    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("Product Architecture Sync").assertIsDisplayed()
    composeTestRule.onNodeWithText("Email alex@company.com about Q1").assertIsDisplayed()

    composeTestRule.onNodeWithTag("smart_action_meet_1").performClick()
    assertEquals("meet_1", lastAction?.id)

    composeTestRule.onNodeWithTag("smart_action_email_1").performClick()
    assertEquals("email_1", lastAction?.id)

    // Toggle month expansion on phone header
    composeTestRule.onNodeWithTag("month_toggle_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("previous_month_button", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `expanded desktop layout shows persistent month sidebar and today button`() {
    val today = LocalDate.of(2026, 12, 13)
    val desktopAdaptiveInfo = WindowAdaptiveInfo(
      windowSizeClass = WindowSizeClass.compute(1280f, 800f),
      windowPosture = Posture(isTabletop = false),
    )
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
          onSelectFilter = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onDismissContactsPrompt = {},
          onOpenSettings = {},
          onOpenEventInGoogleCalendar = {},
          onEditEventInGoogleCalendar = {},
          onCreateEventInGoogleCalendar = {},
          onOpenGoogleTasks = {},
          onInspectItem = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onCloseTaskEditor = {},
          onSaveTask = { _, _, _, _, _, _ -> },
          onDeleteTask = {},
          onOpenQuickAdd = {},
          onCloseQuickAdd = {},
          onQuickAddInputChange = {},
          onQuickAddForceTaskChange = {},
          onSaveQuickAddTask = {},
          onToggleCalendarVisibility = {},
          onSetShowCompletedTasks = {},
          onSetUse24HourFormat = {},
          onSetShowWeekNumbers = {},
          adaptiveInfo = desktopAdaptiveInfo,
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("desktop_search_field").assertIsDisplayed()
    composeTestRule.onNodeWithTag("today_button").assertIsDisplayed()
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
          onSelectFilter = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onDismissContactsPrompt = {},
          onOpenSettings = {},
          onOpenEventInGoogleCalendar = {},
          onEditEventInGoogleCalendar = {},
          onCreateEventInGoogleCalendar = {},
          onOpenGoogleTasks = {},
          onInspectItem = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onCloseTaskEditor = {},
          onSaveTask = { _, _, _, _, _, _ -> },
          onDeleteTask = {},
          onOpenQuickAdd = {},
          onCloseQuickAdd = {},
          onQuickAddInputChange = {},
          onQuickAddForceTaskChange = {},
          onSaveQuickAddTask = {},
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
          onSelectFilter = {},
          onSearchQueryChange = {},
          onRequestCalendarPermission = {},
          onRequestContactsPermission = {},
          onDismissContactsPrompt = {},
          onOpenSettings = {},
          onOpenEventInGoogleCalendar = {},
          onEditEventInGoogleCalendar = {},
          onCreateEventInGoogleCalendar = {},
          onOpenGoogleTasks = {},
          onInspectItem = {},
          onExecuteSmartAction = {},
          onToggleTaskCompleted = {},
          onOpenTaskEditor = {},
          onCloseTaskEditor = {},
          onSaveTask = { _, _, _, _, _, _ -> },
          onDeleteTask = {},
          onOpenQuickAdd = {},
          onCloseQuickAdd = {},
          onQuickAddInputChange = {},
          onQuickAddForceTaskChange = {},
          onSaveQuickAddTask = {},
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
}
