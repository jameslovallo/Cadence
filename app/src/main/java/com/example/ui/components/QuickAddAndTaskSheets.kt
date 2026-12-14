package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.domain.model.NaturalLanguageDraft
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.parser.SmartActionExtractor
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DATE_CHIP_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")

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
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val inputFocusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current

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

      // Mode switch: Auto / Event / Task
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        val options = listOf(
          Triple(null, "Auto", "quick_add_mode_auto"),
          Triple(false, "Event", "quick_add_mode_event"),
          Triple(true, "Task", "quick_add_mode_task"),
        )
        options.forEachIndexed { index, (modeValue, label, tag) ->
          SegmentedButton(
            selected = forceTask == modeValue,
            onClick = { onForceTaskChange(modeValue) },
            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            modifier = Modifier.testTag(tag),
          ) {
            Text(label)
          }
        }
      }

      OutlinedTextField(
        value = input,
        onValueChange = onInputChange,
        label = { Text("Type naturally") },
        placeholder = { Text("e.g. Coffee with Alex tomorrow at 10am at Blue Bottle") },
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
                text = if (draft.isTask) "Parsed Task" else "Parsed Event",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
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
            onClick = { onCreateInGoogleCalendar(draft) },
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
  smartActionExtractor: SmartActionExtractor,
  onDismiss: () -> Unit,
  onSave: (id: Long, title: String, notes: String, dueDate: LocalDate?, listName: String) -> Unit,
  onDelete: (Long) -> Unit,
  onOpenGoogleTasks: () -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var title by remember(task.id) { mutableStateOf(task.title) }
  var notes by remember(task.id) { mutableStateOf(task.notes) }
  var dueDate by remember(task.id) { mutableStateOf(task.dueDate) }

  val liveActions = remember(title, notes) {
    smartActionExtractor.extractForTask(title, notes)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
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
          text = if (task.id == 0L) "New Task" else "Edit Task",
          style = MaterialTheme.typography.titleLarge,
        )
        TextButton(onClick = onOpenGoogleTasks) {
          Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.size(4.dp))
          Text("Google Tasks")
        }
      }

      OutlinedTextField(
        value = title,
        onValueChange = { title = it },
        label = { Text("Task title") },
        placeholder = { Text("e.g. Email jordan@acme.com or Call Sam") },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("task_editor_title_input"),
      )

      OutlinedTextField(
        value = notes,
        onValueChange = { notes = it },
        label = { Text("Notes (phones, emails, links)") },
        minLines = 2,
        maxLines = 4,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("task_editor_notes_input"),
      )

      // Due Date quick selector
      val today = LocalDate.now()
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AssistChip(
          onClick = { dueDate = today },
          label = { Text("Today") },
        )
        AssistChip(
          onClick = { dueDate = today.plusDays(1) },
          label = { Text("Tomorrow") },
        )
        AssistChip(
          onClick = { dueDate = null },
          label = { Text(if (dueDate == null) "No due date ✓" else "Clear date") },
        )
      }

      if (liveActions.isNotEmpty()) {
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
        if (task.id != 0L) {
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
          onClick = { onSave(task.id, title, notes, dueDate, task.listName) },
          enabled = title.isNotBlank(),
          modifier = Modifier.testTag("task_save_button"),
        ) {
          Text("Save")
        }
      }
    }
  }
}
