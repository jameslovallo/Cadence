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
import androidx.compose.foundation.layout.BoxWithConstraints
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

private const val LARGE_SCREEN_MIN_WIDTH_DP = 1200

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
  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isLargeScreen = maxWidth >= LARGE_SCREEN_MIN_WIDTH_DP.dp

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

