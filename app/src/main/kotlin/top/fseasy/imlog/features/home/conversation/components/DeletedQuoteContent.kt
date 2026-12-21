package top.fseasy.imlog.features.home.conversation.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.toTextString

@Composable
internal fun DeletedQuoteContent(
    textStyle: TextStyle =
        MaterialTheme.typography.bodySmall.copy(
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
) {
  Text(
      text = QuotedMessageUiModel.Deleted.toTextString(LocalResources.current),
      style = textStyle,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
  )
}
