package com.example.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.CalendarEventFilter
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "cadence_preferences")

data class UserPreferences(
  val showCompletedTasks: Boolean = true,
  val use24HourFormat: Boolean = false,
  val showWeekNumbers: Boolean = false,
  val hiddenCalendarIds: Set<Long> = emptySet(),
  val hasDismissedContactsPrompt: Boolean = false,
  val eventFilters: List<CalendarEventFilter> = emptyList(),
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
      eventFilters = decodeEventFilters(prefs[KEY_EVENT_FILTERS]),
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

  suspend fun addCalendarEventFilter(calendarId: Long, text: String = ""): String {
    val newId = UUID.randomUUID().toString()
    context.dataStore.edit { prefs ->
      val current = decodeEventFilters(prefs[KEY_EVENT_FILTERS]).toMutableList()
      current.add(CalendarEventFilter(id = newId, calendarId = calendarId, text = text))
      prefs[KEY_EVENT_FILTERS] = encodeEventFilters(current)
    }
    return newId
  }

  suspend fun updateCalendarEventFilter(filterId: String, calendarId: Long, text: String) {
    context.dataStore.edit { prefs ->
      val current = decodeEventFilters(prefs[KEY_EVENT_FILTERS])
      var updatedAny = false
      val next = current.map { existing ->
        if (existing.id == filterId) {
          updatedAny = true
          existing.copy(calendarId = calendarId, text = text)
        } else {
          existing
        }
      }
      if (updatedAny) {
        prefs[KEY_EVENT_FILTERS] = encodeEventFilters(next)
      }
    }
  }

  suspend fun removeCalendarEventFilter(filterId: String) {
    context.dataStore.edit { prefs ->
      val current = decodeEventFilters(prefs[KEY_EVENT_FILTERS])
      val next = current.filterNot { it.id == filterId }
      prefs[KEY_EVENT_FILTERS] = encodeEventFilters(next)
    }
  }

  companion object {
    private val KEY_SHOW_COMPLETED_TASKS = booleanPreferencesKey("show_completed_tasks")
    private val KEY_USE_24H_FORMAT = booleanPreferencesKey("use_24h_format")
    private val KEY_SHOW_WEEK_NUMBERS = booleanPreferencesKey("show_week_numbers")
    private val KEY_HIDDEN_CALENDAR_IDS = stringSetPreferencesKey("hidden_calendar_ids")
    private val KEY_DISMISSED_CONTACTS_PROMPT = booleanPreferencesKey("dismissed_contacts_prompt")
    private val KEY_EVENT_FILTERS = stringPreferencesKey("calendar_event_filters")

    internal fun encodeEventFilters(filters: List<CalendarEventFilter>): String {
      val array = JSONArray()
      for (filter in filters) {
        val obj = JSONObject()
        obj.put("id", filter.id)
        obj.put("calendarId", filter.calendarId)
        obj.put("text", filter.text)
        array.put(obj)
      }
      return array.toString()
    }

    internal fun decodeEventFilters(raw: String?): List<CalendarEventFilter> {
      if (raw.isNullOrBlank()) return emptyList()
      return runCatching {
        val array = JSONArray(raw)
        buildList {
          for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            if (!obj.has("calendarId")) continue
            val calendarId = obj.optLong("calendarId")
            val text = obj.optString("text", "")
            add(CalendarEventFilter(id = id, calendarId = calendarId, text = text))
          }
        }
      }.getOrDefault(emptyList())
    }
  }
}
