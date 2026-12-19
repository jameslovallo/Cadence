package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter

internal val ModalDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")

@Composable
internal fun ModalSectionDivider() {
  HorizontalDivider(
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
  )
}

@Composable
internal fun DateTimeInlineRow(
  dateText: String,
  isDatePlaceholder: Boolean,
  timeText: String,
  isTimePlaceholder: Boolean,
  showTime: Boolean,
  enabled: Boolean = true,
  onDateClick: () -> Unit,
  onTimeClick: () -> Unit,
  dateTag: String,
  timeTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(start = 56.dp, end = 16.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .heightIn(min = 48.dp)
        .clip(MaterialTheme.shapes.small)
        .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onDateClick) else Modifier)
        .padding(end = 12.dp)
        .testTag(dateTag),
      contentAlignment = Alignment.CenterStart,
    ) {
      Text(
        text = dateText,
        style = MaterialTheme.typography.bodyLarge,
        color = if (isDatePlaceholder) {
          MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        } else {
          MaterialTheme.colorScheme.onSurface
        },
      )
    }

    AnimatedVisibility(visible = showTime) {
      Box(
        modifier = Modifier
          .heightIn(min = 48.dp)
          .clip(MaterialTheme.shapes.small)
          .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onTimeClick) else Modifier)
          .padding(horizontal = 4.dp)
          .testTag(timeTag),
        contentAlignment = Alignment.CenterEnd,
      ) {
        Text(
          text = timeText,
          style = MaterialTheme.typography.bodyLarge,
          color = if (isTimePlaceholder) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
          } else {
            MaterialTheme.colorScheme.onSurface
          },
        )
      }
    }
  }
}

@Composable
internal fun ModalIconRow(
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  leadingContent: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 54.dp)
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(end = 20.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.width(56.dp),
      contentAlignment = Alignment.Center,
    ) {
      when {
        leadingContent != null -> leadingContent()
        icon != null -> Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(22.dp),
        )
      }
    }
    Box(
      modifier = Modifier
        .weight(1f)
        .padding(vertical = 8.dp),
      contentAlignment = Alignment.CenterStart,
    ) {
      content()
    }
  }
}

@Composable
internal fun ModalInlineTextField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  textStyle: TextStyle,
  placeholderColor: Color,
  modifier: Modifier = Modifier,
  singleLine: Boolean = true,
  minLines: Int = 1,
  maxLines: Int = if (singleLine) 1 else 6,
  readOnly: Boolean = false,
  keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
  keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
  BasicTextField(
    value = value,
    onValueChange = onValueChange,
    textStyle = textStyle,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    readOnly = readOnly,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    modifier = modifier,
    decorationBox = { innerTextField ->
      Box(contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) {
          Text(
            text = placeholder,
            style = textStyle,
            color = placeholderColor,
          )
        }
        innerTextField()
      }
    },
  )
}
