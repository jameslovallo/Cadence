package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleEditorTaskDetailsSection(
  notes: String,
  onNotesChange: (String) -> Unit,
  task: TaskItem?,
  pendingSubtasks: List<String>,
  onRemovePendingSubtask: (Int) -> Unit,
  subtasks: List<TaskItem>,
  onToggleSubtaskCompleted: (TaskItem) -> Unit,
  onDeleteSubtask: (TaskItem) -> Unit,
  newSubtaskTitle: String,
  onNewSubtaskTitleChange: (String) -> Unit,
  onSubmitSubtask: () -> Unit,
  liveActions: List<SmartAction>,
  onExecuteSmartAction: (SmartAction) -> Unit,
) {
  // Task Details Row
  ModalIconRow(icon = Icons.AutoMirrored.Outlined.Notes) {
    ModalInlineTextField(
      value = notes,
      onValueChange = onNotesChange,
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
              onClick = { onRemovePendingSubtask(index) },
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
          val checkboxInteractionSource = remember { MutableInteractionSource() }
          val isCheckboxPressed by checkboxInteractionSource.collectIsPressedAsState()
          val checkboxHighlightAlpha by animateFloatAsState(
            targetValue = if (isCheckboxPressed) 0.12f else 0f,
            label = "subtask_checkbox_highlight",
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 44.dp, end = 8.dp)
              .testTag("editor_subtask_row_${sub.id}"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier.size(48.dp),
              contentAlignment = Alignment.Center,
            ) {
              Box(
                modifier = Modifier
                  .size(18.dp)
                  .clip(CircleShape)
                  .clickable(
                    interactionSource = checkboxInteractionSource,
                    indication = null,
                    role = Role.Checkbox,
                    onClick = { onToggleSubtaskCompleted(sub) },
                  ),
                contentAlignment = Alignment.Center,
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
                // Draw the press highlight above the icon so the ring cannot hide it.
                Box(
                  modifier = Modifier
                    .matchParentSize()
                    .background(
                      color = MaterialTheme.colorScheme.onSurface.copy(alpha = checkboxHighlightAlpha),
                      shape = CircleShape,
                    ),
                )
              }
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
            onValueChange = onNewSubtaskTitleChange,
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
            keyboardActions = KeyboardActions(onDone = { onSubmitSubtask() }),
            modifier = Modifier
              .weight(1f)
              .testTag("subtask_input"),
          )
          IconButton(
            onClick = { onSubmitSubtask() },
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
}
