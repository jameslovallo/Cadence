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
class AgendaViewModel(
  calendarRepository: CalendarRepository,
  taskRepository: TaskRepository,
  googleTasksRepository: GoogleTasksRepository,
  preferencesRepository: UserPreferencesRepository,
  smartActionExtractor: SmartActionExtractor,
  initialContactsPermission: Boolean,
  onInvalidateContactsCache: () -> Unit = {},
  appClock: AppClock = SystemAppClock,
) : AgendaTaskActions(
  calendarRepository = calendarRepository,
  taskRepository = taskRepository,
  googleTasksRepository = googleTasksRepository,
  preferencesRepository = preferencesRepository,
  smartActionExtractor = smartActionExtractor,
  initialContactsPermission = initialContactsPermission,
  onInvalidateContactsCache = onInvalidateContactsCache,
  appClock = appClock,
) {

  fun createEvent(calendar: CalendarAccountInfo, newEvent: CalendarEvent) {
    val token = googleCalendarAccessToken
    if (token.isNullOrBlank()) {
      internalState.update {
        it.copy(eventEditError = "Connect Google Calendar before creating events.")
      }
      return
    }
    val googleCalendarId = calendar.googleCalendarId
    if (googleCalendarId.isNullOrBlank()) {
      internalState.update {
        it.copy(eventEditError = "Select a writable Google Calendar to save this event.")
      }
      return
    }
    internalState.update { it.copy(isSavingEvent = true, eventEditError = null) }
    viewModelScope.launch {
      runCatching { calendarRepository.createEvent(googleCalendarId, newEvent) }
        .onSuccess {
          internalState.update {
            it.copy(
              creationMode = null,
              editingTask = null,
              editingEvent = null,
              eventEditError = null,
              isSavingEvent = false,
              calendarError = null,
            )
          }
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update {
            it.copy(
              hasCalendarPermission = it.hasCalendarPermission && !needsReauthorization,
              eventEditError = error.message ?: "Unable to create this Google Calendar event.",
              isSavingEvent = false,
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  fun saveEvent(event: CalendarEvent, updatedEvent: CalendarEvent) {
    val token = googleCalendarAccessToken
    if (token.isNullOrBlank()) {
      internalState.update {
        it.copy(eventEditError = "Connect Google Calendar before editing events.")
      }
      return
    }
    internalState.update { it.copy(isSavingEvent = true, eventEditError = null) }
    viewModelScope.launch {
      runCatching { calendarRepository.updateEvent(event, updatedEvent) }
        .onSuccess {
          internalState.update {
            it.copy(
              creationMode = null,
              editingEvent = null,
              eventEditError = null,
              isSavingEvent = false,
              calendarError = null,
            )
          }
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update {
            it.copy(
              hasCalendarPermission = it.hasCalendarPermission && !needsReauthorization,
              eventEditError = error.message ?: "Unable to save this Google Calendar event.",
              isSavingEvent = false,
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  fun rescheduleEvent(
    event: CalendarEvent,
    sourceDate: LocalDate,
    targetDate: LocalDate,
  ) {
    if (sourceDate == targetDate) return
    val token = googleCalendarAccessToken
    if (token.isNullOrBlank()) {
      internalState.update {
        it.copy(calendarError = "Connect Google Calendar before moving events.")
      }
      return
    }
    val calendar = internalState.value.calendars.firstOrNull { it.id == event.calendarId }
    if (calendar?.canEdit == false || event.googleCalendarId.isNullOrBlank() || event.googleEventId.isNullOrBlank()) {
      return
    }
    val dayShift = ChronoUnit.DAYS.between(sourceDate, targetDate)
    val zone = event.timeZoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
    val (newStartMillis, newEndMillis) = if (event.allDay) {
      val oldStart = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
      val oldEnd = Instant.ofEpochMilli(event.endMillis).atZone(zone).toLocalDate()
      oldStart.plusDays(dayShift).atStartOfDay(zone).toInstant().toEpochMilli() to
        oldEnd.plusDays(dayShift).atStartOfDay(zone).toInstant().toEpochMilli()
    } else {
      val oldStart = Instant.ofEpochMilli(event.startMillis).atZone(zone)
      val oldEnd = Instant.ofEpochMilli(event.endMillis).atZone(zone)
      oldStart.plusDays(dayShift).toInstant().toEpochMilli() to
        oldEnd.plusDays(dayShift).toInstant().toEpochMilli()
    }
    val updatedEvent = event.copy(
      startMillis = newStartMillis,
      endMillis = newEndMillis,
    )
    val previousEventsByDate = internalState.value.eventsByDate
    internalState.update { state ->
      state.copy(
        eventsByDate = replaceEventInDateMap(state.eventsByDate, event, updatedEvent),
        calendarError = null,
        inspectedItem = if ((state.inspectedItem as? InspectableItem.Event)?.event?.id == event.id) {
          InspectableItem.Event(updatedEvent)
        } else {
          state.inspectedItem
        },
      )
    }
    viewModelScope.launch {
      runCatching { calendarRepository.updateEvent(event, updatedEvent) }
        .onSuccess {
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update { state ->
            state.copy(
              hasCalendarPermission = state.hasCalendarPermission && !needsReauthorization,
              eventsByDate = previousEventsByDate,
              calendarError = error.message ?: "Unable to move this Google Calendar event.",
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  private fun replaceEventInDateMap(
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    oldEvent: CalendarEvent,
    newEvent: CalendarEvent,
  ): Map<LocalDate, List<CalendarEvent>> {
    val zone = ZoneId.systemDefault()
    val updated = LinkedHashMap<LocalDate, MutableList<CalendarEvent>>()
    for ((date, list) in eventsByDate) {
      val filtered = list.filterNot { it.id == oldEvent.id }
      if (filtered.isNotEmpty()) {
        updated[date] = filtered.toMutableList()
      }
    }
    val startDate = Instant.ofEpochMilli(newEvent.startMillis).atZone(zone).toLocalDate()
    val effectiveEndMillis = if (newEvent.endMillis > newEvent.startMillis) newEvent.endMillis - 1 else newEvent.startMillis
    val endDate = Instant.ofEpochMilli(effectiveEndMillis).atZone(zone).toLocalDate()
    var cursor = startDate
    while (!cursor.isAfter(endDate)) {
      val dayList = updated.getOrPut(cursor) { mutableListOf() }
      dayList.add(newEvent)
      dayList.sortBy { it.startMillis }
      cursor = cursor.plusDays(1)
    }
    return updated
  }
  fun respondToInvitation(event: CalendarEvent, response: InvitationResponse) {
    if (!event.isAwaitingInvitationResponse) return
    val token = googleCalendarAccessToken
    if (token.isNullOrBlank()) {
      internalState.update {
        it.copy(calendarError = "Connect Google Calendar to respond to invitations.")
      }
      return
    }
    if (event.googleCalendarId.isNullOrBlank() || event.googleEventId.isNullOrBlank()) return
    val selfEmail = event.selfAttendeeEmail?.takeIf { it.isNotBlank() } ?: return
    val updatedEvent = event.copy(
      selfResponseStatus = response.apiValue,
      attendeeResponseStatuses = event.attendeeResponseStatuses
        .filterKeys { !it.equals(selfEmail, ignoreCase = true) } + (selfEmail to response.apiValue),
    )
    val previousEventsByDate = internalState.value.eventsByDate
    val previousInspectedItem = internalState.value.inspectedItem
    internalState.update { state ->
      state.copy(
        eventsByDate = replaceEventEverywhere(state.eventsByDate, updatedEvent),
        inspectedItem = if ((state.inspectedItem as? InspectableItem.Event)?.event?.id == event.id) {
          InspectableItem.Event(updatedEvent)
        } else {
          state.inspectedItem
        },
        calendarError = null,
      )
    }
    viewModelScope.launch {
      runCatching { calendarRepository.respondToInvitation(event, response) }
        .onSuccess {
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update { state ->
            state.copy(
              hasCalendarPermission = state.hasCalendarPermission && !needsReauthorization,
              eventsByDate = previousEventsByDate,
              inspectedItem = previousInspectedItem,
              calendarError = error.message ?: "Unable to update your invitation response.",
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  private fun replaceEventEverywhere(
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    updatedEvent: CalendarEvent,
  ): Map<LocalDate, List<CalendarEvent>> = eventsByDate.mapValues { (_, events) ->
    events.map { existing -> if (existing.id == updatedEvent.id) updatedEvent else existing }
  }
  fun deleteEvent(event: CalendarEvent) {
    val token = googleCalendarAccessToken
    if (token.isNullOrBlank()) {
      internalState.update {
        it.copy(eventEditError = "Connect Google Calendar before deleting events.")
      }
      return
    }
    internalState.update { it.copy(isSavingEvent = true, eventEditError = null) }
    viewModelScope.launch {
      runCatching { calendarRepository.deleteEvent(event) }
        .onSuccess {
          internalState.update {
            it.copy(
              creationMode = null,
              editingEvent = null,
              eventEditError = null,
              isSavingEvent = false,
              calendarError = null,
              inspectedItem = if ((it.inspectedItem as? InspectableItem.Event)?.event?.id == event.id) null else it.inspectedItem,
            )
          }
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update {
            it.copy(
              hasCalendarPermission = it.hasCalendarPermission && !needsReauthorization,
              eventEditError = error.message ?: "Unable to delete this Google Calendar event.",
              isSavingEvent = false,
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  fun openCreateTaskList() {
    internalState.update { it.copy(isCreateTaskListOpen = true) }
  }
  fun closeCreateTaskList() {
    internalState.update { it.copy(isCreateTaskListOpen = false) }
  }
  fun createTaskList(title: String) {
    val cleanTitle = title.trim()
    if (cleanTitle.isEmpty()) return
    viewModelScope.launch {
      val token = googleTasksAccessToken
      if (token != null && googleTasksState.value.isConnected) {
        googleTasksRepository.createTaskList(token, cleanTitle)
          .onSuccess { createdList ->
            googleTasksState.update { syncState ->
              val updatedLists = (syncState.lists + createdList).distinctBy { it.stableKey }
              syncState.copy(lists = updatedLists)
            }
            closeCreateTaskList()
            return@launch
          }
          .onFailure { error ->
            googleTasksState.update {
              it.copy(errorMessage = error.message ?: "Failed to create task list.")
            }
            return@launch
          }
      }
      preferencesRepository.addCustomTaskList(cleanTitle)
      closeCreateTaskList()
    }
  }
  fun renameTaskList(taskList: TaskListInfo, title: String) {
    val cleanTitle = title.trim()
    if (cleanTitle.isEmpty() || cleanTitle == taskList.name) return
    viewModelScope.launch {
      if (taskList.isGoogleList) {
        val token = googleTasksAccessToken
        val listId = taskList.id
        if (token.isNullOrBlank() || listId.isNullOrBlank()) {
          googleTasksState.update {
            it.copy(errorMessage = "Connect Google Tasks before editing this list.")
          }
          return@launch
        }
        googleTasksRepository.renameTaskList(token, listId, cleanTitle)
          .onSuccess { renamedList ->
            googleTasksState.update { syncState ->
              syncState.copy(
                errorMessage = null,
                needsReauthorization = false,
                lists = syncState.lists.map { existing ->
                  if (existing.id == listId) renamedList else existing
                },
                tasks = syncState.tasks.map { task ->
                  if (task.remoteListId == listId) task.copy(listName = renamedList.name) else task
                },
              )
            }
            preferencesRepository.renameTaskList(taskList.name, renamedList.name, renameCustomList = false)
          }
          .onFailure { error ->
            val needsReauthorization = error is GoogleTasksAuthorizationException
            googleTasksState.update {
              it.copy(
                isConnected = it.isConnected && !needsReauthorization,
                errorMessage = error.message ?: "Failed to edit task list.",
                needsReauthorization = needsReauthorization,
              )
            }
            if (needsReauthorization) googleTasksAccessToken = null
          }
      } else {
        runCatching {
          taskRepository.renameTaskList(taskList.name, cleanTitle)
          preferencesRepository.renameTaskList(taskList.name, cleanTitle, renameCustomList = true)
        }.onSuccess {
          googleTasksState.update { it.copy(errorMessage = null) }
        }.onFailure { error ->
          googleTasksState.update {
            it.copy(errorMessage = error.message ?: "Failed to edit task list.")
          }
        }
      }
    }
  }
  fun deleteTaskList(taskList: TaskListInfo) {
    viewModelScope.launch {
      if (taskList.isGoogleList) {
        val token = googleTasksAccessToken
        val listId = taskList.id
        if (token.isNullOrBlank() || listId.isNullOrBlank()) {
          googleTasksState.update {
            it.copy(errorMessage = "Connect Google Tasks before deleting this list.")
          }
          return@launch
        }
        googleTasksRepository.deleteTaskList(token, listId)
          .onSuccess {
            val removedTasks = googleTasksState.value.tasks.filter { it.remoteListId == listId }
            googleTasksState.update { syncState ->
              syncState.copy(
                errorMessage = null,
                needsReauthorization = false,
                lists = syncState.lists.filterNot { it.id == listId },
                tasks = syncState.tasks.filterNot { it.remoteListId == listId },
              )
            }
            removedTasks.forEach { removed ->
              removed.remoteTaskId?.let { taskId ->
                taskRepository.saveGoogleTaskDueTime(listId, taskId, null)
              }
            }
            preferencesRepository.removeTaskList(taskList.name)
          }
          .onFailure { error ->
            val needsReauthorization = error is GoogleTasksAuthorizationException
            googleTasksState.update {
              it.copy(
                isConnected = it.isConnected && !needsReauthorization,
                errorMessage = error.message ?: "Failed to delete task list.",
                needsReauthorization = needsReauthorization,
              )
            }
            if (needsReauthorization) googleTasksAccessToken = null
          }
      } else {
        runCatching {
          taskRepository.deleteTaskList(taskList.name)
          preferencesRepository.removeTaskList(taskList.name)
        }.onSuccess {
          googleTasksState.update { it.copy(errorMessage = null) }
        }.onFailure { error ->
          googleTasksState.update {
            it.copy(errorMessage = error.message ?: "Failed to delete task list.")
          }
        }
      }
      val editingTask = internalState.value.editingTask
      if (editingTask != null) {
        val isInDeletedList = if (taskList.isGoogleList) {
          editingTask.remoteListId == taskList.id
        } else {
          editingTask.listName.equals(taskList.name, ignoreCase = true)
        }
        if (isInDeletedList) closeTaskEditor()
      }
    }
  }
  fun openCreateCalendar() {
    internalState.update { it.copy(isCreateCalendarOpen = true) }
  }
  fun closeCreateCalendar() {
    internalState.update { it.copy(isCreateCalendarOpen = false) }
  }
  fun createCalendar(title: String) {
    val cleanTitle = title.trim()
    if (cleanTitle.isEmpty()) return
    val token = googleCalendarAccessToken
    if (token.isNullOrBlank()) {
      internalState.update {
        it.copy(
          isCreateCalendarOpen = false,
          calendarError = "Connect Google Calendar before creating a calendar.",
        )
      }
      return
    }
    viewModelScope.launch {
      runCatching { calendarRepository.createCalendar(cleanTitle) }
        .onSuccess { createdCalendar ->
          internalState.update { state ->
            state.copy(
              isCreateCalendarOpen = false,
              calendarError = null,
              calendars = (state.calendars + createdCalendar).distinctBy { it.id },
            )
          }
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update {
            it.copy(
              isCreateCalendarOpen = false,
              hasCalendarPermission = it.hasCalendarPermission && !needsReauthorization,
              calendarError = error.message ?: "Unable to create calendar.",
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  fun renameCalendar(calendar: CalendarAccountInfo, title: String) {
    val cleanTitle = title.trim()
    if (cleanTitle.isEmpty() || cleanTitle == calendar.displayName) return
    viewModelScope.launch {
      runCatching { calendarRepository.renameCalendar(calendar, cleanTitle) }
        .onSuccess { renamedCalendar ->
          internalState.update { state ->
            state.copy(
              calendarError = null,
              calendars = state.calendars.map { existing ->
                if (existing.id == renamedCalendar.id) renamedCalendar else existing
              },
            )
          }
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update {
            it.copy(
              hasCalendarPermission = it.hasCalendarPermission && !needsReauthorization,
              calendarError = error.message ?: "Unable to rename calendar.",
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  fun deleteCalendar(calendar: CalendarAccountInfo) {
    viewModelScope.launch {
      runCatching { calendarRepository.deleteCalendar(calendar) }
        .onSuccess {
          internalState.update { state ->
            state.copy(
              calendarError = null,
              calendars = state.calendars.filterNot { it.id == calendar.id },
              eventsByDate = state.eventsByDate
                .mapValues { (_, events) -> events.filterNot { it.calendarId == calendar.id } }
                .filterValues { it.isNotEmpty() },
            )
          }
          preferencesRepository.removeCalendar(calendar.id)
          refreshTrigger.update { it + 1 }
        }
        .onFailure { error ->
          val needsReauthorization = error is GoogleCalendarAuthorizationException
          if (needsReauthorization) {
            googleCalendarAccessToken = null
            calendarRepository.setAccessToken(null)
          }
          internalState.update {
            it.copy(
              hasCalendarPermission = it.hasCalendarPermission && !needsReauthorization,
              calendarError = error.message ?: "Unable to delete calendar.",
              googleCalendarNeedsReauthorization = needsReauthorization,
            )
          }
        }
    }
  }
  fun toggleTaskListCollapsed(listKey: String) {
    viewModelScope.launch {
      preferencesRepository.toggleTaskListCollapsed(listKey)
    }
  }
  fun setTaskListOrder(orderedKeys: List<String>) {
    viewModelScope.launch {
      preferencesRepository.setTaskListOrder(orderedKeys)
    }
  }
  fun toggleCalendarVisibility(calendarId: Long) {
    viewModelScope.launch {
      preferencesRepository.toggleCalendarVisibility(calendarId)
    }
  }
  fun setShowCompletedTasks(show: Boolean) {
    viewModelScope.launch {
      preferencesRepository.setShowCompletedTasks(show)
    }
  }
  fun setUse24HourFormat(use24h: Boolean) {
    viewModelScope.launch {
      preferencesRepository.setUse24HourFormat(use24h)
    }
  }
  fun setShowWeekNumbers(show: Boolean) {
    viewModelScope.launch {
      preferencesRepository.setShowWeekNumbers(show)
    }
  }
  fun setUseOriginalCalendarColors(useOriginal: Boolean) {
    viewModelScope.launch {
      preferencesRepository.setUseOriginalCalendarColors(useOriginal)
    }
  }
  fun setDefaultCalendarId(calendarId: Long?) {
    viewModelScope.launch {
      preferencesRepository.setDefaultCalendarId(calendarId)
    }
  }
  fun dismissContactsPrompt() {
    viewModelScope.launch {
      preferencesRepository.dismissContactsPrompt()
    }
  }
  fun addCalendarEventFilter(calendarId: Long, text: String = "") {
    viewModelScope.launch {
      preferencesRepository.addCalendarEventFilter(calendarId, text)
    }
  }
  fun updateCalendarEventFilter(filterId: String, calendarId: Long, text: String) {
    viewModelScope.launch {
      preferencesRepository.updateCalendarEventFilter(filterId, calendarId, text)
    }
  }
  fun removeCalendarEventFilter(filterId: String) {
    viewModelScope.launch {
      preferencesRepository.removeCalendarEventFilter(filterId)
    }
  }
  class Factory(
    private val calendarRepository: CalendarRepository,
    private val taskRepository: TaskRepository,
    private val googleTasksRepository: GoogleTasksRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val smartActionExtractor: SmartActionExtractor,
    private val initialContactsPermission: Boolean,
    private val onInvalidateContactsCache: () -> Unit,
    private val appClock: AppClock = SystemAppClock,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return AgendaViewModel(
        calendarRepository = calendarRepository,
        taskRepository = taskRepository,
        googleTasksRepository = googleTasksRepository,
        preferencesRepository = preferencesRepository,
        smartActionExtractor = smartActionExtractor,
        initialContactsPermission = initialContactsPermission,
        onInvalidateContactsCache = onInvalidateContactsCache,
        appClock = appClock,
      ) as T
    }
  }
}
