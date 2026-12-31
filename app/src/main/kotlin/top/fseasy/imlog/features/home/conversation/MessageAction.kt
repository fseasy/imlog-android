package top.fseasy.imlog.features.home.conversation

import kotlinx.serialization.Serializable
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.EditField
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageDetail
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.isOwn

sealed interface MessageAction {
  data class Copy(val text: String) : MessageAction
  data class Quote(val id: MessageId) : MessageAction
  data class OpenFile(val id: MessageId, val name: String, val mime: String?) : MessageAction
}

@Serializable
data class MessagePresentation(
    val id: MessageId,
    val destination: Destination,
    val startSelecting: Boolean = false,
) : MessageAction {
  fun accepts(detail: MessageDetail, user: UserId): Boolean =
      detail.id == id && when (destination) {
        Destination.Image -> detail.type == MessageType.Image
        Destination.Video -> detail.type == MessageType.Video
        Destination.Reader -> detail.type == MessageType.Text
        Destination.Caption -> detail.type is MessageType.Attachment && !detail.caption.isNullOrBlank()
        Destination.Playback -> detail.type.hasPlaybackDetail
        Destination.EditBody, Destination.EditCaption, Destination.Rename ->
            destination.field?.allowed(detail.type, detail.sender == user, detail.persisted) == true
      }
}

enum class Destination(val field: EditField? = null) {
  Image, Video, Reader, Caption, Playback,
  EditBody(EditField.Body), EditCaption(EditField.Caption), Rename(EditField.Filename);

  val fullScreen get() = this == Image || this == Video || this == Reader
}

private val MessageType.hasPlaybackDetail get() = this == MessageType.Audio || this == MessageType.Voice

internal fun textMenuActions(id: MessageId, text: String, own: Boolean): List<MessageAction> =
    buildList {
      add(MessageAction.Copy(text))
      add(MessagePresentation(id, Destination.Reader, startSelecting = true))
      if (own) add(MessagePresentation(id, Destination.EditBody))
      add(MessageAction.Quote(id))
    }

internal fun TimelineMessageUiModel.menuActions(): List<MessageAction> {
  if (content is MessageContent.Text) return textMenuActions(id, content.text, sender.isOwn())

  return buildList {
    for (destination in listOf(Destination.EditCaption, Destination.Rename)) {
      if (destination.field?.allowed(content.type, sender.isOwn(), persisted) == true) {
        add(MessagePresentation(id, destination))
      }
    }
    if (content.type.hasPlaybackDetail && (content as MessageContent.Playable).asrPreview != null) {
      add(MessagePresentation(id, Destination.Playback))
    }
    add(MessageAction.Quote(id))
  }
}
