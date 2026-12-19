package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import com.example.domain.model.organizeTasksWithSubtasks
import com.example.ui.agenda.AgendaUiState
import com.example.ui.theme.rememberEventAccentColor
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

private val COMPACT_TIME_12H = DateTimeFormatter.ofPattern("h:mm a")
private val COMPACT_TIME_24H = DateTimeFormatter.ofPattern("HH:mm")

private sealed interface CalendarDayEntry {
  val sortTime: LocalTime
  val typeRank: Int

  data class Event(val event: CalendarEvent, override val sortTime: LocalTime) : CalendarDayEntry {
    override val typeRank: Int = 0
  }

  data class Task(val task: TaskItem, override val sortTime: LocalTime) : CalendarDayEntry {
    override val typeRank: Int = 1
  }
}

@Composable
fun FullMonthCalendarPane(
  uiState: AgendaUiState,
  onSelectDate: (LocalDate) -> Unit,
  onEventClick: (CalendarEvent) -> Unit,
  onTaskClick: (TaskItem) -> Unit = {},
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit = { _, _ -> },
  modifier: Modifier = Modifier,
) {
  val visibleMonth = uiState.visibleMonth
  val today = uiState.today
  val selectedDate = uiState.selectedDate
  val showWeekNumbers = uiState.preferences.showWeekNumbers
  val use24HourFormat = uiState.preferences.use24HourFormat
  val weekFields = remember { WeekFields.of(DayOfWeek.SUNDAY, 1) }

  val tasksByDate = remember(uiState.tasks) {
    organizeTasksWithSubtasks(uiState.tasks)
      .filter { !it.isSubtask && it.dueDate != null }
      .groupBy { it.dueDate!! }
  }

  val weeks = remember(visibleMonth) {
    val firstOfMonth = visibleMonth.atDay(1)
    val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    val allWeeks = List(42) { offset -> gridStart.plusDays(offset.toLong()) }.chunked(7)
    if (allWeeks.size == 6 && allWeeks.last().all { YearMonth.from(it) != visibleMonth }) {
      allWeeks.dropLast(1)
    } else {
      allWeeks
    }
  }

  val dayNames = remember {
    listOf(
      DayOfWeek.SUNDAY,
      DayOfWeek.MONDAY,
      DayOfWeek.TUESDAY,
      DayOfWeek.WEDNESDAY,
      DayOfWeek.THURSDAY,
      DayOfWeek.FRIDAY,
      DayOfWeek.SATURDAY,
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.surface)
      .statusBarsPadding()
      .navigationBarsPadding()
      .testTag("full_month_calendar"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (showWeekNumbers) {
        Text(
          text = "W",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          textAlign = TextAlign.Center,
          modifier = Modifier.width(28.dp),
        )
      }
      dayNames.forEach { dow ->
        Text(
          text = dow.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
      }
    }

    HorizontalDivider(
      thickness = 0.5.dp,
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )

    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      weeks.forEachIndexed { weekIndex, week ->
        Row(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          if (showWeekNumbers) {
            val weekNum = week.first().get(weekFields.weekOfWeekBasedYear())
            Box(
              modifier = Modifier
                .width(28.dp)
                .fillMaxHeight()
                .padding(top = 6.dp),
              contentAlignment = Alignment.TopCenter,
            ) {
              Text(
                text = weekNum.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
              )
            }
            VerticalDivider(
              thickness = 0.5.dp,
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
          }

          week.forEachIndexed { dayIndex, date ->
            val inCurrentMonth = YearMonth.from(date) == visibleMonth
            val isToday = date == today
            val isSelected = date == selectedDate
            val dayEvents = uiState.eventsByDate[date].orEmpty()
            val dayTasks = tasksByDate[date].orEmpty()

            FullCalendarDayCell(
              date = date,
              inCurrentMonth = inCurrentMonth,
              isToday = isToday,
              isSelected = isSelected,
              events = dayEvents,
              tasks = dayTasks,
              calendars = uiState.calendars,
              hasCalendarPermission = uiState.hasCalendarPermission,
              isGoogleTasksConnected = uiState.isGoogleTasksConnected,
              use24HourFormat = use24HourFormat,
              onSelectDate = { onSelectDate(date) },
              onEventClick = onEventClick,
              onTaskClick = onTaskClick,
              onDropScheduleItem = onDropScheduleItem,
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            )

            if (dayIndex < week.lastIndex) {
              VerticalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
              )
            }
          }
        }

        if (weekIndex < weeks.lastIndex) {
          HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
          )
        }
      }
    }
  }
}

