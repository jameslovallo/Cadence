package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEventFilter
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.organizeTasksWithSubtasks
import com.example.ui.agenda.AgendaUiState
import com.example.ui.components.ScreenHeader
import com.example.ui.components.ScreenHeaderTitle
import com.example.ui.components.TaskAgendaRow
import com.example.ui.theme.rememberEventAccentColor
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
  uiState: AgendaUiState,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onOpenGoogleTasks: (TaskItem?) -> Unit,
  onRefreshGoogleTasks: () -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onDeleteCompletedTask: (TaskItem) -> Unit = {},
) {
  val horizontalPad = 16.dp
  val groupedTasks = uiState.tasks.groupBy { it.listName.ifBlank { "My Tasks" } }
  val tasksByList = buildList {
    uiState.taskLists.forEach { taskList ->
      val listName = taskList.name.ifBlank { "My Tasks" }
      groupedTasks[listName]?.let { add(listName to it) }
    }
    val orderedNames = uiState.taskLists.map { it.name.lowercase() }.toSet()
    groupedTasks.forEach { (listName, tasks) ->
      if (listName.lowercase() !in orderedNames) add(listName to tasks)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding()
      .padding(horizontal = horizontalPad, vertical = 8.dp),
    horizontalAlignment = Alignment.Start,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 760.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      ScreenHeader(
        title = { ScreenHeaderTitle("Tasks") },
        actions = {
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (uiState.isGoogleTasksConnected) {
              TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                tooltip = { PlainTooltip { Text("Sync Google Tasks") } },
                state = rememberTooltipState(),
              ) {
                IconButton(
                  onClick = onRefreshGoogleTasks,
                  enabled = !uiState.isSyncingGoogleTasks,
                  modifier = Modifier.testTag("sync_google_tasks_button"),
                ) {
                  if (uiState.isSyncingGoogleTasks) {
                    CircularProgressIndicator(
                      modifier = Modifier.size(18.dp),
                      strokeWidth = 2.dp,
                    )
                  } else {
                    Icon(
                      imageVector = Icons.Outlined.Refresh,
                      contentDescription = "Sync Google Tasks",
                    )
                  }
                }
              }
            }
            TooltipBox(
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
              tooltip = { PlainTooltip { Text("Open Google Tasks") } },
              state = rememberTooltipState(),
            ) {
              IconButton(
                onClick = { onOpenGoogleTasks(null) },
                modifier = Modifier.testTag("open_google_tasks_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                  contentDescription = "Open Google Tasks",
                )
              }
            }
          }
        },
      )

      LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (tasksByList.isEmpty()) {
          item {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              shape = RoundedCornerShape(20.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.TaskAlt,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(36.dp),
                )
                Text(
                  text = "No tasks yet",
                  style = MaterialTheme.typography.titleMedium,
                  textAlign = TextAlign.Center,
                )
                Text(
                  text = "Include an email, phone number, or contact name in a task and Cadence adds a direct action button on the line.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                FilledTonalButton(onClick = { onOpenTaskEditor(null) }) {
                  Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Create Task")
                }
              }
            }
          }
        } else {
          tasksByList.forEach { (listName, tasks) ->
            val organizedListTasks = organizeTasksWithSubtasks(tasks)
            item(key = "task_list_$listName") {
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("task_list_card_$listName"),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Text(
                    text = "$listName (${tasks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                  organizedListTasks.forEachIndexed { taskIndex, task ->
                    key(task.id) {
                      TaskListItemRow(
                        task = task,
                        today = uiState.today,
                        use24HourFormat = uiState.preferences.use24HourFormat,
                        isSubtask = false,
                        onToggleComplete = { onToggleTaskCompleted(task) },
                        onClick = {
                          if (task.isGoogleTask) onOpenGoogleTasks(task) else onOpenTaskEditor(task)
                        },
                        onEditSchedule = if (task.isGoogleTask) { { onOpenTaskEditor(task) } } else null,
                        onDeleteCompletedTask = { onDeleteCompletedTask(task) },
                        onSmartAction = onExecuteSmartAction,
                      )
                    }
                    task.subtasks.forEach { subtask ->
                      key(subtask.id) {
                        TaskListItemRow(
                          task = subtask,
                          today = uiState.today,
                          use24HourFormat = uiState.preferences.use24HourFormat,
                          isSubtask = true,
                          onToggleComplete = { onToggleTaskCompleted(subtask) },
                          onClick = {
                            if (subtask.isGoogleTask) onOpenGoogleTasks(subtask) else onOpenTaskEditor(subtask)
                          },
                          onEditSchedule = if (subtask.isGoogleTask) { { onOpenTaskEditor(subtask) } } else null,
                          onDeleteCompletedTask = { onDeleteCompletedTask(subtask) },
                          onSmartAction = onExecuteSmartAction,
                        )
                      }
                    }
                    if (taskIndex < organizedListTasks.lastIndex) {
                      HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(horizontal = 12.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskListItemRow(
  task: TaskItem,
  today: LocalDate,
  use24HourFormat: Boolean,
  isSubtask: Boolean = false,
  onToggleComplete: () -> Unit,
  onClick: () -> Unit,
  onDeleteCompletedTask: () -> Unit,
  onSmartAction: (SmartAction) -> Unit,
  onEditSchedule: (() -> Unit)?,
) {
  if (!task.isCompleted) {
    TaskAgendaRow(
      task = task,
      today = today,
      use24HourFormat = use24HourFormat,
      isSelected = false,
      onToggleComplete = onToggleComplete,
      onClick = onClick,
      onSmartAction = onSmartAction,
      isSubtask = isSubtask,
      onEditSchedule = onEditSchedule,
    )
  } else {
    val dismissState = rememberSwipeToDismissBoxState(
      confirmValueChange = { targetValue ->
        if (targetValue == SwipeToDismissBoxValue.EndToStart) {
          onDeleteCompletedTask()
        }
        false
      },
    )
    SwipeToDismissBox(
      state = dismissState,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("task_swipe_container_${task.id}"),
      enableDismissFromStartToEnd = false,
      backgroundContent = {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 16.dp),
          contentAlignment = Alignment.CenterEnd,
        ) {
          Icon(
            imageVector = Icons.Outlined.Delete,
            contentDescription = "Delete completed task",
            tint = MaterialTheme.colorScheme.onErrorContainer,
          )
        }
      },
    ) {
      Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        TaskAgendaRow(
          task = task,
          today = today,
          use24HourFormat = use24HourFormat,
          isSelected = false,
          onToggleComplete = onToggleComplete,
          onClick = onClick,
          onSmartAction = onSmartAction,
          isSubtask = isSubtask,
          onEditSchedule = onEditSchedule,
        )
      }
    }
  }
}

@Composable
fun SettingsScreen(
  uiState: AgendaUiState,
  onRequestCalendarPermission: () -> Unit,
  onRequestContactsPermission: () -> Unit,
  onConnectGoogleTasks: () -> Unit,
  onRefreshGoogleTasks: () -> Unit,
  onDismissGoogleTasksError: () -> Unit = {},
  onToggleCalendarVisibility: (Long) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
  onSetUse24HourFormat: (Boolean) -> Unit,
  onSetShowWeekNumbers: (Boolean) -> Unit,
  onAddCalendarEventFilter: (Long, String) -> Unit = { _, _ -> },
  onUpdateCalendarEventFilter: (String, Long, String) -> Unit = { _, _, _ -> },
  onRemoveCalendarEventFilter: (String) -> Unit = {},
) {
  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding()
      .testTag("settings_screen"),
    contentPadding = PaddingValues(
      start = 16.dp,
      top = 8.dp,
      end = 16.dp,
      bottom = 120.dp,
    ),
    horizontalAlignment = Alignment.Start,
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 760.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        ScreenHeader(title = { ScreenHeaderTitle("Calendars & Preferences") })

        // Permissions & Accounts section
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "Accounts & Permissions",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            if (!uiState.hasCalendarPermission) {
              PermissionStatusRow(
                title = "Calendar (Read-only)",
                subtitle = "Reads events from device calendars; editing uses Google Calendar",
                onAction = onRequestCalendarPermission,
                modifier = Modifier.testTag("settings_calendar_permission_row"),
                buttonModifier = Modifier.testTag("settings_allow_calendar_button"),
              )
              HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
            GoogleTasksAccountRow(
              isConnected = uiState.isGoogleTasksConnected,
              isSyncing = uiState.isSyncingGoogleTasks,
              errorMessage = uiState.googleTasksError,
              onConnect = onConnectGoogleTasks,
              onRefresh = onRefreshGoogleTasks,
              onDismissError = onDismissGoogleTasksError,
            )
            if (!uiState.hasContactsPermission) {
              HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
              PermissionStatusRow(
                title = "Contacts (Optional)",
                subtitle = "Resolves contact names inside tasks to phone & email actions",
                onAction = onRequestContactsPermission,
                modifier = Modifier.testTag("settings_contacts_permission_row"),
                buttonModifier = Modifier.testTag("settings_allow_contacts_button"),
              )
            }
          }
        }

        // Visible device calendars
        if (uiState.hasCalendarPermission) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "Visible Calendars",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
              )
              if (uiState.calendars.isEmpty()) {
                Text(
                  text = "No device calendars found yet.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                uiState.calendars.forEach { cal ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                          rememberEventAccentColor(cal.colorInt)
                        ),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(cal.displayName, style = MaterialTheme.typography.bodyLarge)
                      if (cal.accountName.isNotBlank()) {
                        Text(
                          cal.accountName,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                    Checkbox(
                      checked = cal.isVisible,
                      onCheckedChange = { onToggleCalendarVisibility(cal.id) },
                    )
                  }
                }
              }
            }
          }
        }

        // Event Filters
        EventFiltersCard(
          hasCalendarPermission = uiState.hasCalendarPermission,
          calendars = uiState.calendars,
          filters = uiState.preferences.eventFilters,
          onAddFilter = onAddCalendarEventFilter,
          onUpdateFilter = onUpdateCalendarEventFilter,
          onRemoveFilter = onRemoveCalendarEventFilter,
        )

        // Display Preferences
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Display",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            PreferenceToggleRow(
              title = "24-hour time",
              checked = uiState.preferences.use24HourFormat,
              onCheckedChange = onSetUse24HourFormat,
            )
            PreferenceToggleRow(
              title = "Show week numbers in month grid",
              checked = uiState.preferences.showWeekNumbers,
              onCheckedChange = onSetShowWeekNumbers,
            )
            PreferenceToggleRow(
              title = "Show completed tasks",
              checked = uiState.preferences.showCompletedTasks,
              onCheckedChange = onSetShowCompletedTasks,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EventFiltersCard(
  hasCalendarPermission: Boolean,
  calendars: List<CalendarAccountInfo>,
  filters: List<CalendarEventFilter>,
  onAddFilter: (Long, String) -> Unit,
  onUpdateFilter: (String, Long, String) -> Unit,
  onRemoveFilter: (String) -> Unit,
) {
  var shouldFocusNewestFilter by remember { mutableStateOf(false) }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = RoundedCornerShape(20.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("settings_event_filters_card"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "Event Filters",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "Ignore events with matching text in a selected calendar.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (filters.isEmpty()) {
        val emptyHint = if (!hasCalendarPermission && calendars.isEmpty()) {
          "Allow Calendar access above to filter events by calendar."
        } else if (calendars.isEmpty()) {
          "No device calendars available to filter yet."
        } else {
          "No event filters added yet."
        }
        Text(
          text = emptyHint,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          filters.forEachIndexed { index, filter ->
            key(filter.id) {
              val requestInitialFocus = shouldFocusNewestFilter && index == filters.lastIndex
              EventFilterRow(
                filter = filter,
                calendars = calendars,
                requestInitialFocus = requestInitialFocus,
                onInitialFocusConsumed = { shouldFocusNewestFilter = false },
                onUpdateFilter = onUpdateFilter,
                onRemoveFilter = onRemoveFilter,
              )
            }
          }
        }
      }

      if (calendars.isNotEmpty()) {
        val defaultCalendarId = (calendars.firstOrNull { it.isVisible } ?: calendars.first()).id
        FilledTonalButton(
          onClick = {
            shouldFocusNewestFilter = true
            onAddFilter(defaultCalendarId, "")
          },
          modifier = Modifier.testTag("add_event_filter_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Add filter")
        }
      }
    }
  }
}

