package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
  tableName = "google_task_schedules",
  primaryKeys = ["remoteListId", "remoteTaskId"],
)
data class GoogleTaskScheduleEntity(
  val remoteListId: String,
  val remoteTaskId: String,
  val dueTimeSecondOfDay: Int,
)

@Dao
interface GoogleTaskScheduleDao {
  @Query("SELECT * FROM google_task_schedules")
  fun observeAll(): Flow<List<GoogleTaskScheduleEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(schedule: GoogleTaskScheduleEntity)

  @Query("DELETE FROM google_task_schedules WHERE remoteListId = :remoteListId AND remoteTaskId = :remoteTaskId")
  suspend fun delete(remoteListId: String, remoteTaskId: String)
}