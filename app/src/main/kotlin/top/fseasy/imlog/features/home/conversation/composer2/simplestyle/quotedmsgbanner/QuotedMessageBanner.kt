package top.fseasy.imlog.features.home.conversation.composer2.simplestyle.quotedmsgbanner

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.LoadedDisplayName
import top.fseasy.imlog.domain.model.message.LoadedUsername
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.features.home.conversation.components.DeletedQuoteContent
import top.fseasy.imlog.features.home.conversation.components.MatchedQuoteContent
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.dropShadow
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageSenderUiModel
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel
import top.fseasy.imlog.ui.theme.ImlogTheme
import kotlin.time.Duration.Companion.seconds

@Composable
fun QuotedMessageBanner(
    quotedMessage: QuotedMessageUiModel,
    onDismiss: () -> Unit,
    onQuotedMessageClick: (MessageId) -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    border: BorderStroke? = null,
    showShadow: Boolean = false,
    outerPadding: PaddingValues =
        PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 2.dp),
) {
  val colorScheme = MaterialTheme.colorScheme
  val matchedMessage = quotedMessage as? QuotedMessageUiModel.Matched
  val isDark = isSystemInDarkTheme()

  Surface(
      modifier =
          modifier
              .fillMaxWidth()
              .padding(outerPadding)
              .then(
                  if (showShadow) {
                    Modifier.dropShadow(
                        shape = shape,
                        blur = 10.dp,
                        offsetY = 3.dp,
                        color = Color.Black.copy(alpha = if (isDark) 0.25f else 0.08f),
                    )
                  } else {
                    Modifier
                  },
              ),
      shape = shape,
      color = containerColor,
      border = border,
  ) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .then(
                    if (matchedMessage != null) {
                      Modifier.clickable { onQuotedMessageClick(matchedMessage.messageId) }
                    } else {
                      Modifier
                    },
                ),
    ) {
      Row(
          modifier =
              Modifier.fillMaxWidth()
                  .heightIn(min = 48.dp) // 保证单行引用也有饱满呼吸感
                  .height(IntrinsicSize.Min)
                  .padding(start = 12.dp, top = 11.dp, bottom = 11.dp, end = 38.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
            modifier =
                Modifier.width(3.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colorScheme.primary),
        )

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
          when (quotedMessage) {
            QuotedMessageUiModel.Deleted -> DeletedQuoteContent()
            is QuotedMessageUiModel.Matched ->
                MatchedQuoteContent(
                    messageId = quotedMessage.messageId,
                    sender = quotedMessage.sender,
                    content = quotedMessage.content,
                )
          }
        }
      }

      // 垂直居中对齐，单行卡片时更平衡
      Box(
          modifier =
              Modifier.align(Alignment.CenterEnd)
                  .padding(end = 4.dp)
                  .size(32.dp)
                  .clip(CircleShape)
                  .clickable(onClick = onDismiss),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.term_close),
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@Preview(name = "QuotedBanner - Light", showBackground = true)
@Preview(
    name = "QuotedBanner - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun QuotedMessageBannerPreview() {
  ImlogTheme {
    Surface {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QuotedMessageBanner(
            quotedMessage =
                QuotedMessageUiModel.Matched(
                    messageId = MessageId.random(),
                    sender = QuotedMessageSenderUiModel.Other(LoadedUsername.Deleted),
                    content =
                        QuotedMessageContent.Text(
                            "这是一段很长很长的被引用文本，用来测试两行截断以及右上角关闭按钮不会发生遮挡的情况。",
                        ),
                ),
            onDismiss = {},
            onQuotedMessageClick = {},
        )
        QuotedMessageBanner(
            quotedMessage =
                QuotedMessageUiModel.Matched(
                    messageId = MessageId.random(),
                    sender = QuotedMessageSenderUiModel.Own,
                    content = QuotedMessageContent.Voice(duration = 15.seconds),
                ),
            onDismiss = {},
            onQuotedMessageClick = {},
        )
        QuotedMessageBanner(
            quotedMessage =
                QuotedMessageUiModel.Matched(
                    messageId = MessageId.random(),
                    sender = QuotedMessageSenderUiModel.Other(LoadedUsername.Found("Jim")),
                    content =
                        QuotedMessageContent.Audio(
                            displayFilename =
                                LoadedDisplayName.Valid(
                                    "2026_12_05_very_long_meeting_recording_final.m4a",
                                ),
                            duration = 128.seconds,
                        ),
                ),
            onDismiss = {},
            onQuotedMessageClick = {},
        )
        QuotedMessageBanner(
            quotedMessage = QuotedMessageUiModel.Deleted,
            onDismiss = {},
            onQuotedMessageClick = {},
        )
      }
    }
  }
}
