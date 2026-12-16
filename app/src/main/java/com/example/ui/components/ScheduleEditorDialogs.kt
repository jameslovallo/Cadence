package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.GoogleCalendarEventColors
import com.example.domain.model.formatRecurrenceLabel
import com.example.ui.theme.rememberEventAccentColor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

internal val REPEAT_RULE_OPTIONS: List<Pair<String?, String>> = listOf(
  null to "Does not repeat",
  "Daily" to "Daily",
  "Weekdays" to "Weekdays",
  "Weekly" to "Weekly",
  "Monthly" to "Monthly",
  "Yearly" to "Yearly",
)

internal val VISIBILITY_OPTIONS: List<Pair<String?, String>> = listOf(
  null to "Default visibility",
  "public" to "Public",
  "private" to "Private",
)

internal fun formatTimeZoneDisplayName(zoneId: String): String {
  val zone = runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.systemDefault())
  return zone.getDisplayName(TextStyle.FULL, Locale.getDefault())
}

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

@Composable
internal fun EditorEventColorDialog(
  selectedColorId: String?,
  defaultCalendarColorInt: Int,
  onSelectColorId: (String?) -> Unit,
  onDismiss: () -> Unit,
) {
  val defaultColor = rememberEventAccentColor(defaultCalendarColorInt)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Event color") },
    text = {
      LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
        item {
          ColorPickerOptionRow(
            name = "Default color",
            dotColor = defaultColor,
            isSelected = selectedColorId == null,
            testTag = "editor_color_option_default",
            onClick = {
              onSelectColorId(null)
              onDismiss()
            },
          )
        }
        items(GoogleCalendarEventColors.options, key = { it.id }) { option ->
          ColorPickerOptionRow(
            name = option.name,
            dotColor = Color(option.colorInt),
            isSelected = selectedColorId == option.id,
            testTag = "editor_color_option_${option.id}",
            onClick = {
              onSelectColorId(option.id)
              onDismiss()
            },
          )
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

@Composable
private fun ColorPickerOptionRow(
  name: String,
  dotColor: Color,
  isSelected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      modifier = Modifier
        .size(18.dp)
        .clip(CircleShape)
        .background(dotColor),
    )
    Text(
      text = name,
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier.weight(1f),
    )
    if (isSelected) {
      Icon(
        imageVector = Icons.Filled.Check,
        contentDescription = "Selected",
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
internal fun EditorTimeZoneDialog(
  selectedZoneId: String,
  onSelectZoneId: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var searchQuery by remember { mutableStateOf("") }
  val allZones = remember {
    val systemId = ZoneId.systemDefault().id
    val preferred = listOf(
      systemId,
      "America/New_York",
      "America/Chicago",
      "America/Denver",
      "America/Los_Angeles",
      "America/Phoenix",
      "Europe/London",
      "Europe/Paris",
      "Europe/Berlin",
      "Asia/Tokyo",
      "Asia/Kolkata",
      "Australia/Sydney",
      "UTC",
    ).distinct()
    val others = ZoneId.getAvailableZoneIds().sorted().filterNot { it in preferred }
    preferred + others
  }
  val filteredZones = remember(allZones, searchQuery) {
    val q = searchQuery.trim().lowercase()
    if (q.isEmpty()) {
      allZones.take(40)
    } else {
      allZones.filter { zone ->
        zone.lowercase().contains(q) || formatTimeZoneDisplayName(zone).lowercase().contains(q)
      }.take(40)
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Time zone") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Search time zones") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("editor_timezone_search"),
        )
        LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
          items(filteredZones, key = { it }) { zone ->
            val isSelected = zone == selectedZoneId
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                  onSelectZoneId(zone)
                  onDismiss()
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = formatTimeZoneDisplayName(zone),
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = zone,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (isSelected) {
                Icon(
                  imageVector = Icons.Filled.Check,
                  contentDescription = "Selected",
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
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
