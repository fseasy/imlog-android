package top.fseasy.imlog.features.home.conversation.messagepresentation.editor

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import top.fseasy.imlog.domain.model.message.EditField
import top.fseasy.imlog.domain.model.message.MessageDetail
import top.fseasy.imlog.domain.model.message.displayNameParts
import top.fseasy.imlog.domain.model.message.hasLineBreak

internal enum class SaveStatus { Editing, Saving, Failed }

internal enum class EditorExit { Close, Confirm, Blocked }

internal class MessageEditor(val field: EditField, detail: MessageDetail) {
  private val parts = when (field) {
    EditField.Body -> detail.text.orEmpty() to ""
    EditField.Caption -> detail.caption.orEmpty() to ""
    EditField.Filename -> detail.filename.orEmpty().displayNameParts()
  }
  val original = parts.first
  val suffix = parts.second
  var status by mutableStateOf(SaveStatus.Editing)
  var input by mutableStateOf(TextFieldValue(
      original,
      if (field == EditField.Filename) TextRange(0, original.length) else TextRange(original.length),
  ))
    private set
  val valid by derivedStateOf { field.valid(input.text) }
  private val dirty get() = input.text != original
  val canSave get() = dirty && status != SaveStatus.Saving && valid
  val exit: EditorExit
    get() = when {
      status == SaveStatus.Saving -> EditorExit.Blocked
      dirty -> EditorExit.Confirm
      else -> EditorExit.Close
    }

  fun update(value: TextFieldValue) {
    if (status == SaveStatus.Saving) return
    if (input.text != value.text) {
      if (field == EditField.Filename && value.text.hasLineBreak()) return
      status = SaveStatus.Editing
    }
    input = value
  }
}
