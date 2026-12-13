package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [TaskEntity::class], version = 1, exportSchema = false)
abstract class CadenceDatabase : RoomDatabase() {
  abstract fun taskDao(): TaskDao

  companion object {
    @Volatile private var instance: CadenceDatabase? = null

    fun getInstance(context: Context): CadenceDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          CadenceDatabase::class.java,
          "cadence.db",
        ).build().also { instance = it }
      }
    }
  }
}
