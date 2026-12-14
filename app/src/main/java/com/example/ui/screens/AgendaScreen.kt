package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowWidthSizeClass
import com.example.domain.model.CalendarEvent
import com.example.domain.model.NaturalLanguageDraft
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.formatRecurrenceLabel
import com.example.domain.model.organizeTasksWithSubtasks
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaUiState
import com.example.ui.agenda.AppSection
import com.example.ui.agenda.InspectableItem
import com.example.ui.components.EventAgendaRow
import com.example.ui.components.FantasticalMonthGrid
import com.example.ui.components.FantasticalWeekStrip
import com.example.ui.components.QuickAddBottomSheet
import com.example.ui.components.ScreenHeader
import com.example.ui.components.ScreenHeaderTitle
import com.example.ui.components.TaskAgendaRow
import com.example.ui.components.TaskEditorBottomSheet
import com.example.ui.components.TouchDrivenCalendarTransition
import com.example.ui.components.actionVisualSpec
import com.example.ui.components.formatLocalTime
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HEADER_MONTH_FORMATTER = DateTimeFormatter.ofPattern("MMMM yyyy")
private val DAY_SECTION_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CadenceRootScreen(
  uiState: AgendaUiState,
  smartActionExtractor: SmartActionExtractor,
  snackbarHostState: SnackbarHostState,
  isSearchVisible: Boolean,
  onToggleSearch: (Boolean) -> Unit,
  onSelectSection: (AppSection) -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onJumpToToday: () -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onToggleMonthExpanded: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onRequestCalendarPermission: () -> Unit,
  onRequestContactsPermission: () -> Unit,
  onOpenEventInGoogleCalendar: (CalendarEvent) -> Unit,
  onEditEventInGoogleCalendar: (CalendarEvent) -> Unit,
  onCreateEventInGoogleCalendar: (NaturalLanguageDraft?) -> Unit,
  onOpenGoogleTasks: (TaskItem?) -> Unit,
  onConnectGoogleTasks: () -> Unit = {},
  onRefreshGoogleTasks: () -> Unit = {},
  onDismissGoogleTasksError: () -> Unit = {},
  onInspectItem: (InspectableItem?) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onCloseTaskEditor: () -> Unit,
  onSaveTask: (Long, String, String, LocalDate?, LocalTime?, String) -> Unit,
  onDeleteTask: (Long) -> Unit,
  onOpenQuickAdd: (Boolean?) -> Unit,
  onCloseQuickAdd: () -> Unit,
  onQuickAddInputChange: (String) -> Unit,
  onQuickAddForceTaskChange: (Boolean?) -> Unit,
  onSaveQuickAddTask: () -> Unit,
  onToggleCalendarVisibility: (Long) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
  onSetUse24HourFormat: (Boolean) -> Unit,
  onSetShowWeekNumbers: (Boolean) -> Unit,
  onDeleteCompletedTask: (TaskItem) -> Unit = {},
  onAddSubtask: (TaskItem, String) -> Unit = { _, _ -> },
  onSaveNewTaskWithSubtasks: ((String, String, LocalDate?, LocalTime?, String, List<String>) -> Unit)? = null,
  onSelectQuickAddCalendar: (Long) -> Unit = {},
  onSelectQuickAddTaskList: (TaskListInfo) -> Unit = {},
  onSaveTaskWithDetails: ((Long, String, String, LocalDate?, LocalTime?, String, String?) -> Unit)? = null,
  onSaveNewTaskWithDetails: ((String, String, LocalDate?, LocalTime?, String, List<String>, String?) -> Unit)? = null,
  onAddCalendarEventFilter: (Long, String) -> Unit = { _, _ -> },
  onUpdateCalendarEventFilter: (String, Long, String) -> Unit = { _, _, _ -> },
  onRemoveCalendarEventFilter: (String) -> Unit = {},
  adaptiveInfo: androidx.compose.material3.adaptive.WindowAdaptiveInfo = currentWindowAdaptiveInfo(),
) {
  val widthSizeClass = adaptiveInfo.windowSizeClass.windowWidthSizeClass
  val isMediumOrWider = widthSizeClass != WindowWidthSizeClass.COMPACT
  val isExpanded = widthSizeClass == WindowWidthSizeClass.EXPANDED
  val isTabletop = adaptiveInfo.windowPosture.isTabletop

  Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.surface,
      contentWindowInsets = WindowInsets.safeDrawing
        .exclude(WindowInsets.statusBars)
        .exclude(WindowInsets.navigationBars),
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        when (uiState.currentSection) {
          AppSection.AGENDA -> {
            AgendaAdaptiveScreen(
              uiState = uiState,
              isMediumOrWider = isMediumOrWider,
              isExpanded = isExpanded,
              isTabletop = isTabletop,
              isSearchVisible = isSearchVisible,
              onToggleSearch = onToggleSearch,
              onSelectDate = onSelectDate,
              onJumpToToday = onJumpToToday,
              onPreviousMonth = onPreviousMonth,
              onNextMonth = onNextMonth,
              onToggleMonthExpanded = onToggleMonthExpanded,
              onSearchQueryChange = onSearchQueryChange,
              onEventClick = { event ->
                if (isExpanded) {
                  onInspectItem(InspectableItem.Event(event))
                } else {
                  onOpenEventInGoogleCalendar(event)
                }
              },
              onOpenEventInGoogleCalendar = onOpenEventInGoogleCalendar,
              onEditEventInGoogleCalendar = onEditEventInGoogleCalendar,
              onCreateEventInGoogleCalendar = { onCreateEventInGoogleCalendar(null) },
              onTaskClick = { task ->
                if (isExpanded) {
                  onInspectItem(InspectableItem.Task(task))
                } else if (task.isGoogleTask) {
                  onOpenGoogleTasks(task)
                } else {
                  onOpenTaskEditor(task)
                }
              },
              onToggleTaskCompleted = onToggleTaskCompleted,
              onOpenTaskEditor = onOpenTaskEditor,
              onOpenGoogleTasks = onOpenGoogleTasks,
              onExecuteSmartAction = onExecuteSmartAction,
              onDismissInspector = { onInspectItem(null) },
            )
          }
          AppSection.TASKS -> {
            TasksScreen(
              uiState = uiState,
              onToggleTaskCompleted = onToggleTaskCompleted,
              onOpenTaskEditor = onOpenTaskEditor,
              onOpenGoogleTasks = onOpenGoogleTasks,
              onRefreshGoogleTasks = onRefreshGoogleTasks,
              onExecuteSmartAction = onExecuteSmartAction,
              onDeleteCompletedTask = onDeleteCompletedTask,
            )
          }
          AppSection.SETTINGS -> {
            SettingsScreen(
              uiState = uiState,
              onRequestCalendarPermission = onRequestCalendarPermission,
              onRequestContactsPermission = onRequestContactsPermission,
              onConnectGoogleTasks = onConnectGoogleTasks,
              onRefreshGoogleTasks = onRefreshGoogleTasks,
              onDismissGoogleTasksError = onDismissGoogleTasksError,
              onToggleCalendarVisibility = onToggleCalendarVisibility,
              onSetShowCompletedTasks = onSetShowCompletedTasks,
              onSetUse24HourFormat = onSetUse24HourFormat,
              onSetShowWeekNumbers = onSetShowWeekNumbers,
              onAddCalendarEventFilter = onAddCalendarEventFilter,
              onUpdateCalendarEventFilter = onUpdateCalendarEventFilter,
              onRemoveCalendarEventFilter = onRemoveCalendarEventFilter,
            )
          }
        }
      }
    }

    val screenBackground = MaterialTheme.colorScheme.surface
    Box(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .height(152.dp)
        .background(
          Brush.verticalGradient(
            colorStops = arrayOf(
              0f to Color.Transparent,
              0.48f to screenBackground.copy(alpha = 0.9f),
              1f to screenBackground,
            ),
          ),
        )
        .testTag("floating_controls_scrim"),
    )

    Row(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .widthIn(max = 600.dp)
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FloatingNavigationCapsule(
        currentSection = uiState.currentSection,
        onSelectSection = onSelectSection,
        modifier = Modifier.weight(1f),
      )
      FloatingActionButton(
        onClick = {
          onOpenQuickAdd(if (uiState.currentSection == AppSection.TASKS) true else null)
        },
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
        modifier = Modifier
          .size(56.dp)
          .testTag("quick_add_fab"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = if (uiState.currentSection == AppSection.TASKS) {
            "Add task"
          } else {
            "Quick add"
          },
          modifier = Modifier.size(24.dp),
        )
      }
    }
  }

  if (uiState.isQuickAddOpen) {
    QuickAddBottomSheet(
      input = uiState.quickAddInput,
      forceTask = uiState.quickAddForceTask,
      draft = uiState.quickAddDraft,
      use24HourFormat = uiState.preferences.use24HourFormat,
      onInputChange = onQuickAddInputChange,
      onForceTaskChange = onQuickAddForceTaskChange,
      onDismiss = onCloseQuickAdd,
      onCreateInGoogleCalendar = { draft ->
        onCloseQuickAdd()
        onCreateEventInGoogleCalendar(draft)
      },
      onSaveTask = onSaveQuickAddTask,
      onOpenGoogleTasks = {
        onCloseQuickAdd()
        onOpenGoogleTasks(null)
      },
      calendars = uiState.calendars,
      taskLists = uiState.taskLists,
      selectedCalendarId = uiState.quickAddSelectedCalendarId,
      selectedTaskList = uiState.quickAddSelectedTaskList,
      onSelectCalendar = onSelectQuickAddCalendar,
      onSelectTaskList = onSelectQuickAddTaskList,
    )
  }

  uiState.editingTask?.let { editing ->
    val editorSubtasks = remember(uiState.tasks, editing) {
      uiState.tasks.filter { it.isChildOf(editing) }
        .sortedWith(
          compareBy<TaskItem> { it.isCompleted }
            .thenBy { it.remotePosition ?: "" }
            .thenBy { it.createdAtMillis }
        )
    }
    TaskEditorBottomSheet(
      task = editing,
      smartActionExtractor = smartActionExtractor,
      onDismiss = onCloseTaskEditor,
      onSave = { id, title, notes, dueDate, dueTime, listName ->
        onSaveTask(id, title, notes, dueDate, dueTime, listName)
      },
      onDelete = onDeleteTask,
      onOpenGoogleTasks = {
        onCloseTaskEditor()
        onOpenGoogleTasks(editing)
      },
      onExecuteSmartAction = onExecuteSmartAction,
      subtasks = editorSubtasks,
      onAddSubtask = onAddSubtask,
      onToggleSubtaskCompleted = onToggleTaskCompleted,
      onDeleteSubtask = { sub -> onDeleteTask(sub.id) },
      onSaveNewWithSubtasks = if (onSaveNewTaskWithSubtasks != null) {
        { title, notes, dueDate, listName, pendingSubtasks ->
          onSaveNewTaskWithSubtasks(title, notes, dueDate, editing.dueTime, listName, pendingSubtasks)
        }
      } else {
        null
      },
      use24HourFormat = uiState.preferences.use24HourFormat,
      onSaveWithDetails = onSaveTaskWithDetails,
      onSaveNewWithDetails = onSaveNewTaskWithDetails,
    )
  }
}

