package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CalendarRepository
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
import java.time.YearMonth
import java.time.ZoneId
import java.util.Collections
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgendaCalendarSyncTest {

  @Test
  fun `displays cached events immediately on startup, refreshes calendar names, prepopulates a year ahead, and fetches switched months`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    try {
      runBlocking {
        withTimeout(10_000) {
          val context = ApplicationProvider.getApplicationContext<Context>()
          val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
          val prefsFile = File(context.filesDir, "sync_test_${UUID.randomUUID()}.preferences_pb")
          val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile }
          val prefsRepo = UserPreferencesRepository(dataStore)
          val viewModelStore = ViewModelStore()
          val today = LocalDate.now()
          val zone = ZoneId.systemDefault()
          val tenMonthsAhead = today.plusMonths(10)
          val thirteenMonthsAhead = today.plusMonths(13)

          val cachedCal = CalendarAccountInfo(
            id = 1L,
            displayName = "Old Work",
            accountName = "Google Calendar",
            colorInt = 0xFF039BE5.toInt(),
            googleCalendarId = "user@gmail.com",
            isPrimary = true,
            canEdit = true,
          )
          val cachedTodayEvent = CalendarEvent(
            id = 10L,
            calendarId = 1L,
            calendarName = "Old Work",
            title = "Cached Standup",
            description = "",
            location = "",
            startMillis = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
            endMillis = today.atTime(9, 30).atZone(zone).toInstant().toEpochMilli(),
            allDay = false,
            colorInt = 0xFF039BE5.toInt(),
          )
          val futurePrepopulatedEvent = CalendarEvent(
            id = 20L,
            calendarId = 1L,
            calendarName = "Renamed Work",
            title = "Annual Planning",
            description = "",
            location = "",
            startMillis = tenMonthsAhead.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
            endMillis = tenMonthsAhead.atTime(11, 0).atZone(zone).toInstant().toEpochMilli(),
            allDay = false,
            colorInt = 0xFF039BE5.toInt(),
          )
          val farFutureEvent = CalendarEvent(
            id = 30L,
            calendarId = 1L,
            calendarName = "Renamed Work",
            title = "Next Year Retreat",
            description = "",
            location = "",
            startMillis = thirteenMonthsAhead.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(),
            endMillis = thirteenMonthsAhead.atTime(15, 0).atZone(zone).toInstant().toEpochMilli(),
            allDay = false,
            colorInt = 0xFF039BE5.toInt(),
          )

          val requestedRanges = Collections.synchronizedList(mutableListOf<Pair<LocalDate, LocalDate>>())
          var token: String? = null
          val fakeCalendarRepo = object : CalendarRepository {
            override fun setAccessToken(accessToken: String?) {
              token = accessToken
            }

            override fun hasCalendarPermission(): Boolean = !token.isNullOrBlank()

            override suspend fun loadCachedCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
              listOf(cachedCal)

            override suspend fun loadCachedEvents(
              startDate: LocalDate,
              endDate: LocalDate,
              hiddenCalendarIds: Set<Long>,
            ): List<CalendarEvent> = listOf(cachedTodayEvent)

            override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
              listOf(cachedCal.copy(displayName = "Renamed Work"))

            override suspend fun loadEvents(
              startDate: LocalDate,
              endDate: LocalDate,
              hiddenCalendarIds: Set<Long>,
            ): List<CalendarEvent> {
              requestedRanges.add(startDate to endDate)
              return listOf(
                cachedTodayEvent.copy(calendarName = "Renamed Work"),
                futurePrepopulatedEvent,
                farFutureEvent,
              ).filter { event ->
                val date = java.time.Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
                !date.isBefore(startDate) && !date.isAfter(endDate)
              }
            }

            override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
          }

          val fakeTaskRepo = object : TaskRepository {
            override fun observeTasks(): Flow<List<TaskItem>> = MutableStateFlow(emptyList())
            override suspend fun upsertTask(task: TaskItem): Long = 1L
            override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
            override suspend fun deleteTask(taskId: Long) = Unit
          }

          val fakeGoogleTasksRepo = object : GoogleTasksRepository {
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

          val vm = AgendaViewModel(
            calendarRepository = fakeCalendarRepo,
            taskRepository = fakeTaskRepo,
            googleTasksRepository = fakeGoogleTasksRepo,
            preferencesRepository = prefsRepo,
            smartActionExtractor = SmartActionExtractor(),
            initialContactsPermission = false,
          )

          val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }
          try {
            viewModelStore.put("sync_vm", vm)
            // 1. Even before OAuth token arrives, cached calendar and cached event show up immediately
            val cachedState = vm.uiState.first { state ->
              state.eventsByDate[today]?.any { it.title == "Cached Standup" } == true &&
                state.calendars.isNotEmpty()
            }
            assertEquals("Old Work", cachedState.calendars.single().displayName)

            // 2. Token arrives: calendar name updates, auth metadata persists, and 1-year advance prepopulates
            vm.onGoogleCalendarTokenReceived("valid-token")
            val syncedState = vm.uiState.first { state ->
              state.calendars.singleOrNull()?.displayName == "Renamed Work" &&
                state.eventsByDate[tenMonthsAhead]?.any { it.title == "Annual Planning" } == true &&
                state.preferences.wasGoogleCalendarConnected &&
                state.preferences.googleAccountEmail == "user@gmail.com"
            }
            assertEquals(
              "Renamed Work",
              syncedState.eventsByDate[today]?.single()?.calendarName,
            )
            assertTrue(
              "Should prepopulate up to 12 months ahead",
              requestedRanges.any { (_, end) -> !end.isBefore(YearMonth.from(today).plusMonths(12).atEndOfMonth()) },
            )

            // 3. Switching to month 13 fetches data for the switched month
            requestedRanges.clear()
            vm.shiftMonth(13)
            val futureMonthState = vm.uiState.first { state ->
              state.eventsByDate[thirteenMonthsAhead]?.any { it.title == "Next Year Retreat" } == true
            }
            assertTrue(futureMonthState.eventsByDate[thirteenMonthsAhead].orEmpty().isNotEmpty())
            assertTrue(
              requestedRanges.any { (start, end) ->
                !thirteenMonthsAhead.isBefore(start) && !thirteenMonthsAhead.isAfter(end)
              },
            )
          } finally {
            collectJob.cancel()
            viewModelStore.clear()
            dataStoreScope.cancel()
            prefsFile.delete()
          }
        }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }
}
