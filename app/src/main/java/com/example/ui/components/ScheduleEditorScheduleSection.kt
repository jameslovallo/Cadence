package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.formatRecurrenceLabel
import java.time.LocalDate
import java.time.LocalTime

@Composable
internal fun ScheduleEditorScheduleSection(
  isTaskMode: Boolean,
  isEventMode: Boolean,
  isEventEditable: Boolean,
  isAllDay: Boolean,
  onAllDayChange: (Boolean) -> Unit,
  startDate: LocalDate?,
  endDate: LocalDate,
  startTime: LocalTime?,
  endTime: LocalTime,
  use24HourFormat: Boolean,
  recurrenceRule: String?,
  onStartDateClick: () -> Unit,
  onStartTimeClick: () -> Unit,
  onEndDateClick: () -> Unit,
  onEndTimeClick: () -> Unit,
  onRepeatClick: () -> Unit,
) {
  // Schedule Block: All-day switch, Start/End dates & times, Repeat
  Column(modifier = Modifier.fillMaxWidth()) {
    ModalIconRow(icon = Icons.Outlined.Schedule) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "All-day",
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
          checked = isAllDay,
          enabled = isTaskMode || isEventEditable,
          onCheckedChange = onAllDayChange,
          thumbContent = if (isAllDay) {
            {
              Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            }
          } else {
            null
          },
          modifier = Modifier.testTag("editor_all_day_switch"),
        )
      }
    }

    // Start Date & Start Time row
    DateTimeInlineRow(
      dateText = startDate?.format(ModalDateFormatter) ?: "Add date",
      isDatePlaceholder = startDate == null,
      timeText = if (isTaskMode) {
        startTime?.let { formatLocalTime(it, use24HourFormat) } ?: "Add time"
      } else {
        formatLocalTime(startTime ?: LocalTime.of(9, 0), use24HourFormat)
      },
      isTimePlaceholder = isTaskMode && startTime == null,
      showTime = !isAllDay,
      enabled = isTaskMode || isEventEditable,
      onDateClick = onStartDateClick,
      onTimeClick = onStartTimeClick,
      dateTag = "editor_start_date_button",
      timeTag = "editor_start_time_button",
    )

    // End Date & End Time row (Event mode)
    AnimatedVisibility(
      visible = isEventMode,
      enter = expandVertically(spring()),
      exit = shrinkVertically(spring()),
    ) {
      DateTimeInlineRow(
        dateText = endDate.format(ModalDateFormatter),
        isDatePlaceholder = false,
        timeText = formatLocalTime(endTime, use24HourFormat),
        isTimePlaceholder = false,
        showTime = !isAllDay,
        enabled = isEventEditable,
        onDateClick = onEndDateClick,
        onTimeClick = onEndTimeClick,
        dateTag = "editor_end_date_button",
        timeTag = "editor_end_time_button",
      )
    }

    // Repeat row (All modes)
    ModalIconRow(
      icon = Icons.Outlined.Repeat,
      onClick = if (isTaskMode || isEventEditable) onRepeatClick else null,
      modifier = Modifier.testTag("editor_repeat_row"),
    ) {
      Text(
        text = formatRecurrenceLabel(recurrenceRule) ?: "Does not repeat",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}
