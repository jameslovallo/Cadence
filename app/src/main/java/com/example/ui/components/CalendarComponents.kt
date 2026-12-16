package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import com.example.ui.theme.LocalCadenceDarkTheme
import com.example.ui.theme.LocalUseOriginalCalendarColors
import com.example.ui.theme.eventAccentColor
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val MONTH_YEAR_FORMATTER = DateTimeFormatter.ofPattern("MMMM yyyy")
private val DAY_LABEL_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")
private const val WEEK_STRIP_PAST_DAYS = 730L
private const val WEEK_STRIP_TOTAL_DAYS = 1461

@Composable
fun TouchDrivenCalendarTransition(
  isExpanded: Boolean,
  onToggle: () -> Unit,
  weekContent: @Composable () -> Unit,
  monthContent: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  var progress by remember { mutableFloatStateOf(if (isExpanded) 1f else 0f) }
  var dragRangePx by remember { mutableFloatStateOf(1f) }
  var settleJob by remember { mutableStateOf<Job?>(null) }
  val scope = rememberCoroutineScope()
  val currentExpanded by rememberUpdatedState(isExpanded)
  val currentOnToggle by rememberUpdatedState(onToggle)

  fun settleTo(target: Float) {
    settleJob?.cancel()
    settleJob = scope.launch {
      animate(
        initialValue = progress,
        targetValue = target,
        animationSpec = tween(durationMillis = 220),
      ) { value, _ -> progress = value }
    }
  }

  LaunchedEffect(isExpanded) {
    settleTo(if (isExpanded) 1f else 0f)
  }

  val dragState = rememberDraggableState { dragAmount ->
    settleJob?.cancel()
    progress = (progress + dragAmount / dragRangePx).coerceIn(0f, 1f)
  }

  SubcomposeLayout(
    modifier = modifier
      .fillMaxWidth()
      .clipToBounds()
      .testTag("calendar_transition")
      .draggable(
        state = dragState,
        orientation = Orientation.Vertical,
        onDragStarted = { _ -> settleJob?.cancel() },
        onDragStopped = { velocity ->
          val shouldExpand = when {
            velocity > 700f -> true
            velocity < -700f -> false
            else -> progress >= 0.5f
          }
          if (shouldExpand != currentExpanded) {
            currentOnToggle()
          } else {
            settleTo(if (shouldExpand) 1f else 0f)
          }
        },
      ),
  ) { constraints ->
    val childConstraints = constraints.copy(minHeight = 0)
    val weekSemantics = if (progress < 0.5f) Modifier else Modifier.clearAndSetSemantics {}
    val monthSemantics = if (progress >= 0.5f) Modifier else Modifier.clearAndSetSemantics {}
    val weekPlaceables = subcompose("week") {
      Box(modifier = weekSemantics) { weekContent() }
    }.map { it.measure(childConstraints) }
    val monthPlaceables = subcompose("month") {
      Box(modifier = monthSemantics) { monthContent() }
    }.map { it.measure(childConstraints) }
    val width = constraints.constrainWidth(
      maxOf(
        weekPlaceables.maxOfOrNull { it.width } ?: 0,
        monthPlaceables.maxOfOrNull { it.width } ?: 0,
      ),
    )
    val weekHeight = weekPlaceables.maxOfOrNull { it.height } ?: 0
    val monthHeight = monthPlaceables.maxOfOrNull { it.height } ?: 0
    dragRangePx = (monthHeight - weekHeight).coerceAtLeast(1).toFloat()
    val height = constraints.constrainHeight(
      (weekHeight + (monthHeight - weekHeight) * progress).toInt(),
    )

    layout(width, height) {
      val monthAlpha = progress
      val weekAlpha = 1f - progress
      val placeablesToPlace = if (progress < 0.5f) {
        listOf(monthPlaceables to monthAlpha, weekPlaceables to weekAlpha)
      } else {
        listOf(weekPlaceables to weekAlpha, monthPlaceables to monthAlpha)
      }
      placeablesToPlace.forEach { (placeables, alpha) ->
        placeables.forEach { placeable ->
          placeable.placeWithLayer(0, 0) { this.alpha = alpha }
        }
      }
    }
  }
}

