package top.fseasy.imlog.domain.port.player

import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow

/** 仅代表底层视频输出句柄，因为没有不同平台没有公共的画布对象，所以没法定义具体的类似 getPlayer 的接口 */
interface VideoSurfaceSource

/** 目前设计上，MediaPlaybackController 应该绑定在 viewModel(page) level，而非 singleton, 让资源释放、状态管理更简单。 */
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

  /** Use the factory to instance the Controller that holds the parent's callback */
  fun interface Factory {
    /** to enable the holder inject the callback of [onResolveFileFailed]. */
    fun create(
        onResolveFileFailed: () -> Unit,
    ): MediaPlaybackController
  }
}
