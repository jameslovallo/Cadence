package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.presentAgendaEvent
import com.example.ui.theme.rememberEventAccentColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val DROP_BADGE_DATE_FORMATTER = DateTimeFormatter.ofPattern("EEE, MMM d")

fun isCalendarEventEditable(
  event: CalendarEvent,
  calendars: List<CalendarAccountInfo>,
  hasCalendarPermission: Boolean,
): Boolean {
  if (!hasCalendarPermission) return false
  if (event.googleCalendarId.isNullOrBlank() || event.googleEventId.isNullOrBlank()) return false
  val calendar = calendars.firstOrNull { it.id == event.calendarId }
  return calendar?.canEdit != false
}

fun isTaskEditable(
  task: TaskItem,
  isGoogleTasksConnected: Boolean,
): Boolean {
  if (task.isSubtask) return false
  return !task.isGoogleTask || (isGoogleTasksConnected && !task.remoteTaskId.isNullOrBlank())
}

sealed interface DragSchedulePayload {
  val title: String

  data class Event(
    val event: CalendarEvent,
    val sourceDate: LocalDate,
  ) : DragSchedulePayload {
    override val title: String get() = event.title
  }

  data class Task(
    val task: TaskItem,
    val sourceDate: LocalDate?,
  ) : DragSchedulePayload {
    override val title: String get() = task.title
  }
}

sealed interface ScheduleDropTarget {
  data class DayCell(val date: LocalDate) : ScheduleDropTarget
  data class SidebarDay(val date: LocalDate) : ScheduleDropTarget
  data object AnytimeTasks : ScheduleDropTarget
  data object PinnedAnytimeTasks : ScheduleDropTarget
  data class TaskListDrop(val listInfo: TaskListInfo) : ScheduleDropTarget
}

data class ActiveScheduleDrag(
  val payload: DragSchedulePayload,
  val pointerInRoot: Offset,
)

private data class DropTargetEntry(
  val boundsInRoot: Rect,
  val priority: Int,
)

val LocalLargeScreenDragDropState = staticCompositionLocalOf<LargeScreenDragDropState?> { null }

@Stable
class LargeScreenDragDropState {
  var rootCoordinates: LayoutCoordinates? by mutableStateOf(null)
  var activeDrag: ActiveScheduleDrag? by mutableStateOf(null)
  private val targets = mutableStateMapOf<ScheduleDropTarget, DropTargetEntry>()

  val hoveredTarget: ScheduleDropTarget? by derivedStateOf {
    val drag = activeDrag ?: return@derivedStateOf null
    targets.entries
      .asSequence()
      .filter { (target, entry) ->
        entry.boundsInRoot.contains(drag.pointerInRoot) && canAccept(drag.payload, target)
      }
      .sortedWith(
        compareByDescending<Map.Entry<ScheduleDropTarget, DropTargetEntry>> { it.value.priority }
          .thenBy { it.value.boundsInRoot.width * it.value.boundsInRoot.height },
      )
      .firstOrNull()
      ?.key
  }

  fun canAccept(payload: DragSchedulePayload, target: ScheduleDropTarget): Boolean {
    return when (payload) {
      is DragSchedulePayload.Event -> when (target) {
        is ScheduleDropTarget.DayCell -> target.date != payload.sourceDate
        is ScheduleDropTarget.SidebarDay -> target.date != payload.sourceDate
        ScheduleDropTarget.AnytimeTasks,
        ScheduleDropTarget.PinnedAnytimeTasks,
        is ScheduleDropTarget.TaskListDrop -> false
      }
      is DragSchedulePayload.Task -> when (target) {
        is ScheduleDropTarget.DayCell -> target.date != payload.task.dueDate
        is ScheduleDropTarget.SidebarDay -> target.date != payload.task.dueDate
        ScheduleDropTarget.AnytimeTasks,
        ScheduleDropTarget.PinnedAnytimeTasks,
        is ScheduleDropTarget.TaskListDrop ->
          payload.task.dueDate != null
      }
    }
  }

  fun isDraggingEvent(eventId: Long, date: LocalDate? = null): Boolean {
    val payload = activeDrag?.payload as? DragSchedulePayload.Event ?: return false
    if (payload.event.id != eventId) return false
    return date == null || payload.sourceDate == date
  }

  fun isDraggingTask(taskId: Long): Boolean {
    val payload = activeDrag?.payload as? DragSchedulePayload.Task ?: return false
    return payload.task.id == taskId
  }

