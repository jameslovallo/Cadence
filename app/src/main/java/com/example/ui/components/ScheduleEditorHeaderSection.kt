package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CreationMode
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.ui.theme.rememberEventAccentColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleEditorHeaderSection(
  title: String,
  onTitleChange: (String) -> Unit,
  isTaskMode: Boolean,
  isEventEditable: Boolean,
  isCreatingNew: Boolean,
  activeMode: CreationMode,
  onSwitchMode: (CreationMode) -> Unit,
  event: CalendarEvent?,
  calendars: List<CalendarAccountInfo>,
  orderedEditableCalendars: List<CalendarAccountInfo>,
  hasCalendarPermission: Boolean,
  onRequestCalendarPermission: () -> Unit,
  selectedCalendar: CalendarAccountInfo?,
  showCalendarDropdown: Boolean,
  onShowCalendarDropdown: (Boolean) -> Unit,
  onSelectCalendar: (Long) -> Unit,
  task: TaskItem?,
  selectableLists: List<TaskListInfo>,
  selectedListName: String,
  showTaskListDropdown: Boolean,
  onShowTaskListDropdown: (Boolean) -> Unit,
  onSelectList: (String) -> Unit,
) {
  // Title + Dropdown (left) & Event/Task Switcher (right, create mode only) — flush left at 16.dp
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp)
      .padding(top = 4.dp, bottom = 8.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    ModalInlineTextField(
      value = title,
      onValueChange = onTitleChange,
      placeholder = "Add title",
      textStyle = MaterialTheme.typography.headlineSmall.copy(
        color = MaterialTheme.colorScheme.onSurface,
      ),
      placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
      singleLine = true,
      readOnly = !isTaskMode && !isEventEditable,
      keyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        imeAction = ImeAction.Next,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("task_editor_title_input"),
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(modifier = Modifier.weight(1f, fill = false)) {
        if (!isTaskMode) {
          if (event == null && calendars.isNotEmpty() && orderedEditableCalendars.isEmpty()) {
            Text(
              text = "Only subscribed calendars connected",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .padding(vertical = 12.dp)
                .testTag("editor_no_editable_calendars"),
            )
          } else if (event == null && !hasCalendarPermission && calendars.isEmpty()) {
            Surface(
              onClick = onRequestCalendarPermission,
              shape = MaterialTheme.shapes.small,
              color = Color.Transparent,
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("editor_connect_calendar_row"),
            ) {
              Box(
                modifier = Modifier.padding(end = 6.dp, top = 12.dp, bottom = 12.dp),
                contentAlignment = Alignment.CenterStart,
              ) {
                Text(
                  text = "Connect Google Calendar",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.primary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          } else {
            val canChangeCalendar = isEventEditable && orderedEditableCalendars.isNotEmpty()
            val displayCalendarName = selectedCalendar?.displayName ?: "Calendar"
            val displayCalendarAccent = rememberEventAccentColor(selectedCalendar?.colorInt ?: 0)
            Box {
              Surface(
                onClick = { if (canChangeCalendar) onShowCalendarDropdown(true) },
                enabled = canChangeCalendar,
                shape = MaterialTheme.shapes.small,
                color = Color.Transparent,
                modifier = Modifier
                  .widthIn(min = 48.dp)
                  .heightIn(min = 48.dp)
                  .testTag("editor_calendar_dropdown"),
              ) {
                Row(
                  modifier = Modifier.padding(start = 0.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(displayCalendarAccent),
                  )
                  Text(
                    text = displayCalendarName,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (canChangeCalendar) {
                      MaterialTheme.colorScheme.primary
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  if (canChangeCalendar) {
                    Icon(
                      imageVector = Icons.Filled.ArrowDropDown,
                      contentDescription = "Choose calendar",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }
              }

              DropdownMenu(
                expanded = showCalendarDropdown,
                onDismissRequest = { onShowCalendarDropdown(false) },
              ) {
                orderedEditableCalendars.forEach { cal ->
                  val isSelected = cal.id == selectedCalendar?.id
                  val calAccent = rememberEventAccentColor(cal.colorInt)
                  DropdownMenuItem(
                    text = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                      ) {
                        Box(
                          modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(calAccent),
                        )
                        Text(
                          text = cal.displayName,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    },
                    trailingIcon = if (isSelected) {
                      {
                        Icon(
                          imageVector = Icons.Filled.Check,
                          contentDescription = null,
                          tint = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                    } else {
                      null
                    },
                    onClick = {
                      onSelectCalendar(cal.id)
                      onShowCalendarDropdown(false)
                    },
                    modifier = Modifier.testTag("editor_calendar_option_${cal.id}"),
                  )
                }
              }
            }
          }
        } else {
          val canChangeList = task?.isSubtask != true && selectableLists.isNotEmpty()
          Box {
            Surface(
              onClick = { if (canChangeList) onShowTaskListDropdown(true) },
              enabled = canChangeList,
              shape = MaterialTheme.shapes.small,
              color = Color.Transparent,
              modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 48.dp)
                .testTag("task_editor_list_selector"),
            ) {
              Row(
                modifier = Modifier.padding(start = 0.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = selectedListName,
                  style = MaterialTheme.typography.titleSmall,
                  color = if (canChangeList) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
                if (canChangeList) {
                  Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "Choose task list",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }

            DropdownMenu(
              expanded = showTaskListDropdown,
              onDismissRequest = { onShowTaskListDropdown(false) },
            ) {
              selectableLists.forEach { list ->
                val isSelected = list.name.equals(selectedListName, ignoreCase = true)
                DropdownMenuItem(
                  text = {
                    Text(
                      text = list.name,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  trailingIcon = if (isSelected) {
                    {
                      Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  } else {
                    null
                  },
                  onClick = {
                    onSelectList(list.name)
                    onShowTaskListDropdown(false)
                  },
                  modifier = Modifier.testTag("task_list_option_${list.name}"),
                )
              }
            }
          }
        }
      }

      if (isCreatingNew) {
        Spacer(modifier = Modifier.width(8.dp))
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.testTag("editor_type_row"),
        ) {
          CreationMode.entries.forEach { mode ->
            val selected = activeMode == mode
            val label = when (mode) {
              CreationMode.EVENT -> "Event"
              CreationMode.TASK -> "Task"
            }
            FilterChip(
              selected = selected,
              onClick = { onSwitchMode(mode) },
              label = { Text(label) },
              shape = MaterialTheme.shapes.small,
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                containerColor = Color.Transparent,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
              ),
              border = if (selected) {
                null
              } else {
                FilterChipDefaults.filterChipBorder(
                  enabled = true,
                  selected = false,
                  borderColor = MaterialTheme.colorScheme.outlineVariant,
                  borderWidth = 1.dp,
                )
              },
              modifier = Modifier.testTag("editor_type_${label.lowercase()}"),
            )
          }
        }
      }
    }
  }
}