@Composable
private fun FloatingNavigationCapsule(
  currentSection: AppSection,
  onSelectSection: (AppSection) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.testTag("navigation_capsule"),
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shadowElevation = 4.dp,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FloatingNavigationButton(
        section = AppSection.AGENDA,
        label = "Agenda",
        icon = if (currentSection == AppSection.AGENDA) {
          Icons.Filled.EventAvailable
        } else {
          Icons.Outlined.EventAvailable
        },
        selected = currentSection == AppSection.AGENDA,
        onClick = { onSelectSection(AppSection.AGENDA) },
        modifier = Modifier.weight(1f),
      )
      FloatingNavigationButton(
        section = AppSection.TASKS,
        label = "Tasks",
        icon = if (currentSection == AppSection.TASKS) {
          Icons.Filled.CheckCircle
        } else {
          Icons.Outlined.CheckCircle
        },
        selected = currentSection == AppSection.TASKS,
        onClick = { onSelectSection(AppSection.TASKS) },
        modifier = Modifier.weight(1f),
      )
      FloatingNavigationButton(
        section = AppSection.SETTINGS,
        label = "Settings",
        icon = if (currentSection == AppSection.SETTINGS) {
          Icons.Filled.Settings
        } else {
          Icons.Outlined.Settings
        },
        selected = currentSection == AppSection.SETTINGS,
        onClick = { onSelectSection(AppSection.SETTINGS) },
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun FloatingNavigationButton(
  section: AppSection,
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  IconButton(
    onClick = onClick,
    modifier = modifier
      .fillMaxWidth()
      .height(48.dp)
      .testTag("navigation_${section.name.lowercase()}"),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .clip(CircleShape)
        .background(
          if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (selected) {
          MaterialTheme.colorScheme.onSecondaryContainer
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgendaAdaptiveScreen(
  uiState: AgendaUiState,
  isMediumOrWider: Boolean,
  isExpanded: Boolean,
  isTabletop: Boolean,
  isSearchVisible: Boolean,
  onToggleSearch: (Boolean) -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onJumpToToday: () -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onToggleMonthExpanded: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onEventClick: (CalendarEvent) -> Unit,
  onOpenEventInGoogleCalendar: (CalendarEvent) -> Unit,
  onEditEventInGoogleCalendar: (CalendarEvent) -> Unit,
  onCreateEventInGoogleCalendar: () -> Unit,
  onTaskClick: (TaskItem) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onOpenGoogleTasks: (TaskItem?) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onDismissInspector: () -> Unit,
) {
  var scrollRequestId by remember { mutableStateOf(0) }
  val selectDateAndScroll: (LocalDate) -> Unit = { date ->
    onSelectDate(date)
    scrollRequestId++
  }
  val jumpToTodayAndScroll: () -> Unit = {
    onJumpToToday()
    scrollRequestId++
  }

  if (isTabletop) {
    // Foldable tabletop posture: calendar on top half, scrollable agenda on bottom half
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AgendaHeaderBar(
          uiState = uiState,
          isMonthCollapsible = false,
          isSearchVisible = isSearchVisible,
          onToggleSearch = onToggleSearch,
          onToggleMonthExpanded = onToggleMonthExpanded,
          onJumpToToday = jumpToTodayAndScroll,
          onPreviousMonth = onPreviousMonth,
          onNextMonth = onNextMonth,
          onSearchQueryChange = onSearchQueryChange,
        )
        FantasticalMonthGrid(
          visibleMonth = uiState.visibleMonth,
          selectedDate = uiState.selectedDate,
          today = uiState.today,
          eventsByDate = uiState.eventsByDate,
          tasks = uiState.tasks,
          showWeekNumbers = uiState.preferences.showWeekNumbers,
          onSelectDate = selectDateAndScroll,
          onPreviousMonth = onPreviousMonth,
          onNextMonth = onNextMonth,
        )
      }
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AgendaStreamList(
          uiState = uiState,
          scrollRequestId = scrollRequestId,
          onEventClick = onEventClick,
          onTaskClick = onTaskClick,
          onToggleTaskCompleted = onToggleTaskCompleted,
          onExecuteSmartAction = onExecuteSmartAction,
          onCreateEventInGoogleCalendar = onCreateEventInGoogleCalendar,
          onEditGoogleTaskSchedule = { task -> onOpenTaskEditor(task) },
          onOpenTaskEditor = { onOpenTaskEditor(null) },
          modifier = Modifier.weight(1f),
        )
      }
    }
  } else if (isMediumOrWider) {
    // Tablet / Desktop / Unfolded Foldable two-or-three pane Fantastical layout
    Row(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      // Left Sidebar Pane: Month Calendar + Filters + Native Quick Links
      Column(
        modifier = Modifier
          .width(340.dp)
          .fillMaxHeight()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        ScreenHeader(
          title = { ScreenHeaderTitle("Cadence") },
          actions = {
            FilledTonalButton(
              onClick = jumpToTodayAndScroll,
              modifier = Modifier.testTag("today_button"),
            ) {
              Text("Today")
            }
          },
        )
        FantasticalMonthGrid(
          visibleMonth = uiState.visibleMonth,
          selectedDate = uiState.selectedDate,
          today = uiState.today,
          eventsByDate = uiState.eventsByDate,
          tasks = uiState.tasks,
          showWeekNumbers = uiState.preferences.showWeekNumbers,
          onSelectDate = selectDateAndScroll,
          onPreviousMonth = onPreviousMonth,
          onNextMonth = onNextMonth,
        )

        OutlinedTextField(
          value = uiState.searchQuery,
          onValueChange = onSearchQueryChange,
          placeholder = { Text("Search events & tasks") },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          trailingIcon = {
            if (uiState.searchQuery.isNotEmpty()) {
              IconButton(onClick = { onSearchQueryChange("") }) {
                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
              }
            }
          },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("desktop_search_field"),
        )

        // Direct hand-off buttons to Google Calendar & Google Tasks
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onCreateEventInGoogleCalendar,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("GCal", maxLines = 1)
          }
          OutlinedButton(
            onClick = { onOpenGoogleTasks(null) },
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Tasks", maxLines = 1)
          }
        }
      }

      // Main Agenda Stream Pane
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = formatSelectedDayTitle(uiState.selectedDate, uiState.today),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = if (uiState.selectedDate == uiState.today) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        )

        AgendaStreamList(
          uiState = uiState,
          scrollRequestId = scrollRequestId,
          onEventClick = onEventClick,
          onTaskClick = onTaskClick,
          onToggleTaskCompleted = onToggleTaskCompleted,
          onExecuteSmartAction = onExecuteSmartAction,
          onCreateEventInGoogleCalendar = onCreateEventInGoogleCalendar,
          onEditGoogleTaskSchedule = { task -> onOpenTaskEditor(task) },
          onOpenTaskEditor = { onOpenTaskEditor(null) },
          modifier = Modifier
            .weight(1f)
            .widthIn(max = 760.dp),
        )
      }

      // Supporting Inspector Pane on Expanded Desktop/Tablet when an item is selected
      if (isExpanded && uiState.inspectedItem != null) {
        val inspectedSubtasks = when (val item = uiState.inspectedItem) {
          is InspectableItem.Task -> uiState.tasks.filter { it.isChildOf(item.task) }
          else -> emptyList()
        }
        InspectorSupportingPane(
          item = uiState.inspectedItem,
          subtasks = inspectedSubtasks,
          use24HourFormat = uiState.preferences.use24HourFormat,
          onDismiss = onDismissInspector,
          onOpenEventInGoogleCalendar = onOpenEventInGoogleCalendar,
          onEditEventInGoogleCalendar = onEditEventInGoogleCalendar,
          onOpenTaskEditor = onOpenTaskEditor,
          onOpenGoogleTasks = onOpenGoogleTasks,
          onToggleTaskCompleted = onToggleTaskCompleted,
          onExecuteSmartAction = onExecuteSmartAction,
          modifier = Modifier
            .width(320.dp)
            .fillMaxHeight(),
        )
      }
    }
  } else {
    // Compact Phone Layout: Authentic Fantastical collapsible week ticker + agenda feed
    Column(
      modifier = Modifier
        .fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp, bottom = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AgendaHeaderBar(
            uiState = uiState,
            isMonthCollapsible = true,
            isSearchVisible = isSearchVisible,
            onToggleSearch = onToggleSearch,
            onToggleMonthExpanded = onToggleMonthExpanded,
            onJumpToToday = jumpToTodayAndScroll,
            onPreviousMonth = onPreviousMonth,
            onNextMonth = onNextMonth,
            onSearchQueryChange = onSearchQueryChange,
            modifier = Modifier.padding(horizontal = 16.dp),
          )

          TouchDrivenCalendarTransition(
            isExpanded = uiState.isMonthExpanded,
            onToggle = onToggleMonthExpanded,
            weekContent = {
              FantasticalWeekStrip(
                selectedDate = uiState.selectedDate,
                today = uiState.today,
                eventsByDate = uiState.eventsByDate,
                tasks = uiState.tasks,
                onSelectDate = selectDateAndScroll,
              )
            },
            monthContent = {
              FantasticalMonthGrid(
                visibleMonth = uiState.visibleMonth,
                selectedDate = uiState.selectedDate,
                today = uiState.today,
                eventsByDate = uiState.eventsByDate,
                tasks = uiState.tasks,
                showWeekNumbers = uiState.preferences.showWeekNumbers,
                onSelectDate = selectDateAndScroll,
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
                showMonthHeader = false,
              )
            },
          )
        }
      }

      AgendaStreamList(
        uiState = uiState,
        scrollRequestId = scrollRequestId,
        onEventClick = onEventClick,
        onTaskClick = onTaskClick,
        onToggleTaskCompleted = onToggleTaskCompleted,
        onExecuteSmartAction = onExecuteSmartAction,
        onCreateEventInGoogleCalendar = onCreateEventInGoogleCalendar,
        onEditGoogleTaskSchedule = { task -> onOpenTaskEditor(task) },
        onOpenTaskEditor = { onOpenTaskEditor(null) },
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 16.dp),
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgendaHeaderBar(
  uiState: AgendaUiState,
  isMonthCollapsible: Boolean,
  isSearchVisible: Boolean,
  onToggleSearch: (Boolean) -> Unit,
  onToggleMonthExpanded: () -> Unit,
  onJumpToToday: () -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    val monthTitle = uiState.visibleMonth.format(HEADER_MONTH_FORMATTER)
    ScreenHeader(
      title = {
        if (isMonthCollapsible) {
          TextButton(
            onClick = onToggleMonthExpanded,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.testTag("month_toggle_button"),
          ) {
            ScreenHeaderTitle(monthTitle)
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = if (uiState.isMonthExpanded) {
                Icons.Outlined.ExpandLess
              } else {
                Icons.Outlined.ExpandMore
              },
              contentDescription = if (uiState.isMonthExpanded) "Collapse month" else "Expand month",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          ScreenHeaderTitle(monthTitle)
        }
      },
      actions = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (uiState.selectedDate != uiState.today) {
            FilledTonalButton(
              onClick = onJumpToToday,
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.testTag("today_button"),
            ) {
              Text("Today", style = MaterialTheme.typography.labelMedium)
            }
          }
          if (isMonthCollapsible && uiState.isMonthExpanded) {
            TooltipBox(
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
              tooltip = { PlainTooltip { Text("Previous month") } },
              state = rememberTooltipState(),
            ) {
              IconButton(
                onClick = onPreviousMonth,
                modifier = Modifier.testTag("previous_month_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                  contentDescription = "Previous month",
                )
              }
            }
            TooltipBox(
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
              tooltip = { PlainTooltip { Text("Next month") } },
              state = rememberTooltipState(),
            ) {
              IconButton(
                onClick = onNextMonth,
                modifier = Modifier.testTag("next_month_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                  contentDescription = "Next month",
                )
              }
            }
          } else {
            TooltipBox(
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
              tooltip = { PlainTooltip { Text("Search schedule") } },
              state = rememberTooltipState(),
            ) {
              IconButton(
                onClick = { onToggleSearch(!isSearchVisible) },
                modifier = Modifier.testTag("search_toggle_button"),
              ) {
                Icon(
                  imageVector = if (isSearchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                  contentDescription = if (isSearchVisible) "Close search" else "Search",
                )
              }
            }
          }
        }
      },
    )
    AnimatedVisibility(
      visible = isSearchVisible && !(isMonthCollapsible && uiState.isMonthExpanded),
      enter = expandVertically(spring()) + fadeIn(),
      exit = shrinkVertically(spring()) + fadeOut(),
    ) {
      OutlinedTextField(
        value = uiState.searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = { Text("Search events, locations, or tasks") },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
          if (uiState.searchQuery.isNotEmpty()) {
            IconButton(onClick = { onSearchQueryChange("") }) {
              Icon(Icons.Outlined.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("phone_search_field"),
      )
    }
  }
}

@Composable
private fun AgendaStreamList(
  uiState: AgendaUiState,
  scrollRequestId: Int,
  onEventClick: (CalendarEvent) -> Unit,
  onTaskClick: (TaskItem) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onCreateEventInGoogleCalendar: () -> Unit,
  onEditGoogleTaskSchedule: (TaskItem) -> Unit,
  onOpenTaskEditor: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  var lastSelectedDate by remember { mutableStateOf(uiState.selectedDate) }
  var lastScrollRequestId by remember { mutableStateOf(scrollRequestId) }
  val upcomingDates = remember(uiState.selectedDate) {
    List(14) { offset -> uiState.selectedDate.plusDays(offset.toLong()) }
  }

  val organizedTasks = remember(uiState.tasks) {
    organizeTasksWithSubtasks(uiState.tasks)
  }
  val unscheduledTasks = organizedTasks.filter { it.dueDate == null }
  val overdueTasks = organizedTasks.filter {
    !it.isCompleted && it.dueDate != null && it.dueDate.isBefore(uiState.today)
  }

  val dayBlocks = upcomingDates.mapNotNull { date ->
    val events = uiState.eventsByDate[date].orEmpty()
    val dueOnDate = organizedTasks.filter { it.dueDate == date }
    val tasks = if (date == uiState.today) overdueTasks + dueOnDate else dueOnDate
    if (date == uiState.selectedDate || events.isNotEmpty() || tasks.isNotEmpty()) {
      Triple(date, events, tasks)
    } else {
      null
    }
  }

  val hasAnyEntries = dayBlocks.any { (_, events, tasks) -> events.isNotEmpty() || tasks.isNotEmpty() } ||
    unscheduledTasks.isNotEmpty()

  val selectedDayIndex = dayBlocks.indexOfFirst { (date, _, _) -> date == uiState.selectedDate }
    .coerceAtLeast(0)
  val leadingItemCount = if (!hasAnyEntries) 1 else 0
  val selectedDayItemIndex = leadingItemCount + selectedDayIndex

  LaunchedEffect(uiState.selectedDate, scrollRequestId, selectedDayItemIndex) {
    if (lastSelectedDate != uiState.selectedDate || lastScrollRequestId != scrollRequestId) {
      listState.animateScrollToItem(selectedDayItemIndex)
      lastSelectedDate = uiState.selectedDate
      lastScrollRequestId = scrollRequestId
    }
  }

  LazyColumn(
    state = listState,
    modifier = modifier
      .fillMaxWidth()
      .testTag("agenda_stream"),
    contentPadding = PaddingValues(top = 20.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp),
  ) {
    if (!hasAnyEntries) {
      item(key = "empty_schedule") {
        EmptyAgendaState(
          selectedDate = uiState.selectedDate,
          today = uiState.today,
          onCreateEvent = onCreateEventInGoogleCalendar,
          onCreateTask = onOpenTaskEditor,
        )
      }
    }

    items(dayBlocks, key = { (date, _, _) -> "day_$date" }) { (date, events, tasks) ->
      DayAgendaSection(
        date = date,
        today = uiState.today,
        events = events,
        tasks = tasks,
        use24HourFormat = uiState.preferences.use24HourFormat,
        inspectedItem = uiState.inspectedItem,
        onEventClick = onEventClick,
        onTaskClick = onTaskClick,
        onEditGoogleTaskSchedule = onEditGoogleTaskSchedule,
        onToggleTaskCompleted = onToggleTaskCompleted,
        onExecuteSmartAction = onExecuteSmartAction,
      )
    }

    if (unscheduledTasks.isNotEmpty()) {
      item(key = "unscheduled_tasks_card") {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "Anytime Tasks",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
          unscheduledTasks.forEachIndexed { idx, task ->
            TaskAgendaRow(
              task = task,
              today = uiState.today,
              use24HourFormat = uiState.preferences.use24HourFormat,
              isSelected = (uiState.inspectedItem as? InspectableItem.Task)?.task?.id == task.id,
              onToggleComplete = { onToggleTaskCompleted(task) },
              onClick = { onTaskClick(task) },
              onSmartAction = onExecuteSmartAction,
              isSubtask = false,
              onEditSchedule = if (task.isGoogleTask) { { onEditGoogleTaskSchedule(task) } } else null,
            )
            task.subtasks.forEach { subtask ->
              TaskAgendaRow(
                task = subtask,
                today = uiState.today,
                use24HourFormat = uiState.preferences.use24HourFormat,
                isSelected = (uiState.inspectedItem as? InspectableItem.Task)?.task?.id == subtask.id,
                onToggleComplete = { onToggleTaskCompleted(subtask) },
                onClick = { onTaskClick(subtask) },
                onSmartAction = onExecuteSmartAction,
                isSubtask = true,
                onEditSchedule = if (subtask.isGoogleTask) { { onEditGoogleTaskSchedule(subtask) } } else null,
              )
            }
            if (idx < unscheduledTasks.lastIndex) {
              HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                modifier = Modifier.padding(horizontal = 12.dp),
              )
            }
          }
        }
      }
    }
  }
}

