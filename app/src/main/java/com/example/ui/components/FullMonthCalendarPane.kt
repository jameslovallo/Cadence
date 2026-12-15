package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarEvent
import com.example.ui.agenda.AgendaUiState
import com.example.ui.theme.rememberEventAccentColor
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

private val FULL_CALENDAR_MONTH_FORMATTER = DateTimeFormatter.ofPattern("MMMM yyyy")
private val COMPACT_TIME_12H = DateTimeFormatter.ofPattern("h:mm a")
private val COMPACT_TIME_24H = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun FullMonthCalendarPane(
  uiState: AgendaUiState,
  onSelectDate: (LocalDate) -> Unit,
  onJumpToToday: () -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onEventClick: (CalendarEvent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val visibleMonth = uiState.visibleMonth
  val today = uiState.today
  val selectedDate = uiState.selectedDate
  val showWeekNumbers = uiState.preferences.showWeekNumbers
  val use24HourFormat = uiState.preferences.use24HourFormat
  val weekFields = remember { WeekFields.of(DayOfWeek.SUNDAY, 1) }

  val weeks = remember(visibleMonth) {
    val firstOfMonth = visibleMonth.atDay(1)
    val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    val allWeeks = List(42) { offset -> gridStart.plusDays(offset.toLong()) }.chunked(7)
    if (allWeeks.size == 6 && allWeeks.last().all { YearMonth.from(it) != visibleMonth }) {
      allWeeks.dropLast(1)
    } else {
      allWeeks
    }
  }

  val dayNames = remember {
    listOf(
      DayOfWeek.SUNDAY,
      DayOfWeek.MONDAY,
      DayOfWeek.TUESDAY,
      DayOfWeek.WEDNESDAY,
      DayOfWeek.THURSDAY,
      DayOfWeek.FRIDAY,
      DayOfWeek.SATURDAY,
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.surface)
      .statusBarsPadding()
      .navigationBarsPadding()
      .testTag("full_month_calendar"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = visibleMonth.format(FULL_CALENDAR_MONTH_FORMATTER),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("large_calendar_month_title"),
      )

      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (visibleMonth != YearMonth.from(today) || selectedDate != today) {
          FilledTonalButton(
            onClick = onJumpToToday,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.testTag("large_calendar_today_button"),
          ) {
            Text("Today", style = MaterialTheme.typography.labelMedium)
          }
        }
        IconButton(
          onClick = onPreviousMonth,
          modifier = Modifier.testTag("large_calendar_prev_month"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
            contentDescription = "Previous month",
          )
        }
        IconButton(
          onClick = onNextMonth,
          modifier = Modifier.testTag("large_calendar_next_month"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = "Next month",
          )
        }
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (showWeekNumbers) {
        Text(
          text = "W",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          textAlign = TextAlign.Center,
          modifier = Modifier.width(28.dp),
        )
      }
      dayNames.forEach { dow ->
        Text(
          text = dow.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
      }
    }

    HorizontalDivider(
      thickness = 0.5.dp,
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )

    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      weeks.forEachIndexed { weekIndex, week ->
        Row(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          if (showWeekNumbers) {
            val weekNum = week.first().get(weekFields.weekOfWeekBasedYear())
            Box(
              modifier = Modifier
                .width(28.dp)
                .fillMaxHeight()
                .padding(top = 6.dp),
              contentAlignment = Alignment.TopCenter,
            ) {
              Text(
                text = weekNum.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
              )
            }
            VerticalDivider(
              thickness = 0.5.dp,
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
          }

          week.forEachIndexed { dayIndex, date ->
            val inCurrentMonth = YearMonth.from(date) == visibleMonth
            val isToday = date == today
            val isSelected = date == selectedDate
            val dayEvents = uiState.eventsByDate[date].orEmpty()

            FullCalendarDayCell(
              date = date,
              inCurrentMonth = inCurrentMonth,
              isToday = isToday,
              isSelected = isSelected,
              events = dayEvents,
              use24HourFormat = use24HourFormat,
              onSelectDate = { onSelectDate(date) },
              onEventClick = onEventClick,
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            )

            if (dayIndex < week.lastIndex) {
              VerticalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
              )
            }
          }
        }

        if (weekIndex < weeks.lastIndex) {
          HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
          )
        }
      }
    }
  }
}

@Composable
private fun FullCalendarDayCell(
  date: LocalDate,
  inCurrentMonth: Boolean,
  isToday: Boolean,
  isSelected: Boolean,
  events: List<CalendarEvent>,
  use24HourFormat: Boolean,
  onSelectDate: () -> Unit,
  onEventClick: (CalendarEvent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val cellBg = when {
    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    !inCurrentMonth -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.45f)
    else -> Color.Transparent
  }
  val borderColor = if (isSelected) {
    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
  } else {
    Color.Transparent
  }

  BoxWithConstraints(
    modifier = modifier
      .background(cellBg)
      .then(
        if (isSelected) Modifier.border(1.dp, borderColor) else Modifier,
      )
      .clickable(onClick = onSelectDate)
      .padding(horizontal = 4.dp, vertical = 4.dp)
      .testTag("large_calendar_day_$date"),
  ) {
    val availableForEvents = (maxHeight - 28.dp).coerceAtLeast(0.dp)
    val maxSlots = (availableForEvents / 22.dp).toInt().coerceAtLeast(0)

    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(
              when {
                isToday -> MaterialTheme.colorScheme.primary
                isSelected -> MaterialTheme.colorScheme.primaryContainer
                else -> Color.Transparent
              },
            ),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = date.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelMedium.copy(
              fontWeight = if (isToday || isSelected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = when {
              isToday -> MaterialTheme.colorScheme.onPrimary
              isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
              inCurrentMonth -> MaterialTheme.colorScheme.onSurface
              else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            },
          )
        }
      }

      if (maxSlots > 0 && events.isNotEmpty()) {
        val showOverflow = events.size > maxSlots
        val visibleEvents = if (showOverflow) {
          events.take((maxSlots - 1).coerceAtLeast(1))
        } else {
          events
        }
        visibleEvents.forEach { event ->
          FullCalendarEventPill(
            event = event,
            date = date,
            use24HourFormat = use24HourFormat,
            onClick = { onEventClick(event) },
          )
        }
        if (showOverflow) {
          val remaining = events.size - visibleEvents.size
          Text(
            text = "+$remaining more",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun FullCalendarEventPill(
  event: CalendarEvent,
  date: LocalDate,
  use24HourFormat: Boolean,
  onClick: () -> Unit,
) {
  val accentColor = rememberEventAccentColor(event.colorInt)
  val zone = ZoneId.systemDefault()
  val formatter = if (use24HourFormat) COMPACT_TIME_24H else COMPACT_TIME_12H
  val timePrefix = if (event.allDay) {
    null
  } else {
    val startDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
    if (startDate == date) {
      Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalTime().format(formatter)
    } else {
      null
    }
  }
  val label = if (timePrefix != null) "$timePrefix ${event.title}" else event.title

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(20.dp)
      .clip(RoundedCornerShape(4.dp))
      .background(accentColor.copy(alpha = 0.16f))
      .clickable(onClick = onClick)
      .padding(horizontal = 4.dp)
      .testTag("large_calendar_event_${date}_${event.id}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Box(
      modifier = Modifier
        .width(3.dp)
        .height(12.dp)
        .clip(RoundedCornerShape(2.dp))
        .background(accentColor),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
