package top.fseasy.imlog.domain.media.audio

import kotlin.time.Duration
import top.fseasy.imlog.domain.model.StoragePathModel

data class AudioWaveformResult(
    val waveform: Waveform,
    val duration: Duration,
)

interface AudioWaveformExtractor {
  /**
   * Safe for main-thread.
   *
   * @throws kotlinx.coroutines.CancellationException any other exceptions will lead to null result.
   *
   * use [top.fseasy.imlog.data.commonmain.media.audio.WaveformCodec5Bit] and
   * [top.fseasy.imlog.data.commonmain.media.audio.WaveformStreamingAccumulator] to do streaming
   * extraction.
   */
  suspend fun extractOrNull(
      path: StoragePathModel,
      knownDuration: Duration? = null,
  ): AudioWaveformResult?
}
