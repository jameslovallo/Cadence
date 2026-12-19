package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CreationMode
import com.example.domain.model.INVALID_INVITEE_MESSAGE
import com.example.domain.model.InviteeSubmission
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.TaskNotesCodec
import com.example.domain.model.TaskSaveAction
import com.example.domain.model.buildSavedEvent
import com.example.domain.model.buildTaskSaveAction
import com.example.domain.model.computeScheduleTimeRange
import com.example.domain.model.fallbackEventCalendar
import com.example.domain.model.orderEditableCalendars
import com.example.domain.model.resolveEventTargetCalendar
import com.example.domain.model.resolveEventZone
import com.example.domain.model.resolveInviteeSubmission
import com.example.domain.model.resolveSelectableTaskLists
import com.example.domain.model.resolveSelectedCalendar
import com.example.domain.parser.SmartActionExtractor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEditorBottomSheet(
  initialMode: CreationMode,
  isCreatingNew: Boolean,
  selectedDate: LocalDate,
  task: TaskItem? = null,
  event: CalendarEvent? = null,
  calendars: List<CalendarAccountInfo> = emptyList(),
  defaultCalendarId: Long? = null,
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
      val eventZone = resolveEventZone(it, systemZone)
      Instant.ofEpochMilli(it.startMillis).atZone(eventZone)
    }
  }
  val initialEndZoned = remember(event?.id) {
    event?.let {
      val eventZone = resolveEventZone(it, systemZone)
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

  var recurrenceRule by remember(sessionKey) {
    mutableStateOf(
      when {
        event != null -> event.recurrenceRule
        task != null -> task.recurrenceRule
        else -> null
      },
    )
  }

  val orderedEditableCalendars = remember(calendars, defaultCalendarId) {
    orderEditableCalendars(calendars, defaultCalendarId)
  }
  var selectedCalendarId by remember(sessionKey) {
    mutableStateOf(event?.calendarId ?: orderedEditableCalendars.firstOrNull()?.id)
  }

  var attendees by remember(sessionKey) { mutableStateOf(event?.attendees.orEmpty()) }
  var isPeopleExpanded by remember(sessionKey) { mutableStateOf(event?.attendees?.isNotEmpty() == true) }
  var inviteeInput by remember(sessionKey) { mutableStateOf("") }
  var inviteeError by remember(sessionKey) { mutableStateOf<String?>(null) }

  var selectedListName by remember(sessionKey) {
    mutableStateOf(
      task?.listName?.ifBlank { null } ?: taskLists.firstOrNull()?.name ?: "My Tasks",
    )
  }
  var showTaskListDropdown by remember { mutableStateOf(false) }
  var showCalendarDropdown by remember { mutableStateOf(false) }

  var newSubtaskTitle by remember(sessionKey) { mutableStateOf("") }
  var pendingSubtasks by remember(sessionKey) { mutableStateOf(emptyList<String>()) }

  var showStartDatePicker by remember { mutableStateOf(false) }
  var showEndDatePicker by remember { mutableStateOf(false) }
  var showStartTimePicker by remember { mutableStateOf(false) }
  var showEndTimePicker by remember { mutableStateOf(false) }
  var showRepeatDialog by remember { mutableStateOf(false) }

  val isTaskMode = activeMode == CreationMode.TASK
  val isEventMode = activeMode == CreationMode.EVENT

  val selectedCalendar = remember(calendars, orderedEditableCalendars, selectedCalendarId, event) {
    resolveSelectedCalendar(
      event = event,
      calendars = calendars,
      orderedEditableCalendars = orderedEditableCalendars,
      selectedCalendarId = selectedCalendarId,
    )
  }

  val isSubscribedReadOnly = event != null && selectedCalendar?.canEdit == false
  val isEventEditable = !isSubscribedReadOnly && (event != null || calendars.isEmpty() || orderedEditableCalendars.isNotEmpty())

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
      }
      CreationMode.TASK -> {
        val currentStart = startTime
        if (isAllDay) {
          startTime = null
        } else if (currentStart == null) {
          startTime = lastNonNullTaskTime
        }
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
    when (val result = resolveInviteeSubmission(attendees, inviteeInput)) {
      InviteeSubmission.Ignored -> Unit
      InviteeSubmission.Invalid -> inviteeError = INVALID_INVITEE_MESSAGE
      is InviteeSubmission.Accepted -> {
        attendees = result.attendees
        inviteeInput = ""
        inviteeError = null
      }
    }
  }

  fun handleSave() {
    if (title.isBlank()) return
    if (isTaskMode) {
      when (
        val action = buildTaskSaveAction(
          title = title,
          notes = notes,
          startDate = startDate,
          isAllDay = isAllDay,
          startTime = startTime,
          listName = selectedListName,
          recurrenceRule = recurrenceRule,
          existingId = task?.id ?: 0L,
          pendingSubtasks = pendingSubtasks,
        )
      ) {
        is TaskSaveAction.SaveTask -> onSaveTask(
          action.id,
          action.title,
          action.notes,
          action.dueDate,
          action.dueTime,
          action.listName,
          action.recurrenceRule,
        )
        is TaskSaveAction.SaveNewWithSubtasks -> onSaveNewTaskWithSubtasks(
          action.title,
          action.notes,
          action.dueDate,
          action.dueTime,
          action.listName,
          action.pendingSubtasks,
          action.recurrenceRule,
        )
      }
    } else {
      if (!isEventEditable) return
      val zone = resolveEventZone(event, systemZone)
      val timeRange = computeScheduleTimeRange(
        isAllDay = isAllDay,
        startDate = startDate,
        endDate = endDate,
        startTime = startTime,
        endTime = endTime,
        selectedDate = selectedDate,
        zone = zone,
      )
      val targetCalendar = resolveEventTargetCalendar(selectedCalendar, orderedEditableCalendars)
      val finalEvent = buildSavedEvent(
        event = event,
        targetCalendar = targetCalendar,
        title = title,
        notes = notes,
        location = location,
        timeRange = timeRange,
        allDay = isAllDay,
        attendees = attendees,
        recurrenceRule = recurrenceRule,
      )
      if (event != null) {
        onSaveEvent(event, finalEvent)
      } else {
        onCreateEvent(targetCalendar ?: fallbackEventCalendar(), finalEvent)
      }
    }
  }

  val selectableLists = remember(taskLists, selectedListName) {
    resolveSelectableTaskLists(taskLists, selectedListName)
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
      if (!isTaskMode && isSubscribedReadOnly) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("editor_subscribed_readonly_banner"),
        ) {
          Text(
            text = "Subscribed calendar • Read-only",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        }
      }

      if (eventEditError != null && !isTaskMode) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = MaterialTheme.shapes.medium,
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

      ScheduleEditorHeaderSection(
        title = title,
        onTitleChange = { if (isTaskMode || isEventEditable) title = it },
        isTaskMode = isTaskMode,
        isEventEditable = isEventEditable,
        isCreatingNew = isCreatingNew,
        activeMode = activeMode,
        onSwitchMode = { switchCreationMode(it) },
        event = event,
        calendars = calendars,
        orderedEditableCalendars = orderedEditableCalendars,
        hasCalendarPermission = hasCalendarPermission,
        onRequestCalendarPermission = onRequestCalendarPermission,
        selectedCalendar = selectedCalendar,
        showCalendarDropdown = showCalendarDropdown,
        onShowCalendarDropdown = { showCalendarDropdown = it },
        onSelectCalendar = { selectedCalendarId = it },
        task = task,
        selectableLists = selectableLists,
        selectedListName = selectedListName,
        showTaskListDropdown = showTaskListDropdown,
        onShowTaskListDropdown = { showTaskListDropdown = it },
        onSelectList = { selectedListName = it },
      )

      ModalSectionDivider()

      ScheduleEditorScheduleSection(
        isTaskMode = isTaskMode,
        isEventMode = isEventMode,
        isEventEditable = isEventEditable,
        isAllDay = isAllDay,
        onAllDayChange = { checked ->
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
        startDate = startDate,
        endDate = endDate,
        startTime = startTime,
        endTime = endTime,
        use24HourFormat = use24HourFormat,
        recurrenceRule = recurrenceRule,
        onStartDateClick = { showStartDatePicker = true },
        onStartTimeClick = { showStartTimePicker = true },
        onEndDateClick = { showEndDatePicker = true },
        onEndTimeClick = { showEndTimePicker = true },
        onRepeatClick = { showRepeatDialog = true },
      )

      ModalSectionDivider()

      if (isTaskMode) {
        ScheduleEditorTaskDetailsSection(
          notes = notes,
          onNotesChange = { notes = it },
          task = task,
          pendingSubtasks = pendingSubtasks,
          onRemovePendingSubtask = { index ->
            pendingSubtasks = pendingSubtasks.filterIndexed { i, _ -> i != index }
          },
          subtasks = subtasks,
          onToggleSubtaskCompleted = onToggleSubtaskCompleted,
          onDeleteSubtask = onDeleteSubtask,
          newSubtaskTitle = newSubtaskTitle,
          onNewSubtaskTitleChange = { newSubtaskTitle = it },
          onSubmitSubtask = { submitNewSubtask() },
          liveActions = liveActions,
          onExecuteSmartAction = onExecuteSmartAction,
        )
      } else {
        ScheduleEditorEventDetailsSection(
          isEventEditable = isEventEditable,
          location = location,
          onLocationChange = { location = it },
          notes = notes,
          onNotesChange = { notes = it },
          attendees = attendees,
          onRemoveAttendee = { email ->
            attendees = attendees.filterNot { it.equals(email, ignoreCase = true) }
          },
          isPeopleExpanded = isPeopleExpanded,
          onTogglePeopleExpanded = { isPeopleExpanded = !isPeopleExpanded },
          inviteeInput = inviteeInput,
          onInviteeInputChange = {
            inviteeInput = it
            inviteeError = null
          },
          inviteeError = inviteeError,
          onSubmitInvitees = { submitInvitees() },
        )
      }

      val deleteAction: (() -> Unit)? = when {
        isTaskMode && task != null && task.id != 0L -> ({ onDeleteTask(task.id) })
        !isTaskMode && event != null && event.googleEventId != null && isEventEditable -> ({ onDeleteEvent(event) })
        else -> null
      }
      ModalActionBar(
        onClose = onDismiss,
        closeText = "Close",
        closeTestTag = "editor_close_button",
        deleteText = "Delete",
        onDelete = deleteAction,
        deleteEnabled = !isSavingEvent,
        deleteTestTag = if (isTaskMode) "task_delete_button" else "event_delete_button",
        onSave = if (isTaskMode || isEventEditable) ({ handleSave() }) else null,
        saveText = if (isSavingEvent) "Saving…" else "Save",
        saveEnabled = title.isNotBlank() && !isSavingEvent,
        saveTestTag = if (isTaskMode) "task_save_button" else "event_save_button",
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 16.dp),
      )
    }
  }
}
