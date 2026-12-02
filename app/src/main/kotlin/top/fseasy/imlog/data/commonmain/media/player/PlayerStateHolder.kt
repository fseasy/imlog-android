package top.fseasy.imlog.data.commonmain.media.player

import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import top.fseasy.imlog.domain.media.MediaUri
import top.fseasy.imlog.domain.media.player.MediaPlaybackState
import top.fseasy.imlog.domain.media.player.VideoSurfaceSource

data class PlayerMediaInput(
    val id: String,
    val uri: MediaUri,
    val mimeType: String?,
    val fileDuration: Duration, // it's the prior duration.
)

// 抽出播放器状态持有者接口（纯接口，不暴露 ExoPlayer 和 Context）
interface PlayerStateHolder : AutoCloseable {
  val playbackState: StateFlow<MediaPlaybackState>
  val playPositionState: StateFlow<Duration>
  val videoSurfaceSource: VideoSurfaceSource

  fun playNewTrack(input: PlayerMediaInput, initialPositionMs: Long)

  fun toggleCurrentPlayPause()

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
