package top.fseasy.imlog.features.home.conversation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.time.Duration
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.media.player.MediaPlaybackState
import top.fseasy.imlog.domain.media.player.MediaPlaybackTarget

/**
 * Read `.activePlaybackStateHolder.value` and `.inactivePlayPositionGetter` of
 * MediaPlaybackStateAndAction, then prepares a PlaybackState based on the current message isActive
 * state.
 *
 * When active-playback-state change, those will be re-composition.
 */
@Composable
fun ReadMediaPlaybackStateAndRenderForMessage(
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    messageId: MessageId,
    totalDuration: Duration,
    renderContent:
        @Composable
        (
            target: MediaPlaybackTarget,
            currentPlaybackState: MediaPlaybackState,
            playPositionProvider: () -> Duration,
        ) -> Unit,
) {
  val playTarget = remember(messageId) { MediaPlaybackTarget.fromMessageId(messageId) }

  val activePlaybackState = mediaPlaybackUiBridge.activePlaybackState()
  val isActive = activePlaybackState.isThisMediaActive(playTarget.playbackId)
  // no need to remember as it's cheap
  val currentPlaybackState =
      if (isActive) {
        activePlaybackState
      } else {
        // 1. add a remember to skip recomposition strongly (though it  also can skip even without
        // the remember)
        // 2. only set the [totalDuration]. the other attributes, especially speed, won't need in
        // UI. if we set it here, will introduce unnecessary recomposition.
        remember(totalDuration) { MediaPlaybackState(totalDuration = totalDuration) }
      }
  val playPositionProvider: () -> Duration =
      remember(playTarget, mediaPlaybackUiBridge, isActive) {
        if (isActive) mediaPlaybackUiBridge.activePlayPositionProvider
        else {
          // get cache position for the current target
          { mediaPlaybackUiBridge.getCachedPosition(playTarget) }
        }
      }

  renderContent(playTarget, currentPlaybackState, playPositionProvider)
}
