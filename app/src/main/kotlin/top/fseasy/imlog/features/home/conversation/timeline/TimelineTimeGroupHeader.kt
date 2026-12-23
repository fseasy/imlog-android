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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.features.home.conversation.timeline.card.TimelineDefaults
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter
import kotlin.time.Instant

@Composable
fun TimelineTimeGroupHeader(
    timestampMs: Long,
    showDate: Boolean,
    modifier: Modifier = Modifier,
) {
  val timeFormatter = LocalImTimeFormatter.current
  val instant = Instant.fromEpochMilliseconds(timestampMs)
  val dayText = if (showDate) timeFormatter.formatImDay(instant) else null
  val timeText = timeFormatter.formatMessageTime(instant)

  Row(
      modifier =
          modifier.fillMaxWidth().padding(horizontal = TimelineDefaults.HorizontalStartPadding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (dayText != null) {
      Text(
          text = dayText,
          style =
              MaterialTheme.typography.labelMedium.copy(
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Medium,
              ),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Text(
        text = timeText,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
    )
  }
}
