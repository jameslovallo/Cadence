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
import com.example.domain.model.TaskListInfo
import com.example.domain.model.shouldIgnoreCalendarEvent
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
  SETTINGS,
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
  val taskLists: List<TaskListInfo> = listOf(TaskListInfo(name = "My Tasks")),
  val eventsByDate: Map<LocalDate, List<CalendarEvent>> = emptyMap(),
  val tasks: List<TaskItem> = emptyList(),
  val preferences: UserPreferences = UserPreferences(),
  val isLoadingEvents: Boolean = false,
  val inspectedItem: InspectableItem? = null,
  val isQuickAddOpen: Boolean = false,
  val quickAddInput: String = "",
  val quickAddForceTask: Boolean? = null,
  val quickAddSelectedCalendarId: Long? = null,
  val quickAddSelectedTaskList: TaskListInfo? = null,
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
    val quickAddManualCalendarId: Long? = null,
    val quickAddManualTaskList: TaskListInfo? = null,
    val editingTask: TaskItem? = null,
  )

  private data class GoogleTasksSyncState(
    val isConnected: Boolean = false,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val needsReauthorization: Boolean = false,
    val tasks: List<TaskItem> = emptyList(),
    val lists: List<TaskListInfo> = emptyList(),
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
  @Volatile private var latestTaskLists: List<TaskListInfo> = listOf(TaskListInfo(name = "My Tasks"))

  val uiState: StateFlow<AgendaUiState> = combine(
    internalState,
    taskRepository.observeTasks(),
    googleTasksState,
    preferencesRepository.preferences,
    taskRepository.observeGoogleTaskDueTimes(),
  ) { state, rawLocalTasks, gtState, prefs, googleTaskDueTimes ->
    val query = state.searchQuery.trim().lowercase()
    val mergedTasks = (gtState.tasks + rawLocalTasks)
      .map { task ->
        val persistedDueTime = if (task.dueTime == null) {
          val remoteListId = task.remoteListId
          val remoteTaskId = task.remoteTaskId
          if (remoteListId != null && remoteTaskId != null) {
            googleTaskDueTimes[remoteListId to remoteTaskId]
          } else {
            null
          }
        } else {
          null
        }
        val scheduledTask = if (persistedDueTime != null) task.copy(dueTime = persistedDueTime) else task
        if (state.hasContactsPermission) {
          scheduledTask.copy(smartActions = smartActionExtractor.extractForTask(scheduledTask.title, scheduledTask.notes))
        } else {
          scheduledTask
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

    val filteredEventsByDate = state.eventsByDate
      .mapValues { (_, list) ->
        list.filter { event ->
          !shouldIgnoreCalendarEvent(event, prefs.eventFilters) &&
            (query.isEmpty() ||
              event.title.lowercase().contains(query) ||
              event.location.lowercase().contains(query) ||
              event.description.lowercase().contains(query))
        }
      }
      .filterValues { it.isNotEmpty() }

    val visibleInspectedItem = when (val inspected = state.inspectedItem) {
      is InspectableItem.Event -> {
        if (shouldIgnoreCalendarEvent(inspected.event, prefs.eventFilters)) null else inspected
      }
      else -> inspected
    }

    val availableTaskLists = buildAvailableTaskLists(
      remoteLists = gtState.lists,
      localTasks = rawLocalTasks,
      isGoogleTasksConnected = gtState.isConnected,
    )
    latestTaskLists = availableTaskLists

    val rawDraft = naturalLanguageParser.parse(
      input = state.quickAddInput,
      referenceDate = state.selectedDate,
      forceIsTask = state.quickAddForceTask,
      availableCalendars = state.calendars,
      availableTaskLists = availableTaskLists,
    )

    val resolvedCalendar = state.calendars.firstOrNull { it.id == state.quickAddManualCalendarId }
      ?: state.calendars.firstOrNull { it.id == rawDraft.calendarId }
      ?: state.calendars.firstOrNull { it.isVisible }
      ?: state.calendars.firstOrNull()

    val resolvedTaskList = state.quickAddManualTaskList
      ?: rawDraft.taskListName?.let { parsedName ->
        availableTaskLists.firstOrNull { it.id != null && it.id == rawDraft.taskListId }
          ?: availableTaskLists.firstOrNull { it.name.equals(parsedName, ignoreCase = true) }
          ?: TaskListInfo(id = rawDraft.taskListId, name = parsedName, isGoogleList = false)
      }
      ?: availableTaskLists.firstOrNull { it.name.equals("My Tasks", ignoreCase = true) }
      ?: availableTaskLists.firstOrNull()
      ?: TaskListInfo(name = "My Tasks")

    val draft = rawDraft.copy(
      calendarId = resolvedCalendar?.id ?: rawDraft.calendarId,
      calendarName = resolvedCalendar?.displayName ?: rawDraft.calendarName,
      taskListId = resolvedTaskList.id ?: rawDraft.taskListId,
      taskListName = resolvedTaskList.name,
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
      taskLists = availableTaskLists,
      eventsByDate = filteredEventsByDate,
      tasks = mergedTasks,
      preferences = prefs,
      isLoadingEvents = state.isLoadingEvents,
      inspectedItem = visibleInspectedItem,
      isQuickAddOpen = state.isQuickAddOpen,
      quickAddInput = state.quickAddInput,
      quickAddForceTask = state.quickAddForceTask,
      quickAddSelectedCalendarId = resolvedCalendar?.id,
      quickAddSelectedTaskList = resolvedTaskList,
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
    googleTasksRepository.fetchTasksAndLists(accessToken)
      .onSuccess { fetched ->
        googleTasksState.update {
          it.copy(
            isConnected = true,
            isSyncing = false,
            errorMessage = null,
            tasks = fetched.tasks,
            lists = fetched.lists,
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

  private fun buildAvailableTaskLists(
    remoteLists: List<TaskListInfo>,
    localTasks: List<TaskItem>,
    isGoogleTasksConnected: Boolean,
  ): List<TaskListInfo> {
    val combined = mutableListOf<TaskListInfo>()
    val seenNames = mutableSetOf<String>()
    for (remote in remoteLists) {
      val cleanName = remote.name.trim()
      if (cleanName.isNotEmpty() && seenNames.add(cleanName.lowercase())) {
        combined.add(remote.copy(name = cleanName))
      }
    }
    if (!isGoogleTasksConnected || combined.isEmpty()) {
      if (seenNames.add("my tasks")) {
        combined.add(TaskListInfo(name = "My Tasks", isGoogleList = false))
      }
    }
    for (task in localTasks) {
      val cleanName = task.listName.trim().ifBlank { "My Tasks" }
      if (seenNames.add(cleanName.lowercase())) {
        combined.add(TaskListInfo(name = cleanName, isGoogleList = false))
      }
    }
    return combined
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
        quickAddManualCalendarId = null,
        quickAddManualTaskList = null,
      )
    }
  }

  fun closeQuickAdd() {
    internalState.update {
      it.copy(
        isQuickAddOpen = false,
        quickAddInput = "",
        quickAddForceTask = null,
        quickAddManualCalendarId = null,
        quickAddManualTaskList = null,
      )
    }
  }

  fun updateQuickAddInput(input: String) {
    val state = internalState.value
    val availableLists = latestTaskLists
    val prevDraft = naturalLanguageParser.parse(
      input = state.quickAddInput,
      referenceDate = state.selectedDate,
      forceIsTask = state.quickAddForceTask,
      availableCalendars = state.calendars,
      availableTaskLists = availableLists,
    )
    val nextDraft = naturalLanguageParser.parse(
      input = input,
      referenceDate = state.selectedDate,
      forceIsTask = state.quickAddForceTask,
      availableCalendars = state.calendars,
      availableTaskLists = availableLists,
    )
    val calendarChangedInNl = (nextDraft.calendarId != null && nextDraft.calendarId != prevDraft.calendarId) ||
      (nextDraft.calendarName != null && nextDraft.calendarName != prevDraft.calendarName)
    val listChangedInNl = nextDraft.taskListName != null && nextDraft.taskListName != prevDraft.taskListName

    internalState.update {
      it.copy(
        quickAddInput = input,
        quickAddManualCalendarId = if (calendarChangedInNl) null else it.quickAddManualCalendarId,
        quickAddManualTaskList = if (listChangedInNl) null else it.quickAddManualTaskList,
      )
    }
  }

  fun setQuickAddForceTask(forceTask: Boolean?) {
    internalState.update { it.copy(quickAddForceTask = forceTask) }
  }

  fun selectQuickAddCalendar(calendarId: Long) {
    internalState.update { it.copy(quickAddManualCalendarId = calendarId) }
  }

  fun selectQuickAddTaskList(taskList: TaskListInfo) {
    internalState.update { it.copy(quickAddManualTaskList = taskList) }
  }

  fun saveQuickAddTask(onSaved: () -> Unit = {}) {
    val state = uiState.value
    val draft = state.quickAddDraft
    if (draft.title.isBlank()) return
    val targetList = state.quickAddSelectedTaskList
      ?: draft.taskListName?.let { TaskListInfo(id = draft.taskListId, name = it) }
      ?: TaskListInfo(name = "My Tasks")
    viewModelScope.launch {
      val token = googleTasksAccessToken
      if (token != null && (targetList.isGoogleList || googleTasksState.value.isConnected)) {
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = draft.title,
          notes = "",
          dueDate = draft.date,
          listId = targetList.id ?: "@default",
          listName = targetList.name,
        )
        remoteResult.onSuccess { created ->
          val createdWithMeta = created.copy(
            dueTime = draft.startTime ?: created.dueTime,
            recurrenceRule = draft.recurrenceRule ?: created.recurrenceRule,
          )
          persistGoogleTaskDueTime(createdWithMeta)
          googleTasksState.update { syncState ->
            syncState.copy(tasks = listOf(createdWithMeta) + syncState.tasks)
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
          listName = targetList.name.ifBlank { "My Tasks" },
          createdAtMillis = System.currentTimeMillis(),
          recurrenceRule = draft.recurrenceRule,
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
    recurrenceRule: String? = null,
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
          listName = listName.ifBlank { "Google Tasks" },
        )
        if (remoteResult.isSuccess) {
          val created = remoteResult.getOrNull()
          if (created != null) {
            val withMeta = created.copy(dueTime = dueTime, recurrenceRule = recurrenceRule)
            persistGoogleTaskDueTime(withMeta)
            googleTasksState.update { syncState ->
              syncState.copy(tasks = listOf(withMeta) + syncState.tasks)
            }
          }
          closeTaskEditor()
          return@launch
        }
      }

      val existing = uiState.value.tasks.firstOrNull { it.id == id }
      if (existing?.isGoogleTask == true) {
        val scheduledTask = existing.copy(dueTime = dueTime)
        persistGoogleTaskDueTime(scheduledTask)
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.map { current ->
              if (current.remoteListId == scheduledTask.remoteListId &&
                current.remoteTaskId == scheduledTask.remoteTaskId
              ) {
                scheduledTask
              } else {
                current
              }
            }
          )
        }
        internalState.update { state ->
          val inspectedItem = state.inspectedItem
          if (inspectedItem is InspectableItem.Task && inspectedItem.task.id == id) {
            state.copy(inspectedItem = InspectableItem.Task(scheduledTask))
          } else {
            state
          }
        }
        closeTaskEditor()
        return@launch
      }

      taskRepository.upsertTask(
        TaskItem(
          id = id,
          title = title.trim(),
          notes = notes.trim(),
          dueDate = dueDate,
          dueTime = dueTime,
          isCompleted = existing?.isCompleted ?: false,
          listName = listName.ifBlank { "My Tasks" },
          createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
          parentTaskId = existing?.parentTaskId ?: internalState.value.editingTask?.parentTaskId,
          recurrenceRule = recurrenceRule,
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
    val cleanSubtasks = subtaskTitles.map { it.trim() }.filter { it.isNotEmpty() }
    if (cleanTitle.isEmpty()) return
    viewModelScope.launch {
      val token = googleTasksAccessToken
      if (token != null) {
        val remoteParentResult = googleTasksRepository.createTask(
          accessToken = token,
          title = cleanTitle,
          notes = notes.trim(),
          dueDate = dueDate,
          listName = listName.ifBlank { "Google Tasks" },
        )
        val remoteParent = remoteParentResult.getOrNull()
        if (remoteParent != null) {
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
      }

      val resolvedList = listName.ifBlank { "My Tasks" }
      val now = System.currentTimeMillis()
      val parentId = taskRepository.upsertTask(
        TaskItem(
          id = 0,
          title = cleanTitle,
          notes = notes.trim(),
          dueDate = dueDate,
          dueTime = dueTime,
          isCompleted = false,
          listName = resolvedList,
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
            listName = resolvedList,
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
      if (parentTask.isGoogleTask && parentTask.remoteTaskId != null && token != null) {
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = cleanTitle,
          notes = "",
          dueDate = null,
          listId = parentTask.remoteListId ?: "@default",
          parentTaskId = parentTask.remoteTaskId,
        )
        remoteResult.onSuccess { created ->
          googleTasksState.update { syncState ->
            syncState.copy(tasks = syncState.tasks + created)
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
            createdAtMillis = System.currentTimeMillis(),
            parentTaskId = parentTask.id,
          )
        )
      }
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

  private suspend fun persistGoogleTaskDueTime(task: TaskItem) {
    val remoteListId = task.remoteListId ?: return
    val remoteTaskId = task.remoteTaskId ?: return
    taskRepository.saveGoogleTaskDueTime(remoteListId, remoteTaskId, task.dueTime)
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