  fun registerTarget(target: ScheduleDropTarget, boundsInRoot: Rect, priority: Int) {
    if (boundsInRoot.width <= 0f || boundsInRoot.height <= 0f) {
      targets.remove(target)
    } else {
      targets[target] = DropTargetEntry(boundsInRoot = boundsInRoot, priority = priority)
    }
  }

  fun unregisterTarget(target: ScheduleDropTarget) {
    targets.remove(target)
  }

  fun startDrag(payload: DragSchedulePayload, pointerInRoot: Offset) {
    activeDrag = ActiveScheduleDrag(payload = payload, pointerInRoot = pointerInRoot)
  }

  fun updateDrag(pointerInRoot: Offset) {
    val current = activeDrag ?: return
    activeDrag = current.copy(pointerInRoot = pointerInRoot)
  }

  fun finishDrag(onDrop: (DragSchedulePayload, ScheduleDropTarget) -> Unit) {
    val current = activeDrag
    val target = hoveredTarget
    activeDrag = null
    if (current != null && target != null && canAccept(current.payload, target)) {
      onDrop(current.payload, target)
    }
  }

  fun cancelDrag() {
    activeDrag = null
  }
}

@Composable
fun rememberLargeScreenDragDropState(): LargeScreenDragDropState {
  return remember { LargeScreenDragDropState() }
}

fun Modifier.scheduleDragSource(
  enabled: Boolean,
  dragKey: Any,
  payloadProvider: () -> DragSchedulePayload,
  onDrop: (DragSchedulePayload, ScheduleDropTarget) -> Unit,
): Modifier = composed {
  val dragState = LocalLargeScreenDragDropState.current
  if (!enabled || dragState == null) {
    return@composed this
  }
  val haptic = LocalHapticFeedback.current
  val currentPayloadProvider by rememberUpdatedState(payloadProvider)
  val currentOnDrop by rememberUpdatedState(onDrop)
  var itemCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

  this
    .onGloballyPositioned { coords ->
      itemCoordinates = coords
    }
    .pointerInput(dragState, dragKey) {
      detectDragGesturesAfterLongPress(
        onDragStart = { localOffset ->
          val rootCoords = dragState.rootCoordinates
          val coords = itemCoordinates
          val pointerInRoot = if (
            rootCoords != null && rootCoords.isAttached &&
            coords != null && coords.isAttached
          ) {
            rootCoords.localPositionOf(coords, localOffset)
          } else {
            localOffset
          }
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          dragState.startDrag(currentPayloadProvider(), pointerInRoot)
        },
        onDrag = { change, dragAmount ->
          change.consume()
          val rootCoords = dragState.rootCoordinates
          val coords = itemCoordinates
          val nextPointer = if (
            rootCoords != null && rootCoords.isAttached &&
            coords != null && coords.isAttached
          ) {
            rootCoords.localPositionOf(coords, change.position)
          } else {
            (dragState.activeDrag?.pointerInRoot ?: Offset.Zero) + dragAmount
          }
          dragState.updateDrag(nextPointer)
        },
        onDragEnd = {
          dragState.finishDrag(currentOnDrop)
        },
        onDragCancel = {
          dragState.cancelDrag()
        },
      )
    }
}

fun Modifier.scheduleDropTarget(
  target: ScheduleDropTarget,
  priority: Int = 1,
): Modifier = composed {
  val dragState = LocalLargeScreenDragDropState.current ?: return@composed this

  DisposableEffect(dragState, target) {
    onDispose {
      dragState.unregisterTarget(target)
    }
  }

  this.onGloballyPositioned { coords ->
    val rootCoords = dragState.rootCoordinates
    if (rootCoords != null && rootCoords.isAttached && coords.isAttached) {
      val bounds = rootCoords.localBoundingBoxOf(coords, clipBounds = true)
      dragState.registerTarget(target, bounds, priority)
    } else {
      dragState.unregisterTarget(target)
    }
  }
}