@Composable
fun FantasticalWeekStrip(
  selectedDate: LocalDate,
  today: LocalDate,
  eventsByDate: Map<LocalDate, List<CalendarEvent>>,
  tasks: List<TaskItem>,
  onSelectDate: (LocalDate) -> Unit,
  modifier: Modifier = Modifier,
) {
  val anchorDate = remember { today.minusDays(WEEK_STRIP_PAST_DAYS) }
  val initialIndex = remember(anchorDate) {
    ChronoUnit.DAYS.between(anchorDate, selectedDate)
      .toInt()
      .coerceIn(0, WEEK_STRIP_TOTAL_DAYS - 7)
  }
  val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
  val snapFlingBehavior = rememberSnapFlingBehavior(
    lazyListState = listState,
    snapPosition = SnapPosition.Start,
  )

  val openTasksByDate = remember(tasks) {
    tasks.filter { !it.isCompleted }.groupBy { it.dueDate }
  }
  val overdueCount = remember(tasks, today) {
    tasks.count { !it.isCompleted && it.dueDate != null && it.dueDate.isBefore(today) }
  }

  val currentSelectedDate by rememberUpdatedState(selectedDate)
  val currentOnSelectDate by rememberUpdatedState(onSelectDate)
  var hasPendingUserScroll by remember { mutableStateOf(false) }

  LaunchedEffect(listState) {
    listState.interactionSource.interactions.collect { interaction ->
      if (interaction is DragInteraction.Start) {
        hasPendingUserScroll = true
      }
    }
  }

  LaunchedEffect(listState, anchorDate) {
    snapshotFlow { listState.isScrollInProgress }
      .collect { inProgress ->
        if (!inProgress && hasPendingUserScroll) {
          hasPendingUserScroll = false
          val snappedIndex = listState.layoutInfo.visibleItemsInfo
            .minByOrNull { abs(it.offset) }
            ?.index
            ?: listState.firstVisibleItemIndex
          val firstVisibleDate = anchorDate.plusDays(snappedIndex.toLong())
          if (firstVisibleDate != currentSelectedDate) {
            currentOnSelectDate(firstVisibleDate)
          }
        }
      }
  }

  LaunchedEffect(selectedDate, anchorDate) {
    val targetIndex = ChronoUnit.DAYS.between(anchorDate, selectedDate).toInt()
    if (targetIndex in 0 until WEEK_STRIP_TOTAL_DAYS) {
      val layoutInfo = listState.layoutInfo
      val viewportEnd = layoutInfo.viewportEndOffset
      val isTargetVisible = layoutInfo.visibleItemsInfo.any { item ->
        item.index == targetIndex && item.offset >= -2 && (item.offset + item.size) <= viewportEnd + 4
      }
      if (!isTargetVisible && viewportEnd > 0) {
        val scrollIndex = targetIndex.coerceIn(0, WEEK_STRIP_TOTAL_DAYS - 7)
        listState.animateScrollToItem(scrollIndex)
      }
    }
  }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .testTag("week_strip"),
    color = Color.Transparent,
    shape = RectangleShape,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxWidth()
          .padding(
            top = 8.dp,
            bottom = 8.dp,
          ),
      ) {
        val dayWidth = (maxWidth - 12.dp).coerceAtLeast(0.dp) / 7f
        LazyRow(
          state = listState,
          flingBehavior = snapFlingBehavior,
          contentPadding = PaddingValues(horizontal = 6.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          items(
            count = WEEK_STRIP_TOTAL_DAYS,
            key = { index -> index },
          ) { index ->
            val date = anchorDate.plusDays(index.toLong())
            val isToday = date == today
            val dayEvents = eventsByDate[date].orEmpty()
            val dueOnDateCount = openTasksByDate[date].orEmpty().size
            val dayOverdueCount = when {
              isToday -> overdueCount
              date.isBefore(today) -> dueOnDateCount
              else -> 0
            }
            val dayRegularTaskCount = if (date.isBefore(today)) 0 else dueOnDateCount
            val dayTaskCount = dayOverdueCount + dayRegularTaskCount
            val dayShort = date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())

            val containerColor by animateColorAsState(
              targetValue = if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent,
              animationSpec = spring(),
              label = "day_pill_bg",
            )
            val numberColor = if (isToday) {
              MaterialTheme.colorScheme.onPrimary
            } else {
              MaterialTheme.colorScheme.onSurface
            }

            Column(
              modifier = Modifier
                .width(dayWidth)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onSelectDate(date) }
                .padding(vertical = 4.dp)
                .semantics {
                  val eventLabel = "${dayEvents.size} ${if (dayEvents.size == 1) "event" else "events"}"
                  val taskLabel = "$dayTaskCount ${if (dayTaskCount == 1) "task" else "tasks"}"
                  val overdueLabel = if (dayOverdueCount > 0) ", $dayOverdueCount overdue" else ""
                  contentDescription = "${date.format(DAY_LABEL_FORMATTER)}, $eventLabel, $taskLabel$overdueLabel"
                }
                .testTag("week_day_${date}"),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = dayShort,
                style = MaterialTheme.typography.labelSmall,
                color = if (isToday) {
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
                  .background(containerColor),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = date.dayOfMonth.toString(),
                  style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Medium
                  ),
                  color = numberColor,
                )
              }
              Spacer(modifier = Modifier.height(4.dp))
              DayIndicatorDots(
                date = date,
                events = dayEvents,
                regularTaskCount = dayRegularTaskCount,
                overdueTaskCount = dayOverdueCount,
                isSelectedDay = isToday,
                maxVisibleDots = 4,
                showOverflowCount = true,
                modifier = Modifier.testTag("week_day_indicators_${date}"),
              )
            }
          }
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
  showMonthHeader: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val firstOfMonth = visibleMonth.atDay(1)
  val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
  val totalCells = 42
  val cells = List(totalCells) { offset -> gridStart.plusDays(offset.toLong()) }
  val weeks = cells.chunked(7)
  val openTasks = remember(tasks) { tasks.filter { !it.isCompleted } }
  val openTasksByDate = remember(openTasks) { openTasks.groupBy { it.dueDate } }
  val overdueCount = remember(openTasks, today) {
    openTasks.count { it.dueDate != null && it.dueDate.isBefore(today) }
  }
  val weekFields = WeekFields.of(Locale.getDefault())
  val monthSwipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .testTag("month_grid")
      .pointerInput(onPreviousMonth, onNextMonth, monthSwipeThresholdPx) {
        var totalDragX = 0f
        var triggered = false
        detectHorizontalDragGestures(
          onDragStart = {
            totalDragX = 0f
            triggered = false
          },
          onHorizontalDrag = { change, dragAmount ->
            totalDragX += dragAmount
            if (!triggered && abs(totalDragX) >= monthSwipeThresholdPx) {
              triggered = true
              change.consume()
              if (totalDragX < 0f) onNextMonth() else onPreviousMonth()
            }
          },
        )
      },
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(
          start = if (showMonthHeader) 12.dp else 6.dp,
          top = 12.dp,
          end = if (showMonthHeader) 12.dp else 6.dp,
          bottom = 12.dp,
        ),
    ) {
      if (showMonthHeader) {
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
      }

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
            val dueOnDateCount = openTasksByDate[date].orEmpty().size
            val dayOverdueCount = when {
              isToday -> overdueCount
              date.isBefore(today) -> dueOnDateCount
              else -> 0
            }
            val dayRegularTaskCount = if (date.isBefore(today)) 0 else dueOnDateCount
            val dayTaskCount = dayOverdueCount + dayRegularTaskCount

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
                  val eventLabel = "${dayEvents.size} ${if (dayEvents.size == 1) "event" else "events"}"
                  val taskLabel = "$dayTaskCount ${if (dayTaskCount == 1) "task" else "tasks"}"
                  val overdueLabel = if (dayOverdueCount > 0) ", $dayOverdueCount overdue" else ""
                  contentDescription = "${date.format(DAY_LABEL_FORMATTER)}, $eventLabel, $taskLabel$overdueLabel"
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
                date = date,
                events = dayEvents,
                regularTaskCount = dayRegularTaskCount,
                overdueTaskCount = dayOverdueCount,
                isSelectedDay = isSelected,
                maxVisibleDots = 3,
                showOverflowCount = false,
                modifier = Modifier.testTag("month_day_indicators_${date}"),
              )
            }
          }
        }
      }
    }
  }
}

