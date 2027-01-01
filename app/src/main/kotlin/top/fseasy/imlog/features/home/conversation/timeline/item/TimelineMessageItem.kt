package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.Destination
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.MessagePresentation
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.components.DeletedQuoteContent
import top.fseasy.imlog.features.home.conversation.components.MatchedQuoteContent
import top.fseasy.imlog.features.home.conversation.timeline.MessageSenderUiModel
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineContentNoteUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.isOwn
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.ui.components.contextmenu.contextMenuClickable

private const val OTHER_BACKGROUND_ALPHA = 0.28f
private const val OTHER_INSET_X_DP = 12
private const val OTHER_INSET_Y_DP = 10
private const val ASR_MAX_LINES = 2
private const val QUOTE_INSET_Y_DP = 2
private const val QUOTE_GAP_DP = 8
private const val QUOTE_BAR_WIDTH_DP = 2.5f
private const val QUOTE_MAX_LINES = 2
private const val QUOTE_MEDIA_THUMBNAIL_SIZE_DP = 32
private const val META_COLUMN_GAP_DP = 10

@Composable
fun TimelineMessageItem(
    messageItem: TimelineMessageUiModel,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    onAction: (MessageAction) -> Unit,
    onShowContextMenu: (IntOffset) -> Unit,
    modifier: Modifier = Modifier,
    onQuoteClick: (MessageId) -> Unit = {},
    onTagClick: (String) -> Unit = {},
    onOpenThread: (() -> Unit)? = null,
) {
  val id = messageItem.id
  val content = messageItem.content
  val openVoice = { onAction(MessagePresentation(id, Destination.Playback)) }
  val resources = LocalResources.current
  val rowClick: (() -> Unit)? =
      if (content is MessageContent.GenericFile) {
        { onAction(MessageAction.OpenFile(id, content.fileLabel(resources), content.mimeType)) }
      } else null

  // 整行处理长按，组间空白在它的外面。自己记录无外框，他人/AI 才带轻量区分底色。
  val sender = messageItem.sender
  val chrome =
      if (sender is MessageSenderUiModel.Other) {
        Modifier.clip(RoundedCornerShape(TimelineDefaults.CARD_CORNER_DP.dp))
            .background(
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = OTHER_BACKGROUND_ALPHA),
            )
            .padding(horizontal = OTHER_INSET_X_DP.dp, vertical = OTHER_INSET_Y_DP.dp)
      } else Modifier
  Column(
      modifier =
          modifier
              .fillMaxWidth()
              .contextMenuClickable(
                  onClick = rowClick,
                  onLongClickWithPosition = { onShowContextMenu(it.round()) },
              )
              .padding(horizontal = TimelineDefaults.PAGE_INSET_DP.dp)
              .then(chrome),
      verticalArrangement = Arrangement.spacedBy(TimelineDefaults.BLOCK_GAP_DP.dp),
  ) {
    if (sender is MessageSenderUiModel.Other) {
      Text(
          text = sender.name.toTextString(LocalResources.current),
          style = TimelineTypography.Meta,
          color = MaterialTheme.colorScheme.secondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }
    messageItem.quotedMessage?.let { TimelineQuotedBlock(it, onQuoteClick) }

    // ASR 紧跟媒体。人工备注与引用、标签采用相同的记录内间距。
    Column(verticalArrangement = Arrangement.spacedBy(TimelineDefaults.RELATED_TEXT_GAP_DP.dp)) {
      when (content) {
        is MessageContent.Text -> TextMessageContent(content.text) { onAction(MessagePresentation(id, Destination.Reader)) }
        is MessageContent.Image -> ImageMessageContent(
            id, content, Modifier.thumbnailClick(stringResource(R.string.term_image)) {
              onAction(MessagePresentation(id, Destination.Image))
            },
        )
        is MessageContent.Video -> VideoMessageContent(
            id, content, Modifier.thumbnailClick(stringResource(R.string.term_video)) {
              onAction(MessagePresentation(id, Destination.Video))
            },
        )
        is MessageContent.GenericFile -> GenericFileMessageContent(content)
        // Video 也是 Playable，必须先匹配视频，避免它进入音频播放器。
        is MessageContent.Playable -> {
          ReadMediaPlaybackStateAndRenderForMessage(
              mediaPlaybackUiBridge = mediaPlaybackUiBridge,
              messageId = id,
              totalDuration = content.duration,
          ) { target, playback, position ->
            TimelinePlayableContent(
                playTarget = target,
                content = content,
                isOwnMessage = sender.isOwn(),
                playbackState = playback,
                playPositionProvider = position,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(target) },
                onOpenDetail = openVoice,
            )
          }
        }
      }
      val asr = messageItem.note as? TimelineContentNoteUiModel.AsrPreview
      if (asr != null) {
        Text(
            text = asr.text,
            style = TimelineTypography.Supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = ASR_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier =
                  Modifier.clip(RoundedCornerShape(TimelineDefaults.ACTION_CORNER_DP.dp))
                      .clickable(role = Role.Button, onClick = openVoice),
        )
      }
    }
    val caption = messageItem.note as? TimelineContentNoteUiModel.Caption
    if (caption != null) {
      TimelineCaption(caption.text) { onAction(MessagePresentation(id, Destination.Caption)) }
    }
    if (messageItem.tags.isNotEmpty() || onOpenThread != null) {
      TimelineFooterMetaRow(messageItem.tags, onTagClick, onOpenThread)
    }
  }
}

