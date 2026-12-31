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


private val DAY_SECTION_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")

@Composable
internal fun AgendaStreamList(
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
            .clip(MaterialTheme.shapes.medium)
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
          verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
          Text(
            text = "Anytime Tasks",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
          )
          if (unscheduledTasks.isEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Drop here to remove due date",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
          }
          unscheduledTasks.forEachIndexed { index, task ->
            if (index > 0) {
              Spacer(modifier = Modifier.height(2.dp))
              HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier
                  .padding(horizontal = 16.dp)
                  .testTag("anytime_divider_$index"),
              )
              Spacer(modifier = Modifier.height(2.dp))
            } else {
              Spacer(modifier = Modifier.height(4.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
      .clip(MaterialTheme.shapes.medium)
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
    verticalArrangement = Arrangement.spacedBy(0.dp),
  ) {
    Row(
      modifier = Modifier
        .padding(horizontal = 16.dp)
        .fillMaxWidth()
        .padding(vertical = 6.dp),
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
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Nothing scheduled",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
    } else {
      Spacer(modifier = Modifier.height(4.dp))
      agendaItems.forEachIndexed { index, item ->
        if (index > 0) {
          Spacer(modifier = Modifier.height(2.dp))
          HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier
              .padding(horizontal = 16.dp)
              .testTag("agenda_divider_${date}_$index"),
          )
          Spacer(modifier = Modifier.height(2.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
      .padding(horizontal = 16.dp, vertical = 24.dp),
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
