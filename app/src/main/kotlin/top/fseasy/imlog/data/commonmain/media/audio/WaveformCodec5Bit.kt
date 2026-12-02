package top.fseasy.imlog.data.commonmain.media.audio

import kotlin.math.roundToInt
import top.fseasy.imlog.domain.media.audio.Waveform

object WaveformCodec5Bit {

  private const val MIN_AMP = Waveform.MIN_AMPLITUDE // 0.05f
  private const val MAX_AMP = Waveform.MAX_AMPLITUDE // 1.0f
  private const val AMP_RANGE = MAX_AMP - MIN_AMP // 0.95f
  private const val QUANT_STEPS = 30f // 1..31 共 30 个等距间隔

  /**
   * 仅在写库/序列化时调用：Waveform -> 5-bit ByteArray
   *
   * No Exception.
   */
  fun pack(waveform: Waveform): ByteArray {
    val bars = waveform.bars
    val count = bars.size.coerceAtMost(255)
    if (count == 0) return ByteArray(1)

    val totalBits = count * 5
    val payloadByteCount = (totalBits + 7) / 8
    val output = ByteArray(1 + payloadByteCount)
    output[0] = count.toByte()

    var bitBuffer = 0
    var bitsInBuffer = 0
    var byteIndex = 1

    for (i in 0 until count) {
      val v = bars[i]
      val safeV = if (v.isNaN()) MIN_AMP else v.coerceIn(MIN_AMP, MAX_AMP)
      val normalized = (safeV - MIN_AMP) / AMP_RANGE
      val quantValue = (1 + (normalized * QUANT_STEPS).roundToInt()).coerceIn(1, 31)

      bitBuffer = (bitBuffer shl 5) or quantValue
      bitsInBuffer += 5

      while (bitsInBuffer >= 8) {
        val shift = bitsInBuffer - 8
        output[byteIndex++] = ((bitBuffer shr shift) and 0xFF).toByte()
        bitsInBuffer -= 8
      }
    }

    if (bitsInBuffer > 0) {
      output[byteIndex] = ((bitBuffer shl (8 - bitsInBuffer)) and 0xFF).toByte()
    }
    return output
  }

  /**
   * 仅在读库/反序列化时调用：5-bit ByteArray -> Waveform
   *
   * No exception.
   */
  fun unpack(bytes: ByteArray?): Waveform {
    if (bytes == null || bytes.isEmpty()) return Waveform.EMPTY

    val count = bytes[0].toInt() and 0xFF
    if (count == 0) return Waveform.EMPTY

    // 长度校验：拦截截断字节、文本字符串或非本格式数据
    val expectedSize = 1 + (count * 5 + 7) / 8
    if (bytes.size != expectedSize) return Waveform.EMPTY

    val result = FloatArray(count)
    var byteIndex = 1
    var bitBuffer = 0
    var bitsInBuffer = 0
    var zeroCount = 0

    for (i in 0 until count) {
      while (bitsInBuffer < 5 && byteIndex < bytes.size) {
        bitBuffer = (bitBuffer shl 8) or (bytes[byteIndex].toInt() and 0xFF)
        bitsInBuffer += 8
        byteIndex++
      }

      val rawValue = (bitBuffer shr (bitsInBuffer - 5)) and 0x1F
      bitsInBuffer -= 5

      if (rawValue == 0) zeroCount++

      // 单点出现 0 时温和降级为 MIN_AMP，不因单点异常丢弃整条波形
      val clamped = rawValue.coerceIn(1, 31)
      result[i] = (MIN_AMP + ((clamped - 1) / QUANT_STEPS) * AMP_RANGE).coerceIn(MIN_AMP, MAX_AMP)
    }

    if (zeroCount > 0) {
      // TODO: 可在此打警告日志 / 上报监控标记数据异常
      if (zeroCount == count) return Waveform.EMPTY
    }

    return Waveform(result)
  }

  /** 可选：若某些场景（如单测或乐观 UI 缓存比对）需要拿到落库后的精确量化结果 */
  fun quantize(waveform: Waveform): Waveform = unpack(pack(waveform))
}
