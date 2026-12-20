package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CadenceTheme

private val MODAL_ACTION_HEIGHT = 48.dp
private val MODAL_ACTION_CONTENT_PADDING = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
private val MODAL_ACTION_ICON_SIZE = 18.dp
private val MODAL_ACTION_HORIZONTAL_PADDING = 16.dp
private val MODAL_ACTION_TOP_PADDING = 16.dp

/**
 * Shared footer for editing, creating, and renaming modals.
 *
 * Owns the modal content margin so every footer lines up at 16.dp from both sheet edges. Shows a
 * labeled close button on the bottom left. Optional delete and save buttons appear on the bottom
 * right with the same height and padding. Delete uses the theme error color.
 */
@Composable
fun ModalActionBar(
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  closeText: String = "Close",
  closeTestTag: String? = null,
  deleteText: String = "Delete",
  onDelete: (() -> Unit)? = null,
  deleteEnabled: Boolean = true,
  deleteTestTag: String? = null,
  saveText: String = "Save",
  onSave: (() -> Unit)? = null,
  saveEnabled: Boolean = true,
  saveTestTag: String? = null,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(
        start = MODAL_ACTION_HORIZONTAL_PADDING,
        end = MODAL_ACTION_HORIZONTAL_PADDING,
        top = MODAL_ACTION_TOP_PADDING,
      ),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    ModalTextActionButton(
      text = closeText,
      icon = Icons.Outlined.Close,
      onClick = onClose,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.then(
        if (closeTestTag != null) Modifier.testTag(closeTestTag) else Modifier,
      ),
    )
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (onDelete != null) {
        ModalTextActionButton(
          text = deleteText,
          icon = Icons.Outlined.DeleteOutline,
          onClick = onDelete,
          enabled = deleteEnabled,
          tint = MaterialTheme.colorScheme.error,
          disabledTint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
          modifier = Modifier.then(
            if (deleteTestTag != null) Modifier.testTag(deleteTestTag) else Modifier,
          ),
        )
      }
      if (onSave != null) {
        Button(
          onClick = onSave,
          enabled = saveEnabled,
          shape = CircleShape,
          contentPadding = MODAL_ACTION_CONTENT_PADDING,
          modifier = Modifier
            .heightIn(min = MODAL_ACTION_HEIGHT)
            .then(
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
}

@Composable
private fun ModalTextActionButton(
  text: String,
  icon: ImageVector,
  onClick: () -> Unit,
  tint: Color,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  disabledTint: Color = tint,
) {
  TextButton(
    onClick = onClick,
    enabled = enabled,
    shape = CircleShape,
    contentPadding = MODAL_ACTION_CONTENT_PADDING,
    colors = ButtonDefaults.textButtonColors(
      contentColor = tint,
      disabledContentColor = disabledTint,
    ),
    modifier = modifier.heightIn(min = MODAL_ACTION_HEIGHT),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      modifier = Modifier.size(MODAL_ACTION_ICON_SIZE),
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
    )
  }
}

@Preview(showBackground = true)
@Composable
private fun ModalActionBarPreview() {
  CadenceTheme(dynamicColor = false) {
    ModalActionBar(
      onClose = {},
      onDelete = {},
      onSave = {},
    )
  }
}
