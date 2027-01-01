package top.fseasy.imlog.domain.port.player

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.MessageId

enum class PlayerStatus {
  Idle,
  Loading,
  Buffering,
  Ready,
  Ended,
  Error,
}

@Immutable
data class MediaPlaybackState(
    val playingId: String? = null,
    val status: PlayerStatus = PlayerStatus.Idle,
    val totalDuration: Duration? = null,
    val speed: Float = 1.0f,
    val wantsPlayback: Boolean = false,
) {
  // 加载和失败也有目标，但此时不能操作播放器或挂载视频画面。
  fun isThisMediaActive(id: String) =
      playingId == id && (status == PlayerStatus.Buffering ||
          status == PlayerStatus.Ready || status == PlayerStatus.Ended)

  fun hasPlayIntent(id: String) = playingId == id && wantsPlayback

  fun canSeek(id: String) =
      isThisMediaActive(id) && totalDuration != null &&
          totalDuration.isFinite() && totalDuration.inWholeMilliseconds > 0
}

sealed interface MediaPlaybackTarget {
  val playbackId: String

  /** 1. 已发送的消息附件（由 data 层查 DB 并走租约保护） */
  data class MessageAttachment(
      val messageId: MessageId,
  ) : MediaPlaybackTarget {
    override val playbackId: String
      get() = "msg:${messageId.value}"
  }

  /** 2. 语音草稿 / 任意本地临时文件（不查 DB，直接播放） */
  data class LocalFile(
      val key: String, // 例如 "voice_draft_${topicId.value}"
      val path: AppManagedPathModel.Internal,
      val duration: Duration,
      val mimeType: String?,
  ) : MediaPlaybackTarget {
    override val playbackId: String
      get() = "file:$key"
  }

  companion object {
    fun fromMessageId(messageId: MessageId) = MessageAttachment(messageId)
  }
}
