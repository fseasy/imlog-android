package top.fseasy.imlog.features.home.conversation.timeline

import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageSender
import top.fseasy.imlog.domain.model.message.QuotedMessage
import top.fseasy.imlog.domain.model.message.QuotedMessageSender
import top.fseasy.imlog.domain.model.message.TimelineMessage

fun QuotedMessageSender.toUiModel(
    signInUserId: UserId,
): QuotedMessageSenderUiModel =
    when {
      signInUserId == id -> QuotedMessageSenderUiModel.Own
      else -> QuotedMessageSenderUiModel.Other(name)
    }

fun QuotedMessage.toUiModel(
    signInUserId: UserId,
): QuotedMessageUiModel =
    when (this) {
      QuotedMessage.Deleted -> QuotedMessageUiModel.Deleted
      is QuotedMessage.Matched ->
          QuotedMessageUiModel.Matched(
              messageId = id,
              sender = sender.toUiModel(signInUserId),
              content = content,
          )
    }

fun MessageSender.toUiModel(
    signInUserId: UserId,
): MessageSenderUiModel {

  return if (signInUserId == id) {
    MessageSenderUiModel.Own(avatarModel)
  } else {
    MessageSenderUiModel.Other(
        id = id,
        name = name,
        avatar = avatarModel,
    )
  }
}

private fun MessageContent.resolveNoteUiModel(): TimelineContentNoteUiModel? {
  val caption = (this as? MessageContent.WithCaption)?.caption?.takeIf { it.isNotBlank() }
  if (caption != null) return TimelineContentNoteUiModel.Caption(caption)

  val asrPreview = (this as? MessageContent.Playable)?.asrPreview?.takeIf { it.isNotBlank() }
  if (asrPreview != null) {
    return TimelineContentNoteUiModel.AsrPreview(
        text = asrPreview,
        // Video 点整行进全屏视频即可，只有 Voice / Audio 进语音详情 Sheet
        opensVoiceDetail = this is MessageContent.Voice || this is MessageContent.Audio,
    )
  }
  return null
}

fun TimelineMessage.toUiModel(
    signInUserId: UserId,
): TimelineMessageUiModel {
  return TimelineMessageUiModel(
      id = id,
      sender =
          sender.toUiModel(
              signInUserId = signInUserId,
          ),
      quotedMessage =
          quotedMessage?.toUiModel(
              signInUserId = signInUserId,
          ),
      content = content,
      createdAt = createdAt,
      note = content.resolveNoteUiModel(),
  )
}
