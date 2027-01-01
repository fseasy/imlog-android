package top.fseasy.imlog.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.ui.compose.PlayerSurface
import top.fseasy.imlog.data.media.player.AndroidVideoSurfaceSource
import top.fseasy.imlog.domain.port.player.VideoSurfaceSource

// 后续迁移到 KMP 时，需要分平台实现。
// commonMain: 只接收 VideoSurfaceSource，不再接收整个 Controller
// @Composable
// expect fun MediaVideoSurface(
//    surfaceSource: VideoSurfaceSource,
//    modifier: Modifier = Modifier,
// )
/** Android 平台的 video surface */
@Composable
fun MediaVideoSurface(
    surfaceSource: VideoSurfaceSource,
    mediaId: String,
    initialAspectRatio: Float?,
    onFrameVisible: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
  val player = (surfaceSource as? AndroidVideoSurfaceSource)?.playerProvider?.invoke()
  if (player != null) {
    val notifyFrame by rememberUpdatedState(onFrameVisible)
    var decodedRatio by remember(player, mediaId) { mutableStateOf<Float?>(null) }
    DisposableEffect(player, mediaId) {
      val listener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
          if (player.currentMediaItem?.mediaId != mediaId || videoSize.height <= 0) return
          val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
          if (ratio.isFinite() && ratio > 0f) decodedRatio = ratio
        }

        override fun onSurfaceSizeChanged(width: Int, height: Int) {
          if (width == 0 || height == 0) notifyFrame(false)
        }

        override fun onRenderedFirstFrame() {
          if (player.currentMediaItem?.mediaId == mediaId) notifyFrame(true)
        }
      }
      player.addListener(listener)
      listener.onVideoSizeChanged(player.videoSize)
      onDispose { player.removeListener(listener) }
    }
    val ratio = decodedRatio ?: initialAspectRatio
    PlayerSurface(
        player = player,
        modifier = if (ratio == null) modifier.fillMaxSize() else modifier.aspectRatio(ratio),
    )
  } else {
    Box(modifier)
  }
}
