package top.fseasy.imlog.ui.components.waveform

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.domain.media.audio.Waveform

/**
 * 显示历史波形，最新的波形显示在最右边。按恒定频率刷新——读取 pulseProvider
 *
 * @param stepIntervalMs best align with [pulseProvider] frequent.
 */
@Composable
fun LiveRecordingWaveform(
    pulseProvider: () -> Float,
    baseWaveform: Waveform?,
    barColor: Color,
    modifier: Modifier = Modifier,
    barWidth: Dp = 3.dp,
    barGap: Dp = 2.dp,
    barMinHeightRatio: Float = Waveform.SILENCE_AMPLITUDE,
    stepIntervalMs: Long = 100L,
) {
  val density = LocalDensity.current
  val barWidthPx = with(density) { barWidth.toPx() }
  val barGapPx = with(density) { barGap.toPx() }
  val totalBarSpace = barWidthPx + barGapPx

  val currentPulseProvider by rememberUpdatedState(pulseProvider)

  // 历史波形缓冲区：最多保留 200 根柱子，队尾永远是最新的声音
  val maxCapacity = 200
  val historyBars =
      remember(baseWaveform) {
        ArrayDeque<Float>(maxCapacity).apply {
          if (baseWaveform != null && !baseWaveform.isEmpty) {
            val tailCount = minOf(baseWaveform.size, maxCapacity)
            val startIdx = baseWaveform.size - tailCount
            for (i in startIdx until baseWaveform.size) {
              addLast(baseWaveform.bars[i].coerceIn(barMinHeightRatio, 1f))
            }
          }
        }
      }

  // 这两个状态只在下面的 Canvas（绘制阶段）读取，不会引起任何组件重组
  var scrollFraction by remember { mutableFloatStateOf(0f) }
  var renderTick by remember { mutableIntStateOf(0) }

  // 固定时间步进采样 + 屏幕刷新帧同步左移
  // 即使录音时静音（pulse 不变），波形依然会随时间平滑向左滚动
  LaunchedEffect(stepIntervalMs, baseWaveform) {
    val stepNanos = stepIntervalMs * 1_000_000L
    var lastFrameNanos = withFrameNanos { it }
    var elapsedNanos = 0L

    while (true) {
      withFrameNanos { frameNanos ->
        val delta = (frameNanos - lastFrameNanos).coerceIn(0L, 100_000_000L)
        lastFrameNanos = frameNanos
        elapsedNanos += delta

        while (elapsedNanos >= stepNanos) {
          elapsedNanos -= stepNanos
          if (historyBars.size >= maxCapacity) {
            historyBars.removeFirst()
          }
          val pulse = currentPulseProvider().coerceIn(barMinHeightRatio, 1f)
          historyBars.addLast(pulse)
        }

        scrollFraction = (elapsedNanos.toFloat() / stepNanos).coerceIn(0f, 1f)
        renderTick++
      }
    }
  }

  Canvas(modifier = modifier) {
    // 读取 renderTick，仅触发 Draw 阶段重绘
    @Suppress("UNUSED_VARIABLE") val tick = renderTick
    val fraction = scrollFraction

    val canvasWidth = size.width
    val canvasHeight = size.height
    if (canvasWidth <= 0f || canvasHeight <= 0f) return@Canvas

    val usableHeight = (canvasHeight - barWidthPx).coerceAtLeast(0f)
    val maxVisibleBars = ((canvasWidth + barGapPx) / totalBarSpace).toInt() + 2

    clipRect {
      val count = minOf(historyBars.size, maxVisibleBars)
      val newestAnchorX = canvasWidth + barGapPx + barWidthPx / 2f - fraction * totalBarSpace

      for (offsetFromNewest in 0 until count) {
        val barIndex = historyBars.size - 1 - offsetFromNewest
        val x = newestAnchorX - offsetFromNewest * totalBarSpace
        if (x < -barWidthPx) break
        if (x > canvasWidth + barWidthPx) continue

        val amp = historyBars[barIndex].coerceIn(barMinHeightRatio, 1f)
        // 改用 drawRoundRect 而非 drawLine 兼容 [barMinHeightRatio] == 0 时高度为 0 的潜在问题
        val visualHeight = (usableHeight * amp + barWidthPx).coerceAtLeast(barWidthPx)
        val topY = (canvasHeight - visualHeight) / 2f
        drawRoundRect(
            color = barColor,
            topLeft = Offset(x - barWidthPx / 2f, topY),
            size = Size(barWidthPx, visualHeight),
            cornerRadius = CornerRadius(barWidthPx / 2f, barWidthPx / 2f),
        )
      }
    }
  }
}
