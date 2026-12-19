package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleEditorEventDetailsSection(
  isEventEditable: Boolean,
  location: String,
  onLocationChange: (String) -> Unit,
  notes: String,
  onNotesChange: (String) -> Unit,
  attendees: List<String>,
  onRemoveAttendee: (String) -> Unit,
  isPeopleExpanded: Boolean,
  onTogglePeopleExpanded: () -> Unit,
  inviteeInput: String,
  onInviteeInputChange: (String) -> Unit,
  inviteeError: String?,
  onSubmitInvitees: () -> Unit,
) {
  // Event Mode Sections: Location, People, Description

  // Add location (shown before Add people)
  ModalIconRow(icon = Icons.Outlined.Place) {
    ModalInlineTextField(
      value = location,
      onValueChange = { if (isEventEditable) onLocationChange(it) },
      placeholder = "Add location",
      textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onSurface,
      ),
      placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
      singleLine = true,
      readOnly = !isEventEditable,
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

  // Add people
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("event_editor_invitees"),
  ) {
    ModalIconRow(
      icon = Icons.Outlined.PeopleOutline,
      onClick = if (isEventEditable) onTogglePeopleExpanded else null,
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

    AnimatedVisibility(visible = (isPeopleExpanded && isEventEditable) || attendees.isNotEmpty()) {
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
                onClick = {
                  if (isEventEditable) {
                    onRemoveAttendee(email)
                  }
                },
                enabled = isEventEditable,
                label = { Text(email, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = if (isEventEditable) {
                  {
                    Icon(
                      imageVector = Icons.Outlined.Close,
                      contentDescription = "Remove $email",
                      modifier = Modifier.size(16.dp),
                    )
                  }
                } else {
                  null
                },
                modifier = Modifier.testTag("event_invitee_${email.hashCode()}"),
              )
            }
          }
        }
        if (isEventEditable) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              shape = MaterialTheme.shapes.small,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.weight(1f),
            ) {
              ModalInlineTextField(
                value = inviteeInput,
                onValueChange = onInviteeInputChange,
                placeholder = "name@example.com",
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                  color = MaterialTheme.colorScheme.onSurface,
                ),
                placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                  capitalization = KeyboardCapitalization.Sentences,
                  imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmitInvitees() }),
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp)
                  .testTag("event_invitee_input"),
              )
            }
            IconButton(
              onClick = { onSubmitInvitees() },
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
  }

  ModalSectionDivider()

  // Add description
  ModalIconRow(icon = Icons.AutoMirrored.Outlined.Notes) {
    ModalInlineTextField(
      value = notes,
      onValueChange = { if (isEventEditable) onNotesChange(it) },
      placeholder = "Add description",
      textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onSurface,
      ),
      placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
      singleLine = false,
      minLines = 1,
      maxLines = 4,
      readOnly = !isEventEditable,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("task_editor_notes_input"),
    )
  }
}
