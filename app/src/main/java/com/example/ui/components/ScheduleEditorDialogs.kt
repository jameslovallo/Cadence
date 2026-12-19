package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.formatRecurrenceLabel
import com.example.domain.time.SystemAppClock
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
  val initialMillis = (initialDate ?: SystemAppClock.today())
    .atStartOfDay(ZoneOffset.UTC)
    .toInstant()
    .toEpochMilli()
  val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

  DatePickerDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      EditorDialogButton(
        text = "Set",
        onClick = {
          val selected = datePickerState.selectedDateMillis?.let { millis ->
            Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
          }
          onConfirm(selected)
        },
        modifier = Modifier.testTag("editor_date_picker_confirm"),
      )
    },
    dismissButton = {
      Row {
        if (allowClear && initialDate != null) {
          EditorDialogButton(
            text = "Clear",
            onClick = { onConfirm(null) },
            modifier = Modifier.testTag("editor_date_picker_clear"),
          )
        }
        EditorDialogButton(text = "Cancel", onClick = onDismiss)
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
      EditorDialogButton(
        text = "Set",
        onClick = { onConfirm(LocalTime.of(timePickerState.hour, timePickerState.minute)) },
        modifier = Modifier.testTag("editor_time_picker_confirm"),
      )
    },
    dismissButton = {
      Row {
        if (allowClear) {
          EditorDialogButton(
            text = "Clear",
            onClick = { onConfirm(null) },
            modifier = Modifier.testTag("editor_time_picker_clear"),
          )
        }
        EditorDialogButton(text = "Cancel", onClick = onDismiss)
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
              .clip(MaterialTheme.shapes.small)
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
      EditorDialogButton(text = "Cancel", onClick = onDismiss)
    },
  )
}

@Composable
private fun EditorDialogButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  TextButton(
    onClick = onClick,
    shape = CircleShape,
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    modifier = modifier.heightIn(min = 48.dp),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
    )
  }
}

