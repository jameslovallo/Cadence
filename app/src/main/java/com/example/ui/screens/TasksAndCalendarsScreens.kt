package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.BasicAlertDialog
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEventFilter
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.organizeTasksWithSubtasks
import com.example.ui.agenda.AgendaUiState
import com.example.ui.components.ScreenHeader
import com.example.ui.components.ScreenHeaderTitle
import com.example.ui.components.TaskAgendaRow
import com.example.ui.theme.rememberEventAccentColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.components.DragSchedulePayload
import com.example.ui.components.ModalActionBar
import com.example.ui.components.LocalLargeScreenDragDropState
import com.example.ui.components.ScheduleDropTarget
import com.example.ui.components.isTaskEditable
import com.example.ui.components.scheduleDragSource
import com.example.ui.components.scheduleDropTarget
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
  uiState: AgendaUiState,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onOpenTaskEditor: (TaskItem?) -> Unit,
  onOpenGoogleTasks: (TaskItem?) -> Unit,
  onRefreshGoogleTasks: () -> Unit,
  onSyncGoogleAccounts: () -> Unit = onRefreshGoogleTasks,
  onDismissGoogleTasksError: () -> Unit = {},
  onExecuteSmartAction: (SmartAction) -> Unit,
  onDeleteCompletedTask: (TaskItem) -> Unit = {},
  onOpenCreateTaskList: () -> Unit = {},
  onRenameTaskList: (TaskListInfo, String) -> Unit = { _, _ -> },
  onToggleTaskListCollapsed: (String) -> Unit = {},
  onReorderTaskLists: (List<String>) -> Unit = {},
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit = { _, _ -> },
) {
  val horizontalPad = 16.dp
  val groupedTasks = remember(uiState.tasks) {
    uiState.tasks.groupBy { it.listName.trim().ifBlank { "My Tasks" }.lowercase() }
  }
  val allLists = remember(uiState.taskLists, uiState.tasks) {
    val result = mutableListOf<TaskListInfo>()
    val seenKeys = mutableSetOf<String>()
    uiState.taskLists.forEach { list ->
      val cleanName = list.name.trim().ifBlank { "My Tasks" }
      val candidate = list.copy(name = cleanName)
      if (seenKeys.add(candidate.stableKey)) {
        result.add(candidate)
      }
    }
    uiState.tasks.forEach { task ->
      val cleanName = task.listName.trim().ifBlank { "My Tasks" }
      val key = cleanName.lowercase()
      if (seenKeys.add(key)) {
        result.add(TaskListInfo(id = task.remoteListId, name = cleanName, isGoogleList = task.remoteListId != null))
      }
    }
    result
  }

  val lazyListState = rememberLazyListState()
  var taskListToRename by remember { mutableStateOf<TaskListInfo?>(null) }
  var draggedListKey by remember { mutableStateOf<String?>(null) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  var orderedKeys by remember { mutableStateOf(allLists.map { it.stableKey }) }

  LaunchedEffect(allLists, draggedListKey) {
    if (draggedListKey == null) {
      val incoming = allLists.map { it.stableKey }
      if (orderedKeys != incoming) {
        orderedKeys = incoming
      }
    }
  }

  val listByKey = remember(allLists) { allLists.associateBy { it.stableKey } }
  val displayedLists = remember(orderedKeys, listByKey, allLists) {
    val fromOrder = orderedKeys.mapNotNull { listByKey[it] }
    val remaining = allLists.filter { it.stableKey !in orderedKeys }
    fromOrder + remaining
  }
  val currentOnReorder by rememberUpdatedState(onReorderTaskLists)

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
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      ScreenHeader(
        title = { ScreenHeaderTitle("Tasks") },
        actions = {
          Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TooltipBox(
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
              tooltip = { PlainTooltip { Text("New task list") } },
              state = rememberTooltipState(),
            ) {
              IconButton(
                onClick = onOpenCreateTaskList,
                modifier = Modifier.testTag("new_task_list_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                  contentDescription = "New task list",
                )
              }
            }
            GoogleAccountHeaderActions(
              uiState = uiState,
              onSync = onSyncGoogleAccounts,
              onOpen = { onOpenGoogleTasks(null) },
              appName = "Google Tasks",
              openButtonTag = "open_google_tasks_button",
            )
          }
        },
      )

      uiState.googleTasksError?.let { errorMessage ->
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("tasks_screen_error"),
        ) {
          Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = errorMessage,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onDismissGoogleTasksError,
              modifier = Modifier.testTag("dismiss_tasks_screen_error"),
            ) {
              Text("Dismiss")
            }
          }
        }
      }

      LazyColumn(
        state = lazyListState,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (displayedLists.isEmpty()) {
          item {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.TaskAlt,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(32.dp),
                )
                Text(
                  text = "No task lists",
                  style = MaterialTheme.typography.titleMedium,
                  textAlign = TextAlign.Center,
                )
                FilledTonalButton(onClick = onOpenCreateTaskList) {
                  Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("New task list")
                }
              }
            }
          }
        } else {
          items(displayedLists, key = { "task_list_${it.stableKey}" }) { listInfo ->
            val listKey = listInfo.stableKey
            val listTasks = groupedTasks[listKey].orEmpty()
            val organizedListTasks = remember(listTasks) { organizeTasksWithSubtasks(listTasks) }
            val isCollapsed = listKey in uiState.preferences.collapsedTaskLists
            val isDragging = draggedListKey == listKey
            val dragDropState = LocalLargeScreenDragDropState.current
            val isDropHovered = dragDropState?.hoveredTarget == ScheduleDropTarget.TaskListDrop(listInfo)
            val dropOutlineColor = MaterialTheme.colorScheme.tertiary
            val cardColor by animateColorAsState(
              targetValue = if (isDropHovered) {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceContainerLow
              },
              label = "task_list_drop_bg_$listKey",
            )

            Surface(
              color = cardColor,
              shape = RoundedCornerShape(16.dp),
              tonalElevation = if (isDragging) 4.dp else 0.dp,
              shadowElevation = if (isDragging) 6.dp else 0.dp,
              modifier = Modifier
                .fillMaxWidth()
                .scheduleDropTarget(ScheduleDropTarget.TaskListDrop(listInfo), priority = 1)
                .drawBehind {
                  if (isDropHovered) {
                    val strokePx = 2.dp.toPx()
                    val inset = strokePx / 2f
                    drawRoundRect(
                      color = dropOutlineColor,
                      topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                      size = androidx.compose.ui.geometry.Size(
                        width = (size.width - strokePx).coerceAtLeast(0f),
                        height = (size.height - strokePx).coerceAtLeast(0f),
                      ),
                      cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                      style = Stroke(width = strokePx),
                    )
                  }
                }
                .then(if (!isDragging) Modifier.animateItem() else Modifier)
                .zIndex(if (isDragging) 1f else 0f)
                .graphicsLayer { translationY = if (isDragging) dragOffsetY else 0f }
                .testTag("task_list_card_${listInfo.name}"),
            ) {
              Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier = Modifier
                      .size(48.dp)
                      .pointerInput(listKey) {
                        detectVerticalDragGestures(
                          onDragStart = {
                            draggedListKey = listKey
                            dragOffsetY = 0f
                          },
                          onDragEnd = {
                            val finalOrder = orderedKeys
                            draggedListKey = null
                            dragOffsetY = 0f
                            currentOnReorder(finalOrder)
                          },
                          onDragCancel = {
                            draggedListKey = null
                            dragOffsetY = 0f
                          },
                          onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetY += dragAmount
                            val currentIdx = orderedKeys.indexOf(listKey)
                            if (currentIdx < 0) return@detectVerticalDragGestures
                            val visibleInfos = lazyListState.layoutInfo.visibleItemsInfo
                            val currentInfo = visibleInfos.firstOrNull {
                              it.key == "task_list_$listKey"
                            } ?: return@detectVerticalDragGestures
                            val draggedCenter = currentInfo.offset + dragOffsetY + currentInfo.size / 2f

                            val prevInfo = if (currentIdx > 0) {
                              visibleInfos.firstOrNull { it.key == "task_list_${orderedKeys[currentIdx - 1]}" }
                            } else null
                            val nextInfo = if (currentIdx < orderedKeys.lastIndex) {
                              visibleInfos.firstOrNull { it.key == "task_list_${orderedKeys[currentIdx + 1]}" }
                            } else null

                            if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                              val mutable = orderedKeys.toMutableList()
                              val moved = mutable.removeAt(currentIdx)
                              mutable.add(currentIdx - 1, moved)
                              orderedKeys = mutable
                              dragOffsetY += (currentInfo.offset - prevInfo.offset)
                            } else if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                              val mutable = orderedKeys.toMutableList()
                              val moved = mutable.removeAt(currentIdx)
                              mutable.add(currentIdx + 1, moved)
                              orderedKeys = mutable
                              dragOffsetY += (currentInfo.offset - nextInfo.offset)
                            }
                          },
                        )
                      }
                      .testTag("drag_handle_list_${listInfo.name}"),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.DragHandle,
                      contentDescription = "Reorder ${listInfo.name}",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(18.dp),
                    )
                  }

                  Row(
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = 48.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .clickable { onToggleTaskListCollapsed(listKey) }
                      .padding(horizontal = 4.dp, vertical = 8.dp)
                      .testTag("toggle_collapse_list_${listInfo.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      imageVector = if (isCollapsed) {
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight
                      } else {
                        Icons.Outlined.ExpandMore
                      },
                      contentDescription = if (isCollapsed) "Expand ${listInfo.name}" else "Collapse ${listInfo.name}",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text = listInfo.name,
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                      text = "${listTasks.size}",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                  IconButton(
                    onClick = { taskListToRename = listInfo },
                    modifier = Modifier
                      .size(48.dp)
                      .testTag("rename_task_list_${listInfo.name}"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Edit,
                      contentDescription = "Rename ${listInfo.name}",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }

                AnimatedVisibility(visible = !isCollapsed && organizedListTasks.isNotEmpty()) {
                  Column(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(bottom = 4.dp),
                  ) {
                    organizedListTasks.forEach { task ->
                      key(task.id) {
                        val isTaskDraggable = isTaskEditable(task, uiState.isGoogleTasksConnected)
                        val isBeingDragged = dragDropState?.isDraggingTask(task.id) == true
                        TaskListItemRow(
                          task = task,
                          today = uiState.today,
                          use24HourFormat = uiState.preferences.use24HourFormat,
                          isSubtask = false,
                          onToggleComplete = { onToggleTaskCompleted(task) },
                          onClick = { onOpenTaskEditor(task) },
                          onDeleteCompletedTask = { onDeleteCompletedTask(task) },
                          onSmartAction = onExecuteSmartAction,
                          modifier = Modifier
                            .graphicsLayer { alpha = if (isBeingDragged) 0.35f else 1f }
                            .scheduleDragSource(
                              enabled = isTaskDraggable,
                              dragKey = "tasks_screen_${task.id}",
                              payloadProvider = {
                                DragSchedulePayload.Task(task = task, sourceDate = task.dueDate)
                              },
                              onDrop = onDropScheduleItem,
                            ),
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
                            onClick = { onOpenTaskEditor(subtask) },
                            onDeleteCompletedTask = { onDeleteCompletedTask(subtask) },
                            onSmartAction = onExecuteSmartAction,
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

  taskListToRename?.let { list ->
    RenameNameDialog(
      title = "Rename task list",
      initialName = list.name,
      label = "List name",
      inputTag = "rename_task_list_name_input",
      confirmTag = "rename_task_list_confirm_button",
      closeTag = "rename_task_list_close_button",
      onDismiss = { taskListToRename = null },
      onRename = { newName ->
        onRenameTaskList(list, newName)
        taskListToRename = null
      },
    )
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
  modifier: Modifier = Modifier,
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
      modifier = modifier,
      isSubtask = isSubtask,
      showListName = false,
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
      modifier = modifier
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
          showListName = false,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  uiState: AgendaUiState,
  onConnectGoogleCalendar: () -> Unit,
  onRequestContactsPermission: () -> Unit,
  onConnectGoogleTasks: () -> Unit,
  onSyncGoogleAccounts: () -> Unit,
  onOpenGoogleCalendar: () -> Unit,
  onOpenCreateCalendar: () -> Unit = {},
  onRenameCalendar: (CalendarAccountInfo, String) -> Unit = { _, _ -> },
  onDismissGoogleTasksError: () -> Unit = {},
  onDismissGoogleCalendarError: () -> Unit = {},
  onToggleCalendarVisibility: (Long) -> Unit,
  onSetShowCompletedTasks: (Boolean) -> Unit,
  onSetUse24HourFormat: (Boolean) -> Unit,
  onSetShowWeekNumbers: (Boolean) -> Unit,
  onSetUseOriginalCalendarColors: (Boolean) -> Unit = {},
  onSetDefaultCalendarId: (Long) -> Unit = {},
  onAddCalendarEventFilter: (Long, String) -> Unit = { _, _ -> },
  onUpdateCalendarEventFilter: (String, Long, String) -> Unit = { _, _, _ -> },
  onRemoveCalendarEventFilter: (String) -> Unit = {},
) {
  var calendarToRename by remember { mutableStateOf<CalendarAccountInfo?>(null) }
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
        ScreenHeader(
          title = { ScreenHeaderTitle("Calendars") },
          actions = {
            Row(
              horizontalArrangement = Arrangement.spacedBy(2.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                tooltip = { PlainTooltip { Text("New calendar") } },
                state = rememberTooltipState(),
              ) {
                IconButton(
                  onClick = onOpenCreateCalendar,
                  modifier = Modifier.testTag("new_calendar_button"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                    contentDescription = "New calendar",
                  )
                }
              }
              GoogleAccountHeaderActions(
                uiState = uiState,
                onSync = onSyncGoogleAccounts,
                onOpen = onOpenGoogleCalendar,
                appName = "Google Calendar",
                openButtonTag = "open_google_calendar_button",
              )
            }
          },
        )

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
                title = "Google Calendar (Read-only)",
                subtitle = "Connect to read calendars, including subscribed calendars. Events open in Google Calendar.",
                onAction = onConnectGoogleCalendar,
                modifier = Modifier.testTag("settings_calendar_permission_row"),
                buttonModifier = Modifier.testTag("settings_allow_calendar_button"),
                buttonText = "Connect",
              )
              HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (uiState.calendarError != null) {
              Text(
                text = uiState.calendarError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
              TextButton(onClick = onDismissGoogleCalendarError) {
                Text("Dismiss")
              }
            }
            GoogleTasksAccountRow(
              isConnected = uiState.isGoogleTasksConnected,
              errorMessage = uiState.googleTasksError,
              onConnect = onConnectGoogleTasks,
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

        // Visible Google calendars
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
                text = "Visible Google Calendars",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
              )
              if (uiState.calendars.isEmpty()) {
                Text(
                  text = "No calendars found in this Google account.",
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
                      Text(
                        text = cal.displayName,
                        style = MaterialTheme.typography.bodyLarge,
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
                    IconButton(
                      onClick = { calendarToRename = cal },
                      modifier = Modifier
                        .size(48.dp)
                        .testTag("rename_calendar_${cal.id}"),
                    ) {
                      Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Rename ${cal.displayName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                    Checkbox(
                      checked = cal.isVisible,
                      onCheckedChange = { onToggleCalendarVisibility(cal.id) },
                    )
                  }
                }
                val editableCalendars = remember(uiState.calendars) {
                  uiState.calendars.filter { it.canEdit }
                }
                if (uiState.calendars.none { it.isPrimary } && editableCalendars.isNotEmpty()) {
                  HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                  )
                  DefaultCalendarPickerRow(
                    editableCalendars = editableCalendars,
                    selectedDefaultCalendarId = uiState.preferences.defaultCalendarId,
                    onSelectDefaultCalendarId = onSetDefaultCalendarId,
                  )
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
            PreferenceToggleRow(
              title = "Use original calendar colors",
              checked = uiState.preferences.useOriginalCalendarColors,
              onCheckedChange = onSetUseOriginalCalendarColors,
              switchTestTag = "use_original_calendar_colors_switch",
            )
          }
        }
      }
    }
  }

  calendarToRename?.let { calendar ->
    RenameNameDialog(
      title = "Rename calendar",
      initialName = calendar.displayName,
      label = "Calendar name",
      supportingText = if (!calendar.canEdit) {
        "Changes only how this calendar appears in your calendar list."
      } else {
        null
      },
      inputTag = "rename_calendar_name_input",
      confirmTag = "rename_calendar_confirm_button",
      closeTag = "rename_calendar_close_button",
      onDismiss = { calendarToRename = null },
      onRename = { newName ->
        onRenameCalendar(calendar, newName)
        calendarToRename = null
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RenameNameDialog(
  title: String,
  initialName: String,
  label: String,
  supportingText: String? = null,
  inputTag: String,
  confirmTag: String,
  closeTag: String? = null,
  onDismiss: () -> Unit,
  onRename: (String) -> Unit,
) {
  var name by remember(initialName) { mutableStateOf(initialName) }

  fun submit() {
    val clean = name.trim()
    if (clean.isNotEmpty()) {
      onRename(clean)
    }
  }

  BasicAlertDialog(onDismissRequest = onDismiss) {
    Surface(
      shape = MaterialTheme.shapes.extraLarge,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(24.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text(label) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
          ),
          keyboardActions = KeyboardActions(onDone = { submit() }),
          supportingText = if (supportingText != null) {
            { Text(supportingText) }
          } else {
            null
          },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag(inputTag),
        )
        Spacer(modifier = Modifier.height(16.dp))
        ModalActionBar(
          onClose = onDismiss,
          closeContentDescription = "Close",
          closeTestTag = closeTag,
          onSave = { submit() },
          saveText = "Save",
          saveEnabled = name.isNotBlank(),
          saveTestTag = confirmTag,
        )
      }
    }
  }
}

@Composable
private fun DefaultCalendarPickerRow(
  editableCalendars: List<CalendarAccountInfo>,
  selectedDefaultCalendarId: Long?,
  onSelectDefaultCalendarId: (Long) -> Unit,
) {
  var isExpanded by remember { mutableStateOf(false) }
  val selectedCalendar = editableCalendars.firstOrNull { it.id == selectedDefaultCalendarId }
    ?: editableCalendars.first()

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("default_calendar_row"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = "Default calendar",
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier
        .weight(1f)
        .padding(end = 12.dp),
    )
    Box {
      Surface(
        onClick = { isExpanded = true },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
          .widthIn(min = 120.dp, max = 180.dp)
          .heightIn(min = 48.dp)
          .testTag("default_calendar_dropdown"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            modifier = Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(rememberEventAccentColor(selectedCalendar.colorInt)),
          )
          Text(
            text = selectedCalendar.displayName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = "Choose default calendar",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      DropdownMenu(
        expanded = isExpanded,
        onDismissRequest = { isExpanded = false },
      ) {
        editableCalendars.forEach { cal ->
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
              isExpanded = false
              onSelectDefaultCalendarId(cal.id)
            },
            modifier = Modifier.testTag("default_calendar_option_${cal.id}"),
          )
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
          "Connect Google Calendar above to filter events by calendar."
        } else if (calendars.isEmpty()) {
          "No Google calendars available to filter yet."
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

@OptIn(ExperimentalMaterial3Api::class)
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
  val interactionSource = remember(filter.id) { MutableInteractionSource() }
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
    BasicTextField(
      value = textValue,
      onValueChange = { next ->
        textValue = next
        onUpdateFilter(filter.id, filter.calendarId, next)
      },
      singleLine = true,
      textStyle = MaterialTheme.typography.bodyMedium.copy(
        color = MaterialTheme.colorScheme.onSurface,
      ),
      cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
      interactionSource = interactionSource,
      modifier = Modifier
        .weight(1f)
        .height(48.dp)
        .focusRequester(focusRequester)
        .onFocusChanged { isFocused = it.isFocused }
        .testTag("event_filter_input_${filter.id}"),
      decorationBox = { innerTextField ->
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
          ),
          modifier = Modifier.fillMaxSize(),
        ) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (textValue.isEmpty()) {
              Text(
                text = "Filter text",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            innerTextField()
          }
        }
      },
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
          .height(48.dp)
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
  errorMessage: String?,
  onConnect: () -> Unit,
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
            "Google Tasks is connected"
          } else {
            "Connect your Google account to display existing Google Tasks"
          },
          style = MaterialTheme.typography.bodySmall,
          color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (!isConnected) {
        Button(
          onClick = onConnect,
          modifier = Modifier.testTag("connect_google_tasks_button"),
        ) {
          Text("Connect")
        }
      }
    }
    if (errorMessage != null) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoogleAccountHeaderActions(
  uiState: AgendaUiState,
  onSync: () -> Unit,
  onOpen: () -> Unit,
  appName: String,
  openButtonTag: String,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val isSyncing = uiState.isSyncingGoogleTasks || uiState.isLoadingEvents
    if (uiState.isGoogleTasksConnected || uiState.hasCalendarPermission) {
      TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text("Sync Tasks & Calendar") } },
        state = rememberTooltipState(),
      ) {
        IconButton(
          onClick = onSync,
          enabled = !isSyncing,
          modifier = Modifier.testTag("sync_google_accounts_button"),
        ) {
          if (isSyncing) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
            )
          } else {
            Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = "Sync Tasks & Calendar",
            )
          }
        }
      }
    }
    TooltipBox(
      positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
      tooltip = { PlainTooltip { Text("Open $appName") } },
      state = rememberTooltipState(),
    ) {
      IconButton(
        onClick = onOpen,
        modifier = Modifier.testTag(openButtonTag),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
          contentDescription = "Open $appName",
        )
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
  buttonText: String = "Allow",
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
      Text(buttonText)
    }
  }
}

@Composable
private fun PreferenceToggleRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  switchTestTag: String? = null,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier
        .weight(1f)
        .padding(end = 12.dp),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier,
    )
  }
}