@Composable
private fun TimelineQuotedBlock(
    quotedMessage: QuotedMessageUiModel,
    onQuoteClick: (MessageId) -> Unit,
) {
  val matched = quotedMessage as? QuotedMessageUiModel.Matched
  val accentColor = MaterialTheme.colorScheme.tertiary
  Row(
      modifier =
          Modifier.height(IntrinsicSize.Min)
              .clip(RoundedCornerShape(TimelineDefaults.ACTION_CORNER_DP.dp))
              .then(
                  if (matched != null) {
                    Modifier.clickable(role = Role.Button) { onQuoteClick(matched.messageId) }
                  } else Modifier,
              )
              .padding(vertical = QUOTE_INSET_Y_DP.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(QUOTE_GAP_DP.dp),
  ) {
    Box(
        Modifier.width(QUOTE_BAR_WIDTH_DP.dp)
            .fillMaxHeight()
            .clip(CircleShape)
            .background(accentColor),
    )
    ProvideTextStyle(TimelineTypography.Secondary) {
      when (quotedMessage) {
        QuotedMessageUiModel.Deleted -> DeletedQuoteContent()
        is QuotedMessageUiModel.Matched ->
            MatchedQuoteContent(
                messageId = quotedMessage.messageId,
                sender = quotedMessage.sender,
                content = quotedMessage.content,
                accentColor = accentColor,
                textMaxLines = QUOTE_MAX_LINES,
                mediaThumbnailSize = QUOTE_MEDIA_THUMBNAIL_SIZE_DP.dp,
                showMediaTypeLabel = true,
            )
      }
    }
  }
}

@Composable
private fun TimelineFooterMetaRow(
    tags: List<String>,
    onTagClick: (String) -> Unit,
    onOpenThread: (() -> Unit)?,
) {
  FlowRow(
      horizontalArrangement = Arrangement.spacedBy(META_COLUMN_GAP_DP.dp),
      verticalArrangement = Arrangement.spacedBy(TimelineDefaults.RELATED_TEXT_GAP_DP.dp),
  ) {
    val button = Modifier.clip(RoundedCornerShape(TimelineDefaults.ACTION_CORNER_DP.dp))
    tags.forEach { tag ->
      Text(
          text = "#$tag",
          style = TimelineTypography.Meta,
          color = MaterialTheme.colorScheme.primary,
          modifier = button.clickable(role = Role.Button) { onTagClick(tag) },
      )
    }
    if (onOpenThread != null) {
      Text(
          text = stringResource(R.string.timeline_thread) + " ›",
          style = TimelineTypography.Meta,
          color = MaterialTheme.colorScheme.tertiary,
          modifier = button.clickable(role = Role.Button, onClick = onOpenThread),
      )
    }
  }
}
