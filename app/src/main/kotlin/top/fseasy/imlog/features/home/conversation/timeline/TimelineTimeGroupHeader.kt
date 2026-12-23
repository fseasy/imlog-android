package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineDefaults
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineTypography
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter
import kotlin.time.Instant

private const val HEADER_LABEL_GAP_DP = 8
private const val TIME_ALPHA = 0.84f

@Composable
fun TimelineTimeGroupHeader(timestampMs: Long, showDate: Boolean, modifier: Modifier = Modifier) {
  val formatter = LocalImTimeFormatter.current
  val instant = Instant.fromEpochMilliseconds(timestampMs)
  val color = MaterialTheme.colorScheme.onSurfaceVariant
  Row(
      modifier = modifier.fillMaxWidth().padding(horizontal = TimelineDefaults.PAGE_INSET_DP.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(HEADER_LABEL_GAP_DP.dp),
  ) {
    if (showDate) {
      Text(text = formatter.formatImDay(instant), style = TimelineTypography.Meta, color = color)
    }
    Text(
        text = formatter.formatMessageTime(instant),
        style = TimelineTypography.Time,
        color = color.copy(alpha = TIME_ALPHA),
    )
  }
}
