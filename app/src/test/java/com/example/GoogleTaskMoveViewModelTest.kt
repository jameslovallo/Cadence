package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CalendarRepository
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferencesRepository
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleTaskMoveViewModelTest {

  @Test
  fun `moving a Google task uses the move endpoint and updates its remote list`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    try {
      runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "google_task_move_${UUID.randomUUID()}.preferences_pb")
        val preferencesRepository = UserPreferencesRepository(
          PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile },
        )
        val sourceTask = TaskItem(
          id = -123L,
          title = "Call dentist",
          notes = "",
          dueDate = LocalDate.of(2026, 12, 18),
          dueTime = null,
          isCompleted = false,
          listName = "Work",
          createdAtMillis = 100L,
          remoteTaskId = "task_move",
          remoteListId = "list_work",
        )
        val lists = listOf(
          TaskListInfo(id = "list_work", name = "Work", isGoogleList = true),
          TaskListInfo(id = "list_personal", name = "Personal", isGoogleList = true),
        )
        val updateCalls = mutableListOf<Triple<String, String, String?>>()
        val moveCalls = mutableListOf<Triple<String, String, String>>()
        val savedDueTimes = mutableListOf<Triple<String, String, LocalTime?>>()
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
          ) {
            savedDueTimes.add(Triple(remoteListId, remoteTaskId, dueTime))
          }
          override suspend fun upsertTask(task: TaskItem): Long = task.id
          override suspend fun renameTaskList(oldName: String, newName: String) = Unit
          override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
          override suspend fun deleteTask(taskId: Long) = Unit
        }
        val googleTasksRepository = object : GoogleTasksRepository {
          override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> =
            Result.success(listOf(sourceTask))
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
          override suspend fun updateTask(
            accessToken: String,
            listId: String,
            taskId: String,
            title: String,
            notes: String,
            dueDate: LocalDate?,
            isCompleted: Boolean?,
            listName: String?,
          ): Result<TaskItem> {
            updateCalls.add(Triple(listId, taskId, listName))
            return Result.success(sourceTask.copy(title = title, notes = notes, dueDate = dueDate))
          }
          override suspend fun moveTask(
            accessToken: String,
            fromListId: String,
            taskId: String,
            toListId: String,
            toListName: String,
          ): Result<Unit> {
            moveCalls.add(Triple(fromListId, taskId, toListId))
            return Result.success(Unit)
          }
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
        viewModelStore.put("google_task_move", viewModel)
        val collector = launch { viewModel.uiState.collect {} }
        try {
          viewModel.onGoogleTasksTokenReceived("fake-token")
          val connectedState = withTimeout(5_000) {
            viewModel.uiState.first { state ->
              state.isGoogleTasksConnected && state.tasks.any { it.remoteTaskId == "task_move" }
            }
          }
          val task = connectedState.tasks.first { it.remoteTaskId == "task_move" }

          viewModel.saveTask(
            id = task.id,
            title = "Call dentist",
            notes = "",
            dueDate = task.dueDate,
            dueTime = null,
            listName = "Personal",
            recurrenceRule = null,
          )

          val movedState = withTimeout(5_000) {
            viewModel.uiState.first { state ->
              state.tasks.any { it.remoteTaskId == "task_move" && it.listName == "Personal" }
            }
          }
          val movedTask = movedState.tasks.first { it.remoteTaskId == "task_move" }
          assertEquals("list_personal", movedTask.remoteListId)
          assertEquals(listOf(Triple("list_work", "task_move", "list_personal")), moveCalls)
          assertEquals("Work", updateCalls.single().third)
          assertTrue(
            savedDueTimes.any { (listId, taskId, dueTime) ->
              listId == "list_personal" && taskId == "task_move" && dueTime == null
            },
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
}
