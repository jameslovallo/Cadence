package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
  primary = SlateTealPrimaryDark,
  onPrimary = SlateTealOnPrimaryDark,
  primaryContainer = SlateTealPrimaryContainerDark,
  onPrimaryContainer = SlateTealOnPrimaryContainerDark,
  secondary = MutedSteelSecondaryDark,
  onSecondary = MutedSteelOnSecondaryDark,
  secondaryContainer = MutedSteelSecondaryContainerDark,
  onSecondaryContainer = MutedSteelOnSecondaryContainerDark,
  tertiary = SageTertiaryDark,
  onTertiary = SageOnTertiaryDark,
  tertiaryContainer = SageTertiaryContainerDark,
  onTertiaryContainer = SageOnTertiaryContainerDark,
  background = SurfaceDark,
  onBackground = OnSurfaceDark,
  surface = SurfaceDark,
  onSurface = OnSurfaceDark,
  surfaceVariant = SurfaceContainerHighDark,
  onSurfaceVariant = OnSurfaceVariantDark,
  surfaceContainerLowest = SurfaceContainerLowestDark,
  surfaceContainerLow = SurfaceContainerLowDark,
  surfaceContainer = SurfaceContainerDark,
  surfaceContainerHigh = SurfaceContainerHighDark,
  surfaceContainerHighest = SurfaceContainerHighestDark,
  outline = OutlineDark,
  outlineVariant = OutlineVariantDark,
  error = ErrorDark,
)

private val LightColorScheme = lightColorScheme(
  primary = SlateTealPrimaryLight,
  onPrimary = SlateTealOnPrimaryLight,
  primaryContainer = SlateTealPrimaryContainerLight,
  onPrimaryContainer = SlateTealOnPrimaryContainerLight,
  secondary = MutedSteelSecondaryLight,
  onSecondary = MutedSteelOnSecondaryLight,
  secondaryContainer = MutedSteelSecondaryContainerLight,
  onSecondaryContainer = MutedSteelOnSecondaryContainerLight,
  tertiary = SageTertiaryLight,
  onTertiary = SageOnTertiaryLight,
  tertiaryContainer = SageTertiaryContainerLight,
  onTertiaryContainer = SageOnTertiaryContainerLight,
  background = SurfaceLight,
  onBackground = OnSurfaceLight,
  surface = SurfaceLight,
  onSurface = OnSurfaceLight,
  surfaceVariant = SurfaceContainerHighLight,
  onSurfaceVariant = OnSurfaceVariantLight,
  surfaceContainerLowest = SurfaceContainerLowestLight,
  surfaceContainerLow = SurfaceContainerLowLight,
  surfaceContainer = SurfaceContainerLight,
  surfaceContainerHigh = SurfaceContainerHighLight,
  surfaceContainerHighest = SurfaceContainerHighestLight,
  outline = OutlineLight,
  outlineVariant = OutlineVariantLight,
  error = ErrorLight,
)

val CadenceShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CadenceTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  CompositionLocalProvider(LocalCadenceDarkTheme provides darkTheme) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = CadenceTypography,
      shapes = CadenceShapes,
      content = content,
    )
  }
}
