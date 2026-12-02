package top.fseasy.imlog.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.ui.compose.PlayerSurface
import top.fseasy.imlog.data.media.player.AndroidVideoSurfaceSource
import top.fseasy.imlog.domain.media.player.VideoSurfaceSource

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
    modifier: Modifier = Modifier,
) {
  val player = (surfaceSource as? AndroidVideoSurfaceSource)?.playerProvider?.invoke()
  if (player != null) {
    PlayerSurface(player = player, modifier = modifier)
  } else {
    Box(modifier)
  }
}
