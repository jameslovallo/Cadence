package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

private val MONTH_YEAR_FORMATTER = DateTimeFormatter.ofPattern("MMMM yyyy")
private val DAY_LABEL_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")

@Composable
fun FantasticalWeekStrip(
  selectedDate: LocalDate,
  today: LocalDate,
  eventsByDate: Map<LocalDate, List<CalendarEvent>>,
  tasks: List<TaskItem>,
  onSelectDate: (LocalDate) -> Unit,
  modifier: Modifier = Modifier,
) {
  val weekStart = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
  val days = List(7) { offset -> weekStart.plusDays(offset.toLong()) }
  val taskDates = tasks.filter { !it.isCompleted }.mapNotNull { it.dueDate }.toSet()

  Surface(
    modifier = modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = RoundedCornerShape(18.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 6.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      days.forEach { date ->
        val isSelected = date == selectedDate
        val isToday = date == today
        val dayEvents = eventsByDate[date].orEmpty()
        val hasTask = date in taskDates
        val dayShort = date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())

        val containerColor by animateColorAsState(
          targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> Color.Transparent
          },
          animationSpec = spring(),
          label = "day_pill_bg",
        )
        val numberColor = when {
          isSelected -> MaterialTheme.colorScheme.onPrimary
          isToday -> MaterialTheme.colorScheme.primary
          else -> MaterialTheme.colorScheme.onSurface
        }

        Column(
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onSelectDate(date) }
            .padding(vertical = 4.dp)
            .semantics {
              contentDescription = date.format(DAY_LABEL_FORMATTER)
            }
            .testTag("week_day_${date}"),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = dayShort,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected || isToday) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
          )
          Spacer(modifier = Modifier.height(4.dp))
          Box(
            modifier = Modifier
              .size(34.dp)
              .clip(CircleShape)
              .background(containerColor)
              .then(
                if (isToday && !isSelected) {
                  Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape)
                } else {
                  Modifier
                }
              ),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = date.dayOfMonth.toString(),
              style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Medium
              ),
              color = numberColor,
            )
          }
          Spacer(modifier = Modifier.height(4.dp))
          DayIndicatorDots(
            events = dayEvents,
            hasTask = hasTask,
            isSelectedDay = isSelected,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FantasticalMonthGrid(
  visibleMonth: YearMonth,
  selectedDate: LocalDate,
  today: LocalDate,
  eventsByDate: Map<LocalDate, List<CalendarEvent>>,
  tasks: List<TaskItem>,
  showWeekNumbers: Boolean,
  onSelectDate: (LocalDate) -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val firstOfMonth = visibleMonth.atDay(1)
  val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
  val totalCells = 42
  val cells = List(totalCells) { offset -> gridStart.plusDays(offset.toLong()) }
  val weeks = cells.chunked(7)
  val taskDates = tasks.filter { !it.isCompleted }.mapNotNull { it.dueDate }.toSet()
  val weekFields = WeekFields.of(Locale.getDefault())

  Surface(
    modifier = modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = RoundedCornerShape(20.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
      // Month header controls
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = visibleMonth.format(MONTH_YEAR_FORMATTER),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.padding(start = 6.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text("Previous month") } },
            state = rememberTooltipState(),
          ) {
            IconButton(
              onClick = onPreviousMonth,
              modifier = Modifier.testTag("previous_month_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = "Previous month",
              )
            }
          }
          TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text("Next month") } },
            state = rememberTooltipState(),
          ) {
            IconButton(
              onClick = onNextMonth,
              modifier = Modifier.testTag("next_month_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Next month",
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      // Weekday header row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (showWeekNumbers) {
          Text(
            text = "W",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.width(24.dp),
          )
        }
        val dayNames = listOf(
          DayOfWeek.SUNDAY,
          DayOfWeek.MONDAY,
          DayOfWeek.TUESDAY,
          DayOfWeek.WEDNESDAY,
          DayOfWeek.THURSDAY,
          DayOfWeek.FRIDAY,
          DayOfWeek.SATURDAY,
        )
        dayNames.forEach { dow ->
          Text(
            text = dow.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      // Calendar weeks
      weeks.forEachIndexed { index, week ->
        // Hide trailing 6th row if completely in next month for cleaner calm rhythm
        if (index == 5 && week.all { YearMonth.from(it) != visibleMonth }) return@forEachIndexed

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (showWeekNumbers) {
            val weekNum = week.first().get(weekFields.weekOfWeekBasedYear())
            Text(
              text = weekNum.toString(),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
              textAlign = TextAlign.Center,
              modifier = Modifier.width(24.dp),
            )
          }

          week.forEach { date ->
            val inCurrentMonth = YearMonth.from(date) == visibleMonth
            val isSelected = date == selectedDate
            val isToday = date == today
            val dayEvents = eventsByDate[date].orEmpty()
            val hasTask = date in taskDates

            val bgColor by animateColorAsState(
              targetValue = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                else -> Color.Transparent
              },
              animationSpec = spring(),
              label = "month_day_bg",
            )

            val textColor = when {
              isSelected -> MaterialTheme.colorScheme.onPrimary
              isToday -> MaterialTheme.colorScheme.primary
              inCurrentMonth -> MaterialTheme.colorScheme.onSurface
              else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            }

            Column(
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onSelectDate(date) }
                .padding(vertical = 3.dp)
                .semantics {
                  contentDescription = date.format(DAY_LABEL_FORMATTER)
                }
                .testTag("month_day_${date}"),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Box(
                modifier = Modifier
                  .size(30.dp)
                  .clip(CircleShape)
                  .background(bgColor),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = date.dayOfMonth.toString(),
                  style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Medium
                  ),
                  color = textColor,
                )
              }
              Spacer(modifier = Modifier.height(2.dp))
              DayIndicatorDots(
                events = dayEvents,
                hasTask = hasTask,
                isSelectedDay = isSelected,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun DayIndicatorDots(
  events: List<CalendarEvent>,
  hasTask: Boolean,
  isSelectedDay: Boolean,
) {
  val dotColors = events
    .map { event ->
      if (event.colorInt != 0) Color(event.colorInt).copy(alpha = 0.85f)
      else MaterialTheme.colorScheme.primary
    }
    .distinct()
    .take(2)
    .toMutableList()

  if (hasTask && dotColors.size < 3) {
    dotColors.add(MaterialTheme.colorScheme.tertiary)
  }

  Row(
    modifier = Modifier.height(5.dp),
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    dotColors.forEach { dotColor ->
      Box(
        modifier = Modifier
          .size(4.dp)
          .clip(CircleShape)
          .background(
            if (isSelectedDay) dotColor.copy(alpha = 0.9f) else dotColor
          ),
      )
    }
  }
}
