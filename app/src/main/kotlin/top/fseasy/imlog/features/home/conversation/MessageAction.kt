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
data class MessagePresentation(val id: MessageId, val destination: Destination) : MessageAction {
  fun accepts(detail: MessageDetail, user: UserId): Boolean =
      detail.id == id && when (destination) {
        Destination.Image -> detail.type == MessageType.Image
        Destination.Video -> detail.type == MessageType.Video
        Destination.Reader -> detail.type == MessageType.Text
        Destination.Playback -> detail.type.hasPlaybackDetail
        Destination.EditBody, Destination.EditCaption, Destination.Rename ->
            destination.field?.allowed(detail.type, detail.sender == user, detail.persisted) == true
      }
}

enum class Destination(val field: EditField? = null) {
  Image, Video, Reader, Playback,
  EditBody(EditField.Body), EditCaption(EditField.Caption), Rename(EditField.Filename);

  val fullScreen get() = this == Image || this == Video || this == Reader
}

private val MessageType.hasPlaybackDetail get() = this == MessageType.Audio || this == MessageType.Voice

internal fun TimelineMessageUiModel.menuActions(): List<MessageAction> = buildList {
  if (content is MessageContent.Text) {
    add(MessageAction.Copy(content.text))
    add(MessagePresentation(id, Destination.Reader))
  }
  for (destination in Destination.entries) {
    if (destination.field?.allowed(content.type, sender.isOwn(), persisted) == true) {
      add(MessagePresentation(id, destination))
    }
  }
  if (content.type.hasPlaybackDetail && (content as MessageContent.Playable).asrPreview != null) {
    add(MessagePresentation(id, Destination.Playback))
  }
  add(MessageAction.Quote(id))
}
