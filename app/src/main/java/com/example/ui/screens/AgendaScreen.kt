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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowWidthSizeClass
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CreationMode
import com.example.domain.model.InvitationResponse
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.organizeTasksWithSubtasks
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaUiState
import com.example.ui.agenda.AppSection
import com.example.ui.components.CreateCalendarBottomSheet
import com.example.ui.components.CreateTaskListBottomSheet
import com.example.ui.components.EventAgendaRow
import com.example.ui.components.FantasticalMonthGrid
import com.example.ui.components.FantasticalWeekStrip
import com.example.ui.components.FullMonthCalendarPane
import com.example.ui.components.ScheduleEditorBottomSheet
import com.example.ui.components.ScreenHeader
import com.example.ui.components.ScreenHeaderTitle
import com.example.ui.components.TaskAgendaRow
import com.example.ui.components.TouchDrivenCalendarTransition
import com.example.ui.components.agendaSortTimeOn
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.ui.components.DragSchedulePayload
import com.example.ui.components.LargeScreenDragOverlay
import com.example.ui.components.LocalLargeScreenDragDropState
import com.example.ui.components.PinnedAnytimeDropBanner
import com.example.ui.components.ScheduleDropTarget
import com.example.ui.components.isCalendarEventEditable
import com.example.ui.components.isTaskEditable
import com.example.ui.components.rememberLargeScreenDragDropState
import com.example.ui.components.scheduleDragSource
import com.example.ui.components.scheduleDropTarget
import com.example.ui.theme.LocalUseOriginalCalendarColors
import java.time.LocalDate
import java.time.LocalTime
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
  onEditEventInGoogleCalendar: (CalendarEvent) -> Unit,
  onConnectGoogleTasks: () -> Unit = {},
  onRefreshGoogleTasks: () -> Unit = {},
  onSyncGoogleAccounts: () -> Unit = onRefreshGoogleTasks,
  onDismissGoogleTasksError: () -> Unit = {},
  onDismissGoogleCalendarError: () -> Unit = {},
  onExecuteSmartAction: (SmartAction) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenCreationModal: (CreationMode) -> Unit = {},
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onCloseEditor: () -> Unit = {},
  onSaveTask: (Long, String, String, LocalDate?, LocalTime?, String, String?) -> Unit = { _, _, _, _, _, _, _ -> },
  onSaveNewTaskWithSubtasks: (String, String, LocalDate?, LocalTime?, String, List<String>, String?) -> Unit = { _, _, _, _, _, _, _ -> },
  onDeleteTask: (Long) -> Unit,
  onCreateEvent: (CalendarAccountInfo, CalendarEvent) -> Unit = { _, _ -> },
  onSaveEvent: (CalendarEvent, CalendarEvent) -> Unit = { _, _ -> },
  onDeleteEvent: (CalendarEvent) -> Unit = {},
  onRescheduleEvent: (CalendarEvent, LocalDate, LocalDate) -> Unit = { _, _, _ -> },
  onRescheduleTask: (TaskItem, LocalDate?) -> Unit = { _, _ -> },
  onRespondToInvitation: (CalendarEvent, InvitationResponse) -> Unit = { _, _ -> },
  onToggleCalendarVisibility: (Long) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
  onSetUse24HourFormat: (Boolean) -> Unit,
  onSetShowWeekNumbers: (Boolean) -> Unit,
  onSetUseOriginalCalendarColors: (Boolean) -> Unit = {},
  onSetDefaultCalendarId: (Long) -> Unit = {},
  onDeleteCompletedTask: (TaskItem) -> Unit = {},
  onAddSubtask: (TaskItem, String) -> Unit = { _, _ -> },
  onAddCalendarEventFilter: (Long, String) -> Unit = { _, _ -> },
  onUpdateCalendarEventFilter: (String, Long, String) -> Unit = { _, _, _ -> },
  onRemoveCalendarEventFilter: (String) -> Unit = {},
  onOpenCreateTaskList: () -> Unit = {},
  onCloseCreateTaskList: () -> Unit = {},
  onCreateTaskList: (String) -> Unit = {},
  onOpenCreateCalendar: () -> Unit = {},
  onCloseCreateCalendar: () -> Unit = {},
  onCreateCalendar: (String) -> Unit = {},
  onRenameTaskList: (TaskListInfo, String) -> Unit = { _, _ -> },
  onDeleteTaskList: (TaskListInfo) -> Unit = {},
  onRenameCalendar: (CalendarAccountInfo, String) -> Unit = { _, _ -> },
  onDeleteCalendar: (CalendarAccountInfo) -> Unit = {},
  onToggleTaskListCollapsed: (String) -> Unit = {},
  onReorderTaskLists: (List<String>) -> Unit = {},
  adaptiveInfo: androidx.compose.material3.adaptive.WindowAdaptiveInfo = currentWindowAdaptiveInfo(),
) {
  val isLargeScreen = adaptiveInfo.windowSizeClass.windowWidthSizeClass != WindowWidthSizeClass.COMPACT

  CompositionLocalProvider(
    LocalUseOriginalCalendarColors provides uiState.preferences.useOriginalCalendarColors,
  ) {
  if (isLargeScreen) {
    val dragDropState = rememberLargeScreenDragDropState()
    val handleScheduleDrop: (DragSchedulePayload, ScheduleDropTarget) -> Unit = { payload, target ->
      when (payload) {
        is DragSchedulePayload.Event -> {
          when (target) {
            is ScheduleDropTarget.DayCell -> onRescheduleEvent(payload.event, payload.sourceDate, target.date)
            is ScheduleDropTarget.SidebarDay -> onRescheduleEvent(payload.event, payload.sourceDate, target.date)
            ScheduleDropTarget.AnytimeTasks,
            ScheduleDropTarget.PinnedAnytimeTasks,
            is ScheduleDropTarget.TaskListDrop -> Unit
          }
        }
        is DragSchedulePayload.Task -> {
          when (target) {
            is ScheduleDropTarget.DayCell -> onRescheduleTask(payload.task, target.date)
            is ScheduleDropTarget.SidebarDay -> onRescheduleTask(payload.task, target.date)
            ScheduleDropTarget.AnytimeTasks,
            ScheduleDropTarget.PinnedAnytimeTasks,
            is ScheduleDropTarget.TaskListDrop -> onRescheduleTask(payload.task, null)
          }
        }
      }
    }

    CompositionLocalProvider(LocalLargeScreenDragDropState provides dragDropState) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .onGloballyPositioned { dragDropState.rootCoordinates = it },
      ) {
        Row(modifier = Modifier.fillMaxSize()) {
          CadenceSidebarShell(
            uiState = uiState,
            snackbarHostState = snackbarHostState,
            isSearchVisible = isSearchVisible,
            onToggleSearch = onToggleSearch,
            onSelectSection = onSelectSection,
            onSelectDate = onSelectDate,
            onJumpToToday = onJumpToToday,
            onPreviousMonth = onPreviousMonth,
            onNextMonth = onNextMonth,
            onToggleMonthExpanded = onToggleMonthExpanded,
            onSearchQueryChange = onSearchQueryChange,
            onConnectGoogleCalendar = onRequestCalendarPermission,
            onRequestContactsPermission = onRequestContactsPermission,
            onOpenEvent = onEditEventInGoogleCalendar,
            onConnectGoogleTasks = onConnectGoogleTasks,
            onRefreshGoogleTasks = onRefreshGoogleTasks,
            onSyncGoogleAccounts = onSyncGoogleAccounts,
            onDismissGoogleTasksError = onDismissGoogleTasksError,
            onDismissGoogleCalendarError = onDismissGoogleCalendarError,
            onExecuteSmartAction = onExecuteSmartAction,
            onToggleTaskCompleted = onToggleTaskCompleted,
            onOpenCreationModal = onOpenCreationModal,
            onOpenTaskEditor = onOpenTaskEditor,
            onToggleCalendarVisibility = onToggleCalendarVisibility,
            onSetShowCompletedTasks = onSetShowCompletedTasks,
            onSetUse24HourFormat = onSetUse24HourFormat,
            onSetShowWeekNumbers = onSetShowWeekNumbers,
            onSetUseOriginalCalendarColors = onSetUseOriginalCalendarColors,
            onSetDefaultCalendarId = onSetDefaultCalendarId,
            onDeleteCompletedTask = onDeleteCompletedTask,
            onAddCalendarEventFilter = onAddCalendarEventFilter,
            onUpdateCalendarEventFilter = onUpdateCalendarEventFilter,
            onRemoveCalendarEventFilter = onRemoveCalendarEventFilter,
            onOpenCreateTaskList = onOpenCreateTaskList,
            onOpenCreateCalendar = onOpenCreateCalendar,
            onRenameTaskList = onRenameTaskList,
            onDeleteTaskList = onDeleteTaskList,
            onRenameCalendar = onRenameCalendar,
            onDeleteCalendar = onDeleteCalendar,
            onToggleTaskListCollapsed = onToggleTaskListCollapsed,
            onReorderTaskLists = onReorderTaskLists,
            onRespondToInvitation = onRespondToInvitation,
            onDropScheduleItem = handleScheduleDrop,
            modifier = Modifier
              .width(380.dp)
              .fillMaxHeight()
              .testTag("sidebar_pane"),
          )

          VerticalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
          )

          FullMonthCalendarPane(
            uiState = uiState,
            onSelectDate = onSelectDate,
            onEventClick = onEditEventInGoogleCalendar,
            onTaskClick = onOpenTaskEditor,
            onDropScheduleItem = handleScheduleDrop,
            modifier = Modifier
              .weight(1f)
              .fillMaxHeight(),
          )
        }

        LargeScreenDragOverlay(dragState = dragDropState)
      }
    }
  } else {
    CadenceSidebarShell(
      uiState = uiState,
      snackbarHostState = snackbarHostState,
      isSearchVisible = isSearchVisible,
      onToggleSearch = onToggleSearch,
      onSelectSection = onSelectSection,
      onSelectDate = onSelectDate,
      onJumpToToday = onJumpToToday,
      onPreviousMonth = onPreviousMonth,
      onNextMonth = onNextMonth,
      onToggleMonthExpanded = onToggleMonthExpanded,
      onSearchQueryChange = onSearchQueryChange,
      onConnectGoogleCalendar = onRequestCalendarPermission,
      onRequestContactsPermission = onRequestContactsPermission,
      onOpenEvent = onEditEventInGoogleCalendar,
      onConnectGoogleTasks = onConnectGoogleTasks,
      onRefreshGoogleTasks = onRefreshGoogleTasks,
      onSyncGoogleAccounts = onSyncGoogleAccounts,
      onDismissGoogleTasksError = onDismissGoogleTasksError,
      onDismissGoogleCalendarError = onDismissGoogleCalendarError,
      onExecuteSmartAction = onExecuteSmartAction,
      onToggleTaskCompleted = onToggleTaskCompleted,
      onOpenCreationModal = onOpenCreationModal,
      onOpenTaskEditor = onOpenTaskEditor,
      onToggleCalendarVisibility = onToggleCalendarVisibility,
      onSetShowCompletedTasks = onSetShowCompletedTasks,
      onSetUse24HourFormat = onSetUse24HourFormat,
      onSetShowWeekNumbers = onSetShowWeekNumbers,
      onSetUseOriginalCalendarColors = onSetUseOriginalCalendarColors,
      onSetDefaultCalendarId = onSetDefaultCalendarId,
      onDeleteCompletedTask = onDeleteCompletedTask,
      onAddCalendarEventFilter = onAddCalendarEventFilter,
      onUpdateCalendarEventFilter = onUpdateCalendarEventFilter,
      onRemoveCalendarEventFilter = onRemoveCalendarEventFilter,
      onOpenCreateTaskList = onOpenCreateTaskList,
      onOpenCreateCalendar = onOpenCreateCalendar,
      onRenameTaskList = onRenameTaskList,
      onDeleteTaskList = onDeleteTaskList,
      onRenameCalendar = onRenameCalendar,
      onDeleteCalendar = onDeleteCalendar,
      onToggleTaskListCollapsed = onToggleTaskListCollapsed,
      onReorderTaskLists = onReorderTaskLists,
      onRespondToInvitation = onRespondToInvitation,
      modifier = Modifier.fillMaxSize(),
    )
  }

  val isEditorVisible = uiState.creationMode != null || uiState.editingTask != null || uiState.editingEvent != null
  if (isEditorVisible) {
    val editingTask = uiState.editingTask
    val editingEvent = uiState.editingEvent
    val initialMode = when {
      editingEvent != null -> CreationMode.EVENT
      uiState.creationMode != null -> uiState.creationMode
      else -> CreationMode.TASK
    }
    val isCreatingNew = editingEvent == null && (editingTask == null || editingTask.id == 0L)
    val editorSubtasks = remember(uiState.tasks, editingTask) {
      if (editingTask == null || editingTask.id == 0L) {
        emptyList()
      } else {
        uiState.tasks.filter { it.isChildOf(editingTask) }
          .sortedWith(
            compareBy<TaskItem> { it.isCompleted }
              .thenBy { it.remotePosition ?: "" }
              .thenBy { it.createdAtMillis }
          )
      }
    }

    ScheduleEditorBottomSheet(
      initialMode = initialMode,
      isCreatingNew = isCreatingNew,
      selectedDate = uiState.selectedDate,
      task = editingTask,
      event = editingEvent,
      calendars = uiState.calendars,
      defaultCalendarId = uiState.preferences.defaultCalendarId,
      taskLists = uiState.taskLists,
      hasCalendarPermission = uiState.hasCalendarPermission,
      smartActionExtractor = smartActionExtractor,
      use24HourFormat = uiState.preferences.use24HourFormat,
      onDismiss = onCloseEditor,
      onCreateEvent = onCreateEvent,
      onSaveEvent = onSaveEvent,
      onDeleteEvent = onDeleteEvent,
      onRequestCalendarPermission = onRequestCalendarPermission,
      onSaveTask = onSaveTask,
      onSaveNewTaskWithSubtasks = onSaveNewTaskWithSubtasks,
      onDeleteTask = onDeleteTask,
      onExecuteSmartAction = onExecuteSmartAction,
      subtasks = editorSubtasks,
      onAddSubtask = onAddSubtask,
      onToggleSubtaskCompleted = onToggleTaskCompleted,
      onDeleteSubtask = { sub -> onDeleteTask(sub.id) },
      eventEditError = uiState.eventEditError,
      isSavingEvent = uiState.isSavingEvent,
    )
  }

  if (uiState.isCreateTaskListOpen) {
    CreateTaskListBottomSheet(
      onDismiss = onCloseCreateTaskList,
      onCreateList = onCreateTaskList,
    )
  }

  if (uiState.isCreateCalendarOpen) {
    CreateCalendarBottomSheet(
      onDismiss = onCloseCreateCalendar,
      onCreateCalendar = onCreateCalendar,
    )
  }
  }
}

