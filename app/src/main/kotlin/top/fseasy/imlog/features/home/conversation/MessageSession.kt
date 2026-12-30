package top.fseasy.imlog.features.home.conversation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.EditField
import top.fseasy.imlog.domain.model.message.MessageDetail
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.displayNameParts
import top.fseasy.imlog.domain.repository.MessageRepository

/** 只恢复目标。输入和进行中的提交跟随 ConversationViewModel，进程重建后重新读库。 */
internal class MessageSession(
    private val saved: SavedStateHandle,
    private val scope: CoroutineScope,
    private val repository: MessageRepository,
    private val topic: TopicId,
    val user: UserId,
) {
  private val key = "message-${topic.value}-${user.value}"
  var target by mutableStateOf(saved.get<String>(key)?.let {
    runCatching { Json.decodeFromString<MessagePresentation>(it) }.getOrNull()
  })
    private set

  var editor by mutableStateOf<MessageEditor?>(null)
    private set

  fun open(value: MessagePresentation) {
    if (target != null) return
    saved[key] = Json.encodeToString(value)
    target = value
  }

  fun close(value: MessagePresentation) {
    if (target !== value || editor?.status == SaveStatus.Saving) return
    saved.remove<String>(key)
    editor = null
    target = null
  }

  fun detail(value: MessagePresentation) =
      repository.observeMessageDetail(topic, value.id, value.destination.field)
  fun transcript(id: MessageId) = repository.observeTranscript(id)

  fun startEditing(value: MessagePresentation, detail: MessageDetail) {
    if (target !== value || editor != null || !value.accepts(detail, user)) return
    editor = MessageEditor(requireNotNull(value.destination.field), detail)
  }

  fun save(edit: MessageEditor) {
    val value = target ?: return
    if (editor !== edit || !edit.canSave) return
    val input = edit.input.text
    edit.status = SaveStatus.Saving
    scope.launch {
      val success = runSuspendCatching {
        repository.editMessage(topic, user, value.id, edit.field, input)
      }.getOrDefault(false)
      if (editor !== edit) return@launch
      if (success) {
        editor = null
        close(value)
      } else edit.status = SaveStatus.Failed
    }
  }
}

internal enum class SaveStatus { Editing, Saving, Failed }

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
  val dirty get() = input.text != original
  val canSave get() = dirty && status != SaveStatus.Saving && field.valid(input.text)

  fun update(value: TextFieldValue) {
    if (status == SaveStatus.Saving) return
    if (input.text != value.text) status = SaveStatus.Editing
    input = value
  }
}
