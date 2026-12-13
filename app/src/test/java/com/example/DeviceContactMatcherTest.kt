package com.example

import android.Manifest
import android.app.Application
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import com.example.data.contacts.DeviceContactMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboCursor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceContactMatcherTest {

  private lateinit var app: Application

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)

    val contentResolver = shadowOf(app.contentResolver)
    contentResolver.setCursor(
      ContactsContract.Contacts.CONTENT_URI,
      RoboCursor().apply {
        setColumnNames(
          listOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
          )
        )
        setResults(
          arrayOf<Array<Any?>>(
            arrayOf<Any?>(1L, "k1", "Jordan Vance"),
            arrayOf<Any?>(2L, "k2", "Liberty Bank"),
          )
        )
      }
    )
    contentResolver.setCursor(
      ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
      RoboCursor().apply {
        setColumnNames(
          listOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
          )
        )
        setResults(
          arrayOf<Array<Any?>>(
            arrayOf<Any?>(1L, "+14155550101"),
            arrayOf<Any?>(2L, "+18005550199"),
          )
        )
      }
    )
    contentResolver.setCursor(
      ContactsContract.CommonDataKinds.Email.CONTENT_URI,
      RoboCursor().apply {
        setColumnNames(
          listOf(
            ContactsContract.CommonDataKinds.Email.CONTACT_ID,
            ContactsContract.CommonDataKinds.Email.ADDRESS,
          )
        )
        setResults(emptyArray<Array<Any?>>())
      }
    )
  }

  @Test
  fun `does not falsely match Liberty Bank when task says Call Liberty Mutual`() {
    val matcher = DeviceContactMatcher(app)
    val matches = matcher.findMatches("Call Liberty Mutual")
    assertTrue(matches.isEmpty())
  }

  @Test
  fun `matches Jordan Vance when task says Call Jordan about prototype`() {
    val matcher = DeviceContactMatcher(app)
    val matches = matcher.findMatches("Call Jordan about prototype")
    assertEquals(1, matches.size)
    assertEquals("Jordan Vance", matches.first().displayName)
    assertEquals("+14155550101", matches.first().phone)
  }
}
