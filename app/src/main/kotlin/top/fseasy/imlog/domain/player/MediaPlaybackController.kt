package top.fseasy.imlog.domain.player

import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId

/** 仅代表底层视频输出句柄，因为没有不同平台没有公共的画布对象，所以没法定义具体的类似 getPlayer 的接口 */
interface VideoSurfaceSource


interface MediaPlaybackController : AutoCloseable {
  val playbackState: StateFlow<MediaPlaybackState>
  val playPositionState: StateFlow<Duration>
  val videoSurfaceSource: VideoSurfaceSource

  fun getCachedPlayPosition(target: MediaPlaybackTarget): Duration

  fun togglePlayPause(target: MediaPlaybackTarget)

  fun seekToRatio(target: MediaPlaybackTarget, ratio: Float)

  fun cyclePlaybackSpeed(triggerTarget: MediaPlaybackTarget)

  fun stopIfActive(target: MediaPlaybackTarget) // 草稿发送、重录或删除时调用很顺手

  fun stopAndReset()

  interface Factory {
    /** It needs the [signInUserId] and [topicId] to resolve the PathModel to actual path. */
    fun create(
        signInUserId: UserId,
        topicId: TopicId,
        onResolveFileFailed: () -> Unit,
    ): MediaPlaybackController
  }
}
