package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CadenceTheme

/**
 * Shared top app bar for all screens.
 *
 * Screens apply their own status bar insets and horizontal margins, so the bar itself adds no
 * window insets. The title starts at the screen content margin. The actions row is shifted into
 * the right screen margin so the rightmost icon glyph aligns with the same margin while its 48.dp
 * tap target stays on screen.
 */
@Composable
fun ScreenHeader(
  title: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  actions: @Composable () -> Unit = {},
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .height(64.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .height(40.dp)
        .testTag("screen_title_box"),
      contentAlignment = Alignment.CenterStart,
    ) {
      title()
    }
    Box(modifier = Modifier.offset(x = 12.dp)) {
      CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
      ) {
        actions()
      }
    }
  }
}

@Composable
fun ScreenHeaderTitle(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.headlineSmall,
    color = MaterialTheme.colorScheme.onSurface,
  )
}

@Preview(showBackground = true)
@Composable
private fun ScreenHeaderPreview() {
  CadenceTheme(dynamicColor = false) {
    ScreenHeader(
      title = { ScreenHeaderTitle("Agenda") },
      actions = {
        TextButton(onClick = {}) {
          Text("Today", style = MaterialTheme.typography.labelMedium)
        }
      },
    )
  }
}
