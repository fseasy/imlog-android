package top.fseasy.imlog.data.commonmain.media.player

import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.VideoSurfaceSource

data class PlayerMediaInput(
    val id: String,
    val uriStr: UriStr,
    val mimeType: String?,
    val fileDuration: Duration, // it's the prior duration.
)

/** 抽出播放器状态持有者接口（纯接口，不暴露 ExoPlayer 和 Context） 让各自平台实现接口 */
interface PlayerStateHolder : AutoCloseable {
  val playbackState: StateFlow<MediaPlaybackState>
  val playPositionState: StateFlow<Duration>
  val videoSurfaceSource: VideoSurfaceSource

  fun playNewTrack(input: PlayerMediaInput, initialPositionMs: Long)

  fun toggleCurrentPlayPause()

  fun pauseCurrent()

  fun seekCurrentToRatio(ratio: Float)

  fun changeSpeed(speed: Float)

  fun stopAndReset()
}

fun interface PlayerStateHolderFactory {
  fun create(
      scope: CoroutineScope,
      onPlayingStopped: (state: MediaPlaybackState, playPosition: Duration) -> Unit,
  ): PlayerStateHolder
}
