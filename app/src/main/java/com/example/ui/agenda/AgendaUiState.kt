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
  val today: LocalDate = SystemAppClock.today(),
  val selectedDate: LocalDate = today,
  val visibleMonth: YearMonth = YearMonth.from(today),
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
