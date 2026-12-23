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

@Immutable
sealed interface QuotedMessageUiModel {
  data object Deleted : QuotedMessageUiModel

  @Immutable
  data class Matched(
      val messageId: MessageId,
      val sender: QuotedMessageSenderUiModel,
      val content: QuotedMessageContent, // 直接复用 Domain 模型
  ) : QuotedMessageUiModel
}

@Immutable
sealed interface TimelineContentNoteUiModel {
  /** 人工备注：纯展示，不拦截点击 */
  data class Caption(val text: String) : TimelineContentNoteUiModel

  /** 机器转写预览：仅无 Caption 时出现；可明确表达是否允许点击进语音详情 */
  data class AsrPreview(
      val text: String,
      val opensVoiceDetail: Boolean,
  ) : TimelineContentNoteUiModel
}

@Immutable
data class TimelineMessageUiModel(
    val id: MessageId,
    val sender: MessageSenderUiModel,
    val quotedMessage: QuotedMessageUiModel?,
    val content: MessageContent, // 直接复用 Domain 模型
    val createdAt: Instant,
    val note: TimelineContentNoteUiModel?,
    val tags: List<String> = emptyList(),
    val threadId: String? = null,
)
