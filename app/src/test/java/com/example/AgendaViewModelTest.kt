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
import com.example.domain.time.AppClock
import com.example.ui.agenda.AgendaViewModel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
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
class AgendaViewModelTest {

  private class MutableFixedClock(
    private var currentMillis: Long,
    private val zone: ZoneId = ZoneId.of("UTC"),
  ) : AppClock {
    override fun nowMillis(): Long = currentMillis

    override fun today(zone: ZoneId): LocalDate =
      Instant.ofEpochMilli(currentMillis).atZone(zone).toLocalDate()

    fun advanceTo(millis: Long) {
      currentMillis = millis
    }
  }

  private class FakeCalendarRepository : CalendarRepository {
    override fun hasCalendarPermission(): Boolean = false

    override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> =
      emptyList()

    override suspend fun loadEvents(
      startDate: LocalDate,
      endDate: LocalDate,
      hiddenCalendarIds: Set<Long>,
    ): List<CalendarEvent> = emptyList()

    override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
  }

  private class FakeTaskRepository(initialTasks: List<TaskItem> = emptyList()) : TaskRepository {
    val tasksFlow = MutableStateFlow(initialTasks)
    val completedCalls = mutableListOf<Pair<Long, Boolean>>()
    val upsertedTasks = mutableListOf<TaskItem>()

    override fun observeTasks(): Flow<List<TaskItem>> = tasksFlow

    override suspend fun upsertTask(task: TaskItem): Long {
      upsertedTasks.add(task)
      val nextId = task.id.takeIf { it != 0L } ?: (tasksFlow.value.maxOfOrNull { it.id } ?: 0L) + 1L
      tasksFlow.value = tasksFlow.value.filterNot { it.id == nextId } + task.copy(id = nextId)
      return nextId
    }

    override suspend fun setCompleted(taskId: Long, completed: Boolean) {
      completedCalls.add(taskId to completed)
      tasksFlow.value = tasksFlow.value.map { task ->
        if (task.id == taskId) task.copy(isCompleted = completed) else task
      }
    }

    override suspend fun deleteTask(taskId: Long) {
      tasksFlow.value = tasksFlow.value.filterNot { it.id == taskId }
    }
  }

  private class FakeGoogleTasksRepository : GoogleTasksRepository {
    override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> =
      Result.success(emptyList())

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

  private fun task(
    id: Long,
    title: String,
    listName: String = "My Tasks",
    createdAtMillis: Long = 1_000L,
  ): TaskItem = TaskItem(
    id = id,
    title = title,
    notes = "",
    dueDate = null,
    dueTime = null,
    isCompleted = false,
    listName = listName,
    createdAtMillis = createdAtMillis,
  )

  private fun withViewModel(
    clock: MutableFixedClock,
    taskRepository: FakeTaskRepository = FakeTaskRepository(),
    block: suspend (AgendaViewModel, ViewModelStore) -> Unit,
  ) {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    try {
      runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "agenda_vm_${UUID.randomUUID()}.preferences_pb")
        val preferencesRepository = UserPreferencesRepository(
          PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile },
        )
        val viewModel = AgendaViewModel(
          calendarRepository = FakeCalendarRepository(),
          taskRepository = taskRepository,
          googleTasksRepository = FakeGoogleTasksRepository(),
          preferencesRepository = preferencesRepository,
          smartActionExtractor = SmartActionExtractor(),
          initialContactsPermission = false,
          appClock = clock,
        )
        val viewModelStore = ViewModelStore()
        viewModelStore.put("agenda_vm", viewModel)
        val collector = launch { viewModel.uiState.collect {} }
        try {
          block(viewModel, viewModelStore)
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
  fun `initial state and date navigation use the injected clock`() {
    val firstDay = LocalDate.of(2026, 6, 15)
    val clock = MutableFixedClock(
      currentMillis = firstDay.atTime(10, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli(),
    )

    withViewModel(clock) { viewModel, _ ->
      val initial = withTimeout(5_000) {
        viewModel.uiState.first { it.today == firstDay }
      }
      assertEquals(firstDay, initial.today)
      assertEquals(firstDay, initial.selectedDate)
      assertEquals(YearMonth.of(2026, 6), initial.visibleMonth)

      viewModel.selectDate(LocalDate.of(2026, 7, 4))
      val afterSelect = withTimeout(5_000) {
        viewModel.uiState.first { it.selectedDate == LocalDate.of(2026, 7, 4) }
      }
      assertEquals(YearMonth.of(2026, 7), afterSelect.visibleMonth)

      viewModel.shiftSelectedDay(2)
      val afterShift = withTimeout(5_000) {
        viewModel.uiState.first { it.selectedDate == LocalDate.of(2026, 7, 6) }
      }
      assertEquals(YearMonth.of(2026, 7), afterShift.visibleMonth)

      val nextDay = firstDay.plusDays(1)
      clock.advanceTo(nextDay.atTime(8, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli())
      viewModel.jumpToToday()
      val afterJump = withTimeout(5_000) {
        viewModel.uiState.first { it.selectedDate == nextDay && it.today == nextDay }
      }
      assertEquals(YearMonth.from(nextDay), afterJump.visibleMonth)
    }
  }

  @Test
  fun `search query filters tasks when searching`() {
    val clock = MutableFixedClock(
      currentMillis = LocalDate.of(2026, 6, 15)
        .atTime(9, 0)
        .atZone(ZoneId.of("UTC"))
        .toInstant()
        .toEpochMilli(),
    )
    val tasks = FakeTaskRepository(
      listOf(
        task(id = 1L, title = "Buy milk"),
        task(id = 2L, title = "Write report", listName = "Work"),
      ),
    )

    withViewModel(clock, tasks) { viewModel, _ ->
      val initial = withTimeout(5_000) { viewModel.uiState.first { it.tasks.size == 2 } }
      assertEquals(2, initial.tasks.size)

      viewModel.setSearchQuery("milk")
      val filtered = withTimeout(5_000) {
        viewModel.uiState.first { state -> state.searchQuery == "milk" && state.tasks.size == 1 }
      }
      assertEquals(listOf("Buy milk"), filtered.tasks.map { it.title })
      assertTrue(filtered.taskLists.any { it.name == "My Tasks" })
    }
  }

  @Test
  fun `toggleTaskCompleted delegates non-google tasks to the repository`() {
    val clock = MutableFixedClock(
      currentMillis = LocalDate.of(2026, 6, 15)
        .atTime(9, 0)
        .atZone(ZoneId.of("UTC"))
        .toInstant()
        .toEpochMilli(),
    )
    val target = task(id = 7L, title = "File taxes")
    val tasks = FakeTaskRepository(listOf(target))

    withViewModel(clock, tasks) { viewModel, _ ->
      val initial = withTimeout(5_000) { viewModel.uiState.first { it.tasks.size == 1 } }
      assertFalse(initial.tasks.single().isCompleted)

      viewModel.toggleTaskCompleted(initial.tasks.single())
      val completed = withTimeout(5_000) {
        viewModel.uiState.first { state -> state.tasks.singleOrNull()?.isCompleted == true }
      }
      assertTrue(completed.tasks.single().isCompleted)
      assertEquals(listOf(7L to true), tasks.completedCalls)
      assertTrue(tasks.upsertedTasks.isEmpty())

      viewModel.toggleTaskCompleted(completed.tasks.single())
      withTimeout(5_000) {
        viewModel.uiState.first { state -> state.tasks.singleOrNull()?.isCompleted == false }
      }
      assertEquals(listOf(7L to true, 7L to false), tasks.completedCalls)
    }
  }
}
