package top.fseasy.imlog.features.home.conversation.messagepresentation.editor

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.EditField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageEditorSheet(edit: MessageEditor, save: () -> Unit, dismiss: () -> Unit) {
  var confirm by remember(edit) { mutableStateOf(false) }

  // 遮罩会先请求隐藏 Sheet，返回还可能触发 onDismissRequest。两处和取消按钮共用判断。
  fun allowDismiss(): Boolean =
      when (edit.exit) {
        EditorExit.Close -> true
        EditorExit.Blocked -> false
        EditorExit.Confirm -> {
          confirm = true
          false
        }
      }

  val requestDismiss: () -> Unit = { if (allowDismiss()) dismiss() }
  val sheet = rememberBottomSheetState(
      initialValue = SheetValue.Hidden,
      enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
      confirmValueChange = { next -> next != SheetValue.Hidden || allowDismiss() },
  )
  val title = stringResource(
      when (edit.field) {
        EditField.Body -> R.string.edit_message_body
        EditField.Caption ->
            if (edit.original.isBlank()) R.string.add_message_caption else R.string.edit_message_caption
        EditField.Filename -> R.string.rename_message_file
      },
  )
  ModalBottomSheet(
      sheetState = sheet,
      sheetGesturesEnabled = false,
      dragHandle = null,
      onDismissRequest = requestDismiss,
  ) {
    MessageEditorLayout(
        title = title,
        hint = editorHint(edit),
        isError = edit.isError,
        saving = edit.status == SaveStatus.Saving,
        canSave = edit.canSave,
        onCancel = requestDismiss,
        onSave = save,
    ) { modifier ->
      EditorInput(edit, modifier)
    }
  }

  if (confirm) {
    AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.discard_edits)) },
        confirmButton = {
          TextButton(onClick = dismiss) { Text(stringResource(R.string.discard_changes)) }
        },
        dismissButton = {
          TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.keep_editing)) }
        },
    )
  }
}

@Composable
private fun EditorInput(edit: MessageEditor, modifier: Modifier) {
  val focus = remember(edit) { FocusRequester() }
  val inputModifier = modifier.focusRequester(focus)
  val saving = edit.status == SaveStatus.Saving
  if (edit.field == EditField.Filename) {
    // 允许视觉折行，固定后缀不进入可编辑主名。
    OutlinedTextField(
        value = edit.input,
        onValueChange = edit::update,
        modifier = inputModifier,
        readOnly = saving,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        suffix = if (edit.suffix.isEmpty()) null else ({ Text(edit.suffix) }),
        isError = edit.isError,
    )
  } else {
    TextField(
        value = edit.input,
        onValueChange = edit::update,
        modifier = inputModifier,
        readOnly = saving,
        minLines = if (edit.field == EditField.Body) 4 else 2,
        shape = MaterialTheme.shapes.medium,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        isError = edit.isError,
    )
  }
  LaunchedEffect(focus) { if (!saving) focus.requestFocus() }
}

private val MessageEditor.isError get() = status == SaveStatus.Failed || !valid

@Composable
private fun editorHint(edit: MessageEditor): String? =
    when {
      edit.status == SaveStatus.Failed -> stringResource(R.string.message_save_failed)
      edit.valid -> null
      edit.field == EditField.Body -> stringResource(R.string.invalid_body)
      else -> stringResource(R.string.invalid_filename)
    }
