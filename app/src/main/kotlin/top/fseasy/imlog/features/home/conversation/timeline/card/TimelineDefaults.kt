package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.ui.commonmain.util.secondsToAppMessageTimeFormat
import kotlin.math.ln
import kotlin.time.Duration

object TimelineDefaults {
  val HorizontalStartPadding = 16.dp
  val HorizontalEndPadding = 8.dp

  val RightActionGutterWidth = 36.dp
  val RightActionGutterHeight = 24.dp

  val InternalBlockSpacing = 8.dp
  val SameGroupMessageSpacing = 8.dp

  val MediaCornerRadius = 14.dp
  val QuoteBarWidth = 2.5.dp
  val QuoteMediaThumbnailSize = 32.dp

  val PlayablePillHeight = 40.dp
  val PlayablePillCornerRadius = 20.dp
  val PlayablePillMinWidth = 140.dp
  val PlayablePillMaxWidth = 264.dp
  val GenericFileMaxWidth = 280.dp

  const val TEXT_LINE_MEASURE_MAX_WIDTH_DP = 320

  val BodyTextStyle
    @Composable
    get() =
        MaterialTheme.typography.bodyLarge.copy(
            fontSize = 16.sp,
            lineHeight = 24.sp,
        )

  val CaptionTextStyle
    @Composable
    get() =
        MaterialTheme.typography.bodyMedium.copy(
            fontSize = 15.sp,
            lineHeight = 22.sp,
        )

  val AudioFilenameTextStyle
    @Composable
    get() =
        MaterialTheme.typography.bodySmall.copy(
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )

  val AsrPreviewTextStyle
    @Composable
    get() =
        MaterialTheme.typography.bodySmall.copy(
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
}

const val BUBBLE_MAX_WIDTH_IN_DP = TimelineDefaults.TEXT_LINE_MEASURE_MAX_WIDTH_DP
const val BUBBLE_MEDIA_INNER_CORNER_DP = 14
val TextMessageTypograph
  @Composable get() = TimelineDefaults.BodyTextStyle

private const val VOICE_SECOND_UNIT = "s"

fun Duration?.toCompactVoiceDurationLabel(): String {
  if (this == null) return "--"
  if (inWholeMilliseconds < 1_000L) return "<1$VOICE_SECOND_UNIT"
  val totalSeconds = inWholeSeconds
  return if (totalSeconds < 60L) {
    "$totalSeconds$VOICE_SECOND_UNIT"
  } else {
    totalSeconds.secondsToAppMessageTimeFormat()
  }
}

fun calculatePlayablePillWidth(duration: Duration?): Dp {
  val secs = (duration?.inWholeSeconds ?: 1L).coerceAtLeast(1L)
  val ratio = (ln(secs.toDouble() + 1.0) / ln(46.0)).toFloat().coerceIn(0f, 1f)
  val minDp = TimelineDefaults.PlayablePillMinWidth.value
  val maxDp = TimelineDefaults.PlayablePillMaxWidth.value
  return (minDp + (maxDp - minDp) * ratio).dp
}
