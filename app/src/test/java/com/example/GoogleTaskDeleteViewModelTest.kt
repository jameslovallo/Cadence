package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CalendarRepository
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.GoogleTasksAuthorizationException
import com.example.data.tasks.GoogleTasksRepository
import com.example.data.tasks.GoogleTasksSyncResult
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaViewModel
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleTaskDeleteViewModelTest {

  private val sourceTask = TaskItem(
    id = -123L,
    title = "Call dentist",
    notes = "",
    dueDate = LocalDate.of(2026, 12, 18),
    dueTime = null,
    isCompleted = true,
    listName = "Work",
    createdAtMillis = 100L,
    remoteTaskId = "task_done",
    remoteListId = "list_work",
  )
  private val lists = listOf(TaskListInfo(id = "list_work", name = "Work", isGoogleList = true))

  private fun runDeleteScenario(
    cachedTasks: List<TaskItem> = emptyList(),
    deleteHandler: (call: Triple<String, String, String>) -> Result<Unit> = { Result.success(Unit) },
    block: suspend DeleteScenario.() -> Unit,
  ) {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    try {
      runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "google_task_delete_${UUID.randomUUID()}.preferences_pb")
        val preferencesRepository = UserPreferencesRepository(
          PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile },
        )
        val deleteCalls = mutableListOf<Triple<String, String, String>>()
        val calendarRepository = object : CalendarRepository {
          override fun hasCalendarPermission(): Boolean = false
          override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>): List<CalendarAccountInfo> = emptyList()
          override suspend fun loadEvents(
            startDate: LocalDate,
            endDate: LocalDate,
            hiddenCalendarIds: Set<Long>,
          ): List<CalendarEvent> = emptyList()
          override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
        }
        val taskRepository = object : TaskRepository {
          override fun observeTasks(): Flow<List<TaskItem>> = MutableStateFlow(emptyList())
          override suspend fun saveGoogleTaskDueTime(
            remoteListId: String,
            remoteTaskId: String,
            dueTime: LocalTime?,
          ) = Unit
          override suspend fun upsertTask(task: TaskItem): Long = task.id
          override suspend fun renameTaskList(oldName: String, newName: String) = Unit
          override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
          override suspend fun deleteTask(taskId: Long) = Unit
        }
        val googleTasksRepository = object : GoogleTasksRepository {
          override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> =
            Result.success(listOf(sourceTask))
          override suspend fun loadCachedTasksAndLists(): GoogleTasksSyncResult? =
            if (cachedTasks.isEmpty()) null else GoogleTasksSyncResult(tasks = cachedTasks, lists = lists)
          override suspend fun fetchTasksAndLists(accessToken: String): Result<GoogleTasksSyncResult> =
            Result.success(GoogleTasksSyncResult(tasks = listOf(sourceTask), lists = lists))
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
          ): Result<Unit> {
            val call = Triple(accessToken, listId, taskId)
            deleteCalls.add(call)
            return deleteHandler(call)
          }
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
        viewModelStore.put("google_task_delete", viewModel)
        val collector = launch { viewModel.uiState.collect {} }
        try {
          DeleteScenario(viewModel, deleteCalls).block()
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

  private class DeleteScenario(
    val viewModel: AgendaViewModel,
    val deleteCalls: MutableList<Triple<String, String, String>>,
  )

  @Test
  fun `deleting a Google task removes it remotely and from the task list`() = runDeleteScenario { 
    viewModel.onGoogleTasksTokenReceived("fake-token")
    val connectedState = withTimeout(5_000) {
      viewModel.uiState.first { state ->
        state.isGoogleTasksConnected && state.tasks.any { it.remoteTaskId == "task_done" }
      }
    }
    val task = connectedState.tasks.first { it.remoteTaskId == "task_done" }

    viewModel.deleteTask(task.id)

    withTimeout(5_000) {
      viewModel.uiState.first { state -> state.tasks.none { it.remoteTaskId == "task_done" } }
    }
    assertEquals(listOf(Triple("fake-token", "list_work", "task_done")), deleteCalls)
    assertNull(viewModel.uiState.value.googleTasksError)
  }

  @Test
  fun `deleting a Google task retries after the access token is refreshed`() = runDeleteScenario(
    deleteHandler = { call ->
      if (call.first == "expired-token") {
        Result.failure(GoogleTasksAuthorizationException("Google Tasks access expired or was revoked."))
      } else {
        Result.success(Unit)
      }
    },
  ) {
    viewModel.onGoogleTasksTokenReceived("expired-token")
    val task = withTimeout(5_000) {
      viewModel.uiState.first { state ->
        state.isGoogleTasksConnected && state.tasks.any { it.remoteTaskId == "task_done" }
      }
    }.tasks.first { it.remoteTaskId == "task_done" }

    viewModel.deleteTask(task.id)

    val failedState = withTimeout(5_000) {
      viewModel.uiState.first { state -> state.googleTasksNeedsReauthorization }
    }
    assertNotNull(failedState.googleTasksError)
    assertTrue(failedState.tasks.any { it.remoteTaskId == "task_done" })
    assertEquals(listOf(Triple("expired-token", "list_work", "task_done")), deleteCalls)

    viewModel.onGoogleTasksTokenReceived("fresh-token")

    withTimeout(5_000) {
      viewModel.uiState.first { state ->
        !state.googleTasksNeedsReauthorization && state.tasks.none { it.remoteTaskId == "task_done" }
      }
    }
    assertEquals(
      listOf(
        Triple("expired-token", "list_work", "task_done"),
        Triple("fresh-token", "list_work", "task_done"),
      ),
      deleteCalls,
    )
    assertNull(viewModel.uiState.value.googleTasksError)
  }

  @Test
  fun `deleting a cached Google task before access arrives syncs once connected`() = runDeleteScenario(
    cachedTasks = listOf(sourceTask),
  ) {
    val cachedState = withTimeout(5_000) {
      viewModel.uiState.first { state -> state.tasks.any { it.remoteTaskId == "task_done" } }
    }
    val task = cachedState.tasks.first { it.remoteTaskId == "task_done" }

    viewModel.deleteTask(task.id)

    val pendingState = viewModel.uiState.value
    assertNotNull(pendingState.googleTasksError)
    assertTrue(pendingState.googleTasksNeedsReauthorization)
    assertTrue(pendingState.tasks.any { it.remoteTaskId == "task_done" })
    assertTrue(deleteCalls.isEmpty())

    viewModel.onGoogleTasksTokenReceived("fresh-token")

    withTimeout(5_000) {
      viewModel.uiState.first { state -> state.tasks.none { it.remoteTaskId == "task_done" } }
    }
    assertEquals(listOf(Triple("fresh-token", "list_work", "task_done")), deleteCalls)
    assertNull(viewModel.uiState.value.googleTasksError)
  }
}
