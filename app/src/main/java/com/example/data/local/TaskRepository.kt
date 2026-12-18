package com.example.data.local

import com.example.domain.model.TaskItem
import com.example.domain.parser.SmartActionExtractor
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

interface TaskRepository {
  fun observeTasks(): Flow<List<TaskItem>>
  fun observeGoogleTaskDueTimes(): Flow<Map<Pair<String, String>, LocalTime>> = flowOf(emptyMap())
  suspend fun saveGoogleTaskDueTime(remoteListId: String, remoteTaskId: String, dueTime: LocalTime?) = Unit
  suspend fun upsertTask(task: TaskItem): Long
  suspend fun renameTaskList(oldName: String, newName: String) = Unit
  suspend fun deleteTaskList(listName: String) = Unit
  suspend fun setCompleted(taskId: Long, completed: Boolean)
  suspend fun deleteTask(taskId: Long)
}

class RoomTaskRepository(
  private val taskDao: TaskDao,
  private val smartActionExtractor: SmartActionExtractor,
  private val googleTaskScheduleDao: GoogleTaskScheduleDao,
) : TaskRepository {

  override fun observeTasks(): Flow<List<TaskItem>> =
    taskDao.observeAllTasks().map { entities ->
      entities.map { entity ->
        val domain = entity.toDomain()
        domain.copy(
          smartActions = smartActionExtractor.extractForTask(domain.title, domain.notes)
        )
      }
    }

  override fun observeGoogleTaskDueTimes(): Flow<Map<Pair<String, String>, LocalTime>> {
    return googleTaskScheduleDao.observeAll().map { schedules ->
      schedules.associate { schedule ->
        (schedule.remoteListId to schedule.remoteTaskId) to
          LocalTime.ofSecondOfDay(schedule.dueTimeSecondOfDay.toLong())
      }
    }
  }

  override suspend fun saveGoogleTaskDueTime(
    remoteListId: String,
    remoteTaskId: String,
    dueTime: LocalTime?,
  ) {
    if (dueTime == null) {
      googleTaskScheduleDao.delete(remoteListId, remoteTaskId)
    } else {
      googleTaskScheduleDao.upsert(
        GoogleTaskScheduleEntity(
          remoteListId = remoteListId,
          remoteTaskId = remoteTaskId,
          dueTimeSecondOfDay = dueTime.toSecondOfDay(),
        ),
      )
    }
  }

  override suspend fun upsertTask(task: TaskItem): Long {
    return taskDao.upsert(TaskEntity.fromDomain(task))
  }

  override suspend fun renameTaskList(oldName: String, newName: String) {
    taskDao.renameTaskList(oldName, newName)
  }

  override suspend fun deleteTaskList(listName: String) {
    taskDao.deleteTaskList(listName)
  }

  override suspend fun setCompleted(taskId: Long, completed: Boolean) {
    taskDao.setCompleted(taskId, completed)
  }

  override suspend fun deleteTask(taskId: Long) {
    taskDao.deleteById(taskId)
  }
}
