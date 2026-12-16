package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.NaturalLanguageDraft
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.TaskNotesCodec
import com.example.domain.model.formatRecurrenceLabel
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.theme.rememberEventAccentColor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val DATE_CHIP_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")
private val INVITEE_EMAIL_REGEX = Regex("^[^@\\s,;]+@[^@\\s,;]+\\.[^@\\s,;]+$")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickAddBottomSheet(
  input: String,
  forceTask: Boolean?,
  draft: NaturalLanguageDraft,
  use24HourFormat: Boolean,
  onInputChange: (String) -> Unit,
  onForceTaskChange: (Boolean?) -> Unit,
  onDismiss: () -> Unit,
  onCreateInGoogleCalendar: (NaturalLanguageDraft) -> Unit,
  onSaveTask: () -> Unit,
  onOpenGoogleTasks: () -> Unit,
  calendars: List<CalendarAccountInfo> = emptyList(),
  taskLists: List<TaskListInfo> = listOf(TaskListInfo(name = "My Tasks")),
  selectedCalendarId: Long? = null,
  selectedTaskList: TaskListInfo? = null,
  onSelectCalendar: (Long) -> Unit = {},
  onSelectTaskList: (TaskListInfo) -> Unit = {},
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val inputFocusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current
  var isTargetMenuExpanded by remember { mutableStateOf(false) }

  val effectiveCalendar = remember(calendars, selectedCalendarId, draft.calendarId) {
    calendars.firstOrNull { it.id == (selectedCalendarId ?: draft.calendarId) }
      ?: calendars.firstOrNull { it.isVisible }
      ?: calendars.firstOrNull()
  }
  val effectiveCalendarLabel = effectiveCalendar?.displayName
    ?: draft.calendarName
    ?: "Default calendar"

  val effectiveListOptions = remember(taskLists, draft.taskListName) {
    val parsedExtra = draft.taskListName?.trim()?.takeIf { name ->
      name.isNotEmpty() && taskLists.none { it.name.equals(name, ignoreCase = true) }
    }?.let { TaskListInfo(id = draft.taskListId, name = it, isGoogleList = false) }
    val base = if (taskLists.isEmpty()) listOf(TaskListInfo(name = "My Tasks")) else taskLists
    if (parsedExtra != null) base + parsedExtra else base
  }
  val effectiveTaskList = remember(effectiveListOptions, selectedTaskList, draft.taskListName) {
    selectedTaskList
      ?: draft.taskListName?.let { parsed ->
        effectiveListOptions.firstOrNull { it.name.equals(parsed, ignoreCase = true) }
      }
      ?: effectiveListOptions.first()
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    LaunchedEffect(Unit) {
      inputFocusRequester.requestFocus()
      keyboardController?.show()
    }
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Quick Add",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )

      // Compact icon group (Auto / Calendar / Task) aligned next to Calendar or List selector
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("quick_add_controls_row"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SingleChoiceSegmentedButtonRow(
          modifier = Modifier
            .width(156.dp)
            .testTag("quick_add_mode_group"),
        ) {
          val options = listOf(
            Triple(null, "Auto" to Icons.Outlined.AutoAwesome, "quick_add_mode_auto"),
            Triple(false, "Calendar" to Icons.Outlined.Event, "quick_add_mode_event"),
            Triple(true, "Task" to Icons.Outlined.TaskAlt, "quick_add_mode_task"),
          )
          options.forEachIndexed { index, (modeValue, labelAndIcon, tag) ->
            val (label, icon) = labelAndIcon
            SegmentedButton(
              selected = forceTask == modeValue,
              onClick = {
                isTargetMenuExpanded = false
                onForceTaskChange(modeValue)
              },
              shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
              icon = {},
              modifier = Modifier.testTag(tag),
            ) {
              TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(label) } },
                state = rememberTooltipState(),
              ) {
                Icon(
                  imageVector = icon,
                  contentDescription = label,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }

        Box(modifier = Modifier.weight(1f)) {
          val selectorTag = if (draft.isTask) {
            "quick_add_list_selector"
          } else {
            "quick_add_calendar_selector"
          }
          Surface(
            onClick = { isTargetMenuExpanded = true },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .height(40.dp)
              .testTag(selectorTag),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (draft.isTask) {
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                  contentDescription = "Task list",
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = effectiveTaskList.name,
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
              } else {
                if (effectiveCalendar != null) {
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(rememberEventAccentColor(effectiveCalendar.colorInt)),
                  )
                } else {
                  Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = "Calendar",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                  )
                }
                Text(
                  text = effectiveCalendarLabel,
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
              }
              Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = if (draft.isTask) "Choose task list" else "Choose calendar",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }

          DropdownMenu(
            expanded = isTargetMenuExpanded,
            onDismissRequest = { isTargetMenuExpanded = false },
            modifier = Modifier.testTag("quick_add_target_menu"),
          ) {
            if (draft.isTask) {
              effectiveListOptions.forEach { listOption ->
                val isSelected = listOption.name.equals(effectiveTaskList.name, ignoreCase = true) &&
                  (listOption.id == null || effectiveTaskList.id == null || listOption.id == effectiveTaskList.id)
                DropdownMenuItem(
                  text = {
                    Text(
                      text = listOption.name,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  leadingIcon = {
                    Icon(
                      imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                  },
                  trailingIcon = if (isSelected) {
                    {
                      Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  } else {
                    null
                  },
                  onClick = {
                    onSelectTaskList(listOption)
                    isTargetMenuExpanded = false
                  },
                  modifier = Modifier.testTag("quick_add_list_option_${listOption.name}"),
                )
              }
            } else if (calendars.isEmpty()) {
              DropdownMenuItem(
                text = { Text("Default calendar") },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                onClick = { isTargetMenuExpanded = false },
              )
            } else {
              calendars.forEach { cal ->
                val isSelected = cal.id == effectiveCalendar?.id
                DropdownMenuItem(
                  text = {
                    Column {
                      Text(
                        text = cal.displayName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      if (cal.accountName.isNotBlank()) {
                        Text(
                          text = cal.accountName,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  },
                  leadingIcon = {
                    Box(
                      modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(rememberEventAccentColor(cal.colorInt)),
                    )
                  },
                  trailingIcon = if (isSelected) {
                    {
                      Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  } else {
                    null
                  },
                  onClick = {
                    onSelectCalendar(cal.id)
                    isTargetMenuExpanded = false
                  },
                  modifier = Modifier.testTag("quick_add_calendar_option_${cal.id}"),
                )
              }
            }
          }
        }
      }

      OutlinedTextField(
        value = input,
        onValueChange = onInputChange,
        label = { Text("Type naturally") },
        placeholder = { Text("e.g. Coffee tomorrow at 10am /Work or Buy milk #Personal") },
        singleLine = false,
        maxLines = 3,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .focusRequester(inputFocusRequester)
          .testTag("quick_add_input"),
      )

      if (input.isNotBlank()) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainer,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = if (draft.isTask) Icons.Outlined.Checklist else Icons.Outlined.Event,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = if (draft.isTask) {
                  "Parsed Task • ${effectiveTaskList.name}"
                } else {
                  "Parsed Event • $effectiveCalendarLabel"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Text(
              text = draft.title,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AssistChip(
                onClick = {},
                enabled = false,
                leadingIcon = {
                  Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = {
                  val timePart = draft.startTime?.let { " • ${formatLocalTime(it, use24HourFormat)}" } ?: ""
                  Text("${draft.date.format(DATE_CHIP_FORMATTER)}$timePart")
                },
              )
              draft.location?.let { loc ->
                AssistChip(
                  onClick = {},
                  enabled = false,
                  leadingIcon = {
                    Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                  },
                  label = { Text(loc) },
                )
              }
              formatRecurrenceLabel(draft.recurrenceRule)?.let { recurLabel ->
                AssistChip(
                  onClick = {},
                  enabled = false,
                  leadingIcon = {
                    Icon(Icons.Outlined.Repeat, contentDescription = null, modifier = Modifier.size(16.dp))
                  },
                  label = { Text(recurLabel) },
                )
              }
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (draft.isTask) {
          OutlinedButton(
            onClick = onOpenGoogleTasks,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("Google Tasks")
          }
          Button(
            onClick = onSaveTask,
            enabled = draft.title.isNotBlank(),
            modifier = Modifier
              .weight(1f)
              .testTag("quick_add_save_task_button"),
          ) {
            Text("Save Task")
          }
        } else {
          FilledTonalButton(
            onClick = {
              onCreateInGoogleCalendar(
                draft.copy(
                  calendarId = effectiveCalendar?.id ?: draft.calendarId,
                  calendarName = effectiveCalendar?.displayName ?: draft.calendarName,
                )
              )
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("quick_add_calendar_button"),
          ) {
            Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text("Create in Google Calendar")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorBottomSheet(
  task: TaskItem,
  event: CalendarEvent? = null,
  smartActionExtractor: SmartActionExtractor,
  onDismiss: () -> Unit,
  onSave: (id: Long, title: String, notes: String, dueDate: LocalDate?, listName: String) -> Unit,
  onDelete: (Long) -> Unit,
  onOpenGoogleTasks: () -> Unit = {},
  onExecuteSmartAction: (SmartAction) -> Unit,
  subtasks: List<TaskItem> = emptyList(),
  onAddSubtask: (TaskItem, String) -> Unit = { _, _ -> },
  onToggleSubtaskCompleted: (TaskItem) -> Unit = {},
  onDeleteSubtask: (TaskItem) -> Unit = {},
  onSaveNewWithSubtasks: ((title: String, notes: String, dueDate: LocalDate?, listName: String, pendingSubtasks: List<String>) -> Unit)? = null,
  use24HourFormat: Boolean = false,
  onSaveWithDetails: ((id: Long, title: String, notes: String, dueDate: LocalDate?, dueTime: LocalTime?, listName: String, recurrenceRule: String?) -> Unit)? = null,
  onSaveNewWithDetails: ((title: String, notes: String, dueDate: LocalDate?, dueTime: LocalTime?, listName: String, pendingSubtasks: List<String>, recurrenceRule: String?) -> Unit)? = null,
  taskLists: List<TaskListInfo> = emptyList(),
  onSaveEvent: ((CalendarEvent, CalendarEvent) -> Unit)? = null,
  eventEditError: String? = null,
  isSavingEvent: Boolean = false,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var title by remember(task.id) { mutableStateOf(task.title) }
  var notes by remember(task.id, event?.id) {
    mutableStateOf(event?.description ?: TaskNotesCodec.parse(task.notes).userNotes)
  }
  var location by remember(event?.id) { mutableStateOf(event?.location.orEmpty()) }
  var dueDate by remember(task.id, event?.id) {
    mutableStateOf(
      event?.let { Instant.ofEpochMilli(it.startMillis).atZone(ZoneId.systemDefault()).toLocalDate() }
        ?: task.dueDate,
    )
  }
  var dueTime by remember(task.id) { mutableStateOf(task.dueTime) }
  var eventEndTime by remember(event?.id) {
    mutableStateOf(
      event?.takeUnless { it.allDay }?.let {
        Instant.ofEpochMilli(it.endMillis).atZone(ZoneId.systemDefault()).toLocalTime()
      },
    )
  }
  var isAllDay by remember(event?.id) { mutableStateOf(event?.allDay ?: false) }
  var recurrenceRule by remember(task.id) { mutableStateOf(task.recurrenceRule) }
  var selectedListName by remember(task.id, task.listName) {
    mutableStateOf(task.listName.ifBlank { taskLists.firstOrNull()?.name ?: "My Tasks" })
  }
  var isListMenuExpanded by remember { mutableStateOf(false) }
  var isFrequencyMenuExpanded by remember { mutableStateOf(false) }
  var showDatePicker by remember { mutableStateOf(false) }
  var showTimePicker by remember { mutableStateOf(false) }
  var showEndTimePicker by remember { mutableStateOf(false) }
  var newSubtaskTitle by remember(task.id) { mutableStateOf("") }
  var pendingSubtasks by remember(task.id) { mutableStateOf(emptyList<String>()) }
  var attendees by remember(event?.id) { mutableStateOf(event?.attendees.orEmpty()) }
  var inviteeInput by remember(event?.id) { mutableStateOf("") }
  var inviteeError by remember(event?.id) { mutableStateOf<String?>(null) }
  val originalEndDayOffset = remember(event?.id) {
    event?.let {
      val zone = ZoneId.systemDefault()
      val startDate = Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate()
      val endDate = Instant.ofEpochMilli(it.endMillis).atZone(zone).toLocalDate()
      java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate).toInt()
        .coerceAtLeast(if (it.allDay) 1 else 0)
    } ?: 0
  }

  val liveActions = remember(title, notes) {
    smartActionExtractor.extractForTask(title, notes)
  }

  fun submitNewSubtask() {
    val trimmed = newSubtaskTitle.trim()
    if (trimmed.isEmpty()) return
    if (task.id == 0L) {
      pendingSubtasks = pendingSubtasks + trimmed
    } else {
      onAddSubtask(task, trimmed)
    }
    newSubtaskTitle = ""
  }

  fun submitInvitees() {
    val entered = inviteeInput.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
    if (entered.isEmpty()) return
    val invalid = entered.firstOrNull { !INVITEE_EMAIL_REGEX.matches(it) }
    if (invalid != null) {
      inviteeError = "Enter a valid email address."
      return
    }
    attendees = (attendees + entered).distinctBy { it.lowercase() }
    inviteeInput = ""
    inviteeError = null
  }

  if (showDatePicker) {
    val today = LocalDate.now()
    val initialMillis = (dueDate ?: today)
      .atStartOfDay(ZoneOffset.UTC)
      .toInstant()
      .toEpochMilli()
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            dueDate = datePickerState.selectedDateMillis?.let { millis ->
              Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            }
            showDatePicker = false
          },
          modifier = Modifier.testTag("task_date_picker_confirm"),
        ) {
          Text("Set")
        }
      },
      dismissButton = {
        Row {
          if (dueDate != null && event == null) {
            TextButton(
              onClick = {
                if (event == null) {
                  dueDate = null
                  dueTime = null
                }
                showDatePicker = false
              },
              modifier = Modifier.testTag("task_date_picker_clear"),
            ) {
              Text("Clear")
            }
          }
          TextButton(onClick = { showDatePicker = false }) {
            Text("Cancel")
          }
        }
      },
    ) {
      DatePicker(state = datePickerState)
    }
  }

  if (showTimePicker) {
    val initialTime = dueTime ?: LocalTime.of(9, 0)
    val timePickerState = rememberTimePickerState(
      initialHour = initialTime.hour,
      initialMinute = initialTime.minute,
      is24Hour = use24HourFormat,
    )
    AlertDialog(
      onDismissRequest = { showTimePicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            dueTime = LocalTime.of(timePickerState.hour, timePickerState.minute)
            showTimePicker = false
          },
          modifier = Modifier.testTag("task_time_picker_confirm"),
        ) {
          Text("Set")
        }
      },
      dismissButton = {
        Row {
          if (dueTime != null) {
            TextButton(
              onClick = {
                dueTime = null
                showTimePicker = false
              },
              modifier = Modifier.testTag("task_time_picker_clear"),
            ) {
              Text("Clear")
            }
          }
          TextButton(onClick = { showTimePicker = false }) {
            Text("Cancel")
          }
        }
      },
      text = {
        TimePicker(state = timePickerState)
      },
    )
  }

  if (showEndTimePicker) {
    val initialTime = eventEndTime ?: dueTime?.plusHours(1) ?: LocalTime.of(10, 0)
    val timePickerState = rememberTimePickerState(
      initialHour = initialTime.hour,
      initialMinute = initialTime.minute,
      is24Hour = use24HourFormat,
    )
    AlertDialog(
      onDismissRequest = { showEndTimePicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            eventEndTime = LocalTime.of(timePickerState.hour, timePickerState.minute)
            showEndTimePicker = false
          },
          modifier = Modifier.testTag("event_end_time_picker_confirm"),
        ) {
          Text("Set")
        }
      },
      dismissButton = {
        TextButton(onClick = { showEndTimePicker = false }) {
          Text("Cancel")
        }
      },
      text = {
        TimePicker(state = timePickerState)
      },
    )
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = when {
            event != null -> "Edit Event"
            task.id == 0L -> "New Task"
            task.isSubtask -> "Edit Subtask"
            else -> "Edit Task"
          },
          style = MaterialTheme.typography.titleLarge,
        )
        if (event == null) {
          val selectableLists = remember(taskLists, selectedListName) {
            val base = if (taskLists.isEmpty()) {
              listOf(TaskListInfo(name = selectedListName.ifBlank { "My Tasks" }))
            } else {
              taskLists
            }
            if (base.any { it.name.equals(selectedListName, ignoreCase = true) }) {
              base
            } else {
              base + TaskListInfo(name = selectedListName)
            }
          }
          Box {
            Surface(
              onClick = { if (selectableLists.size > 1 && !task.isSubtask) isListMenuExpanded = true },
              shape = CircleShape,
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.testTag("task_editor_list_selector"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                  contentDescription = "Task list",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = selectedListName,
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (selectableLists.size > 1 && !task.isSubtask) {
                  Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Choose task list",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
            DropdownMenu(
              expanded = isListMenuExpanded,
              onDismissRequest = { isListMenuExpanded = false },
            ) {
              selectableLists.forEach { listOption ->
                DropdownMenuItem(
                  text = { Text(listOption.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  trailingIcon = if (listOption.name.equals(selectedListName, ignoreCase = true)) {
                    {
                      Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  } else {
                    null
                  },
                  onClick = {
                    selectedListName = listOption.name
                    isListMenuExpanded = false
                  },
                )
              }
            }
          }
        }
      }

      OutlinedTextField(
        value = title,
        onValueChange = { title = it },
        label = {
          Text(
            when {
              event != null -> "Event title"
              task.isSubtask -> "Subtask title"
              else -> "Task title"
            },
          )
        },
        placeholder = { Text(if (event != null) "Event title" else "e.g. Email jordan@acme.com or Call Sam") },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("task_editor_title_input"),
      )

      OutlinedTextField(
        value = notes,
        onValueChange = { notes = it },
        label = { Text(if (event != null) "Description" else "Notes (phones, emails, links)") },
        minLines = 2,
        maxLines = 4,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("task_editor_notes_input"),
      )

      if (event != null) {
        OutlinedTextField(
          value = location,
          onValueChange = { location = it },
          label = { Text("Location") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("event_editor_location_input"),
        )
      }

      val today = LocalDate.now()
      val selectedDateValue = dueDate
      val dateLabel = when (selectedDateValue) {
        null -> "No due date"
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> selectedDateValue.format(DATE_CHIP_FORMATTER)
      }
      val repeatOptions = remember {
        listOf(
          null to "None",
          "Daily" to "Daily",
          "Weekly" to "Weekly",
          "Monthly" to "Monthly",
          "Yearly" to "Yearly",
        )
      }
      val currentFrequencyLabel = formatRecurrenceLabel(recurrenceRule) ?: "None"

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PickerField(
          value = dateLabel,
          label = "Date",
          trailingIcon = Icons.Outlined.Event,
          trailingIconDescription = "Choose date",
          onClick = { showDatePicker = true },
          modifier = Modifier
            .weight(1f)
            .testTag("task_editor_date_field"),
        )

        if (event == null) {
          ExposedDropdownMenuBox(
            expanded = isFrequencyMenuExpanded,
            onExpandedChange = { isFrequencyMenuExpanded = it },
            modifier = Modifier.weight(1f),
          ) {
            OutlinedTextField(
              value = currentFrequencyLabel,
              onValueChange = {},
              readOnly = true,
              singleLine = true,
              label = { Text("Frequency") },
              trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = isFrequencyMenuExpanded)
              },
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .testTag("task_editor_frequency_dropdown"),
            )
            ExposedDropdownMenu(
              expanded = isFrequencyMenuExpanded,
              onDismissRequest = { isFrequencyMenuExpanded = false },
            ) {
              repeatOptions.forEach { (ruleValue, label) ->
                val currentLabel = formatRecurrenceLabel(recurrenceRule)
                val isSelected = (ruleValue == null && currentLabel == null) ||
                  (ruleValue != null && ruleValue.equals(currentLabel, ignoreCase = true))
                DropdownMenuItem(
                  text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  trailingIcon = if (isSelected) {
                    {
                      Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  } else {
                    null
                  },
                  onClick = {
                    recurrenceRule = ruleValue
                    isFrequencyMenuExpanded = false
                  },
                  modifier = Modifier.testTag("task_repeat_${label.lowercase()}"),
                )
              }
            }
          }
        }
      }

      if (event != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("All day", style = MaterialTheme.typography.bodyMedium)
          Switch(
            checked = isAllDay,
            onCheckedChange = { isAllDay = it },
            modifier = Modifier.testTag("event_editor_all_day_switch"),
          )
        }
      }

      if (event != null && !isAllDay) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          PickerField(
            value = formatLocalTime(dueTime ?: LocalTime.of(9, 0), use24HourFormat),
            label = "Start time",
            leadingIcon = Icons.Outlined.Schedule,
            onClick = { showTimePicker = true },
            modifier = Modifier
              .weight(1f)
              .testTag("event_editor_start_time_field"),
          )
          PickerField(
            value = eventEndTime?.let { formatLocalTime(it, use24HourFormat) }
              ?: formatLocalTime(dueTime?.plusHours(1) ?: LocalTime.of(10, 0), use24HourFormat),
            label = "End time",
            leadingIcon = Icons.Outlined.Schedule,
            onClick = { showEndTimePicker = true },
            modifier = Modifier
              .weight(1f)
              .testTag("event_editor_end_time_field"),
          )
        }
      } else if (event == null) {
        PickerField(
          value = dueTime?.let { formatLocalTime(it, use24HourFormat) } ?: "None",
          label = "Start time",
          leadingIcon = Icons.Outlined.Schedule,
          onClick = { showTimePicker = true },
          onClear = if (dueTime != null) {
            { dueTime = null }
          } else {
            null
          },
          clearContentDescription = "Clear start time",
          clearTestTag = "task_editor_start_time_clear",
          modifier = Modifier
            .fillMaxWidth()
            .testTag("task_editor_start_time_field"),
        )
      }

      if (event != null) {
        Column(
          verticalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.testTag("event_editor_invitees"),
        ) {
          Text(
            text = "Invitees",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (attendees.isNotEmpty()) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              attendees.forEach { email ->
                AssistChip(
                  onClick = { attendees = attendees.filterNot { it.equals(email, ignoreCase = true) } },
                  label = { Text(email, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  trailingIcon = {
                    Icon(
                      imageVector = Icons.Outlined.Close,
                      contentDescription = "Remove $email",
                      modifier = Modifier.size(16.dp),
                    )
                  },
                  modifier = Modifier.testTag("event_invitee_${email.hashCode()}"),
                )
              }
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = inviteeInput,
              onValueChange = {
                inviteeInput = it
                inviteeError = null
              },
              label = { Text("Add invitee") },
              placeholder = { Text("name@example.com") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                imeAction = ImeAction.Done,
              ),
              keyboardActions = KeyboardActions(onDone = { submitInvitees() }),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .weight(1f)
                .testTag("event_invitee_input"),
            )
            IconButton(
              onClick = { submitInvitees() },
              enabled = inviteeInput.isNotBlank(),
              modifier = Modifier
                .size(48.dp)
                .testTag("event_add_invitee_button"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = "Add invitee")
            }
          }
          inviteeError?.let { error ->
            Text(
              text = error,
              color = MaterialTheme.colorScheme.error,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
      } else if (!task.isSubtask) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Subtasks",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (task.id == 0L) {
            pendingSubtasks.forEachIndexed { index, subTitle ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Outlined.RadioButtonUnchecked,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .size(18.dp),
                )
                Text(
                  text = subTitle,
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = {
                    pendingSubtasks = pendingSubtasks.filterIndexed { i, _ -> i != index }
                  },
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Remove subtask",
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          } else {
            subtasks.forEach { sub ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("editor_subtask_row_${sub.id}"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(
                  onClick = { onToggleSubtaskCompleted(sub) },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(
                    imageVector = if (sub.isCompleted) {
                      Icons.Filled.CheckCircle
                    } else {
                      Icons.Outlined.RadioButtonUnchecked
                    },
                    contentDescription = if (sub.isCompleted) "Mark subtask incomplete" else "Complete subtask",
                    tint = if (sub.isCompleted) {
                      MaterialTheme.colorScheme.tertiary
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                  )
                }
                Text(
                  text = sub.title,
                  style = MaterialTheme.typography.bodyMedium.copy(
                    textDecoration = if (sub.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                  ),
                  color = if (sub.isCompleted) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                  } else {
                    MaterialTheme.colorScheme.onSurface
                  },
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = { onDeleteSubtask(sub) },
                  modifier = Modifier.testTag("delete_subtask_button_${sub.id}"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Delete subtask",
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = newSubtaskTitle,
              onValueChange = { newSubtaskTitle = it },
              label = { Text("Add subtask") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
              ),
              keyboardActions = KeyboardActions(onDone = { submitNewSubtask() }),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .weight(1f)
                .testTag("subtask_input"),
            )
            IconButton(
              onClick = { submitNewSubtask() },
              enabled = newSubtaskTitle.isNotBlank(),
              modifier = Modifier
                .size(48.dp)
                .testTag("add_subtask_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Add subtask",
              )
            }
          }
        }
      }

      if (event == null && liveActions.isNotEmpty()) {
        Text(
          text = "Detected actions",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          liveActions.forEach { action ->
            SubtleLineActionButton(
              action = action,
              onClick = { onExecuteSmartAction(action) },
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (event == null && task.id != 0L) {
          TextButton(
            onClick = { onDelete(task.id) },
            modifier = Modifier.testTag("task_delete_button"),
          ) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(4.dp))
            Text("Delete")
          }
        } else {
          Spacer(modifier = Modifier.size(1.dp))
        }

        Button(
          onClick = {
            if (event != null) {
              val zone = ZoneId.systemDefault()
              val date = dueDate ?: LocalDate.now()
              val startTime = dueTime ?: LocalTime.of(9, 0)
              val endTime = eventEndTime ?: startTime.plusHours(1)
              val endDayOffset = if (isAllDay) {
                originalEndDayOffset.coerceAtLeast(1)
              } else if (originalEndDayOffset > 1) {
                originalEndDayOffset
              } else if (!endTime.isAfter(startTime)) {
                1
              } else {
                0
              }
              val startMillis = if (isAllDay) {
                date.atStartOfDay(zone).toInstant().toEpochMilli()
              } else {
                date.atTime(startTime).atZone(zone).toInstant().toEpochMilli()
              }
              val endDate = date.plusDays(endDayOffset.toLong())
              val endMillis = if (isAllDay) {
                endDate.atStartOfDay(zone).toInstant().toEpochMilli()
              } else {
                endDate.atTime(endTime).atZone(zone).toInstant().toEpochMilli()
              }
              onSaveEvent?.invoke(
                event,
                event.copy(
                  title = title.trim(),
                  description = notes,
                  location = location,
                  startMillis = startMillis,
                  endMillis = endMillis,
                  allDay = isAllDay,
                  attendees = attendees,
                ),
              )
            } else {
              when {
                task.id == 0L && pendingSubtasks.isNotEmpty() && onSaveNewWithDetails != null -> {
                  onSaveNewWithDetails(title, notes, dueDate, dueTime, selectedListName, pendingSubtasks, recurrenceRule)
                }
                task.id == 0L && pendingSubtasks.isNotEmpty() && onSaveNewWithSubtasks != null -> {
                  onSaveNewWithSubtasks(title, notes, dueDate, selectedListName, pendingSubtasks)
                }
                onSaveWithDetails != null -> {
                  onSaveWithDetails(task.id, title, notes, dueDate, dueTime, selectedListName, recurrenceRule)
                }
                else -> {
                  onSave(task.id, title, notes, dueDate, selectedListName)
                }
              }
            }
          },
          enabled = title.isNotBlank() && !isSavingEvent,
          modifier = Modifier.testTag(if (event != null) "event_save_button" else "task_save_button"),
        ) {
          Text(if (isSavingEvent) "Saving…" else "Save")
        }
      }

      eventEditError?.let { error ->
        Text(
          text = error,
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
}

@Composable
private fun PickerField(
  value: String,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null,
  trailingIcon: ImageVector? = null,
  trailingIconDescription: String? = null,
  onClear: (() -> Unit)? = null,
  clearContentDescription: String = "Clear",
  clearTestTag: String? = null,
) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .clickable(role = Role.Button, onClick = onClick),
  ) {
    OutlinedTextField(
      value = value,
      onValueChange = {},
      readOnly = true,
      enabled = false,
      singleLine = true,
      label = { Text(label) },
      leadingIcon = leadingIcon?.let { icon ->
        {
          Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
        }
      },
      trailingIcon = when {
        onClear != null -> {
          { Spacer(modifier = Modifier.size(24.dp)) }
        }
        trailingIcon != null -> {
          {
            Icon(
              imageVector = trailingIcon,
              contentDescription = trailingIconDescription,
              modifier = Modifier.size(18.dp),
            )
          }
        }
        else -> null
      },
      colors = OutlinedTextFieldDefaults.colors(
        disabledTextColor = MaterialTheme.colorScheme.onSurface,
        disabledBorderColor = MaterialTheme.colorScheme.outline,
        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
      ),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.fillMaxWidth(),
    )
    if (onClear != null) {
      IconButton(
        onClick = onClear,
        modifier = Modifier
          .align(Alignment.CenterEnd)
          .padding(top = 6.dp, end = 4.dp)
          .size(48.dp)
          .then(if (clearTestTag != null) Modifier.testTag(clearTestTag) else Modifier),
      ) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = clearContentDescription,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTaskListBottomSheet(
  onDismiss: () -> Unit,
  onCreateList: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember { mutableStateOf("") }
  val focusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current

  fun submit() {
    val clean = name.trim()
    if (clean.isNotEmpty()) {
      onCreateList(clean)
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    LaunchedEffect(Unit) {
      focusRequester.requestFocus()
      keyboardController?.show()
    }
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "New task list",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )

      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("List name") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
          capitalization = KeyboardCapitalization.Sentences,
          imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .focusRequester(focusRequester)
          .testTag("new_task_list_name_input"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(onClick = onDismiss) {
          Text("Cancel")
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
          onClick = { submit() },
          enabled = name.isNotBlank(),
          modifier = Modifier.testTag("create_task_list_confirm_button"),
        ) {
          Text("Create")
        }
      }
    }
  }
}
