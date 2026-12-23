package top.fseasy.imlog.features.home.conversation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageSenderUiModel
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormatOrDefault
import top.fseasy.imlog.ui.mapper.mimeTypeToIconResId

private val WhitespaceCollapseRegex = Regex("\\s+")

@Composable
internal fun MatchedQuoteContent(
    messageId: MessageId,
    sender: QuotedMessageSenderUiModel,
    content: QuotedMessageContent,
    baseTextStyle: TextStyle =
        MaterialTheme.typography.bodySmall.copy(
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    accentColor: Color = MaterialTheme.colorScheme.primary,
    textMaxLines: Int = 2,
    mediaThumbnailSize: Dp = 40.dp,
    showMediaTypeLabel: Boolean = false,
) {
  val senderTextStyle =
      remember(baseTextStyle, accentColor) {
        baseTextStyle.copy(color = accentColor, fontWeight = FontWeight.SemiBold)
      }
  val resources = LocalResources.current

  when (content) {
    is QuotedMessageContent.Text -> {
      val singleLineText =
          remember(content.text) { content.text.trim().replace(WhitespaceCollapseRegex, " ") }
      Text(
          text =
              buildAnnotatedString {
                if (sender is QuotedMessageSenderUiModel.Other) {
                  withStyle(senderTextStyle.toSpanStyle()) {
                    append("${sender.toTextString(resources)}: ")
                  }
                }
                append(singleLineText)
              },
          style = baseTextStyle,
          maxLines = textMaxLines,
          overflow = TextOverflow.Ellipsis,
      )
    }

    is QuotedMessageContent.Image ->
        QuoteMediaRow(
            messageId = messageId,
            sender = sender,
            senderTextStyle = senderTextStyle,
            baseTextStyle = baseTextStyle,
            thumbnailPath = content.thumbnailPath,
            isVideo = false,
            mediaThumbnailSize = mediaThumbnailSize,
            mediaLabel = if (showMediaTypeLabel) stringResource(R.string.term_image) else null,
        )

    is QuotedMessageContent.Video ->
        QuoteMediaRow(
            messageId = messageId,
            sender = sender,
            senderTextStyle = senderTextStyle,
            baseTextStyle = baseTextStyle,
            thumbnailPath = content.thumbnailPath,
            isVideo = true,
            mediaThumbnailSize = mediaThumbnailSize,
            mediaLabel = if (showMediaTypeLabel) stringResource(R.string.term_video) else null,
        )

    is QuotedMessageContent.Voice -> {
      val voiceTag = stringResource(R.string.home_topic_message_snippet_voice_type_note)
      val durationText = content.duration.toAppMessageTimeFormatOrDefault()
      // 拆成 Row，避免超长发送者昵称把后面的 "[语音] 0:15" 截断消失
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        SenderPrefixText(
            sender = sender,
            style = senderTextStyle,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = "$voiceTag $durationText",
            style = baseTextStyle,
            maxLines = 1,
        )
      }
    }

    is QuotedMessageContent.Audio -> {
      val audioTag = stringResource(R.string.home_topic_message_snippet_Audio_type_note)
      val durationText = content.duration.toAppMessageTimeFormatOrDefault()
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        SenderPrefixText(
            sender = sender,
            style = senderTextStyle,
            modifier = Modifier.widthIn(max = 120.dp),
        )
        Text(
            text = audioTag,
            style = baseTextStyle,
            maxLines = 1,
        )
        // 用 weight(1f, fill = false) 只截断超长文件名，保证后面的时长永远完整可见
        Text(
            text =
                content.displayFilename.toTextString(
                    MessageType.Audio,
                    mimeType = null,
                    resources = resources,
                ),
            style = baseTextStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = durationText,
            style = baseTextStyle,
            maxLines = 1,
        )
      }
    }

    is QuotedMessageContent.GenericFile -> {
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        SenderPrefixText(
            sender = sender,
            style = senderTextStyle,
            modifier = Modifier.widthIn(max = 120.dp),
        )
        Icon(
            painter = painterResource(content.mimeType.mimeTypeToIconResId()),
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text =
                content.displayFilename.toTextString(
                    MessageType.GenericFile,
                    mimeType = content.mimeType,
                    resources = resources,
                ),
            style = baseTextStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
      }
    }
  }
}

@Composable
private fun QuoteMediaRow(
    messageId: MessageId,
    sender: QuotedMessageSenderUiModel,
    senderTextStyle: TextStyle,
    baseTextStyle: TextStyle,
    thumbnailPath: AppUniformPathModel?,
    isVideo: Boolean,
    mediaThumbnailSize: Dp = 40.dp,
    mediaLabel: String? = null,
) {
  Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    SenderPrefixText(
        sender = sender,
        style = senderTextStyle,
        modifier = Modifier.weight(1f, fill = false),
    )
    val cacheKey = remember(messageId) { toCoilThumbnailCacheKey(messageId) }
    QuoteMediaThumbnail(
        cacheKey = cacheKey,
        thumbnailPath = thumbnailPath,
        isVideo = isVideo,
        size = mediaThumbnailSize,
    )
    if (!mediaLabel.isNullOrBlank()) {
      Text(
          text = mediaLabel,
          style = baseTextStyle,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SenderPrefixText(
    sender: QuotedMessageSenderUiModel,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
  if (sender is QuotedMessageSenderUiModel.Other) {
    // 末尾不加空格，间距统一由外层 Row 的 spacedBy(4.dp) 控制
    Text(
        text = "${sender.toTextString(resources = LocalResources.current)}:",
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
  }
}
