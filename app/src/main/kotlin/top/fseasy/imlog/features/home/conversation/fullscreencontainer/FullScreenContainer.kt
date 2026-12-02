package top.fseasy.imlog.features.home.conversation.fullscreencontainer

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.time.Duration.Companion.milliseconds
import top.fseasy.imlog.data.mapper.toActualFileOrUri
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.toMemoryCacheKey
import top.fseasy.imlog.features.home.conversation.toOverlayItemKey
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
      ImageFullScreenViewer(
          overlayItemKey = toOverlayItemKey(model.id),
          imageUrl = model.path.toActualFileOrUri(),
          thumbnailCacheKey = toMemoryCacheKey(model.id),
          modifier = modifier,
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
