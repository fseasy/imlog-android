package top.fseasy.imlog.features.home.conversation.messagepresentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import top.fseasy.imlog.features.home.conversation.Destination
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.MessagePresentation
import top.fseasy.imlog.features.home.conversation.messagepresentation.editor.MessageEditorSheet
import top.fseasy.imlog.features.home.conversation.messagepresentation.fullscreen.FullScreenContainer
import top.fseasy.imlog.features.home.conversation.messagepresentation.playback.PlaybackDetailBottomSheet
import top.fseasy.imlog.features.home.conversation.toOverlayItemKey
import top.fseasy.imlog.ui.components.overlaylayout.OverlayScene

/** 展示目标只由 MessageSession 持有。列表和 Composer 不参与弹层切换。 */
@Composable
internal fun MessagePresentationHost(
    session: MessageSession,
    playbackBridge: MediaPlaybackUiBridge,
    onDismissStarted: (MessagePresentation) -> Unit,
    onAction: (MessageAction) -> Unit,
) {
  val target = session.target ?: return
  val close = {
    onDismissStarted(target)
    session.close(target)
  }
  key(target.id.value, target.destination.name) {
    when {
      target.destination.fullScreen -> {
        // 阅读页退出动画完成后再编辑或引用。一次性动作不跨重建重放。
        var afterDismiss by remember { mutableStateOf<MessageAction?>(null) }
        OverlayScene(
            item = target,
            itemKey = toOverlayItemKey(target.id),
            // 确认退出时暂停播放，保留当前视频帧直到动画结束。
            onDismissStarted = { onDismissStarted(target) },
            onDismissFinished = {
              if (session.target === target) {
                session.close(target)
                afterDismiss?.let(onAction)
              }
            },
        ) { fullScreen ->
          MessageDetailRoute(session, fullScreen, { dismiss(toOverlayItemKey(fullScreen.id)) }) { detail ->
            FullScreenContainer(
                model = detail,
                mediaPlaybackUiBridge = playbackBridge,
                own = detail.sender == session.user,
                startSelecting = fullScreen.startSelecting,
                onReaderExit = { afterDismiss = it },
                transcript = { session.transcriptState(detail.id) },
            )
          }
        }
      }
      target.destination == Destination.Caption ->
          MessageDetailRoute(session, target, close) { detail ->
            CaptionDetailBottomSheet(requireNotNull(detail.caption), close)
          }
      target.destination == Destination.Playback ->
          MessageDetailRoute(session, target, close) { detail ->
            PlaybackDetailBottomSheet(detail, playbackBridge, close, session.transcriptState(detail.id))
          }
      else -> {
        val editor = session.editor
        if (editor == null) {
          MessageDetailRoute(session, target, close) { detail ->
            LaunchedEffect(target) { session.startEditing(target, detail) }
          }
        } else {
          MessageEditorSheet(editor, save = { session.save(editor) }, dismiss = close)
        }
      }
    }
  }
}