@Composable
private fun FullCalendarDayCell(
  date: LocalDate,
  inCurrentMonth: Boolean,
  isToday: Boolean,
  isSelected: Boolean,
  events: List<CalendarEvent>,
  tasks: List<TaskItem>,
  calendars: List<CalendarAccountInfo>,
  hasCalendarPermission: Boolean,
  isGoogleTasksConnected: Boolean,
  use24HourFormat: Boolean,
  onSelectDate: () -> Unit,
  onEventClick: (CalendarEvent) -> Unit,
  onTaskClick: (TaskItem) -> Unit,
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit,
  modifier: Modifier = Modifier,
) {
  val dragState = LocalLargeScreenDragDropState.current
  val isDropHovered = dragState?.hoveredTarget == ScheduleDropTarget.DayCell(date)
  val dropHighlightOutline = MaterialTheme.colorScheme.primary

  val targetCellBg = when {
    isDropHovered -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    !inCurrentMonth -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.45f)
    else -> Color.Transparent
  }
  val cellBg by animateColorAsState(targetValue = targetCellBg, label = "calendar_day_bg_$date")

  val entries = remember(events, tasks, date) {
    (events.map { event ->
      val sortTime = if (event.allDay) LocalTime.MIN else event.agendaSortTimeOn(date)
      CalendarDayEntry.Event(event, sortTime)
    } + tasks.map { task ->
      CalendarDayEntry.Task(task, task.dueTime ?: LocalTime.MAX)
    }).sortedWith(
      compareBy<CalendarDayEntry> { it.sortTime }
        .thenBy { it.typeRank },
    )
  }

  BoxWithConstraints(
    modifier = modifier
      .scheduleDropTarget(ScheduleDropTarget.DayCell(date), priority = 2)
      .background(cellBg)
      .drawBehind {
        if (isDropHovered) {
          val strokeWidthPx = 2.dp.toPx()
          val inset = strokeWidthPx / 2f
          drawRoundRect(
            color = dropHighlightOutline,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(
              width = (size.width - strokeWidthPx).coerceAtLeast(0f),
              height = (size.height - strokeWidthPx).coerceAtLeast(0f),
            ),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = Stroke(width = strokeWidthPx),
          )
        }
      }
      .clickable(onClick = onSelectDate)
      .padding(horizontal = 4.dp, vertical = 4.dp)
      .testTag("large_calendar_day_$date"),
  ) {
    val availableForItems = (maxHeight - 28.dp).coerceAtLeast(0.dp)
    val maxSlots = (availableForItems / 22.dp).toInt().coerceAtLeast(0)

    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(
              when {
                isToday -> MaterialTheme.colorScheme.primary
                isSelected -> MaterialTheme.colorScheme.primaryContainer
                else -> Color.Transparent
              },
            ),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = date.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelMedium.copy(
              fontWeight = if (isToday || isSelected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = when {
              isToday -> MaterialTheme.colorScheme.onPrimary
              isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
              inCurrentMonth -> MaterialTheme.colorScheme.onSurface
              else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            },
          )
        }
      }

      if (maxSlots > 0 && entries.isNotEmpty()) {
        val showOverflow = entries.size > maxSlots
        val visibleEntries = if (showOverflow) {
          entries.take((maxSlots - 1).coerceAtLeast(1))
        } else {
          entries
        }
        visibleEntries.forEach { entry ->
          when (entry) {
            is CalendarDayEntry.Event -> {
              val event = entry.event
              val isEditable = isCalendarEventEditable(
                event = event,
                calendars = calendars,
                hasCalendarPermission = hasCalendarPermission,
              )
              FullCalendarEventPill(
                event = event,
                date = date,
                use24HourFormat = use24HourFormat,
                isEditable = isEditable,
                isBeingDragged = dragState?.isDraggingEvent(event.id, date) == true,
                onClick = { onEventClick(event) },
                onDropScheduleItem = onDropScheduleItem,
              )
            }
            is CalendarDayEntry.Task -> {
              val task = entry.task
              val isEditable = isTaskEditable(
                task = task,
                isGoogleTasksConnected = isGoogleTasksConnected,
              )
              FullCalendarTaskPill(
                task = task,
                date = date,
                use24HourFormat = use24HourFormat,
                isEditable = isEditable,
                isBeingDragged = dragState?.isDraggingTask(task.id) == true,
                onClick = { onTaskClick(task) },
                onDropScheduleItem = onDropScheduleItem,
              )
            }
          }
        }
        if (showOverflow) {
          val remaining = entries.size - visibleEntries.size
          Text(
            text = "+$remaining more",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun FullCalendarEventPill(
  event: CalendarEvent,
  date: LocalDate,
  use24HourFormat: Boolean,
  isEditable: Boolean,
  isBeingDragged: Boolean,
  onClick: () -> Unit,
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit,
) {
  val accentColor = rememberEventAccentColor(event.colorInt)
  val zone = ZoneId.systemDefault()
  val formatter = if (use24HourFormat) COMPACT_TIME_24H else COMPACT_TIME_12H
  val timePrefix = if (event.allDay) {
    null
  } else {
    val startDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
    if (startDate == date) {
      Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalTime().format(formatter)
    } else {
      null
    }
  }
  val label = if (timePrefix != null) "$timePrefix ${event.title}" else event.title

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(20.dp)
      .graphicsLayer { alpha = if (isBeingDragged) 0.35f else 1f }
      .clip(MaterialTheme.shapes.extraSmall)
      .background(accentColor.copy(alpha = if (event.isCancelled) 0.08f else 0.16f))
      .scheduleDragSource(
        enabled = isEditable,
        dragKey = "cal_event_${date}_${event.id}",
        payloadProvider = { DragSchedulePayload.Event(event = event, sourceDate = date) },
        onDrop = onDropScheduleItem,
      )
      .clickable(onClick = onClick)
      .padding(horizontal = 4.dp)
      .testTag("large_calendar_event_${date}_${event.id}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Box(
      modifier = Modifier
        .width(3.dp)
        .height(12.dp)
        .clip(MaterialTheme.shapes.extraSmall)
        .background(if (event.isCancelled) accentColor.copy(alpha = 0.45f) else accentColor),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(
        textDecoration = if (event.isCancelled) TextDecoration.LineThrough else TextDecoration.None,
      ),
      color = if (event.isCancelled) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
      } else {
        MaterialTheme.colorScheme.onSurface
      },
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun FullCalendarTaskPill(
  task: TaskItem,
  date: LocalDate,
  use24HourFormat: Boolean,
  isEditable: Boolean,
  isBeingDragged: Boolean,
  onClick: () -> Unit,
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit,
) {
  val formatter = if (use24HourFormat) COMPACT_TIME_24H else COMPACT_TIME_12H
  val timePrefix = task.dueTime?.format(formatter)
  val label = if (timePrefix != null) "$timePrefix ${task.title}" else task.title

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(20.dp)
      .graphicsLayer { alpha = if (isBeingDragged) 0.35f else 1f }
      .clip(MaterialTheme.shapes.extraSmall)
      .background(
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (task.isCompleted) 0.25f else 0.5f),
      )
      .scheduleDragSource(
        enabled = isEditable,
        dragKey = "cal_task_${date}_${task.id}",
        payloadProvider = { DragSchedulePayload.Task(task = task, sourceDate = date) },
        onDrop = onDropScheduleItem,
      )
      .clickable(onClick = onClick)
      .padding(horizontal = 4.dp)
      .testTag("large_calendar_task_${date}_${task.id}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Icon(
      imageVector = if (task.isCompleted) {
        Icons.Filled.CheckCircle
      } else {
        Icons.Outlined.RadioButtonUnchecked
      },
      contentDescription = null,
      tint = if (task.isCompleted) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
      } else {
        MaterialTheme.colorScheme.tertiary
      },
      modifier = Modifier.size(11.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(
        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
      ),
      color = if (task.isCompleted) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
      } else {
        MaterialTheme.colorScheme.onSurface
      },
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
