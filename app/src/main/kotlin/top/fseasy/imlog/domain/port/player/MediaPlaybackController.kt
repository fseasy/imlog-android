package top.fseasy.imlog.domain.port.player

import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow

/** 仅代表底层视频输出句柄，因为没有不同平台没有公共的画布对象，所以没法定义具体的类似 getPlayer 的接口 */
interface VideoSurfaceSource

/**
 * 管理整个页面的 media playback 状态。内部拥有 播放器 实例
 *
 * 1. [playbackState] 当前播放器状态流
 * 2. [playPositionState] 高频 play position 流
 * 3. [videoSurfaceSource] 视频 surface
 * 4. [getCachedPlayPosition] 返回内部记录的已播放元素的缓存 play position
 * 5. 暴露播放器的播放、暂停、停止接口
 *
 * 目前设计上，MediaPlaybackController 应该绑定在 viewModel(page) level，而非 singleton, 让资源释放、状态管理更简单。
 */
interface MediaPlaybackController : AutoCloseable {
  val playbackState: StateFlow<MediaPlaybackState>
  val playPositionState: StateFlow<Duration>
  val videoSurfaceSource: VideoSurfaceSource

  fun getCachedPlayPosition(target: MediaPlaybackTarget): Duration

  /** 用户明确打开媒体。恢复界面时不调用。 */
  fun play(target: MediaPlaybackTarget)

  fun pauseAll()

  fun togglePlayPause(target: MediaPlaybackTarget)

  /** 消息和草稿共用，只定位已绑定的目标，不加载文件或改变播放意图。 */
  fun seekToRatio(target: MediaPlaybackTarget, ratio: Float)

  fun cyclePlaybackSpeed(triggerTarget: MediaPlaybackTarget)

  fun pauseIfActive(target: MediaPlaybackTarget)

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
