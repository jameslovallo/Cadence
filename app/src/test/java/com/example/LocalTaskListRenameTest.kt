package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.calendar.CalendarRepository
import com.example.data.local.TaskRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.GoogleTasksRepository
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
class LocalTaskListRenameTest {

  @Test
  fun `renaming fallback task list persists its name`() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    try {
      runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val prefsFile = File(context.filesDir, "task_list_rename_${UUID.randomUUID()}.preferences_pb")
        val preferencesRepository = UserPreferencesRepository(
          PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile },
        )
        val taskRepository = object : TaskRepository {
          override fun observeTasks(): Flow<List<TaskItem>> = MutableStateFlow(emptyList())
          override suspend fun upsertTask(task: TaskItem): Long = 1L
          override suspend fun renameTaskList(oldName: String, newName: String) = Unit
          override suspend fun setCompleted(taskId: Long, completed: Boolean) = Unit
          override suspend fun deleteTask(taskId: Long) = Unit
        }
        val calendarRepository = object : CalendarRepository {
          override fun hasCalendarPermission(): Boolean = false
          override suspend fun loadCalendars(hiddenCalendarIds: Set<Long>) = emptyList<com.example.domain.model.CalendarAccountInfo>()
          override suspend fun loadEvents(
            startDate: LocalDate,
            endDate: LocalDate,
            hiddenCalendarIds: Set<Long>,
          ): List<CalendarEvent> = emptyList()
          override fun observeCalendarChanges(): Flow<Unit> = emptyFlow()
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
        viewModelStore.put("local_task_list_rename", viewModel)
        val collector = launch { viewModel.uiState.collect {} }
        try {
          val initialState = viewModel.uiState.first { state ->
            state.taskLists.any { it.name == "My Tasks" }
          }
          viewModel.renameTaskList(
            taskList = initialState.taskLists.single { it.name == "My Tasks" },
            title = "Personal",
          )

          val renamedState = withTimeout(3_000) {
            viewModel.uiState.first { state ->
              state.taskLists.any { it.name == "Personal" } &&
                state.taskLists.none { it.name == "My Tasks" }
            }
          }

          assertTrue(renamedState.taskLists.any { it.name == "Personal" })
          assertFalse(renamedState.taskLists.any { it.name == "My Tasks" })
        } finally {
          collector.cancel()
          viewModelStore.clear()
          dataStoreScope.cancel()
        }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun `renaming task list migrates preferences for custom lists, order, collapse, and fallback name`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val prefsFile = File(context.filesDir, "task_list_prefs_rename_${UUID.randomUUID()}.preferences_pb")
    try {
      val preferencesRepository = UserPreferencesRepository(
        PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile },
      )
      preferencesRepository.addCustomTaskList("Errands")
      preferencesRepository.setTaskListOrder(listOf("errands", "work"))
      preferencesRepository.toggleTaskListCollapsed("errands")

      preferencesRepository.renameTaskList("Errands", "Shopping", renameCustomList = true)
      preferencesRepository.renameTaskList("My Tasks", "Personal", renameCustomList = true)

      val prefs = preferencesRepository.preferences.first()
      assertEquals(listOf("Shopping"), prefs.customTaskLists)
      assertEquals(listOf("shopping", "work"), prefs.taskListOrder)
      assertEquals(setOf("shopping"), prefs.collapsedTaskLists)
      assertEquals("Personal", prefs.defaultTaskListName)
    } finally {
      dataStoreScope.cancel()
      prefsFile.delete()
    }
  }
}