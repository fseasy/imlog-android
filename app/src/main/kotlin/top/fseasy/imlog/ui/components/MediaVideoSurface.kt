package top.fseasy.imlog.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.Player
import androidx.compose.ui.Modifier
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
    onFirstFrame: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val player = (surfaceSource as? AndroidVideoSurfaceSource)?.playerProvider?.invoke()
  if (player != null) {
    val notifyFirstFrame by rememberUpdatedState(onFirstFrame)
    DisposableEffect(player, mediaId) {
      val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
          if (player.currentMediaItem?.mediaId == mediaId) notifyFirstFrame()
        }
      }
      player.addListener(listener)
      onDispose { player.removeListener(listener) }
    }
    PlayerSurface(player = player, modifier = modifier)
  } else {
    Box(modifier)
  }
}
