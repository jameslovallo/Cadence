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
open class AgendaViewModelBase(
  protected val calendarRepository: CalendarRepository,
  protected val taskRepository: TaskRepository,
  protected val googleTasksRepository: GoogleTasksRepository,
  protected val preferencesRepository: UserPreferencesRepository,
  protected val smartActionExtractor: SmartActionExtractor,
  protected val initialContactsPermission: Boolean,
  protected val onInvalidateContactsCache: () -> Unit = {},
  protected val appClock: AppClock = SystemAppClock,
) : ViewModel() {

  protected data class InternalState(
    val currentSection: AppSection = AppSection.AGENDA,
    val selectedDate: LocalDate,
    val visibleMonth: YearMonth,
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
  protected data class GoogleTasksSyncState(
    val isConnected: Boolean = false,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val needsReauthorization: Boolean = false,
    val tasks: List<TaskItem> = emptyList(),
    val lists: List<TaskListInfo> = emptyList(),
  )
  protected val internalState = MutableStateFlow(
    InternalState(
      selectedDate = appClock.today(),
      visibleMonth = YearMonth.from(appClock.today()),
      hasCalendarPermission = calendarRepository.hasCalendarPermission(),
      hasContactsPermission = initialContactsPermission,
    )
  )
  protected val googleTasksState = MutableStateFlow(GoogleTasksSyncState())
  protected var googleTasksDataVersion = 0
  protected var googleTasksAccessToken: String? = null
  protected var googleCalendarAccessToken: String? = null
  protected val refreshTrigger = MutableStateFlow(0)
  protected var lastHandledRefreshTrigger = 0
  protected var prepopulateJob: Job? = null
  protected var lastPrepopulatedKey: Pair<LocalDate, Set<Long>>? = null
  @Volatile protected var latestTaskLists: List<TaskListInfo> = listOf(TaskListInfo(name = "My Tasks"))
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
          streakCount = rawTask.streakCount.takeIf { it > 0 } ?: parsed.metadata.streakCount,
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
      today = appClock.today(),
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
      today = appClock.today(),
      selectedDate = appClock.today(),
      visibleMonth = YearMonth.from(appClock.today()),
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
      val today = appClock.today()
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
  protected suspend fun loadCachedWindowForOffline(
    month: YearMonth,
    hiddenCalendarIds: Set<Long>,
  ) {
    val today = appClock.today()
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
  protected suspend fun fetchCalendarData(
    month: YearMonth,
    hiddenCalendarIds: Set<Long>,
    forcePrepopulate: Boolean = false,
  ) {
    internalState.update { it.copy(isLoadingEvents = true) }
    val today = appClock.today()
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
  protected fun scheduleAdvancePrepopulation(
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
    val ranges = buildAdvancePrepopulationRanges(
      today = today,
      loadedWindowStart = loadedWindowStart,
      loadedWindowEnd = loadedWindowEnd,
      prepopulateEnd = prepopulateEnd,
    )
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
}
