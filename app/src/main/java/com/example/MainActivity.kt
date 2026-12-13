package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.calendar.DeviceCalendarRepository
import com.example.data.contacts.AndroidTextClassifierAdapter
import com.example.data.contacts.DeviceContactMatcher
import com.example.data.intents.ExternalActionLauncher
import com.example.data.intents.LaunchOutcome
import com.example.data.local.CadenceDatabase
import com.example.data.local.RoomTaskRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.domain.parser.NaturalLanguageParser
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaViewModel
import com.example.ui.screens.CadenceRootScreen
import com.example.ui.theme.CadenceTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val appContext = applicationContext
    val contactMatcher = DeviceContactMatcher(appContext)
    val textClassifierAdapter = AndroidTextClassifierAdapter(appContext)
    val smartActionExtractor = SmartActionExtractor(
      contactMatcher = contactMatcher,
      systemEntityClassifier = textClassifierAdapter,
    )
    val naturalLanguageParser = NaturalLanguageParser(smartActionExtractor)
    val calendarRepository = DeviceCalendarRepository(appContext, smartActionExtractor)
    val database = CadenceDatabase.getInstance(appContext)
    val taskRepository = RoomTaskRepository(database.taskDao(), smartActionExtractor)
    val preferencesRepository = UserPreferencesRepository(appContext)
    val actionLauncher = ExternalActionLauncher(this)

    val viewModelFactory = AgendaViewModel.Factory(
      calendarRepository = calendarRepository,
      taskRepository = taskRepository,
      preferencesRepository = preferencesRepository,
      naturalLanguageParser = naturalLanguageParser,
      smartActionExtractor = smartActionExtractor,
      initialContactsPermission = contactMatcher.hasContactsPermission(),
      onInvalidateContactsCache = { contactMatcher.invalidateCache() },
    )

    setContent {
      CadenceTheme {
        val viewModel: AgendaViewModel = viewModel(factory = viewModelFactory)
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        var isSearchVisible by rememberSaveable { mutableStateOf(false) }
        var hasPromptedInitialCalendar by rememberSaveable { mutableStateOf(false) }

        fun checkPermission(permission: String): Boolean {
          return ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        }

        val calendarPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission(),
        ) { granted ->
          viewModel.onPermissionsUpdated(
            calendarGranted = granted,
            contactsGranted = checkPermission(Manifest.permission.READ_CONTACTS),
          )
        }

        val contactsPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission(),
        ) { granted ->
          viewModel.onPermissionsUpdated(
            calendarGranted = checkPermission(Manifest.permission.READ_CALENDAR),
            contactsGranted = granted,
          )
        }

        // Request only READ_CALENDAR initially if not yet granted
        LaunchedEffect(Unit) {
          if (!hasPromptedInitialCalendar && !checkPermission(Manifest.permission.READ_CALENDAR)) {
            hasPromptedInitialCalendar = true
            calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
          }
        }

        // Refresh calendar & permissions when returning from Google Calendar floating view or Settings
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              viewModel.onPermissionsUpdated(
                calendarGranted = checkPermission(Manifest.permission.READ_CALENDAR),
                contactsGranted = checkPermission(Manifest.permission.READ_CONTACTS),
              )
            }
          }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        fun handleOutcome(outcome: LaunchOutcome) {
          if (outcome is LaunchOutcome.Unavailable) {
            scope.launch {
              snackbarHostState.showSnackbar(outcome.message)
            }
          }
        }

        val hasOverlayOpen = uiState.isQuickAddOpen || uiState.editingTask != null || isSearchVisible

        Box(
          modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
              if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
              val isShortcutModifier = event.isCtrlPressed || event.isMetaPressed
              when {
                isShortcutModifier && event.key == Key.N -> {
                  viewModel.openQuickAdd()
                  true
                }
                isShortcutModifier && event.key == Key.F -> {
                  isSearchVisible = !isSearchVisible
                  true
                }
                !hasOverlayOpen && event.key == Key.T -> {
                  viewModel.jumpToToday()
                  true
                }
                !hasOverlayOpen && event.key == Key.DirectionLeft -> {
                  viewModel.shiftSelectedDay(-1)
                  true
                }
                !hasOverlayOpen && event.key == Key.DirectionRight -> {
                  viewModel.shiftSelectedDay(1)
                  true
                }
                else -> false
              }
            },
        ) {
          CadenceRootScreen(
            uiState = uiState,
            smartActionExtractor = smartActionExtractor,
            snackbarHostState = snackbarHostState,
            isSearchVisible = isSearchVisible,
            onToggleSearch = { isSearchVisible = it },
            onSelectSection = viewModel::selectSection,
            onSelectDate = viewModel::selectDate,
            onJumpToToday = viewModel::jumpToToday,
            onPreviousMonth = { viewModel.shiftMonth(-1) },
            onNextMonth = { viewModel.shiftMonth(1) },
            onToggleMonthExpanded = viewModel::toggleMonthExpanded,
            onSelectFilter = viewModel::setFilter,
            onSearchQueryChange = viewModel::setSearchQuery,
            onRequestCalendarPermission = {
              calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
            },
            onRequestContactsPermission = {
              contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            onDismissContactsPrompt = viewModel::dismissContactsPrompt,
            onOpenSettings = { handleOutcome(actionLauncher.openAppSettings()) },
            onOpenEventInGoogleCalendar = { event ->
              handleOutcome(actionLauncher.openGoogleCalendarView(event))
            },
            onEditEventInGoogleCalendar = { event ->
              handleOutcome(actionLauncher.openGoogleCalendarEdit(event))
            },
            onCreateEventInGoogleCalendar = { draft ->
              val outcome = if (draft != null) {
                actionLauncher.openGoogleCalendarInsert(
                  title = draft.title,
                  date = draft.date,
                  startTime = draft.startTime,
                  endTime = draft.endTime,
                  location = draft.location,
                )
              } else {
                actionLauncher.openGoogleCalendarInsert(date = uiState.selectedDate)
              }
              handleOutcome(outcome)
            },
            onOpenGoogleTasks = {
              handleOutcome(actionLauncher.openGoogleTasks())
            },
            onInspectItem = viewModel::inspectItem,
            onExecuteSmartAction = { action ->
              handleOutcome(actionLauncher.executeSmartAction(action))
            },
            onToggleTaskCompleted = viewModel::toggleTaskCompleted,
            onOpenTaskEditor = viewModel::openTaskEditor,
            onCloseTaskEditor = viewModel::closeTaskEditor,
            onSaveTask = viewModel::saveTask,
            onDeleteTask = viewModel::deleteTask,
            onOpenQuickAdd = viewModel::openQuickAdd,
            onCloseQuickAdd = viewModel::closeQuickAdd,
            onQuickAddInputChange = viewModel::updateQuickAddInput,
            onQuickAddForceTaskChange = viewModel::setQuickAddForceTask,
            onSaveQuickAddTask = { viewModel.saveQuickAddTask() },
            onToggleCalendarVisibility = viewModel::toggleCalendarVisibility,
            onSetShowCompletedTasks = viewModel::setShowCompletedTasks,
            onSetUse24HourFormat = viewModel::setUse24HourFormat,
            onSetShowWeekNumbers = viewModel::setShowWeekNumbers,
          )
        }
      }
    }
  }

  override fun onProvideKeyboardShortcuts(
    data: MutableList<KeyboardShortcutGroup>?,
    menu: Menu?,
    deviceId: Int,
  ) {
    super.onProvideKeyboardShortcuts(data, menu, deviceId)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && data != null) {
      val shortcuts = listOf(
        KeyboardShortcutInfo("Quick Add Event or Task", android.view.KeyEvent.KEYCODE_N, android.view.KeyEvent.META_CTRL_ON),
        KeyboardShortcutInfo("Search Schedule", android.view.KeyEvent.KEYCODE_F, android.view.KeyEvent.META_CTRL_ON),
        KeyboardShortcutInfo("Jump to Today", android.view.KeyEvent.KEYCODE_T, 0),
      )
      data.add(KeyboardShortcutGroup("Cadence", shortcuts))
    }
  }
}
