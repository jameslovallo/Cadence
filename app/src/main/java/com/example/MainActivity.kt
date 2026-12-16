package com.example

import android.Manifest
import android.accounts.Account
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
import com.example.ui.screens.CadenceRootScreen
import com.example.ui.theme.CadenceTheme
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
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

        fun buildAuthRequest(scopes: List<Scope>, accountEmail: String?): AuthorizationRequest {
          val builder = AuthorizationRequest.builder().setRequestedScopes(scopes)
          val cleanEmail = accountEmail?.trim()?.takeIf { it.contains("@") }
          if (cleanEmail != null) {
            builder.setAccount(Account(cleanEmail, "com.google"))
          }
          return builder.build()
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
              val email = authResult.toGoogleSignInAccount()?.email
                ?: authResult.toGoogleSignInAccount()?.account?.name
              if (!token.isNullOrBlank()) {
                onGoogleTasksAccessToken(token, email)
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
              val email = authResult.toGoogleSignInAccount()?.email
                ?: authResult.toGoogleSignInAccount()?.account?.name
              if (!token.isNullOrBlank()) {
                onGoogleCalendarAccessToken(token, email)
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

        fun requestGoogleTasksAuthorization(
          interactive: Boolean,
          accountEmailOverride: String? = latestUiState.preferences.googleAccountEmail,
          allowAccountFallback: Boolean = true,
          allowTransientRetry: Boolean = true,
        ) {
          val authRequest = buildAuthRequest(
            scopes = listOf(Scope(RestGoogleTasksRepository.GOOGLE_TASKS_SCOPE)),
            accountEmail = accountEmailOverride,
          )

          authorizationClient.authorize(authRequest)
            .addOnSuccessListener { authResult ->
              if (authResult.hasResolution()) {
                if (!interactive && accountEmailOverride != null && allowAccountFallback) {
                  requestGoogleTasksAuthorization(
                    interactive = false,
                    accountEmailOverride = null,
                    allowAccountFallback = false,
                    allowTransientRetry = allowTransientRetry,
                  )
                } else if (interactive) {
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
                val email = authResult.toGoogleSignInAccount()?.email
                  ?: authResult.toGoogleSignInAccount()?.account?.name
                if (!token.isNullOrBlank()) {
                  onGoogleTasksAccessToken(token, email)
                }
              }
            }
            .addOnFailureListener { exception ->
              if (!interactive && accountEmailOverride != null && allowAccountFallback) {
                requestGoogleTasksAuthorization(
                  interactive = false,
                  accountEmailOverride = null,
                  allowAccountFallback = false,
                  allowTransientRetry = allowTransientRetry,
                )
              } else if (!interactive && latestUiState.preferences.wasGoogleTasksConnected && allowTransientRetry) {
                scope.launch {
                  delay(1_200L)
                  requestGoogleTasksAuthorization(
                    interactive = false,
                    accountEmailOverride = accountEmailOverride,
                    allowAccountFallback = false,
                    allowTransientRetry = false,
                  )
                }
              } else if (interactive) {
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

        fun requestGoogleCalendarAuthorization(
          interactive: Boolean,
          accountEmailOverride: String? = latestUiState.preferences.googleAccountEmail,
          allowAccountFallback: Boolean = true,
          allowTransientRetry: Boolean = true,
        ) {
          val authRequest = buildAuthRequest(
            scopes = listOf(Scope(RestGoogleCalendarRepository.GOOGLE_CALENDAR_SCOPE)),
            accountEmail = accountEmailOverride,
          )

          authorizationClient.authorize(authRequest)
            .addOnSuccessListener { authResult ->
              if (authResult.hasResolution()) {
                if (!interactive && accountEmailOverride != null && allowAccountFallback) {
                  requestGoogleCalendarAuthorization(
                    interactive = false,
                    accountEmailOverride = null,
                    allowAccountFallback = false,
                    allowTransientRetry = allowTransientRetry,
                  )
                } else if (interactive) {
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
                val email = authResult.toGoogleSignInAccount()?.email
                  ?: authResult.toGoogleSignInAccount()?.account?.name
                if (!token.isNullOrBlank()) {
                  onGoogleCalendarAccessToken(token, email)
                }
              }
            }
            .addOnFailureListener { exception ->
              if (!interactive && accountEmailOverride != null && allowAccountFallback) {
                requestGoogleCalendarAuthorization(
                  interactive = false,
                  accountEmailOverride = null,
                  allowAccountFallback = false,
                  allowTransientRetry = allowTransientRetry,
                )
              } else if (!interactive && latestUiState.preferences.wasGoogleCalendarConnected && allowTransientRetry) {
                scope.launch {
                  delay(1_200L)
                  requestGoogleCalendarAuthorization(
                    interactive = false,
                    accountEmailOverride = accountEmailOverride,
                    allowAccountFallback = false,
                    allowTransientRetry = false,
                  )
                }
              } else if (interactive) {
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
          ).addOnCompleteListener {
            googleTasksAccessToken = null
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
            onRenameCalendar = viewModel::renameCalendar,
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
