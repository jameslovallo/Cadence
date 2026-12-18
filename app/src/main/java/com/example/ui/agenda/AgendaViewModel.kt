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
import com.example.domain.model.updateDailyStreakDates
import com.example.domain.parser.SmartActionExtractor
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
  val creationMode: CreationMode? = null,
  val editingTask: TaskItem? = null,
  val editingEvent: CalendarEvent? = null,
  val eventEditError: String? = null,
  val isSavingEvent: Boolean = false,
  val isCreateTaskListOpen: Boolean = false,
  val isCreateCalendarOpen: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AgendaViewModel(
  private val calendarRepository: CalendarRepository,
  private val taskRepository: TaskRepository,
  private val googleTasksRepository: GoogleTasksRepository,
  private val preferencesRepository: UserPreferencesRepository,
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
    val creationMode: CreationMode? = null,
    val editingTask: TaskItem? = null,
    val editingEvent: CalendarEvent? = null,
    val eventEditError: String? = null,
    val isSavingEvent: Boolean = false,
    val isCreateTaskListOpen: Boolean = false,
    val isCreateCalendarOpen: Boolean = false,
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
  private var lastHandledRefreshTrigger = 0
  private var prepopulateJob: Job? = null
  private var lastPrepopulatedKey: Pair<LocalDate, Set<Long>>? = null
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

    val calendarNamesById = state.calendars.associate { it.id to it.displayName }
    val filteredEventsByDate = state.eventsByDate
      .mapValues { (_, list) ->
        list.map { event ->
          val freshName = calendarNamesById[event.calendarId]?.takeIf { it.isNotBlank() }
          if (freshName != null && freshName != event.calendarName) {
            event.copy(calendarName = freshName)
          } else {
            event
          }
        }.filter { event ->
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
        val freshName = calendarNamesById[inspected.event.calendarId]?.takeIf { it.isNotBlank() }
        val resolvedEvent = if (freshName != null && freshName != inspected.event.calendarName) {
          inspected.event.copy(calendarName = freshName)
        } else {
          inspected.event
        }
        if (shouldIgnoreCalendarEvent(resolvedEvent, prefs.eventFilters)) {
          null
        } else {
          InspectableItem.Event(resolvedEvent)
        }
      }
      else -> inspected
    }

    val availableTaskLists = buildAvailableTaskLists(
      remoteLists = gtState.lists,
      customLists = prefs.customTaskLists,
      defaultTaskListName = prefs.defaultTaskListName,
      preferredOrder = prefs.taskListOrder,
      allTasks = gtState.tasks + rawLocalTasks,
      isGoogleTasksConnected = gtState.isConnected,
    )
    latestTaskLists = availableTaskLists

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
      creationMode = state.creationMode,
      editingTask = state.editingTask,
      editingEvent = state.editingEvent,
      eventEditError = state.eventEditError,
      isSavingEvent = state.isSavingEvent,
      isCreateTaskListOpen = state.isCreateTaskListOpen,
      isCreateCalendarOpen = state.isCreateCalendarOpen,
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
      val hiddenIds = runCatching { preferencesRepository.preferences.first().hiddenCalendarIds }
        .getOrDefault(emptySet())
      val today = LocalDate.now()
      val initialMonth = internalState.value.visibleMonth
      val cacheStart = minOf(
        initialMonth.minusMonths(1).atDay(1),
        YearMonth.from(today).minusMonths(1).atDay(1),
      )
      val cacheEnd = maxOf(initialMonth.plusMonths(1).atEndOfMonth(), prepopulateHorizonEnd(today))
      val cachedCalendars = runCatching {
        calendarRepository.loadCachedCalendars(hiddenIds)
      }.getOrDefault(emptyList())
      val cachedEvents = runCatching {
        calendarRepository.loadCachedEvents(cacheStart, cacheEnd, hiddenIds)
      }.getOrDefault(emptyList())
      if (cachedCalendars.isNotEmpty() || cachedEvents.isNotEmpty()) {
        internalState.update { state ->
          val resolvedCalendars = state.calendars.ifEmpty { cachedCalendars }
          val namesById = resolvedCalendars.associate { it.id to it.displayName }
          val resolvedEvents = if (state.eventsByDate.isEmpty()) {
            groupEventsByDate(cachedEvents.withFreshCalendarNames(namesById), cacheStart, cacheEnd)
          } else {
            refreshEventsCalendarNames(state.eventsByDate, namesById)
          }
          state.copy(
            calendars = resolvedCalendars,
            eventsByDate = resolvedEvents,
          )
        }
      }
    }

    viewModelScope.launch {
      combine(
        internalState.map { Pair(it.visibleMonth, it.hasCalendarPermission) }.distinctUntilChanged(),
        preferencesRepository.preferences.map { it.hiddenCalendarIds }.distinctUntilChanged(),
        refreshTrigger,
      ) { (month, hasPerm), hiddenIds, trigger ->
        Triple(month, hasPerm, hiddenIds to trigger)
      }.collect { (month, hasPerm, hiddenAndTrigger) ->
        val (hiddenIds, trigger) = hiddenAndTrigger
        if (hasPerm) {
          val isExplicitRefresh = trigger != lastHandledRefreshTrigger
          lastHandledRefreshTrigger = trigger
          fetchCalendarData(month, hiddenIds, forcePrepopulate = isExplicitRefresh)
        } else {
          prepopulateJob?.cancel()
          loadCachedWindowForOffline(month, hiddenIds)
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

  private fun prepopulateHorizonEnd(today: LocalDate = LocalDate.now()): LocalDate =
    YearMonth.from(today).plusMonths(12).atEndOfMonth()

  private suspend fun loadCachedWindowForOffline(
    month: YearMonth,
    hiddenCalendarIds: Set<Long>,
  ) {
    val today = LocalDate.now()
    val cacheStart = minOf(
      month.minusMonths(1).atDay(1),
      YearMonth.from(today).minusMonths(1).atDay(1),
    )
    val cacheEnd = maxOf(month.plusMonths(1).atEndOfMonth(), prepopulateHorizonEnd(today))
    val cachedCalendars = runCatching {
      calendarRepository.loadCachedCalendars(hiddenCalendarIds)
    }.getOrDefault(emptyList())
    val cachedEvents = runCatching {
      calendarRepository.loadCachedEvents(cacheStart, cacheEnd, hiddenCalendarIds)
    }.getOrDefault(emptyList())
    val namesById = cachedCalendars.associate { it.id to it.displayName }
    internalState.update { state ->
      val calendars = if (cachedCalendars.isNotEmpty()) {
        cachedCalendars
      } else {
        state.calendars.map { it.copy(isVisible = it.id !in hiddenCalendarIds) }
      }
      val eventsByDate = if (cachedEvents.isNotEmpty()) {
        groupEventsByDate(cachedEvents.withFreshCalendarNames(namesById), cacheStart, cacheEnd)
      } else {
        state.eventsByDate
          .mapValues { (_, list) -> list.filterNot { it.calendarId in hiddenCalendarIds } }
          .filterValues { it.isNotEmpty() }
      }
      state.copy(
        calendars = calendars,
        eventsByDate = eventsByDate,
        isLoadingEvents = false,
      )
    }
  }

  private suspend fun fetchCalendarData(
    month: YearMonth,
    hiddenCalendarIds: Set<Long>,
    forcePrepopulate: Boolean = false,
  ) {
    internalState.update { it.copy(isLoadingEvents = true) }
    val today = LocalDate.now()
    val startDate = month.minusMonths(1).atDay(1)
    val endDate = month.plusMonths(1).atEndOfMonth()
    val prepopulateEnd = prepopulateHorizonEnd(today)
    val cacheStart = minOf(startDate, YearMonth.from(today).minusMonths(1).atDay(1))
    val cacheEnd = maxOf(endDate, prepopulateEnd)

    val cachedCalendars = runCatching {
      calendarRepository.loadCachedCalendars(hiddenCalendarIds)
    }.getOrDefault(emptyList())
    val cachedEvents = runCatching {
      calendarRepository.loadCachedEvents(cacheStart, cacheEnd, hiddenCalendarIds)
    }.getOrDefault(emptyList())
    if (cachedCalendars.isNotEmpty() || cachedEvents.isNotEmpty()) {
      internalState.update { state ->
        val activeCalendars = state.calendars.ifEmpty { cachedCalendars }
        val namesById = activeCalendars.associate { it.id to it.displayName }
        val mergedCached = if (state.eventsByDate.isEmpty()) {
          groupEventsByDate(cachedEvents.withFreshCalendarNames(namesById), cacheStart, cacheEnd)
        } else {
          val monthCached = cachedEvents.withFreshCalendarNames(namesById)
          mergeEventsByDateRange(
            existing = refreshEventsCalendarNames(state.eventsByDate, namesById),
            replacement = groupEventsByDate(monthCached, startDate, endDate),
            rangeStart = startDate,
            rangeEnd = endDate,
          )
        }
        state.copy(
          calendars = activeCalendars,
          eventsByDate = mergedCached,
        )
      }
    }

    try {
      val calendars = calendarRepository.loadCalendars(hiddenCalendarIds)
      val calendarNamesById = calendars.associate { it.id to it.displayName }
      val primaryEmail = calendars.firstOrNull { it.isPrimary }
        ?.googleCalendarId
        ?.takeIf { it.contains("@") }
      viewModelScope.launch {
        preferencesRepository.setGoogleCalendarAuthState(
          connected = true,
          accountEmail = primaryEmail,
        )
      }

      internalState.update { state ->
        state.copy(
          calendars = calendars,
          eventsByDate = refreshEventsCalendarNames(state.eventsByDate, calendarNamesById),
          inspectedItem = refreshInspectedEventCalendarName(state.inspectedItem, calendarNamesById),
        )
      }

      val events = calendarRepository.loadEvents(startDate, endDate, hiddenCalendarIds)
        .withFreshCalendarNames(calendarNamesById)
      runCatching { calendarRepository.cacheEvents(startDate, endDate, events) }
      val groupedWindow = groupEventsByDate(events, startDate, endDate)
      internalState.update { state ->
        val updatedEventsByDate = mergeEventsByDateRange(
          existing = refreshEventsCalendarNames(state.eventsByDate, calendarNamesById),
          replacement = groupedWindow,
          rangeStart = startDate,
          rangeEnd = endDate,
        )
        state.copy(
          calendars = calendars,
          eventsByDate = updatedEventsByDate,
          isLoadingEvents = false,
          calendarError = null,
          googleCalendarNeedsReauthorization = false,
          inspectedItem = refreshInspectedEventCalendarName(state.inspectedItem, calendarNamesById),
        )
      }

      scheduleAdvancePrepopulation(
        today = today,
        loadedWindowStart = startDate,
        loadedWindowEnd = endDate,
        prepopulateEnd = prepopulateEnd,
        hiddenCalendarIds = hiddenCalendarIds,
        calendarNamesById = calendarNamesById,
        force = forcePrepopulate,
      )
    } catch (error: Exception) {
      if (error is CancellationException) throw error
      val needsReauthorization = error is GoogleCalendarAuthorizationException
      if (needsReauthorization) {
        prepopulateJob?.cancel()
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

  private fun scheduleAdvancePrepopulation(
    today: LocalDate,
    loadedWindowStart: LocalDate,
    loadedWindowEnd: LocalDate,
    prepopulateEnd: LocalDate,
    hiddenCalendarIds: Set<Long>,
    calendarNamesById: Map<Long, String>,
    force: Boolean,
  ) {
    val prepopulateKey = prepopulateEnd to hiddenCalendarIds
    if (!force && lastPrepopulatedKey == prepopulateKey) return
    val ranges = buildList {
      val todayMonthStart = YearMonth.from(today).atDay(1)
      if (todayMonthStart.isBefore(loadedWindowStart)) {
        add(todayMonthStart to loadedWindowStart.minusDays(1))
      }
      var cursorStart = loadedWindowEnd.plusDays(1)
      while (!cursorStart.isAfter(prepopulateEnd)) {
        val chunkEnd = minOf(
          YearMonth.from(cursorStart).plusMonths(3).atEndOfMonth(),
          prepopulateEnd,
        )
        add(cursorStart to chunkEnd)
        cursorStart = chunkEnd.plusDays(1)
      }
    }
    if (ranges.isEmpty()) {
      lastPrepopulatedKey = prepopulateKey
      return
    }
    prepopulateJob?.cancel()
    prepopulateJob = viewModelScope.launch {
      try {
        for ((rangeStart, rangeEnd) in ranges) {
          val chunkEvents = calendarRepository.loadEvents(rangeStart, rangeEnd, hiddenCalendarIds)
            .withFreshCalendarNames(calendarNamesById)
          runCatching { calendarRepository.cacheEvents(rangeStart, rangeEnd, chunkEvents) }
          val groupedChunk = groupEventsByDate(chunkEvents, rangeStart, rangeEnd)
          internalState.update { state ->
            val currentNamesById = state.calendars.associate { it.id to it.displayName }
              .ifEmpty { calendarNamesById }
            state.copy(
              eventsByDate = mergeEventsByDateRange(
                existing = refreshEventsCalendarNames(state.eventsByDate, currentNamesById),
                replacement = groupedChunk,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
              ),
            )
          }
        }
        lastPrepopulatedKey = prepopulateKey
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        if (error is GoogleCalendarAuthorizationException) {
          googleCalendarAccessToken = null
          calendarRepository.setAccessToken(null)
          internalState.update {
            it.copy(
              hasCalendarPermission = false,
              calendarError = error.message,
              googleCalendarNeedsReauthorization = true,
            )
          }
        }
      }
    }
  }

  private fun List<CalendarEvent>.withFreshCalendarNames(
    calendarNamesById: Map<Long, String>,
  ): List<CalendarEvent> = map { event ->
    val freshName = calendarNamesById[event.calendarId]?.takeIf { it.isNotBlank() }
    if (freshName != null && freshName != event.calendarName) {
      event.copy(calendarName = freshName)
    } else {
      event
    }
  }

  private fun refreshEventsCalendarNames(
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    calendarNamesById: Map<Long, String>,
  ): Map<LocalDate, List<CalendarEvent>> {
    if (calendarNamesById.isEmpty() || eventsByDate.isEmpty()) return eventsByDate
    return eventsByDate.mapValues { (_, list) -> list.withFreshCalendarNames(calendarNamesById) }
  }

  private fun refreshInspectedEventCalendarName(
    inspectedItem: InspectableItem?,
    calendarNamesById: Map<Long, String>,
  ): InspectableItem? = when (inspectedItem) {
    is InspectableItem.Event -> {
      val refreshedName = calendarNamesById[inspectedItem.event.calendarId]?.takeIf { it.isNotBlank() }
      if (refreshedName != null && refreshedName != inspectedItem.event.calendarName) {
        InspectableItem.Event(inspectedItem.event.copy(calendarName = refreshedName))
      } else {
        inspectedItem
      }
    }
    else -> inspectedItem
  }

  private fun mergeEventsByDateRange(
    existing: Map<LocalDate, List<CalendarEvent>>,
    replacement: Map<LocalDate, List<CalendarEvent>>,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
  ): Map<LocalDate, List<CalendarEvent>> {
    val merged = LinkedHashMap<LocalDate, List<CalendarEvent>>()
    for ((date, list) in existing) {
      if (date.isBefore(rangeStart) || date.isAfter(rangeEnd)) {
        merged[date] = list
      }
    }
    for ((date, list) in replacement) {
      if (list.isNotEmpty()) {
        merged[date] = list
      }
    }
    return merged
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
    defaultTaskListName: String,
    preferredOrder: List<String>,
    allTasks: List<TaskItem>,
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
      val cleanDefaultName = defaultTaskListName.trim().ifBlank { "My Tasks" }
      if (seenNames.add(cleanDefaultName.lowercase())) {
        combined.add(TaskListInfo(name = cleanDefaultName, isGoogleList = false))
      }
    }
    for (custom in customLists) {
      val cleanName = custom.trim()
      if (cleanName.isNotEmpty() && seenNames.add(cleanName.lowercase())) {
        combined.add(TaskListInfo(name = cleanName, isGoogleList = false))
      }
    }
    for (task in allTasks) {
      val cleanName = task.listName.trim().ifBlank { "My Tasks" }
      if (seenNames.add(cleanName.lowercase())) {
        combined.add(TaskListInfo(id = task.remoteListId, name = cleanName, isGoogleList = task.remoteListId != null))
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
      createdAtMillis = System.currentTimeMillis(),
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

  fun rescheduleTask(task: TaskItem, targetDate: LocalDate?) {
    if (task.isSubtask || task.dueDate == targetDate) return
    val newDueTime = if (targetDate == null) null else task.dueTime
    val cleanUserNotes = TaskNotesCodec.parse(task.notes).userNotes
    val metadata = TaskNotesMetadata(
      dueTime = newDueTime,
      recurrenceRule = task.recurrenceRule,
      lastCompletedDate = task.lastCompletedDate,
      lastFailedDate = task.lastFailedDate,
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
        lastFailedDate = existing?.lastFailedDate,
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
                if (existing.remoteListId == remoteListId && existing.remoteTaskId == remoteTaskId) {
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
        if (remoteTaskId == null || remoteListId == null || token == null) {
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
        val deleteResult = googleTasksRepository.deleteTask(token, remoteListId, remoteTaskId)
        if (deleteResult.isFailure) {
          val error = deleteResult.exceptionOrNull()
          googleTasksState.update { syncState ->
            syncState.copy(
              errorMessage = error?.message ?: "Failed to delete task in Google Tasks.",
              tasks = syncState.tasks + removedTasks.filterNot { removed ->
                syncState.tasks.any { existingTask ->
                  existingTask.remoteListId == removed.remoteListId &&
                    existingTask.remoteTaskId == removed.remoteTaskId
                }
              },
            )
          }
        } else {
          removedTasks.forEach { removed ->
            removed.remoteTaskId?.let { removedTaskId ->
              taskRepository.saveGoogleTaskDueTime(remoteListId, removedTaskId, null)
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
        val deleteResult = googleTasksRepository.deleteTask(token, remoteListId, remoteTaskId)
        if (deleteResult.isFailure) {
          val error = deleteResult.exceptionOrNull()
          googleTasksState.update { syncState ->
            syncState.copy(
              errorMessage = error?.message ?: "Failed to delete task in Google Tasks.",
              tasks = syncState.tasks + removedTasks.filterNot { removed ->
                syncState.tasks.any { existingTask ->
                  existingTask.remoteListId == removed.remoteListId &&
                    existingTask.remoteTaskId == removed.remoteTaskId
                }
              },
            )
          }
          return@launch
        }
        removedTasks.forEach { removed ->
          removed.remoteTaskId?.let { removedTaskId ->
            taskRepository.saveGoogleTaskDueTime(remoteListId, removedTaskId, null)
          }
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
      ) as T
    }
  }
}
