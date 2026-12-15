package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.example.ui.theme.DARK_THEME_COLOR_BLEND
import com.example.ui.theme.eventAccentColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventColorsTest {

  private val fallback = Color(0xFF8FD0EE)
  private val peacock = 0xFF039BE5.toInt()

  @Test
  fun `uses the provider color unchanged in light theme`() {
    assertEquals(
      Color(peacock),
      eventAccentColor(peacock, darkTheme = false, fallback = fallback),
    )
  }

  @Test
  fun `lightens the provider color in dark theme`() {
    val light = eventAccentColor(peacock, darkTheme = false, fallback = fallback)
    val dark = eventAccentColor(peacock, darkTheme = true, fallback = fallback)

    assertNotEquals(light, dark)
    assertTrue(dark.luminance() > light.luminance())
  }

  @Test
  fun `falls back to the theme color when the calendar has no color`() {
    assertEquals(fallback, eventAccentColor(0, darkTheme = false, fallback = fallback))
    assertEquals(fallback, eventAccentColor(0, darkTheme = true, fallback = fallback))
  }

  @Test
  fun `dark theme lightens toward white by the configured blend`() {
    val expected = lerp(Color(peacock), Color.White, DARK_THEME_COLOR_BLEND)
    assertEquals(
      expected,
      eventAccentColor(peacock, darkTheme = true, fallback = fallback),
    )
  }

  @Test
  fun `uses original provider color in dark theme when original colors enabled`() {
    assertEquals(
      Color(peacock),
      eventAccentColor(peacock, darkTheme = true, fallback = fallback, useOriginalColors = true),
    )
    assertEquals(
      fallback,
      eventAccentColor(0, darkTheme = true, fallback = fallback, useOriginalColors = true),
    )
  }
}
