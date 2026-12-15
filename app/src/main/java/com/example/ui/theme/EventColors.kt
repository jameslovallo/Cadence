package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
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

val LocalUseOriginalCalendarColors = compositionLocalOf { false }
val LocalCadenceDarkTheme = compositionLocalOf<Boolean?> { null }

/**
 * Resolves a calendar-provided ARGB color for the active theme.
 *
 * Returns [fallback] when the provider has no color (0). Unless [useOriginalColors] is enabled,
 * dark theme lightens the color toward white so events stay legible against dark surfaces.
 */
@Composable
fun rememberEventAccentColor(
  colorInt: Int,
  useOriginalColors: Boolean = LocalUseOriginalCalendarColors.current,
): Color {
  val fallback = MaterialTheme.colorScheme.primary
  val darkTheme = LocalCadenceDarkTheme.current ?: isSystemInDarkTheme()
  return remember(colorInt, darkTheme, fallback, useOriginalColors) {
    eventAccentColor(
      colorInt = colorInt,
      darkTheme = darkTheme,
      fallback = fallback,
      useOriginalColors = useOriginalColors,
    )
  }
}

internal fun eventAccentColor(
  colorInt: Int,
  darkTheme: Boolean,
  fallback: Color,
  useOriginalColors: Boolean = false,
): Color {
  if (colorInt == 0) return fallback
  val base = Color(colorInt)
  return if (darkTheme && !useOriginalColors) {
    lerp(base, Color.White, DARK_THEME_COLOR_BLEND)
  } else {
    base
  }
}
