package top.fseasy.imlog.features.home.conversation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.EditField
import top.fseasy.imlog.domain.model.message.textSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageEditorSheet(edit: MessageEditor, save: () -> Unit, dismiss: () -> Unit) {
  var confirm by remember { mutableStateOf(false) }
  val saving = edit.status == SaveStatus.Saving
  val compact = LocalConfiguration.current.screenHeightDp < 480
  val sheet = rememberBottomSheetState(
      initialValue = SheetValue.Hidden,
      enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
      confirmValueChange = { next ->
        when {
          next != SheetValue.Hidden -> true
          edit.status == SaveStatus.Saving -> false
          edit.dirty -> {
            confirm = true
            false
          }
          else -> true
        }
      },
  )
  val focus = remember { FocusRequester() }
  val title = when (edit.field) {
    EditField.Body -> R.string.edit_message_body
    EditField.Caption -> if (edit.original.isBlank()) R.string.add_message_caption else R.string.edit_message_caption
    EditField.Filename -> R.string.rename_message_file
  }
  ModalBottomSheet(
      sheetState = sheet,
      dragHandle = if (compact) null else ({ BottomSheetDefaults.DragHandle() }),
      onDismissRequest = {
        if (!saving) {
          if (edit.dirty) confirm = true else dismiss()
        }
      },
  ) {
    Column(
        Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)
            .padding(bottom = if (compact) 0.dp else 16.dp),
    ) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = dismiss, enabled = !saving) { Text(stringResource(R.string.btn_cancel)) }
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Button(onClick = save, enabled = edit.canSave) {
          if (saving) CircularProgressIndicator(Modifier.size(18.dp))
          else Text(stringResource(R.string.btn_save))
        }
      }
      val text = edit.input.text
      val invalid = !edit.field.valid(text)
      OutlinedTextField(
          value = edit.input,
          onValueChange = edit::update,
          modifier = Modifier.fillMaxWidth().weight(1f, fill = false).focusRequester(focus),
          readOnly = saving,
          singleLine = edit.field == EditField.Filename,
          minLines = if (compact || edit.field == EditField.Filename) 1 else 3,
          maxLines = if (edit.field == EditField.Body) 14 else 6,
          suffix = if (edit.suffix.isEmpty()) null else ({ Text(edit.suffix) }),
          isError = invalid || edit.status == SaveStatus.Failed,
          supportingText = editorHint(edit, invalid)?.let { hint -> { Text(hint) } },
      )
    }
    LaunchedEffect(focus) { if (!saving) focus.requestFocus() }
  }
  if (confirm) {
    AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.discard_edits)) },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.discard_changes)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.keep_editing)) } },
    )
  }
}

@Composable
private fun editorHint(edit: MessageEditor, invalid: Boolean): String? =
    when {
      edit.status == SaveStatus.Failed -> stringResource(R.string.message_save_failed)
      edit.field == EditField.Caption -> {
        val size = edit.input.text.textSize()
        stringResource(R.string.caption_count, size.points, size.lines)
      }
      !invalid -> null
      edit.field == EditField.Body -> stringResource(R.string.invalid_body)
      else -> stringResource(R.string.invalid_filename)
    }
