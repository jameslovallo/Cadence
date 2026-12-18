package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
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
  val customTaskLists: List<String> = emptyList(),
  val defaultTaskListName: String = "My Tasks",
  val taskListOrder: List<String> = emptyList(),
  val collapsedTaskLists: Set<String> = emptySet(),
  val useOriginalCalendarColors: Boolean = false,
  val defaultCalendarId: Long? = null,
  val wasGoogleCalendarConnected: Boolean = false,
  val wasGoogleTasksConnected: Boolean = false,
  val googleAccountEmail: String? = null,
)

class UserPreferencesRepository internal constructor(
  private val dataStore: DataStore<Preferences>,
) {
  constructor(context: Context) : this(context.dataStore)

  val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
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
      customTaskLists = decodeStringList(prefs[KEY_CUSTOM_TASK_LISTS]),
      defaultTaskListName = prefs[KEY_DEFAULT_TASK_LIST_NAME]
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "My Tasks",
      taskListOrder = decodeStringList(prefs[KEY_TASK_LIST_ORDER]),
      collapsedTaskLists = prefs[KEY_COLLAPSED_TASK_LISTS] ?: emptySet(),
      useOriginalCalendarColors = prefs[KEY_USE_ORIGINAL_CALENDAR_COLORS] ?: false,
      defaultCalendarId = prefs[KEY_DEFAULT_CALENDAR_ID],
      wasGoogleCalendarConnected = prefs[KEY_WAS_GOOGLE_CALENDAR_CONNECTED] ?: false,
      wasGoogleTasksConnected = prefs[KEY_WAS_GOOGLE_TASKS_CONNECTED] ?: false,
      googleAccountEmail = prefs[KEY_GOOGLE_ACCOUNT_EMAIL]?.takeIf { it.isNotBlank() },
    )
  }

  suspend fun setShowCompletedTasks(show: Boolean) {
    dataStore.edit { it[KEY_SHOW_COMPLETED_TASKS] = show }
  }

  suspend fun setUse24HourFormat(use24h: Boolean) {
    dataStore.edit { it[KEY_USE_24H_FORMAT] = use24h }
  }

  suspend fun setShowWeekNumbers(show: Boolean) {
    dataStore.edit { it[KEY_SHOW_WEEK_NUMBERS] = show }
  }

  suspend fun setUseOriginalCalendarColors(useOriginal: Boolean) {
    dataStore.edit { it[KEY_USE_ORIGINAL_CALENDAR_COLORS] = useOriginal }
  }

  suspend fun setDefaultCalendarId(calendarId: Long?) {
    dataStore.edit { prefs ->
      if (calendarId == null) {
        prefs.remove(KEY_DEFAULT_CALENDAR_ID)
      } else {
        prefs[KEY_DEFAULT_CALENDAR_ID] = calendarId
      }
    }
  }

  suspend fun toggleCalendarVisibility(calendarId: Long) {
    dataStore.edit { prefs ->
      val current = prefs[KEY_HIDDEN_CALENDAR_IDS]?.toMutableSet() ?: mutableSetOf()
      val key = calendarId.toString()
      if (!current.add(key)) {
        current.remove(key)
      }
      prefs[KEY_HIDDEN_CALENDAR_IDS] = current
    }
  }

  suspend fun dismissContactsPrompt() {
    dataStore.edit { it[KEY_DISMISSED_CONTACTS_PROMPT] = true }
  }

  suspend fun addCalendarEventFilter(calendarId: Long, text: String = ""): String {
    val newId = UUID.randomUUID().toString()
    dataStore.edit { prefs ->
      val current = decodeEventFilters(prefs[KEY_EVENT_FILTERS]).toMutableList()
      current.add(CalendarEventFilter(id = newId, calendarId = calendarId, text = text))
      prefs[KEY_EVENT_FILTERS] = encodeEventFilters(current)
    }
    return newId
  }

  suspend fun updateCalendarEventFilter(filterId: String, calendarId: Long, text: String) {
    dataStore.edit { prefs ->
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
    dataStore.edit { prefs ->
      val current = decodeEventFilters(prefs[KEY_EVENT_FILTERS])
      val next = current.filterNot { it.id == filterId }
      prefs[KEY_EVENT_FILTERS] = encodeEventFilters(next)
    }
  }

  suspend fun addCustomTaskList(name: String) {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return
    dataStore.edit { prefs ->
      val current = decodeStringList(prefs[KEY_CUSTOM_TASK_LISTS])
      if (current.none { it.equals(trimmed, ignoreCase = true) }) {
        prefs[KEY_CUSTOM_TASK_LISTS] = encodeStringList(current + trimmed)
      }
    }
  }

  suspend fun renameTaskList(oldName: String, newName: String, renameCustomList: Boolean) {
    val oldKey = oldName.trim().lowercase()
    val newKey = newName.trim().lowercase()
    if (oldKey.isEmpty() || newKey.isEmpty()) return
    dataStore.edit { prefs ->
      if (renameCustomList) {
        val defaultTaskListName = prefs[KEY_DEFAULT_TASK_LIST_NAME] ?: "My Tasks"
        if (oldKey == defaultTaskListName.trim().lowercase()) {
          prefs[KEY_DEFAULT_TASK_LIST_NAME] = newName.trim()
        }
        val customLists = decodeStringList(prefs[KEY_CUSTOM_TASK_LISTS])
        prefs[KEY_CUSTOM_TASK_LISTS] = encodeStringList(
          customLists.map { name ->
            if (name.trim().equals(oldName.trim(), ignoreCase = true)) newName.trim() else name
          },
        )
      }
      val taskListOrder = decodeStringList(prefs[KEY_TASK_LIST_ORDER])
      if (taskListOrder.any { it.trim().lowercase() == oldKey }) {
        prefs[KEY_TASK_LIST_ORDER] = encodeStringList(
          taskListOrder.map { key -> if (key.trim().lowercase() == oldKey) newKey else key },
        )
      }
      val collapsedTaskLists = prefs[KEY_COLLAPSED_TASK_LISTS]?.toMutableSet() ?: mutableSetOf()
      if (collapsedTaskLists.remove(oldKey)) {
        collapsedTaskLists.add(newKey)
        prefs[KEY_COLLAPSED_TASK_LISTS] = collapsedTaskLists
      }
    }
  }

  suspend fun removeTaskList(name: String) {
    val key = name.trim().lowercase()
    if (key.isEmpty()) return
    dataStore.edit { prefs ->
      val remainingCustomLists = decodeStringList(prefs[KEY_CUSTOM_TASK_LISTS])
        .filterNot { it.trim().equals(name.trim(), ignoreCase = true) }
      prefs[KEY_CUSTOM_TASK_LISTS] = encodeStringList(remainingCustomLists)
      val taskListOrder = decodeStringList(prefs[KEY_TASK_LIST_ORDER])
      prefs[KEY_TASK_LIST_ORDER] = encodeStringList(
        taskListOrder.filterNot { it.trim().lowercase() == key },
      )
      val collapsedTaskLists = prefs[KEY_COLLAPSED_TASK_LISTS]?.toMutableSet() ?: mutableSetOf()
      if (collapsedTaskLists.remove(key)) {
        prefs[KEY_COLLAPSED_TASK_LISTS] = collapsedTaskLists
      }
      val defaultTaskListName = prefs[KEY_DEFAULT_TASK_LIST_NAME]
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "My Tasks"
      if (defaultTaskListName.lowercase() == key) {
        prefs[KEY_DEFAULT_TASK_LIST_NAME] = remainingCustomLists.firstOrNull() ?: "My Tasks"
      }
    }
  }

  suspend fun removeCalendar(calendarId: Long) {
    dataStore.edit { prefs ->
      val hiddenCalendarIds = prefs[KEY_HIDDEN_CALENDAR_IDS]?.toMutableSet() ?: mutableSetOf()
      if (hiddenCalendarIds.remove(calendarId.toString())) {
        prefs[KEY_HIDDEN_CALENDAR_IDS] = hiddenCalendarIds
      }
      if (prefs[KEY_DEFAULT_CALENDAR_ID] == calendarId) {
        prefs.remove(KEY_DEFAULT_CALENDAR_ID)
      }
      val eventFilters = decodeEventFilters(prefs[KEY_EVENT_FILTERS])
        .filterNot { it.calendarId == calendarId }
      prefs[KEY_EVENT_FILTERS] = encodeEventFilters(eventFilters)
    }
  }

  suspend fun setTaskListOrder(orderedKeys: List<String>) {
    val clean = orderedKeys.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
    dataStore.edit { prefs ->
      prefs[KEY_TASK_LIST_ORDER] = encodeStringList(clean)
    }
  }

  suspend fun toggleTaskListCollapsed(listKey: String) {
    val key = listKey.trim().lowercase()
    if (key.isEmpty()) return
    dataStore.edit { prefs ->
      val current = prefs[KEY_COLLAPSED_TASK_LISTS]?.toMutableSet() ?: mutableSetOf()
      if (!current.add(key)) {
        current.remove(key)
      }
      prefs[KEY_COLLAPSED_TASK_LISTS] = current
    }
  }

  suspend fun setGoogleCalendarAuthState(connected: Boolean, accountEmail: String? = null) {
    dataStore.edit { prefs ->
      prefs[KEY_WAS_GOOGLE_CALENDAR_CONNECTED] = connected
      val cleanEmail = accountEmail?.trim()?.takeIf { it.contains("@") }
      if (cleanEmail != null) {
        prefs[KEY_GOOGLE_ACCOUNT_EMAIL] = cleanEmail
      }
    }
  }

  suspend fun setGoogleTasksAuthState(connected: Boolean) {
    dataStore.edit { prefs ->
      prefs[KEY_WAS_GOOGLE_TASKS_CONNECTED] = connected
    }
  }

  companion object {
    private val KEY_SHOW_COMPLETED_TASKS = booleanPreferencesKey("show_completed_tasks")
    private val KEY_USE_24H_FORMAT = booleanPreferencesKey("use_24h_format")
    private val KEY_SHOW_WEEK_NUMBERS = booleanPreferencesKey("show_week_numbers")
    private val KEY_HIDDEN_CALENDAR_IDS = stringSetPreferencesKey("hidden_calendar_ids")
    private val KEY_DISMISSED_CONTACTS_PROMPT = booleanPreferencesKey("dismissed_contacts_prompt")
    private val KEY_EVENT_FILTERS = stringPreferencesKey("calendar_event_filters")
    private val KEY_CUSTOM_TASK_LISTS = stringPreferencesKey("custom_task_lists")
    private val KEY_DEFAULT_TASK_LIST_NAME = stringPreferencesKey("default_task_list_name")
    private val KEY_TASK_LIST_ORDER = stringPreferencesKey("task_list_order")
    private val KEY_COLLAPSED_TASK_LISTS = stringSetPreferencesKey("collapsed_task_lists")
    private val KEY_USE_ORIGINAL_CALENDAR_COLORS = booleanPreferencesKey("use_original_calendar_colors")
    private val KEY_DEFAULT_CALENDAR_ID = longPreferencesKey("default_calendar_id")
    private val KEY_WAS_GOOGLE_CALENDAR_CONNECTED = booleanPreferencesKey("was_google_calendar_connected")
    private val KEY_WAS_GOOGLE_TASKS_CONNECTED = booleanPreferencesKey("was_google_tasks_connected")
    private val KEY_GOOGLE_ACCOUNT_EMAIL = stringPreferencesKey("google_account_email")

    internal fun encodeStringList(items: List<String>): String {
      val array = JSONArray()
      items.forEach { array.put(it) }
      return array.toString()
    }

    internal fun decodeStringList(raw: String?): List<String> {
      if (raw.isNullOrBlank()) return emptyList()
      return runCatching {
        val array = JSONArray(raw)
        buildList {
          for (i in 0 until array.length()) {
            val item = array.optString(i).trim()
            if (item.isNotEmpty()) add(item)
          }
        }
      }.getOrDefault(emptyList())
    }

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