private sealed interface DayAgendaItem {
  data class Event(val event: CalendarEvent) : DayAgendaItem
  data class Task(val task: TaskItem) : DayAgendaItem
}

@Composable
private fun DayAgendaSection(
  date: LocalDate,
  today: LocalDate,
  events: List<CalendarEvent>,
  tasks: List<TaskItem>,
  use24HourFormat: Boolean,
  inspectedItem: InspectableItem?,
  onEventClick: (CalendarEvent) -> Unit,
  onTaskClick: (TaskItem) -> Unit,
  onEditGoogleTaskSchedule: (TaskItem) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
) {
  val isToday = date == today
  val agendaItems = (events.map { DayAgendaItem.Event(it) } + tasks.map { DayAgendaItem.Task(it) })
    .sortedWith(
      compareBy<DayAgendaItem> { item ->
        when (item) {
          is DayAgendaItem.Event -> if (item.event.allDay) {
            LocalTime.MIN
          } else {
            Instant.ofEpochMilli(item.event.startMillis).atZone(ZoneId.systemDefault()).toLocalTime()
          }
          is DayAgendaItem.Task -> item.task.dueTime ?: LocalTime.MAX
        }
      }.thenBy { item -> if (item is DayAgendaItem.Event) 0 else 1 },
    )
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("day_section_$date")
      .padding(vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = formatSelectedDayTitle(date, today),
        modifier = Modifier.testTag("day_header_$date"),
        style = MaterialTheme.typography.titleSmall.copy(
          fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
        ),
        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      val count = events.size + tasks.sumOf { 1 + it.subtasks.size }
      if (count > 0) {
        Text(
          text = "$count",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    if (events.isEmpty() && tasks.isEmpty()) {
      Text(
        text = "Nothing scheduled",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      )
    } else {
      agendaItems.forEachIndexed { idx, item ->
        when (item) {
          is DayAgendaItem.Event -> {
            val event = item.event
            EventAgendaRow(
              event = event,
              use24HourFormat = use24HourFormat,
              isSelected = (inspectedItem as? InspectableItem.Event)?.event?.id == event.id,
              onClick = { onEventClick(event) },
              onSmartAction = onExecuteSmartAction,
              displayDate = date,
            )
          }
          is DayAgendaItem.Task -> {
            val task = item.task
            TaskAgendaRow(
              task = task,
              today = today,
              use24HourFormat = use24HourFormat,
              isSelected = (inspectedItem as? InspectableItem.Task)?.task?.id == task.id,
              onToggleComplete = { onToggleTaskCompleted(task) },
              onClick = { onTaskClick(task) },
              onSmartAction = onExecuteSmartAction,
              isSubtask = false,
              onEditSchedule = if (task.isGoogleTask) { { onEditGoogleTaskSchedule(task) } } else null,
            )
            task.subtasks.forEach { subtask ->
              TaskAgendaRow(
                task = subtask,
                today = today,
                use24HourFormat = use24HourFormat,
                isSelected = (inspectedItem as? InspectableItem.Task)?.task?.id == subtask.id,
                onToggleComplete = { onToggleTaskCompleted(subtask) },
                onClick = { onTaskClick(subtask) },
                onSmartAction = onExecuteSmartAction,
                isSubtask = true,
                onEditSchedule = if (subtask.isGoogleTask) { { onEditGoogleTaskSchedule(subtask) } } else null,
              )
            }
          }
        }
        if (idx < agendaItems.lastIndex) {
          HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(horizontal = 12.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun EmptyAgendaState(
  selectedDate: LocalDate,
  today: LocalDate,
  onCreateEvent: () -> Unit,
  onCreateTask: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("empty_agenda_card")
      .padding(vertical = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(
      imageVector = Icons.Outlined.EventAvailable,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(36.dp),
    )
    Text(
      text = "Clear horizon from ${formatSelectedDayTitle(selectedDate, today)}",
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center,
    )
    Text(
      text = "Add an event in Google Calendar or capture a task with emails, phone numbers, or contact names.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      FilledTonalButton(onClick = onCreateEvent) {
        Text("New Event")
      }
      OutlinedButton(onClick = onCreateTask) {
        Text("New Task")
      }
    }
  }
}

@Composable
private fun InspectorSupportingPane(
  item: InspectableItem,
  subtasks: List<TaskItem>,
  use24HourFormat: Boolean,
  onDismiss: () -> Unit,
  onOpenEventInGoogleCalendar: (CalendarEvent) -> Unit,
  onEditEventInGoogleCalendar: (CalendarEvent) -> Unit,
  onOpenTaskEditor: (TaskItem) -> Unit,
  onOpenGoogleTasks: (TaskItem?) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = RoundedCornerShape(22.dp),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = when (item) {
            is InspectableItem.Event -> "Event Details"
            is InspectableItem.Task -> "Task Details"
          },
          style = MaterialTheme.typography.titleMedium,
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Outlined.Close, contentDescription = "Close details")
        }
      }

      when (item) {
        is InspectableItem.Event -> {
          val event = item.event
          Text(
            text = event.title,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
          val zone = ZoneId.systemDefault()
          val startTime = Instant.ofEpochMilli(event.startMillis).atZone(zone)
          val endTime = Instant.ofEpochMilli(event.endMillis).atZone(zone)
          val timeLine = if (event.allDay) {
            "${startTime.toLocalDate().format(DAY_SECTION_FORMATTER)} • All day"
          } else {
            "${startTime.toLocalDate().format(DAY_SECTION_FORMATTER)} • ${
              formatLocalTime(startTime.toLocalTime(), use24HourFormat)
            } – ${formatLocalTime(endTime.toLocalTime(), use24HourFormat)}"
          }
          Text(
            text = timeLine,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (event.location.isNotBlank()) {
            Text(
              text = event.location,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
          if (event.description.isNotBlank()) {
            Text(
              text = event.description,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (event.smartActions.isNotEmpty()) {
            Text(
              text = "Quick Actions",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            event.smartActions.forEach { action ->
              val spec = actionVisualSpec(action)
              FilledTonalButton(
                onClick = { onExecuteSmartAction(action) },
                modifier = Modifier.fillMaxWidth(),
              ) {
                Icon(spec.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(spec.tooltip, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Button(
            onClick = { onEditEventInGoogleCalendar(event) },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Edit in Google Calendar")
          }
          OutlinedButton(
            onClick = { onOpenEventInGoogleCalendar(event) },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Open Calendar View")
          }
        }
        is InspectableItem.Task -> {
          val task = item.task
          Text(
            text = task.title,
            style = MaterialTheme.typography.headlineSmall,
          )
          val scheduleParts = buildList {
            task.dueDate?.let { add(it.format(DAY_SECTION_FORMATTER)) }
            task.dueTime?.let { add(formatLocalTime(it, use24HourFormat)) }
            formatRecurrenceLabel(task.recurrenceRule)?.let { add("Repeats $it") }
          }
          if (scheduleParts.isNotEmpty()) {
            Text(
              text = scheduleParts.joinToString(" • "),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (task.notes.isNotBlank()) {
            Text(
              text = task.notes,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (subtasks.isNotEmpty()) {
            Text(
              text = "Subtasks",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            subtasks.forEach { sub ->
              TaskAgendaRow(
                task = sub,
                today = LocalDate.now(),
                use24HourFormat = use24HourFormat,
                isSelected = false,
                onToggleComplete = { onToggleTaskCompleted(sub) },
                onClick = { onToggleTaskCompleted(sub) },
                onSmartAction = onExecuteSmartAction,
                isSubtask = true,
              )
            }
          }
          if (task.smartActions.isNotEmpty()) {
            Text(
              text = "Smart Actions",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            task.smartActions.forEach { action ->
              val spec = actionVisualSpec(action)
              FilledTonalButton(
                onClick = { onExecuteSmartAction(action) },
                modifier = Modifier.fillMaxWidth(),
              ) {
                Icon(spec.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(spec.tooltip, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          if (task.isGoogleTask) {
            Button(
              onClick = { onOpenGoogleTasks(task) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Open in Google Tasks")
            }
          } else {
            Button(
              onClick = { onOpenTaskEditor(task) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Edit Task")
            }
            OutlinedButton(
              onClick = { onOpenGoogleTasks(null) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Open Google Tasks")
            }
          }
        }
      }
    }
  }
}

private fun formatSelectedDayTitle(date: LocalDate, today: LocalDate): String {
  val prefix = when (date) {
    today -> "Today • "
    today.plusDays(1) -> "Tomorrow • "
    today.minusDays(1) -> "Yesterday • "
    else -> ""
  }
  return "$prefix${date.format(DAY_SECTION_FORMATTER)}"
}