@Composable
private fun EventFilterRow(
  filter: CalendarEventFilter,
  calendars: List<CalendarAccountInfo>,
  requestInitialFocus: Boolean,
  onInitialFocusConsumed: () -> Unit,
  onUpdateFilter: (String, Long, String) -> Unit,
  onRemoveFilter: (String) -> Unit,
) {
  var textValue by remember(filter.id) { mutableStateOf(filter.text) }
  var isFocused by remember(filter.id) { mutableStateOf(false) }
  var isCalendarMenuExpanded by remember(filter.id) { mutableStateOf(false) }
  val focusRequester = remember(filter.id) { FocusRequester() }
  val focusManager = LocalFocusManager.current

  LaunchedEffect(filter.text, isFocused) {
    if (!isFocused && textValue != filter.text) {
      textValue = filter.text
    }
  }

  LaunchedEffect(requestInitialFocus) {
    if (requestInitialFocus) {
      focusRequester.requestFocus()
      onInitialFocusConsumed()
    }
  }

  val selectedCalendar = calendars.firstOrNull { it.id == filter.calendarId }
  val calendarLabel = selectedCalendar?.displayName ?: "Calendar #${filter.calendarId}"

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("event_filter_row_${filter.id}"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    OutlinedTextField(
      value = textValue,
      onValueChange = { next ->
        textValue = next
        onUpdateFilter(filter.id, filter.calendarId, next)
      },
      placeholder = {
        Text(
          text = "Filter text",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      singleLine = true,
      shape = RoundedCornerShape(14.dp),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
      modifier = Modifier
        .weight(1f)
        .focusRequester(focusRequester)
        .onFocusChanged { isFocused = it.isFocused }
        .testTag("event_filter_input_${filter.id}"),
    )

    Box {
      Surface(
        onClick = { if (calendars.isNotEmpty()) isCalendarMenuExpanded = true },
        enabled = calendars.isNotEmpty(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
          .widthIn(min = 104.dp, max = 144.dp)
          .height(56.dp)
          .testTag("event_filter_calendar_dropdown_${filter.id}"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (selectedCalendar != null) {
            Box(
              modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(rememberEventAccentColor(selectedCalendar.colorInt)),
            )
          }
          Text(
            text = calendarLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = "Choose calendar for filter",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      DropdownMenu(
        expanded = isCalendarMenuExpanded,
        onDismissRequest = { isCalendarMenuExpanded = false },
      ) {
        calendars.forEach { cal ->
          DropdownMenuItem(
            text = {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(rememberEventAccentColor(cal.colorInt)),
                )
                Text(
                  text = cal.displayName,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            },
            onClick = {
              isCalendarMenuExpanded = false
              onUpdateFilter(filter.id, cal.id, textValue)
            },
            modifier = Modifier.testTag("event_filter_calendar_option_${filter.id}_${cal.id}"),
          )
        }
      }
    }

    IconButton(
      onClick = { onRemoveFilter(filter.id) },
      modifier = Modifier.testTag("remove_event_filter_${filter.id}"),
    ) {
      Icon(
        imageVector = Icons.Outlined.Close,
        contentDescription = "Remove filter",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun GoogleTasksAccountRow(
  isConnected: Boolean,
  isSyncing: Boolean,
  errorMessage: String?,
  onConnect: () -> Unit,
  onRefresh: () -> Unit,
  onDismissError: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("settings_google_tasks_row"),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("Google Tasks", style = MaterialTheme.typography.bodyLarge)
        Text(
          text = errorMessage ?: if (isConnected) {
            "Synced with your Google Tasks lists"
          } else {
            "Connect your Google account to display existing Google Tasks"
          },
          style = MaterialTheme.typography.bodySmall,
          color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (isSyncing) {
        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
      } else if (isConnected) {
        OutlinedButton(onClick = onRefresh) {
          Text(if (errorMessage != null) "Retry" else "Sync")
        }
      } else {
        Button(
          onClick = onConnect,
          modifier = Modifier.testTag("connect_google_tasks_button"),
        ) {
          Text("Connect")
        }
      }
    }
    if (!isSyncing && errorMessage != null) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        TextButton(onClick = onDismissError) {
          Text("Dismiss")
        }
      }
    }
  }
}

@Composable
private fun PermissionStatusRow(
  title: String,
  subtitle: String,
  onAction: () -> Unit,
  modifier: Modifier = Modifier,
  buttonModifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(
        subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Button(
      onClick = onAction,
      modifier = buttonModifier,
    ) {
      Text("Allow")
    }
  }
}

@Composable
private fun PreferenceToggleRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
