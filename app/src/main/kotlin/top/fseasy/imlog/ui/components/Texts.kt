package top.fseasy.imlog.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import kotlin.time.Duration
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormatOrDefault

/** 用于显示动态高频刷新的时间，如 player, recorder, counter 的时间；有效隔离高频数据，内部再使用 [derivedStateOf] 降频 */
@Composable
fun LiveDurationText(
    durationProvider: () -> Duration,
    style: TextStyle,
    color: Color = Color.Unspecified,
) {
  val formattedText by
      remember(durationProvider) {
        derivedStateOf { durationProvider().toAppMessageTimeFormatOrDefault() }
      }
  MonospaceText(text = formattedText, style = style, color = color)
}

@Composable
fun StaticDurationText(
    duration: Duration?,
    style: TextStyle,
    color: Color = Color.Unspecified,
) {
  val formattedText = duration.toAppMessageTimeFormatOrDefault()
  MonospaceText(text = formattedText, style = style, color = color)
}

/** A wrapper to force monospace text, which maybe useful for duration displaying */
@Composable
fun MonospaceText(text: String, style: TextStyle, color: Color = Color.Unspecified) =
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        style = style,
        color = color,
    )
