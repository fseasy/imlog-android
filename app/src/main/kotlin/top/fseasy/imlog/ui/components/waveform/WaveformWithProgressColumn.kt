package top.fseasy.imlog.ui.components.waveform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Duration
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormat
import top.fseasy.imlog.ui.components.LiveDurationText

/** Used for Audio/Voice bubble */
@Composable
fun WaveformWithProgressColumn(
    waveform: Waveform,
    totalDuration: Duration,
    playPositionProvider: () -> Duration,
    onSeek: (Float) -> Unit,
    tintColor: Color,
    modifier: Modifier = Modifier,
) {
  // 1. 延迟读取：不在 Composable 函数体里读 .value，只在绘制时由 lambda 内部读取
  val progressProvider =
      remember(totalDuration, playPositionProvider) {
        // a provider delay the reading state
        {
          val position = playPositionProvider()
          if (totalDuration > Duration.ZERO) {
            (position.inWholeMilliseconds.toFloat() / totalDuration.inWholeMilliseconds.toFloat())
                .coerceIn(0f, 1f)
          } else {
            0f
          }
        }
      }

  Column(
      modifier = modifier,
      verticalArrangement = Arrangement.Center,
  ) {
    // Waveform Visualizer & Seek Area
    WaveformSlider(
        progressProvider = progressProvider,
        waveform = waveform,
        tintColor = tintColor,
        onSeek = onSeek,
        modifier =
            Modifier.fillMaxWidth()
                .height(32.dp), // 32.dp is ideal for chat bubbles (48dp is often too tall)
    )

    Spacer(modifier = Modifier.height(2.dp))

    // Timestamp Row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
      LiveDurationText(
          durationProvider = playPositionProvider,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
          color = tintColor.copy(alpha = 0.7f),
      )

      // Right: Total voice duration
      Text(
          text = totalDuration.toAppMessageTimeFormat(),
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
          color = tintColor.copy(alpha = 0.7f),
      )
    }
  }
}
