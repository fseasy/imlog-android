package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.quotedmsgbanner

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow

@Composable
internal fun DeletedQuoteContent() {
  Text(
    text = "Original message deleted", // 可替换为你们的“原消息已删除”字符串资源
    style =
      MaterialTheme.typography.bodySmall.copy(
        fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      ),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}