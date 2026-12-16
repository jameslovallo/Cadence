package com.example

import android.Manifest
import android.app.Activity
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
import androidx.activity.result.IntentSenderRequest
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
import com.example.data.calendar.RestGoogleCalendarRepository
import com.example.data.contacts.AndroidTextClassifierAdapter
import com.example.data.contacts.DeviceContactMatcher
import com.example.data.intents.ExternalActionLauncher
import com.example.data.intents.LaunchOutcome
import com.example.data.local.CadenceDatabase
import com.example.data.local.RoomTaskRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.tasks.RestGoogleTasksRepository
import com.example.domain.parser.NaturalLanguageParser
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaViewModel
import com.example.ui.screens.CadenceRootScreen
import com.example.ui.theme.CadenceTheme
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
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
    val database = CadenceDatabase.getInstance(appContext)
    val calendarRepository = RestGoogleCalendarRepository(
      smartActionExtractor,
      database.calendarEventDao(),
    )
    val taskRepository = RoomTaskRepository(
      database.taskDao(),
      smartActionExtractor,
      database.googleTaskScheduleDao(),
    )
    val googleTasksRepository = RestGoogleTasksRepository(
      smartActionExtractor = smartActionExtractor,
      cacheDao = database.googleTaskCacheDao(),
    )
    val preferencesRepository = UserPreferencesRepository(appContext)
    val actionLauncher = ExternalActionLauncher(this)
    val authorizationClient = Identity.getAuthorizationClient(this)

    val viewModelFactory = AgendaViewModel.Factory(
      calendarRepository = calendarRepository,
      taskRepository = taskRepository,
      googleTasksRepository = googleTasksRepository,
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
        var googleTasksAccessToken by remember { mutableStateOf<String?>(null) }
        var hasRetriedGoogleTasksAuthorization by remember { mutableStateOf(false) }
        var googleCalendarAccessToken by remember { mutableStateOf<String?>(null) }
        var hasRetriedGoogleCalendarAuthorization by remember { mutableStateOf(false) }

        fun onGoogleTasksAccessToken(token: String) {
          googleTasksAccessToken = token
          viewModel.onGoogleTasksTokenReceived(token)
        }

        fun onGoogleCalendarAccessToken(token: String) {
          googleCalendarAccessToken = token
          viewModel.onGoogleCalendarTokenReceived(token)
        }

        fun checkPermission(permission: String): Boolean {
          return ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        }

        val contactsPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission(),
        ) { granted ->
          viewModel.onPermissionsUpdated(contactsGranted = granted)
        }

        val googleTasksAuthLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
          if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            runCatching {
              authorizationClient.getAuthorizationResultFromIntent(result.data)
            }.onSuccess { authResult ->
              val token = authResult.accessToken
              if (!token.isNullOrBlank()) {
                onGoogleTasksAccessToken(token)
              } else {
                viewModel.onGoogleTasksAuthFailed("Google did not return a Tasks access token.")
              }
            }.onFailure { err ->
              viewModel.onGoogleTasksAuthFailed(
                err.localizedMessage ?: "Google Tasks authorization failed.",
              )
            }
          }
        }

        val googleCalendarAuthLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
          if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            runCatching {
              authorizationClient.getAuthorizationResultFromIntent(result.data)
            }.onSuccess { authResult ->
              val token = authResult.accessToken
              if (!token.isNullOrBlank()) {
                onGoogleCalendarAccessToken(token)
              } else {
                viewModel.onGoogleCalendarAuthFailed("Google did not return a Calendar access token.")
              }
            }.onFailure { err ->
              viewModel.onGoogleCalendarAuthFailed(
                err.localizedMessage ?: "Google Calendar authorization failed.",
              )
            }
          }
        }

        fun requestGoogleTasksAuthorization(interactive: Boolean) {
          val authRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(RestGoogleTasksRepository.GOOGLE_TASKS_SCOPE)))
            .build()

          authorizationClient.authorize(authRequest)
            .addOnSuccessListener { authResult ->
              if (authResult.hasResolution()) {
                if (interactive) {
                  val pendingIntent = authResult.pendingIntent
                  if (pendingIntent != null) {
                    googleTasksAuthLauncher.launch(
                      IntentSenderRequest.Builder(pendingIntent).build(),
                    )
                  } else {
                    viewModel.onGoogleTasksAuthFailed("Unable to open Google Tasks authorization.")
                  }
                }
              } else {
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                  onGoogleTasksAccessToken(token)
                }
              }
            }
            .addOnFailureListener { exception ->
              if (interactive) {
                val message = when (val apiEx = exception as? ApiException) {
                  null -> exception.localizedMessage ?: "Unable to connect Google Tasks."
                  else -> when (apiEx.statusCode) {
                    CommonStatusCodes.DEVELOPER_ERROR ->
                      "Google Tasks OAuth Android client ID for $packageName is not registered in Google Cloud Console yet."
                    else -> apiEx.localizedMessage ?: "Google Tasks authorization error (${apiEx.statusCode})."
                  }
                }
                viewModel.onGoogleTasksAuthFailed(message)
              }
            }
        }

        fun requestGoogleCalendarAuthorization(interactive: Boolean) {
          val authRequest = AuthorizationRequest.builder()
            .setRequestedScopes(
              listOf(
                Scope(RestGoogleCalendarRepository.GOOGLE_CALENDAR_LIST_SCOPE),
                Scope(RestGoogleCalendarRepository.GOOGLE_CALENDAR_EVENTS_SCOPE),
              ),
            )
            .build()

          authorizationClient.authorize(authRequest)
            .addOnSuccessListener { authResult ->
              if (authResult.hasResolution()) {
                if (interactive) {
                  val pendingIntent = authResult.pendingIntent
                  if (pendingIntent != null) {
                    googleCalendarAuthLauncher.launch(
                      IntentSenderRequest.Builder(pendingIntent).build(),
                    )
                  } else {
                    viewModel.onGoogleCalendarAuthFailed("Unable to open Google Calendar authorization.")
                  }
                }
              } else {
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                  onGoogleCalendarAccessToken(token)
                }
              }
            }
            .addOnFailureListener { exception ->
              if (interactive) {
                val message = when (val apiEx = exception as? ApiException) {
                  null -> exception.localizedMessage ?: "Unable to connect Google Calendar."
                  else -> when (apiEx.statusCode) {
                    CommonStatusCodes.DEVELOPER_ERROR ->
                      "Google Calendar OAuth Android client ID for $packageName is not registered in Google Cloud Console yet."
                    else -> apiEx.localizedMessage ?: "Google Calendar authorization error (${apiEx.statusCode})."
                  }
                }
                viewModel.onGoogleCalendarAuthFailed(message)
              }
            }
        }

        LaunchedEffect(uiState.googleTasksNeedsReauthorization, googleTasksAccessToken) {
          val rejectedToken = googleTasksAccessToken ?: return@LaunchedEffect
          if (!uiState.googleTasksNeedsReauthorization || hasRetriedGoogleTasksAuthorization) {
            return@LaunchedEffect
          }

          hasRetriedGoogleTasksAuthorization = true
          authorizationClient.clearToken(
            ClearTokenRequest.builder().setToken(rejectedToken).build(),
          ).addOnSuccessListener {
            googleTasksAccessToken = null
            requestGoogleTasksAuthorization(interactive = true)
          }.addOnFailureListener {
            viewModel.onGoogleTasksAuthFailed(
              "Google Tasks authorization expired. Select Connect to sign in again.",
            )
          }
        }

        LaunchedEffect(
          uiState.isGoogleTasksConnected,
          uiState.isSyncingGoogleTasks,
          uiState.googleTasksError,
        ) {
          if (
            uiState.isGoogleTasksConnected &&
            !uiState.isSyncingGoogleTasks &&
            uiState.googleTasksError == null
          ) {
            hasRetriedGoogleTasksAuthorization = false
          }
        }

        LaunchedEffect(uiState.googleCalendarNeedsReauthorization, googleCalendarAccessToken) {
          val rejectedToken = googleCalendarAccessToken ?: return@LaunchedEffect
          if (!uiState.googleCalendarNeedsReauthorization || hasRetriedGoogleCalendarAuthorization) {
            return@LaunchedEffect
          }

          hasRetriedGoogleCalendarAuthorization = true
          authorizationClient.clearToken(
            ClearTokenRequest.builder().setToken(rejectedToken).build(),
          ).addOnSuccessListener {
            googleCalendarAccessToken = null
            requestGoogleCalendarAuthorization(interactive = true)
          }.addOnFailureListener {
            viewModel.onGoogleCalendarAuthFailed(
              "Google Calendar authorization expired. Select Connect to sign in again.",
            )
          }
        }

        LaunchedEffect(uiState.hasCalendarPermission, uiState.googleCalendarNeedsReauthorization) {
          if (uiState.hasCalendarPermission && !uiState.googleCalendarNeedsReauthorization) {
            hasRetriedGoogleCalendarAuthorization = false
          }
        }

        // Check silent Google Tasks authorization on startup; interactive permission/account prompts live on Settings
        LaunchedEffect(Unit) {
          requestGoogleTasksAuthorization(interactive = false)
          requestGoogleCalendarAuthorization(interactive = false)
        }

        // Refresh calendar, permissions, & Google Tasks when returning from external views or Settings
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              viewModel.onPermissionsUpdated(
                contactsGranted = checkPermission(Manifest.permission.READ_CONTACTS),
              )
              viewModel.refreshCalendar()
              if (uiState.isGoogleTasksConnected) {
                viewModel.refreshGoogleTasks()
              }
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

        val hasOverlayOpen = uiState.isQuickAddOpen ||
          uiState.editingTask != null ||
          uiState.editingEvent != null ||
          uiState.isCreateTaskListOpen ||
          isSearchVisible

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
            onSearchQueryChange = viewModel::setSearchQuery,
            onRequestCalendarPermission = {
              hasRetriedGoogleCalendarAuthorization = false
              requestGoogleCalendarAuthorization(interactive = true)
            },
            onRequestContactsPermission = {
              contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            onOpenEventInGoogleCalendar = { event ->
              viewModel.openEventEditor(event)
            },
            onEditEventInGoogleCalendar = { event ->
              viewModel.openEventEditor(event)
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
            onOpenGoogleTasks = { task ->
              handleOutcome(actionLauncher.openGoogleTask(task))
            },
            onOpenGoogleCalendar = {
              handleOutcome(actionLauncher.openGoogleCalendar())
            },
            onConnectGoogleTasks = {
              hasRetriedGoogleTasksAuthorization = false
              requestGoogleTasksAuthorization(interactive = true)
            },
            onDismissGoogleCalendarError = viewModel::dismissGoogleCalendarError,
            onRefreshGoogleTasks = viewModel::refreshGoogleTasks,
            onSyncGoogleAccounts = {
              viewModel.refreshCalendar()
              if (uiState.isGoogleTasksConnected) {
                viewModel.refreshGoogleTasks()
              }
            },
            onDismissGoogleTasksError = viewModel::dismissGoogleTasksError,
            onInspectItem = viewModel::inspectItem,
            onExecuteSmartAction = { action ->
              handleOutcome(actionLauncher.executeSmartAction(action))
            },
            onToggleTaskCompleted = viewModel::toggleTaskCompleted,
            onDeleteCompletedTask = viewModel::deleteCompletedTask,
            onOpenTaskEditor = viewModel::openTaskEditor,
            onCloseTaskEditor = viewModel::closeTaskEditor,
            onCloseEventEditor = viewModel::closeEventEditor,
            onSaveTask = viewModel::saveTask,
            onSaveEvent = viewModel::saveEvent,
            onDeleteTask = viewModel::deleteTask,
            onAddSubtask = viewModel::addSubtask,
            onSaveNewTaskWithSubtasks = viewModel::saveTaskWithSubtasks,
            onSelectQuickAddCalendar = viewModel::selectQuickAddCalendar,
            onSelectQuickAddTaskList = viewModel::selectQuickAddTaskList,
            onSaveTaskWithDetails = viewModel::saveTask,
            onSaveNewTaskWithDetails = viewModel::saveTaskWithSubtasks,
            onOpenQuickAdd = viewModel::openQuickAdd,
            onCloseQuickAdd = viewModel::closeQuickAdd,
            onQuickAddInputChange = viewModel::updateQuickAddInput,
            onQuickAddForceTaskChange = viewModel::setQuickAddForceTask,
            onSaveQuickAddTask = { viewModel.saveQuickAddTask() },
            onToggleCalendarVisibility = viewModel::toggleCalendarVisibility,
            onSetShowCompletedTasks = viewModel::setShowCompletedTasks,
            onSetUse24HourFormat = viewModel::setUse24HourFormat,
            onSetShowWeekNumbers = viewModel::setShowWeekNumbers,
            onSetUseOriginalCalendarColors = viewModel::setUseOriginalCalendarColors,
            onAddCalendarEventFilter = viewModel::addCalendarEventFilter,
            onUpdateCalendarEventFilter = viewModel::updateCalendarEventFilter,
            onRemoveCalendarEventFilter = viewModel::removeCalendarEventFilter,
            onOpenCreateTaskList = viewModel::openCreateTaskList,
            onCloseCreateTaskList = viewModel::closeCreateTaskList,
            onCreateTaskList = viewModel::createTaskList,
            onOpenNewTaskInList = viewModel::openNewTaskInList,
            onToggleTaskListCollapsed = viewModel::toggleTaskListCollapsed,
            onReorderTaskLists = viewModel::setTaskListOrder,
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
