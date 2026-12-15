package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

@Composable
fun TextMessageContent(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
  Text(
      text = text,
      modifier = modifier,
      style = TextMessageTypograph,
      color = color,
  )
}
