package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowWidthSizeClass
import com.example.domain.model.CalendarAccountInfo
import com.example.domain.model.CalendarEvent
import com.example.domain.model.CreationMode
import com.example.domain.model.InvitationResponse
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.model.TaskListInfo
import com.example.domain.model.organizeTasksWithSubtasks
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaUiState
import com.example.ui.agenda.AppSection
import com.example.ui.components.CreateCalendarBottomSheet
import com.example.ui.components.CreateTaskListBottomSheet
import com.example.ui.components.EventAgendaRow
import com.example.ui.components.FantasticalMonthGrid
import com.example.ui.components.FantasticalWeekStrip
import com.example.ui.components.FullMonthCalendarPane
import com.example.ui.components.ScheduleEditorBottomSheet
import com.example.ui.components.ScreenHeader
import com.example.ui.components.ScreenHeaderTitle
import com.example.ui.components.TaskAgendaRow
import com.example.ui.components.TouchDrivenCalendarTransition
import com.example.ui.components.agendaSortTimeOn
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.ui.components.DragSchedulePayload
import com.example.ui.components.LargeScreenDragOverlay
import com.example.ui.components.LocalLargeScreenDragDropState
import com.example.ui.components.PinnedAnytimeDropBanner
import com.example.ui.components.ScheduleDropTarget
import com.example.ui.components.isCalendarEventEditable
import com.example.ui.components.isTaskEditable
import com.example.ui.components.rememberLargeScreenDragDropState
import com.example.ui.components.scheduleDragSource
import com.example.ui.components.scheduleDropTarget
import com.example.ui.theme.LocalUseOriginalCalendarColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter


private val HEADER_MONTH_FORMATTER = DateTimeFormatter.ofPattern("MMMM yyyy")

@Composable
internal fun AgendaPrimaryPane(
  uiState: AgendaUiState,
  isSearchVisible: Boolean,
  onToggleSearch: (Boolean) -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onJumpToToday: () -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onToggleMonthExpanded: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onEventClick: (CalendarEvent) -> Unit,
  onCreateEvent: () -> Unit,
  onCreateTask: () -> Unit,
  onTaskClick: (TaskItem) -> Unit,
  onToggleTaskCompleted: (TaskItem) -> Unit,
  onExecuteSmartAction: (SmartAction) -> Unit,
  onRespondToInvitation: (CalendarEvent, InvitationResponse) -> Unit = { _, _ -> },
  onDropScheduleItem: (DragSchedulePayload, ScheduleDropTarget) -> Unit = { _, _ -> },
) {
  var scrollRequestId by remember { mutableStateOf(0) }
  val selectDateAndScroll: (LocalDate) -> Unit = { date ->
    onSelectDate(date)
    scrollRequestId++
  }
  val jumpToTodayAndScroll: () -> Unit = {
    onJumpToToday()
    scrollRequestId++
  }

  Column(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(0.dp),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      shape = MaterialTheme.shapes.extraLarge,
      tonalElevation = 4.dp,
      shadowElevation = 4.dp,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AgendaHeaderBar(
          uiState = uiState,
          isMonthCollapsible = true,
          isSearchVisible = isSearchVisible,
          onToggleSearch = onToggleSearch,
          onToggleMonthExpanded = onToggleMonthExpanded,
          onJumpToToday = jumpToTodayAndScroll,
          onPreviousMonth = onPreviousMonth,
          onNextMonth = onNextMonth,
          onSearchQueryChange = onSearchQueryChange,
          modifier = Modifier.padding(horizontal = 16.dp),
        )

        TouchDrivenCalendarTransition(
          isExpanded = uiState.isMonthExpanded,
          onToggle = onToggleMonthExpanded,
          weekContent = {
            FantasticalWeekStrip(
              selectedDate = uiState.selectedDate,
              today = uiState.today,
              eventsByDate = uiState.eventsByDate,
              tasks = uiState.tasks,
              onSelectDate = selectDateAndScroll,
            )
          },
          monthContent = {
            FantasticalMonthGrid(
              visibleMonth = uiState.visibleMonth,
              selectedDate = uiState.selectedDate,
              today = uiState.today,
              eventsByDate = uiState.eventsByDate,
              tasks = uiState.tasks,
              showWeekNumbers = uiState.preferences.showWeekNumbers,
              onSelectDate = selectDateAndScroll,
              onPreviousMonth = onPreviousMonth,
              onNextMonth = onNextMonth,
              showMonthHeader = false,
            )
          },
        )
      }
    }

    AgendaStreamList(
      uiState = uiState,
      scrollRequestId = scrollRequestId,
      onEventClick = onEventClick,
      onTaskClick = onTaskClick,
      onToggleTaskCompleted = onToggleTaskCompleted,
      onExecuteSmartAction = onExecuteSmartAction,
      onRespondToInvitation = onRespondToInvitation,
      onCreateEvent = onCreateEvent,
      onCreateTask = onCreateTask,
      onDropScheduleItem = onDropScheduleItem,
      modifier = Modifier
        .weight(1f)
        .padding(horizontal = 16.dp),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgendaHeaderBar(
  uiState: AgendaUiState,
  isMonthCollapsible: Boolean,
  isSearchVisible: Boolean,
  onToggleSearch: (Boolean) -> Unit,
  onToggleMonthExpanded: () -> Unit,
  onJumpToToday: () -> Unit,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    val monthTitle = uiState.visibleMonth.format(HEADER_MONTH_FORMATTER)
    ScreenHeader(
      title = {
        if (isMonthCollapsible) {
          TextButton(
            onClick = onToggleMonthExpanded,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.testTag("month_toggle_button"),
          ) {
            ScreenHeaderTitle(monthTitle)
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = if (uiState.isMonthExpanded) {
                Icons.Outlined.ExpandLess
              } else {
                Icons.Outlined.ExpandMore
              },
              contentDescription = if (uiState.isMonthExpanded) "Collapse month" else "Expand month",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          ScreenHeaderTitle(monthTitle)
        }
      },
      actions = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (uiState.selectedDate != uiState.today) {
            FilledTonalButton(
              onClick = onJumpToToday,
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.testTag("today_button"),
            ) {
              Text("Today", style = MaterialTheme.typography.labelMedium)
            }
          }
          if (isMonthCollapsible && uiState.isMonthExpanded) {
            TooltipBox(
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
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
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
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
          } else {
            TooltipBox(
              positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
              tooltip = { PlainTooltip { Text("Search schedule") } },
              state = rememberTooltipState(),
            ) {
              IconButton(
                onClick = { onToggleSearch(!isSearchVisible) },
                modifier = Modifier.testTag("search_toggle_button"),
              ) {
                Icon(
                  imageVector = if (isSearchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                  contentDescription = if (isSearchVisible) "Close search" else "Search",
                )
              }
            }
          }
        }
      },
    )
    AnimatedVisibility(
      visible = isSearchVisible && !(isMonthCollapsible && uiState.isMonthExpanded),
      enter = expandVertically(spring()) + fadeIn(),
      exit = shrinkVertically(spring()) + fadeOut(),
    ) {
      OutlinedTextField(
        value = uiState.searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = { Text("Search events, locations, or tasks") },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
          if (uiState.searchQuery.isNotEmpty()) {
            IconButton(onClick = { onSearchQueryChange("") }) {
              Icon(Icons.Outlined.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
          capitalization = KeyboardCapitalization.Sentences,
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("phone_search_field"),
      )
    }
  }
}

