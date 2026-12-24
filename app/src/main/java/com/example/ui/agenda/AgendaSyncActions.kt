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
open class AgendaSyncActions(
  calendarRepository: CalendarRepository,
  taskRepository: TaskRepository,
  googleTasksRepository: GoogleTasksRepository,
  preferencesRepository: UserPreferencesRepository,
  smartActionExtractor: SmartActionExtractor,
  initialContactsPermission: Boolean,
  onInvalidateContactsCache: () -> Unit,
  appClock: AppClock,
) : AgendaViewModelBase(
  calendarRepository = calendarRepository,
  taskRepository = taskRepository,
  googleTasksRepository = googleTasksRepository,
  preferencesRepository = preferencesRepository,
  smartActionExtractor = smartActionExtractor,
  initialContactsPermission = initialContactsPermission,
  onInvalidateContactsCache = onInvalidateContactsCache,
  appClock = appClock,
) {

  fun onGoogleTasksTokenReceived(accessToken: String) {
    val tokenChanged = googleTasksAccessToken != accessToken
    val wasAlreadyConnected = googleTasksState.value.isConnected
    googleTasksAccessToken = accessToken
    googleTasksState.update {
      it.copy(
        isConnected = true,
        isSyncing = !wasAlreadyConnected || tokenChanged,
        errorMessage = null,
        needsReauthorization = false,
      )
    }
    viewModelScope.launch {
      preferencesRepository.setGoogleTasksAuthState(connected = true)
      if (!wasAlreadyConnected || tokenChanged) {
        syncGoogleTasksInternal(accessToken)
      }
    }
  }
  fun onGoogleCalendarTokenReceived(accessToken: String, accountEmail: String? = null) {
    val tokenChanged = googleCalendarAccessToken != accessToken
    val wasAlreadyConnected = internalState.value.hasCalendarPermission
    googleCalendarAccessToken = accessToken
    calendarRepository.setAccessToken(accessToken)
    internalState.update {
      it.copy(
        hasCalendarPermission = true,
        calendarError = null,
        googleCalendarNeedsReauthorization = false,
        eventEditError = null,
      )
    }
    viewModelScope.launch {
      preferencesRepository.setGoogleCalendarAuthState(
        connected = true,
        accountEmail = accountEmail,
      )
    }
    if (wasAlreadyConnected && tokenChanged) {
      refreshTrigger.update { it + 1 }
    }
  }
  fun onGoogleAccountEmailDiscovered(accountEmail: String) {
    val cleanEmail = accountEmail.trim().takeIf { it.contains("@") } ?: return
    viewModelScope.launch {
      preferencesRepository.setGoogleCalendarAuthState(
        connected = true,
        accountEmail = cleanEmail,
      )
    }
  }
  fun onGoogleCalendarAuthFailed(message: String) {
    internalState.update {
      it.copy(
        hasCalendarPermission = calendarRepository.hasCalendarPermission(),
        calendarError = message,
        googleCalendarNeedsReauthorization = false,
      )
    }
  }
  fun dismissGoogleCalendarError() {
    internalState.update { it.copy(calendarError = null) }
  }
  fun onGoogleTasksAuthFailed(message: String) {
    googleTasksState.update {
      it.copy(isSyncing = false, errorMessage = message)
    }
  }
  fun dismissGoogleTasksError() {
    googleTasksState.update { it.copy(errorMessage = null) }
  }
  fun refreshGoogleTasks() {
    val token = googleTasksAccessToken ?: return
    googleTasksState.update { it.copy(isSyncing = true, errorMessage = null) }
    viewModelScope.launch {
      syncGoogleTasksInternal(token)
    }
  }
  private val pendingGoogleTaskDeletes = mutableListOf<TaskItem>()
  private fun TaskItem.googleTaskDeleteKey(): Pair<String, String>? {
    val listId = remoteListId?.takeIf { it.isNotBlank() } ?: return null
    val taskId = remoteTaskId?.takeIf { it.isNotBlank() } ?: return null
    return listId to taskId
  }
  protected fun queuePendingGoogleTaskDeletes(tasks: List<TaskItem>) {
    val knownKeys = pendingGoogleTaskDeletes.mapNotNull { it.googleTaskDeleteKey() }.toMutableSet()
    tasks.forEach { task ->
      val key = task.googleTaskDeleteKey() ?: return@forEach
      if (knownKeys.add(key)) pendingGoogleTaskDeletes.add(task)
    }
  }
  private fun isPendingGoogleTaskDelete(
    task: TaskItem,
    pendingKeys: Set<Pair<String, String>>,
  ): Boolean {
    val listId = task.remoteListId ?: return false
    val taskId = task.remoteTaskId ?: return false
    if (listId to taskId in pendingKeys) return true
    val parentTaskId = task.remoteParentTaskId ?: return false
    return listId to parentTaskId in pendingKeys
  }
  private suspend fun retryPendingGoogleTaskDeletes(accessToken: String) {
    if (pendingGoogleTaskDeletes.isEmpty()) return
    val attempts = pendingGoogleTaskDeletes.toList()
    val failures = mutableListOf<Pair<TaskItem, Throwable>>()
    attempts.forEach { task ->
      val key = task.googleTaskDeleteKey() ?: return@forEach
      googleTasksRepository.deleteTask(accessToken, key.first, key.second)
        .onSuccess {
          pendingGoogleTaskDeletes.removeAll { it.googleTaskDeleteKey() == key }
          googleTasksState.update { syncState ->
            syncState.copy(
              tasks = syncState.tasks.filterNot { existing ->
                existing.remoteListId == key.first &&
                  (existing.remoteTaskId == key.second || existing.remoteParentTaskId == key.second)
              },
            )
          }
          taskRepository.saveGoogleTaskDueTime(key.first, key.second, null)
        }
        .onFailure { error -> failures.add(task to error) }
    }
    if (failures.isEmpty()) return
    val error = failures.first().second
    val failedTasks = failures.map { it.first }
    val needsReauthorization = error is GoogleTasksAuthorizationException
    if (needsReauthorization) {
      googleTasksAccessToken = null
      googleTasksState.update { syncState ->
        syncState.copy(
          needsReauthorization = true,
          errorMessage = error.message ?: "Failed to delete task in Google Tasks.",
        )
      }
    } else {
      failedTasks.forEach { failed ->
        val key = failed.googleTaskDeleteKey() ?: return@forEach
        pendingGoogleTaskDeletes.removeAll { it.googleTaskDeleteKey() == key }
      }
      googleTasksState.update { syncState ->
        syncState.copy(
          errorMessage = error.message ?: "Failed to delete task in Google Tasks.",
          tasks = syncState.tasks + failedTasks.filterNot { removed ->
            syncState.tasks.any { existingTask ->
              existingTask.remoteListId == removed.remoteListId &&
                existingTask.remoteTaskId == removed.remoteTaskId
            }
          },
        )
      }
    }
  }
  private suspend fun syncGoogleTasksInternal(accessToken: String) {
    googleTasksRepository.fetchTasksAndLists(accessToken)
      .onSuccess { fetched ->
        googleTasksDataVersion += 1
        val pendingKeys = pendingGoogleTaskDeletes.mapNotNull { it.googleTaskDeleteKey() }.toSet()
        val visibleTasks = if (pendingKeys.isEmpty()) {
          fetched.tasks
        } else {
          fetched.tasks.filterNot { task -> isPendingGoogleTaskDelete(task, pendingKeys) }
        }
        googleTasksState.update {
          it.copy(
            isConnected = true,
            isSyncing = false,
            errorMessage = null,
            tasks = visibleTasks,
            lists = fetched.lists,
          )
        }
        retryPendingGoogleTaskDeletes(accessToken)
      }
      .onFailure { error ->
        val needsReauthorization = error is GoogleTasksAuthorizationException
        googleTasksState.update {
          it.copy(
            isConnected = it.isConnected && !needsReauthorization,
            isSyncing = false,
            errorMessage = error.message ?: "Unable to sync Google Tasks.",
            needsReauthorization = needsReauthorization,
          )
        }
      }
  }
  fun onPermissionsUpdated(contactsGranted: Boolean) {
    val previousContacts = internalState.value.hasContactsPermission
    if (contactsGranted && !previousContacts) {
      onInvalidateContactsCache()
    }
    internalState.update {
      it.copy(
        hasContactsPermission = contactsGranted,
      )
    }
  }
  fun refreshCalendar() {
    val granted = calendarRepository.hasCalendarPermission()
    internalState.update { it.copy(hasCalendarPermission = granted) }
    refreshTrigger.update { it + 1 }
  }
  fun selectSection(section: AppSection) {
    internalState.update { it.copy(currentSection = section) }
  }
  fun selectDate(date: LocalDate) {
    internalState.update {
      it.copy(
        selectedDate = date,
        visibleMonth = YearMonth.from(date),
      )
    }
  }
  fun shiftSelectedDay(days: Long) {
    val next = internalState.value.selectedDate.plusDays(days)
    selectDate(next)
  }
  fun jumpToToday() {
    val today = appClock.today()
    internalState.update {
      it.copy(
        selectedDate = today,
        visibleMonth = YearMonth.from(today),
      )
    }
  }
  fun shiftMonth(months: Long) {
    internalState.update {
      val nextMonth = it.visibleMonth.plusMonths(months)
      it.copy(visibleMonth = nextMonth)
    }
  }
  fun toggleMonthExpanded() {
    internalState.update { it.copy(isMonthExpanded = !it.isMonthExpanded) }
  }
  fun setSearchQuery(query: String) {
    internalState.update { it.copy(searchQuery = query) }
  }
  fun inspectItem(item: InspectableItem?) {
    internalState.update { it.copy(inspectedItem = item) }
  }
  fun openCreationModal(
    defaultMode: CreationMode = CreationMode.EVENT,
    initialTaskList: TaskListInfo? = null,
  ) {
    val defaultList = initialTaskList ?: latestTaskLists.firstOrNull()
    val seedTask = TaskItem(
      id = 0,
      title = "",
      notes = "",
      dueDate = if (initialTaskList != null) null else internalState.value.selectedDate,
      dueTime = null,
      isCompleted = false,
      listName = defaultList?.name?.ifBlank { "My Tasks" } ?: "My Tasks",
      createdAtMillis = appClock.nowMillis(),
      remoteListId = defaultList?.id,
    )
    internalState.update {
      it.copy(
        creationMode = defaultMode,
        editingTask = if (defaultMode == CreationMode.TASK) seedTask else null,
        editingEvent = null,
        eventEditError = null,
        isSavingEvent = false,
      )
    }
  }
  fun openTaskEditor(task: TaskItem? = null) {
    if (task == null) {
      openCreationModal(CreationMode.TASK)
      return
    }
    internalState.update {
      it.copy(
        creationMode = if (task.id == 0L) CreationMode.TASK else null,
        editingTask = task,
        editingEvent = null,
        eventEditError = null,
        isSavingEvent = false,
      )
    }
  }
  fun closeTaskEditor() {
    internalState.update {
      it.copy(
        creationMode = null,
        editingTask = null,
        editingEvent = null,
        eventEditError = null,
        isSavingEvent = false,
      )
    }
  }
  fun openEventEditor(event: CalendarEvent) {
    internalState.update {
      it.copy(
        creationMode = null,
        editingTask = null,
        editingEvent = event,
        eventEditError = null,
        isSavingEvent = false,
      )
    }
  }
  fun closeEventEditor() {
    closeTaskEditor()
  }
}
