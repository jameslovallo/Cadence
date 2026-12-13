package com.example.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "cadence_preferences")

data class UserPreferences(
  val showCompletedTasks: Boolean = true,
  val use24HourFormat: Boolean = false,
  val showWeekNumbers: Boolean = false,
  val hiddenCalendarIds: Set<Long> = emptySet(),
  val hasDismissedContactsPrompt: Boolean = false,
)

class UserPreferencesRepository(private val context: Context) {

  val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
    UserPreferences(
      showCompletedTasks = prefs[KEY_SHOW_COMPLETED_TASKS] ?: true,
      use24HourFormat = prefs[KEY_USE_24H_FORMAT] ?: false,
      showWeekNumbers = prefs[KEY_SHOW_WEEK_NUMBERS] ?: false,
      hiddenCalendarIds = prefs[KEY_HIDDEN_CALENDAR_IDS]
        ?.mapNotNull { it.toLongOrNull() }
        ?.toSet()
        ?: emptySet(),
      hasDismissedContactsPrompt = prefs[KEY_DISMISSED_CONTACTS_PROMPT] ?: false,
    )
  }

  suspend fun setShowCompletedTasks(show: Boolean) {
    context.dataStore.edit { it[KEY_SHOW_COMPLETED_TASKS] = show }
  }

  suspend fun setUse24HourFormat(use24h: Boolean) {
    context.dataStore.edit { it[KEY_USE_24H_FORMAT] = use24h }
  }

  suspend fun setShowWeekNumbers(show: Boolean) {
    context.dataStore.edit { it[KEY_SHOW_WEEK_NUMBERS] = show }
  }

  suspend fun toggleCalendarVisibility(calendarId: Long) {
    context.dataStore.edit { prefs ->
      val current = prefs[KEY_HIDDEN_CALENDAR_IDS]?.toMutableSet() ?: mutableSetOf()
      val key = calendarId.toString()
      if (!current.add(key)) {
        current.remove(key)
      }
      prefs[KEY_HIDDEN_CALENDAR_IDS] = current
    }
  }

  suspend fun dismissContactsPrompt() {
    context.dataStore.edit { it[KEY_DISMISSED_CONTACTS_PROMPT] = true }
  }

  companion object {
    private val KEY_SHOW_COMPLETED_TASKS = booleanPreferencesKey("show_completed_tasks")
    private val KEY_USE_24H_FORMAT = booleanPreferencesKey("use_24h_format")
    private val KEY_SHOW_WEEK_NUMBERS = booleanPreferencesKey("show_week_numbers")
    private val KEY_HIDDEN_CALENDAR_IDS = stringSetPreferencesKey("hidden_calendar_ids")
    private val KEY_DISMISSED_CONTACTS_PROMPT = booleanPreferencesKey("dismissed_contacts_prompt")
  }
}
