package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CadenceDatabase
import com.example.data.local.GoogleTaskCacheEntity
import com.example.data.local.GoogleTaskListCacheEntity
import com.example.data.tasks.RestGoogleTasksRepository
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.parser.SmartActionExtractor
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleTaskCacheTest {

  @Test
  fun `cached Google tasks and lists restore domain fields`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val dao = database.googleTaskCacheDao()
      val task = TaskItem(
        id = -123L,
        title = "Send project update",
        notes = "Email alice@example.com",
        dueDate = LocalDate.of(2026, 12, 15),
        dueTime = LocalTime.of(9, 30),
        isCompleted = true,
        listName = "Work",
        createdAtMillis = 1234L,
        remoteTaskId = "task_123",
        remoteListId = "list_work",
        remoteWebLink = "https://tasks.google.com/task/task_123",
        remoteParentTaskId = "parent_1",
        remotePosition = "00000000000000000001",
        recurrenceRule = "FREQ=WEEKLY",
        lastCompletedDate = LocalDate.of(2026, 12, 14),
        lastFailedDate = LocalDate.of(2026, 12, 13),
      )
      dao.replaceSnapshot(
        tasks = listOf(GoogleTaskCacheEntity.fromDomain(task)),
        lists = listOf(GoogleTaskListCacheEntity.fromDomain(TaskListInfo("list_work", "Work"))),
      )

      val repository = RestGoogleTasksRepository(
        smartActionExtractor = SmartActionExtractor(),
        cacheDao = dao,
      )
      val cached = repository.loadCachedTasksAndLists()!!

      assertEquals(listOf(TaskListInfo("list_work", "Work")), cached.lists)
      assertEquals(1, cached.tasks.size)
      val restored = cached.tasks.single()
      assertEquals(task.copy(id = restored.id, smartActions = restored.smartActions), restored)
      assertTrue(restored.smartActions.isNotEmpty())
    } finally {
      database.close()
    }
  }

  @Test
  fun `successful Google Tasks sync replaces the cached snapshot`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val dao = database.googleTaskCacheDao()
      dao.replaceSnapshot(
        tasks = listOf(
          GoogleTaskCacheEntity.fromDomain(
            TaskItem(
              id = -1L,
              title = "Old task",
              notes = "",
              dueDate = null,
              dueTime = null,
              isCompleted = false,
              listName = "Old list",
              createdAtMillis = 1L,
              remoteTaskId = "old_task",
              remoteListId = "old_list",
            ),
          ),
        ),
        lists = listOf(GoogleTaskListCacheEntity("old_list", "Old list")),
      )
      val client = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
          val url = chain.request().url
          val body = when {
            url.encodedPath.endsWith("/users/@me/lists") ->
              """{"items":[{"id":"list_new","title":"New list"}]}"""
            url.encodedPath.endsWith("/lists/list_new/tasks") ->
              """{"items":[{"id":"task_new","title":"New task","status":"needsAction"}]}"""
            else -> "{}"
          }
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
        })
        .build()
      val repository = RestGoogleTasksRepository(
        smartActionExtractor = SmartActionExtractor(),
        client = client,
        cacheDao = dao,
      )

      val sync = repository.fetchTasksAndLists("fake-token").getOrThrow()
      val cached = repository.loadCachedTasksAndLists()!!

      assertEquals(listOf("New task"), sync.tasks.map { it.title })
      assertEquals(listOf("New task"), cached.tasks.map { it.title })
      assertEquals(listOf("New list"), cached.lists.map { it.name })
    } finally {
      database.close()
    }
  }

  @Test
  fun `deleting a Google parent task removes cached subtasks`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val dao = database.googleTaskCacheDao()
      val parent = TaskItem(
        id = -1L,
        title = "Parent task",
        notes = "",
        dueDate = null,
        dueTime = null,
        isCompleted = false,
        listName = "Work",
        createdAtMillis = 1L,
        remoteTaskId = "task_parent",
        remoteListId = "list_work",
      )
      val child = parent.copy(
        id = -2L,
        title = "Child task",
        createdAtMillis = 2L,
        remoteTaskId = "task_child",
        remoteParentTaskId = "task_parent",
      )
      dao.replaceSnapshot(
        tasks = listOf(
          GoogleTaskCacheEntity.fromDomain(parent),
          GoogleTaskCacheEntity.fromDomain(child),
        ),
        lists = listOf(GoogleTaskListCacheEntity("list_work", "Work")),
      )
      val client = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(204)
            .message("No Content")
            .body("".toResponseBody("application/json".toMediaType()))
            .build()
        })
        .build()
      val repository = RestGoogleTasksRepository(
        smartActionExtractor = SmartActionExtractor(),
        client = client,
        cacheDao = dao,
      )

      val result = repository.deleteTask("fake-token", "list_work", "task_parent")
      assertTrue(result.isSuccess)

      val cached = repository.loadCachedTasksAndLists()!!
      assertTrue(cached.tasks.isEmpty())
    } finally {
      database.close()
    }
  }

  @Test
  fun `moving a Google task updates the cached list assignment`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val dao = database.googleTaskCacheDao()
      dao.replaceSnapshot(
        tasks = listOf(
          GoogleTaskCacheEntity.fromDomain(
            TaskItem(
              id = -1L,
              title = "Move me",
              notes = "",
              dueDate = null,
              dueTime = null,
              isCompleted = false,
              listName = "Work",
              createdAtMillis = 1L,
              remoteTaskId = "task_move",
              remoteListId = "list_work",
            ),
          ),
        ),
        lists = listOf(
          GoogleTaskListCacheEntity("list_work", "Work"),
          GoogleTaskListCacheEntity("list_personal", "Personal"),
        ),
      )
      val client = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("{}".toResponseBody("application/json".toMediaType()))
            .build()
        })
        .build()
      val repository = RestGoogleTasksRepository(
        smartActionExtractor = SmartActionExtractor(),
        client = client,
        cacheDao = dao,
      )

      val result = repository.moveTask(
        accessToken = "fake-token",
        fromListId = "list_work",
        taskId = "task_move",
        toListId = "list_personal",
        toListName = "Personal",
      )
      assertTrue(result.isSuccess)

      val cached = repository.loadCachedTasksAndLists()!!
      val moved = cached.tasks.single()
      assertEquals("list_personal", moved.remoteListId)
      assertEquals("Personal", moved.listName)
    } finally {
      database.close()
    }
  }
}