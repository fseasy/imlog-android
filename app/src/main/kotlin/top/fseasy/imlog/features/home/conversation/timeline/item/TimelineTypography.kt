package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 共享排版随当前主题取值。每个样式只基于主题生成一次 copy，不串联多个 getter。 */
internal object TimelineTypography {
  val Body
    @Composable get() = MaterialTheme.typography.bodyLarge.timeline(18, 26)

  val Caption
    @Composable get() = MaterialTheme.typography.bodyLarge.timeline(17, 24)

  val Supporting
    @Composable get() = MaterialTheme.typography.bodyMedium.timeline(15, 22)

  val Secondary
    @Composable get() = MaterialTheme.typography.bodyMedium.timeline(14, 20)

  val Emphasis
    @Composable get() = MaterialTheme.typography.bodyMedium.timeline(14, 20, FontWeight.Medium)

  val Time
    @Composable get() = MaterialTheme.typography.labelMedium.timeline(13, 18)

  val Meta
    @Composable get() = MaterialTheme.typography.labelMedium.timeline(13, 18, FontWeight.Medium)

  val Detail
    @Composable get() = MaterialTheme.typography.labelSmall.timeline(12, 16)
}

private fun TextStyle.timeline(
    sizeSp: Int,
    lineHeightSp: Int,
    weight: FontWeight = FontWeight.Normal,
): TextStyle =
    copy(
        fontSize = sizeSp.sp,
        lineHeight = lineHeightSp.sp,
        letterSpacing = 0.sp,
        fontWeight = weight,
    )
