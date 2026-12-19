package com.example

import com.example.ui.auth.AUTH_TRANSIENT_RETRY_DELAY_MILLIS
import com.example.ui.auth.GoogleAuthFailureAction
import com.example.ui.auth.GoogleAuthService
import com.example.ui.auth.GoogleAuthSuccessAction
import com.example.ui.auth.GoogleAuthToken
import com.example.ui.auth.authorizationErrorMessage
import com.example.ui.auth.authorizationResultErrorMessage
import com.example.ui.auth.buildAuthorizationRequest
import com.example.ui.auth.cleanAccountEmail
import com.example.ui.auth.decideOnAuthorizationFailure
import com.example.ui.auth.decideOnAuthorizationSuccess
import com.example.ui.auth.describeAuthorizationError
import com.example.ui.auth.extractAuthorizedToken
import com.example.ui.auth.missingAuthorizationTokenMessage
import com.example.ui.auth.resolveAccountEmail
import com.example.ui.auth.unableToOpenAuthorizationMessage
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.common.api.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleAuthSupportTest {

  @Test
  fun `cleanAccountEmail trims valid addresses and rejects blank or invalid hints`() {
    assertEquals("user@example.com", cleanAccountEmail("  user@example.com  "))
    assertNull(cleanAccountEmail(null))
    assertNull(cleanAccountEmail("   "))
    assertNull(cleanAccountEmail("not-an-email"))
    assertNull(cleanAccountEmail("@"))
  }

  @Test
  fun `buildAuthorizationRequest binds a valid account and keeps requested scopes`() {
    val scopes = listOf(Scope("https://www.googleapis.com/auth/tasks"))
    val request = buildAuthorizationRequest(scopes, "  user@example.com  ")
    assertEquals(scopes, request.requestedScopes)
    assertEquals("user@example.com", request.account?.name)
    assertEquals("com.google", request.account?.type)
  }

  @Test
  fun `buildAuthorizationRequest omits the account for missing or invalid hints`() {
    val scopes = listOf(Scope("https://www.googleapis.com/auth/calendar"))
    val none = buildAuthorizationRequest(scopes, null)
    assertEquals(scopes, none.requestedScopes)
    assertNull(none.account)

    val invalid = buildAuthorizationRequest(scopes, "not-an-email")
    assertNull(invalid.account)
  }

  @Test
  fun `resolveAccountEmail prefers the account email and falls back to the account name`() {
    assertEquals("user@example.com", resolveAccountEmail("user@example.com", "fallback"))
    assertEquals("fallback", resolveAccountEmail(null, "fallback"))
    assertEquals("", resolveAccountEmail("", "fallback"))
    assertNull(resolveAccountEmail(null, null))
  }

  @Test
  fun `extractAuthorizedToken requires a non-blank token`() {
    assertEquals(
      GoogleAuthToken(token = "token-1", accountEmail = "user@example.com"),
      extractAuthorizedToken("user@example.com", "fallback", "token-1"),
    )
    assertEquals(
      GoogleAuthToken(token = "token-1", accountEmail = "fallback"),
      extractAuthorizedToken(null, "fallback", "token-1"),
    )
    assertNull(extractAuthorizedToken("user@example.com", "fallback", null))
    assertNull(extractAuthorizedToken("user@example.com", "fallback", "   "))
  }

  @Test
  fun `success with resolution retries without account hint when silent fallback is allowed`() {
    assertEquals(
      GoogleAuthSuccessAction.RetryWithoutAccountHint,
      decideOnAuthorizationSuccess(
        service = GoogleAuthService.TASKS,
        interactive = false,
        accountEmailOverride = "user@example.com",
        allowAccountFallback = true,
        hasResolution = true,
        hasPendingIntent = false,
        token = null,
      ),
    )
    assertEquals(
      GoogleAuthSuccessAction.Ignore,
      decideOnAuthorizationSuccess(
        service = GoogleAuthService.TASKS,
        interactive = false,
        accountEmailOverride = "user@example.com",
        allowAccountFallback = false,
        hasResolution = true,
        hasPendingIntent = false,
        token = null,
      ),
    )
    assertEquals(
      GoogleAuthSuccessAction.Ignore,
      decideOnAuthorizationSuccess(
        service = GoogleAuthService.TASKS,
        interactive = false,
        accountEmailOverride = null,
        allowAccountFallback = true,
        hasResolution = true,
        hasPendingIntent = true,
        token = null,
      ),
    )
  }

  @Test
  fun `interactive success with resolution launches the pending intent or reports an error`() {
    assertEquals(
      GoogleAuthSuccessAction.LaunchPendingIntent,
      decideOnAuthorizationSuccess(
        service = GoogleAuthService.CALENDAR,
        interactive = true,
        accountEmailOverride = null,
        allowAccountFallback = true,
        hasResolution = true,
        hasPendingIntent = true,
        token = null,
      ),
    )
    assertEquals(
      GoogleAuthSuccessAction.ReportError("Unable to open Google Calendar authorization."),
      decideOnAuthorizationSuccess(
        service = GoogleAuthService.CALENDAR,
        interactive = true,
        accountEmailOverride = null,
        allowAccountFallback = true,
        hasResolution = true,
        hasPendingIntent = false,
        token = null,
      ),
    )
  }

  @Test
  fun `success without resolution delivers the token or ignores a missing token`() {
    val token = GoogleAuthToken("token-1", "user@example.com")
    assertEquals(
      GoogleAuthSuccessAction.DeliverToken(token = "token-1", accountEmail = "user@example.com"),
      decideOnAuthorizationSuccess(
        service = GoogleAuthService.TASKS,
        interactive = true,
        accountEmailOverride = null,
        allowAccountFallback = true,
        hasResolution = false,
        hasPendingIntent = true,
        token = token,
      ),
    )
    assertEquals(
      GoogleAuthSuccessAction.Ignore,
      decideOnAuthorizationSuccess(
        service = GoogleAuthService.TASKS,
        interactive = true,
        accountEmailOverride = null,
        allowAccountFallback = true,
        hasResolution = false,
        hasPendingIntent = false,
        token = null,
      ),
    )
  }

  @Test
  fun `failure prefers account fallback then transient retry then interactive reporting`() {
    assertEquals(
      GoogleAuthFailureAction.RetryWithoutAccountHint,
      decideOnAuthorizationFailure(
        interactive = false,
        hasAccountEmailOverride = true,
        allowAccountFallback = true,
        wasPreviouslyConnected = true,
        allowTransientRetry = true,
      ),
    )
    assertEquals(
      GoogleAuthFailureAction.RetryLater(AUTH_TRANSIENT_RETRY_DELAY_MILLIS),
      decideOnAuthorizationFailure(
        interactive = false,
        hasAccountEmailOverride = true,
        allowAccountFallback = false,
        wasPreviouslyConnected = true,
        allowTransientRetry = true,
      ),
    )
    assertEquals(
      GoogleAuthFailureAction.RetryLater(AUTH_TRANSIENT_RETRY_DELAY_MILLIS),
      decideOnAuthorizationFailure(
        interactive = false,
        hasAccountEmailOverride = false,
        allowAccountFallback = true,
        wasPreviouslyConnected = true,
        allowTransientRetry = true,
      ),
    )
    assertEquals(
      GoogleAuthFailureAction.Ignore,
      decideOnAuthorizationFailure(
        interactive = false,
        hasAccountEmailOverride = false,
        allowAccountFallback = true,
        wasPreviouslyConnected = true,
        allowTransientRetry = false,
      ),
    )
    assertEquals(
      GoogleAuthFailureAction.Ignore,
      decideOnAuthorizationFailure(
        interactive = false,
        hasAccountEmailOverride = false,
        allowAccountFallback = true,
        wasPreviouslyConnected = false,
        allowTransientRetry = true,
      ),
    )
    assertEquals(
      GoogleAuthFailureAction.ReportError,
      decideOnAuthorizationFailure(
        interactive = true,
        hasAccountEmailOverride = true,
        allowAccountFallback = true,
        wasPreviouslyConnected = true,
        allowTransientRetry = true,
      ),
    )
  }

  @Test
  fun `authorizationErrorMessage maps developer errors, status errors, and fallbacks`() {
    assertEquals(
      "Google Tasks OAuth Android client ID for com.example.test is not registered in Google Cloud Console yet.",
      authorizationErrorMessage(
        service = GoogleAuthService.TASKS,
        packageName = "com.example.test",
        statusCode = CommonStatusCodes.DEVELOPER_ERROR,
        localizedMessage = "ignored",
      ),
    )
    assertEquals(
      "Detailed problem",
      authorizationErrorMessage(
        service = GoogleAuthService.CALENDAR,
        packageName = "com.example.test",
        statusCode = 7,
        localizedMessage = "Detailed problem",
      ),
    )
    assertEquals(
      "Google Tasks authorization error (7).",
      authorizationErrorMessage(
        service = GoogleAuthService.TASKS,
        packageName = "com.example.test",
        statusCode = 7,
        localizedMessage = null,
      ),
    )
    assertEquals(
      "Google Calendar authorization error (16).",
      authorizationErrorMessage(
        service = GoogleAuthService.CALENDAR,
        packageName = "com.example.test",
        statusCode = CommonStatusCodes.CANCELED,
        localizedMessage = null,
      ),
    )
    assertEquals(
      "Local problem",
      authorizationErrorMessage(
        service = GoogleAuthService.TASKS,
        packageName = "com.example.test",
        statusCode = null,
        localizedMessage = "Local problem",
      ),
    )
    assertEquals(
      "Unable to connect Google Calendar.",
      authorizationErrorMessage(
        service = GoogleAuthService.CALENDAR,
        packageName = "com.example.test",
        statusCode = null,
        localizedMessage = null,
      ),
    )
  }

  @Test
  fun `describeAuthorizationError handles plain exceptions and ApiExceptions`() {
    assertEquals(
      "boom",
      describeAuthorizationError(GoogleAuthService.TASKS, "com.example.test", RuntimeException("boom")),
    )
    assertEquals(
      "Unable to connect Google Tasks.",
      describeAuthorizationError(GoogleAuthService.TASKS, "com.example.test", RuntimeException()),
    )
    assertEquals(
      "Google Calendar OAuth Android client ID for com.example.test is not registered in Google Cloud Console yet.",
      describeAuthorizationError(
        GoogleAuthService.CALENDAR,
        "com.example.test",
        ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR)),
      ),
    )
  }

  @Test
  fun `service-specific messages keep the original text`() {
    assertEquals("Google did not return a Tasks access token.", missingAuthorizationTokenMessage(GoogleAuthService.TASKS))
    assertEquals("Google did not return a Calendar access token.", missingAuthorizationTokenMessage(GoogleAuthService.CALENDAR))
    assertEquals("Unable to open Google Tasks authorization.", unableToOpenAuthorizationMessage(GoogleAuthService.TASKS))
    assertEquals("Unable to open Google Calendar authorization.", unableToOpenAuthorizationMessage(GoogleAuthService.CALENDAR))
    assertEquals("Google Tasks authorization failed.", authorizationResultErrorMessage(GoogleAuthService.TASKS, null))
    assertEquals("Google Calendar authorization failed.", authorizationResultErrorMessage(GoogleAuthService.CALENDAR, null))
    assertEquals(
      "detail",
      authorizationResultErrorMessage(GoogleAuthService.TASKS, "detail"),
    )
  }
}
