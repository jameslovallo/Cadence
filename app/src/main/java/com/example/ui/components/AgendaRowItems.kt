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
import com.example.ui.theme.TabularTimeTextStyle
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIME_12H = DateTimeFormatter.ofPattern("h:mm a")
private val TIME_24H = DateTimeFormatter.ofPattern("HH:mm")
private val OVERDUE_DATE_FORMATTER = DateTimeFormatter.ofPattern("MMM d")

@Composable
fun EventAgendaRow(
  event: CalendarEvent,
  use24HourFormat: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
  onSmartAction: (SmartAction) -> Unit,
  modifier: Modifier = Modifier,
) {
  val accentColor = if (event.colorInt != 0) {
    Color(event.colorInt)
  } else {
    MaterialTheme.colorScheme.primary
  }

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
      // No end padding so inline action buttons sit flush against the right edge.
      .padding(start = 12.dp, top = 10.dp, bottom = 10.dp)
      .testTag("event_row_${event.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Muted 3dp calendar indicator pill
    Box(
      modifier = Modifier
        .width(3.dp)
        .height(32.dp)
        .clip(CircleShape)
        .background(accentColor.copy(alpha = 0.85f)),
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

  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(rowBg)
      .clickable(onClick = onClick)
      .padding(start = 2.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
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
        modifier = Modifier.size(22.dp),
      )
    }

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = task.title,
        style = MaterialTheme.typography.bodyLarge.copy(
          fontWeight = FontWeight.Medium,
          textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
        ),
        color = if (task.isCompleted) {
          MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        } else {
          MaterialTheme.colorScheme.onSurface
        },
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      val metaParts = buildList {
        if (isOverdue && task.dueDate != null) {
          add("Overdue • ${task.dueDate.format(OVERDUE_DATE_FORMATTER)}")
        }
        task.dueTime?.let { add(it.format(formatter)) }
        if (task.notes.isNotBlank()) add(task.notes)
      }
      if (metaParts.isNotEmpty()) {
        Text(
          text = metaParts.joinToString(" • "),
          style = MaterialTheme.typography.bodySmall,
          color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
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
