package com.example.ui.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.calendar.CalendarRepository
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.GoogleTasksAuthorizationException
import com.example.data.tasks.GoogleTasksRepository
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.NaturalLanguageDraft
import com.example.domain.model.TaskItem
import com.example.domain.parser.NaturalLanguageParser
import com.example.domain.parser.SmartActionExtractor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppSection {
  AGENDA,
  TASKS,
  CALENDARS,
}

sealed interface InspectableItem {
  data class Event(val event: CalendarEvent) : InspectableItem
  data class Task(val task: TaskItem) : InspectableItem
}

data class AgendaUiState(
  val currentSection: AppSection = AppSection.AGENDA,
  val today: LocalDate = LocalDate.now(),
  val selectedDate: LocalDate = LocalDate.now(),
  val visibleMonth: YearMonth = YearMonth.from(LocalDate.now()),
  val isMonthExpanded: Boolean = false,
  val searchQuery: String = "",
  val hasCalendarPermission: Boolean = false,
  val hasContactsPermission: Boolean = false,
  val isGoogleTasksConnected: Boolean = false,
  val isSyncingGoogleTasks: Boolean = false,
  val googleTasksError: String? = null,
  val googleTasksNeedsReauthorization: Boolean = false,
  val calendars: List<CalendarAccountInfo> = emptyList(),
  val eventsByDate: Map<LocalDate, List<CalendarEvent>> = emptyMap(),
  val tasks: List<TaskItem> = emptyList(),
  val preferences: UserPreferences = UserPreferences(),
  val isLoadingEvents: Boolean = false,
  val inspectedItem: InspectableItem? = null,
  val isQuickAddOpen: Boolean = false,
  val quickAddInput: String = "",
  val quickAddForceTask: Boolean? = null,
  val quickAddDraft: NaturalLanguageDraft = NaturalLanguageDraft(
    title = "",
    isTask = false,
    date = LocalDate.now(),
    startTime = null,
    endTime = null,
    location = null,
    smartActions = emptyList(),
  ),
  val editingTask: TaskItem? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AgendaViewModel(
  private val calendarRepository: CalendarRepository,
  private val taskRepository: TaskRepository,
  private val googleTasksRepository: GoogleTasksRepository,
  private val preferencesRepository: UserPreferencesRepository,
  private val naturalLanguageParser: NaturalLanguageParser,
  private val smartActionExtractor: SmartActionExtractor,
  private val initialContactsPermission: Boolean,
  private val onInvalidateContactsCache: () -> Unit = {},
) : ViewModel() {

  private data class InternalState(
    val currentSection: AppSection = AppSection.AGENDA,
    val selectedDate: LocalDate = LocalDate.now(),
    val visibleMonth: YearMonth = YearMonth.from(LocalDate.now()),
    val isMonthExpanded: Boolean = false,
    val searchQuery: String = "",
    val hasCalendarPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val calendars: List<CalendarAccountInfo> = emptyList(),
    val eventsByDate: Map<LocalDate, List<CalendarEvent>> = emptyMap(),
    val isLoadingEvents: Boolean = false,
    val inspectedItem: InspectableItem? = null,
    val isQuickAddOpen: Boolean = false,
    val quickAddInput: String = "",
    val quickAddForceTask: Boolean? = null,
    val editingTask: TaskItem? = null,
  )

  private data class GoogleTasksSyncState(
    val isConnected: Boolean = false,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val needsReauthorization: Boolean = false,
    val tasks: List<TaskItem> = emptyList(),
  )

  private val internalState = MutableStateFlow(
    InternalState(
      hasCalendarPermission = calendarRepository.hasCalendarPermission(),
      hasContactsPermission = initialContactsPermission,
    )
  )

  private val googleTasksState = MutableStateFlow(GoogleTasksSyncState())
  private var googleTasksAccessToken: String? = null
  private val refreshTrigger = MutableStateFlow(0)

  val uiState: StateFlow<AgendaUiState> = combine(
    internalState,
    taskRepository.observeTasks(),
    googleTasksState,
    preferencesRepository.preferences,
  ) { state, rawLocalTasks, gtState, prefs ->
    val query = state.searchQuery.trim().lowercase()
    val mergedTasks = (gtState.tasks + rawLocalTasks)
      .map { task ->
        if (state.hasContactsPermission) {
          task.copy(smartActions = smartActionExtractor.extractForTask(task.title, task.notes))
        } else {
          task
        }
      }
      .filter { task ->
        (prefs.showCompletedTasks || !task.isCompleted) &&
          (query.isEmpty() ||
            task.title.lowercase().contains(query) ||
            task.notes.lowercase().contains(query) ||
            task.listName.lowercase().contains(query))
      }
      .sortedWith(
        compareBy<TaskItem> { it.isCompleted }
          .thenBy { it.dueDate ?: LocalDate.MAX }
          .thenByDescending { it.createdAtMillis }
      )

    val filteredEventsByDate = if (query.isEmpty()) {
      state.eventsByDate
    } else {
      state.eventsByDate.mapValues { (_, list) ->
        list.filter { event ->
          event.title.lowercase().contains(query) ||
            event.location.lowercase().contains(query) ||
            event.description.lowercase().contains(query)
        }
      }.filterValues { it.isNotEmpty() }
    }

    val draft = naturalLanguageParser.parse(
      input = state.quickAddInput,
      referenceDate = state.selectedDate,
      forceIsTask = state.quickAddForceTask,
    )

    AgendaUiState(
      currentSection = state.currentSection,
      today = LocalDate.now(),
      selectedDate = state.selectedDate,
      visibleMonth = state.visibleMonth,
      isMonthExpanded = state.isMonthExpanded,
      searchQuery = state.searchQuery,
      hasCalendarPermission = state.hasCalendarPermission,
      hasContactsPermission = state.hasContactsPermission,
      isGoogleTasksConnected = gtState.isConnected,
      isSyncingGoogleTasks = gtState.isSyncing,
      googleTasksError = gtState.errorMessage,
      googleTasksNeedsReauthorization = gtState.needsReauthorization,
      calendars = state.calendars,
      eventsByDate = filteredEventsByDate,
      tasks = mergedTasks,
      preferences = prefs,
      isLoadingEvents = state.isLoadingEvents,
      inspectedItem = state.inspectedItem,
      isQuickAddOpen = state.isQuickAddOpen,
      quickAddInput = state.quickAddInput,
      quickAddForceTask = state.quickAddForceTask,
      quickAddDraft = draft,
      editingTask = state.editingTask,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = AgendaUiState(
      hasCalendarPermission = calendarRepository.hasCalendarPermission(),
      hasContactsPermission = initialContactsPermission,
    ),
  )

  init {
    viewModelScope.launch {
      combine(
        internalState.map { Pair(it.visibleMonth, it.hasCalendarPermission) }.distinctUntilChanged(),
        preferencesRepository.preferences.map { it.hiddenCalendarIds }.distinctUntilChanged(),
        refreshTrigger,
      ) { (month, hasPerm), hiddenIds, _ ->
        Triple(month, hasPerm, hiddenIds)
      }.collect { (month, hasPerm, hiddenIds) ->
        if (hasPerm) {
          fetchCalendarData(month, hiddenIds)
        } else {
          internalState.update {
            it.copy(calendars = emptyList(), eventsByDate = emptyMap(), isLoadingEvents = false)
          }
        }
      }
    }

    viewModelScope.launch {
      internalState
        .map { it.hasCalendarPermission }
        .distinctUntilChanged()
        .flatMapLatest { hasPerm ->
          if (hasPerm) {
            calendarRepository.observeCalendarChanges()
          } else {
            flowOf()
          }
        }
        .collect {
          refreshTrigger.update { it + 1 }
        }
    }
  }

  private suspend fun fetchCalendarData(month: YearMonth, hiddenCalendarIds: Set<Long>) {
    internalState.update { it.copy(isLoadingEvents = true) }
    val startDate = month.minusMonths(1).atDay(1)
    val endDate = month.plusMonths(1).atEndOfMonth()
    val cachedEvents = runCatching {
      calendarRepository.loadCachedEvents(startDate, endDate, hiddenCalendarIds)
    }.getOrDefault(emptyList())
    internalState.update { state ->
      state.copy(eventsByDate = groupEventsByDate(cachedEvents, startDate, endDate))
    }

    val calendars = calendarRepository.loadCalendars(hiddenCalendarIds)
    val calendarNamesById = calendars.associate { it.id to it.displayName }
    val namedCachedEvents = cachedEvents.map { event ->
      val freshName = calendarNamesById[event.calendarId]?.takeIf { it.isNotBlank() }
      if (freshName != null && freshName != event.calendarName) {
        event.copy(calendarName = freshName)
      } else {
        event
      }
    }
    internalState.update { state ->
      state.copy(eventsByDate = groupEventsByDate(namedCachedEvents, startDate, endDate))
    }

    val events = calendarRepository.loadEvents(startDate, endDate, hiddenCalendarIds).map { event ->
      val freshName = calendarNamesById[event.calendarId]?.takeIf { it.isNotBlank() }
      if (freshName != null && freshName != event.calendarName) {
        event.copy(calendarName = freshName)
      } else {
        event
      }
    }
    runCatching { calendarRepository.cacheEvents(startDate, endDate, events) }
    val grouped = groupEventsByDate(events, startDate, endDate)
    internalState.update { state ->
      val updatedInspected = when (val inspected = state.inspectedItem) {
        is InspectableItem.Event -> {
          val refreshedName = calendarNamesById[inspected.event.calendarId]?.takeIf { it.isNotBlank() }
          if (refreshedName != null && refreshedName != inspected.event.calendarName) {
            InspectableItem.Event(inspected.event.copy(calendarName = refreshedName))
          } else {
            inspected
          }
        }
        else -> inspected
      }
      state.copy(
        calendars = calendars,
        eventsByDate = grouped,
        isLoadingEvents = false,
        inspectedItem = updatedInspected,
      )
    }
  }

  private fun groupEventsByDate(
    events: List<CalendarEvent>,
    startDate: LocalDate,
    endDate: LocalDate,
  ): Map<LocalDate, List<CalendarEvent>> {
    val zone = ZoneId.systemDefault()
    val grouped = mutableMapOf<LocalDate, MutableList<CalendarEvent>>()
    for (event in events) {
      val eventStartDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
      val effectiveEndMillis = if (event.endMillis > event.startMillis) event.endMillis - 1 else event.startMillis
      val eventEndDate = Instant.ofEpochMilli(effectiveEndMillis).atZone(zone).toLocalDate()
      var cursor = maxOf(eventStartDate, startDate)
      val clampedEnd = minOf(eventEndDate, endDate)
      while (!cursor.isAfter(clampedEnd)) {
        grouped.getOrPut(cursor) { mutableListOf() }.add(event)
        cursor = cursor.plusDays(1)
      }
    }
    return grouped
  }

  fun onGoogleTasksTokenReceived(accessToken: String) {
    googleTasksAccessToken = accessToken
    googleTasksState.update {
      it.copy(
        isConnected = true,
        isSyncing = true,
        errorMessage = null,
        needsReauthorization = false,
      )
    }
    viewModelScope.launch {
      syncGoogleTasksInternal(accessToken)
    }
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

  private suspend fun syncGoogleTasksInternal(accessToken: String) {
    googleTasksRepository.fetchTasks(accessToken)
      .onSuccess { fetched ->
        googleTasksState.update {
          it.copy(
            isConnected = true,
            isSyncing = false,
            errorMessage = null,
            tasks = fetched,
          )
        }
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

  fun onPermissionsUpdated(calendarGranted: Boolean, contactsGranted: Boolean) {
    val previousContacts = internalState.value.hasContactsPermission
    if (contactsGranted && !previousContacts) {
      onInvalidateContactsCache()
    }
    internalState.update {
      it.copy(
        hasCalendarPermission = calendarGranted,
        hasContactsPermission = contactsGranted,
      )
    }
    refreshTrigger.update { it + 1 }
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
    val today = LocalDate.now()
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

  fun openQuickAdd(defaultForceTask: Boolean? = null) {
    internalState.update {
      it.copy(
        isQuickAddOpen = true,
        quickAddInput = "",
        quickAddForceTask = defaultForceTask,
      )
    }
  }

  fun closeQuickAdd() {
    internalState.update { it.copy(isQuickAddOpen = false, quickAddInput = "", quickAddForceTask = null) }
  }

  fun updateQuickAddInput(input: String) {
    internalState.update { it.copy(quickAddInput = input) }
  }

  fun setQuickAddForceTask(forceTask: Boolean?) {
    internalState.update { it.copy(quickAddForceTask = forceTask) }
  }

  fun saveQuickAddTask(onSaved: () -> Unit = {}) {
    val state = uiState.value
    val draft = state.quickAddDraft
    if (draft.title.isBlank()) return
    viewModelScope.launch {
      val token = googleTasksAccessToken
      if (token != null) {
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = draft.title,
          notes = "",
          dueDate = draft.date,
        )
        remoteResult.onSuccess { created ->
          googleTasksState.update { syncState ->
            syncState.copy(tasks = listOf(created) + syncState.tasks)
          }
          closeQuickAdd()
          onSaved()
          return@launch
        }
      }

      taskRepository.upsertTask(
        TaskItem(
          id = 0,
          title = draft.title,
          notes = "",
          dueDate = draft.date,
          dueTime = draft.startTime,
          isCompleted = false,
          listName = "My Tasks",
          createdAtMillis = System.currentTimeMillis(),
        )
      )
      closeQuickAdd()
      onSaved()
    }
  }

  fun openTaskEditor(task: TaskItem? = null) {
    val target = task ?: TaskItem(
      id = 0,
      title = "",
      notes = "",
      dueDate = internalState.value.selectedDate,
      dueTime = null,
      isCompleted = false,
      listName = "My Tasks",
      createdAtMillis = System.currentTimeMillis(),
    )
    internalState.update { it.copy(editingTask = target) }
  }

  fun closeTaskEditor() {
    internalState.update { it.copy(editingTask = null) }
  }

  fun saveTask(
    id: Long,
    title: String,
    notes: String,
    dueDate: LocalDate?,
    dueTime: LocalTime?,
    listName: String,
  ) {
    if (title.isBlank()) return
    viewModelScope.launch {
      val token = googleTasksAccessToken
      if (id == 0L && token != null) {
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = title.trim(),
          notes = notes.trim(),
          dueDate = dueDate,
        )
        if (remoteResult.isSuccess) {
          val created = remoteResult.getOrNull()
          if (created != null) {
            googleTasksState.update { syncState ->
              syncState.copy(tasks = listOf(created) + syncState.tasks)
            }
          }
          closeTaskEditor()
          return@launch
        }
      }

      val existingCompleted = uiState.value.tasks.firstOrNull { it.id == id }?.isCompleted ?: false
      taskRepository.upsertTask(
        TaskItem(
          id = id,
          title = title.trim(),
          notes = notes.trim(),
          dueDate = dueDate,
          dueTime = dueTime,
          isCompleted = existingCompleted,
          listName = listName.ifBlank { "My Tasks" },
          createdAtMillis = System.currentTimeMillis(),
        )
      )
      closeTaskEditor()
    }
  }

  fun toggleTaskCompleted(task: TaskItem) {
    viewModelScope.launch {
      val remoteTaskId = task.remoteTaskId
      val remoteListId = task.remoteListId
      val token = googleTasksAccessToken
      if (remoteTaskId != null && remoteListId != null && token != null) {
        val targetCompleted = !task.isCompleted
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.map { existing ->
              if (existing.remoteTaskId == remoteTaskId) {
                existing.copy(isCompleted = targetCompleted)
              } else {
                existing
              }
            }
          )
        }
        googleTasksRepository.setTaskCompleted(token, remoteListId, remoteTaskId, targetCompleted)
          .onFailure { error ->
            googleTasksState.update { syncState ->
              syncState.copy(
                errorMessage = error.message ?: "Failed to update task in Google Tasks.",
                tasks = syncState.tasks.map { existing ->
                  if (existing.remoteTaskId == remoteTaskId) {
                    existing.copy(isCompleted = task.isCompleted)
                  } else {
                    existing
                  }
                }
              )
            }
          }
      } else {
        taskRepository.setCompleted(task.id, !task.isCompleted)
      }
    }
  }

  fun deleteTask(taskId: Long) {
    viewModelScope.launch {
      taskRepository.deleteTask(taskId)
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
        val token = googleTasksAccessToken
        if (remoteTaskId == null || remoteListId == null || token == null) {
          googleTasksState.update {
            it.copy(errorMessage = "Google Tasks access is required to delete this task.")
          }
          return@launch
        }

        googleTasksState.update { syncState ->
          syncState.copy(tasks = syncState.tasks.filterNot { it.remoteTaskId == remoteTaskId })
        }
        googleTasksRepository.deleteTask(token, remoteListId, remoteTaskId)
          .onFailure { error ->
            googleTasksState.update { syncState ->
              syncState.copy(
                errorMessage = error.message ?: "Failed to delete task in Google Tasks.",
                tasks = if (syncState.tasks.any { it.remoteTaskId == remoteTaskId }) {
                  syncState.tasks
                } else {
                  syncState.tasks + task
                },
              )
            }
            return@launch
          }
      } else {
        taskRepository.deleteTask(task.id)
      }

      if ((internalState.value.inspectedItem as? InspectableItem.Task)?.task?.id == task.id) {
        internalState.update { it.copy(inspectedItem = null) }
      }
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

  fun dismissContactsPrompt() {
    viewModelScope.launch {
      preferencesRepository.dismissContactsPrompt()
    }
  }

  class Factory(
    private val calendarRepository: CalendarRepository,
    private val taskRepository: TaskRepository,
    private val googleTasksRepository: GoogleTasksRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val naturalLanguageParser: NaturalLanguageParser,
    private val smartActionExtractor: SmartActionExtractor,
    private val initialContactsPermission: Boolean,
    private val onInvalidateContactsCache: () -> Unit,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return AgendaViewModel(
        calendarRepository = calendarRepository,
        taskRepository = taskRepository,
        googleTasksRepository = googleTasksRepository,
        preferencesRepository = preferencesRepository,
        naturalLanguageParser = naturalLanguageParser,
        smartActionExtractor = smartActionExtractor,
        initialContactsPermission = initialContactsPermission,
        onInvalidateContactsCache = onInvalidateContactsCache,
      ) as T
    }
  }
}
