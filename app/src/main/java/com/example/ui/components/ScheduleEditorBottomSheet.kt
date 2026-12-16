package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CreationMode
import com.example.domain.model.GoogleCalendarEventColors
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
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val MODAL_DATE_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val INVITEE_EMAIL_REGEX = Regex("^[^@\\s,;]+@[^@\\s,;]+\\.[^@\\s,;]+$")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduleEditorBottomSheet(
  initialMode: CreationMode,
  isCreatingNew: Boolean,
  selectedDate: LocalDate,
  task: TaskItem? = null,
  event: CalendarEvent? = null,
  calendars: List<CalendarAccountInfo> = emptyList(),
  taskLists: List<TaskListInfo> = emptyList(),
  hasCalendarPermission: Boolean = true,
  smartActionExtractor: SmartActionExtractor,
  use24HourFormat: Boolean = false,
  onDismiss: () -> Unit,
  onCreateEvent: (CalendarAccountInfo, CalendarEvent) -> Unit = { _, _ -> },
  onSaveEvent: (CalendarEvent, CalendarEvent) -> Unit = { _, _ -> },
  onDeleteEvent: (CalendarEvent) -> Unit = {},
  onRequestCalendarPermission: () -> Unit = {},
  onSaveTask: (id: Long, title: String, notes: String, dueDate: LocalDate?, dueTime: LocalTime?, listName: String, recurrenceRule: String?) -> Unit,
  onSaveNewTaskWithSubtasks: (title: String, notes: String, dueDate: LocalDate?, dueTime: LocalTime?, listName: String, pendingSubtasks: List<String>, recurrenceRule: String?) -> Unit,
  onDeleteTask: (Long) -> Unit = {},
  onExecuteSmartAction: (SmartAction) -> Unit = {},
  subtasks: List<TaskItem> = emptyList(),
  onAddSubtask: (TaskItem, String) -> Unit = { _, _ -> },
  onToggleSubtaskCompleted: (TaskItem) -> Unit = {},
  onDeleteSubtask: (TaskItem) -> Unit = {},
  eventEditError: String? = null,
  isSavingEvent: Boolean = false,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sessionKey = remember(initialMode, isCreatingNew, task?.id, event?.id) {
    Triple(initialMode, task?.id, event?.id)
  }

  var activeMode by remember(sessionKey) { mutableStateOf(initialMode) }
  var title by remember(sessionKey) {
    mutableStateOf(event?.title ?: task?.title.orEmpty())
  }
  var notes by remember(sessionKey) {
    mutableStateOf(
      event?.description ?: task?.let { TaskNotesCodec.parse(it.notes).userNotes }.orEmpty(),
    )
  }
  var location by remember(sessionKey) { mutableStateOf(event?.location.orEmpty()) }

  val systemZone = remember { ZoneId.systemDefault() }
  val initialStartZoned = remember(event?.id) {
    event?.let {
      val eventZone = it.timeZoneId?.let { id -> runCatching { ZoneId.of(id) }.getOrNull() } ?: systemZone
      Instant.ofEpochMilli(it.startMillis).atZone(eventZone)
    }
  }
  val initialEndZoned = remember(event?.id) {
    event?.let {
      val eventZone = it.timeZoneId?.let { id -> runCatching { ZoneId.of(id) }.getOrNull() } ?: systemZone
      val end = Instant.ofEpochMilli(it.endMillis).atZone(eventZone)
      if (it.allDay && ChronoUnit.DAYS.between(initialStartZoned!!.toLocalDate(), end.toLocalDate()) >= 1) {
        end.minusDays(1)
      } else {
        end
      }
    }
  }

  var isAllDay by remember(sessionKey) {
    mutableStateOf(
      when {
        event != null -> event.allDay
        initialMode == CreationMode.BIRTHDAY -> true
        task != null && task.id != 0L -> task.dueTime == null
        else -> false
      },
    )
  }

  var startDate by remember(sessionKey) {
    mutableStateOf(
      when {
        initialStartZoned != null -> initialStartZoned.toLocalDate()
        task != null -> task.dueDate
        else -> selectedDate
      },
    )
  }
  var endDate by remember(sessionKey) {
    mutableStateOf(
      initialEndZoned?.toLocalDate() ?: startDate ?: selectedDate,
    )
  }
  var startTime by remember(sessionKey) {
    mutableStateOf(
      when {
        initialStartZoned != null && event?.allDay != true -> initialStartZoned.toLocalTime()
        task != null -> task.dueTime
        else -> LocalTime.of(9, 0)
      },
    )
  }
  var lastNonNullTaskTime by remember(sessionKey) {
    mutableStateOf(task?.dueTime ?: LocalTime.of(9, 0))
  }
  var endTime by remember(sessionKey) {
    mutableStateOf(
      initialEndZoned?.takeIf { event?.allDay != true }?.toLocalTime() ?: LocalTime.of(10, 0),
    )
  }

  var timeZoneId by remember(sessionKey) {
    mutableStateOf(event?.timeZoneId ?: systemZone.id)
  }
  var recurrenceRule by remember(sessionKey) {
    mutableStateOf(
      when {
        event != null -> event.recurrenceRule
        initialMode == CreationMode.BIRTHDAY -> "Yearly"
        task != null -> task.recurrenceRule
        else -> null
      },
    )
  }

  var selectedCalendarId by remember(sessionKey, calendars) {
    mutableStateOf(
      event?.calendarId
        ?: calendars.firstOrNull { it.isVisible }?.id
        ?: calendars.firstOrNull()?.id,
    )
  }
  var colorId by remember(sessionKey) { mutableStateOf(event?.colorId) }
  var visibility by remember(sessionKey) { mutableStateOf(event?.visibility) }
  var transparency by remember(sessionKey) { mutableStateOf(event?.transparency ?: "opaque") }

  var attendees by remember(sessionKey) { mutableStateOf(event?.attendees.orEmpty()) }
  var isPeopleExpanded by remember(sessionKey) { mutableStateOf(event?.attendees?.isNotEmpty() == true) }
  var inviteeInput by remember(sessionKey) { mutableStateOf("") }
  var inviteeError by remember(sessionKey) { mutableStateOf<String?>(null) }

  var selectedListName by remember(sessionKey) {
    mutableStateOf(
      task?.listName?.ifBlank { null } ?: taskLists.firstOrNull()?.name ?: "My Tasks",
    )
  }
  var isListMenuExpanded by remember { mutableStateOf(false) }
  var isVisibilityMenuExpanded by remember { mutableStateOf(false) }

  var newSubtaskTitle by remember(sessionKey) { mutableStateOf("") }
  var pendingSubtasks by remember(sessionKey) { mutableStateOf(emptyList<String>()) }

  var showStartDatePicker by remember { mutableStateOf(false) }
  var showEndDatePicker by remember { mutableStateOf(false) }
  var showStartTimePicker by remember { mutableStateOf(false) }
  var showEndTimePicker by remember { mutableStateOf(false) }
  var showRepeatDialog by remember { mutableStateOf(false) }
  var showColorDialog by remember { mutableStateOf(false) }
  var showTimeZoneDialog by remember { mutableStateOf(false) }

  val isTaskMode = activeMode == CreationMode.TASK
  val isBirthdayMode = activeMode == CreationMode.BIRTHDAY
  val isEventMode = activeMode == CreationMode.EVENT

  val selectedCalendar = remember(calendars, selectedCalendarId, event) {
    calendars.firstOrNull { it.id == selectedCalendarId }
      ?: event?.let {
        CalendarAccountInfo(
          id = it.calendarId,
          displayName = it.calendarName.ifBlank { "Calendar" },
          accountName = "",
          colorInt = it.colorInt,
          googleCalendarId = it.googleCalendarId,
        )
      }
  }
  val effectiveCalendarColorInt = selectedCalendar?.colorInt ?: event?.colorInt ?: 0
  val activeColorOption = GoogleCalendarEventColors.findById(colorId)
  val dotColor = if (activeColorOption != null) {
    Color(activeColorOption.colorInt)
  } else {
    rememberEventAccentColor(effectiveCalendarColorInt)
  }

  val liveActions = remember(title, notes, isTaskMode) {
    if (isTaskMode) smartActionExtractor.extractForTask(title, notes) else emptyList()
  }

  fun switchCreationMode(target: CreationMode) {
    if (!isCreatingNew || target == activeMode) return
    activeMode = target
    when (target) {
      CreationMode.EVENT -> {
        isAllDay = false
        if (startDate == null) startDate = selectedDate
        if (endDate.isBefore(startDate)) endDate = startDate!!
        if (startTime == null) startTime = LocalTime.of(9, 0)
        endTime = startTime!!.plusHours(1)
        if (recurrenceRule.equals("Yearly", ignoreCase = true) || recurrenceRule == "RRULE:FREQ=YEARLY") {
          recurrenceRule = null
        }
      }
      CreationMode.TASK -> {
        val currentStart = startTime
        if (isAllDay) {
          startTime = null
        } else if (currentStart == null) {
          startTime = lastNonNullTaskTime
        }
      }
      CreationMode.BIRTHDAY -> {
        isAllDay = true
        if (startDate == null) startDate = selectedDate
        endDate = startDate!!
        recurrenceRule = "Yearly"
      }
    }
  }

  fun submitNewSubtask() {
    val trimmed = newSubtaskTitle.trim()
    if (trimmed.isEmpty()) return
    if (task == null || task.id == 0L) {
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

  fun handleSave() {
    if (title.isBlank()) return
    if (isTaskMode) {
      val resolvedTime = if (isAllDay) null else startTime
      val existingId = task?.id ?: 0L
      if (existingId == 0L && pendingSubtasks.isNotEmpty()) {
        onSaveNewTaskWithSubtasks(
          title,
          notes,
          startDate,
          resolvedTime,
          selectedListName,
          pendingSubtasks,
          recurrenceRule,
        )
      } else {
        onSaveTask(
          existingId,
          title,
          notes,
          startDate,
          resolvedTime,
          selectedListName,
          recurrenceRule,
        )
      }
    } else {
      val zone = runCatching { ZoneId.of(timeZoneId) }.getOrDefault(systemZone)
      val effectiveStartDate = startDate ?: selectedDate
      val effectiveEndDate = if (isBirthdayMode) {
        effectiveStartDate
      } else {
        maxOf(endDate, effectiveStartDate)
      }
      val effectiveStartTime = startTime ?: LocalTime.of(9, 0)
      val effectiveEndTime = endTime
      val startMillis = if (isAllDay) {
        effectiveStartDate.atStartOfDay(zone).toInstant().toEpochMilli()
      } else {
        effectiveStartDate.atTime(effectiveStartTime).atZone(zone).toInstant().toEpochMilli()
      }
      val endMillis = if (isAllDay) {
        effectiveEndDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
      } else {
        val candidate = effectiveEndDate.atTime(effectiveEndTime).atZone(zone).toInstant().toEpochMilli()
        if (candidate <= startMillis) {
          effectiveStartDate.atTime(effectiveStartTime.plusHours(1)).atZone(zone).toInstant().toEpochMilli()
        } else {
          candidate
        }
      }
      val targetCalendar = selectedCalendar ?: calendars.firstOrNull()
      val baseEvent = event ?: CalendarEvent(
        id = 0L,
        calendarId = targetCalendar?.id ?: 0L,
        calendarName = targetCalendar?.displayName.orEmpty(),
        title = title.trim(),
        description = notes.trim(),
        location = if (isBirthdayMode) "" else location.trim(),
        startMillis = startMillis,
        endMillis = endMillis,
        allDay = isAllDay,
        colorInt = activeColorOption?.colorInt ?: targetCalendar?.colorInt ?: 0,
        googleCalendarId = targetCalendar?.googleCalendarId,
      )
      val finalEvent = baseEvent.copy(
        title = title.trim(),
        description = notes.trim(),
        location = if (isBirthdayMode) "" else location.trim(),
        startMillis = startMillis,
        endMillis = endMillis,
        allDay = isAllDay,
        colorInt = activeColorOption?.colorInt ?: targetCalendar?.colorInt ?: baseEvent.colorInt,
        attendees = if (isBirthdayMode) emptyList() else attendees,
        recurrenceRule = recurrenceRule,
        colorId = colorId,
        timeZoneId = if (isAllDay) null else timeZoneId,
        visibility = if (isBirthdayMode) null else visibility,
        transparency = if (isBirthdayMode) null else transparency,
      )
      if (event != null) {
        onSaveEvent(event, finalEvent)
      } else if (targetCalendar != null) {
        onCreateEvent(targetCalendar, finalEvent)
      } else {
        onCreateEvent(
          CalendarAccountInfo(
            id = 0L,
            displayName = "Calendar",
            accountName = "",
            colorInt = 0,
            googleCalendarId = null,
          ),
          finalEvent,
        )
      }
    }
  }

  if (showStartDatePicker) {
    EditorDatePickerDialog(
      initialDate = startDate ?: selectedDate,
      allowClear = isTaskMode && startDate != null,
      onConfirm = { picked ->
        startDate = picked
        if (picked == null) {
          startTime = null
        } else if (endDate.isBefore(picked)) {
          endDate = picked
        }
        showStartDatePicker = false
      },
      onDismiss = { showStartDatePicker = false },
    )
  }

  if (showEndDatePicker) {
    EditorDatePickerDialog(
      initialDate = endDate,
      allowClear = false,
      onConfirm = { picked ->
        if (picked != null) {
          val baseStart = startDate ?: selectedDate
          endDate = if (picked.isBefore(baseStart)) baseStart else picked
        }
        showEndDatePicker = false
      },
      onDismiss = { showEndDatePicker = false },
    )
  }

  if (showStartTimePicker) {
    EditorTimePickerDialog(
      initialTime = startTime ?: lastNonNullTaskTime,
      is24Hour = use24HourFormat,
      allowClear = isTaskMode && startTime != null,
      onConfirm = { picked ->
        if (picked == null) {
          startTime = null
          isAllDay = true
        } else {
          startTime = picked
          lastNonNullTaskTime = picked
          isAllDay = false
          if (startDate == null) startDate = selectedDate
          if (!isTaskMode && endDate == (startDate ?: selectedDate) && !endTime.isAfter(picked)) {
            endTime = picked.plusHours(1)
          }
        }
        showStartTimePicker = false
      },
      onDismiss = { showStartTimePicker = false },
    )
  }

  if (showEndTimePicker) {
    EditorTimePickerDialog(
      initialTime = endTime,
      is24Hour = use24HourFormat,
      allowClear = false,
      onConfirm = { picked ->
        if (picked != null) {
          endTime = picked
        }
        showEndTimePicker = false
      },
      onDismiss = { showEndTimePicker = false },
    )
  }

  if (showRepeatDialog) {
    EditorRepeatDialog(
      selectedRule = recurrenceRule,
      onSelect = { recurrenceRule = it },
      onDismiss = { showRepeatDialog = false },
    )
  }

  if (showColorDialog) {
    EditorEventColorDialog(
      selectedColorId = colorId,
      defaultCalendarColorInt = effectiveCalendarColorInt,
      onSelectColorId = { colorId = it },
      onDismiss = { showColorDialog = false },
    )
  }

  if (showTimeZoneDialog) {
    EditorTimeZoneDialog(
      selectedZoneId = timeZoneId,
      onSelectZoneId = { timeZoneId = it },
      onDismiss = { showTimeZoneDialog = false },
    )
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    dragHandle = { BottomSheetDefaults.DragHandle() },
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(bottom = 28.dp),
    ) {
      // Top Action Bar (X on left, Delete + Save pill on right)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 4.dp, end = 16.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("editor_close_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Close editor",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (isTaskMode && task != null && task.id != 0L) {
            IconButton(
              onClick = { onDeleteTask(task.id) },
              modifier = Modifier.testTag("task_delete_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Delete task",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else if (!isTaskMode && event != null && event.googleEventId != null) {
            IconButton(
              onClick = { onDeleteEvent(event) },
              enabled = !isSavingEvent,
              modifier = Modifier.testTag("event_delete_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Delete event",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Button(
            onClick = { handleSave() },
            enabled = title.isNotBlank() && !isSavingEvent,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
            modifier = Modifier.testTag(if (isTaskMode) "task_save_button" else "event_save_button"),
          ) {
            Text(
              text = if (isSavingEvent) "Saving…" else "Save",
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }

      if (eventEditError != null && !isTaskMode) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = eventEditError,
              color = MaterialTheme.colorScheme.onErrorContainer,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.weight(1f),
            )
            if (!hasCalendarPermission) {
              TextButton(onClick = onRequestCalendarPermission) {
                Text("Connect")
              }
            }
          }
        }
      }

      // Title + Event/Task/Birthday Type Switcher aligned at 56.dp
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 56.dp, end = 20.dp, top = 4.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        ModalInlineTextField(
          value = title,
          onValueChange = { title = it },
          placeholder = "Add title",
          textStyle = MaterialTheme.typography.headlineSmall.copy(
            color = MaterialTheme.colorScheme.onSurface,
          ),
          placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Next,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("task_editor_title_input"),
        )

        if (isCreatingNew) {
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
                CreationMode.BIRTHDAY -> "Birthday"
              }
              FilterChip(
                selected = selected,
                onClick = { switchCreationMode(mode) },
                label = { Text(label) },
                shape = RoundedCornerShape(10.dp),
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
        } else {
          val modeLabel = if (isTaskMode) {
            if (task?.isSubtask == true) "Subtask" else "Task"
          } else {
            "Event"
          }
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.testTag("editor_type_${modeLabel.lowercase()}"),
          ) {
            Text(
              text = modeLabel,
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
          }
        }
      }

      ModalSectionDivider()

      // Calendar Chips Strip (Event / Birthday modes)
      if (!isTaskMode) {
        val visibleCalendarChips = if (event != null && selectedCalendar != null) {
          listOf(selectedCalendar)
        } else {
          calendars
        }
        if (visibleCalendarChips.isNotEmpty()) {
          LazyRow(
            contentPadding = PaddingValues(start = 56.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("editor_calendar_chips_row"),
          ) {
            items(visibleCalendarChips, key = { it.id }) { cal ->
              val isSelected = cal.id == selectedCalendar?.id
              val calAccent = rememberEventAccentColor(cal.colorInt)
              FilterChip(
                selected = isSelected,
                onClick = { if (event == null) selectedCalendarId = cal.id },
                leadingIcon = {
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(calAccent),
                  )
                },
                label = {
                  Text(
                    text = cal.displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                shape = RoundedCornerShape(10.dp),
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                  selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                  containerColor = Color.Transparent,
                  labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                border = if (isSelected) {
                  null
                } else {
                  FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = false,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                    borderWidth = 1.dp,
                  )
                },
                modifier = Modifier.testTag("editor_calendar_chip_${cal.id}"),
              )
            }
          }
          ModalSectionDivider()
        } else if (!hasCalendarPermission) {
          ModalIconRow(
            icon = Icons.Outlined.PeopleOutline,
            onClick = onRequestCalendarPermission,
            modifier = Modifier.testTag("editor_connect_calendar_row"),
          ) {
            Text(
              text = "Connect Google Calendar to pick a calendar",
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          ModalSectionDivider()
        }
      }

      // Schedule Block: All-day switch, Start/End dates & times, Timezone, Repeat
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
              onCheckedChange = { checked ->
                isAllDay = checked
                if (isTaskMode) {
                  if (checked) {
                    startTime?.let { lastNonNullTaskTime = it }
                    startTime = null
                  } else {
                    startTime = lastNonNullTaskTime
                    if (startDate == null) startDate = selectedDate
                  }
                }
              },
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
          dateText = startDate?.format(MODAL_DATE_FORMATTER) ?: "Add date",
          isDatePlaceholder = startDate == null,
          timeText = if (isTaskMode) {
            startTime?.let { formatLocalTime(it, use24HourFormat) } ?: "Add time"
          } else {
            formatLocalTime(startTime ?: LocalTime.of(9, 0), use24HourFormat)
          },
          isTimePlaceholder = isTaskMode && startTime == null,
          showTime = !isAllDay,
          onDateClick = { showStartDatePicker = true },
          onTimeClick = { showStartTimePicker = true },
          dateTag = "editor_start_date_button",
          timeTag = "editor_start_time_button",
        )

        // End Date & End Time row (Event mode)
        AnimatedVisibility(
          visible = isEventMode,
          enter = androidx.compose.animation.expandVertically(spring()),
          exit = androidx.compose.animation.shrinkVertically(spring()),
        ) {
          DateTimeInlineRow(
            dateText = endDate.format(MODAL_DATE_FORMATTER),
            isDatePlaceholder = false,
            timeText = formatLocalTime(endTime, use24HourFormat),
            isTimePlaceholder = false,
            showTime = !isAllDay,
            onDateClick = { showEndDatePicker = true },
            onTimeClick = { showEndTimePicker = true },
            dateTag = "editor_end_date_button",
            timeTag = "editor_end_time_button",
          )
        }

        // Timezone row (Event mode when not all-day)
        AnimatedVisibility(
          visible = isEventMode && !isAllDay,
          enter = androidx.compose.animation.expandVertically(spring()),
          exit = androidx.compose.animation.shrinkVertically(spring()),
        ) {
          ModalIconRow(
            icon = Icons.Outlined.Public,
            onClick = { showTimeZoneDialog = true },
            modifier = Modifier.testTag("editor_timezone_row"),
          ) {
            Text(
              text = formatTimeZoneDisplayName(timeZoneId),
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Repeat row (All modes)
        ModalIconRow(
          icon = Icons.Outlined.Repeat,
          onClick = { showRepeatDialog = true },
          modifier = Modifier.testTag("editor_repeat_row"),
        ) {
          Text(
            text = formatRecurrenceLabel(recurrenceRule) ?: "Does not repeat",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      ModalSectionDivider()

      if (isTaskMode) {
        // Task Details Row
        ModalIconRow(icon = Icons.AutoMirrored.Outlined.Notes) {
          ModalInlineTextField(
            value = notes,
            onValueChange = { notes = it },
            placeholder = "Add details",
            textStyle = MaterialTheme.typography.bodyLarge.copy(
              color = MaterialTheme.colorScheme.onSurface,
            ),
            placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            singleLine = false,
            minLines = 1,
            maxLines = 4,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("task_editor_notes_input"),
          )
        }

        ModalSectionDivider()

        // Task List Selector Row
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
        val canChangeList = selectableLists.size > 1 && task?.isSubtask != true
        Box(modifier = Modifier.fillMaxWidth()) {
          ModalIconRow(
            icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
            onClick = if (canChangeList) ({ isListMenuExpanded = true }) else null,
            modifier = Modifier.testTag("task_editor_list_selector"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = selectedListName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              if (canChangeList) {
                Icon(
                  imageVector = Icons.Outlined.KeyboardArrowDown,
                  contentDescription = "Choose task list",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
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

        if (task?.isSubtask != true) {
          ModalSectionDivider()

          // Subtasks section
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 4.dp),
          ) {
            if (task == null || task.id == 0L) {
              pendingSubtasks.forEachIndexed { index, subTitle ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 56.dp, end = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(12.dp))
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
                    .padding(start = 44.dp, end = 8.dp)
                    .testTag("editor_subtask_row_${sub.id}"),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  IconButton(onClick = { onToggleSubtaskCompleted(sub) }) {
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

            ModalIconRow(icon = Icons.Outlined.Checklist) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ModalInlineTextField(
                  value = newSubtaskTitle,
                  onValueChange = { newSubtaskTitle = it },
                  placeholder = "Add subtask",
                  textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                  ),
                  placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                  ),
                  keyboardActions = KeyboardActions(onDone = { submitNewSubtask() }),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("subtask_input"),
                )
                IconButton(
                  onClick = { submitNewSubtask() },
                  enabled = newSubtaskTitle.isNotBlank(),
                  modifier = Modifier.testTag("add_subtask_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add subtask",
                  )
                }
              }
            }
          }
        }

        if (liveActions.isNotEmpty()) {
          ModalSectionDivider()
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 56.dp, end = 20.dp, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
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
        }
      } else if (isBirthdayMode) {
        // Birthday: Event Color + Description
        ModalIconRow(
          leadingContent = {
            Box(
              modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(dotColor),
            )
          },
          onClick = { showColorDialog = true },
          modifier = Modifier.testTag("editor_color_row"),
        ) {
          Text(
            text = activeColorOption?.name ?: "Default color",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        ModalSectionDivider()

        ModalIconRow(icon = Icons.AutoMirrored.Outlined.Notes) {
          ModalInlineTextField(
            value = notes,
            onValueChange = { notes = it },
            placeholder = "Add description",
            textStyle = MaterialTheme.typography.bodyLarge.copy(
              color = MaterialTheme.colorScheme.onSurface,
            ),
            placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            singleLine = false,
            minLines = 1,
            maxLines = 4,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("task_editor_notes_input"),
          )
        }
      } else {
        // Event Mode Sections: People, Location, Color, Description, Visibility, Busy/Free

        // Add people
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("event_editor_invitees"),
        ) {
          ModalIconRow(
            icon = Icons.Outlined.PeopleOutline,
            onClick = { isPeopleExpanded = !isPeopleExpanded },
            modifier = Modifier.testTag("editor_add_people_row"),
          ) {
            Text(
              text = if (attendees.isEmpty()) "Add people" else "${attendees.size} invited",
              style = MaterialTheme.typography.bodyLarge,
              color = if (attendees.isEmpty()) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            )
          }

          AnimatedVisibility(visible = isPeopleExpanded || attendees.isNotEmpty()) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 56.dp, end = 16.dp, bottom = 10.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                Surface(
                  color = MaterialTheme.colorScheme.surfaceContainerHigh,
                  shape = RoundedCornerShape(12.dp),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                  modifier = Modifier.weight(1f),
                ) {
                  ModalInlineTextField(
                    value = inviteeInput,
                    onValueChange = {
                      inviteeInput = it
                      inviteeError = null
                    },
                    placeholder = "name@example.com",
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                      color = MaterialTheme.colorScheme.onSurface,
                    ),
                    placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                      capitalization = KeyboardCapitalization.None,
                      imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submitInvitees() }),
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 12.dp, vertical = 10.dp)
                      .testTag("event_invitee_input"),
                  )
                }
                IconButton(
                  onClick = { submitInvitees() },
                  enabled = inviteeInput.isNotBlank(),
                  modifier = Modifier.testTag("event_add_invitee_button"),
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
          }
        }

        ModalSectionDivider()

        // Add location
        ModalIconRow(icon = Icons.Outlined.Place) {
          ModalInlineTextField(
            value = location,
            onValueChange = { location = it },
            placeholder = "Add location",
            textStyle = MaterialTheme.typography.bodyLarge.copy(
              color = MaterialTheme.colorScheme.onSurface,
            ),
            placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
              capitalization = KeyboardCapitalization.Sentences,
              imeAction = ImeAction.Next,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("event_editor_location_input"),
          )
        }

        ModalSectionDivider()

        // Event color
        ModalIconRow(
          leadingContent = {
            Box(
              modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(dotColor),
            )
          },
          onClick = { showColorDialog = true },
          modifier = Modifier.testTag("editor_color_row"),
        ) {
          Text(
            text = activeColorOption?.name ?: "Default color",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        ModalSectionDivider()

        // Add description
        ModalIconRow(icon = Icons.AutoMirrored.Outlined.Notes) {
          ModalInlineTextField(
            value = notes,
            onValueChange = { notes = it },
            placeholder = "Add description",
            textStyle = MaterialTheme.typography.bodyLarge.copy(
              color = MaterialTheme.colorScheme.onSurface,
            ),
            placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            singleLine = false,
            minLines = 1,
            maxLines = 4,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("task_editor_notes_input"),
          )
        }

        ModalSectionDivider()

        // Visibility
        val currentVisibilityLabel = VISIBILITY_OPTIONS.firstOrNull {
          it.first.equals(visibility, ignoreCase = true)
        }?.second ?: "Default visibility"
        Box(modifier = Modifier.fillMaxWidth()) {
          ModalIconRow(
            icon = Icons.Outlined.LockOpen,
            onClick = { isVisibilityMenuExpanded = true },
            modifier = Modifier.testTag("editor_visibility_row"),
          ) {
            Text(
              text = currentVisibilityLabel,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          DropdownMenu(
            expanded = isVisibilityMenuExpanded,
            onDismissRequest = { isVisibilityMenuExpanded = false },
          ) {
            VISIBILITY_OPTIONS.forEach { (value, label) ->
              DropdownMenuItem(
                text = { Text(label) },
                trailingIcon = if (value == visibility) {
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
                  visibility = value
                  isVisibilityMenuExpanded = false
                },
              )
            }
          }
        }

        ModalSectionDivider()

        // Availability (Busy / Free)
        ModalIconRow(
          icon = Icons.Outlined.EventBusy,
          onClick = {
            transparency = if (transparency == "transparent") "opaque" else "transparent"
          },
          modifier = Modifier.testTag("editor_availability_row"),
        ) {
          Text(
            text = if (transparency == "transparent") "Free" else "Busy",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}

@Composable
private fun ModalSectionDivider() {
  HorizontalDivider(
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
  )
}

@Composable
private fun DateTimeInlineRow(
  dateText: String,
  isDatePlaceholder: Boolean,
  timeText: String,
  isTimePlaceholder: Boolean,
  showTime: Boolean,
  onDateClick: () -> Unit,
  onTimeClick: () -> Unit,
  dateTag: String,
  timeTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(start = 56.dp, end = 16.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(role = Role.Button, onClick = onDateClick)
        .padding(end = 12.dp)
        .testTag(dateTag),
      contentAlignment = Alignment.CenterStart,
    ) {
      Text(
        text = dateText,
        style = MaterialTheme.typography.bodyLarge,
        color = if (isDatePlaceholder) {
          MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        } else {
          MaterialTheme.colorScheme.onSurface
        },
      )
    }

    AnimatedVisibility(visible = showTime) {
      Box(
        modifier = Modifier
          .heightIn(min = 48.dp)
          .clip(RoundedCornerShape(10.dp))
          .clickable(role = Role.Button, onClick = onTimeClick)
          .padding(horizontal = 4.dp)
          .testTag(timeTag),
        contentAlignment = Alignment.CenterEnd,
      ) {
        Text(
          text = timeText,
          style = MaterialTheme.typography.bodyLarge,
          color = if (isTimePlaceholder) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
          } else {
            MaterialTheme.colorScheme.onSurface
          },
        )
      }
    }
  }
}

@Composable
private fun ModalIconRow(
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  leadingContent: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 54.dp)
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(end = 20.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.width(56.dp),
      contentAlignment = Alignment.Center,
    ) {
      when {
        leadingContent != null -> leadingContent()
        icon != null -> Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(22.dp),
        )
      }
    }
    Box(
      modifier = Modifier
        .weight(1f)
        .padding(vertical = 8.dp),
      contentAlignment = Alignment.CenterStart,
    ) {
      content()
    }
  }
}

@Composable
private fun ModalInlineTextField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  textStyle: TextStyle,
  placeholderColor: Color,
  modifier: Modifier = Modifier,
  singleLine: Boolean = true,
  minLines: Int = 1,
  maxLines: Int = if (singleLine) 1 else 6,
  keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
  keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
  BasicTextField(
    value = value,
    onValueChange = onValueChange,
    textStyle = textStyle,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    modifier = modifier,
    decorationBox = { innerTextField ->
      Box(contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) {
          Text(
            text = placeholder,
            style = textStyle,
            color = placeholderColor,
          )
        }
        innerTextField()
      }
    },
  )
}
