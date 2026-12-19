package com.example.ui.agenda

import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal fun prepopulateHorizonEnd(today: LocalDate): LocalDate =
  YearMonth.from(today).plusMonths(12).atEndOfMonth()

internal fun buildAdvancePrepopulationRanges(
  today: LocalDate,
  loadedWindowStart: LocalDate,
  loadedWindowEnd: LocalDate,
  prepopulateEnd: LocalDate,
): List<Pair<LocalDate, LocalDate>> = buildList {
  val todayMonthStart = YearMonth.from(today).atDay(1)
  if (todayMonthStart.isBefore(loadedWindowStart)) {
    add(todayMonthStart to loadedWindowStart.minusDays(1))
  }
  var cursorStart = loadedWindowEnd.plusDays(1)
  while (!cursorStart.isAfter(prepopulateEnd)) {
    val chunkEnd = minOf(
      YearMonth.from(cursorStart).plusMonths(3).atEndOfMonth(),
      prepopulateEnd,
    )
    add(cursorStart to chunkEnd)
    cursorStart = chunkEnd.plusDays(1)
  }
}

internal fun List<CalendarEvent>.withFreshCalendarNames(
  calendarNamesById: Map<Long, String>,
): List<CalendarEvent> = map { event ->
  val freshName = calendarNamesById[event.calendarId]?.takeIf { it.isNotBlank() }
  if (freshName != null && freshName != event.calendarName) {
    event.copy(calendarName = freshName)
  } else {
    event
  }
}

internal fun refreshEventsCalendarNames(
  eventsByDate: Map<LocalDate, List<CalendarEvent>>,
  calendarNamesById: Map<Long, String>,
): Map<LocalDate, List<CalendarEvent>> {
  if (calendarNamesById.isEmpty() || eventsByDate.isEmpty()) return eventsByDate
  return eventsByDate.mapValues { (_, list) -> list.withFreshCalendarNames(calendarNamesById) }
}

internal fun refreshInspectedEventCalendarName(
  inspectedItem: InspectableItem?,
  calendarNamesById: Map<Long, String>,
): InspectableItem? = when (inspectedItem) {
  is InspectableItem.Event -> {
    val refreshedName = calendarNamesById[inspectedItem.event.calendarId]?.takeIf { it.isNotBlank() }
    if (refreshedName != null && refreshedName != inspectedItem.event.calendarName) {
      InspectableItem.Event(inspectedItem.event.copy(calendarName = refreshedName))
    } else {
      inspectedItem
    }
  }
  else -> inspectedItem
}

internal fun mergeEventsByDateRange(
  existing: Map<LocalDate, List<CalendarEvent>>,
  replacement: Map<LocalDate, List<CalendarEvent>>,
  rangeStart: LocalDate,
  rangeEnd: LocalDate,
): Map<LocalDate, List<CalendarEvent>> {
  val merged = LinkedHashMap<LocalDate, List<CalendarEvent>>()
  for ((date, list) in existing) {
    if (date.isBefore(rangeStart) || date.isAfter(rangeEnd)) {
      merged[date] = list
    }
  }
  for ((date, list) in replacement) {
    if (list.isNotEmpty()) {
      merged[date] = list
    }
  }
  return merged
}

internal fun groupEventsByDate(
  events: List<CalendarEvent>,
  startDate: LocalDate,
  endDate: LocalDate,
): Map<LocalDate, List<CalendarEvent>> {
  val zone = ZoneId.systemDefault()
  val grouped = mutableMapOf<LocalDate, MutableList<CalendarEvent>>()
  for (event in events) {
    val eventStartDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
    val effectiveEndMillis = if (event.endMillis > event.startMillis) event.endMillis - 1 else event.startMillis
    val eventEndDate = Instant.ofEpochMilli(effectiveEndMillis).atZone(zone).toLocalDate()
    var cursor = maxOf(eventStartDate, startDate)
    val clampedEnd = minOf(eventEndDate, endDate)
    while (!cursor.isAfter(clampedEnd)) {
      grouped.getOrPut(cursor) { mutableListOf() }.add(event)
      cursor = cursor.plusDays(1)
    }
  }
  return grouped
}

internal fun buildAvailableTaskLists(
  remoteLists: List<TaskListInfo>,
  customLists: List<String>,
  defaultTaskListName: String,
  preferredOrder: List<String>,
  allTasks: List<TaskItem>,
  isGoogleTasksConnected: Boolean,
): List<TaskListInfo> {
  val combined = mutableListOf<TaskListInfo>()
  val seenNames = mutableSetOf<String>()
  for (remote in remoteLists) {
    val cleanName = remote.name.trim()
    if (cleanName.isNotEmpty() && seenNames.add(cleanName.lowercase())) {
      combined.add(remote.copy(name = cleanName))
    }
  }
  if (!isGoogleTasksConnected || combined.isEmpty()) {
    val cleanDefaultName = defaultTaskListName.trim().ifBlank { "My Tasks" }
    if (seenNames.add(cleanDefaultName.lowercase())) {
      combined.add(TaskListInfo(name = cleanDefaultName, isGoogleList = false))
    }
  }
  for (custom in customLists) {
    val cleanName = custom.trim()
    if (cleanName.isNotEmpty() && seenNames.add(cleanName.lowercase())) {
      combined.add(TaskListInfo(name = cleanName, isGoogleList = false))
    }
  }
  for (task in allTasks) {
    val cleanName = task.listName.trim().ifBlank { "My Tasks" }
    if (seenNames.add(cleanName.lowercase())) {
      combined.add(TaskListInfo(id = task.remoteListId, name = cleanName, isGoogleList = task.remoteListId != null))
    }
  }
  if (preferredOrder.isEmpty()) return combined
  val rankByKey = preferredOrder.withIndex().associate { (index, key) -> key.trim().lowercase() to index }
  return combined.withIndex().sortedWith(
    compareBy<IndexedValue<TaskListInfo>> { rankByKey[it.value.stableKey] ?: Int.MAX_VALUE }
      .thenBy { it.index }
  ).map { it.value }
}
