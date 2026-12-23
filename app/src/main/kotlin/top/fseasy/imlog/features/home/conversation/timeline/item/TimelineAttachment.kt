package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal const val ATTACHMENT_MAX_WIDTH_DP = 280
private const val ATTACHMENT_LINE_GAP_DP = 2
private const val CHEVRON_WIDTH_DP = 6
private const val CHEVRON_HEIGHT_DP = 10
private const val CHEVRON_STROKE_DP = 1.4f
private const val MAX_EXTENSION_LENGTH = 8

/** 附件共用外框。播放/详情的点击由子项处理，普通文件的点击由消息行处理。 */
@Composable
internal fun AttachmentRow(
    minHeight: Dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    radius: Dp = TimelineDefaults.CARD_CORNER_DP.dp,
    content: @Composable RowScope.() -> Unit,
) {
  Row(
      modifier =
          modifier
              .widthIn(max = ATTACHMENT_MAX_WIDTH_DP.dp)
              .heightIn(min = minHeight)
              .clip(RoundedCornerShape(radius))
              .background(color),
      verticalAlignment = Alignment.CenterVertically,
      content = content,
  )
}

@Composable
internal fun AttachmentLabel(
    filename: String,
    modifier: Modifier = Modifier,
    secondary: @Composable ColumnScope.() -> Unit,
) {
  Column(
      modifier = modifier,
      verticalArrangement = Arrangement.spacedBy(ATTACHMENT_LINE_GAP_DP.dp),
  ) {
    AttachmentFilename(filename)
    secondary()
  }
}

// 先为常见扩展名留出空间。不同平台的中间省略行为不一致，读屏仍朗读原名。
@Composable
private fun AttachmentFilename(filename: String) {
  val (stem, extension) =
      remember(filename) {
        val dot = filename.lastIndexOf('.')
        val hasExtension =
            dot > 0 &&
                filename.length - dot - 1 in 1..MAX_EXTENSION_LENGTH &&
                filename.substring(dot + 1).all { it.isLetterOrDigit() }
        if (hasExtension) filename.substring(0, dot) to filename.substring(dot) else filename to ""
      }
  val style = TimelineTypography.Emphasis
  val color = MaterialTheme.colorScheme.onSurface
  Row(modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(filename) }) {
    Text(
        text = stem,
        modifier = Modifier.weight(1f, fill = false),
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.MiddleEllipsis,
    )
    if (extension.isNotEmpty()) {
      Text(text = extension, style = style, color = color, maxLines = 1, softWrap = false)
    }
  }
}

@Composable
internal fun TimelineChevron(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier.size(CHEVRON_WIDTH_DP.dp, CHEVRON_HEIGHT_DP.dp)) {
    val stroke = CHEVRON_STROKE_DP.dp.toPx()
    val x = if (layoutDirection == LayoutDirection.Ltr) stroke / 2 else size.width - stroke / 2
    val point = Offset(size.width - x, size.height / 2)
    drawLine(color, Offset(x, stroke / 2), point, stroke, StrokeCap.Round)
    drawLine(color, Offset(x, size.height - stroke / 2), point, stroke, StrokeCap.Round)
  }
}
