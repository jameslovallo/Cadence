package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.CalendarEvent
import com.example.domain.model.GoogleCalendarColors
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskNotesCodec
import com.example.domain.model.computeDailyStreak
import com.example.domain.model.formatRecurrenceLabel
import com.example.domain.model.isDailyRecurrence
import com.example.domain.model.presentAgendaEvent
import com.example.ui.theme.CadenceTheme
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

enum class MultiDayPosition {
  SINGLE_DAY,
  FIRST_DAY,
  MIDDLE_DAY,
  LAST_DAY,
}

fun CalendarEvent.multiDayPositionOn(
  displayDate: LocalDate?,
  zone: ZoneId = ZoneId.systemDefault(),
): MultiDayPosition {
  if (displayDate == null) return MultiDayPosition.SINGLE_DAY
  val eventStartDate = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
  val effectiveEndMillis = if (endMillis > startMillis) endMillis - 1 else startMillis
  val eventEndDate = Instant.ofEpochMilli(effectiveEndMillis).atZone(zone).toLocalDate()
  if (!eventEndDate.isAfter(eventStartDate)) return MultiDayPosition.SINGLE_DAY
  return when {
    !displayDate.isAfter(eventStartDate) -> MultiDayPosition.FIRST_DAY
    !displayDate.isBefore(eventEndDate) -> MultiDayPosition.LAST_DAY
    else -> MultiDayPosition.MIDDLE_DAY
  }
}

fun CalendarEvent.agendaSortTimeOn(
  displayDate: LocalDate,
  zone: ZoneId = ZoneId.systemDefault(),
): LocalTime = when (multiDayPositionOn(displayDate, zone)) {
  MultiDayPosition.MIDDLE_DAY -> LocalTime.MIN
  MultiDayPosition.LAST_DAY -> Instant.ofEpochMilli(endMillis).atZone(zone).toLocalTime()
  MultiDayPosition.SINGLE_DAY, MultiDayPosition.FIRST_DAY ->
    Instant.ofEpochMilli(startMillis).atZone(zone).toLocalTime()
}

fun formatEventTimeSummary(
  event: CalendarEvent,
  displayDate: LocalDate?,
  use24HourFormat: Boolean,
  zone: ZoneId = ZoneId.systemDefault(),
): String {
  if (event.allDay) return "All day"
  val formatter = if (use24HourFormat) TIME_24H else TIME_12H
  val startTimeText = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalTime().format(formatter)
  val endTimeText = Instant.ofEpochMilli(event.endMillis).atZone(zone).toLocalTime().format(formatter)
  return when (event.multiDayPositionOn(displayDate, zone)) {
    MultiDayPosition.SINGLE_DAY -> "$startTimeText – $endTimeText"
    MultiDayPosition.FIRST_DAY -> "Starts at $startTimeText"
    MultiDayPosition.MIDDLE_DAY -> "All day"
    MultiDayPosition.LAST_DAY -> "Ends at $endTimeText"
  }
}

