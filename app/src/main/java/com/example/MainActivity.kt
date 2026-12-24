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
import androidx.compose.runtime.rememberUpdatedState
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
import com.example.domain.model.CreationMode
import com.example.domain.parser.SmartActionExtractor
import com.example.ui.agenda.AgendaViewModel
import com.example.ui.agenda.AppSection
import com.example.ui.auth.GoogleAuthFailureAction
import com.example.ui.auth.GoogleAuthService
import com.example.ui.auth.GoogleAuthSuccessAction
import com.example.ui.auth.authorizationResultErrorMessage
import com.example.ui.auth.buildAuthorizationRequest
import com.example.ui.auth.decideOnAuthorizationFailure
import com.example.ui.auth.decideOnAuthorizationSuccess
import com.example.ui.auth.describeAuthorizationError
import com.example.ui.auth.missingAuthorizationTokenMessage
import com.example.ui.auth.tokenFromAuthorizationResult
import com.example.ui.screens.CadenceRootScreen
import com.example.ui.theme.CadenceTheme
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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
    val database = CadenceDatabase.getInstance(appContext)
    val calendarRepository = RestGoogleCalendarRepository(
      smartActionExtractor = smartActionExtractor,
      calendarEventDao = database.calendarEventDao(),
      calendarAccountDao = database.calendarAccountDao(),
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
        val latestUiState by rememberUpdatedState(uiState)
        var googleTasksAccessToken by remember { mutableStateOf<String?>(null) }
        var hasRetriedGoogleTasksAuthorization by remember { mutableStateOf(false) }
        var googleCalendarAccessToken by remember { mutableStateOf<String?>(null) }
        var hasRetriedGoogleCalendarAuthorization by remember { mutableStateOf(false) }

        fun onGoogleTasksAccessToken(token: String, accountEmail: String? = null) {
          googleTasksAccessToken = token
          accountEmail?.let(viewModel::onGoogleAccountEmailDiscovered)
          viewModel.onGoogleTasksTokenReceived(token)
        }

        fun onGoogleCalendarAccessToken(token: String, accountEmail: String? = null) {
          googleCalendarAccessToken = token
          viewModel.onGoogleCalendarTokenReceived(token, accountEmail)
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
              val authorized = tokenFromAuthorizationResult(authResult)
              if (authorized != null) {
                onGoogleTasksAccessToken(authorized.token, authorized.accountEmail)
              } else {
                viewModel.onGoogleTasksAuthFailed(
                  missingAuthorizationTokenMessage(GoogleAuthService.TASKS),
                )
              }
            }.onFailure { err ->
              viewModel.onGoogleTasksAuthFailed(
                authorizationResultErrorMessage(GoogleAuthService.TASKS, err.localizedMessage),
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
              val authorized = tokenFromAuthorizationResult(authResult)
              if (authorized != null) {
                onGoogleCalendarAccessToken(authorized.token, authorized.accountEmail)
              } else {
                viewModel.onGoogleCalendarAuthFailed(
                  missingAuthorizationTokenMessage(GoogleAuthService.CALENDAR),
                )
              }
            }.onFailure { err ->
              viewModel.onGoogleCalendarAuthFailed(
                authorizationResultErrorMessage(GoogleAuthService.CALENDAR, err.localizedMessage),
              )
            }
          }
        }

        fun requestGoogleTasksAuthorization(
          interactive: Boolean,
          accountEmailOverride: String? = latestUiState.preferences.googleAccountEmail,
          allowAccountFallback: Boolean = true,
          allowTransientRetry: Boolean = true,
        ) {
          val authRequest = buildAuthorizationRequest(
            scopes = listOf(Scope(RestGoogleTasksRepository.GOOGLE_TASKS_SCOPE)),
            accountEmail = accountEmailOverride,
          )

          authorizationClient.authorize(authRequest)
            .addOnSuccessListener { authResult ->
              val action = decideOnAuthorizationSuccess(
                service = GoogleAuthService.TASKS,
                interactive = interactive,
                accountEmailOverride = accountEmailOverride,
                allowAccountFallback = allowAccountFallback,
                hasResolution = authResult.hasResolution(),
                hasPendingIntent = authResult.pendingIntent != null,
                token = tokenFromAuthorizationResult(authResult),
              )
              when (action) {
                GoogleAuthSuccessAction.RetryWithoutAccountHint -> requestGoogleTasksAuthorization(
                  interactive = false,
                  accountEmailOverride = null,
                  allowAccountFallback = false,
                  allowTransientRetry = allowTransientRetry,
                )
                GoogleAuthSuccessAction.LaunchPendingIntent -> {
                  val pendingIntent = authResult.pendingIntent
                  if (pendingIntent != null) {
                    googleTasksAuthLauncher.launch(
                      IntentSenderRequest.Builder(pendingIntent).build(),
                    )
                  }
                }
                is GoogleAuthSuccessAction.DeliverToken ->
                  onGoogleTasksAccessToken(action.token, action.accountEmail)
                is GoogleAuthSuccessAction.ReportError ->
                  viewModel.onGoogleTasksAuthFailed(action.message)
                GoogleAuthSuccessAction.Ignore -> Unit
              }
            }
            .addOnFailureListener { exception ->
              val action = decideOnAuthorizationFailure(
                interactive = interactive,
                hasAccountEmailOverride = accountEmailOverride != null,
                allowAccountFallback = allowAccountFallback,
                wasPreviouslyConnected = latestUiState.preferences.wasGoogleTasksConnected,
                allowTransientRetry = allowTransientRetry,
              )
              when (action) {
                GoogleAuthFailureAction.RetryWithoutAccountHint -> requestGoogleTasksAuthorization(
                  interactive = false,
                  accountEmailOverride = null,
                  allowAccountFallback = false,
                  allowTransientRetry = allowTransientRetry,
                )
                is GoogleAuthFailureAction.RetryLater -> scope.launch {
                  delay(action.delayMillis)
                  requestGoogleTasksAuthorization(
                    interactive = false,
                    accountEmailOverride = accountEmailOverride,
                    allowAccountFallback = false,
                    allowTransientRetry = false,
                  )
                }
                GoogleAuthFailureAction.ReportError -> viewModel.onGoogleTasksAuthFailed(
                  describeAuthorizationError(GoogleAuthService.TASKS, packageName, exception),
                )
                GoogleAuthFailureAction.Ignore -> Unit
              }
            }
        }

        fun requestGoogleCalendarAuthorization(
          interactive: Boolean,
          accountEmailOverride: String? = latestUiState.preferences.googleAccountEmail,
          allowAccountFallback: Boolean = true,
          allowTransientRetry: Boolean = true,
        ) {
          val authRequest = buildAuthorizationRequest(
            scopes = listOf(Scope(RestGoogleCalendarRepository.GOOGLE_CALENDAR_SCOPE)),
            accountEmail = accountEmailOverride,
          )

          authorizationClient.authorize(authRequest)
            .addOnSuccessListener { authResult ->
              val action = decideOnAuthorizationSuccess(
                service = GoogleAuthService.CALENDAR,
                interactive = interactive,
                accountEmailOverride = accountEmailOverride,
                allowAccountFallback = allowAccountFallback,
                hasResolution = authResult.hasResolution(),
                hasPendingIntent = authResult.pendingIntent != null,
                token = tokenFromAuthorizationResult(authResult),
              )
              when (action) {
                GoogleAuthSuccessAction.RetryWithoutAccountHint -> requestGoogleCalendarAuthorization(
                  interactive = false,
                  accountEmailOverride = null,
                  allowAccountFallback = false,
                  allowTransientRetry = allowTransientRetry,
                )
                GoogleAuthSuccessAction.LaunchPendingIntent -> {
                  val pendingIntent = authResult.pendingIntent
                  if (pendingIntent != null) {
                    googleCalendarAuthLauncher.launch(
                      IntentSenderRequest.Builder(pendingIntent).build(),
                    )
                  }
                }
                is GoogleAuthSuccessAction.DeliverToken ->
                  onGoogleCalendarAccessToken(action.token, action.accountEmail)
                is GoogleAuthSuccessAction.ReportError ->
                  viewModel.onGoogleCalendarAuthFailed(action.message)
                GoogleAuthSuccessAction.Ignore -> Unit
              }
            }
            .addOnFailureListener { exception ->
              val action = decideOnAuthorizationFailure(
                interactive = interactive,
                hasAccountEmailOverride = accountEmailOverride != null,
                allowAccountFallback = allowAccountFallback,
                wasPreviouslyConnected = latestUiState.preferences.wasGoogleCalendarConnected,
                allowTransientRetry = allowTransientRetry,
              )
              when (action) {
                GoogleAuthFailureAction.RetryWithoutAccountHint -> requestGoogleCalendarAuthorization(
                  interactive = false,
                  accountEmailOverride = null,
                  allowAccountFallback = false,
                  allowTransientRetry = allowTransientRetry,
                )
                is GoogleAuthFailureAction.RetryLater -> scope.launch {
                  delay(action.delayMillis)
                  requestGoogleCalendarAuthorization(
                    interactive = false,
                    accountEmailOverride = accountEmailOverride,
                    allowAccountFallback = false,
                    allowTransientRetry = false,
                  )
                }
                GoogleAuthFailureAction.ReportError -> viewModel.onGoogleCalendarAuthFailed(
                  describeAuthorizationError(GoogleAuthService.CALENDAR, packageName, exception),
                )
                GoogleAuthFailureAction.Ignore -> Unit
              }
            }
        }

        LaunchedEffect(uiState.googleTasksNeedsReauthorization, googleTasksAccessToken) {
          if (!uiState.googleTasksNeedsReauthorization || hasRetriedGoogleTasksAuthorization) {
            return@LaunchedEffect
          }

          hasRetriedGoogleTasksAuthorization = true
          val rejectedToken = googleTasksAccessToken
          if (rejectedToken != null) {
            authorizationClient.clearToken(
              ClearTokenRequest.builder().setToken(rejectedToken).build(),
            ).addOnCompleteListener {
              googleTasksAccessToken = null
              requestGoogleTasksAuthorization(interactive = true)
            }
          } else {
            requestGoogleTasksAuthorization(interactive = true)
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
          ).addOnCompleteListener {
            googleCalendarAccessToken = null
            requestGoogleCalendarAuthorization(interactive = true)
          }
        }

        LaunchedEffect(uiState.hasCalendarPermission, uiState.googleCalendarNeedsReauthorization) {
          if (uiState.hasCalendarPermission && !uiState.googleCalendarNeedsReauthorization) {
            hasRetriedGoogleCalendarAuthorization = false
          }
        }

        // Check silent Google Tasks and Calendar authorization on startup using saved account hint
        LaunchedEffect(Unit) {
          val initialPrefs = runCatching { preferencesRepository.preferences.first() }.getOrNull()
          val savedEmail = initialPrefs?.googleAccountEmail
          requestGoogleTasksAuthorization(
            interactive = false,
            accountEmailOverride = savedEmail,
          )
          requestGoogleCalendarAuthorization(
            interactive = false,
            accountEmailOverride = savedEmail,
          )
        }

        // Refresh tokens silently, calendar, permissions, & Google Tasks when returning from background/Settings
        val lifecycleOwner = LocalLifecycleOwner.current
        var hasCompletedInitialResume by remember { mutableStateOf(false) }
        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              viewModel.onPermissionsUpdated(
                contactsGranted = checkPermission(Manifest.permission.READ_CONTACTS),
              )
              if (!hasCompletedInitialResume) {
                hasCompletedInitialResume = true
                return@LifecycleEventObserver
              }
              val currentState = latestUiState
              if (currentState.hasCalendarPermission || currentState.preferences.wasGoogleCalendarConnected) {
                requestGoogleCalendarAuthorization(interactive = false)
                if (currentState.hasCalendarPermission) {
                  viewModel.refreshCalendar()
                }
              }
              if (currentState.isGoogleTasksConnected || currentState.preferences.wasGoogleTasksConnected) {
                requestGoogleTasksAuthorization(interactive = false)
                if (currentState.isGoogleTasksConnected) {
                  viewModel.refreshGoogleTasks()
                }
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

        val hasOverlayOpen = uiState.creationMode != null ||
          uiState.editingTask != null ||
          uiState.editingEvent != null ||
          uiState.isCreateTaskListOpen ||
          uiState.isCreateCalendarOpen ||
          isSearchVisible

        Box(
          modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
              if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
              val isShortcutModifier = event.isCtrlPressed || event.isMetaPressed
              when {
                isShortcutModifier && event.key == Key.N -> {
                  viewModel.openCreationModal(
                    if (uiState.currentSection == AppSection.TASKS) CreationMode.TASK else CreationMode.EVENT,
                  )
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
            onEditEventInGoogleCalendar = { event ->
              viewModel.openEventEditor(event)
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
            onExecuteSmartAction = { action ->
              handleOutcome(actionLauncher.executeSmartAction(action))
            },
            onToggleTaskCompleted = viewModel::toggleTaskCompleted,
            onDeleteCompletedTask = viewModel::deleteCompletedTask,
            onOpenCreationModal = { mode -> viewModel.openCreationModal(mode) },
            onOpenTaskEditor = viewModel::openTaskEditor,
            onCloseEditor = viewModel::closeTaskEditor,
            onSaveTask = viewModel::saveTask,
            onSaveNewTaskWithSubtasks = viewModel::saveTaskWithSubtasks,
            onDeleteTask = viewModel::deleteTask,
            onCreateEvent = viewModel::createEvent,
            onSaveEvent = viewModel::saveEvent,
            onDeleteEvent = viewModel::deleteEvent,
            onRescheduleEvent = viewModel::rescheduleEvent,
            onRescheduleTask = viewModel::rescheduleTask,
            onRespondToInvitation = viewModel::respondToInvitation,
            onAddSubtask = viewModel::addSubtask,
            onToggleCalendarVisibility = viewModel::toggleCalendarVisibility,
            onSetShowCompletedTasks = viewModel::setShowCompletedTasks,
            onSetUse24HourFormat = viewModel::setUse24HourFormat,
            onSetShowWeekNumbers = viewModel::setShowWeekNumbers,
            onSetUseOriginalCalendarColors = viewModel::setUseOriginalCalendarColors,
            onSetDefaultCalendarId = viewModel::setDefaultCalendarId,
            onAddCalendarEventFilter = viewModel::addCalendarEventFilter,
            onUpdateCalendarEventFilter = viewModel::updateCalendarEventFilter,
            onRemoveCalendarEventFilter = viewModel::removeCalendarEventFilter,
            onOpenCreateTaskList = viewModel::openCreateTaskList,
            onCloseCreateTaskList = viewModel::closeCreateTaskList,
            onCreateTaskList = viewModel::createTaskList,
            onOpenCreateCalendar = viewModel::openCreateCalendar,
            onCloseCreateCalendar = viewModel::closeCreateCalendar,
            onCreateCalendar = viewModel::createCalendar,
            onRenameTaskList = viewModel::renameTaskList,
            onDeleteTaskList = viewModel::deleteTaskList,
            onRenameCalendar = viewModel::renameCalendar,
            onDeleteCalendar = viewModel::deleteCalendar,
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
        KeyboardShortcutInfo("Create Event or Task", android.view.KeyEvent.KEYCODE_N, android.view.KeyEvent.META_CTRL_ON),
        KeyboardShortcutInfo("Search Schedule", android.view.KeyEvent.KEYCODE_F, android.view.KeyEvent.META_CTRL_ON),
        KeyboardShortcutInfo("Jump to Today", android.view.KeyEvent.KEYCODE_T, 0),
      )
      data.add(KeyboardShortcutGroup("Cadence", shortcuts))
    }
  }
}
