package com.example.data.intents

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import com.example.domain.model.CalendarEvent
import com.example.domain.model.SmartAction
import com.example.domain.model.TaskItem
import com.example.domain.time.SystemAppClock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

sealed interface LaunchOutcome {
  data object Launched : LaunchOutcome
  data class Unavailable(val message: String) : LaunchOutcome
}

class ExternalActionLauncher(private val context: Context) {

  fun openGoogleCalendarView(event: CalendarEvent): LaunchOutcome {
    val googleLink = event.googleHtmlLink
    if (!googleLink.isNullOrBlank()) {
      return launchPreferringPackage(
        Intent(Intent.ACTION_VIEW, Uri.parse(googleLink)),
        GOOGLE_CALENDAR_PACKAGE,
        "No Calendar app installed to view this event.",
      )
    }
    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id)
    val intent = Intent(Intent.ACTION_VIEW).apply {
      data = uri
      putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.startMillis)
      putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMillis)
    }
    return launchPreferringPackage(intent, GOOGLE_CALENDAR_PACKAGE, "No Calendar app installed to view this event.")
  }

  fun openGoogleCalendarEdit(event: CalendarEvent): LaunchOutcome {
    if (!event.googleHtmlLink.isNullOrBlank()) {
      return openGoogleCalendarView(event)
    }
    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id)
    val intent = Intent(Intent.ACTION_EDIT).apply {
      data = uri
      putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.startMillis)
      putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMillis)
    }
    return launchPreferringPackage(intent, GOOGLE_CALENDAR_PACKAGE, "No Calendar app installed to edit this event.")
  }

  fun openGoogleCalendar(): LaunchOutcome {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(GOOGLE_CALENDAR_PACKAGE)
    if (launchIntent != null) {
      return startSafely(launchIntent, "Unable to open Google Calendar.")
    }
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://calendar.google.com"))
    return startSafely(webIntent, "Google Calendar app is not installed.")
  }

  fun openGoogleCalendarInsert(
    title: String = "",
    date: LocalDate = SystemAppClock.today(),
    startTime: LocalTime? = null,
    endTime: LocalTime? = null,
    location: String? = null,
    description: String? = null,
    calendarId: Long? = null,
  ): LaunchOutcome {
    val zone = ZoneId.systemDefault()
    val effectiveStart = startTime ?: LocalTime.of(9, 0)
    val effectiveEnd = endTime ?: effectiveStart.plusHours(1)
    val startMillis = date.atTime(effectiveStart).atZone(zone).toInstant().toEpochMilli()
    val endMillis = date.atTime(effectiveEnd).atZone(zone).toInstant().toEpochMilli()

    val intent = Intent(Intent.ACTION_INSERT).apply {
      data = CalendarContract.Events.CONTENT_URI
      putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
      putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
      if (calendarId != null) putExtra(CalendarContract.Events.CALENDAR_ID, calendarId)
      if (title.isNotBlank()) putExtra(CalendarContract.Events.TITLE, title)
      if (!location.isNullOrBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, location)
      if (!description.isNullOrBlank()) putExtra(CalendarContract.Events.DESCRIPTION, description)
    }
    return launchPreferringPackage(intent, GOOGLE_CALENDAR_PACKAGE, "No Calendar app available to create events.")
  }

  fun openGoogleTask(task: TaskItem? = null): LaunchOutcome {
    val webLink = task?.remoteWebLink
    if (!webLink.isNullOrBlank()) {
      val taskIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webLink))
      return launchPreferringPackage(taskIntent, GOOGLE_TASKS_PACKAGE, "Unable to open Google Task.")
    }
    return openGoogleTasks()
  }

  fun openGoogleTasks(): LaunchOutcome {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(GOOGLE_TASKS_PACKAGE)
    if (launchIntent != null) {
      return startSafely(launchIntent, "Unable to open Google Tasks.")
    }
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://tasks.google.com"))
    return startSafely(webIntent, "Google Tasks app is not installed.")
  }

  fun executeSmartAction(action: SmartAction): LaunchOutcome {
    return when (action) {
      is SmartAction.JoinMeeting -> {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.url))
        startSafely(intent, "No app available to open meeting link.")
      }
      is SmartAction.OpenWebLink -> {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.url))
        startSafely(intent, "No browser available to open link.")
      }
      is SmartAction.NavigateLocation -> {
        val geoUri = Uri.parse("geo:0,0?q=${Uri.encode(action.address)}")
        val mapsIntent = Intent(Intent.ACTION_VIEW, geoUri)
        val result = launchPreferringPackage(mapsIntent, GOOGLE_MAPS_PACKAGE, "")
        if (result is LaunchOutcome.Launched) {
          result
        } else {
          val webMaps = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://maps.google.com/?q=${Uri.encode(action.address)}"),
          )
          startSafely(webMaps, "No Maps or browser app available for navigation.")
        }
      }
      is SmartAction.SendEmail -> {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(action.email)}"))
        startSafely(intent, "No email app installed.")
      }
      is SmartAction.DialPhone -> {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(action.phoneNumber)}"))
        startSafely(intent, "No phone dialer app available.")
      }
      is SmartAction.OpenContact -> {
        if (!action.contactLookupUri.isNullOrBlank()) {
          val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(action.contactLookupUri))
          startSafely(viewIntent, "Unable to open contact card.")
        } else {
          val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
            putExtra("query", action.queryName)
          }
          val contactsIntent = Intent(ContactsContract.Intents.SHOW_OR_CREATE_CONTACT).apply {
            data = Uri.fromParts("mailto", "", null)
            putExtra(ContactsContract.Intents.Insert.NAME, action.queryName)
          }
          val fallback = if (canResolve(searchIntent)) searchIntent else contactsIntent
          startSafely(fallback, "No Contacts app available for ${action.queryName}.")
        }
      }
    }
  }

  fun openAppSettings(): LaunchOutcome {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.fromParts("package", context.packageName, null)
    }
    return startSafely(intent, "Unable to open app settings.")
  }

  private fun launchPreferringPackage(
    intent: Intent,
    preferredPackage: String,
    unavailableMessage: String,
  ): LaunchOutcome {
    val targeted = Intent(intent).setPackage(preferredPackage)
    if (canResolve(targeted)) {
      return startSafely(targeted, unavailableMessage)
    }
    return startSafely(intent, unavailableMessage)
  }

  private fun canResolve(intent: Intent): Boolean {
    return intent.resolveActivity(context.packageManager) != null
  }

  private fun startSafely(intent: Intent, errorMessage: String): LaunchOutcome {
    return runCatching {
      if (context !is android.app.Activity) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
      LaunchOutcome.Launched
    }.getOrElse {
      LaunchOutcome.Unavailable(errorMessage)
    }
  }

  companion object {
    const val GOOGLE_CALENDAR_PACKAGE = "com.google.android.calendar"
    const val GOOGLE_TASKS_PACKAGE = "com.google.android.apps.tasks"
    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
  }
}
