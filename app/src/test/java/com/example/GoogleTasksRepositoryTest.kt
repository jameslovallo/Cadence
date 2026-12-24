package com.example

import com.example.data.tasks.GoogleTasksAuthorizationException
import com.example.data.tasks.RestGoogleTasksRepository
import com.example.domain.model.SmartAction
import com.example.domain.parser.SmartActionExtractor
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleTasksRepositoryTest {

  @Test
  fun `fetchTasks parses lists, tasks, due dates, links, and smart actions`() = runBlocking {
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        val url = chain.request().url.toString()
        val bodyJson = when {
          url.contains("/users/@me/lists") -> """
            {
              "items": [
                { "id": "list_work", "title": "Work" }
              ]
            }
          """.trimIndent()
          url.contains("/lists/list_work/tasks") -> """
            {
              "items": [
                {
                  "id": "task_123",
                  "title": "Email alice@example.com about contract",
                  "notes": "Follow up before Friday",
                  "status": "needsAction",
                  "due": "2026-12-15T00:00:00.000Z",
                  "updated": "2026-12-13T10:00:00.000Z",
                  "webViewLink": "https://tasks.google.com/task/task_123"
                },
                {
                  "id": "task_done",
                  "title": "Completed task",
                  "status": "completed",
                  "updated": "2026-12-12T10:00:00.000Z"
                }
              ]
            }
          """.trimIndent()
          else -> "{}"
        }
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(bodyJson.toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()

    val repo = RestGoogleTasksRepository(
      smartActionExtractor = SmartActionExtractor(),
      client = fakeClient,
    )

    val result = repo.fetchTasks("fake-token")
    assertTrue(result.isSuccess)
    val tasks = result.getOrThrow()
    assertEquals(2, tasks.size)

    val first = tasks.first()
    assertEquals("Email alice@example.com about contract", first.title)
    assertEquals("Work", first.listName)
    assertEquals(LocalDate.of(2026, 12, 15), first.dueDate)
    assertEquals("task_123", first.remoteTaskId)
    assertEquals("list_work", first.remoteListId)
    assertEquals("https://tasks.google.com/task/task_123", first.remoteWebLink)
    assertTrue(first.isGoogleTask)
    assertTrue(first.smartActions.any { it is SmartAction.SendEmail && it.email == "alice@example.com" })
    assertTrue(tasks[1].isCompleted)
  }

  @Test
  fun `fetchTasks includes every page of task lists and tasks`() = runBlocking {
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        val requestUrl = chain.request().url
        val pageToken = requestUrl.queryParameter("pageToken")
        val bodyJson = when {
          requestUrl.encodedPath.endsWith("/users/@me/lists") && pageToken == null -> """
            {
              "items": [{ "id": "list_work", "title": "Work" }],
              "nextPageToken": "lists-page-2"
            }
          """.trimIndent()
          requestUrl.encodedPath.endsWith("/users/@me/lists") -> """
            { "items": [{ "id": "list_personal", "title": "Personal" }] }
          """.trimIndent()
          requestUrl.encodedPath.endsWith("/lists/list_work/tasks") && pageToken == null -> """
            {
              "items": [{ "id": "work_1", "title": "First work task" }],
              "nextPageToken": "tasks-page-2"
            }
          """.trimIndent()
          requestUrl.encodedPath.endsWith("/lists/list_work/tasks") -> """
            { "items": [{ "id": "work_2", "title": "Second work task" }] }
          """.trimIndent()
          requestUrl.encodedPath.endsWith("/lists/list_personal/tasks") -> """
            { "items": [{ "id": "personal_1", "title": "Personal task" }] }
          """.trimIndent()
          else -> "{}"
        }
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(bodyJson.toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val tasks = repo.fetchTasks("fake-token").getOrThrow()

    assertEquals(3, tasks.size)
    assertEquals(
      setOf("First work task", "Second work task", "Personal task"),
      tasks.map { it.title }.toSet(),
    )
    assertEquals("Work", tasks.first { it.title == "First work task" }.listName)
    assertEquals("Personal", tasks.first { it.title == "Personal task" }.listName)
  }

  @Test
  fun `fetchTasks reports expired credentials without exposing raw error response`() = runBlocking {
    val apiError = """
      {
        "error": {
          "code": 401,
          "message": "Request had invalid authentication credentials.",
          "status": "UNAUTHENTICATED"
        }
      }
    """.trimIndent()
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(401)
          .message("Unauthorized")
          .body(apiError.toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val error = repo.fetchTasks("expired-token").exceptionOrNull()

    assertTrue(error is GoogleTasksAuthorizationException)
    assertTrue(error?.message.orEmpty().contains("expired", ignoreCase = true))
    assertTrue(!error?.message.orEmpty().contains("\"error\""))
  }

  @Test
  fun `deleteTask sends an authenticated delete request to its task list`() = runBlocking {
    var method = ""
    var path = ""
    var authorization = ""
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        val request = chain.request()
        method = request.method
        path = request.url.encodedPath
        authorization = request.header("Authorization").orEmpty()
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("{}".toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val result = repo.deleteTask("fake-token", "list_work", "task_done")

    assertTrue(result.isSuccess)
    assertEquals("DELETE", method)
    assertEquals("/tasks/v1/lists/list_work/tasks/task_done", path)
    assertEquals("Bearer fake-token", authorization)
  }

  @Test
  fun `deleteTask removes the task from its new list when the cached list is stale`() = runBlocking {
    val deletePaths = mutableListOf<String>()
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        val url = request.url.toString()
        val (code, body) = when {
          request.method == "DELETE" -> {
            deletePaths.add(path)
            if (path == "/tasks/v1/lists/list_new/tasks/task_done") 204 to "" else 404 to ""
          }
          url.contains("/users/@me/lists") -> 200 to
            """{"items":[{"id":"list_old","title":"Old"},{"id":"list_new","title":"New"}]}"""
          url.contains("/lists/list_new/tasks") -> 200 to
            """{"items":[{"id":"task_done","title":"Moved task","status":"needsAction"}]}"""
          url.contains("/lists/list_old/tasks") -> 200 to """{"items":[]}"""
          else -> 404 to ""
        }
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(code)
          .message(if (code == 200) "OK" else "Not Found")
          .body(body.toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val result = repo.deleteTask("fake-token", "list_old", "task_done")

    assertTrue(result.isSuccess)
    assertEquals(
      listOf(
        "/tasks/v1/lists/list_old/tasks/task_done",
        "/tasks/v1/lists/list_new/tasks/task_done",
      ),
      deletePaths,
    )
  }

  @Test
  fun `deleteTask succeeds when the task is already gone from every list`() = runBlocking {
    val deletePaths = mutableListOf<String>()
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        val request = chain.request()
        val url = request.url.toString()
        val (code, body) = when {
          request.method == "DELETE" -> {
            deletePaths.add(request.url.encodedPath)
            404 to ""
          }
          url.contains("/users/@me/lists") -> 200 to
            """{"items":[{"id":"list_work","title":"Work"}]}"""
          url.contains("/lists/list_work/tasks") -> 200 to """{"items":[]}"""
          else -> 404 to ""
        }
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(code)
          .message(if (code == 200) "OK" else "Not Found")
          .body(body.toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val result = repo.deleteTask("fake-token", "list_work", "task_done")

    assertTrue(result.isSuccess)
    assertEquals(listOf("/tasks/v1/lists/list_work/tasks/task_done"), deletePaths)
  }

  @Test
  fun `renameTaskList patches the Google task list title`() = runBlocking {
    var capturedRequest: Request? = null
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        capturedRequest = chain.request()
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"id":"list_work","title":"Projects"}""".toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val renamedList = repo.renameTaskList("fake-token", "list_work", "Projects").getOrThrow()

    assertEquals("list_work", renamedList.id)
    assertEquals("Projects", renamedList.name)
    val request = requireNotNull(capturedRequest)
    assertEquals("PATCH", request.method)
    assertEquals(listOf("users", "@me", "lists", "list_work"), request.url.pathSegments.takeLast(4))
    assertEquals("Bearer fake-token", request.header("Authorization"))
    val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
    assertEquals("Projects", org.json.JSONObject(body).getString("title"))
  }

  @Test
  fun `renameTaskList surfaces the Google API error message`() = runBlocking {
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(403)
          .message("Forbidden")
          .body(
            """{"error":{"message":"This task list cannot be renamed"}}"""
              .toResponseBody("application/json".toMediaType()),
          )
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val error = repo.renameTaskList("fake-token", "list_work", "Projects").exceptionOrNull()

    assertTrue(error?.message?.contains("This task list cannot be renamed") == true)
  }

  @Test
  fun `fetchTasks parses subtask parent and position and createTask sends parent query param`() = runBlocking {
    var createdUrl = ""
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        val request = chain.request()
        val url = request.url.toString()
        val bodyJson = when {
          request.method == "POST" -> {
            createdUrl = url
            """
              {
                "id": "sub_created",
                "title": "New subtask",
                "parent": "task_parent",
                "position": "00000000000000000002"
              }
            """.trimIndent()
          }
          url.contains("/users/@me/lists") -> """
            { "items": [ { "id": "list_work", "title": "Work" } ] }
          """.trimIndent()
          url.contains("/lists/list_work/tasks") -> """
            {
              "items": [
                {
                  "id": "task_parent",
                  "title": "Parent task",
                  "status": "needsAction",
                  "position": "00000000000000000001"
                },
                {
                  "id": "task_child",
                  "title": "Child subtask",
                  "status": "needsAction",
                  "parent": "task_parent",
                  "position": "00000000000000000000"
                }
              ]
            }
          """.trimIndent()
          else -> "{}"
        }
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(bodyJson.toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val fetched = repo.fetchTasks("fake-token").getOrThrow()
    val child = fetched.first { it.remoteTaskId == "task_child" }
    assertEquals("task_parent", child.remoteParentTaskId)
    assertEquals("00000000000000000000", child.remotePosition)
    assertTrue(child.isSubtask)

    val created = repo.createTask(
      accessToken = "fake-token",
      title = "New subtask",
      notes = "",
      dueDate = null,
      listId = "list_work",
      parentTaskId = "task_parent",
    ).getOrThrow()
    assertTrue(createdUrl.endsWith("/tasks/v1/lists/list_work/tasks?parent=task_parent"))
    assertEquals("task_parent", created.remoteParentTaskId)
    assertEquals("list_work", created.remoteListId)
  }

  @Test
  fun `fetchTasksAndLists preserves empty lists and parses due time and recurrence`() = runBlocking {
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        val url = chain.request().url.toString()
        val bodyJson = when {
          url.contains("/users/@me/lists") -> """
            {
              "items": [
                { "id": "list_work", "title": "Work" },
                { "id": "list_empty", "title": "Shopping" }
              ]
            }
          """.trimIndent()
          url.contains("/lists/list_work/tasks") -> """
            {
              "items": [
                {
                  "id": "task_recur",
                  "title": "Weekly review",
                  "due": "2026-12-18T14:30:00.000Z",
                  "recurrence": ["RRULE:FREQ=WEEKLY"],
                  "status": "needsAction"
                }
              ]
            }
          """.trimIndent()
          url.contains("/lists/list_empty/tasks") -> "{}"
          else -> "{}"
        }
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(bodyJson.toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val sync = repo.fetchTasksAndLists("fake-token").getOrThrow()
    assertEquals(listOf("Work", "Shopping"), sync.lists.map { it.name })
    val task = sync.tasks.single()
    assertEquals(LocalDate.of(2026, 12, 18), task.dueDate)
    assertEquals(LocalTime.of(14, 30), task.dueTime)
    assertEquals("RRULE:FREQ=WEEKLY", task.recurrenceRule)
    assertTrue(task.isRecurring)
  }

  @Test
  fun `moveTask posts to the destination task list move endpoint`() = runBlocking {
    var capturedRequest: Request? = null
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        capturedRequest = chain.request()
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"id":"task_move","title":"Move me"}""".toResponseBody("application/json".toMediaType()))
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val result = repo.moveTask(
      accessToken = "fake-token",
      fromListId = "list_work",
      taskId = "task_move",
      toListId = "list_personal",
      toListName = "Personal",
    )

    assertTrue(result.isSuccess)
    val request = requireNotNull(capturedRequest)
    assertEquals("POST", request.method)
    assertEquals(
      listOf("tasks", "v1", "lists", "list_work", "tasks", "task_move", "move"),
      request.url.pathSegments,
    )
    assertEquals("list_personal", request.url.queryParameter("destinationTasklist"))
    assertEquals("Bearer fake-token", request.header("Authorization"))
  }

  @Test
  fun `moveTask surfaces the Google API error message`() = runBlocking {
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(400)
          .message("Bad Request")
          .body(
            """{"error":{"message":"Recurrent tasks cannot currently be moved between lists."}}"""
              .toResponseBody("application/json".toMediaType()),
          )
          .build()
      })
      .build()
    val repo = RestGoogleTasksRepository(SmartActionExtractor(), fakeClient)

    val error = repo.moveTask(
      accessToken = "fake-token",
      fromListId = "list_work",
      taskId = "task_move",
      toListId = "list_personal",
      toListName = "Personal",
    ).exceptionOrNull()

    assertTrue(error?.message?.contains("Recurrent tasks cannot currently be moved between lists.") == true)
  }
}
