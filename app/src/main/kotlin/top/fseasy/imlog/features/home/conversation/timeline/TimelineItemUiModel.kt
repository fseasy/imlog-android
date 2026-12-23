package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.model.message.MessageId

@Immutable
sealed interface TimelineItemUiModel {
  val key: String

  data class MessageItem(
      val message: TimelineMessageUiModel,
  ) : TimelineItemUiModel {
    override val key: String
      get() = "msg_${message.id.value}"
  }

  /**
   * 时间聚簇组头：
   * - showDate = true: 跨天或最早一条记录，显示「日期 + 时间」（例如 Today 4:32 PM）
   * - showDate = false: 同日且与前一条间隔 >= 5 分钟，仅显示「时间」（例如 6:10 PM）
   */
  data class TimeGroupHeader(
      val anchorMessageId: MessageId,
      val timestampMs: Long,
      val showDate: Boolean,
  ) : TimelineItemUiModel {
    override val key: String
      get() = "time_hdr_${anchorMessageId.value}"
  }
}
