package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CadenceTheme

/**
 * Shared top app bar for all screens.
 *
 * Screens apply their own status bar insets and horizontal margins, so the bar itself adds no
 * window insets. The title box offsets the built-in 16.dp TopAppBar title inset so the title
 * aligns with the screen content margin on every page, including the month toggle button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenHeader(
  title: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  actions: @Composable () -> Unit = {},
) {
  TopAppBar(
    title = {
      Box(
        modifier = Modifier
          .offset(x = (-16).dp)
          .height(40.dp)
          .testTag("screen_title_box"),
        contentAlignment = Alignment.CenterStart,
      ) {
        title()
      }
    },
    actions = { actions() },
    windowInsets = WindowInsets(0, 0, 0, 0),
    colors = TopAppBarDefaults.topAppBarColors(
      containerColor = Color.Transparent,
      titleContentColor = MaterialTheme.colorScheme.onSurface,
      actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ),
    modifier = modifier,
  )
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
