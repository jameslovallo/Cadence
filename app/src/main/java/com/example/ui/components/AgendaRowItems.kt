package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarEvent
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.formatRecurrenceLabel
import com.example.ui.theme.TabularTimeTextStyle
import com.example.ui.theme.rememberEventAccentColor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIME_12H = DateTimeFormatter.ofPattern("h:mm a")
private val TIME_24H = DateTimeFormatter.ofPattern("HH:mm")
private val OVERDUE_DATE_FORMATTER = DateTimeFormatter.ofPattern("MMM d")
private val TASK_DUE_DATE_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")

@Composable
fun EventAgendaRow(
  event: CalendarEvent,
  use24HourFormat: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
  onSmartAction: (SmartAction) -> Unit,
  modifier: Modifier = Modifier,
) {
  val accentColor = rememberEventAccentColor(event.colorInt)

  val rowBg by animateColorAsState(
    targetValue = if (isSelected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
      Color.Transparent
    },
    label = "event_row_bg",
  )

  val zone = ZoneId.systemDefault()
  val formatter = if (use24HourFormat) TIME_24H else TIME_12H
  val startText = if (event.allDay) {
    "All day"
  } else {
    Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalTime().format(formatter)
  }
  val endText = if (event.allDay) {
    ""
  } else {
    Instant.ofEpochMilli(event.endMillis).atZone(zone).toLocalTime().format(formatter)
  }

  // Show up to 2 subtle inline action buttons on the line
  val primaryActions = event.smartActions.take(2)
  val timeTextStyle = TabularTimeTextStyle.copy(
    fontSize = MaterialTheme.typography.bodyLarge.fontSize,
    lineHeight = MaterialTheme.typography.bodyLarge.lineHeight,
  )

  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(rowBg)
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag("event_row_${event.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Muted 3dp calendar indicator pill
    Box(
      modifier = Modifier
        .width(3.dp)
        .height(32.dp)
        .clip(CircleShape)
        .background(accentColor),
    )

    Spacer(modifier = Modifier.width(10.dp))

    Row(
      modifier = Modifier.weight(1f),
      verticalAlignment = Alignment.Top,
    ) {
      // Fixed-width tabular time column
      Column(
        modifier = Modifier.width(64.dp),
      ) {
        Text(
          text = startText,
          style = timeTextStyle,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
        )
        if (endText.isNotEmpty()) {
          Text(
            text = endText,
            style = TabularTimeTextStyle.copy(
              fontSize = MaterialTheme.typography.bodySmall.fontSize,
              lineHeight = MaterialTheme.typography.bodySmall.lineHeight,
              fontWeight = FontWeight.Normal,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
        }
      }

      Spacer(modifier = Modifier.width(6.dp))

      // Event Title & calendar/location subtitle aligned vertically with the times
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = event.title,
          style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val subtitle = event.location.takeIf { it.isNotBlank() } ?: event.calendarName
        if (subtitle.isNotBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    // Subtle inline action buttons
    if (primaryActions.isNotEmpty()) {
      Spacer(modifier = Modifier.width(6.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        primaryActions.forEach { action ->
          SubtleLineActionButton(
            action = action,
            onClick = { onSmartAction(action) },
          )
        }
      }
    }
  }
}

@Composable
fun TaskAgendaRow(
  task: TaskItem,
  today: LocalDate,
  use24HourFormat: Boolean,
  isSelected: Boolean,
  onToggleComplete: () -> Unit,
  onClick: () -> Unit,
  onSmartAction: (SmartAction) -> Unit,
  modifier: Modifier = Modifier,
  isSubtask: Boolean = false,
) {
  val isOverdue = !task.isCompleted && task.dueDate != null && task.dueDate.isBefore(today)
  val rowBg by animateColorAsState(
    targetValue = if (isSelected) {
      MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.3f)
    } else {
      Color.Transparent
    },
    label = "task_row_bg",
  )

  val primaryActions = task.smartActions.take(2)
  val formatter = if (use24HourFormat) TIME_24H else TIME_12H
  // Primary task title starts at 2.dp + 48.dp = 50.dp.
  // For subtasks, an 18.dp checkbox icon centered in a 48.dp touch target starts 15.dp inside
  // the IconButton, so start padding of 35.dp places its circle left edge cleanly at 50.dp.
  val startPadding = if (isSubtask) 35.dp else 2.dp
  val verticalPadding = if (isSubtask) 0.dp else 6.dp
  val checkboxIconSize = if (isSubtask) 18.dp else 22.dp

  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(rowBg)
      .clickable(onClick = onClick)
      .padding(start = startPadding, end = 12.dp, top = verticalPadding, bottom = verticalPadding)
      .testTag("task_row_${task.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(
      onClick = onToggleComplete,
      modifier = Modifier
        .size(48.dp)
        .testTag("task_checkbox_${task.id}"),
    ) {
      Icon(
        imageVector = if (task.isCompleted) {
          Icons.Filled.CheckCircle
        } else {
          Icons.Outlined.RadioButtonUnchecked
        },
        contentDescription = if (task.isCompleted) "Mark task incomplete" else "Complete task",
        tint = if (task.isCompleted) {
          MaterialTheme.colorScheme.tertiary
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
          .size(checkboxIconSize)
          .testTag("task_checkbox_icon_${task.id}"),
      )
    }

    Column(modifier = Modifier.weight(1f)) {
      val baseTitleStyle = if (isSubtask) {
        MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal)
      } else {
        MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
      }
      Text(
        text = task.title,
        style = baseTitleStyle.copy(
          textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
        ),
        color = if (task.isCompleted) {
          MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        } else {
          MaterialTheme.colorScheme.onSurface
        },
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("task_title_${task.id}"),
      )
      val timeText = task.dueTime?.format(formatter)
      val dueLabel = when {
        isOverdue && task.dueDate != null -> {
          val base = "Overdue • ${task.dueDate.format(OVERDUE_DATE_FORMATTER)}"
          if (timeText != null) "$base • $timeText" else base
        }
        task.dueDate != null -> {
          val dayLabel = when (task.dueDate) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> task.dueDate.format(TASK_DUE_DATE_FORMATTER)
          }
          if (timeText != null) "$dayLabel • $timeText" else dayLabel
        }
        timeText != null -> timeText
        else -> null
      }
      val recurrenceLabel = formatRecurrenceLabel(task.recurrenceRule)

      if (dueLabel != null || recurrenceLabel != null) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (dueLabel != null) {
            Text(
              text = dueLabel,
              style = MaterialTheme.typography.bodySmall,
              color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("task_due_${task.id}"),
            )
          }
          if (recurrenceLabel != null) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
              modifier = Modifier.testTag("task_recurring_${task.id}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Repeat,
                contentDescription = "Recurring: $recurrenceLabel",
                tint = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
              )
              Text(
                text = recurrenceLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
      if (task.notes.isNotBlank()) {
        Text(
          text = task.notes,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (primaryActions.isNotEmpty()) {
      Spacer(modifier = Modifier.width(6.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        primaryActions.forEach { action ->
          SubtleLineActionButton(
            action = action,
            onClick = { onSmartAction(action) },
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtleLineActionButton(
  action: SmartAction,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val (icon, tooltipText, compactLabel) = actionVisualSpec(action)

  TooltipBox(
    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
    tooltip = { PlainTooltip { Text(tooltipText) } },
    state = rememberTooltipState(),
  ) {
    Surface(
      onClick = onClick,
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      contentColor = MaterialTheme.colorScheme.primary,
      modifier = modifier
        .height(34.dp)
        .testTag("smart_action_${action.id}"),
    ) {
      Box(
        // Fill the Material minimum touch target width so the pill sits flush with the row edge
        // while keeping a full-size tap area.
        modifier = Modifier.widthIn(min = 48.dp),
        contentAlignment = Alignment.Center,
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 9.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = icon,
            contentDescription = tooltipText,
            modifier = Modifier.size(16.dp),
          )
          if (compactLabel != null) {
            Text(
              text = compactLabel,
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

data class ActionVisualSpec(
  val icon: ImageVector,
  val tooltip: String,
  val compactLabel: String?,
)

fun actionVisualSpec(action: SmartAction): ActionVisualSpec = when (action) {
  is SmartAction.JoinMeeting -> ActionVisualSpec(
    icon = Icons.Outlined.Videocam,
    tooltip = "Join ${action.provider.displayName}",
    compactLabel = action.provider.displayName,
  )
  is SmartAction.NavigateLocation -> ActionVisualSpec(
    icon = Icons.Outlined.Directions,
    tooltip = "Navigate to ${action.address}",
    compactLabel = null,
  )
  is SmartAction.SendEmail -> ActionVisualSpec(
    icon = Icons.Outlined.Email,
    tooltip = "Email ${action.email}",
    compactLabel = null,
  )
  is SmartAction.DialPhone -> ActionVisualSpec(
    icon = Icons.Outlined.Call,
    tooltip = "Call ${action.phoneNumber}",
    compactLabel = null,
  )
  is SmartAction.OpenContact -> ActionVisualSpec(
    icon = Icons.Outlined.Person,
    tooltip = "Open contact ${action.resolvedName ?: action.queryName}",
    compactLabel = null,
  )
  is SmartAction.OpenWebLink -> ActionVisualSpec(
    icon = Icons.AutoMirrored.Outlined.OpenInNew,
    tooltip = "Open link",
    compactLabel = null,
  )
}

fun formatLocalTime(time: LocalTime, use24HourFormat: Boolean): String {
  return time.format(if (use24HourFormat) TIME_24H else TIME_12H)
}
