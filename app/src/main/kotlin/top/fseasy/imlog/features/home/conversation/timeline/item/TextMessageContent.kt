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

/** 正文和人工备注共用预览。旧调用方未提供阅读入口时，仍完整展示，避免截断后无法打开。 */
@Composable
fun TextMessageContent(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = TimelineTypography.Body,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onReadMore: (() -> Unit)? = null,
) {
  val display = remember(text) { text.withoutEdgeBlankLines() }
  if (display.isEmpty()) return
  if (onReadMore == null || display.length <= FOLD_AFTER_LINES) {
    Text(text = display, modifier = modifier, style = style, color = color)
    return
  }

  // 直接按当前可用宽度判定，包含他人消息的 inset、系统字体缩放和横竖屏变化。
  // 不在 onTextLayout 里写状态，避免 10 行与 8 行之间的二次跳动。
  val resolvedStyle = LocalTextStyle.current.merge(style)
  val measurer = rememberTextMeasurer(cacheSize = 1)
  BoxWithConstraints(modifier = modifier) {
    val available = Constraints(maxWidth = constraints.maxWidth)
    val preview =
        timelinePreview(display) { sample ->
          measurer
              .measure(
                  text = sample,
                  style = resolvedStyle,
                  constraints = available,
                  maxLines = FOLD_AFTER_LINES,
                  overflow = TextOverflow.Clip,
              )
              .didOverflowHeight
        }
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

// 旧版气泡测量的兼容入口，不限制 Timeline 的实际排版宽度。
const val BUBBLE_MAX_WIDTH_IN_DP = 320
val TextMessageTypograph
  @Composable get() = TimelineTypography.Body
