package com.example.data.tasks

import com.example.domain.model.TaskItem
import com.example.domain.parser.SmartActionExtractor
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

interface GoogleTasksRepository {
  suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>>
  suspend fun setTaskCompleted(
    accessToken: String,
    listId: String,
    taskId: String,
    completed: Boolean,
  ): Result<Unit>
  suspend fun deleteTask(
    accessToken: String,
    listId: String,
    taskId: String,
  ): Result<Unit>
  suspend fun createTask(
    accessToken: String,
    title: String,
    notes: String,
    dueDate: LocalDate?,
  ): Result<TaskItem>
}

class GoogleTasksAuthorizationException(message: String) : IOException(message)

class RestGoogleTasksRepository(
  private val smartActionExtractor: SmartActionExtractor,
  private val client: OkHttpClient = OkHttpClient(),
) : GoogleTasksRepository {

  override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val allTasks = mutableListOf<TaskItem>()
        var listPageToken: String? = null

        do {
          val listsJson = executeGet(
            url = withPageToken("$BASE_URL/users/@me/lists?maxResults=100", listPageToken),
            accessToken = accessToken,
          )
          val listsArray = listsJson.optJSONArray("items")
          if (listsArray != null) {
            for (i in 0 until listsArray.length()) {
              val listObj = listsArray.optJSONObject(i) ?: continue
              val listId = listObj.optString("id").takeIf { it.isNotBlank() } ?: continue
              val listTitle = listObj.optString("title", "Google Tasks").ifBlank { "Google Tasks" }
              var taskPageToken: String? = null

              do {
                val tasksJson = executeGet(
                  url = withPageToken(
                    "$BASE_URL/lists/$listId/tasks?showCompleted=true&showHidden=true&maxResults=100",
                    taskPageToken,
                  ),
                  accessToken = accessToken,
                )
                val tasksArray = tasksJson.optJSONArray("items")
                if (tasksArray != null) {
                  for (j in 0 until tasksArray.length()) {
                    val taskObj = tasksArray.optJSONObject(j) ?: continue
                    val taskId = taskObj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val title = taskObj.optString("title").trim()
                    if (title.isEmpty()) continue
                    val notes = taskObj.optString("notes", "").trim()
                    val status = taskObj.optString("status", "needsAction")
                    val isCompleted = status == "completed"
                    val dueRaw = taskObj.optString("due", "")
                    val dueDate = parseGoogleTasksDueDate(dueRaw)
                    val updatedRaw = taskObj.optString("updated", "")
                    val updatedMillis = runCatching { Instant.parse(updatedRaw).toEpochMilli() }
                      .getOrDefault(System.currentTimeMillis())
                    val webLink = taskObj.optString("webViewLink", "").ifBlank { null }

                    allTasks.add(
                      TaskItem(
                        id = -((taskId.hashCode().toLong().absoluteValue) + 1L),
                        title = title,
                        notes = notes,
                        dueDate = dueDate,
                        dueTime = null,
                        isCompleted = isCompleted,
                        listName = listTitle,
                        createdAtMillis = updatedMillis,
                        smartActions = smartActionExtractor.extractForTask(title, notes),
                        remoteTaskId = taskId,
                        remoteListId = listId,
                        remoteWebLink = webLink,
                      )
                    )
                  }
                }
                taskPageToken = tasksJson.optString("nextPageToken").takeIf { it.isNotBlank() }
              } while (taskPageToken != null)
            }
          }
          listPageToken = listsJson.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (listPageToken != null)

        allTasks.sortedWith(
          compareBy<TaskItem> { it.isCompleted }
            .thenBy { it.dueDate ?: LocalDate.MAX }
            .thenByDescending { it.createdAtMillis }
        )
      }
    }

  override suspend fun setTaskCompleted(
    accessToken: String,
    listId: String,
    taskId: String,
    completed: Boolean,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = JSONObject().apply {
        put("status", if (completed) "completed" else "needsAction")
        if (!completed) {
          put("completed", JSONObject.NULL)
        }
      }
      val request = Request.Builder()
        .url("$BASE_URL/lists/$listId/tasks/$taskId")
        .header("Authorization", "Bearer $accessToken")
        .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          throw requestError("update", response.code)
        }
      }
    }
  }

  override suspend fun deleteTask(
    accessToken: String,
    listId: String,
    taskId: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val request = Request.Builder()
        .url("$BASE_URL/lists/$listId/tasks/$taskId")
        .header("Authorization", "Bearer $accessToken")
        .delete()
        .build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          throw requestError("delete", response.code)
        }
      }
    }
  }

  override suspend fun createTask(
    accessToken: String,
    title: String,
    notes: String,
    dueDate: LocalDate?,
  ): Result<TaskItem> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = JSONObject().apply {
        put("title", title)
        if (notes.isNotBlank()) put("notes", notes)
        if (dueDate != null) put("due", "${dueDate}T00:00:00.000Z")
      }
      val request = Request.Builder()
        .url("$BASE_URL/lists/@default/tasks")
        .header("Authorization", "Bearer $accessToken")
        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { response ->
        val bodyStr = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw requestError("create", response.code)
        }
        val obj = JSONObject(bodyStr)
        val taskId = obj.getString("id")
        TaskItem(
          id = -((taskId.hashCode().toLong().absoluteValue) + 1L),
          title = title,
          notes = notes,
          dueDate = dueDate,
          dueTime = null,
          isCompleted = false,
          listName = "Google Tasks",
          createdAtMillis = System.currentTimeMillis(),
          smartActions = smartActionExtractor.extractForTask(title, notes),
          remoteTaskId = taskId,
          remoteListId = "@default",
          remoteWebLink = obj.optString("webViewLink", "").ifBlank { null },
        )
      }
    }
  }

  private fun executeGet(url: String, accessToken: String): JSONObject {
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $accessToken")
      .get()
      .build()
    client.newCall(request).execute().use { response ->
      val body = response.body?.string().orEmpty()
      if (!response.isSuccessful) {
        throw requestError("API request", response.code)
      }
      return JSONObject(body)
    }
  }

  private fun requestError(operation: String, statusCode: Int): IOException =
    if (statusCode == 401) {
      GoogleTasksAuthorizationException(
        "Google Tasks access expired or was revoked. Reconnecting to Google…",
      )
    } else {
      IOException("Google Tasks $operation failed ($statusCode).")
    }

  private fun withPageToken(url: String, pageToken: String?): String =
    url.toHttpUrl().newBuilder().apply {
      if (pageToken != null) addQueryParameter("pageToken", pageToken)
    }.build().toString()

  private fun parseGoogleTasksDueDate(dueRaw: String): LocalDate? {
    if (dueRaw.length < 10) return null
    return runCatching { LocalDate.parse(dueRaw.substring(0, 10)) }.getOrNull()
  }

  companion object {
    const val GOOGLE_TASKS_SCOPE = "https://www.googleapis.com/auth/tasks"
    private const val BASE_URL = "https://tasks.googleapis.com/tasks/v1"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}
