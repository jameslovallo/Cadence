package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Blend applied to calendar colors in dark theme.
 *
 * Google Calendar keeps the provider colors as-is in light theme but shows lighter variants in
 * dark theme so events stay legible against dark surfaces.
 */
internal const val DARK_THEME_COLOR_BLEND = 0.4f

/**
 * Resolves a calendar-provided ARGB color for the active theme.
 *
 * Returns [fallback] when the provider has no color (0). In dark theme the color is lightened
 * toward white instead of being alpha-composited over the surface, so the result no longer
 * depends on the (possibly wallpaper-derived) background.
 */
@Composable
fun rememberEventAccentColor(colorInt: Int): Color {
  val fallback = MaterialTheme.colorScheme.primary
  val darkTheme = isSystemInDarkTheme()
  return remember(colorInt, darkTheme, fallback) {
    eventAccentColor(colorInt, darkTheme, fallback)
  }
}

internal fun eventAccentColor(colorInt: Int, darkTheme: Boolean, fallback: Color): Color {
  if (colorInt == 0) return fallback
  val base = Color(colorInt)
  return if (darkTheme) lerp(base, Color.White, DARK_THEME_COLOR_BLEND) else base
}