@Composable
fun EventAgendaRow(
  event: CalendarEvent,
  use24HourFormat: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
  onSmartAction: (SmartAction) -> Unit,
  modifier: Modifier = Modifier,
  displayDate: LocalDate? = null,
  onAcceptInvitation: (() -> Unit)? = null,
  onDeclineInvitation: (() -> Unit)? = null,
) {
  val accentColor = rememberEventAccentColor(event.colorInt)
  val eventPresentation = remember(event.title, event.calendarName) {
    presentAgendaEvent(event.title, event.calendarName)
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
  val multiDayPosition = event.multiDayPositionOn(displayDate, zone)
  val timeSummary = formatEventTimeSummary(event, displayDate, use24HourFormat, zone)
  val subtitle = event.location.takeIf { it.isNotBlank() } ?: eventPresentation.calendarName

  // Show up to 2 subtle inline action buttons on the line
  val primaryActions = event.smartActions.take(2)

  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .background(rowBg)
      .clickable(onClick = onClick)
      .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
      .testTag("event_row_${event.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Solid calendar color circle matching the rendered check circle in task rows
    // (RadioButtonUnchecked draws a 20/24-scale circle inside its 22.dp icon box ≈ 18.dp).
    // Keep the visible icon flush with the 16.dp gutter, then leave a 16.dp gap before the
    // text: the visible circle is 18.dp wide, so the leading slot is 36.dp wide.
    Box(
      modifier = Modifier.size(width = 36.dp, height = 48.dp),
      contentAlignment = Alignment.CenterStart,
    ) {
      Box(
        modifier = Modifier.size(22.dp),
        contentAlignment = Alignment.Center,
      ) {
        val emoji = eventPresentation.emoji
        if (emoji != null) {
          Text(
            text = emoji,
            fontSize = 20.sp,
            modifier = Modifier
              .alpha(if (event.isCancelled) 0.45f else 1f)
              .testTag("event_indicator_${event.id}_${multiDayPosition.name.lowercase()}"),
          )
        } else {
          val indicatorColor = if (event.isCancelled) {
            accentColor.copy(alpha = 0.45f)
          } else {
            accentColor
          }
          Box(
            modifier = Modifier
              .size(18.dp)
              .clip(CircleShape)
              .background(indicatorColor)
              .testTag("event_indicator_${event.id}_${multiDayPosition.name.lowercase()}"),
          )
        }
      }
    }

    Column(modifier = Modifier.weight(1f)) {
      val detailsColor = if (event.isCancelled) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
      } else {
        MaterialTheme.colorScheme.onSurfaceVariant
      }
      Text(
        text = eventPresentation.title,
        style = MaterialTheme.typography.bodyLarge.copy(
          fontWeight = FontWeight.SemiBold,
          textDecoration = if (event.isCancelled) TextDecoration.LineThrough else TextDecoration.None,
        ),
        color = if (event.isCancelled) {
          MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        } else {
          MaterialTheme.colorScheme.onSurface
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("event_title_${event.id}"),
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.testTag("event_details_${event.id}"),
      ) {
        Text(
          text = timeSummary,
          style = MaterialTheme.typography.bodySmall,
          color = detailsColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .then(if (subtitle.isBlank()) Modifier.weight(1f, fill = false) else Modifier)
            .testTag("event_time_${event.id}"),
        )
        if (subtitle.isNotBlank()) {
          Text(
            text = "•",
            style = MaterialTheme.typography.bodySmall,
            color = detailsColor,
            maxLines = 1,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = detailsColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .weight(1f, fill = false)
              .testTag("event_subtitle_${event.id}"),
          )
        }
      }
    }

    // Invitation response buttons and subtle inline smart action buttons
    val showInvitationActions = event.isAwaitingInvitationResponse &&
      (onAcceptInvitation != null || onDeclineInvitation != null)
    if (showInvitationActions || primaryActions.isNotEmpty()) {
      // Match the 16.dp gap between the left status circle and the text.
      Spacer(modifier = Modifier.width(16.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (showInvitationActions) {
          onAcceptInvitation?.let { onAccept ->
            InvitationActionButton(
              icon = Icons.Rounded.Check,
              contentDescription = "Accept invitation",
              tint = MaterialTheme.colorScheme.primary,
              testTag = "event_accept_invitation_${event.id}",
              onClick = onAccept,
            )
          }
          onDeclineInvitation?.let { onDecline ->
            InvitationActionButton(
              icon = Icons.Rounded.Close,
              contentDescription = "Decline invitation",
              tint = MaterialTheme.colorScheme.error,
              testTag = "event_decline_invitation_${event.id}",
              onClick = onDecline,
            )
          }
        }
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
private fun InvitationActionButton(
  icon: ImageVector,
  contentDescription: String,
  tint: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  TooltipBox(
    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
    tooltip = { PlainTooltip { Text(contentDescription) } },
    state = rememberTooltipState(),
  ) {
    Surface(
      onClick = onClick,
      shape = MaterialTheme.shapes.small,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      contentColor = tint,
      modifier = modifier
        .height(34.dp)
        .testTag(testTag),
    ) {
      Box(
        modifier = Modifier.widthIn(min = 48.dp),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = contentDescription,
          modifier = Modifier.size(18.dp),
        )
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
  showListName: Boolean = true,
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
  // Rows use 16.dp horizontal padding so the content stays on the 16.dp screen margin and
  // trailing action buttons end at that margin instead of the screen edge. The primary
  // checkbox aligns to the content start so its visible circle sits flush with the day
  // heading edge. The leading slot is the 18.dp visible circle plus a 16.dp gap to the text
  // (plus the 2.dp inset inside the icon box), so the primary title starts at 52.dp.
  // Subtasks align their 18.dp checkbox icon with the parent title at 52.dp: an 18.dp
  // checkbox centered in a 50.dp slot starts 16.dp inside it, so start padding of 36.dp
  // places its icon left edge at 52.dp and leaves a 16.dp gap to its title at 86.dp.
  val startPadding = if (isSubtask) 36.dp else 16.dp
  val verticalPadding = if (isSubtask) 0.dp else 6.dp
  val checkboxIconSize = if (isSubtask) 18.dp else 22.dp
  val checkboxSlotWidth = if (isSubtask) 50.dp else 36.dp

  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .background(rowBg)
      .clickable(onClick = onClick)
      .padding(start = startPadding, end = 16.dp, top = verticalPadding, bottom = verticalPadding)
      .testTag("task_row_${task.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.size(width = checkboxSlotWidth, height = 48.dp),
      contentAlignment = if (isSubtask) Alignment.Center else Alignment.CenterStart,
    ) {
      // Keep the press highlight inside the ring itself, not a 48.dp circle.
      // Modifier.clickable still expands the touch target to 48.dp around this box.
      val checkboxInteractionSource = remember { MutableInteractionSource() }
      val isCheckboxPressed by checkboxInteractionSource.collectIsPressedAsState()
      val checkboxHighlightAlpha by animateFloatAsState(
        targetValue = if (isCheckboxPressed) 0.12f else 0f,
        label = "task_checkbox_highlight",
      )
      Box(
        modifier = Modifier
          .size(checkboxIconSize)
          .clip(CircleShape)
          .clickable(
            interactionSource = checkboxInteractionSource,
            indication = null,
            role = Role.Checkbox,
            onClick = onToggleComplete,
          )
          .testTag("task_checkbox_${task.id}"),
        contentAlignment = Alignment.Center,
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
        // Draw the press highlight above the icon so the ring cannot hide it.
        Box(
          modifier = Modifier
            .matchParentSize()
            .background(
              color = MaterialTheme.colorScheme.onSurface.copy(alpha = checkboxHighlightAlpha),
              shape = CircleShape,
            ),
        )
      }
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
      val timeLabel = task.dueTime?.format(formatter)
      val dateLabel = if (task.dueTime == null) {
        task.dueDate?.let { dueDate ->
          if (isOverdue) {
            "Overdue • ${dueDate.format(OVERDUE_DATE_FORMATTER)}"
          } else {
            when (dueDate) {
              today -> "Today"
              today.plusDays(1) -> "Tomorrow"
              today.minusDays(1) -> "Yesterday"
              else -> dueDate.format(TASK_DUE_DATE_FORMATTER)
            }
          }
        }
      } else {
        null
      }
      val recurrenceLabel = formatRecurrenceLabel(task.recurrenceRule)
      val isDaily = isDailyRecurrence(task.recurrenceRule)
      val streakDays = if (isDaily) {
        computeDailyStreak(
          recurrenceRule = task.recurrenceRule,
          lastCompletedDate = task.lastCompletedDate,
          streakCount = task.streakCount,
          today = today,
        )
      } else {
        0
      }
      val cleanNotes = TaskNotesCodec.parse(task.notes).userNotes.trim().replace(Regex("\\s+"), " ")
      val listLabel = if (showListName) task.listName.trim() else ""
      val hasTrailingDetails =
        dateLabel != null || recurrenceLabel != null || isDaily || cleanNotes.isNotEmpty()

      if (timeLabel != null || listLabel.isNotEmpty() || hasTrailingDetails) {
        // Details order: time, repeat/streak, list, date, notes.
        val hasRepeat = recurrenceLabel != null || isDaily
        val hasList = listLabel.isNotEmpty()
        val hasDate = dateLabel != null
        val hasNotes = cleanNotes.isNotEmpty()
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
          modifier = Modifier.testTag("task_details_${task.id}"),
        ) {
          if (timeLabel != null) {
            Text(
              text = timeLabel,
              style = MaterialTheme.typography.bodySmall,
              color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .then(
                  if (!hasRepeat && !hasList && !hasDate && !hasNotes) {
                    Modifier.weight(1f, fill = false)
                  } else {
                    Modifier
                  },
                )
                .testTag("task_due_${task.id}"),
            )
            if (hasRepeat || hasList || hasDate || hasNotes) {
              Text(
                text = "•",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
          if (recurrenceLabel != null && !isDaily) {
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
            if (hasList || hasDate || hasNotes) {
              Text(
                text = "•",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
          if (isDaily) {
            // Use the Google Calendar Mango color with the same theme resolution as calendar colors.
            val streakIconTint = rememberEventAccentColor(
              GoogleCalendarColors.findById("6")?.colorInt ?: 0,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
              modifier = Modifier.testTag("task_recurring_${task.id}"),
            ) {
              Icon(
                painter = painterResource(id = R.drawable.ic_mode_heat),
                contentDescription = "Daily streak",
                tint = streakIconTint,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "$streakDays",
                style = MaterialTheme.typography.bodySmall,
                color = if (streakDays > 0) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                modifier = Modifier.testTag("task_streak_${task.id}"),
              )
            }
            if (hasList || hasDate || hasNotes) {
              Text(
                text = "•",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
          if (hasList) {
            Text(
              text = listLabel,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .then(
                  if (!hasDate && !hasNotes) {
                    Modifier.weight(1f, fill = false)
                  } else {
                    Modifier
                  },
                )
                .testTag("task_list_${task.id}"),
            )
            if (hasDate || hasNotes) {
              Text(
                text = "•",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
          if (dateLabel != null) {
            Text(
              text = dateLabel,
              style = MaterialTheme.typography.bodySmall,
              color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .then(
                  if (!hasNotes) {
                    Modifier.weight(1f, fill = false)
                  } else {
                    Modifier
                  },
                )
                .testTag("task_due_${task.id}"),
            )
            if (hasNotes) {
              Text(
                text = "•",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
          if (hasNotes) {
            Text(
              text = cleanNotes,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .weight(1f, fill = false)
                .testTag("task_notes_${task.id}"),
            )
          }
        }
      }
    }

    if (primaryActions.isNotEmpty()) {
      // Match the 16.dp gap between the left status circle and the text.
      Spacer(modifier = Modifier.width(16.dp))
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
      shape = MaterialTheme.shapes.small,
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
    compactLabel = null,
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

@Preview(showBackground = true)
@Composable
private fun EventAgendaRowPreview() {
  CadenceTheme(dynamicColor = false) {
    EventAgendaRow(
      event = CalendarEvent(
        id = 1L,
        calendarId = 1L,
        calendarName = "Work",
        title = "Team sync",
        description = "",
        location = "Room 4",
        startMillis = 1_797_350_400_000L,
        endMillis = 1_797_354_000_000L,
        allDay = false,
        colorInt = 0xFF039BE5.toInt(),
      ),
      use24HourFormat = false,
      isSelected = false,
      onClick = {},
      onSmartAction = {},
      displayDate = LocalDate.of(2026, 12, 16),
    )
  }
}

@Preview(showBackground = true)
@Composable
private fun TaskAgendaRowPreview() {
  CadenceTheme(dynamicColor = false) {
    TaskAgendaRow(
      task = TaskItem(
        id = 2L,
        title = "Buy milk",
        notes = "",
        dueDate = LocalDate.of(2026, 12, 16),
        dueTime = LocalTime.of(9, 0),
        isCompleted = false,
        listName = "My Tasks",
        createdAtMillis = 1L,
      ),
      today = LocalDate.of(2026, 12, 16),
      use24HourFormat = false,
      isSelected = false,
      onToggleComplete = {},
      onClick = {},
      onSmartAction = {},
    )
  }
}
