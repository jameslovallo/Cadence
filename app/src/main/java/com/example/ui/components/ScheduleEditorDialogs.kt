package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.TaskListInfo
import com.example.domain.model.formatRecurrenceLabel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

internal val REPEAT_RULE_OPTIONS: List<Pair<String?, String>> = listOf(
  null to "Does not repeat",
  "Daily" to "Daily",
  "Weekdays" to "Weekdays",
  "Weekly" to "Weekly",
  "Monthly" to "Monthly",
  "Yearly" to "Yearly",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorDatePickerDialog(
  initialDate: LocalDate?,
  allowClear: Boolean,
  onConfirm: (LocalDate?) -> Unit,
  onDismiss: () -> Unit,
) {
  val initialMillis = (initialDate ?: LocalDate.now())
    .atStartOfDay(ZoneOffset.UTC)
    .toInstant()
    .toEpochMilli()
  val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

  DatePickerDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      TextButton(
        onClick = {
          val selected = datePickerState.selectedDateMillis?.let { millis ->
            Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
          }
          onConfirm(selected)
        },
        modifier = Modifier.testTag("editor_date_picker_confirm"),
      ) {
        Text("Set")
      }
    },
    dismissButton = {
      Row {
        if (allowClear && initialDate != null) {
          TextButton(
            onClick = { onConfirm(null) },
            modifier = Modifier.testTag("editor_date_picker_clear"),
          ) {
            Text("Clear")
          }
        }
        TextButton(onClick = onDismiss) {
          Text("Cancel")
        }
      }
    },
  ) {
    DatePicker(state = datePickerState)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorTimePickerDialog(
  initialTime: LocalTime,
  is24Hour: Boolean,
  allowClear: Boolean,
  onConfirm: (LocalTime?) -> Unit,
  onDismiss: () -> Unit,
) {
  val timePickerState = rememberTimePickerState(
    initialHour = initialTime.hour,
    initialMinute = initialTime.minute,
    is24Hour = is24Hour,
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      TextButton(
        onClick = { onConfirm(LocalTime.of(timePickerState.hour, timePickerState.minute)) },
        modifier = Modifier.testTag("editor_time_picker_confirm"),
      ) {
        Text("Set")
      }
    },
    dismissButton = {
      Row {
        if (allowClear) {
          TextButton(
            onClick = { onConfirm(null) },
            modifier = Modifier.testTag("editor_time_picker_clear"),
          ) {
            Text("Clear")
          }
        }
        TextButton(onClick = onDismiss) {
          Text("Cancel")
        }
      }
    },
    text = {
      TimePicker(state = timePickerState)
    },
  )
}

@Composable
internal fun EditorRepeatDialog(
  selectedRule: String?,
  onSelect: (String?) -> Unit,
  onDismiss: () -> Unit,
) {
  val currentLabel = formatRecurrenceLabel(selectedRule)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Repeat") },
    text = {
      Column {
        REPEAT_RULE_OPTIONS.forEach { (ruleValue, label) ->
          val isSelected = (ruleValue == null && currentLabel == null) ||
            (ruleValue != null && ruleValue.equals(currentLabel, ignoreCase = true))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(10.dp))
              .clickable {
                onSelect(ruleValue)
                onDismiss()
              }
              .padding(horizontal = 8.dp)
              .testTag("editor_repeat_${label.lowercase().replace(' ', '_')}"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(selected = isSelected, onClick = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskListPickerBottomSheet(
  taskLists: List<TaskListInfo>,
  selectedListName: String,
  onSelectList: (TaskListInfo) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    dragHandle = { BottomSheetDefaults.DragHandle() },
    modifier = Modifier.testTag("task_list_picker_sheet"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 24.dp),
    ) {
      Text(
        text = "Move task to",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
      )
      HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
      )
      LazyColumn(
        contentPadding = PaddingValues(vertical = 6.dp),
        modifier = Modifier.heightIn(max = 360.dp),
      ) {
        items(taskLists, key = { it.stableKey }) { listOption ->
          val isSelected = listOption.name.equals(selectedListName, ignoreCase = true)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 52.dp)
              .clickable {
                onSelectList(listOption)
                onDismiss()
              }
              .padding(horizontal = 20.dp, vertical = 10.dp)
              .testTag("task_list_option_${listOption.name}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = listOption.name,
              style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
              ),
              color = if (isSelected) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.onSurface
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            if (isSelected) {
              Spacer(modifier = Modifier.width(12.dp))
              Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}
