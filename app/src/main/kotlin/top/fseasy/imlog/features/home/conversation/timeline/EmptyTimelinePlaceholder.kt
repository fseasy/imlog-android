package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineDefaults
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineTypography

private const val EMPTY_INSET_X_DP = 32
private const val EMPTY_INSET_Y_DP = 24
private const val EMPTY_TAP_PADDING_DP = 12
private const val EMPTY_GAP_DP = 10
private const val EMPTY_ICON_BOX_DP = 52
private const val EMPTY_ICON_ALPHA = 0.08f
private const val EMPTY_ICON_SIZE_DP = 22

@Composable
fun EmptyTimelinePlaceholder(
    modifier: Modifier = Modifier,
    onStartWriting: (() -> Unit)? = null, // 可选：点击引导直接聚焦底部输入框
) {
  val colors = MaterialTheme.colorScheme
  Column(
      modifier =
          modifier
              .padding(horizontal = EMPTY_INSET_X_DP.dp, vertical = EMPTY_INSET_Y_DP.dp)
              .then(
                  if (onStartWriting == null) Modifier
                  else
                      Modifier.clip(RoundedCornerShape(TimelineDefaults.CARD_CORNER_DP.dp))
                          .clickable(onClick = onStartWriting)
                          .padding(EMPTY_TAP_PADDING_DP.dp),
              ),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(EMPTY_GAP_DP.dp),
  ) {
    Box(
        modifier =
            Modifier.size(EMPTY_ICON_BOX_DP.dp)
                .background(colors.primary.copy(alpha = EMPTY_ICON_ALPHA), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          Icons.Default.Edit,
          contentDescription = null,
          tint = colors.primary,
          modifier = Modifier.size(EMPTY_ICON_SIZE_DP.dp),
      )
    }
    Text(
        text = stringResource(R.string.topic_log_empty_text),
        style = TimelineTypography.Supporting,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
  }
}
