package com.example.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Shared footer for editing and renaming modals.
 *
 * Shows an unfilled close icon button on the bottom left and a filled pill save button on the
 * bottom right. Optional [actions] appear just before the save button.
 */
@Composable
fun ModalActionBar(
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  closeContentDescription: String = "Close",
  closeTestTag: String? = null,
  saveText: String = "Save",
  onSave: (() -> Unit)? = null,
  saveEnabled: Boolean = true,
  saveTestTag: String? = null,
  actions: (@Composable RowScope.() -> Unit)? = null,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(
      onClick = onClose,
      modifier = Modifier.then(
        if (closeTestTag != null) Modifier.testTag(closeTestTag) else Modifier,
      ),
    ) {
      Icon(
        imageVector = Icons.Outlined.Close,
        contentDescription = closeContentDescription,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        // Match the size of the modal row icons so the close glyph aligns with them.
        modifier = Modifier.size(22.dp),
      )
    }
    Spacer(modifier = Modifier.weight(1f))
    actions?.invoke(this)
    if (onSave != null) {
      Button(
        onClick = onSave,
        enabled = saveEnabled,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
        modifier = Modifier.then(
          if (saveTestTag != null) Modifier.testTag(saveTestTag) else Modifier,
        ),
      ) {
        Text(
          text = saveText,
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}
