package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.OpenFileAction
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.ShowFullScreenAction
import top.fseasy.imlog.features.home.conversation.components.DeletedQuoteContent
import top.fseasy.imlog.features.home.conversation.components.MatchedQuoteContent
import top.fseasy.imlog.features.home.conversation.timeline.MessageSenderUiModel
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineContentNoteUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.isOwn
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.ui.components.contextmenu.contextMenuClickable

@Composable
fun TimelineMessageItem(
    messageItem: TimelineMessageUiModel,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    onShowFullScreenMessage: (ShowFullScreenAction) -> Unit,
    onOpenFile: OpenFileAction,
    onOpenVoiceDetail: (TimelineMessageUiModel) -> Unit,
    onShowContextMenu: (IntOffset) -> Unit,
    modifier: Modifier = Modifier,
    onQuoteClick: (MessageId) -> Unit = {},
    onTagClick: (String) -> Unit = {},
    onOpenThread: (() -> Unit)? = null,
) {
  val isOwn = messageItem.sender.isOwn()
  val resources = LocalResources.current

  val rowClickAction: (() -> Unit)? =
      when (val content = messageItem.content) {
        is MessageContent.Image -> ({
              onShowFullScreenMessage(ShowFullScreenAction.ShowImage(messageItem.id))
            })
        is MessageContent.Video -> ({
              onShowFullScreenMessage(ShowFullScreenAction.ShowVideo(messageItem.id, content))
            })
        is MessageContent.GenericFile -> ({
              val displayName =
                  content.displayFilename.toTextString(
                      content.type,
                      mimeType = content.mimeType,
                      resources = resources,
                  )
              onOpenFile(messageItem.id, displayName, content.mimeType)
            })
        else -> null
      }

  Row(
      modifier =
          modifier
              .fillMaxWidth()
              .contextMenuClickable(
                  onClick = rowClickAction,
                  onLongClickWithPosition = onShowContextMenu,
              )
              .padding(
                  start = TimelineDefaults.HorizontalStartPadding,
                  end = TimelineDefaults.HorizontalEndPadding,
              ),
      verticalAlignment = Alignment.Top,
  ) {
    // 1. 左侧内容流主体（自己记录无外框，他人/AI 才带轻量区分底色）
    TimelineEntryContainer(
        sender = messageItem.sender,
        isOwn = isOwn,
        modifier = Modifier.weight(1f),
    ) {
      // 1.1 公共 Quote 层（暖琥珀竖线）
      if (messageItem.quotedMessage != null) {
        TimelineQuotedBlock(
            quotedMessage = messageItem.quotedMessage,
            onQuoteClick = onQuoteClick,
        )
      }

      // 1.2 核心内容区（按类型呈现自然形态）
      when (val content = messageItem.content) {
        is MessageContent.Text -> {
          TextMessageContent(
              text = content.text,
              style = TimelineDefaults.BodyTextStyle,
          )
        }

        is MessageContent.Image -> {
          ImageMessageContent(
              messageId = messageItem.id,
              content = content,
              modifier = Modifier.clip(RoundedCornerShape(TimelineDefaults.MediaCornerRadius)),
          )
        }

        is MessageContent.Video -> {
          VideoMessageContent(
              messageId = messageItem.id,
              content = content,
              modifier = Modifier.clip(RoundedCornerShape(TimelineDefaults.MediaCornerRadius)),
          )
        }

        is MessageContent.Voice -> {
          ReadMediaPlaybackStateAndRenderForMessage(
              mediaPlaybackUiBridge = mediaPlaybackUiBridge,
              messageId = messageItem.id,
              totalDuration = content.duration,
          ) { playTarget, playbackState, playPositionProvider ->
            TimelineVoicePill(
                playTarget = playTarget,
                content = content,
                isOwnMessage = isOwn,
                playbackState = playbackState,
                playPositionProvider = playPositionProvider,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(playTarget) },
                onOpenDetail = { onOpenVoiceDetail(messageItem) },
            )
          }
        }

        is MessageContent.Audio -> {
          ReadMediaPlaybackStateAndRenderForMessage(
              mediaPlaybackUiBridge = mediaPlaybackUiBridge,
              messageId = messageItem.id,
              totalDuration = content.duration,
          ) { playTarget, playbackState, playPositionProvider ->
            TimelineAudioPill(
                playTarget = playTarget,
                content = content,
                isOwnMessage = isOwn,
                playbackState = playbackState,
                playPositionProvider = playPositionProvider,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(playTarget) },
                onOpenDetail = { onOpenVoiceDetail(messageItem) },
            )
          }
        }

        is MessageContent.GenericFile -> {
          GenericFileMessageContent(
              content = content,
              modifier =
                  Modifier.widthIn(max = TimelineDefaults.GenericFileMaxWidth)
                      .clip(RoundedCornerShape(TimelineDefaults.MediaCornerRadius)),
          )
        }
      }

      // 1.3 副文本槽位
      if (messageItem.note != null) {
        TimelineContentNoteBlock(
            note = messageItem.note,
            onOpenVoiceDetail = { onOpenVoiceDetail(messageItem) },
        )
      }

      // 1.4 无边框轻量 Tags + 可选 Thread 入口
      if (messageItem.tags.isNotEmpty() || onOpenThread != null) {
        TimelineFooterMetaRow(
            tags = messageItem.tags,
            onTagClick = onTagClick,
            onOpenThread = onOpenThread,
        )
      }
    }
  }
}

