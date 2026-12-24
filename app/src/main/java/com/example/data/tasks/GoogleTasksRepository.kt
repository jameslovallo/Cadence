package com.example.data.tasks

import com.example.data.local.GoogleTaskCacheDao
import com.example.data.local.GoogleTaskCacheEntity
import com.example.data.local.GoogleTaskListCacheEntity
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.TaskNotesCodec
import com.example.domain.parser.SmartActionExtractor
import com.example.domain.time.AppClock
import com.example.domain.time.SystemAppClock
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class GoogleTasksSyncResult(
  val tasks: List<TaskItem>,
  val lists: List<TaskListInfo>,
)

interface GoogleTasksRepository {
  suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>>
  suspend fun loadCachedTasksAndLists(): GoogleTasksSyncResult? = null
  suspend fun fetchTasksAndLists(accessToken: String): Result<GoogleTasksSyncResult> =
    fetchTasks(accessToken).map { tasks ->
      val lists = tasks
        .filter { !it.remoteListId.isNullOrBlank() || it.listName.isNotBlank() }
        .distinctBy { it.remoteListId ?: it.listName }
        .map { TaskListInfo(id = it.remoteListId, name = it.listName.ifBlank { "Google Tasks" }, isGoogleList = true) }
      GoogleTasksSyncResult(tasks = tasks, lists = lists)
    }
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
    listId: String = "@default",
    parentTaskId: String? = null,
    listName: String? = null,
  ): Result<TaskItem>
  suspend fun updateTask(
    accessToken: String,
    listId: String,
    taskId: String,
    title: String,
    notes: String,
    dueDate: LocalDate?,
    isCompleted: Boolean? = null,
    listName: String? = null,
  ): Result<TaskItem> = Result.failure(UnsupportedOperationException())
  suspend fun moveTask(
    accessToken: String,
    fromListId: String,
    taskId: String,
    toListId: String,
    toListName: String,
  ): Result<Unit> = Result.failure(UnsupportedOperationException())
  suspend fun createTaskList(
    accessToken: String,
    title: String,
  ): Result<TaskListInfo> = Result.failure(UnsupportedOperationException())
  suspend fun renameTaskList(
    accessToken: String,
    listId: String,
    title: String,
  ): Result<TaskListInfo> = Result.failure(UnsupportedOperationException())
  suspend fun deleteTaskList(
    accessToken: String,
    listId: String,
  ): Result<Unit> = Result.failure(UnsupportedOperationException())
}

class GoogleTasksAuthorizationException(message: String) : IOException(message)

