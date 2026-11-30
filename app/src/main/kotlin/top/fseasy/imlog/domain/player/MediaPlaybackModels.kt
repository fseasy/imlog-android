package top.fseasy.imlog.domain.player

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.message.MessageId

enum class PlayerStatus {
  Idle,
  Buffering,
  Playing,
  Paused,
  Error,
}

// PlayingPosition isn't included here as it's high frequency state
@Immutable
data class MediaPlaybackState(
    val playingId: String? = null,
    val status: PlayerStatus = PlayerStatus.Idle,
    // It's the duration that will be updated by the player (more accurate)
    val totalDuration: Duration = 0.milliseconds,
    val speed: Float = 1.0f,
    val error: String? = null,
) {
  fun isThisMediaActive(id: String) = playingId == id

  fun isThisMediaPlaying(id: String) = isThisMediaActive(id) && status == PlayerStatus.Playing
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
      val path: StoragePathModel,
      val duration: Duration,
  ) : MediaPlaybackTarget {
    override val playbackId: String
      get() = "file:$key"
  }

  companion object {
    fun fromMessageId(messageId: MessageId) = MessageAttachment(messageId)
  }
}
