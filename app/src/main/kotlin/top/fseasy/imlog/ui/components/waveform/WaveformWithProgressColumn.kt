package top.fseasy.imlog.ui.components.waveform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Duration
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.ui.components.LiveDurationText
import top.fseasy.imlog.ui.components.StaticDurationText

/** Used for Audio/Voice bubble */
@Composable
fun WaveformWithProgressColumn(
    waveform: Waveform?,
    totalDuration: Duration?,
    playPositionProvider: () -> Duration,
    onSeek: (Float) -> Unit,
    tintColor: Color,
    modifier: Modifier = Modifier,
) {
  // 1. 延迟读取：不在 Composable 函数体里读 .value，只在绘制时由 lambda 内部读取
  val progressProvider =
      rememberProgressProvider(
          progressProvider = playPositionProvider,
          totalDuration = totalDuration,
      )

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
      val durationStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
      val durationColor = tintColor.copy(alpha = 0.7f)
      LiveDurationText(
          durationProvider = playPositionProvider,
          style = durationStyle,
          color = durationColor,
      )

      // Right: Total voice duration
      StaticDurationText(
          totalDuration,
          style = durationStyle,
          color = durationColor,
      )
    }
  }
}
