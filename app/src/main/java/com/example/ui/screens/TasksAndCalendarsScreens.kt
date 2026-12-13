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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import com.example.ui.components.ScreenHeader
import com.example.ui.components.ScreenHeaderTitle
import com.example.ui.components.TaskAgendaRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
  uiState: AgendaUiState,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onOpenGoogleTasks: (TaskItem?) -> Unit,
  onConnectGoogleTasks: () -> Unit,
  onRefreshGoogleTasks: () -> Unit,
  onDismissGoogleTasksError: () -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
) {
  val horizontalPad = 16.dp
  val activeTasks = uiState.tasks.filter { !it.isCompleted }
  val completedTasks = uiState.tasks.filter { it.isCompleted }
  val activeTasksByList = activeTasks.groupBy { it.listName.ifBlank { "My Tasks" } }.toSortedMap()
  val completedTasksByList = completedTasks.groupBy { it.listName.ifBlank { "My Tasks" } }.toSortedMap()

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
      if (!uiState.isGoogleTasksConnected || uiState.googleTasksError != null) {
        GoogleTasksSyncBannerCard(
          isConnected = uiState.isGoogleTasksConnected,
          isSyncing = uiState.isSyncingGoogleTasks,
          errorMessage = uiState.googleTasksError,
          onConnect = onConnectGoogleTasks,
          onRefresh = onRefreshGoogleTasks,
          onDismissError = onDismissGoogleTasksError,
        )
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
                  activeTasksByList.entries.forEachIndexed { listIndex, (listName, tasks) ->
                    Text(
                      text = "$listName (${tasks.size})",
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    tasks.forEachIndexed { taskIndex, task ->
                      TaskAgendaRow(
                        task = task,
                        today = uiState.today,
                        use24HourFormat = uiState.preferences.use24HourFormat,
                        isSelected = false,
                        onToggleComplete = { onToggleTaskCompleted(task) },
                        onClick = {
                          if (task.isGoogleTask) onOpenGoogleTasks(task) else onOpenTaskEditor(task)
                        },
                        onSmartAction = onExecuteSmartAction,
                      )
                      if (taskIndex < tasks.lastIndex) {
                        HorizontalDivider(
                          thickness = 0.5.dp,
                          color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                          modifier = Modifier.padding(horizontal = 12.dp),
                        )
                      }
                    }
                    if (listIndex < activeTasksByList.size - 1) {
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
                    completedTasksByList.entries.forEachIndexed { listIndex, (listName, tasks) ->
                      Text(
                        text = "$listName (${tasks.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                      )
                      tasks.forEachIndexed { taskIndex, task ->
                        TaskAgendaRow(
                          task = task,
                          today = uiState.today,
                          use24HourFormat = uiState.preferences.use24HourFormat,
                          isSelected = false,
                          onToggleComplete = { onToggleTaskCompleted(task) },
                          onClick = {
                            if (task.isGoogleTask) onOpenGoogleTasks(task) else onOpenTaskEditor(task)
                          },
                          onSmartAction = onExecuteSmartAction,
                        )
                        if (taskIndex < tasks.lastIndex) {
                          HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 12.dp),
                          )
                        }
                      }
                      if (listIndex < completedTasksByList.size - 1) {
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
fun GoogleTasksSyncBannerCard(
  isConnected: Boolean,
  isSyncing: Boolean,
  errorMessage: String?,
  onConnect: () -> Unit,
  onRefresh: () -> Unit,
  onDismissError: () -> Unit,
) {
  Surface(
    color = if (errorMessage != null) {
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    } else {
      MaterialTheme.colorScheme.surfaceContainer
    },
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("google_tasks_sync_card"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.CloudSync,
        contentDescription = null,
        tint = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (isConnected) "Google Tasks sync" else "Sync Google Tasks",
          style = MaterialTheme.typography.titleSmall,
        )
        Text(
          text = errorMessage
            ?: "Sign in with Google Tasks access to show your existing lists in Agenda and Tasks.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (isSyncing) {
        CircularProgressIndicator(
          modifier = Modifier.size(20.dp),
          strokeWidth = 2.dp,
        )
      } else if (!isConnected) {
        FilledTonalButton(
          onClick = onConnect,
          modifier = Modifier.testTag("connect_google_tasks_button"),
        ) {
          Text("Connect")
        }
      } else if (errorMessage != null) {
        TextButton(onClick = onRefresh) {
          Text("Retry")
        }
        TextButton(onClick = onDismissError) {
          Text("Dismiss")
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
  onConnectGoogleTasks: () -> Unit,
  onRefreshGoogleTasks: () -> Unit,
  onToggleCalendarVisibility: (Long) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
  onSetUse24HourFormat: (Boolean) -> Unit,
  onSetShowWeekNumbers: (Boolean) -> Unit,
) {
  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding(),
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
              )
              HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
            GoogleTasksAccountRow(
              isConnected = uiState.isGoogleTasksConnected,
              isSyncing = uiState.isSyncingGoogleTasks,
              errorMessage = uiState.googleTasksError,
              onConnect = onConnectGoogleTasks,
              onRefresh = onRefreshGoogleTasks,
            )
            if (!uiState.hasContactsPermission) {
              HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
              PermissionStatusRow(
                title = "Contacts (Optional)",
                subtitle = "Resolves contact names inside tasks to phone & email actions",
                onAction = onRequestContactsPermission,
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
      }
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
        Text("Sync")
      }
    } else {
      Button(onClick = onConnect) {
        Text("Connect")
      }
    }
  }
}

@Composable
private fun PermissionStatusRow(
  title: String,
  subtitle: String,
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
    Button(onClick = onAction) {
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
