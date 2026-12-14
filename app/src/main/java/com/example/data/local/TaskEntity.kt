package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.TaskItem
import java.time.LocalDate
import java.time.LocalTime

@Entity(
  tableName = "tasks",
  indices = [Index(value = ["parentTaskId"])],
)
data class TaskEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val notes: String = "",
  val dueDateEpochDay: Long? = null,
  val dueTimeSecondOfDay: Int? = null,
  val isCompleted: Boolean = false,
  val listName: String = "My Tasks",
  val createdAtMillis: Long = System.currentTimeMillis(),
  val parentTaskId: Long? = null,
  val recurrenceRule: String? = null,
) {
  fun toDomain(): TaskItem =
    TaskItem(
      id = id,
      title = title,
      notes = notes,
      dueDate = dueDateEpochDay?.let { LocalDate.ofEpochDay(it) },
      dueTime = dueTimeSecondOfDay?.let { LocalTime.ofSecondOfDay(it.toLong()) },
      isCompleted = isCompleted,
      listName = listName,
      createdAtMillis = createdAtMillis,
      parentTaskId = parentTaskId,
      recurrenceRule = recurrenceRule,
    )

  companion object {
    fun fromDomain(item: TaskItem): TaskEntity =
      TaskEntity(
        id = item.id,
        title = item.title,
        notes = item.notes,
        dueDateEpochDay = item.dueDate?.toEpochDay(),
        dueTimeSecondOfDay = item.dueTime?.toSecondOfDay(),
        isCompleted = item.isCompleted,
        listName = item.listName,
        createdAtMillis = item.createdAtMillis,
        parentTaskId = item.parentTaskId,
        recurrenceRule = item.recurrenceRule,
      )
  }
}
