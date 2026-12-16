package com.example.data.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.ContactsContract
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextClassifier
import android.view.textclassifier.TextLinks
import androidx.core.content.ContextCompat
import com.example.domain.parser.ContactMatcher
import com.example.domain.parser.ResolvedContact
import com.example.domain.parser.SystemEntityClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeviceContactMatcher(
  private val context: Context,
) : ContactMatcher {

  @Volatile private var cachedContacts: List<CachedContact>? = null

  fun hasContactsPermission(): Boolean {
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.READ_CONTACTS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  fun invalidateCache() {
    cachedContacts = null
  }

  override fun findMatches(text: String): List<ResolvedContact> {
    if (!hasContactsPermission() || text.isBlank()) return emptyList()

    val contacts = cachedContacts ?: loadContacts().also { cachedContacts = it }
    if (contacts.isEmpty()) return emptyList()

    val lowerText = text.lowercase()
    val results = mutableListOf<ResolvedContact>()
    val seenUris = mutableSetOf<String>()

    for (contact in contacts) {
      val fullName = contact.displayName.trim()
      if (fullName.length < 2) continue
      val lowerFull = fullName.lowercase()
      val isSingleWordContact = !fullName.contains(" ")
      val firstName = fullName.substringBefore(" ").lowercase()

      val fullMatch = if (isSingleWordContact) {
        hasSingleWordContactMatch(text, lowerText, lowerFull)
      } else {
        containsWholePhrase(lowerText, lowerFull)
      }
      val firstNameWithActionVerb =
        !fullMatch &&
          !isSingleWordContact &&
          firstName.length >= 3 &&
          hasStandaloneFirstNameVerbMatch(text, firstName)

      if ((fullMatch || firstNameWithActionVerb) && seenUris.add(contact.lookupUri)) {
        results.add(
          ResolvedContact(
            matchedName = if (fullMatch) fullName else firstName,
            lookupUri = contact.lookupUri,
            displayName = fullName,
            phone = contact.phone,
            email = contact.email,
          )
        )
      }
    }
    return results
  }

  private fun hasSingleWordContactMatch(originalText: String, lowerText: String, lowerName: String): Boolean {
    if (!containsWholePhrase(lowerText, lowerName)) return false
    val pattern = Regex("""(?<!\w)(?i:${Regex.escape(lowerName)})(?!\w)(?:\s+([A-Z][a-zA-Z'’-]+))?""")
    return pattern.findAll(originalText).any { match ->
      val followingCapitalized = match.groupValues.getOrNull(1).orEmpty()
      followingCapitalized.isEmpty() || followingCapitalized.lowercase() in NON_SURNAME_FOLLOWERS
    }
  }

  private fun hasStandaloneFirstNameVerbMatch(originalText: String, lowerFirstName: String): Boolean {
    val pattern = Regex(
      """\b(?i:call|email|mail|text|sms|ping|meet|ask|message)\s+(?i:${Regex.escape(lowerFirstName)})\b(?:\s+([A-Z][a-zA-Z'’-]+))?"""
    )
    return pattern.findAll(originalText).any { match ->
      val followingCapitalized = match.groupValues.getOrNull(1).orEmpty()
      followingCapitalized.isEmpty() || followingCapitalized.lowercase() in NON_SURNAME_FOLLOWERS
    }
  }

  private fun containsWholePhrase(text: String, phrase: String): Boolean {
    val pattern = Regex("""(?<!\w)${Regex.escape(phrase)}(?!\w)""")
    return pattern.containsMatchIn(text)
  }

  private companion object {
    val NON_SURNAME_FOLLOWERS = setOf(
      "today", "tomorrow", "tonight", "monday", "tuesday", "wednesday",
      "thursday", "friday", "saturday", "sunday",
    )
  }

  private fun loadContacts(): List<CachedContact> {
    val byId = linkedMapOf<Long, MutableCachedContact>()
    runCatching {
      context.contentResolver.query(
        ContactsContract.Contacts.CONTENT_URI,
        arrayOf(
          ContactsContract.Contacts._ID,
          ContactsContract.Contacts.LOOKUP_KEY,
          ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
        ),
        "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} IS NOT NULL",
        null,
        null,
      )?.use { cursor ->
        val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
        val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
        val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
        while (cursor.moveToNext()) {
          val id = cursor.getLong(idIdx)
          val lookupKey = cursor.getString(lookupIdx) ?: continue
          val name = cursor.getString(nameIdx)?.trim() ?: continue
          if (name.isNotBlank()) {
            val uri = ContactsContract.Contacts.getLookupUri(id, lookupKey).toString()
            byId[id] = MutableCachedContact(id, uri, name)
          }
        }
      }

      context.contentResolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        arrayOf(
          ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
          ContactsContract.CommonDataKinds.Phone.NUMBER,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
        val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
        while (cursor.moveToNext()) {
          val id = cursor.getLong(idIdx)
          val entry = byId[id] ?: continue
          if (entry.phone == null) {
            entry.phone = cursor.getString(numIdx)?.trim()
          }
        }
      }

      context.contentResolver.query(
        ContactsContract.CommonDataKinds.Email.CONTENT_URI,
        arrayOf(
          ContactsContract.CommonDataKinds.Email.CONTACT_ID,
          ContactsContract.CommonDataKinds.Email.ADDRESS,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
        val emailIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
        while (cursor.moveToNext()) {
          val id = cursor.getLong(idIdx)
          val entry = byId[id] ?: continue
          if (entry.email == null) {
            entry.email = cursor.getString(emailIdx)?.trim()
          }
        }
      }
    }
    return byId.values.map {
      CachedContact(it.id, it.lookupUri, it.displayName, it.phone, it.email)
    }
  }

  private data class MutableCachedContact(
    val id: Long,
    val lookupUri: String,
    val displayName: String,
    var phone: String? = null,
    var email: String? = null,
  )

  private data class CachedContact(
    val id: Long,
    val lookupUri: String,
    val displayName: String,
    val phone: String?,
    val email: String?,
  )
}

class AndroidTextClassifierAdapter(
  private val context: Context,
) : SystemEntityClassifier {
  override suspend fun extractAddresses(text: String): List<String> = withContext(Dispatchers.Default) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || text.isBlank()) {
      return@withContext emptyList()
    }
    runCatching {
      val manager = context.getSystemService(TextClassificationManager::class.java) ?: return@runCatching emptyList()
      val classifier = manager.textClassifier
      val request = TextLinks.Request.Builder(text)
        .setEntityConfig(
          TextClassifier.EntityConfig.Builder()
            .setIncludedTypes(listOf(TextClassifier.TYPE_ADDRESS))
            .build()
        )
        .build()
      val links = classifier.generateLinks(request)
      links.links
        .filter { it.getConfidenceScore(TextClassifier.TYPE_ADDRESS) >= 0.6f }
        .mapNotNull { link ->
          if (link.start in 0 until link.end && link.end <= text.length) {
            text.substring(link.start, link.end).trim()
          } else {
            null
          }
        }
        .distinct()
    }.getOrDefault(emptyList())
  }
}
