package top.fseasy.imlog.features.home.conversation.timeline.messagebubble

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.ShowFullScreenMessageUiModelAction
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiItem
import top.fseasy.imlog.features.home.conversation.timeline.isOwn
import top.fseasy.imlog.ui.components.contextmenu.contextMenuClickable

@Composable
fun MessageBubble(
    messageItem: TimelineMessageUiItem,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    onShowFullScreenMessage: ShowFullScreenMessageUiModelAction,
    onOpenFile: (messageId: MessageId, content: MessageContent.GenericFile) -> Unit,
    onShowContextMenu: (IntOffset) -> Unit,
    modifier: Modifier = Modifier,
) {
  val isOwn = messageItem.sender.isOwn()

  Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start,
  ) {
    when (val content = messageItem.content) {
      is MessageContent.Text -> {
        BubbleCard(
            onShowContextMenu = onShowContextMenu,
            containerColor = getCardContainerColor(isOwn),
        ) {
          ColumnWithTimeText(messageItem.formattedCreatedAt) {
            TextMessageBubble(
                text = content.text,
            )
          }
        }
      }

      is MessageContent.Image -> {
        BubbleCard(
            onClick = { onShowFullScreenMessage.showImage(messageItem.id) },
            onShowContextMenu = onShowContextMenu,
            containerColor = Color.Transparent,
        ) {
          BoxWithFloatingTimeBadge(messageItem.formattedCreatedAt) {
            ImageMessageBubble(
                messageId = messageItem.id,
                content = content,
            )
          }
        }
      }

      is MessageContent.Video -> {
        BubbleCard(
            onClick = { onShowFullScreenMessage.showVideo(messageItem.id, content) },
            onShowContextMenu = onShowContextMenu,
            containerColor = Color.Transparent,
        ) {
          BoxWithFloatingTimeBadge(messageItem.formattedCreatedAt) {
            VideoMessageBubble(
                messageId = messageItem.id,
                content = content,
            )
          }
        }
      }

      is MessageContent.Voice -> {
        BubbleCard(
            onShowContextMenu = onShowContextMenu,
            containerColor = getCardContainerColor(isOwn),
        ) {
          ColumnWithTimeText(messageItem.formattedCreatedAt) {
            ReadMediaPlaybackStateAndRenderForMessage(
                mediaPlaybackUiBridge = mediaPlaybackUiBridge,
                messageId = messageItem.id,
                totalDuration = content.duration,
            ) { playTarget, currentPlaybackState, playPositionProvider ->
              VoiceMessageBubble(
                  playTarget,
                  sender = messageItem.sender,
                  content = content,
                  isOwnMessage = isOwn,
                  playbackState = currentPlaybackState,
                  playPositionProvider = playPositionProvider,
                  onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(playTarget) },
                  onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(playTarget, ratio) },
                  onSpeedChange = { mediaPlaybackUiBridge.onCycleSpeed(playTarget) },
              )
            }
          }
        }
      }

      is MessageContent.Audio -> {
        BubbleCard(
            onShowContextMenu = onShowContextMenu,
            containerColor = getCardContainerColor(isOwn),
        ) {
          ColumnWithTimeText(messageItem.formattedCreatedAt) {
            ReadMediaPlaybackStateAndRenderForMessage(
                mediaPlaybackUiBridge = mediaPlaybackUiBridge,
                messageId = messageItem.id,
                content.duration,
            ) { playTarget, currentPlaybackState, playPositionProvider ->
              AudioMessageBubble(
                  playTarget,
                  content = content,
                  isOwnMessage = isOwn,
                  playbackState = currentPlaybackState,
                  playPositionProvider = playPositionProvider,
                  onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(playTarget) },
                  onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(playTarget, ratio) },
                  onSpeedChange = { mediaPlaybackUiBridge.onCycleSpeed(playTarget) },
              )
            }
          }
        }
      }

      is MessageContent.GenericFile -> {
        BubbleCard(
            onClick = { onOpenFile(messageItem.id, content) },
            onShowContextMenu = onShowContextMenu,
            containerColor = getCardContainerColor(isOwn),
        ) {
          ColumnWithTimeText(messageItem.formattedCreatedAt) {
            GenericFileMessageBubble(content = content)
          }
        }
      }
    }
  }
}

/** set the bubble card with binding the [contextMenuClickable] */
@Composable
private fun BubbleCard(
    containerColor: Color,
    onShowContextMenu: (IntOffset) -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
  Surface(
      shape = RoundedCornerShape(BUBBLE_CARD_ROUNDED_CORNER_RADIUS_IN_DP.dp),
      color = containerColor,
      modifier =
          modifier
              .widthIn(min = BUBBLE_MIN_WIDTH_IN_DP.dp, max = BUBBLE_MAX_WIDTH_IN_DP.dp)
              .contextMenuClickable(
                  onClick = onClick,
                  onLongClickWithPosition = onShowContextMenu,
              ),
  ) {
    content()
  }
}

@Composable
private fun getCardContainerColor(isOwn: Boolean) =
    if (isOwn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant

@Composable
private fun BoxWithFloatingTimeBadge(
    timeText: String,
    bubbleContent: @Composable () -> Unit,
) =
    Box() {
      bubbleContent()
      MessageTimeOverlayBadge(
          timeText = timeText,
          modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
      )
    }

@Composable
private fun ColumnWithTimeText(timeText: String, bubbleContent: @Composable () -> Unit) =
    Column(modifier = Modifier.padding(4.dp)) {
      bubbleContent()
      MessageTimeText(
          timeText = timeText,
          modifier = Modifier.align(Alignment.End),
      )
    }
