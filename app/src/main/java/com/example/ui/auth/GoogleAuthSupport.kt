package com.example.ui.auth

import android.accounts.Account
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope

/** Google services that request an OAuth access token through the authorization client. */
enum class GoogleAuthService(
  val displayName: String,
  val shortName: String,
) {
  TASKS(displayName = "Google Tasks", shortName = "Tasks"),
  CALENDAR(displayName = "Google Calendar", shortName = "Calendar"),
}

const val AUTH_TRANSIENT_RETRY_DELAY_MILLIS = 1_200L

data class GoogleAuthToken(
  val token: String,
  val accountEmail: String?,
)

/** Result of handling an authorization response that returned no resolution. */
sealed interface GoogleAuthSuccessAction {
  /** Retry silently without the stored account hint. */
  data object RetryWithoutAccountHint : GoogleAuthSuccessAction

  /** Interactive flow needs the caller to launch the pending intent. */
  data object LaunchPendingIntent : GoogleAuthSuccessAction

  /** A usable access token was returned. */
  data class DeliverToken(val token: String, val accountEmail: String?) : GoogleAuthSuccessAction

  /** The flow could not continue and the user must see this message. */
  data class ReportError(val message: String) : GoogleAuthSuccessAction

  /** Nothing to do. */
  data object Ignore : GoogleAuthSuccessAction
}

/** Result of handling an authorization failure. */
sealed interface GoogleAuthFailureAction {
  /** Retry silently without the stored account hint. */
  data object RetryWithoutAccountHint : GoogleAuthFailureAction

  /** Retry silently after a short delay when the service was previously connected. */
  data class RetryLater(val delayMillis: Long) : GoogleAuthFailureAction

  /** Interactive flow failed; report the mapped error message. */
  data object ReportError : GoogleAuthFailureAction

  /** Silent failure with no retry; nothing to report. */
  data object Ignore : GoogleAuthFailureAction
}

/** Trims the stored account hint and keeps it only when it looks like an email address. */
fun cleanAccountEmail(accountEmail: String?): String? =
  accountEmail?.trim()?.takeIf { email ->
    val atIndex = email.indexOf('@')
    atIndex > 0 && email.lastIndexOf('@') == atIndex && atIndex < email.lastIndex
  }

/** Builds an authorization request, optionally bound to a specific Google account. */
fun buildAuthorizationRequest(
  scopes: List<Scope>,
  accountEmail: String?,
): AuthorizationRequest {
  val builder = AuthorizationRequest.builder().setRequestedScopes(scopes)
  val cleanEmail = cleanAccountEmail(accountEmail)
  if (cleanEmail != null) {
    builder.setAccount(Account(cleanEmail, "com.google"))
  }
  return builder.build()
}

/** Resolves the account email, preferring the account email and falling back to its name. */
fun resolveAccountEmail(preferredEmail: String?, accountName: String?): String? =
  preferredEmail ?: accountName

/** Extracts the account email from an authorization result, if the result carries an account. */
fun resolveAuthorizationAccountEmail(result: AuthorizationResult): String? {
  val account = result.toGoogleSignInAccount()
  return resolveAccountEmail(account?.email, account?.account?.name)
}

/** Returns a token when the access token is non-blank, together with the resolved account email. */
fun extractAuthorizedToken(
  preferredEmail: String?,
  accountName: String?,
  accessToken: String?,
): GoogleAuthToken? {
  val token = accessToken?.takeIf { it.isNotBlank() } ?: return null
  return GoogleAuthToken(token = token, accountEmail = resolveAccountEmail(preferredEmail, accountName))
}

/** Extracts a usable token and account email from an authorization result. */
fun tokenFromAuthorizationResult(result: AuthorizationResult): GoogleAuthToken? {
  val account = result.toGoogleSignInAccount()
  return extractAuthorizedToken(
    preferredEmail = account?.email,
    accountName = account?.account?.name,
    accessToken = result.accessToken,
  )
}

/**
 * Decides what to do after an authorization call succeeds, preserving the original fallback,
 * interactive launch, token delivery, and no-op behavior.
 */
fun decideOnAuthorizationSuccess(
  service: GoogleAuthService,
  interactive: Boolean,
  accountEmailOverride: String?,
  allowAccountFallback: Boolean,
  hasResolution: Boolean,
  hasPendingIntent: Boolean,
  token: GoogleAuthToken?,
): GoogleAuthSuccessAction {
  if (hasResolution) {
    return when {
      !interactive && accountEmailOverride != null && allowAccountFallback ->
        GoogleAuthSuccessAction.RetryWithoutAccountHint
      interactive && hasPendingIntent -> GoogleAuthSuccessAction.LaunchPendingIntent
      interactive -> GoogleAuthSuccessAction.ReportError(unableToOpenAuthorizationMessage(service))
      else -> GoogleAuthSuccessAction.Ignore
    }
  }
  return if (token != null) {
    GoogleAuthSuccessAction.DeliverToken(token = token.token, accountEmail = token.accountEmail)
  } else {
    GoogleAuthSuccessAction.Ignore
  }
}

/**
 * Decides what to do after an authorization call fails: fall back without the account hint,
 * retry silently after a delay when previously connected, or report an interactive error.
 */
fun decideOnAuthorizationFailure(
  interactive: Boolean,
  hasAccountEmailOverride: Boolean,
  allowAccountFallback: Boolean,
  wasPreviouslyConnected: Boolean,
  allowTransientRetry: Boolean,
): GoogleAuthFailureAction = when {
  !interactive && hasAccountEmailOverride && allowAccountFallback ->
    GoogleAuthFailureAction.RetryWithoutAccountHint
  !interactive && wasPreviouslyConnected && allowTransientRetry ->
    GoogleAuthFailureAction.RetryLater(AUTH_TRANSIENT_RETRY_DELAY_MILLIS)
  interactive -> GoogleAuthFailureAction.ReportError
  else -> GoogleAuthFailureAction.Ignore
}

/** Maps an interactive authorization error to a user-facing message. */
fun authorizationErrorMessage(
  service: GoogleAuthService,
  packageName: String,
  statusCode: Int?,
  localizedMessage: String?,
): String = when {
  statusCode == CommonStatusCodes.DEVELOPER_ERROR ->
    "${service.displayName} OAuth Android client ID for $packageName is not registered in " +
      "Google Cloud Console yet."
  statusCode != null ->
    localizedMessage ?: "${service.displayName} authorization error ($statusCode)."
  else ->
    localizedMessage ?: "Unable to connect ${service.displayName}."
}

/** Maps a thrown authorization exception to a user-facing message. */
fun describeAuthorizationError(
  service: GoogleAuthService,
  packageName: String,
  exception: Exception,
): String {
  val apiException = exception as? ApiException
  return authorizationErrorMessage(
    service = service,
    packageName = packageName,
    statusCode = apiException?.statusCode,
    localizedMessage = apiException?.localizedMessage ?: exception.localizedMessage,
  )
}

fun unableToOpenAuthorizationMessage(service: GoogleAuthService): String =
  "Unable to open ${service.displayName} authorization."

fun missingAuthorizationTokenMessage(service: GoogleAuthService): String =
  "Google did not return a ${service.shortName} access token."

fun authorizationResultErrorMessage(
  service: GoogleAuthService,
  localizedMessage: String?,
): String = localizedMessage ?: "${service.displayName} authorization failed."
