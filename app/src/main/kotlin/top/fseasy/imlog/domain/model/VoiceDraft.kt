// domain/model/VoiceDraft.kt
package top.fseasy.imlog.domain.model

import kotlin.time.Duration
import top.fseasy.imlog.domain.port.audio.Waveform

data class VoiceDraftDetail(
    val filePath: AppManagedPathModel.Internal,
    val duration: Duration,
    val waveform: Waveform, // 直接是规范化的浮点波形对象
)

sealed interface VoiceDraft {
  /** Still in Recording, not committed. */
  sealed interface ActiveRecording : VoiceDraft {
    val recordingFilePath: AppManagedPathModel.Internal

    /** 尚未产出定稿基线：未开始 / 录制中 / 等待定稿 */
    data class Base(override val recordingFilePath: AppManagedPathModel.Internal) : ActiveRecording

    /** 在已提交基线之上，有待合并的新片段 */
    data class Appending(
        val base: VoiceDraftDetail,
        override val recordingFilePath: AppManagedPathModel.Internal,
    ) : ActiveRecording
  }

  /** 已产出定稿基线，可作为追加的 base */
  data class Committed(val detail: VoiceDraftDetail) : VoiceDraft
}

/** Data -> Domain 边界：忠实反映数据库与反序列化的真实状态 */
sealed interface LoadedVoiceDraft {
  data object None : LoadedVoiceDraft

  data class Valid(val draft: VoiceDraft) : LoadedVoiceDraft

  sealed interface Corrupted : LoadedVoiceDraft {

    /** invalid json */
    data object Json : Corrupted

    /** JSON is valid, while its path valid can't be deserialized. */
    data object DbPathValueInvalid : Corrupted

    // waveform unpack only occurs when base exists
    data class WaveformUnpack(
        val baseFilePath: AppManagedPathModel.Internal,
        val baseDuration: kotlin.time.Duration,
        val recordingFilePath: AppManagedPathModel.Internal?,
    ) : Corrupted
  }
}
