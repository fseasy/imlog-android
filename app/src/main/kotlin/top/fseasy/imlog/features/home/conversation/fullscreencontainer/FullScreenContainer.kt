package top.fseasy.imlog.features.home.conversation.fullscreencontainer

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlin.time.Duration.Companion.milliseconds
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.toCoilFullScreenImageCacheKey
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey
import top.fseasy.imlog.features.home.conversation.toOverlayItemKey
import top.fseasy.imlog.ui.commonmain.CoilMessageIdModel
import top.fseasy.imlog.ui.commonmain.LocalCurrentUserId
import top.fseasy.imlog.ui.components.overlaylayout.OverlayLayoutScope

/** It's under OverlayLayoutScope, so it hold `dismiss` call */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun OverlayLayoutScope.FullScreenContainer(
    model: FullScreenContainerUiModel,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    modifier: Modifier = Modifier,
) {

  when (model) {
    is FullScreenContainerUiModel.ImageShow -> {
      val signInUserId = LocalCurrentUserId.current
      val coilModel =
          remember(model.id, signInUserId) {
            CoilMessageIdModel(
                messageId = model.id,
                signInUserId = signInUserId,
            )
          }
      ImageFullScreenViewer(
          overlayItemKey = toOverlayItemKey(model.id),
          modifier = modifier,
          coilThumbnailCacheKey = toCoilThumbnailCacheKey(model.id),
          coilFullScreenCacheKey = toCoilFullScreenImageCacheKey(model.id),
          coilModel = coilModel,
      )
    }

    is FullScreenContainerUiModel.VideoShow ->
        ReadMediaPlaybackStateAndRenderForMessage(
            mediaPlaybackUiBridge = mediaPlaybackUiBridge,
            messageId = model.id,
            totalDuration = 1.milliseconds,
        ) { target, currentPlaybackState, playPositionProvider ->
          VideoFullScreenPlayer(
              target = target,
              model = model,
              videoSurfaceSource = mediaPlaybackUiBridge.videoSurfaceSource,
              playbackState = currentPlaybackState,
              playPositionProvider = playPositionProvider,
              onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(target) },
              onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(target, ratio) },
              onSpeedCycle = { mediaPlaybackUiBridge.onCycleSpeed(target) },
              modifier = modifier,
          )
        }
    is FullScreenContainerUiModel.TextSelection ->
        MessageTextSelectionFullScreen(
            text = model.text,
            modifier = modifier,
        )
  }
}
