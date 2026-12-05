package top.fseasy.imlog.ui.components.waveform

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * 居中对称律动波形: 适合短时间录音，只显示当前的脉冲，无历史波形
 *
 * 利用中心高、两侧低的包络权重，再叠加一个极轻微的正弦相位波动——这样即使你在持续发长音（音量数值变化不大），
 *
 * 几根柱子也会像真实的音频均衡器一样有机起伏，而不是死板地齐涨齐落。
 */
@Composable
fun RecordingPulseWaveform(
    pulseProvider: () -> Float,
    color: Color,
    modifier: Modifier = Modifier,
    barCount: Int = 7, // 建议奇数，中心对齐更好看
    barWidth: Dp = 4.dp,
    barGap: Dp = 4.dp,
    minBarHeight: Dp = 4.dp,
    maxBarHeight: Dp = 24.dp,
) {
  // 1. 仅在此叶子组件内读取 pulseProvider，隔离 TopDashboard 的重组
  val rawPulse = pulseProvider().coerceIn(0f, 1f)
  // 非线性拉伸：让轻声说话时也有明显反馈
  val boostedPulse = if (rawPulse < 0.02f) 0f else rawPulse.pow(0.6f)

  // 2. 用 100ms 动画桥接刷新间隔，保证 60/120fps 顺滑度
  val animatedPulse by
      animateFloatAsState(
          targetValue = boostedPulse,
          animationSpec = tween(durationMillis = 100, easing = LinearEasing),
          label = "VoicePulse",
      )

  // 3. 轻微相位动画：说话音量稳定时也让各柱子有自然的呼吸错落感
  val infiniteTransition = rememberInfiniteTransition(label = "WavePhaseTransition")
  val phase by
      infiniteTransition.animateFloat(
          initialValue = 0f,
          targetValue = (2f * PI).toFloat(),
          animationSpec =
              infiniteRepeatable(
                  animation = tween(durationMillis = 1000, easing = LinearEasing),
                  repeatMode = RepeatMode.Restart,
              ),
          label = "WavePhase",
      )

  val totalWidth = barWidth * barCount + barGap * (barCount - 1)

  Canvas(
      modifier = modifier.width(totalWidth).height(maxBarHeight),
  ) {
    val barWidthPx = barWidth.toPx()
    val barGapPx = barGap.toPx()
    val minHPx = minBarHeight.toPx()
    val maxHPx = maxBarHeight.toPx()
    val centerIndex = (barCount - 1) / 2f
    val cornerRadius = CornerRadius(barWidthPx / 2f, barWidthPx / 2f)

    for (i in 0 until barCount) {
      // 距离中心越远，基础权重越低（中心 1.0，最外侧约 0.45）
      val distRatio = if (centerIndex == 0f) 0f else abs(i - centerIndex) / centerIndex
      val envelope = 1f - distRatio * 0.55f

      // 柱子间的错峰波动 (0.68 ~ 1.0)
      val wave = 0.84f + 0.16f * sin(phase + i * 1.1f)

      val barStrength = (animatedPulse * envelope * wave).coerceIn(0f, 1f)
      val barH = minHPx + (maxHPx - minHPx) * barStrength

      val x = i * (barWidthPx + barGapPx)
      val y = (size.height - barH) / 2f

      drawRoundRect(
          color = color.copy(alpha = 0.45f + 0.5f * barStrength), // 音量越大越亮
          topLeft = Offset(x, y),
          size = Size(barWidthPx, barH),
          cornerRadius = cornerRadius,
      )
    }
  }
}
