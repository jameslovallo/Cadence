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
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
  onRefreshGoogleTasks: () -> Unit,
  onSyncGoogleAccounts: () -> Unit = onRefreshGoogleTasks,
  onDismissGoogleTasksError: () -> Unit = {},
  onExecuteSmartAction: (SmartAction) -> Unit,
  onDeleteCompletedTask: (TaskItem) -> Unit = {},
  onOpenCreateTaskList: () -> Unit = {},
  onRenameTaskList: (TaskListInfo, String) -> Unit = { _, _ -> },
  onDeleteTaskList: (TaskListInfo) -> Unit = {},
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
            )
          }
        },
      )

      uiState.googleTasksError?.let { errorMessage ->
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = MaterialTheme.shapes.medium,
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
              shape = MaterialTheme.shapes.medium,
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
              shape = MaterialTheme.shapes.medium,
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
                      .clip(MaterialTheme.shapes.small)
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
                      contentDescription = "Edit ${listInfo.name}",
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
      title = "Edit task list",
      initialName = list.name,
      label = "List name",
      inputTag = "rename_task_list_name_input",
      confirmTag = "rename_task_list_confirm_button",
      closeTag = "rename_task_list_close_button",
      deleteTag = "rename_task_list_delete_button",
      onDismiss = { taskListToRename = null },
      onRename = { newName ->
        onRenameTaskList(list, newName)
        taskListToRename = null
      },
      onDelete = {
        onDeleteTaskList(list)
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
      alignCheckboxUnderDragHandle = true,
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
            .clip(MaterialTheme.shapes.medium)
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
          alignCheckboxUnderDragHandle = true,
        )
      }
    }
  }
}
