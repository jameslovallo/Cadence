package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CadenceTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTaskListBottomSheet(
  onDismiss: () -> Unit,
  onCreateList: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember { mutableStateOf("") }
  val focusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current

  fun submit() {
    val clean = name.trim()
    if (clean.isNotEmpty()) {
      onCreateList(clean)
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    LaunchedEffect(Unit) {
      focusRequester.requestFocus()
      keyboardController?.show()
    }
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 28.dp),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Text(
          text = "New task list",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )

        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("List name") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
          ),
          keyboardActions = KeyboardActions(onDone = { submit() }),
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .testTag("new_task_list_name_input"),
        )
      }

      ModalActionBar(
        onClose = onDismiss,
        closeText = "Close",
        closeTestTag = "create_task_list_close_button",
        onSave = { submit() },
        saveText = "Create",
        saveEnabled = name.isNotBlank(),
        saveTestTag = "create_task_list_confirm_button",
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateCalendarBottomSheet(
  onDismiss: () -> Unit,
  onCreateCalendar: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember { mutableStateOf("") }
  val focusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current

  fun submit() {
    val clean = name.trim()
    if (clean.isNotEmpty()) {
      onCreateCalendar(clean)
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    LaunchedEffect(Unit) {
      focusRequester.requestFocus()
      keyboardController?.show()
    }
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 28.dp),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Text(
          text = "New calendar",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )

        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Calendar name") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
          ),
          keyboardActions = KeyboardActions(onDone = { submit() }),
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .testTag("new_calendar_name_input"),
        )
      }

      ModalActionBar(
        onClose = onDismiss,
        closeText = "Close",
        closeTestTag = "create_calendar_close_button",
        onSave = { submit() },
        saveText = "Create",
        saveEnabled = name.isNotBlank(),
        saveTestTag = "create_calendar_confirm_button",
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun CreateTaskListBottomSheetPreview() {
  CadenceTheme(dynamicColor = false) {
    CreateTaskListBottomSheet(
      onDismiss = {},
      onCreateList = {},
    )
  }
}

@Preview(showBackground = true)
@Composable
private fun CreateCalendarBottomSheetPreview() {
  CadenceTheme(dynamicColor = false) {
    CreateCalendarBottomSheet(
      onDismiss = {},
      onCreateCalendar = {},
    )
  }
}
