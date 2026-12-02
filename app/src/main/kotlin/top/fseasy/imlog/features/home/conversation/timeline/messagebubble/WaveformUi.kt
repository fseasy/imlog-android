package top.fseasy.imlog.features.home.conversation.timeline.messagebubble

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Duration
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormat

/**
 * @param progressProvider Function that provides current progress in [0, 1]
 * @param waveform Domain-level waveform model
 * @param stretchToFit If true, stretches waveform across full width; otherwise adapts between min
 *   and max count based on waveform bar size
 * @param barMinHeightRatio Minimum height ratio for silent/zero amplitudes
 */
@Composable
fun WaveformSlider(
    progressProvider: () -> Float,
    waveform: Waveform,
    tintColor: Color,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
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

  Spacer(
      modifier =
          modifier
              .pointerInput(stretchToFit, barWidthPx, barGapPx) {
                awaitEachGesture {
                  val down = awaitFirstDown(requireUnconsumed = false)
                  val canvasWidth = size.width.toFloat()
                  // 为什么这里用  currentWaveform.size
                  // 1. 在 Compose 里，pointerInput(key1, key2, ...) 内部启动的是一个持续监听触摸事件的协程（里面有
                  // awaitEachGesture 循环）。只要传给 pointerInput 的任意一个 key 变了，Compose
                  // 就会立刻取消正在运行的协程并重新启动一个。
                  // 2. 如果直接用 waveform.size（需要把它放进 key 里）, 那么 waveform 一变（如动态添加中），那么事件就被取消了，触摸行为失效
                  // 3. currentWaveform 是 rememberUpdatedState 创建一个引用永远不变的 State 容器，
                  //    1. 自身不变，不引起协程取消
                  //    2. 并在每次重组时把最新的 waveform 塞进这个容器里, 使其能直接访问
                  val targetCount =
                      calculateTargetBarCount(
                          canvasWidth = canvasWidth,
                          barWidthPx = barWidthPx,
                          barGapPx = barGapPx,
                          waveformSize = currentWaveform.size,
                          stretchToFit = stretchToFit,
                      )
                  val effectiveWidth =
                      (targetCount * totalBarSpace - barGapPx).coerceAtLeast(barWidthPx)

                  // 点击即触发 Seek
                  val initialProgress = (down.position.x / effectiveWidth).coerceIn(0f, 1f)
                  currentOnSeek(initialProgress)
                  down.consume()

                  // 持续拖拽（Drag）实时 Seek
                  while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break

                    val dragProgress = (change.position.x / effectiveWidth).coerceIn(0f, 1f)
                    currentOnSeek(dragProgress)
                    change.consume()
                  }
                }
              }
              .drawWithCache {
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
                        waveformSize = waveform.size,
                        stretchToFit = stretchToFit,
                    )
                // 仅在尺寸或 waveform 变化时重采样一次
                val resampledBars = waveform.resample(targetCount)
                val usableHeight = (canvasHeight - barWidthPx).coerceAtLeast(0f)

                onDrawBehind {
                  // 【内层：实际绘制阶段】
                  // 播放进度每帧刷新时，只重跑这里
                  val currentProgress = progressProvider().coerceIn(0f, 1f)
                  val activeThreshold = currentProgress * targetCount

                  for (index in 0 until targetCount) {
                    val finalAmp = resampledBars[index].coerceIn(barMinHeightRatio, 1f)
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
      // 2. 隔离重组作用域：仅在格式化字符串实际改变时（每秒一次）重组这一颗 Text
      PlaybackPositionText(
          playPositionProvider,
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

@Composable
private fun PlaybackPositionText(
    playPositionProvider: () -> Duration,
    color: Color,
    modifier: Modifier = Modifier,
) {
  val formattedPosition by
      remember(playPositionProvider) {
        derivedStateOf {
          val position = playPositionProvider()
          position.toAppMessageTimeFormat()
        }
      }

  Text(
      text = formattedPosition,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
      color = color,
      modifier = modifier,
  )
}
