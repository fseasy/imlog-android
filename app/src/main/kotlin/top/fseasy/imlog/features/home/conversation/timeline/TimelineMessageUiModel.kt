package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.LoadedUsername
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import kotlin.time.Instant

sealed interface QuotedMessageSenderUiModel {
  data object Own : QuotedMessageSenderUiModel

  data class Other(val name: LoadedUsername) : QuotedMessageSenderUiModel
}

fun QuotedMessageSenderUiModel.isOwn() = this is QuotedMessageSenderUiModel.Own

sealed interface MessageSenderUiModel {
  val avatar: UserAvatarModel // reuse domain model, delay actual resource to UI

  data class Own(override val avatar: UserAvatarModel) : MessageSenderUiModel

  data class Other(val id: UserId, val name: LoadedUsername, override val avatar: UserAvatarModel) :
      MessageSenderUiModel
}

fun MessageSenderUiModel.isOwn() = this is MessageSenderUiModel.Own

sealed interface QuotedMessageUiModel {
  data object Deleted : QuotedMessageUiModel

  data class Matched(
      val messageId: MessageId,
      val sender: QuotedMessageSenderUiModel,
      val content: QuotedMessageContent, // 直接复用 Domain 模型
  ) : QuotedMessageUiModel
}

@Immutable
data class TimelineMessageUiModel(
    val id: MessageId,
    val sender: MessageSenderUiModel,
    val quotedMessage: QuotedMessageUiModel?,
    val content: MessageContent, // 直接复用 Domain 模型
    val createdAt: Instant,
)
