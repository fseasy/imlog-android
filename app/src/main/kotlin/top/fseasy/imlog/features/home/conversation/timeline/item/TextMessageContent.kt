package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R

private const val FOLD_AFTER_LINES = 10
private const val PREVIEW_LINES = 8
private const val CAPTION_LINES = 3

@Composable
fun TextMessageContent(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = TimelineTypography.Body,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onReadMore: () -> Unit,
) {
  val display = remember(text) { text.withoutEdgeBlankLines() }
  if (display.isEmpty()) return
  if (display.length <= FOLD_AFTER_LINES) {
    Text(text = display, modifier = modifier, style = style, color = color)
    return
  }

  MeasuredPreview(display, style, FOLD_AFTER_LINES, modifier) { preview, resolvedStyle ->
    Column(verticalArrangement = Arrangement.spacedBy(TimelineDefaults.RELATED_TEXT_GAP_DP.dp)) {
      Text(
          text = preview.text,
          style = resolvedStyle,
          color = color,
          maxLines = if (preview.folded) PREVIEW_LINES else Int.MAX_VALUE,
          overflow = if (preview.folded) TextOverflow.Ellipsis else TextOverflow.Clip,
      )
      if (preview.folded) {
        val accent = MaterialTheme.colorScheme.primary
        Row(
            modifier =
                Modifier.clip(RoundedCornerShape(TimelineDefaults.ACTION_CORNER_DP.dp))
                    .clickable(role = Role.Button, onClick = onReadMore),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TimelineDefaults.CHEVRON_GAP_DP.dp),
        ) {
          Text(
              stringResource(R.string.timeline_read_more),
              style = TimelineTypography.Emphasis,
              color = accent,
          )
          TimelineChevron(color = accent)
        }
      }
    }
  }
}

@Composable
internal fun TimelineCaption(text: String, onReadMore: () -> Unit) {
  MeasuredPreview(text, TimelineTypography.Caption, CAPTION_LINES) { preview, style ->
    Text(
        text = preview.text,
        style = style,
        maxLines = CAPTION_LINES,
        overflow = TextOverflow.Ellipsis,
        modifier = if (preview.folded) {
          Modifier.clickable(
              role = Role.Button,
              onClickLabel = stringResource(R.string.read_full_caption),
              onClick = onReadMore,
          )
        } else Modifier,
    )
  }
}

@Composable
private fun MeasuredPreview(
    text: String,
    style: TextStyle,
    lineLimit: Int,
    modifier: Modifier = Modifier,
    content: @Composable (TimelinePreview, TextStyle) -> Unit,
) {
  // 直接按当前可用宽度判定，包含他人消息的 inset、系统字体缩放和横竖屏变化。
  // 不在 onTextLayout 里写状态，避免 首次显示时卡片高度跳动。
  val resolvedStyle = LocalTextStyle.current.merge(style)
  val measurer = rememberTextMeasurer(cacheSize = 1)
  BoxWithConstraints(modifier = modifier) {
    val available = Constraints(maxWidth = constraints.maxWidth)
    val preview =
        timelinePreview(text) { sample ->
          measurer
              .measure(
                  text = sample,
                  style = resolvedStyle,
                  constraints = available,
                  maxLines = lineLimit,
                  overflow = TextOverflow.Clip,
              )
              .didOverflowHeight
        }
    content(preview, resolvedStyle)
  }
}
