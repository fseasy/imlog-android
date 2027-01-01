package top.fseasy.imlog.ui.components.waveform

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import top.fseasy.imlog.domain.port.audio.Waveform

/**
 * @param progressProvider Function that provides current progress in [0, 1]
 * @param waveform Domain-level waveform model. If null, will render a lowest and shortest flat
 *   waveform
 * @param stretchToFit If true, stretches waveform across full width; otherwise adapts between min
 *   and max count based on waveform bar size
 * @param barMinHeightRatio Minimum height ratio for silent/zero amplitudes
 */
@Composable
fun WaveformSlider(
    progressProvider: () -> Float,
    waveform: Waveform?,
    tintColor: Color,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    gestureKey: Any? = Unit,
    stretchToFit: Boolean = false,
    barWidth: Dp = 3.dp,
    barGap: Dp = 2.dp,
    barMinHeightRatio: Float = Waveform.SILENCE_AMPLITUDE,
) {
  val density = LocalDensity.current
  val barWidthPx = with(density) { barWidth.toPx() }
  val barGapPx = with(density) { barGap.toPx() }
  val totalBarSpace = barWidthPx + barGapPx
  val inactiveColor = tintColor.copy(alpha = 0.3f)

  val currentOnSeek by rememberUpdatedState(onSeek)
  val currentWaveform by rememberUpdatedState(waveform)

  var preview by remember(gestureKey, interactive) { mutableStateOf<Float?>(null) }
  val gestureModifier =
      if (interactive) {
        Modifier.pointerInput(gestureKey, stretchToFit, barWidthPx, barGapPx) {
          awaitEachGesture {
            val down = awaitFirstDown()
            val canvasWidth = size.width.toFloat()
            val bounds = Rect(0f, 0f, canvasWidth, size.height.toFloat())
            if (down.position !in bounds) return@awaitEachGesture
            val targetCount =
                calculateTargetBarCount(
                    canvasWidth = canvasWidth,
                    barWidthPx = barWidthPx,
                    barGapPx = barGapPx,
                    waveformSize = currentWaveform?.size ?: 0,
                    stretchToFit = stretchToFit,
                )
            val effectiveWidth = (targetCount * totalBarSpace - barGapPx).coerceAtLeast(barWidthPx)

            var dragging = false
            try {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                if (!dragging && delta.getDistance() > viewConfiguration.touchSlop) {
                  if (abs(delta.y) >= abs(delta.x)) break
                  dragging = true
                }
                val ratio = (change.position.x / effectiveWidth).coerceIn(0f, 1f)
                if (!change.pressed) {
                  if (dragging || change.position in bounds) {
                    change.consume()
                    currentOnSeek(ratio)
                  }
                  break
                }
                if (dragging) {
                  change.consume()
                  preview = ratio
                } else if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) {
                  break
                }
              }
            } finally {
              preview = null
            }
          }
        }
      } else Modifier

  Spacer(
      modifier =
          modifier.then(gestureModifier).drawWithCache {
            // 【外层：缓存构建阶段】
            // 只有“尺寸变化”或“参数变化引发重组”时才执行
            val canvasWidth = size.width
            val canvasHeight = size.height
            // 为什么这里直接用 waveform.size?
            // 因为这里就是要随 waveform 改变时重绘！
            val targetCount =
                calculateTargetBarCount(
                    canvasWidth = canvasWidth,
                    barWidthPx = barWidthPx,
                    barGapPx = barGapPx,
                    waveformSize = waveform?.size ?: 0,
                    stretchToFit = stretchToFit,
                )
            // 仅在尺寸或 waveform 变化时重采样一次
            val resampledBars = waveform?.resample(targetCount)
            val usableHeight = (canvasHeight - barWidthPx).coerceAtLeast(0f)

            onDrawBehind {
              // 【内层：实际绘制阶段】
              // 播放进度每帧刷新时，只重跑这里
              val currentProgress = preview ?: progressProvider().coerceIn(0f, 1f)
              val activeThreshold = currentProgress * targetCount

              for (index in 0 until targetCount) {
                val rawAmp = resampledBars?.getOrNull(index) ?: 0f
                val finalAmp = rawAmp.coerceIn(barMinHeightRatio, 1f)
                val barHeight = usableHeight * finalAmp
                val startY = (canvasHeight - barHeight) / 2f
                val endY = startY + barHeight
                val x = index * totalBarSpace + barWidthPx / 2f

                val isPlayed = index < activeThreshold

                drawLine(
                    color = if (isPlayed) tintColor else inactiveColor,
                    start = Offset(x, startY),
                    end = Offset(x, endY),
                    strokeWidth = barWidthPx,
                    cap = StrokeCap.Round,
                )
              }
            }
          },
  )
}

private fun calculateTargetBarCount(
    canvasWidth: Float,
    barWidthPx: Float,
    barGapPx: Float,
    waveformSize: Int,
    stretchToFit: Boolean,
): Int {
  val totalBarSpace = barWidthPx + barGapPx
  if (canvasWidth <= 0f || totalBarSpace <= 0f) return 1

  // N 根柱子实际占宽 = N * barWidthPx + (N - 1) * barGapPx = N * totalBarSpace - barGapPx
  val maxCount = ((canvasWidth + barGapPx) / totalBarSpace).toInt().coerceAtLeast(1)
  val minCount = (maxCount / 2).coerceAtLeast(1)
  return if (stretchToFit) {
    maxCount
  } else {
    if (waveformSize == 0) minCount else waveformSize.coerceIn(minCount, maxCount)
  }
}
