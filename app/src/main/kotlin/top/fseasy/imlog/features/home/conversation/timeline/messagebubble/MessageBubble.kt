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
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRender
import top.fseasy.imlog.features.home.conversation.ShowFullScreenMessageUiModelAction
import top.fseasy.imlog.features.home.conversation.timeline.MessageContentUiModel
import top.fseasy.imlog.features.home.conversation.timeline.MessageSenderUiModel
import top.fseasy.imlog.features.home.conversation.timeline.MessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiItem
import top.fseasy.imlog.features.home.conversation.timeline.narrow
import top.fseasy.imlog.ui.components.contextmenu.contextMenuClickable

@Composable
fun MessageBubble(
  messageItem: TimelineMessageUiItem,
  mediaPlaybackUiBridge: MediaPlaybackUiBridge,
  onShowFullScreenMessage: ShowFullScreenMessageUiModelAction,
  onOpenFile: (MessageUiModel<MessageContentUiModel.GenericFile>) -> Unit,
  onShowContextMenu: (IntOffset) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isOwn = messageItem.isOwn

  Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start,
  ) {
    val message = messageItem.message
    when (val content = message.content) {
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
          onClick = { onShowFullScreenMessage.showImage(messageItem.narrow()) },
          onShowContextMenu = onShowContextMenu,
          containerColor = Color.Transparent,
        ) {
          BoxWithFloatingTimeBadge(messageItem.formatedCreatedAt) {
            ImageMessageBubble(
              messageId = messageItem.id,
              content = content,
            )
          }
        }
      }

      is MessageContentUiModel.Video -> {
        BubbleCard(
          onClick = { onShowFullScreenMessage.showVideo(messageItem.narrow()) },
          onShowContextMenu = onShowContextMenu,
          containerColor = Color.Transparent,
        ) {
          BoxWithFloatingTimeBadge(messageItem.formatedCreatedAt) {
            VideoMessageBubble(
              messageId = messageItem.id,
              content = content,
            )
          }
        }
      }

      is MessageContentUiModel.Voice -> {
        BubbleCard(
            onShowContextMenu = onShowContextMenu,
            containerColor = getCardContainerColor(isOwn),
        ) {
          ColumnWithTimeText(messageItem.formatedCreatedAt) {
            ReadMediaPlaybackStateAndRender(
              mediaPlaybackUiBridge = mediaPlaybackUiBridge,
              target =
            ) { currentPlaybackState, inactivePlayPosition ->
              VoiceMessageBubble(
                messageId = messageItem.id,
                sender = messageItem.sender,
                content = content,
                isOwnMessage = isOwn,
                playbackState = currentPlaybackState,
                activePlayPositionHolder = mediaPlaybackUiBridge.activePlayPositionHolder,
                inactivePlayPosition = inactivePlayPosition,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(messageItem.narrow()) },
                onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(messageItem.narrow(), ratio) },
                onSpeedChange = { mediaPlaybackUiBridge.onCyclePlaybackSpeed(messageItem.id) },
              )
            }
          }
        }
      }

      is MessageContentUiModel.Audio -> {
        BubbleCard(
            onShowContextMenu = onShowContextMenu,
            containerColor = getCardContainerColor(isOwn),
        ) {
          ColumnWithTimeText(messageItem.formatedCreatedAt) {
            ReadMediaPlaybackStateAndRender(
              mediaPlaybackUiBride = mediaPlaybackUiBridge,
              messageId = messageItem.id,
              messageContent = content,
            ) { currentPlaybackState, inactivePlayPosition ->
              AudioMessageBubble(
                messageId = messageItem.id,
                content = content,
                isOwnMessage = isOwn,
                playbackState = currentPlaybackState,
                activePlayPositionHolder = mediaPlaybackUiBridge.activePlayPositionHolder,
                inactivePlayPosition = inactivePlayPosition,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(messageItem.narrow()) },
                onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(messageItem.narrow(), ratio) },
                onSpeedChange = { mediaPlaybackUiBridge.onCyclePlaybackSpeed(messageItem.id) },
              )
            }
          }
        }
      }

      is MessageContentUiModel.GenericFile -> {
        BubbleCard(
          onClick = { onOpenFile(messageItem.narrow()) },
          onShowContextMenu = onShowContextMenu,
          containerColor = getCardContainerColor(isOwn),
        ) {
          ColumnWithTimeText(messageItem.formatedCreatedAt) {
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
