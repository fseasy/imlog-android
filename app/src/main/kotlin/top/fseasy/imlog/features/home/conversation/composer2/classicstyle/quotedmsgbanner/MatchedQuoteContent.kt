package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.quotedmsgbanner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageSenderUiModel
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormat
import top.fseasy.imlog.ui.util.mimeTypeToIconResId

@Composable
internal fun MatchedQuoteContent(
    messageId: MessageId,
    sender: QuotedMessageSenderUiModel,
    content: QuotedMessageContent,
) {
  val colorScheme = MaterialTheme.colorScheme
  val baseTextStyle = MaterialTheme.typography.bodySmall.copy(color = colorScheme.onSurfaceVariant)
  val senderColor = colorScheme.primary

  when (content) {
    is QuotedMessageContent.Text -> {
      // 把换行符折叠成空格，防止带有空行的多段文字把预览栏撑空
      val singleLineText = remember(content.text) { content.text.replace('\n', ' ').trim() }
      Text(
          text =
              buildAnnotatedString {
                if (sender is QuotedMessageSenderUiModel.OtherFounded) {
                  withStyle(SpanStyle(color = senderColor, fontWeight = FontWeight.SemiBold)) {
                    append("${sender.name}: ")
                  }
                }
                append(singleLineText)
              },
          style = baseTextStyle,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
      )
    }

    is QuotedMessageContent.Image -> {
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        SenderPrefixText(sender = sender)
        val cacheKey = toCoilThumbnailCacheKey(messageId)

        QuoteMediaThumbnail(
            cacheKey = cacheKey,
            thumbnailPath = content.thumbnailPath,
            isVideo = false,
        )
      }
    }

    is QuotedMessageContent.Video -> {
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        SenderPrefixText(sender = sender)
        val cacheKey = toCoilThumbnailCacheKey(messageId)

        QuoteMediaThumbnail(
            cacheKey = cacheKey,
            thumbnailPath = content.thumbnailPath,
            isVideo = true,
        )
      }
    }

    is QuotedMessageContent.Voice -> {
      val voiceTag = stringResource(R.string.home_topic_message_snippet_voice_type_note)
      val durationText = content.duration.toAppMessageTimeFormat()
      Text(
          text =
              buildAnnotatedString {
                if (sender is QuotedMessageSenderUiModel.OtherFounded) {
                  withStyle(SpanStyle(color = senderColor, fontWeight = FontWeight.SemiBold)) {
                    append("${sender.name}: ")
                  }
                }
                append("$voiceTag $durationText")
              },
          style = baseTextStyle,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }

    is QuotedMessageContent.Audio -> {
      val audioTag = stringResource(R.string.home_topic_message_snippet_Audio_type_note)
      val durationText = content.duration.toAppMessageTimeFormat()
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        SenderPrefixText(sender = sender)
        Text(
            text = audioTag,
            style = baseTextStyle,
            maxLines = 1,
        )
        // 用 weight(1f, fill = false) 只截断超长文件名，保证后面的时长永远完整可见
        Text(
            text = content.displayFilename,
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
          horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        SenderPrefixText(sender = sender)
        Icon(
            painter = painterResource(mimeTypeToIconResId(content.mimeType)),
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = content.displayFilename,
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
private fun SenderPrefixText(sender: QuotedMessageSenderUiModel) {
  if (sender is QuotedMessageSenderUiModel.OtherFounded) {
    Text(
        text = "${sender.name}: ",
        style =
            MaterialTheme.typography.bodySmall.copy(
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
  }
}
