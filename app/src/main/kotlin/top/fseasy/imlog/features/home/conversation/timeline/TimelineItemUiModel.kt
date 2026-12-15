package top.fseasy.imlog.features.home.conversation.timeline

sealed interface TimelineItemUiModel {
  val key: String

  data class MessageItem(val message: TimelineMessageUiModel) : TimelineItemUiModel {
    override val key: String
      get() = message.id.value
  }

  /**
   * Date separator in a timeline.
   *
   * 只保留绝对时间戳，具体展示文案由 UI 层通过 [LocalImTimeFormatter] 实时格式化， 避免 ViewModel 耦合 Context，也防止跨零点后 Paging
   * 缓存里的 "Today" 过期。
   */
  data class DateSeparator(
      val separatingDateMs: Long,
  ) : TimelineItemUiModel {
    override val key: String
      get() = "ds_$separatingDateMs"
  }
}
