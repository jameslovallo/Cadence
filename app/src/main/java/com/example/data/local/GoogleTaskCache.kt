package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.parser.SmartActionExtractor
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.absoluteValue

@Entity(tableName = "google_task_cache", primaryKeys = ["remoteListId", "remoteTaskId"])
data class GoogleTaskCacheEntity(
  val remoteListId: String,
  val remoteTaskId: String,
  val title: String,
  val notes: String,
  val dueDateEpochDay: Long?,
  val dueTimeSecondOfDay: Int?,
  val isCompleted: Boolean,
  val listName: String,
  val createdAtMillis: Long,
  val remoteWebLink: String?,
  val remoteParentTaskId: String?,
  val remotePosition: String?,
  val recurrenceRule: String?,
  val lastCompletedDateEpochDay: Long?,
  val lastFailedDateEpochDay: Long?,
) {
  fun toDomain(smartActionExtractor: SmartActionExtractor): TaskItem =
    TaskItem(
      id = -((remoteTaskId.hashCode().toLong().absoluteValue) + 1L),
      title = title,
      notes = notes,
      dueDate = dueDateEpochDay?.let { LocalDate.ofEpochDay(it) },
      dueTime = dueTimeSecondOfDay?.let { LocalTime.ofSecondOfDay(it.toLong()) },
      isCompleted = isCompleted,
      listName = listName,
      createdAtMillis = createdAtMillis,
      smartActions = smartActionExtractor.extractForTask(title, notes),
      remoteTaskId = remoteTaskId,
      remoteListId = remoteListId,
      remoteWebLink = remoteWebLink,
      remoteParentTaskId = remoteParentTaskId,
      remotePosition = remotePosition,
      recurrenceRule = recurrenceRule,
      lastCompletedDate = lastCompletedDateEpochDay?.let { LocalDate.ofEpochDay(it) },
      lastFailedDate = lastFailedDateEpochDay?.let { LocalDate.ofEpochDay(it) },
    )

  companion object {
    fun fromDomain(task: TaskItem): GoogleTaskCacheEntity {
      val remoteListId = requireNotNull(task.remoteListId)
      val remoteTaskId = requireNotNull(task.remoteTaskId)
      return GoogleTaskCacheEntity(
        remoteListId = remoteListId,
        remoteTaskId = remoteTaskId,
        title = task.title,
        notes = task.notes,
        dueDateEpochDay = task.dueDate?.toEpochDay(),
        dueTimeSecondOfDay = task.dueTime?.toSecondOfDay(),
        isCompleted = task.isCompleted,
        listName = task.listName,
        createdAtMillis = task.createdAtMillis,
        remoteWebLink = task.remoteWebLink,
        remoteParentTaskId = task.remoteParentTaskId,
        remotePosition = task.remotePosition,
        recurrenceRule = task.recurrenceRule,
        lastCompletedDateEpochDay = task.lastCompletedDate?.toEpochDay(),
        lastFailedDateEpochDay = task.lastFailedDate?.toEpochDay(),
      )
    }
  }
}

@Entity(tableName = "google_task_lists")
data class GoogleTaskListCacheEntity(
  @androidx.room.PrimaryKey val remoteListId: String,
  val name: String,
) {
  fun toDomain(): TaskListInfo = TaskListInfo(id = remoteListId, name = name, isGoogleList = true)

  companion object {
    fun fromDomain(list: TaskListInfo): GoogleTaskListCacheEntity =
      GoogleTaskListCacheEntity(remoteListId = requireNotNull(list.id), name = list.name)
  }
}

@Dao
interface GoogleTaskCacheDao {
  @Query("SELECT * FROM google_task_cache")
  suspend fun loadTasks(): List<GoogleTaskCacheEntity>

  @Query("SELECT * FROM google_task_lists ORDER BY name")
  suspend fun loadLists(): List<GoogleTaskListCacheEntity>

  @Query("DELETE FROM google_task_cache")
  suspend fun deleteAllTasks()

  @Query("DELETE FROM google_task_lists")
  suspend fun deleteAllLists()

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertTasks(tasks: List<GoogleTaskCacheEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertLists(lists: List<GoogleTaskListCacheEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTask(task: GoogleTaskCacheEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertList(list: GoogleTaskListCacheEntity)

  @Query("UPDATE google_task_cache SET isCompleted = :completed WHERE remoteListId = :remoteListId AND remoteTaskId = :remoteTaskId")
  suspend fun setCompleted(remoteListId: String, remoteTaskId: String, completed: Boolean)

  @Query("UPDATE google_task_cache SET listName = :name WHERE remoteListId = :remoteListId")
  suspend fun renameTaskListTasks(remoteListId: String, name: String)

  @Query("DELETE FROM google_task_cache WHERE remoteListId = :remoteListId")
  suspend fun deleteTaskListTasks(remoteListId: String)

  @Query("DELETE FROM google_task_lists WHERE remoteListId = :remoteListId")
  suspend fun deleteTaskList(remoteListId: String)

  @Query(
    "DELETE FROM google_task_cache WHERE remoteListId = :remoteListId " +
      "AND (remoteTaskId = :remoteTaskId OR remoteParentTaskId = :remoteTaskId)",
  )
  suspend fun deleteTask(remoteListId: String, remoteTaskId: String)

  @Query(
    "UPDATE google_task_cache SET remoteListId = :toListId, listName = :toListName " +
      "WHERE remoteListId = :fromListId AND (remoteTaskId = :taskId OR remoteParentTaskId = :taskId)",
  )
  suspend fun moveTask(fromListId: String, taskId: String, toListId: String, toListName: String)

  @Transaction
  suspend fun replaceSnapshot(
    tasks: List<GoogleTaskCacheEntity>,
    lists: List<GoogleTaskListCacheEntity>,
  ) {
    deleteAllTasks()
    deleteAllLists()
    if (tasks.isNotEmpty()) insertTasks(tasks)
    if (lists.isNotEmpty()) insertLists(lists)
  }
}