class RestGoogleTasksRepository(
  private val smartActionExtractor: SmartActionExtractor,
  private val client: OkHttpClient = OkHttpClient(),
  private val cacheDao: GoogleTaskCacheDao? = null,
  private val appClock: AppClock = SystemAppClock,
) : GoogleTasksRepository {

  override suspend fun fetchTasks(accessToken: String): Result<List<TaskItem>> =
    fetchTasksAndLists(accessToken).map { it.tasks }

  override suspend fun fetchTasksAndLists(accessToken: String): Result<GoogleTasksSyncResult> =
    withContext(Dispatchers.IO) {
      val result = runCatching {
        val allTasks = mutableListOf<TaskItem>()
        val allLists = mutableListOf<TaskListInfo>()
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
              allLists.add(TaskListInfo(id = listId, name = listTitle, isGoogleList = true))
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
                    val rawNotes = taskObj.optString("notes", "").trim()
                    val parsedNotes = TaskNotesCodec.parse(rawNotes)
                    val status = taskObj.optString("status", "needsAction")
                    val isCompleted = status == "completed"
                    val dueRaw = taskObj.optString("due", "")
                    val dueDate = parseGoogleTasksDueDate(dueRaw)
                    val dueTime = parsedNotes.metadata.dueTime ?: parseGoogleTasksDueTime(dueRaw)
                    val updatedRaw = taskObj.optString("updated", "")
                    val updatedMillis = runCatching { Instant.parse(updatedRaw).toEpochMilli() }
                      .getOrDefault(appClock.nowMillis())
                    val webLink = taskObj.optString("webViewLink", "").ifBlank { null }
                    val parentTaskId = taskObj.optString("parent", "").ifBlank { null }
                    val position = taskObj.optString("position", "").ifBlank { null }
                    val recurrenceRule = parsedNotes.metadata.recurrenceRule ?: parseGoogleTasksRecurrence(taskObj)

                    allTasks.add(
                      TaskItem(
                        id = -((taskId.hashCode().toLong().absoluteValue) + 1L),
                        title = title,
                        notes = parsedNotes.userNotes,
                        dueDate = dueDate,
                        dueTime = dueTime,
                        isCompleted = isCompleted,
                        listName = listTitle,
                        createdAtMillis = updatedMillis,
                        smartActions = smartActionExtractor.extractForTask(title, parsedNotes.userNotes),
                        remoteTaskId = taskId,
                        remoteListId = listId,
                        remoteWebLink = webLink,
                        remoteParentTaskId = parentTaskId,
                        remotePosition = position,
                        recurrenceRule = recurrenceRule,
                        lastCompletedDate = parsedNotes.metadata.lastCompletedDate,
                        streakCount = parsedNotes.metadata.streakCount,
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

        val sortedTasks = allTasks.sortedWith(
          compareBy<TaskItem> { it.isCompleted }
            .thenBy { it.dueDate ?: LocalDate.MAX }
            .thenBy { it.dueTime ?: LocalTime.MAX }
            .thenByDescending { it.createdAtMillis }
        )
        GoogleTasksSyncResult(
          tasks = sortedTasks,
          lists = allLists.distinctBy { it.id ?: it.name },
        )
      }
      result.getOrNull()?.let { fetched ->
        runCatching { cacheSnapshot(fetched) }
      }
      result
    }

  override suspend fun loadCachedTasksAndLists(): GoogleTasksSyncResult? = withContext(Dispatchers.IO) {
    val dao = cacheDao ?: return@withContext null
    val lists = dao.loadLists().map { it.toDomain() }
    val tasks = dao.loadTasks().map { it.toDomain(smartActionExtractor) }
    GoogleTasksSyncResult(tasks = tasks, lists = lists)
  }

  override suspend fun setTaskCompleted(
    accessToken: String,
    listId: String,
    taskId: String,
    completed: Boolean,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    val result = runCatching {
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
    if (result.isSuccess) {
      runCatching { cacheDao?.setCompleted(listId, taskId, completed) }
    }
    result
  }

  override suspend fun deleteTask(
    accessToken: String,
    listId: String,
    taskId: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    var resolvedListId = listId
    val result = runCatching {
      if (sendDeleteTask(accessToken, listId, taskId)) return@runCatching
      // A 404 can mean the task is already gone, or that it was moved to another list while
      // the app still had the old list cached. Look for the task before treating it as gone.
      val currentListId = findTaskListId(accessToken, taskId)
      if (currentListId != null && currentListId != listId) {
        if (!sendDeleteTask(accessToken, currentListId, taskId)) {
          throw requestError("delete", 404)
        }
        resolvedListId = currentListId
      }
    }
    if (result.isSuccess) {
      runCatching { cacheDao?.deleteTask(listId, taskId) }
      if (resolvedListId != listId) {
        runCatching { cacheDao?.deleteTask(resolvedListId, taskId) }
      }
    }
    result
  }

  /** Sends DELETE and returns false on 404 so the caller can check other lists. */
  private fun sendDeleteTask(accessToken: String, listId: String, taskId: String): Boolean {
    val request = Request.Builder()
      .url("$BASE_URL/lists/$listId/tasks/$taskId")
      .header("Authorization", "Bearer $accessToken")
      .delete()
      .build()
    client.newCall(request).execute().use { response ->
      if (response.isSuccessful) return true
      if (response.code == 404) return false
      throw requestError("delete", response.code)
    }
  }

  private fun findTaskListId(accessToken: String, taskId: String): String? {
    var listPageToken: String? = null
    do {
      val listsJson = executeGet(
        url = withPageToken("$BASE_URL/users/@me/lists?maxResults=100", listPageToken),
        accessToken = accessToken,
      )
      val listsArray = listsJson.optJSONArray("items") ?: break
      for (i in 0 until listsArray.length()) {
        val listId = listsArray.optJSONObject(i)
          ?.optString("id")
          ?.takeIf { it.isNotBlank() }
          ?: continue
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
              val itemId = tasksArray.optJSONObject(j)?.optString("id") ?: continue
              if (itemId == taskId) return listId
            }
          }
          taskPageToken = tasksJson.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (taskPageToken != null)
      }
      listPageToken = listsJson.optString("nextPageToken").takeIf { it.isNotBlank() }
    } while (listPageToken != null)
    return null
  }

  override suspend fun createTask(
    accessToken: String,
    title: String,
    notes: String,
    dueDate: LocalDate?,
    listId: String,
    parentTaskId: String?,
    listName: String?,
  ): Result<TaskItem> = withContext(Dispatchers.IO) {
    val result = runCatching {
      val payload = JSONObject().apply {
        put("title", title)
        if (notes.isNotBlank()) put("notes", notes)
        if (dueDate != null) put("due", "${dueDate}T00:00:00.000Z")
      }
      val url = "$BASE_URL/lists/$listId/tasks".toHttpUrl().newBuilder().apply {
        if (!parentTaskId.isNullOrBlank()) addQueryParameter("parent", parentTaskId)
      }.build()
      val request = Request.Builder()
        .url(url)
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
        val parsedNotes = TaskNotesCodec.parse(notes)
        TaskItem(
          id = -((taskId.hashCode().toLong().absoluteValue) + 1L),
          title = title,
          notes = parsedNotes.userNotes,
          dueDate = dueDate,
          dueTime = parsedNotes.metadata.dueTime,
          isCompleted = false,
          listName = listName?.takeIf { it.isNotBlank() } ?: "Google Tasks",
          createdAtMillis = appClock.nowMillis(),
          smartActions = smartActionExtractor.extractForTask(title, parsedNotes.userNotes),
          remoteTaskId = taskId,
          remoteListId = listId,
          remoteWebLink = obj.optString("webViewLink", "").ifBlank { null },
          remoteParentTaskId = parentTaskId,
          remotePosition = obj.optString("position", "").ifBlank { null },
          recurrenceRule = parsedNotes.metadata.recurrenceRule,
          lastCompletedDate = parsedNotes.metadata.lastCompletedDate,
          streakCount = parsedNotes.metadata.streakCount,
        )
      }
    }
    cacheTaskResult(result)
  }

  override suspend fun updateTask(
    accessToken: String,
    listId: String,
    taskId: String,
    title: String,
    notes: String,
    dueDate: LocalDate?,
    isCompleted: Boolean?,
    listName: String?,
  ): Result<TaskItem> = withContext(Dispatchers.IO) {
    val result = runCatching {
      val payload = JSONObject().apply {
        put("title", title)
        put("notes", notes)
        if (dueDate != null) {
          put("due", "${dueDate}T00:00:00.000Z")
        } else {
          put("due", JSONObject.NULL)
        }
        if (isCompleted != null) {
          put("status", if (isCompleted) "completed" else "needsAction")
          if (!isCompleted) {
            put("completed", JSONObject.NULL)
          }
        }
      }
      val request = Request.Builder()
        .url("$BASE_URL/lists/$listId/tasks/$taskId")
        .header("Authorization", "Bearer $accessToken")
        .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { response ->
        val bodyStr = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw requestError("update", response.code)
        }
        val obj = JSONObject(bodyStr)
        val parsedNotes = TaskNotesCodec.parse(obj.optString("notes", notes))
        val completed = obj.optString("status", "needsAction") == "completed"
        TaskItem(
          id = -((taskId.hashCode().toLong().absoluteValue) + 1L),
          title = title,
          notes = parsedNotes.userNotes,
          dueDate = dueDate,
          dueTime = parsedNotes.metadata.dueTime,
          isCompleted = completed,
          listName = listName?.takeIf { it.isNotBlank() } ?: "Google Tasks",
          createdAtMillis = appClock.nowMillis(),
          smartActions = smartActionExtractor.extractForTask(title, parsedNotes.userNotes),
          remoteTaskId = taskId,
          remoteListId = listId,
          remoteWebLink = obj.optString("webViewLink", "").ifBlank { null },
          remoteParentTaskId = obj.optString("parent", "").ifBlank { null },
          remotePosition = obj.optString("position", "").ifBlank { null },
          recurrenceRule = parsedNotes.metadata.recurrenceRule,
          lastCompletedDate = parsedNotes.metadata.lastCompletedDate,
          streakCount = parsedNotes.metadata.streakCount,
        )
      }
    }
    cacheTaskResult(result)
  }

  override suspend fun moveTask(
    accessToken: String,
    fromListId: String,
    taskId: String,
    toListId: String,
    toListName: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    val result = runCatching {
      val url = BASE_URL.toHttpUrl().newBuilder()
        .addPathSegment("lists")
        .addPathSegment(fromListId)
        .addPathSegment("tasks")
        .addPathSegment(taskId)
        .addPathSegment("move")
        .addQueryParameter("destinationTasklist", toListId)
        .build()
      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .post(ByteArray(0).toRequestBody(null))
        .build()
      client.newCall(request).execute().use { response ->
        val bodyStr = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw requestError("move", response.code, bodyStr)
        }
      }
    }
    if (result.isSuccess) {
      runCatching {
        cacheDao?.moveTask(
          fromListId = fromListId,
          taskId = taskId,
          toListId = toListId,
          toListName = toListName.trim().ifBlank { "Google Tasks" },
        )
      }
    }
    result
  }

  override suspend fun createTaskList(
    accessToken: String,
    title: String,
  ): Result<TaskListInfo> = withContext(Dispatchers.IO) {
    val result = runCatching {
      val payload = JSONObject().apply { put("title", title.trim()) }
      val request = Request.Builder()
        .url("$BASE_URL/users/@me/lists")
        .header("Authorization", "Bearer $accessToken")
        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { response ->
        val bodyStr = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw requestError("create list", response.code)
        }
        val obj = JSONObject(bodyStr)
        val id = obj.getString("id")
        val resolvedTitle = obj.optString("title", title).ifBlank { title.trim() }
        TaskListInfo(id = id, name = resolvedTitle, isGoogleList = true)
      }
    }
    result.getOrNull()?.let { list ->
      runCatching { cacheDao?.upsertList(GoogleTaskListCacheEntity.fromDomain(list)) }
    }
    result
  }

  override suspend fun renameTaskList(
    accessToken: String,
    listId: String,
    title: String,
  ): Result<TaskListInfo> = withContext(Dispatchers.IO) {
    val result = runCatching {
      val url = BASE_URL.toHttpUrl().newBuilder()
        .addPathSegment("users")
        .addPathSegment("@me")
        .addPathSegment("lists")
        .addPathSegment(listId)
        .build()
      val payload = JSONObject().put("title", title.trim())
      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .build()
      client.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw requestError("rename list", response.code, body)
        }
        val obj = JSONObject(body)
        TaskListInfo(
          id = obj.optString("id").takeIf { it.isNotBlank() } ?: listId,
          name = obj.optString("title").ifBlank { title.trim() },
          isGoogleList = true,
        )
      }
    }
    result.getOrNull()?.let { renamedList ->
      runCatching {
        cacheDao?.upsertList(GoogleTaskListCacheEntity.fromDomain(renamedList))
        cacheDao?.renameTaskListTasks(listId, renamedList.name)
      }
    }
    result
  }

  override suspend fun deleteTaskList(
    accessToken: String,
    listId: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    val result = runCatching {
      val url = BASE_URL.toHttpUrl().newBuilder()
        .addPathSegment("users")
        .addPathSegment("@me")
        .addPathSegment("lists")
        .addPathSegment(listId)
        .build()
      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .delete()
        .build()
      client.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          throw requestError("delete list", response.code, body)
        }
      }
    }
    if (result.isSuccess) {
      runCatching {
        cacheDao?.deleteTaskListTasks(listId)
        cacheDao?.deleteTaskList(listId)
      }
    }
    result
  }

  private suspend fun cacheSnapshot(snapshot: GoogleTasksSyncResult) {
    val dao = cacheDao ?: return
    dao.replaceSnapshot(
      tasks = snapshot.tasks.mapNotNull { task ->
        if (task.remoteListId.isNullOrBlank() || task.remoteTaskId.isNullOrBlank()) null
        else GoogleTaskCacheEntity.fromDomain(task)
      },
      lists = snapshot.lists.mapNotNull { list ->
        if (list.id.isNullOrBlank()) null else GoogleTaskListCacheEntity.fromDomain(list)
      },
    )
  }

  private suspend fun cacheTaskResult(result: Result<TaskItem>): Result<TaskItem> {
    result.getOrNull()?.let { task ->
      runCatching {
        val dao = cacheDao ?: return@runCatching
        dao.upsertTask(GoogleTaskCacheEntity.fromDomain(task))
        val listId = task.remoteListId
        if (!listId.isNullOrBlank()) {
          dao.upsertList(GoogleTaskListCacheEntity(remoteListId = listId, name = task.listName))
        }
      }
    }
    return result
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

  private fun requestError(operation: String, statusCode: Int, responseBody: String? = null): IOException {
    if (statusCode == 401) {
      return GoogleTasksAuthorizationException(
        "Google Tasks access expired or was revoked. Reconnecting to Google…",
      )
    }
    val apiMessage = responseBody?.let { body ->
      runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
    }
    return IOException("Google Tasks $operation failed ($statusCode)${apiMessage?.let { ": $it" } ?: "."}")
  }

  private fun withPageToken(url: String, pageToken: String?): String =
    url.toHttpUrl().newBuilder().apply {
      if (pageToken != null) addQueryParameter("pageToken", pageToken)
    }.build().toString()

  private fun parseGoogleTasksDueDate(dueRaw: String): LocalDate? {
    if (dueRaw.length < 10) return null
    return runCatching { LocalDate.parse(dueRaw.substring(0, 10)) }.getOrNull()
  }

  private fun parseGoogleTasksDueTime(dueRaw: String): LocalTime? {
    if (dueRaw.isBlank()) return null
    val parsed = runCatching { OffsetDateTime.parse(dueRaw).toLocalTime() }.getOrNull() ?: return null
    return if (parsed == LocalTime.MIDNIGHT) null else parsed
  }

  private fun parseGoogleTasksRecurrence(taskObj: JSONObject): String? {
    val array = taskObj.optJSONArray("recurrence")
    if (array != null && array.length() > 0) {
      val first = array.optString(0).trim()
      if (first.isNotEmpty()) return first
    }
    val stringValue = taskObj.optString("recurrence", "")
      .ifBlank { taskObj.optString("recurrenceRule", "") }
      .ifBlank { taskObj.optString("rrule", "") }
      .trim()
    if (stringValue.isNotEmpty() && stringValue != "null") return stringValue
    if (taskObj.optBoolean("isRecurring", false) || taskObj.optBoolean("recurring", false)) {
      return "Recurring"
    }
    return null
  }

  companion object {
    const val GOOGLE_TASKS_SCOPE = "https://www.googleapis.com/auth/tasks"
    private const val BASE_URL = "https://tasks.googleapis.com/tasks/v1"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}
