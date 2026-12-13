package com.example.data.local

import com.example.domain.model.TaskItem
import com.example.domain.parser.SmartActionExtractor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface TaskRepository {
  fun observeTasks(): Flow<List<TaskItem>>
  suspend fun upsertTask(task: TaskItem): Long
  suspend fun setCompleted(taskId: Long, completed: Boolean)
  suspend fun deleteTask(taskId: Long)
}

class RoomTaskRepository(
  private val taskDao: TaskDao,
  private val smartActionExtractor: SmartActionExtractor,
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

  override suspend fun upsertTask(task: TaskItem): Long {
    return taskDao.upsert(TaskEntity.fromDomain(task))
  }

  override suspend fun setCompleted(taskId: Long, completed: Boolean) {
    taskDao.setCompleted(taskId, completed)
  }

  override suspend fun deleteTask(taskId: Long) {
    taskDao.deleteById(taskId)
  }
}
