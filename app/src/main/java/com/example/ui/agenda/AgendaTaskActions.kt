package com.example.ui.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.calendar.CalendarRepository
import com.example.data.calendar.GoogleCalendarAuthorizationException
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.GoogleTasksAuthorizationException
import com.example.data.tasks.GoogleTasksRepository
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CreationMode
import com.example.domain.model.InvitationResponse
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.TaskNotesCodec
import com.example.domain.model.TaskNotesMetadata
import com.example.domain.model.isDailyRecurrence
import com.example.domain.model.shouldIgnoreCalendarEvent
import com.example.domain.model.updateDailyStreak
import com.example.domain.parser.SmartActionExtractor
import com.example.domain.time.AppClock
import com.example.domain.time.SystemAppClock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
open class AgendaTaskActions(
  calendarRepository: CalendarRepository,
  taskRepository: TaskRepository,
  googleTasksRepository: GoogleTasksRepository,
  preferencesRepository: UserPreferencesRepository,
  smartActionExtractor: SmartActionExtractor,
  initialContactsPermission: Boolean,
  onInvalidateContactsCache: () -> Unit,
  appClock: AppClock,
) : AgendaSyncActions(
  calendarRepository = calendarRepository,
  taskRepository = taskRepository,
  googleTasksRepository = googleTasksRepository,
  preferencesRepository = preferencesRepository,
  smartActionExtractor = smartActionExtractor,
  initialContactsPermission = initialContactsPermission,
  onInvalidateContactsCache = onInvalidateContactsCache,
  appClock = appClock,
) {

  fun rescheduleTask(task: TaskItem, targetDate: LocalDate?) {
    if (task.isSubtask || task.dueDate == targetDate) return
    val newDueTime = if (targetDate == null) null else task.dueTime
    val cleanUserNotes = TaskNotesCodec.parse(task.notes).userNotes
    val metadata = TaskNotesMetadata(
      dueTime = newDueTime,
      recurrenceRule = task.recurrenceRule,
      lastCompletedDate = task.lastCompletedDate,
      streakCount = task.streakCount,
    )
    val composedNotes = TaskNotesCodec.compose(cleanUserNotes, metadata)
    viewModelScope.launch {
      if (task.isGoogleTask && task.remoteTaskId != null) {
        val token = googleTasksAccessToken
        if (token.isNullOrBlank()) {
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = "Connect Google Tasks before moving tasks.")
          }
          return@launch
        }
        val resolvedListId = task.remoteListId ?: "@default"
        val resolvedListName = task.listName.ifBlank { "My Tasks" }
        val optimistic = task.copy(
          notes = cleanUserNotes,
          dueDate = targetDate,
          dueTime = newDueTime,
          smartActions = smartActionExtractor.extractForTask(task.title, cleanUserNotes),
        )
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.map {
              if (it.remoteListId == task.remoteListId && it.remoteTaskId == task.remoteTaskId) optimistic else it
            },
          )
        }
        persistGoogleTaskDueTime(optimistic)
        googleTasksRepository.updateTask(
          accessToken = token,
          listId = resolvedListId,
          taskId = task.remoteTaskId,
          title = task.title,
          notes = composedNotes,
          dueDate = targetDate,
          isCompleted = task.isCompleted,
          listName = resolvedListName,
        ).onFailure { error ->
          googleTasksState.update { syncState ->
            syncState.copy(
              tasks = syncState.tasks.map {
                if (it.remoteListId == task.remoteListId && it.remoteTaskId == task.remoteTaskId) task else it
              },
              errorMessage = error.message ?: "Failed to move task in Google Tasks.",
            )
          }
          persistGoogleTaskDueTime(task)
        }
      } else {
        taskRepository.upsertTask(
          task.copy(
            notes = cleanUserNotes,
            dueDate = targetDate,
            dueTime = newDueTime,
          ),
        )
      }
    }
  }
  fun saveTask(
    id: Long,
    title: String,
    notes: String,
    dueDate: LocalDate?,
    dueTime: LocalTime?,
    listName: String,
    recurrenceRule: String? = null,
  ) {
    val cleanTitle = title.trim()
    if (cleanTitle.isEmpty()) return
    val cleanUserNotes = TaskNotesCodec.parse(notes).userNotes
    viewModelScope.launch {
      val token = googleTasksAccessToken
      val existing = uiState.value.tasks.firstOrNull { it.id == id }
        ?: internalState.value.editingTask?.takeIf { it.id == id && id != 0L }
      val targetList = latestTaskLists.firstOrNull { it.name.equals(listName, ignoreCase = true) }
      val resolvedListName = targetList?.name ?: listName.ifBlank { existing?.listName ?: "My Tasks" }
      val targetListId = targetList?.id?.takeIf { it.isNotBlank() }
      val resolvedListId = if (existing != null) {
        targetListId
          ?: existing.remoteListId
          ?: internalState.value.editingTask?.remoteListId
          ?: "@default"
      } else {
        targetListId
          ?: internalState.value.editingTask?.remoteListId
          ?: "@default"
      }
      val metadata = TaskNotesMetadata(
        dueTime = dueTime,
        recurrenceRule = recurrenceRule,
        lastCompletedDate = existing?.lastCompletedDate,
        streakCount = existing?.streakCount ?: 0,
      )
      val composedNotes = TaskNotesCodec.compose(cleanUserNotes, metadata)

      if (existing != null && existing.isGoogleTask && (existing.remoteTaskId == null || token == null)) {
        googleTasksState.update { syncState ->
          syncState.copy(errorMessage = "Connect Google Tasks before editing this task.")
        }
        closeTaskEditor()
        return@launch
      }

      if (existing != null && existing.isGoogleTask && existing.remoteTaskId != null && token != null) {
        val remoteTaskId = existing.remoteTaskId
        val existingListId = existing.remoteListId ?: "@default"
        val listChanged = !resolvedListName.equals(existing.listName, ignoreCase = true)
        val isGoogleDestination = targetList?.isGoogleList == true && targetListId != null
        if (listChanged && !isGoogleDestination) {
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = "Google Tasks can only move tasks to a Google task list.")
          }
          closeTaskEditor()
          return@launch
        }
        val shouldMoveRemotely = listChanged && isGoogleDestination && targetListId != existingListId
        val destinationListId = if (shouldMoveRemotely) targetListId else existing.remoteListId
        val destinationListName = if (shouldMoveRemotely) resolvedListName else existing.listName
        val optimistic = existing.copy(
          title = cleanTitle,
          notes = cleanUserNotes,
          dueDate = dueDate,
          dueTime = dueTime,
          listName = destinationListName,
          remoteListId = destinationListId,
          recurrenceRule = recurrenceRule,
          smartActions = smartActionExtractor.extractForTask(cleanTitle, cleanUserNotes),
        )
        val updateResult = googleTasksRepository.updateTask(
          accessToken = token,
          listId = existingListId,
          taskId = remoteTaskId,
          title = cleanTitle,
          notes = composedNotes,
          dueDate = dueDate,
          isCompleted = existing.isCompleted,
          listName = existing.listName,
        )
        if (updateResult.isFailure) {
          val error = updateResult.exceptionOrNull()
          googleTasksState.update { syncState ->
            syncState.copy(
              errorMessage = error?.message ?: "Failed to update task in Google Tasks.",
              tasks = syncState.tasks.map {
                if (it.remoteListId == existing.remoteListId && it.remoteTaskId == remoteTaskId) existing else it
              },
            )
          }
          persistGoogleTaskDueTime(existing)
          closeTaskEditor()
          return@launch
        }
        if (shouldMoveRemotely && destinationListId != null) {
          val moveResult = googleTasksRepository.moveTask(
            accessToken = token,
            fromListId = existingListId,
            taskId = remoteTaskId,
            toListId = destinationListId,
            toListName = destinationListName,
          )
          if (moveResult.isFailure) {
            val error = moveResult.exceptionOrNull()
            val reverted = optimistic.copy(
              listName = existing.listName,
              remoteListId = existing.remoteListId,
            )
            googleTasksState.update { syncState ->
              syncState.copy(
                errorMessage = error?.message ?: "Failed to move task in Google Tasks.",
                tasks = syncState.tasks.map {
                  if (it.remoteListId == existing.remoteListId && it.remoteTaskId == remoteTaskId) reverted else it
                },
              )
            }
            persistGoogleTaskDueTime(reverted)
            closeTaskEditor()
            return@launch
          }
        }
        val movedSubtasks = if (shouldMoveRemotely && destinationListId != null) {
          googleTasksState.value.tasks.filter { task ->
            task.remoteParentTaskId == remoteTaskId && task.remoteListId == existing.remoteListId
          }
        } else {
          emptyList()
        }
        googleTasksState.update { syncState ->
          syncState.copy(
            errorMessage = null,
            tasks = syncState.tasks.map { task ->
              when {
                task.remoteTaskId == remoteTaskId && task.remoteListId == existing.remoteListId -> optimistic
                shouldMoveRemotely &&
                  destinationListId != null &&
                  task.remoteParentTaskId == remoteTaskId &&
                  task.remoteListId == existing.remoteListId -> task.copy(
                    listName = destinationListName,
                    remoteListId = destinationListId,
                  )
                else -> task
              }
            },
          )
        }
        if (shouldMoveRemotely && destinationListId != null) {
          existing.remoteListId?.let { oldListId ->
            taskRepository.saveGoogleTaskDueTime(oldListId, remoteTaskId, null)
            movedSubtasks.forEach { subtask ->
              subtask.remoteTaskId?.let { subtaskId ->
                taskRepository.saveGoogleTaskDueTime(oldListId, subtaskId, null)
              }
            }
          }
          movedSubtasks.forEach { subtask ->
            persistGoogleTaskDueTime(
              subtask.copy(listName = destinationListName, remoteListId = destinationListId),
            )
          }
        }
        persistGoogleTaskDueTime(optimistic)
        closeTaskEditor()
        return@launch
      }

      val isGoogleDestination = targetList?.isGoogleList == true ||
        (targetList == null && googleTasksState.value.isConnected)
      if (id == 0L && isGoogleDestination) {
        if (token == null) {
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = "Connect Google Tasks before adding tasks to this list.")
          }
          closeTaskEditor()
          return@launch
        }
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = cleanTitle,
          notes = composedNotes,
          dueDate = dueDate,
          listId = resolvedListId,
          listName = resolvedListName,
        )
        val created = remoteResult.getOrNull()
        if (created == null) {
          val error = remoteResult.exceptionOrNull()
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = error?.message ?: "Failed to create task in Google Tasks.")
          }
          closeTaskEditor()
          return@launch
        }
        val withMeta = created.copy(
          dueTime = dueTime,
          recurrenceRule = recurrenceRule,
        )
        persistGoogleTaskDueTime(withMeta)
        googleTasksState.update { syncState ->
          syncState.copy(
            errorMessage = null,
            tasks = listOf(withMeta) + syncState.tasks,
          )
        }
        closeTaskEditor()
        return@launch
      }

      taskRepository.upsertTask(
        TaskItem(
          id = if (id < 0L) 0L else id,
          title = cleanTitle,
          notes = cleanUserNotes,
          dueDate = dueDate,
          dueTime = dueTime,
          isCompleted = existing?.isCompleted ?: false,
          listName = resolvedListName,
          createdAtMillis = existing?.createdAtMillis ?: appClock.nowMillis(),
          parentTaskId = existing?.parentTaskId ?: internalState.value.editingTask?.parentTaskId,
          recurrenceRule = recurrenceRule,
          lastCompletedDate = existing?.lastCompletedDate,
          streakCount = existing?.streakCount ?: 0,
        )
      )
      closeTaskEditor()
    }
  }
  fun saveTaskWithSubtasks(
    title: String,
    notes: String,
    dueDate: LocalDate?,
    dueTime: LocalTime?,
    listName: String,
    subtaskTitles: List<String>,
    recurrenceRule: String? = null,
  ) {
    val cleanTitle = title.trim()
    val cleanUserNotes = TaskNotesCodec.parse(notes).userNotes
    val cleanSubtasks = subtaskTitles.map { it.trim() }.filter { it.isNotEmpty() }
    if (cleanTitle.isEmpty()) return
    viewModelScope.launch {
      val token = googleTasksAccessToken
      val targetList = latestTaskLists.firstOrNull { it.name.equals(listName, ignoreCase = true) }
      val resolvedListName = targetList?.name ?: listName.ifBlank { "My Tasks" }
      val resolvedListId = targetList?.id?.takeIf { it.isNotBlank() }
        ?: internalState.value.editingTask?.remoteListId
        ?: "@default"
      val composedNotes = TaskNotesCodec.compose(
        cleanUserNotes,
        TaskNotesMetadata(dueTime = dueTime, recurrenceRule = recurrenceRule),
      )

      val isGoogleDestination = targetList?.isGoogleList == true ||
        (targetList == null && googleTasksState.value.isConnected)
      if (isGoogleDestination) {
        if (token == null) {
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = "Connect Google Tasks before adding tasks to this list.")
          }
          closeTaskEditor()
          return@launch
        }
        val remoteParentResult = googleTasksRepository.createTask(
          accessToken = token,
          title = cleanTitle,
          notes = composedNotes,
          dueDate = dueDate,
          listId = resolvedListId,
          listName = resolvedListName,
        )
        val remoteParent = remoteParentResult.getOrNull()
        if (remoteParent == null) {
          val error = remoteParentResult.exceptionOrNull()
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = error?.message ?: "Failed to create task in Google Tasks.")
          }
          closeTaskEditor()
          return@launch
        }
        val parentWithMeta = remoteParent.copy(dueTime = dueTime, recurrenceRule = recurrenceRule)
        persistGoogleTaskDueTime(parentWithMeta)
        val createdSubtasks = cleanSubtasks.mapNotNull { subTitle ->
          googleTasksRepository.createTask(
            accessToken = token,
            title = subTitle,
            notes = "",
            dueDate = null,
            listId = remoteParent.remoteListId ?: "@default",
            parentTaskId = remoteParent.remoteTaskId,
            listName = remoteParent.listName,
          ).getOrNull()
        }
        googleTasksState.update { syncState ->
          syncState.copy(tasks = listOf(parentWithMeta) + createdSubtasks + syncState.tasks)
        }
        closeTaskEditor()
        return@launch
      }

      val now = appClock.nowMillis()
      val parentId = taskRepository.upsertTask(
        TaskItem(
          id = 0,
          title = cleanTitle,
          notes = cleanUserNotes,
          dueDate = dueDate,
          dueTime = dueTime,
          isCompleted = false,
          listName = resolvedListName,
          createdAtMillis = now,
          recurrenceRule = recurrenceRule,
        )
      )
      cleanSubtasks.forEachIndexed { index, subTitle ->
        taskRepository.upsertTask(
          TaskItem(
            id = 0,
            title = subTitle,
            notes = "",
            dueDate = null,
            dueTime = null,
            isCompleted = false,
            listName = resolvedListName,
            createdAtMillis = now + index + 1L,
            parentTaskId = parentId,
          )
        )
      }
      closeTaskEditor()
    }
  }
  fun addSubtask(parentTask: TaskItem, subtaskTitle: String) {
    val cleanTitle = subtaskTitle.trim()
    if (cleanTitle.isEmpty() || parentTask.isSubtask) return
    viewModelScope.launch {
      val token = googleTasksAccessToken
      if (parentTask.isGoogleTask && parentTask.remoteTaskId != null) {
        if (token == null) {
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = "Connect Google Tasks before adding subtasks.")
          }
          return@launch
        }
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = cleanTitle,
          notes = "",
          dueDate = null,
          listId = parentTask.remoteListId ?: "@default",
          parentTaskId = parentTask.remoteTaskId,
          listName = parentTask.listName,
        )
        remoteResult.onSuccess { created ->
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = null, tasks = syncState.tasks + created)
          }
        }.onFailure { error ->
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = error.message ?: "Failed to add subtask in Google Tasks.")
          }
        }
      } else if (!parentTask.isGoogleTask && parentTask.id != 0L) {
        taskRepository.upsertTask(
          TaskItem(
            id = 0,
            title = cleanTitle,
            notes = "",
            dueDate = null,
            dueTime = null,
            isCompleted = false,
            listName = parentTask.listName.ifBlank { "My Tasks" },
            createdAtMillis = appClock.nowMillis(),
            parentTaskId = parentTask.id,
          )
        )
      }
    }
  }
  fun toggleTaskCompleted(task: TaskItem) {
    viewModelScope.launch {
      val today = appClock.today()
      val targetCompleted = !task.isCompleted
      val (nextLastCompleted, nextStreakCount) = updateDailyStreak(
        recurrenceRule = task.recurrenceRule,
        previousLastCompleted = task.lastCompletedDate,
        previousStreakCount = task.streakCount,
        targetCompleted = targetCompleted,
        today = today,
      )
      val remoteTaskId = task.remoteTaskId
      val remoteListId = task.remoteListId
      val token = googleTasksAccessToken
      if (task.isGoogleTask) {
        if (remoteTaskId == null || remoteListId == null || token == null) {
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = "Connect Google Tasks before updating tasks.")
          }
          return@launch
        }
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.map { existing ->
              if (existing.remoteListId == remoteListId && existing.remoteTaskId == remoteTaskId) {
                existing.copy(
                  isCompleted = targetCompleted,
                  lastCompletedDate = nextLastCompleted,
                  streakCount = nextStreakCount,
                )
              } else {
                existing
              }
            }
          )
        }
        val remoteCallResult = if (isDailyRecurrence(task.recurrenceRule)) {
          val updatedMeta = TaskNotesMetadata(
            dueTime = task.dueTime,
            recurrenceRule = task.recurrenceRule,
            lastCompletedDate = nextLastCompleted,
            streakCount = nextStreakCount,
          )
          googleTasksRepository.updateTask(
            accessToken = token,
            listId = remoteListId,
            taskId = remoteTaskId,
            title = task.title,
            notes = TaskNotesCodec.compose(task.notes, updatedMeta),
            dueDate = task.dueDate,
            isCompleted = targetCompleted,
            listName = task.listName,
          ).map { Unit }
        } else {
          googleTasksRepository.setTaskCompleted(token, remoteListId, remoteTaskId, targetCompleted)
        }
        remoteCallResult.onFailure { error ->
          googleTasksState.update { syncState ->
            syncState.copy(
              errorMessage = error.message ?: "Failed to update task in Google Tasks.",
              tasks = syncState.tasks.map { existing ->
                if (existing.remoteListId == remoteListId && existing.remoteTaskId == remoteTaskId) {
                  existing.copy(
                    isCompleted = task.isCompleted,
                    lastCompletedDate = task.lastCompletedDate,
                    streakCount = task.streakCount,
                  )
                } else {
                  existing
                }
              }
            )
          }
        }
      } else {
        if (isDailyRecurrence(task.recurrenceRule)) {
          taskRepository.upsertTask(
            task.copy(
              isCompleted = targetCompleted,
              lastCompletedDate = nextLastCompleted,
              streakCount = nextStreakCount,
            )
          )
        } else {
          taskRepository.setCompleted(task.id, targetCompleted)
        }
      }
    }
  }
  private suspend fun persistGoogleTaskDueTime(task: TaskItem) {
    val remoteListId = task.remoteListId ?: return
    val remoteTaskId = task.remoteTaskId ?: return
    taskRepository.saveGoogleTaskDueTime(remoteListId, remoteTaskId, task.dueTime)
  }
  private suspend fun deleteGoogleTasksRemotely(
    token: String,
    remoteListId: String,
    removedTasks: List<TaskItem>,
  ): List<Pair<TaskItem, Throwable>> {
    val failures = mutableListOf<Pair<TaskItem, Throwable>>()
    // Delete subtasks before their parent so Google does not report them as already gone.
    removedTasks.reversed().forEach { removed ->
      val removedTaskId = removed.remoteTaskId ?: return@forEach
      googleTasksRepository.deleteTask(token, remoteListId, removedTaskId)
        .onFailure { error -> failures.add(removed to error) }
    }
    return failures
  }
  private suspend fun deleteGoogleTasksOrQueue(
    token: String?,
    remoteListId: String,
    remoteTaskId: String,
    removedTasks: List<TaskItem>,
  ) {
    if (token == null) {
      queuePendingGoogleTaskDeletes(removedTasks)
      googleTasksState.update { syncState ->
        syncState.copy(
          needsReauthorization = true,
          errorMessage = "Google Tasks access is required to delete this task. It will be deleted after reconnecting.",
          tasks = syncState.tasks + removedTasks.filterNot { removed ->
            syncState.tasks.any { existingTask ->
              existingTask.remoteListId == removed.remoteListId &&
                existingTask.remoteTaskId == removed.remoteTaskId
            }
          },
        )
      }
      return
    }
    val failures = deleteGoogleTasksRemotely(token, remoteListId, removedTasks)
    if (failures.isEmpty()) {
      removedTasks.forEach { removed ->
        removed.remoteTaskId?.let { removedTaskId ->
          taskRepository.saveGoogleTaskDueTime(remoteListId, removedTaskId, null)
        }
      }
      return
    }
    val error = failures.first().second
    val failedTasks = failures.map { it.first }
    val needsReauthorization = error is GoogleTasksAuthorizationException
    googleTasksState.update { syncState ->
      syncState.copy(
        errorMessage = error.message ?: "Failed to delete task in Google Tasks.",
        needsReauthorization = syncState.needsReauthorization || needsReauthorization,
        tasks = syncState.tasks + failedTasks.filterNot { removed ->
          syncState.tasks.any { existingTask ->
            existingTask.remoteListId == removed.remoteListId &&
              existingTask.remoteTaskId == removed.remoteTaskId
          }
        },
      )
    }
    if (needsReauthorization) {
      googleTasksAccessToken = null
      queuePendingGoogleTaskDeletes(failedTasks)
    }
  }
  fun deleteTask(taskId: Long) {
    viewModelScope.launch {
      val existing = uiState.value.tasks.firstOrNull { it.id == taskId }
        ?: googleTasksState.value.tasks.firstOrNull { it.id == taskId }
        ?: internalState.value.editingTask?.takeIf { it.id == taskId }
      if (existing != null && existing.isGoogleTask) {
        val remoteTaskId = existing.remoteTaskId
        val remoteListId = existing.remoteListId
        if (remoteTaskId == null || remoteListId == null) {
          googleTasksState.update {
            it.copy(errorMessage = "Google Tasks access is required to delete this task.")
          }
          return@launch
        }
        val removedTasks = (listOf(existing) + googleTasksState.value.tasks.filter { task ->
          task.remoteListId == remoteListId && task.remoteParentTaskId == remoteTaskId
        }).distinctBy { it.remoteTaskId }
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.filterNot { task ->
              task.remoteListId == remoteListId &&
                (task.remoteTaskId == remoteTaskId || task.remoteParentTaskId == remoteTaskId)
            },
          )
        }
        deleteGoogleTasksOrQueue(googleTasksAccessToken, remoteListId, remoteTaskId, removedTasks)
      } else {
        taskRepository.deleteTask(taskId)
      }
      if ((internalState.value.inspectedItem as? InspectableItem.Task)?.task?.id == taskId) {
        internalState.update { it.copy(inspectedItem = null) }
      }
      closeTaskEditor()
    }
  }
  fun deleteCompletedTask(task: TaskItem) {
    if (!task.isCompleted) return
    viewModelScope.launch {
      if (task.isGoogleTask) {
        val remoteTaskId = task.remoteTaskId
        val remoteListId = task.remoteListId
        if (remoteTaskId == null || remoteListId == null) {
          googleTasksState.update {
            it.copy(errorMessage = "Google Tasks access is required to delete this task.")
          }
          return@launch
        }

        val removedTasks = (listOf(task) + googleTasksState.value.tasks.filter { existing ->
          existing.remoteListId == remoteListId && existing.remoteParentTaskId == remoteTaskId
        }).distinctBy { it.remoteTaskId }
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.filterNot { existing ->
              existing.remoteListId == remoteListId &&
                (existing.remoteTaskId == remoteTaskId || existing.remoteParentTaskId == remoteTaskId)
            },
          )
        }
        deleteGoogleTasksOrQueue(googleTasksAccessToken, remoteListId, remoteTaskId, removedTasks)
      } else {
        taskRepository.deleteTask(task.id)
      }

      if ((internalState.value.inspectedItem as? InspectableItem.Task)?.task?.id == task.id) {
        internalState.update { it.copy(inspectedItem = null) }
      }
    }
  }
}
