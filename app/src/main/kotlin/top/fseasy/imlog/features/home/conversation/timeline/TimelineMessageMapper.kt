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

  if (this !is MessageContent.Voice && this !is MessageContent.Audio) return null
  return (this as MessageContent.Playable).asrPreview?.takeIf { it.isNotBlank() }
      ?.let { TimelineContentNoteUiModel.AsrPreview(it) }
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
      persisted = persisted,
      note = content.resolveNoteUiModel(),
  )
}
