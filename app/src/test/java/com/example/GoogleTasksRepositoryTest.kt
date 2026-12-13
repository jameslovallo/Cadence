package com.example

import com.example.data.tasks.RestGoogleTasksRepository
import com.example.domain.model.SmartAction
import com.example.domain.parser.SmartActionExtractor
import java.time.LocalDate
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
}
