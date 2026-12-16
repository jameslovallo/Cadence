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
import com.example.domain.model.NaturalLanguageDraft
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.TaskNotesCodec
import com.example.domain.model.TaskNotesMetadata
import com.example.domain.model.isDailyRecurrence
import com.example.domain.model.shouldIgnoreCalendarEvent
import com.example.domain.model.updateDailyStreakDates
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
  val calendarError: String? = null,
  val googleCalendarNeedsReauthorization: Boolean = false,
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
  val editingEvent: CalendarEvent? = null,
  val eventEditError: String? = null,
  val isSavingEvent: Boolean = false,
  val isCreateTaskListOpen: Boolean = false,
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
    val calendarError: String? = null,
    val googleCalendarNeedsReauthorization: Boolean = false,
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
    val editingEvent: CalendarEvent? = null,
    val eventEditError: String? = null,
    val isSavingEvent: Boolean = false,
    val isCreateTaskListOpen: Boolean = false,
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
  private var googleTasksDataVersion = 0
  private var googleTasksAccessToken: String? = null
  private var googleCalendarAccessToken: String? = null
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
      .map { rawTask ->
        val parsed = TaskNotesCodec.parse(rawTask.notes)
        val persistedDueTime = if (rawTask.dueTime == null && parsed.metadata.dueTime == null) {
          val remoteListId = rawTask.remoteListId
          val remoteTaskId = rawTask.remoteTaskId
          if (remoteListId != null && remoteTaskId != null) {
            googleTaskDueTimes[remoteListId to remoteTaskId]
          } else {
            null
          }
        } else {
          null
        }
        val cleanTask = rawTask.copy(
          notes = parsed.userNotes,
          dueTime = rawTask.dueTime ?: parsed.metadata.dueTime ?: persistedDueTime,
          recurrenceRule = rawTask.recurrenceRule ?: parsed.metadata.recurrenceRule,
          lastCompletedDate = rawTask.lastCompletedDate ?: parsed.metadata.lastCompletedDate,
          lastFailedDate = rawTask.lastFailedDate ?: parsed.metadata.lastFailedDate,
        )
        if (state.hasContactsPermission) {
          cleanTask.copy(smartActions = smartActionExtractor.extractForTask(cleanTask.title, cleanTask.notes))
        } else {
          cleanTask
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
          .thenBy { it.dueTime ?: LocalTime.MAX }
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
      customLists = prefs.customTaskLists,
      preferredOrder = prefs.taskListOrder,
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
      calendarError = state.calendarError,
      googleCalendarNeedsReauthorization = state.googleCalendarNeedsReauthorization,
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
      editingEvent = state.editingEvent,
      eventEditError = state.eventEditError,
      isSavingEvent = state.isSavingEvent,
      isCreateTaskListOpen = state.isCreateTaskListOpen,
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
      val cacheVersion = googleTasksDataVersion
      val cached = runCatching { googleTasksRepository.loadCachedTasksAndLists() }.getOrNull()
      if (cached != null && cacheVersion == googleTasksDataVersion) {
        googleTasksState.update {
          it.copy(tasks = cached.tasks, lists = cached.lists)
        }
      }
    }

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
    try {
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
          calendarError = null,
          googleCalendarNeedsReauthorization = false,
          inspectedItem = updatedInspected,
        )
      }
    } catch (error: Exception) {
      val needsReauthorization = error is GoogleCalendarAuthorizationException
      if (needsReauthorization) {
        googleCalendarAccessToken = null
        calendarRepository.setAccessToken(null)
      }
      internalState.update {
        it.copy(
          hasCalendarPermission = it.hasCalendarPermission && !needsReauthorization,
          isLoadingEvents = false,
          calendarError = error.message ?: "Unable to load Google Calendar data.",
          googleCalendarNeedsReauthorization = needsReauthorization,
        )
      }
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

  fun onGoogleCalendarTokenReceived(accessToken: String) {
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

  private suspend fun syncGoogleTasksInternal(accessToken: String) {
    googleTasksRepository.fetchTasksAndLists(accessToken)
      .onSuccess { fetched ->
        googleTasksDataVersion += 1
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
    customLists: List<String>,
    preferredOrder: List<String>,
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
    for (custom in customLists) {
      val cleanName = custom.trim()
      if (cleanName.isNotEmpty() && seenNames.add(cleanName.lowercase())) {
        combined.add(TaskListInfo(name = cleanName, isGoogleList = false))
      }
    }
    for (task in localTasks) {
      val cleanName = task.listName.trim().ifBlank { "My Tasks" }
      if (seenNames.add(cleanName.lowercase())) {
        combined.add(TaskListInfo(name = cleanName, isGoogleList = false))
      }
    }
    if (preferredOrder.isEmpty()) return combined
    val rankByKey = preferredOrder.withIndex().associate { (index, key) -> key.trim().lowercase() to index }
    return combined.withIndex().sortedWith(
      compareBy<IndexedValue<TaskListInfo>> { rankByKey[it.value.stableKey] ?: Int.MAX_VALUE }
        .thenBy { it.index }
    ).map { it.value }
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
      val metadata = TaskNotesMetadata(
        dueTime = draft.startTime,
        recurrenceRule = draft.recurrenceRule,
      )
      val composedNotes = TaskNotesCodec.compose("", metadata)
      if (token != null && (targetList.isGoogleList || googleTasksState.value.isConnected)) {
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = draft.title,
          notes = composedNotes,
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
      listName = latestTaskLists.firstOrNull()?.name ?: "My Tasks",
      createdAtMillis = System.currentTimeMillis(),
      remoteListId = latestTaskLists.firstOrNull()?.id,
    )
    internalState.update { it.copy(editingTask = target) }
  }

  fun openNewTaskInList(taskList: TaskListInfo) {
    internalState.update {
      it.copy(
        editingTask = TaskItem(
          id = 0,
          title = "",
          notes = "",
          dueDate = null,
          dueTime = null,
          isCompleted = false,
          listName = taskList.name.ifBlank { "My Tasks" },
          createdAtMillis = System.currentTimeMillis(),
          remoteListId = taskList.id,
        )
      )
    }
  }

  fun closeTaskEditor() {
    internalState.update { it.copy(editingTask = null) }
  }

  fun openEventEditor(event: CalendarEvent) {
    internalState.update {
      it.copy(
        editingTask = null,
        editingEvent = event,
        eventEditError = null,
        isSavingEvent = false,
      )
    }
  }

  fun closeEventEditor() {
    internalState.update {
      it.copy(editingEvent = null, eventEditError = null, isSavingEvent = false)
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
      val resolvedListId = existing?.remoteListId
        ?: internalState.value.editingTask?.remoteListId
        ?: targetList?.id
        ?: "@default"
      val metadata = TaskNotesMetadata(
        dueTime = dueTime,
        recurrenceRule = recurrenceRule,
        lastCompletedDate = existing?.lastCompletedDate,
        lastFailedDate = existing?.lastFailedDate,
      )
      val composedNotes = TaskNotesCodec.compose(cleanUserNotes, metadata)

      if (existing != null && existing.isGoogleTask && existing.remoteTaskId != null && token != null) {
        val optimistic = existing.copy(
          title = cleanTitle,
          notes = cleanUserNotes,
          dueDate = dueDate,
          dueTime = dueTime,
          listName = resolvedListName,
          recurrenceRule = recurrenceRule,
          smartActions = smartActionExtractor.extractForTask(cleanTitle, cleanUserNotes),
        )
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.map { if (it.remoteTaskId == existing.remoteTaskId) optimistic else it }
          )
        }
        persistGoogleTaskDueTime(optimistic)
        googleTasksRepository.updateTask(
          accessToken = token,
          listId = resolvedListId,
          taskId = existing.remoteTaskId,
          title = cleanTitle,
          notes = composedNotes,
          dueDate = dueDate,
          isCompleted = existing.isCompleted,
          listName = resolvedListName,
        ).onFailure { error ->
          googleTasksState.update { syncState ->
            syncState.copy(errorMessage = error.message ?: "Failed to update task in Google Tasks.")
          }
        }
        closeTaskEditor()
        return@launch
      }

      if (id == 0L && token != null && (targetList?.isGoogleList == true || googleTasksState.value.isConnected)) {
        val remoteResult = googleTasksRepository.createTask(
          accessToken = token,
          title = cleanTitle,
          notes = composedNotes,
          dueDate = dueDate,
          listId = resolvedListId,
          listName = resolvedListName,
        )
        if (remoteResult.isSuccess) {
          val created = remoteResult.getOrNull()
          if (created != null) {
            val withMeta = created.copy(
              dueTime = dueTime,
              recurrenceRule = recurrenceRule,
            )
            persistGoogleTaskDueTime(withMeta)
            googleTasksState.update { syncState ->
              syncState.copy(tasks = listOf(withMeta) + syncState.tasks)
            }
          }
          closeTaskEditor()
          return@launch
        }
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
          createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
          parentTaskId = existing?.parentTaskId ?: internalState.value.editingTask?.parentTaskId,
          recurrenceRule = recurrenceRule,
          lastCompletedDate = existing?.lastCompletedDate,
          lastFailedDate = existing?.lastFailedDate,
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
      val resolvedListId = internalState.value.editingTask?.remoteListId ?: targetList?.id ?: "@default"
      val composedNotes = TaskNotesCodec.compose(
        cleanUserNotes,
        TaskNotesMetadata(dueTime = dueTime, recurrenceRule = recurrenceRule),
      )

      if (token != null && (targetList?.isGoogleList == true || googleTasksState.value.isConnected)) {
        val remoteParentResult = googleTasksRepository.createTask(
          accessToken = token,
          title = cleanTitle,
          notes = composedNotes,
          dueDate = dueDate,
          listId = resolvedListId,
          listName = resolvedListName,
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

      val now = System.currentTimeMillis()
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
      if (parentTask.isGoogleTask && parentTask.remoteTaskId != null && token != null) {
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
      val today = LocalDate.now()
      val targetCompleted = !task.isCompleted
      val (nextLastCompleted, nextLastFailed) = updateDailyStreakDates(
        recurrenceRule = task.recurrenceRule,
        previousLastCompleted = task.lastCompletedDate,
        previousLastFailed = task.lastFailedDate,
        targetCompleted = targetCompleted,
        today = today,
      )
      val remoteTaskId = task.remoteTaskId
      val remoteListId = task.remoteListId
      val token = googleTasksAccessToken
      if (remoteTaskId != null && remoteListId != null && token != null) {
        googleTasksState.update { syncState ->
          syncState.copy(
            tasks = syncState.tasks.map { existing ->
              if (existing.remoteTaskId == remoteTaskId) {
                existing.copy(
                  isCompleted = targetCompleted,
                  lastCompletedDate = nextLastCompleted,
                  lastFailedDate = nextLastFailed,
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
            lastFailedDate = nextLastFailed,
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
                if (existing.remoteTaskId == remoteTaskId) {
                  existing.copy(
                    isCompleted = task.isCompleted,
                    lastCompletedDate = task.lastCompletedDate,
                    lastFailedDate = task.lastFailedDate,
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
              lastFailedDate = nextLastFailed,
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

  fun deleteTask(taskId: Long) {
    viewModelScope.launch {
      val existing = uiState.value.tasks.firstOrNull { it.id == taskId }
        ?: internalState.value.editingTask?.takeIf { it.id == taskId }
      if (existing != null && existing.isGoogleTask) {
        val remoteTaskId = existing.remoteTaskId
        val remoteListId = existing.remoteListId
        val token = googleTasksAccessToken
        if (remoteTaskId != null && remoteListId != null && token != null) {
          googleTasksState.update { syncState ->
            syncState.copy(tasks = syncState.tasks.filterNot { it.remoteTaskId == remoteTaskId })
          }
          googleTasksRepository.deleteTask(token, remoteListId, remoteTaskId)
            .onFailure { error ->
              googleTasksState.update { syncState ->
                syncState.copy(
                  errorMessage = error.message ?: "Failed to delete task in Google Tasks.",
                  tasks = syncState.tasks + existing,
                )
              }
            }
        }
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
