package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import com.example.domain.model.CalendarAccountInfo

@Entity(tableName = "calendar_accounts")
data class CalendarAccountEntity(
  @PrimaryKey val id: Long,
  val displayName: String,
  val accountName: String,
  val colorInt: Int,
  val googleCalendarId: String? = null,
  val isPrimary: Boolean = false,
  val canEdit: Boolean = true,
) {
  fun toDomain(isVisible: Boolean): CalendarAccountInfo =
    CalendarAccountInfo(
      id = id,
      displayName = displayName,
      accountName = accountName,
      colorInt = colorInt,
      isVisible = isVisible,
      googleCalendarId = googleCalendarId,
      isPrimary = isPrimary,
      canEdit = canEdit,
    )

  companion object {
    fun fromDomain(account: CalendarAccountInfo): CalendarAccountEntity =
      CalendarAccountEntity(
        id = account.id,
        displayName = account.displayName,
        accountName = account.accountName,
        colorInt = account.colorInt,
        googleCalendarId = account.googleCalendarId,
        isPrimary = account.isPrimary,
        canEdit = account.canEdit,
      )
  }
}

@Dao
interface CalendarAccountDao {
  @Query("SELECT * FROM calendar_accounts")
  suspend fun loadCalendars(): List<CalendarAccountEntity>

  @Query("DELETE FROM calendar_accounts")
  suspend fun deleteAll()

  @Query("DELETE FROM calendar_accounts WHERE id = :calendarId")
  suspend fun deleteById(calendarId: Long)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(calendars: List<CalendarAccountEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(calendar: CalendarAccountEntity)

  @Transaction
  suspend fun replaceAll(calendars: List<CalendarAccountEntity>) {
    deleteAll()
    if (calendars.isNotEmpty()) insertAll(calendars)
  }
}
