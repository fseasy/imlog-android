package top.fseasy.imlog.domain.media.audio

import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.DurationUnit

class Waveform(val bars: FloatArray) {
  val size: Int
    get() = bars.size

  val isEmpty: Boolean
    get() = bars.isEmpty()

  /** 弹性重采样（供 UI 层调用以适配不同屏幕宽度、横竖屏） */
  fun resample(targetBarCount: Int): FloatArray {
    if (targetBarCount <= 0) return FloatArray(0)
    if (bars.isEmpty()) return FloatArray(targetBarCount) { SILENCE_AMPLITUDE }
    if (bars.size == targetBarCount) {
      return FloatArray(bars.size) { i -> sanitizeAmplitude(bars[i]) }
    }

    // 缩小时走峰值降采样，保留鼓点/人声峰值；放大时走线性插值
    if (targetBarCount < bars.size) {
      return downsample(bars, targetBarCount)
    }

    val result = FloatArray(targetBarCount)
    val step = (bars.size - 1).toFloat() / (targetBarCount - 1).coerceAtLeast(1)

    for (i in 0 until targetBarCount) {
      val exactIndex = i * step
      val low = exactIndex.toInt()
      val high = (low + 1).coerceAtMost(bars.lastIndex)
      val fraction = exactIndex - low
      val lowVal = sanitizeAmplitude(bars[low])
      val highVal = sanitizeAmplitude(bars[high])
      result[i] = lowVal * (1f - fraction) + highVal * fraction
    }
    return result
  }

  fun appendWaveform(
    oldDuration: Duration,
    other: Waveform,
    otherDuration: Duration,
  ) =
    appendSegment(
      oldDuration = oldDuration,
      newRawAmplitudes = other.bars,
      newDuration = otherDuration,
    )

  /**
   * 将新音频片段的原始采样追加到当前波形之后。全程直接在 FloatArray 上运算，零编解码消耗。
   *
   * Return a new Waveform instance.
   */
  fun appendSegment(
    oldDuration: Duration,
    newRawAmplitudes: FloatArray,
    newDuration: Duration,
  ): Waveform {
    val safeOldDuration = if (oldDuration > Duration.ZERO) oldDuration else Duration.ZERO
    val safeNewDuration = if (newDuration > Duration.ZERO) newDuration else Duration.ZERO

    val totalDuration = safeOldDuration + safeNewDuration
    val totalTargetBars = calculateTargetBars(totalDuration)

    if (bars.isEmpty() || safeOldDuration <= Duration.ZERO) {
      return fromRawAmplitudes(newRawAmplitudes, totalTargetBars)
    }
    if (newRawAmplitudes.isEmpty() || safeNewDuration <= Duration.ZERO) {
      return this
    }

    // 1. 按精确时长比例分配柱子数量（防护 INFINITE / 溢出导致 NaN.roundToInt() 崩溃）
    val oldMs = safeOldDuration.toDouble(DurationUnit.MILLISECONDS)
    val totalMs = totalDuration.toDouble(DurationUnit.MILLISECONDS)
    val oldRatio =
      if (totalMs > 0.0 && totalMs.isFinite() && oldMs.isFinite()) {
        (oldMs / totalMs).coerceIn(0.0, 1.0)
      } else {
        0.5
      }
    val oldTargetBars = (oldRatio * totalTargetBars).roundToInt().coerceIn(1, totalTargetBars - 1)
    val newTargetBars = totalTargetBars - oldTargetBars

    // 2. 旧波形缩放，新波形降采样
    val scaledOldBars = resample(oldTargetBars)
    val newBars = downsample(newRawAmplitudes, newTargetBars)

    return Waveform(scaledOldBars + newBars)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is Waveform) return false
    return bars.contentEquals(other.bars)
  }

  override fun hashCode(): Int {
    return bars.contentHashCode()
  }

  override fun toString(): String {
    return "Waveform(size=${bars.size}, preview=${bars.take(5)})"
  }

  companion object {
    const val MIN_AMPLITUDE = 0.05f
    const val MAX_AMPLITUDE = 1.0f
    const val SILENCE_AMPLITUDE = 0.1f

    val EMPTY = Waveform(FloatArray(0))

    fun getSilencePlaceholder(duration: Duration) =
      Waveform(FloatArray(calculateTargetBars(duration)) { SILENCE_AMPLITUDE })

    /** 先在 Long 范围限制 [0, 70] 再转 Int，防止超长/INFINITE Duration 溢出. 输出范围 30 ～ 100 */
    fun calculateTargetBars(duration: Duration): Int {
      return 30 + duration.inWholeSeconds.coerceIn(0L, 70L).toInt()
    }

    /** 从高频采样降采样到目标柱数 */
    fun fromRawAmplitudes(rawAmplitudes: FloatArray, targetBars: Int): Waveform {
      return Waveform(downsample(rawAmplitudes, targetBars))
    }

    fun fromRawAmplitudes(rawAmplitudes: FloatArray, duration: Duration) =
      fromRawAmplitudes(rawAmplitudes, calculateTargetBars(duration))

    private fun sanitizeAmplitude(value: Float): Float {
      return if (value.isNaN()) MIN_AMPLITUDE else value.coerceIn(MIN_AMPLITUDE, MAX_AMPLITUDE)
    }

    private fun downsample(rawAmplitudes: FloatArray, targetBars: Int): FloatArray {
      if (rawAmplitudes.isEmpty() || targetBars <= 0) return FloatArray(0)
      val sampled = FloatArray(targetBars)
      val bucketSize = rawAmplitudes.size.toFloat() / targetBars

      for (i in 0 until targetBars) {
        val start = (i * bucketSize).toInt()
        val end = ((i + 1) * bucketSize).toInt().coerceAtMost(rawAmplitudes.size)
        var max = 0f
        if (start < end) {
          for (j in start until end) {
            val v = rawAmplitudes[j]
            if (!v.isNaN() && v > max) max = v
          }
        } else {
          val idx = start.coerceAtMost(rawAmplitudes.lastIndex)
          if (idx >= 0) {
            val v = rawAmplitudes[idx]
            max = if (v.isNaN()) 0f else v
          }
        }
        sampled[i] = sanitizeAmplitude(max)
      }
      return sampled
    }
  }
}