private sealed interface DayIndicator {
  data class EventDot(val color: Color) : DayIndicator
  data class TaskCheck(val isOverdue: Boolean) : DayIndicator
}

@Composable
private fun DayIndicatorDots(
  date: LocalDate,
  events: List<CalendarEvent>,
  regularTaskCount: Int,
  overdueTaskCount: Int,
  isSelectedDay: Boolean,
  maxVisibleDots: Int,
  showOverflowCount: Boolean,
  modifier: Modifier = Modifier,
) {
  val fallbackColor = MaterialTheme.colorScheme.primary
  val darkTheme = LocalCadenceDarkTheme.current ?: isSystemInDarkTheme()
  val useOriginalCalendarColors = LocalUseOriginalCalendarColors.current
  val eventColors = events.map { event ->
    val resolved = eventAccentColor(event.colorInt, darkTheme, fallbackColor, useOriginalCalendarColors)
    if (event.isCancelled) resolved.copy(alpha = 0.4f) else resolved
  }
  val neutralTaskColor = MaterialTheme.colorScheme.onSurfaceVariant
  val overdueTaskColor = MaterialTheme.colorScheme.error
  val totalCount = eventColors.size + overdueTaskCount + regularTaskCount

  // Represent each event as a circle dot and each task as a rounded-cap check mark
  val allIndicators: List<DayIndicator> = buildList {
    eventColors.forEach { add(DayIndicator.EventDot(it)) }
    repeat(overdueTaskCount) { add(DayIndicator.TaskCheck(isOverdue = true)) }
    repeat(regularTaskCount) { add(DayIndicator.TaskCheck(isOverdue = false)) }
  }

  val overflow = (totalCount - maxVisibleDots).coerceAtLeast(0)
  val visibleCount = if (overflow > 0 && showOverflowCount) (maxVisibleDots - 1).coerceAtLeast(1) else maxVisibleDots
  val visibleIndicators = allIndicators.take(visibleCount)

  Row(
    modifier = modifier.height(10.dp),
    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    var taskRenderIndex = 0
    visibleIndicators.forEach { indicator ->
      when (indicator) {
        is DayIndicator.EventDot -> {
          Box(
            modifier = Modifier
              .size(4.dp)
              .clip(CircleShape)
              .background(if (isSelectedDay) indicator.color.copy(alpha = 0.92f) else indicator.color),
          )
        }
        is DayIndicator.TaskCheck -> {
          val checkColor = if (indicator.isOverdue) overdueTaskColor else neutralTaskColor
          val statusTag = if (indicator.isOverdue) "overdue" else "neutral"
          val checkIndex = taskRenderIndex++
          TaskCheckmarkIndicator(
            color = if (isSelectedDay) checkColor.copy(alpha = 0.92f) else checkColor,
            modifier = Modifier.testTag("task_checkmark_${statusTag}_${date}_$checkIndex"),
          )
        }
      }
    }
    if (overflow > 0 && showOverflowCount) {
      val remaining = totalCount - visibleIndicators.size
      Text(
        text = "+$remaining",
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp),
          lineHeight = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp),
        ),
        color = if (isSelectedDay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun TaskCheckmarkIndicator(
  color: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.size(6.dp)) {
    val strokeWidth = 1.35.dp.toPx()
    val path = Path().apply {
      moveTo(size.width * 0.14f, size.height * 0.54f)
      lineTo(size.width * 0.40f, size.height * 0.80f)
      lineTo(size.width * 0.86f, size.height * 0.22f)
    }
    drawPath(
      path = path,
      color = color,
      style = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
      ),
    )
  }
}