@Composable
private fun CadenceSidebarShell(
  uiState: AgendaUiState,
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
  onConnectGoogleCalendar: () -> Unit,
  onRequestContactsPermission: () -> Unit,
  onOpenEvent: (CalendarEvent) -> Unit,
  onConnectGoogleTasks: () -> Unit,
  onRefreshGoogleTasks: () -> Unit,
  onSyncGoogleAccounts: () -> Unit,
  onDismissGoogleTasksError: () -> Unit,
  onDismissGoogleCalendarError: () -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenCreationModal: (CreationMode) -> Unit,
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onToggleCalendarVisibility: (Long) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
  onSetUse24HourFormat: (Boolean) -> Unit,
  onSetShowWeekNumbers: (Boolean) -> Unit,
  onSetUseOriginalCalendarColors: (Boolean) -> Unit,
  onSetDefaultCalendarId: (Long) -> Unit,
  onDeleteCompletedTask: (TaskItem) -> Unit,
  onAddCalendarEventFilter: (Long, String) -> Unit,
  onUpdateCalendarEventFilter: (String, Long, String) -> Unit,
  onRemoveCalendarEventFilter: (String) -> Unit,
  onOpenCreateTaskList: () -> Unit,
  onOpenCreateCalendar: () -> Unit,
  onRenameTaskList: (TaskListInfo, String) -> Unit,
  onDeleteTaskList: (TaskListInfo) -> Unit,
  onRenameCalendar: (CalendarAccountInfo, String) -> Unit,
  onDeleteCalendar: (CalendarAccountInfo) -> Unit,
  onToggleTaskListCollapsed: (String) -> Unit,
  onReorderTaskLists: (List<String>) -> Unit,
  onRespondToInvitation: (CalendarEvent, InvitationResponse) -> Unit = { _, _ -> },
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit = { _, _ -> },
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier) {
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
            AgendaPrimaryPane(
              uiState = uiState,
              isSearchVisible = isSearchVisible,
              onToggleSearch = onToggleSearch,
              onSelectDate = onSelectDate,
              onJumpToToday = onJumpToToday,
              onPreviousMonth = onPreviousMonth,
              onNextMonth = onNextMonth,
              onToggleMonthExpanded = onToggleMonthExpanded,
              onSearchQueryChange = onSearchQueryChange,
              onEventClick = onOpenEvent,
              onCreateEvent = { onOpenCreationModal(CreationMode.EVENT) },
              onCreateTask = { onOpenCreationModal(CreationMode.TASK) },
              onTaskClick = { task -> onOpenTaskEditor(task) },
              onToggleTaskCompleted = onToggleTaskCompleted,
              onExecuteSmartAction = onExecuteSmartAction,
              onRespondToInvitation = onRespondToInvitation,
              onDropScheduleItem = onDropScheduleItem,
            )
          }
          AppSection.TASKS -> {
            TasksScreen(
              uiState = uiState,
              onToggleTaskCompleted = onToggleTaskCompleted,
              onOpenTaskEditor = onOpenTaskEditor,
              onRefreshGoogleTasks = onRefreshGoogleTasks,
              onSyncGoogleAccounts = onSyncGoogleAccounts,
              onDismissGoogleTasksError = onDismissGoogleTasksError,
              onExecuteSmartAction = onExecuteSmartAction,
              onDeleteCompletedTask = onDeleteCompletedTask,
              onOpenCreateTaskList = onOpenCreateTaskList,
              onRenameTaskList = onRenameTaskList,
              onDeleteTaskList = onDeleteTaskList,
              onToggleTaskListCollapsed = onToggleTaskListCollapsed,
              onReorderTaskLists = onReorderTaskLists,
              onDropScheduleItem = onDropScheduleItem,
            )
          }
          AppSection.SETTINGS -> {
            SettingsScreen(
              uiState = uiState,
              onConnectGoogleCalendar = onConnectGoogleCalendar,
              onRequestContactsPermission = onRequestContactsPermission,
              onConnectGoogleTasks = onConnectGoogleTasks,
              onSyncGoogleAccounts = onSyncGoogleAccounts,
              onOpenCreateCalendar = onOpenCreateCalendar,
              onRenameCalendar = onRenameCalendar,
              onDeleteCalendar = onDeleteCalendar,
              onDismissGoogleTasksError = onDismissGoogleTasksError,
              onDismissGoogleCalendarError = onDismissGoogleCalendarError,
              onToggleCalendarVisibility = onToggleCalendarVisibility,
              onSetShowCompletedTasks = onSetShowCompletedTasks,
              onSetUse24HourFormat = onSetUse24HourFormat,
              onSetShowWeekNumbers = onSetShowWeekNumbers,
              onSetUseOriginalCalendarColors = onSetUseOriginalCalendarColors,
              onSetDefaultCalendarId = onSetDefaultCalendarId,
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

    Column(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .widthIn(max = 600.dp)
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      PinnedAnytimeDropBanner(
        dragState = LocalLargeScreenDragDropState.current,
        modifier = Modifier.fillMaxWidth(),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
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
            onOpenCreationModal(
              if (uiState.currentSection == AppSection.TASKS) CreationMode.TASK else CreationMode.EVENT,
            )
          },
          shape = CircleShape,
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
          modifier = Modifier
            .size(56.dp)
            .testTag("create_fab"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = if (uiState.currentSection == AppSection.TASKS) {
              "Create task"
            } else {
              "Create event or task"
            },
            modifier = Modifier.size(24.dp),
          )
        }
      }
    }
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

