package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CalendarRepository
import com.example.data.calendar.GoogleCalendarAuthorizationException
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.GoogleTasksRepository
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaViewModel
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalendarRenameViewModelTest {

  private val primaryCalendar = CalendarAccountInfo(
    id = 1L,
    displayName = "Work",
    accountName = "Google Calendar",
    colorInt = 0xFF039BE5.toInt(),
    googleCalendarId = "work@example.com",
    isPrimary = true,
    canEdit = true,
  )

  private val subscribedCalendar = CalendarAccountInfo(
    id = 2L,
    displayName = "Holidays",
    accountName = "Google Calendar",
    colorInt = 0xFF0B8043.toInt(),
    googleCalendarId = "en.usa#holiday@group.v.calendar.google.com",
    canEdit = false,
  )

  @Test
  fun `renaming subscribed and editable calendars updates ui state`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    try {
      runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "calendar_rename_${UUID.randomUUID()}.preferences_pb")
        val preferencesRepository = UserPreferencesRepository(
          PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile },
        )
        var calendars = listOf(primaryCalendar, subscribedCalendar)
        val renameCalls = mutableListOf<Pair<Long, String>>()
        val calendarRepository = object : CalendarRepository {
          override fun hasCalendarPermission(): Boolean = true
          override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
            calendars.map { it.copy(isVisible = it.id !in hiddenCalendarIds) }
          override suspend fun loadEvents(
            startDate: LocalDate,
            endDate: LocalDate,
            hiddenCalendarIds: Set<Long>,
          ): List<CalendarEvent> = emptyList()
          override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
          override suspend fun renameCalendar(
            calendar: CalendarAccountInfo,
            title: String,
          ): CalendarAccountInfo {
            val clean = title.trim()
            renameCalls.add(calendar.id to clean)
            val renamed = calendar.copy(displayName = clean)
            calendars = calendars.map { existing -> if (existing.id == renamed.id) renamed else existing }
            return renamed
          }
        }
        val taskRepository = object : TaskRepository {
          override fun observeTasks(): Flow<List<TaskItem>> = MutableStateFlow(emptyList())
          override suspend fun upsertTask(task: TaskItem): Long = 1L
          override suspend fun renameTaskList(oldName: String, newName: String) = Unit
          override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
          override suspend fun deleteTask(taskId: Long) = Unit
        }
        val googleTasksRepository = object : GoogleTasksRepository {
          override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> = Result.success(emptyList())
          override suspend fun setTaskCompleted(
            accessToken: String,
            listId: String,
            taskId: String,
            completed: Boolean,
          ): Result<Unit> = Result.success(Unit)
          override suspend fun deleteTask(
            accessToken: String,
            listId: String,
            taskId: String,
          ): Result<Unit> = Result.success(Unit)
          override suspend fun createTask(
            accessToken: String,
            title: String,
            notes: String,
            dueDate: LocalDate?,
            listId: String,
            parentTaskId: String?,
            listName: String?,
          ): Result<TaskItem> = Result.failure(UnsupportedOperationException())
        }
        val viewModel = AgendaViewModel(
          calendarRepository = calendarRepository,
          taskRepository = taskRepository,
          googleTasksRepository = googleTasksRepository,
          preferencesRepository = preferencesRepository,
          smartActionExtractor = SmartActionExtractor(),
          initialContactsPermission = false,
        )
        val viewModelStore = ViewModelStore()
        viewModelStore.put("calendar_rename", viewModel)
        val collector = launch { viewModel.uiState.collect {} }
        try {
          val initialState = withTimeout(5_000) {
            viewModel.uiState.first { state -> state.calendars.size == 2 }
          }
          val initialSubscribed = initialState.calendars.first { it.id == subscribedCalendar.id }
          assertFalse(initialSubscribed.canEdit)

          viewModel.renameCalendar(initialSubscribed, "Family Holidays")
          val subscribedRenamed = withTimeout(5_000) {
            viewModel.uiState.first { state ->
              state.calendars.any { it.id == subscribedCalendar.id && it.displayName == "Family Holidays" }
            }
          }
          val renamedSubscribed = subscribedRenamed.calendars.first { it.id == subscribedCalendar.id }
          assertFalse(renamedSubscribed.canEdit)
          assertEquals("Family Holidays", renamedSubscribed.displayName)

          viewModel.renameCalendar(
            subscribedRenamed.calendars.first { it.id == primaryCalendar.id },
            "Projects",
          )
          val primaryRenamed = withTimeout(5_000) {
            viewModel.uiState.first { state ->
              state.calendars.any { it.id == primaryCalendar.id && it.displayName == "Projects" }
            }
          }
          assertEquals("Projects", primaryRenamed.calendars.first { it.id == primaryCalendar.id }.displayName)
          assertEquals(
            listOf(subscribedCalendar.id to "Family Holidays", primaryCalendar.id to "Projects"),
            renameCalls,
          )
        } finally {
          collector.cancel()
          viewModelStore.clear()
          dataStoreScope.cancel()
          prefsFile.delete()
        }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun `calendar rename authorization failure requires reconnection`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    try {
      runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "calendar_rename_error_${UUID.randomUUID()}.preferences_pb")
        val preferencesRepository = UserPreferencesRepository(
          PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile },
        )
        val accessTokens = mutableListOf<String?>()
        val calendarRepository = object : CalendarRepository {
          override fun hasCalendarPermission(): Boolean = true
          override fun setAccessToken(accessToken: String?) {
            accessTokens.add(accessToken)
          }
          override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
            listOf(primaryCalendar, subscribedCalendar).map { it.copy(isVisible = it.id !in hiddenCalendarIds) }
          override suspend fun loadEvents(
            startDate: LocalDate,
            endDate: LocalDate,
            hiddenCalendarIds: Set<Long>,
          ): List<CalendarEvent> = emptyList()
          override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
          override suspend fun renameCalendar(
            calendar: CalendarAccountInfo,
            title: String,
          ): CalendarAccountInfo = throw GoogleCalendarAuthorizationException(
            "Google Calendar access expired",
          )
        }
        val taskRepository = object : TaskRepository {
          override fun observeTasks(): Flow<List<TaskItem>> = MutableStateFlow(emptyList())
          override suspend fun upsertTask(task: TaskItem): Long = 1L
          override suspend fun renameTaskList(oldName: String, newName: String) = Unit
          override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
          override suspend fun deleteTask(taskId: Long) = Unit
        }
        val googleTasksRepository = object : GoogleTasksRepository {
          override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> = Result.success(emptyList())
          override suspend fun setTaskCompleted(
            accessToken: String,
            listId: String,
            taskId: String,
            completed: Boolean,
          ): Result<Unit> = Result.success(Unit)
          override suspend fun deleteTask(
            accessToken: String,
            listId: String,
            taskId: String,
          ): Result<Unit> = Result.success(Unit)
          override suspend fun createTask(
            accessToken: String,
            title: String,
            notes: String,
            dueDate: LocalDate?,
            listId: String,
            parentTaskId: String?,
            listName: String?,
          ): Result<TaskItem> = Result.failure(UnsupportedOperationException())
        }
        val viewModel = AgendaViewModel(
          calendarRepository = calendarRepository,
          taskRepository = taskRepository,
          googleTasksRepository = googleTasksRepository,
          preferencesRepository = preferencesRepository,
          smartActionExtractor = SmartActionExtractor(),
          initialContactsPermission = false,
        )
        val viewModelStore = ViewModelStore()
        viewModelStore.put("calendar_rename_error", viewModel)
        val collector = launch { viewModel.uiState.collect {} }
        try {
          val initialState = withTimeout(5_000) {
            viewModel.uiState.first { state -> state.calendars.size == 2 }
          }
          val subscribed = initialState.calendars.first { it.id == subscribedCalendar.id }
          viewModel.renameCalendar(subscribed, "Family Holidays")

          val failedState = withTimeout(5_000) {
            viewModel.uiState.first { state -> state.calendarError != null }
          }
          assertEquals("Google Calendar access expired", failedState.calendarError)
          assertTrue(failedState.googleCalendarNeedsReauthorization)
          assertFalse(failedState.hasCalendarPermission)
          assertEquals("Holidays", failedState.calendars.first { it.id == subscribedCalendar.id }.displayName)
          assertEquals(listOf<String?>(null), accessTokens)
        } finally {
          collector.cancel()
          viewModelStore.clear()
          dataStoreScope.cancel()
          prefsFile.delete()
        }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }
}
