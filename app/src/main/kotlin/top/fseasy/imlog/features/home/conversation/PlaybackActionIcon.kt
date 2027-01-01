package top.fseasy.imlog.features.home.conversation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.PlayerStatus

/** 列表、详情和全屏共用同一播放动作，缓冲时仍可暂停。 */
@Composable
internal fun PlaybackActionIcon(
    state: MediaPlaybackState,
    playbackId: String,
    tint: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
  val (icon, label) = when {
    state.hasPlayIntent(playbackId) -> {
      val resource = if (filled) R.drawable.icon_pause_rounded_fill_48
          else R.drawable.icon_pause_rounded_nonfill_48
      ImageVector.vectorResource(resource) to R.string.term_media_pause
    }
    state.status == PlayerStatus.Error -> Icons.Rounded.Refresh to R.string.btn_retry
    state.status == PlayerStatus.Ended -> Icons.Rounded.Refresh to R.string.term_media_replay
    else -> Icons.Rounded.PlayArrow to R.string.term_media_play
  }
  Icon(icon, stringResource(label), modifier, tint)
}
