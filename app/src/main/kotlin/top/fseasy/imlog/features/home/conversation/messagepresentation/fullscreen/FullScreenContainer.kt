package top.fseasy.imlog.features.home.conversation.messagepresentation.fullscreen

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import top.fseasy.imlog.domain.model.message.MessageDetail
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.messagepresentation.TranscriptState
import top.fseasy.imlog.features.home.conversation.toCoilFullScreenImageCacheKey
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey
import top.fseasy.imlog.features.home.conversation.toOverlayItemKey
import top.fseasy.imlog.ui.commonmain.CoilMessageIdModel
import top.fseasy.imlog.ui.components.overlaylayout.OverlayLayoutScope

/** It's under OverlayLayoutScope, so it hold `dismiss` call */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun OverlayLayoutScope.FullScreenContainer(
    model: MessageDetail,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    own: Boolean,
    startSelecting: Boolean,
    onReaderExit: (MessageAction) -> Unit,
    transcript: @Composable () -> TranscriptState,
) {

  when (model.type) {
    MessageType.Image -> {
      val coilModel =
          remember(model.id) {
            CoilMessageIdModel(
                messageId = model.id,
            )
          }
      ImageFullScreenViewer(
          overlayItemKey = toOverlayItemKey(model.id),
          coilThumbnailCacheKey = toCoilThumbnailCacheKey(model.id),
          coilFullScreenCacheKey = toCoilFullScreenImageCacheKey(model.id),
          coilModel = coilModel,
      )
    }

    MessageType.Video ->
        ReadMediaPlaybackStateAndRenderForMessage(
            mediaPlaybackUiBridge = mediaPlaybackUiBridge,
            messageId = model.id,
            totalDuration = model.duration,
        ) { target, currentPlaybackState, playPositionProvider ->
          VideoFullScreenPlayer(
              target = target,
              id = model.id,
              thumbnail = model.thumbnail,
              aspectRatio = if (model.width != null && model.width > 0 && model.height != null && model.height > 0)
                  model.width.toFloat() / model.height else null,
              waveform = model.waveform,
              duration = model.duration,
              transcript = if (model.hasTranscript) transcript else null,
              videoSurfaceSource = mediaPlaybackUiBridge.videoSurfaceSource,
              playbackState = currentPlaybackState,
              playPositionProvider = playPositionProvider,
              onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(target) },
              onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(target, ratio) },
              onSpeedCycle = { mediaPlaybackUiBridge.onCycleSpeed(target) },
          )
        }
    MessageType.Text ->
        MessageReader(
            message = model,
            own = own,
            startSelecting = startSelecting,
            onExitAction = { action ->
              onReaderExit(action)
              dismiss()
            },
            onDismiss = { dismiss() },
        )
    else -> error("Unexpected full screen type")
  }
}