@Composable
private fun AgendaPrimaryPane(
  uiState: AgendaUiState,
  isSearchVisible: Boolean,
  onToggleSearch: (Boolean) -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onJumpToToday: () -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onToggleMonthExpanded: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onEventClick: (CalendarEvent) -> Unit,
  onCreateEvent: () -> Unit,
  onCreateTask: () -> Unit,
  onTaskClick: (TaskItem) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onRespondToInvitation: (CalendarEvent, InvitationResponse) -> Unit = { _, _ -> },
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit = { _, _ -> },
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

  Column(
    modifier = Modifier.fillMaxSize(),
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
      onRespondToInvitation = onRespondToInvitation,
      onCreateEvent = onCreateEvent,
      onCreateTask = onCreateTask,
      onDropScheduleItem = onDropScheduleItem,
      modifier = Modifier
        .weight(1f)
        .padding(horizontal = 16.dp),
    )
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
        keyboardOptions = KeyboardOptions(
          capitalization = KeyboardCapitalization.Sentences,
        ),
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
  onCreateEvent: () -> Unit,
  onCreateTask: () -> Unit,
  onRespondToInvitation: (CalendarEvent, InvitationResponse) -> Unit = { _, _ -> },
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit = { _, _ -> },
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

  val dragDropState = LocalLargeScreenDragDropState.current
  val isDraggingScheduledTask = (dragDropState?.activeDrag?.payload as? DragSchedulePayload.Task)?.task?.dueDate != null

  LazyColumn(
    state = listState,
    modifier = modifier
      .navigationBarsPadding()
      .padding(bottom = 10.dp)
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
          onCreateEvent = onCreateEvent,
          onCreateTask = onCreateTask,
        )
      }
    }

    items(dayBlocks, key = { (date, _, _) -> "day_$date" }) { (date, events, tasks) ->
      DayAgendaSection(
        date = date,
        today = uiState.today,
        events = events,
        tasks = tasks,
        calendars = uiState.calendars,
        hasCalendarPermission = uiState.hasCalendarPermission,
        isGoogleTasksConnected = uiState.isGoogleTasksConnected,
        use24HourFormat = uiState.preferences.use24HourFormat,
        onEventClick = onEventClick,
        onTaskClick = onTaskClick,
        onToggleTaskCompleted = onToggleTaskCompleted,
        onExecuteSmartAction = onExecuteSmartAction,
        onRespondToInvitation = onRespondToInvitation,
        onDropScheduleItem = onDropScheduleItem,
      )
    }

    if (unscheduledTasks.isNotEmpty() || isDraggingScheduledTask) {
      item(key = "unscheduled_tasks_card") {
        val isAnytimeDropHovered = dragDropState?.hoveredTarget == ScheduleDropTarget.AnytimeTasks
        val anytimeOutlineColor = MaterialTheme.colorScheme.tertiary
        val anytimeBg by animateColorAsState(
          targetValue = if (isAnytimeDropHovered) {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
          } else {
            Color.Transparent
          },
          label = "anytime_tasks_drop_bg",
        )
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .scheduleDropTarget(ScheduleDropTarget.AnytimeTasks, priority = 1)
            .clip(RoundedCornerShape(16.dp))
            .background(anytimeBg)
            .drawBehind {
              if (isAnytimeDropHovered) {
                val strokePx = 1.5.dp.toPx()
                val inset = strokePx / 2f
                drawRoundRect(
                  color = anytimeOutlineColor,
                  topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                  size = androidx.compose.ui.geometry.Size(
                    width = (size.width - strokePx).coerceAtLeast(0f),
                    height = (size.height - strokePx).coerceAtLeast(0f),
                  ),
                  cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                  style = Stroke(width = strokePx),
                )
              }
            }
            .padding(vertical = 8.dp)
            .testTag("anytime_tasks_section"),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "Anytime Tasks",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
          if (unscheduledTasks.isEmpty()) {
            Text(
              text = "Drop here to remove due date",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
          unscheduledTasks.forEachIndexed { index, task ->
            if (index > 0) {
              HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier
                  .padding(horizontal = 12.dp)
                  .testTag("anytime_divider_$index"),
              )
            }
            val isEditable = isTaskEditable(task, uiState.isGoogleTasksConnected)
            val isBeingDragged = dragDropState?.isDraggingTask(task.id) == true
            TaskAgendaRow(
              task = task,
              today = uiState.today,
              use24HourFormat = uiState.preferences.use24HourFormat,
              isSelected = false,
              onToggleComplete = { onToggleTaskCompleted(task) },
              onClick = { onTaskClick(task) },
              onSmartAction = onExecuteSmartAction,
              modifier = Modifier
                .graphicsLayer { alpha = if (isBeingDragged) 0.35f else 1f }
                .scheduleDragSource(
                  enabled = isEditable,
                  dragKey = "sidebar_anytime_task_${task.id}",
                  payloadProvider = {
                    DragSchedulePayload.Task(task = task, sourceDate = null)
                  },
                  onDrop = onDropScheduleItem,
                ),
              isSubtask = false,
            )
            task.subtasks.forEach { subtask ->
              TaskAgendaRow(
                task = subtask,
                today = uiState.today,
                use24HourFormat = uiState.preferences.use24HourFormat,
                isSelected = false,
                onToggleComplete = { onToggleTaskCompleted(subtask) },
                onClick = { onTaskClick(subtask) },
                onSmartAction = onExecuteSmartAction,
                isSubtask = true,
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
  calendars: List<CalendarAccountInfo>,
  hasCalendarPermission: Boolean,
  isGoogleTasksConnected: Boolean,
  use24HourFormat: Boolean,
  onEventClick: (CalendarEvent) -> Unit,
  onTaskClick: (TaskItem) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onRespondToInvitation: (CalendarEvent, InvitationResponse) -> Unit = { _, _ -> },
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit,
) {
  val dragDropState = LocalLargeScreenDragDropState.current
  val isDropHovered = dragDropState?.hoveredTarget == ScheduleDropTarget.SidebarDay(date)
  val dropOutlineColor = MaterialTheme.colorScheme.primary
  val sectionBg by animateColorAsState(
    targetValue = if (isDropHovered) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
      Color.Transparent
    },
    label = "sidebar_day_drop_bg_$date",
  )

  val isToday = date == today
  val agendaItems = (events.map { DayAgendaItem.Event(it) } + tasks.map { DayAgendaItem.Task(it) })
    .sortedWith(
      compareBy<DayAgendaItem> { item ->
        when (item) {
          is DayAgendaItem.Event -> if (item.event.allDay) {
            LocalTime.MIN
          } else {
            item.event.agendaSortTimeOn(date)
          }
          is DayAgendaItem.Task -> item.task.dueTime ?: LocalTime.MAX
        }
      }.thenBy { item -> if (item is DayAgendaItem.Event) 0 else 1 },
    )
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .scheduleDropTarget(ScheduleDropTarget.SidebarDay(date), priority = 1)
      .clip(RoundedCornerShape(16.dp))
      .background(sectionBg)
      .drawBehind {
        if (isDropHovered) {
          val strokePx = 1.5.dp.toPx()
          val inset = strokePx / 2f
          drawRoundRect(
            color = dropOutlineColor,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(
              width = (size.width - strokePx).coerceAtLeast(0f),
              height = (size.height - strokePx).coerceAtLeast(0f),
            ),
            cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
            style = Stroke(width = strokePx),
          )
        }
      }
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
      agendaItems.forEachIndexed { index, item ->
        if (index > 0) {
          HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier
              .padding(horizontal = 12.dp)
              .testTag("agenda_divider_${date}_$index"),
          )
        }
        when (item) {
          is DayAgendaItem.Event -> {
            val event = item.event
            val isEditable = isCalendarEventEditable(
              event = event,
              calendars = calendars,
              hasCalendarPermission = hasCalendarPermission,
            )
            val isBeingDragged = dragDropState?.isDraggingEvent(event.id, date) == true
            EventAgendaRow(
              event = event,
              use24HourFormat = use24HourFormat,
              isSelected = false,
              onClick = { onEventClick(event) },
              onSmartAction = onExecuteSmartAction,
              onAcceptInvitation = {
                onRespondToInvitation(event, InvitationResponse.ACCEPTED)
              },
              onDeclineInvitation = {
                onRespondToInvitation(event, InvitationResponse.DECLINED)
              },
              modifier = Modifier
                .graphicsLayer { alpha = if (isBeingDragged) 0.35f else 1f }
                .scheduleDragSource(
                  enabled = isEditable,
                  dragKey = "sidebar_event_${date}_${event.id}",
                  payloadProvider = { DragSchedulePayload.Event(event = event, sourceDate = date) },
                  onDrop = onDropScheduleItem,
                ),
              displayDate = date,
            )
          }
          is DayAgendaItem.Task -> {
            val task = item.task
            val isEditable = isTaskEditable(task, isGoogleTasksConnected)
            val isBeingDragged = dragDropState?.isDraggingTask(task.id) == true
            TaskAgendaRow(
              task = task,
              today = today,
              use24HourFormat = use24HourFormat,
              isSelected = false,
              onToggleComplete = { onToggleTaskCompleted(task) },
              onClick = { onTaskClick(task) },
              onSmartAction = onExecuteSmartAction,
              modifier = Modifier
                .graphicsLayer { alpha = if (isBeingDragged) 0.35f else 1f }
                .scheduleDragSource(
                  enabled = isEditable,
                  dragKey = "sidebar_task_${date}_${task.id}",
                  payloadProvider = { DragSchedulePayload.Task(task = task, sourceDate = date) },
                  onDrop = onDropScheduleItem,
                ),
              isSubtask = false,
            )
            task.subtasks.forEach { subtask ->
              TaskAgendaRow(
                task = subtask,
                today = today,
                use24HourFormat = use24HourFormat,
                isSelected = false,
                onToggleComplete = { onToggleTaskCompleted(subtask) },
                onClick = { onTaskClick(subtask) },
                onSmartAction = onExecuteSmartAction,
                isSubtask = true,
              )
            }
          }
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

private fun formatSelectedDayTitle(date: LocalDate, today: LocalDate): String {
  val prefix = when (date) {
    today -> "Today • "
    today.plusDays(1) -> "Tomorrow • "
    today.minusDays(1) -> "Yesterday • "
    else -> ""
  }
  return "$prefix${date.format(DAY_SECTION_FORMATTER)}"
}