@Composable
private fun TimelineEntryContainer(
    sender: MessageSenderUiModel,
    isOwn: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
  if (isOwn) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TimelineDefaults.InternalBlockSpacing),
        content = content,
    )
  } else {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(TimelineDefaults.MediaCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f),
    ) {
      Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(TimelineDefaults.InternalBlockSpacing),
      ) {
        OtherSenderBadge(sender = sender)
        content()
      }
    }
  }
}

@Composable
private fun OtherSenderBadge(sender: MessageSenderUiModel) {
  val resources = LocalResources.current
  val label =
      when (sender) {
        is MessageSenderUiModel.Own -> return
        is MessageSenderUiModel.Other -> sender.name.toTextString(resources)
      }
  Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = MaterialTheme.colorScheme.secondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
  )
}

@Composable
private fun TimelineQuotedBlock(
    quotedMessage: QuotedMessageUiModel,
    onQuoteClick: (MessageId) -> Unit,
    modifier: Modifier = Modifier,
) {
  val matched = quotedMessage as? QuotedMessageUiModel.Matched
  val accentColor = MaterialTheme.colorScheme.tertiary

  Row(
      modifier =
          modifier
              .height(IntrinsicSize.Min)
              .clip(RoundedCornerShape(6.dp))
              .then(
                  if (matched != null) {
                    Modifier.clickable(role = Role.Button) { onQuoteClick(matched.messageId) }
                  } else {
                    Modifier
                  },
              )
              .padding(vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
        modifier =
            Modifier.width(TimelineDefaults.QuoteBarWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(accentColor),
    )

    when (quotedMessage) {
      QuotedMessageUiModel.Deleted -> DeletedQuoteContent()
      is QuotedMessageUiModel.Matched ->
          MatchedQuoteContent(
              messageId = quotedMessage.messageId,
              sender = quotedMessage.sender,
              content = quotedMessage.content,
              accentColor = accentColor,
              textMaxLines = 2,
              mediaThumbnailSize = TimelineDefaults.QuoteMediaThumbnailSize,
              showMediaTypeLabel = true,
          )
    }
  }
}

@Composable
private fun TimelineContentNoteBlock(
    note: TimelineContentNoteUiModel,
    onOpenVoiceDetail: () -> Unit,
) {
  when (note) {
    is TimelineContentNoteUiModel.Caption -> {
      Text(
          text = note.text,
          style = TimelineDefaults.CaptionTextStyle,
          color = MaterialTheme.colorScheme.onSurface,
      )
    }

    is TimelineContentNoteUiModel.AsrPreview -> {
      Text(
          text = note.text,
          style = TimelineDefaults.AsrPreviewTextStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier =
              if (note.opensVoiceDetail) {
                Modifier.clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onOpenVoiceDetail)
              } else {
                Modifier
              },
      )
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
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    tags.forEach { tag ->
      Text(
          text = "#$tag",
          style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
          color = MaterialTheme.colorScheme.primary,
          modifier =
              Modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button) {
                onTagClick(tag)
              },
      )
    }

    if (onOpenThread != null) {
      Text(
          text = "Thread ›",
          style =
              MaterialTheme.typography.labelMedium.copy(
                  fontSize = 12.5.sp,
                  fontWeight = FontWeight.Medium,
              ),
          color = MaterialTheme.colorScheme.tertiary,
          modifier =
              Modifier.clip(RoundedCornerShape(4.dp))
                  .clickable(role = Role.Button, onClick = onOpenThread),
      )
    }
  }
}
