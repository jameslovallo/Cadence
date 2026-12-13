package com.example.domain.parser

import com.example.domain.model.MeetingProvider
import com.example.domain.model.SmartAction

interface ContactMatcher {
  fun findMatches(text: String): List<ResolvedContact>
}

data class ResolvedContact(
  val matchedName: String,
  val lookupUri: String,
  val displayName: String,
  val phone: String? = null,
  val email: String? = null,
)

object NoOpContactMatcher : ContactMatcher {
  override fun findMatches(text: String): List<ResolvedContact> = emptyList()
}

interface SystemEntityClassifier {
  suspend fun extractAddresses(text: String): List<String>
}

object NoOpSystemEntityClassifier : SystemEntityClassifier {
  override suspend fun extractAddresses(text: String): List<String> = emptyList()
}

class SmartActionExtractor(
  private val contactMatcher: ContactMatcher = NoOpContactMatcher,
  private val systemEntityClassifier: SystemEntityClassifier = NoOpSystemEntityClassifier,
) {

  fun extractForEvent(
    title: String,
    location: String,
    description: String,
  ): List<SmartAction> {
    val actions = mutableListOf<SmartAction>()
    val seenIds = mutableSetOf<String>()

    fun addUnique(action: SmartAction) {
      if (seenIds.add(action.id)) {
        actions.add(action)
      }
    }

    val combinedText = listOf(location, description, title)
      .filter { it.isNotBlank() }
      .joinToString("\n")

    // 1. Meeting links (prioritize location, then description, then title)
    val urls = extractUrls(combinedText)
    var primaryMeetingUrl: String? = null
    for (url in urls) {
      val provider = classifyMeetingProvider(url)
      if (provider != null) {
        if (primaryMeetingUrl == null) primaryMeetingUrl = url
        addUnique(
          SmartAction.JoinMeeting(
            id = "meet_${url.lowercase()}",
            url = url,
            provider = provider,
          )
        )
      }
    }

    // 2. Physical location navigation (ignore pure meeting URLs or raw dial-in strings)
    val cleanLocation = stripUrls(location).trim().trim(',', ';', '-')
    if (cleanLocation.isNotBlank() && !isDialInOnly(cleanLocation)) {
      val shortLabel = cleanLocation.substringBefore(",").trim().ifBlank { "Navigate" }
      addUnique(
        SmartAction.NavigateLocation(
          id = "nav_${cleanLocation.lowercase()}",
          address = cleanLocation,
          label = if (shortLabel.length <= 18) shortLabel else "Navigate",
        )
      )
    }

    // 3. Fallback: non-meeting web link in location/description if no meeting link was found
    if (primaryMeetingUrl == null && urls.isNotEmpty()) {
      val firstUrl = urls.first()
      addUnique(
        SmartAction.OpenWebLink(
          id = "web_${firstUrl.lowercase()}",
          url = firstUrl,
          label = "Link",
        )
      )
    }

    return actions
  }

  suspend fun extractForEventWithSystemAi(
    title: String,
    location: String,
    description: String,
  ): List<SmartAction> {
    val base = extractForEvent(title, location, description).toMutableList()
    val hasNav = base.any { it is SmartAction.NavigateLocation }
    if (!hasNav && description.isNotBlank()) {
      val addresses = systemEntityClassifier.extractAddresses(description)
      val firstAddress = addresses.firstOrNull()?.trim()
      if (!firstAddress.isNullOrBlank()) {
        val shortLabel = firstAddress.substringBefore(",").trim().ifBlank { "Navigate" }
        base.add(
          SmartAction.NavigateLocation(
            id = "nav_${firstAddress.lowercase()}",
            address = firstAddress,
            label = if (shortLabel.length <= 18) shortLabel else "Navigate",
          )
        )
      }
    }
    return base
  }

  fun extractForTask(
    title: String,
    notes: String,
  ): List<SmartAction> {
    val actions = mutableListOf<SmartAction>()
    val seenIds = mutableSetOf<String>()

    fun addUnique(action: SmartAction) {
      if (seenIds.add(action.id)) {
        actions.add(action)
      }
    }

    val combined = listOf(title, notes).filter { it.isNotBlank() }.joinToString("\n")

    // 1. Email addresses
    EMAIL_REGEX.findAll(combined).forEach { match ->
      val email = match.value
      addUnique(
        SmartAction.SendEmail(
          id = "email_${email.lowercase()}",
          email = email,
          label = email,
        )
      )
    }

    // 2. Phone numbers (avoid dates & times)
    val sanitizedForPhone = combined
      .replace(ISO_DATE_REGEX, " ")
      .replace(TIME_REGEX, " ")
    PHONE_REGEX.findAll(sanitizedForPhone).forEach { match ->
      val raw = match.value.trim()
      val digits = raw.filter { it.isDigit() || it == '+' }
      val digitCount = digits.count { it.isDigit() }
      if (digitCount in 7..15) {
        addUnique(
          SmartAction.DialPhone(
            id = "phone_$digits",
            phoneNumber = digits,
            label = raw,
          )
        )
      }
    }

    // 3. Meeting or web URLs inside task
    extractUrls(combined).forEach { url ->
      val provider = classifyMeetingProvider(url)
      if (provider != null) {
        addUnique(
          SmartAction.JoinMeeting(
            id = "meet_${url.lowercase()}",
            url = url,
            provider = provider,
          )
        )
      } else {
        addUnique(
          SmartAction.OpenWebLink(
            id = "web_${url.lowercase()}",
            url = url,
            label = "Open link",
          )
        )
      }
    }

    // 4. Resolved contacts from system ContactsProvider (if READ_CONTACTS granted)
    val matchedContacts = contactMatcher.findMatches(combined)
    val matchedLowerNames = mutableSetOf<String>()
    matchedContacts.forEach { contact ->
      matchedLowerNames.add(contact.matchedName.lowercase())
      matchedLowerNames.add(contact.displayName.lowercase())
      addUnique(
        SmartAction.OpenContact(
          id = "contact_${contact.lookupUri}",
          queryName = contact.matchedName,
          contactLookupUri = contact.lookupUri,
          resolvedName = contact.displayName,
          resolvedPhone = contact.phone,
          resolvedEmail = contact.email,
          label = contact.displayName,
        )
      )
      // If the task says "Call <Contact>" and contact has a phone number, offer direct Call too
      if (CALL_VERB_REGEX.containsMatchIn(combined) && !contact.phone.isNullOrBlank()) {
        val cleanPhone = contact.phone.filter { it.isDigit() || it == '+' }
        addUnique(
          SmartAction.DialPhone(
            id = "phone_$cleanPhone",
            phoneNumber = cleanPhone,
            label = "Call ${contact.displayName.substringBefore(" ")}",
          )
        )
      }
      // If the task says "Email <Contact>" and contact has an email, offer direct Email too
      if (EMAIL_VERB_REGEX.containsMatchIn(combined) && !contact.email.isNullOrBlank()) {
        addUnique(
          SmartAction.SendEmail(
            id = "email_${contact.email.lowercase()}",
            email = contact.email,
            label = "Email ${contact.displayName.substringBefore(" ")}",
          )
        )
      }
    }

    // 5. Regex contact name extraction (works even without READ_CONTACTS permission)
    extractContactNames(combined).forEach { candidateName ->
      val normalized = candidateName.lowercase()
      val alreadyResolved = matchedLowerNames.any {
        it.contains(normalized) || normalized.contains(it)
      }
      if (!alreadyResolved) {
        addUnique(
          SmartAction.OpenContact(
            id = "contact_name_$normalized",
            queryName = candidateName,
            label = candidateName,
          )
        )
      }
    }

    return actions
  }

  private fun extractUrls(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    return URL_REGEX.findAll(text)
      .map { it.value.trimEnd('.', ',', ')', ']', ';') }
      .distinct()
      .toList()
  }

  private fun stripUrls(text: String): String =
    URL_REGEX.replace(text, " ")

  private fun classifyMeetingProvider(url: String): MeetingProvider? {
    val lower = url.lowercase()
    return when {
      lower.contains("meet.google.com") -> MeetingProvider.GOOGLE_MEET
      lower.contains("zoom.us") || lower.contains("zoom.com") -> MeetingProvider.ZOOM
      lower.contains("teams.microsoft.com") || lower.contains("teams.live.com") ->
        MeetingProvider.TEAMS
      lower.contains("webex.com") -> MeetingProvider.WEBEX
      lower.contains("meet.jit.si") ||
        lower.contains("whereby.com") ||
        lower.contains("chime.aws") ||
        lower.contains("facetime.apple.com") -> MeetingProvider.VIDEO_CALL
      else -> null
    }
  }

  private fun isDialInOnly(text: String): Boolean {
    val stripped = PHONE_REGEX.replace(text, "").trim()
    return stripped.isEmpty() || stripped.equals("phone", ignoreCase = true)
  }

  private fun extractContactNames(text: String): List<String> {
    val results = linkedSetOf<String>()

    ACTION_CONTACT_REGEX.findAll(text).forEach { match ->
      val raw = match.groupValues[1].trim()
      val cleaned = trimTrailingStopWords(raw)
      if (isValidCandidateName(cleaned)) {
        results.add(cleaned)
      }
    }

    TWO_WORD_NAME_REGEX.findAll(text).forEach { match ->
      val candidate = match.groupValues[1].trim()
      val parts = candidate.split(" ")
      if (parts.size == 2 &&
        parts.none { it.lowercase() in NON_PERSON_WORDS } &&
        isValidCandidateName(candidate)
      ) {
        results.add(candidate)
      }
    }

    return results.toList()
  }

  private fun trimTrailingStopWords(raw: String): String {
    val words = raw.split(Regex("\\s+")).toMutableList()
    while (words.isNotEmpty() && words.last().lowercase() in TRAILING_CONNECTORS) {
      words.removeAt(words.lastIndex)
    }
    return words.joinToString(" ")
  }

  private fun isValidCandidateName(name: String): Boolean {
    if (name.length < 2) return false
    val lower = name.lowercase()
    if (lower in NON_PERSON_WORDS) return false
    val parts = lower.split(" ")
    if (parts.all { it in NON_PERSON_WORDS }) return false
    return true
  }

  companion object {
    private val URL_REGEX = Regex("""https?://[^\s<>()"]+""", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX =
      Regex("""\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}\b""")
    private val ISO_DATE_REGEX = Regex("""\b\d{4}-\d{1,2}-\d{1,2}\b""")
    private val TIME_REGEX = Regex("""\b\d{1,2}:\d{2}(?:\s?[ap]m)?\b""", RegexOption.IGNORE_CASE)
    private val PHONE_REGEX =
      Regex("""(?<!\w)(?:\+?\d{1,3}[\s.\-]?)?(?:\(\d{2,4}\)|\d{2,4})[\s.\-]?\d{3,4}[\s.\-]?\d{3,4}(?!\w)""")
    private val CALL_VERB_REGEX =
      Regex("""\b(?:call|phone|ring|dial|text|sms)\b""", RegexOption.IGNORE_CASE)
    private val EMAIL_VERB_REGEX =
      Regex("""\b(?:email|e-mail|mail|send)\b""", RegexOption.IGNORE_CASE)

    private val ACTION_CONTACT_REGEX = Regex(
      """\b(?i:call|email|e-mail|mail|text|sms|ping|message|meet(?:\s+with)?|sync\s+with|ask|reply\s+to|follow\s+up\s+with|check\s+in\s+with|coffee\s+with|lunch\s+with|dinner\s+with|talk\s+to)\s+([A-Z][a-zA-Z'’-]+(?:\s+[A-Z][a-zA-Z'’-]+){0,2})"""
    )
    private val TWO_WORD_NAME_REGEX =
      Regex("""\b([A-Z][a-z]{1,18}\s+[A-Z][a-z]{1,18})\b""")

    private val TRAILING_CONNECTORS = setOf("at", "on", "about", "for", "regarding", "today", "tomorrow")
    private val NON_PERSON_WORDS = setOf(
      "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
      "january", "february", "march", "april", "may", "june", "july", "august",
      "september", "october", "november", "december", "today", "tomorrow", "tonight",
      "google", "meet", "zoom", "teams", "webex", "calendar", "tasks", "project",
      "sprint", "review", "standup", "sync", "office", "home", "street", "avenue",
      "boulevard", "parkway", "blue", "bottle", "coffee", "lunch", "dinner",
      "report", "budget", "team", "client", "support", "invoice", "receipt",
      "call", "email", "e-mail", "mail", "text", "sms", "ping", "message",
      "ask", "reply", "follow", "check", "talk", "schedule",
    )
  }
}
