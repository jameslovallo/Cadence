package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.ui.agenda.AgendaUiState
import com.example.ui.components.TaskAgendaRow

@Composable
fun TasksScreen(
  uiState: AgendaUiState,
  isMediumOrWider: Boolean,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onOpenGoogleTasks: () -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onRequestContactsPermission: () -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
) {
  val horizontalPad = if (isMediumOrWider) 24.dp else 16.dp
  val activeTasks = uiState.tasks.filter { !it.isCompleted }
  val completedTasks = uiState.tasks.filter { it.isCompleted }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = horizontalPad, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 760.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Tasks",
          style = MaterialTheme.typography.headlineSmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onOpenGoogleTasks,
            modifier = Modifier.testTag("open_google_tasks_button"),
          ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Google Tasks")
          }
        }
      }

      if (!uiState.hasContactsPermission) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainer,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Contacts,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text("Contact matching", style = MaterialTheme.typography.titleSmall)
              Text(
                text = "Optional: match names in your tasks directly to Contacts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            TextButton(onClick = onRequestContactsPermission) {
              Text("Enable")
            }
          }
        }
      }

      LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (activeTasks.isEmpty() && completedTasks.isEmpty()) {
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
                Text("No tasks yet", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "Include an email, phone number, or contact name in a task and Cadence adds a direct action button on the line.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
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
          if (activeTasks.isNotEmpty()) {
            item {
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Text(
                    text = "Open (${activeTasks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                  activeTasks.forEachIndexed { idx, task ->
                    TaskAgendaRow(
                      task = task,
                      today = uiState.today,
                      use24HourFormat = uiState.preferences.use24HourFormat,
                      isSelected = false,
                      onToggleComplete = { onToggleTaskCompleted(task) },
                      onClick = { onOpenTaskEditor(task) },
                      onSmartAction = onExecuteSmartAction,
                    )
                    if (idx < activeTasks.lastIndex) {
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

          if (completedTasks.isNotEmpty()) {
            item {
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "Completed (${completedTasks.size})",
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { onSetShowCompletedTasks(!uiState.preferences.showCompletedTasks) }) {
                      Text(if (uiState.preferences.showCompletedTasks) "Hide" else "Show")
                    }
                  }
                  if (uiState.preferences.showCompletedTasks) {
                    completedTasks.forEachIndexed { idx, task ->
                      TaskAgendaRow(
                        task = task,
                        today = uiState.today,
                        use24HourFormat = uiState.preferences.use24HourFormat,
                        isSelected = false,
                        onToggleComplete = { onToggleTaskCompleted(task) },
                        onClick = { onOpenTaskEditor(task) },
                        onSmartAction = onExecuteSmartAction,
                      )
                      if (idx < completedTasks.lastIndex) {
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
}

@Composable
fun CalendarsAndSettingsScreen(
  uiState: AgendaUiState,
  onRequestCalendarPermission: () -> Unit,
  onRequestContactsPermission: () -> Unit,
  onOpenSettings: () -> Unit,
  onToggleCalendarVisibility: (Long) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
  onSetUse24HourFormat: (Boolean) -> Unit,
  onSetShowWeekNumbers: (Boolean) -> Unit,
  onOpenGoogleTasks: () -> Unit,
  onCreateEventInGoogleCalendar: () -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Text(
          text = "Calendars & Preferences",
          style = MaterialTheme.typography.headlineSmall,
        )

        // Permissions section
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
              text = "Permissions",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            PermissionStatusRow(
              title = "Calendar (Read-only)",
              subtitle = "Reads events from device calendars; editing uses Google Calendar",
              isGranted = uiState.hasCalendarPermission,
              onAction = if (uiState.hasCalendarPermission) onOpenSettings else onRequestCalendarPermission,
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            PermissionStatusRow(
              title = "Contacts (Optional)",
              subtitle = "Resolves contact names inside tasks to phone & email actions",
              isGranted = uiState.hasContactsPermission,
              onAction = if (uiState.hasContactsPermission) onOpenSettings else onRequestContactsPermission,
            )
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
                          if (cal.colorInt != 0) Color(cal.colorInt)
                          else MaterialTheme.colorScheme.primary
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

        // Google Calendar & Google Tasks Hand-off shortcuts
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          FilledTonalButton(
            onClick = onCreateEventInGoogleCalendar,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Google Calendar")
          }
          FilledTonalButton(
            onClick = onOpenGoogleTasks,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Google Tasks")
          }
        }
      }
    }
  }
}

@Composable
private fun PermissionStatusRow(
  title: String,
  subtitle: String,
  isGranted: Boolean,
  onAction: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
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
    if (isGranted) {
      OutlinedButton(onClick = onAction) {
        Text("Granted")
      }
    } else {
      Button(onClick = onAction) {
        Text("Allow")
      }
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