@Composable
fun LargeScreenDragOverlay(
  dragState: LargeScreenDragDropState,
  modifier: Modifier = Modifier,
) {
  val drag = dragState.activeDrag ?: return
  val hovered = dragState.hoveredTarget
  val density = LocalDensity.current
  var containerSize by remember { mutableStateOf(IntSize.Zero) }
  var previewSize by remember { mutableStateOf(IntSize.Zero) }

  val targetBadgeText = when (hovered) {
    is ScheduleDropTarget.DayCell -> hovered.date.format(DROP_BADGE_DATE_FORMATTER)
    is ScheduleDropTarget.SidebarDay -> hovered.date.format(DROP_BADGE_DATE_FORMATTER)
    ScheduleDropTarget.AnytimeTasks,
    ScheduleDropTarget.PinnedAnytimeTasks,
    is ScheduleDropTarget.TaskListDrop -> "Anytime Tasks"
    null -> null
  }

  val accentColor = when (val payload = drag.payload) {
    is DragSchedulePayload.Event -> rememberEventAccentColor(payload.event.colorInt)
    is DragSchedulePayload.Task -> MaterialTheme.colorScheme.tertiary
  }
  val eventPresentation = remember(drag.payload) {
    (drag.payload as? DragSchedulePayload.Event)?.let {
      presentAgendaEvent(it.event.title, it.event.calendarName)
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .onSizeChanged { containerSize = it },
  ) {
    val verticalLiftPx = with(density) { 44.dp.toPx() }
    val horizontalMarginPx = with(density) { 8.dp.roundToPx() }
    val rawX = (drag.pointerInRoot.x - previewSize.width / 2f).roundToInt()
    val rawY = (drag.pointerInRoot.y - previewSize.height - verticalLiftPx).roundToInt()
    val maxX = (containerSize.width - previewSize.width - horizontalMarginPx).coerceAtLeast(horizontalMarginPx)
    val maxY = (containerSize.height - previewSize.height - horizontalMarginPx).coerceAtLeast(horizontalMarginPx)
    val clampedX = if (previewSize.width > 0 && containerSize.width > 0) {
      rawX.coerceIn(horizontalMarginPx, maxX)
    } else {
      rawX.coerceAtLeast(0)
    }
    val clampedY = if (previewSize.height > 0 && containerSize.height > 0) {
      rawY.coerceIn(horizontalMarginPx, maxY)
    } else {
      rawY.coerceAtLeast(0)
    }

    Surface(
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.surfaceContainerHighest,
      tonalElevation = 6.dp,
      shadowElevation = 12.dp,
      border = BorderStroke(1.5.dp, accentColor),
      modifier = Modifier
        .offset { IntOffset(clampedX, clampedY) }
        .onSizeChanged { previewSize = it }
        .widthIn(min = 160.dp, max = 260.dp)
        .testTag("drag_preview_overlay"),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          when (drag.payload) {
            is DragSchedulePayload.Event -> {
              val emoji = eventPresentation?.emoji
              if (emoji != null) {
                Text(
                  text = emoji,
                  fontSize = 16.sp,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              } else {
                Box(
                  modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accentColor),
                )
              }
            }
            is DragSchedulePayload.Task -> {
              Icon(
                imageVector = Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp),
              )
            }
          }
          Text(
            text = eventPresentation?.title?.ifBlank { "(No title)" }
              ?: drag.payload.title.ifBlank { "(No title)" },
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (targetBadgeText != null) {
          Surface(
            shape = MaterialTheme.shapes.extraSmall,
            color = MaterialTheme.colorScheme.primaryContainer,
          ) {
            Text(
              text = "Move to $targetBadgeText",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
fun PinnedAnytimeDropBanner(
  dragState: LargeScreenDragDropState?,
  modifier: Modifier = Modifier,
) {
  val taskDrag = dragState?.activeDrag?.payload as? DragSchedulePayload.Task
  val visible = taskDrag != null && taskDrag.task.dueDate != null
  val isHovered = dragState?.hoveredTarget == ScheduleDropTarget.PinnedAnytimeTasks

  AnimatedVisibility(
    visible = visible,
    enter = slideInVertically { it / 2 } + fadeIn(),
    exit = slideOutVertically { it / 2 } + fadeOut(),
    modifier = modifier,
  ) {
    Surface(
      shape = MaterialTheme.shapes.medium,
      color = if (isHovered) {
        MaterialTheme.colorScheme.tertiaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
      },
      tonalElevation = if (isHovered) 6.dp else 3.dp,
      shadowElevation = 4.dp,
      border = BorderStroke(
        width = if (isHovered) 2.dp else 1.dp,
        color = if (isHovered) {
          MaterialTheme.colorScheme.tertiary
        } else {
          MaterialTheme.colorScheme.outlineVariant
        },
      ),
      modifier = Modifier
        .fillMaxWidth()
        .scheduleDropTarget(ScheduleDropTarget.PinnedAnytimeTasks, priority = 3)
        .testTag("pinned_anytime_drop_zone"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.EventBusy,
          contentDescription = null,
          tint = if (isHovered) {
            MaterialTheme.colorScheme.onTertiaryContainer
          } else {
            MaterialTheme.colorScheme.tertiary
          },
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = if (isHovered) "Release to move to Anytime Tasks" else "Drop here for Anytime Tasks",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
          color = if (isHovered) {
            MaterialTheme.colorScheme.onTertiaryContainer
          } else {
            MaterialTheme.colorScheme.onSurface
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
