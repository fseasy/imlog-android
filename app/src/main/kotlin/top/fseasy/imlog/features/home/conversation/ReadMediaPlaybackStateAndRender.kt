package top.fseasy.imlog.features.home.conversation

import androidx.compose.runtime.Composable
import kotlin.time.Duration
import top.fseasy.imlog.domain.player.MediaPlaybackState
import top.fseasy.imlog.domain.player.MediaPlaybackTarget

/**
 * Read `.activePlaybackStateHolder.value` and `.inactivePlayPositionGetter` of
 * MediaPlaybackStateAndAction, then prepares a PlaybackState based on the current message isActive
 * state.
 *
 * When target change, those will be re-composition.
 */
@Composable
fun ReadMediaPlaybackStateAndRender(
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    target: MediaPlaybackTarget,
    fallbackDuration: Duration,
    renderContent:
        @Composable
        (
            isActive: Boolean,
            currentPlaybackState: MediaPlaybackState,
            inactivePlayPosition: Duration,
        ) -> Unit,
) {
  val activePlaybackState = mediaPlaybackUiBridge.activePlaybackState()
  val isActive = activePlaybackState.isThisMediaActive(target.playbackId)
  val currentPlaybackState =
      if (isActive) {
        activePlaybackState
      } else {
        MediaPlaybackState(totalDuration = fallbackDuration, speed = activePlaybackState.speed)
      }
  val inactivePlayPosition = mediaPlaybackUiBridge.getCachedPosition(target)
  renderContent(isActive, currentPlaybackState, inactivePlayPosition)
}
