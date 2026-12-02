package top.fseasy.imlog.domain.media.player

import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow
import top.fseasy.imlog.domain.model.UserId

/** 仅代表底层视频输出句柄，因为没有不同平台没有公共的画布对象，所以没法定义具体的类似 getPlayer 的接口 */
interface VideoSurfaceSource

/**
 * MediaPlaybackController 在处理 [MediaPlaybackTarget.MessageAttachment] 时需要内部做路径解析。基于 pathPolicy,
 * 路径解析依赖当前登录的用户和 topic 信息，因此对应建立了一个 Factory 用于接收信息。
 */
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
    /** It needs the [signInUserId] to resolve the PathModel to actual path. */
    fun create(
        signInUserId: UserId,
        onResolveFileFailed: () -> Unit,
    ): MediaPlaybackController
  }
}
