package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
  @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, COALESCE(dueDateEpochDay, 99999999) ASC, COALESCE(dueTimeSecondOfDay, 86400) ASC, createdAtMillis DESC")
  fun observeAllTasks(): Flow<List<TaskEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(task: TaskEntity): Long

  @Update
  suspend fun update(task: TaskEntity)

  @Query("UPDATE tasks SET listName = :newName WHERE lower(listName) = lower(:oldName)")
  suspend fun renameTaskList(oldName: String, newName: String)

  @Query("DELETE FROM tasks WHERE lower(listName) = lower(:listName)")
  suspend fun deleteTaskList(listName: String)

  @Query("UPDATE tasks SET isCompleted = :completed WHERE id = :taskId")
  suspend fun setCompleted(taskId: Long, completed: Boolean)

  @Query("DELETE FROM tasks WHERE id = :taskId OR parentTaskId = :taskId")
  suspend fun deleteById(taskId: Long)
}
