package top.fseasy.imlog.features.home.conversation.fullscreencontainer

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.exoplayer.ExoPlayer
import top.fseasy.imlog.data.mapper.toActualFileOrUri
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRender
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
        ReadMediaPlaybackStateAndRender(
          mediaPlaybackUiBride = mediaPlaybackUiBridge,
          target =
          renderContent = { isActive, currentPlaybackState, inactivePlayPosition ->
              VideoFullScreenPlayer(
                messageId = model.message.id,
                content = model.message.content,
                videoSurfaceSource = mediaPlaybackUiBridge.videoSurfaceSource,
                playbackState = currentPlaybackState,
                activePlayPositionProvider = mediaPlaybackUiBridge.activePlayPositionProvider,
                inactivePlayPosition = inactivePlayPosition,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(model.message) },
                onSeek = { ratio ->
                    mediaPlaybackUiBridge.onSeek(model.message, ratio)
                  },
                onSpeedCycle = {
                    mediaPlaybackUiBridge.onCyclePlaybackSpeed(model.message.id)
                  },
                modifier = modifier,
              )
            },
        )
    is FullScreenContainerUiModel.TextSelection ->
        MessageTextSelectionFullScreen(
            text = model.message.content.text,
            modifier = modifier,
        )
  }
}
