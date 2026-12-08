package top.fseasy.imlog.domain.media.audio

import kotlin.time.Duration
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.VoiceDraftDetail

interface VoiceDraftAudioProcessor {

  /** 快速校验已定稿音频（Committed / Appending 的 base） */
  suspend fun validateCommitted(path: AppManagedPathModel.Internal): CommittedAudioCheckResult

  /** 校验、修复（如裁掉末尾残帧）并提取单个待定稿录音的时长与波形 */
  suspend fun recoverPending(path: AppManagedPathModel.Internal): PendingAudioRecoveryResult

  /** 校验并将 pending 合并到 base，输出到 [destPath]（建议先写临时文件再原子替换）， 返回合并后的新时长与波形。 */
  suspend fun mergeWithRecovery(
    basePath: AppManagedPathModel.Internal,
    baseWaveform: Waveform?,
    baseDuration: Duration,
    pendingPath: AppManagedPathModel.Internal,
    destPath: AppManagedPathModel.Internal,
  ): AppendMergeResult

  /**
   * 在正常录音条件下，base 已经校验过或者是之前已经录制好的，pending 是 stop 产出的音频， 这时 base, pending 都有 waveform 和 duration
   * (detail 都有)
   *
   * 这时只需要：
   * 1. 合并音频（快速校验），写入到 destPath
   * 2. 基于已有的 waveform 合并 waveform (不必读音频); 合并 duration，返回
   */
  suspend fun mergeAudioRecording(
    base: VoiceDraftDetail,
    recordingResult: AudioRecordResult.Success,
    destPath: AppManagedPathModel.Internal,
  ): MergeAudioRecordingResult

  /**
   * 将损坏文件移入隔离区（或删除），释放原路径. 返回是否移入成功.
   *
   * Safe for main-thread. No exception
   */
  suspend fun quarantineOrDelete(
    path: AppManagedPathModel.Internal,
    quarantinePath: AppManagedPathModel.Shared,
  ): Boolean
}

sealed interface CommittedAudioCheckResult {
  data object Valid : CommittedAudioCheckResult

  data object Missing : CommittedAudioCheckResult

  data class Corrupted(val reason: String) : CommittedAudioCheckResult
}

sealed interface PendingAudioRecoveryResult {
  data class Ready(val duration: Duration, val waveform: Waveform) : PendingAudioRecoveryResult

  data object Missing : PendingAudioRecoveryResult

  data class Corrupted(val reason: String) : PendingAudioRecoveryResult
}

sealed interface AppendMergeResult {
  data class Merged(val duration: Duration, val waveform: Waveform) : AppendMergeResult

  /** pending 丢失或彻底损坏，但 base 依然健康 -> UseCase 可直接保留 base */
  data class PendingUnrecoverableKeepBase(val reason: String) : AppendMergeResult

  data object OutputPathInvalid : AppendMergeResult

  /** base 本身已经损坏（或丢失） */
  data class BaseCorrupted(val reason: String) : AppendMergeResult

  /** 两个片段编码参数不一致，无法直接合并 */
  data object IncompatibleFormat : AppendMergeResult
}

sealed interface MergeAudioRecordingResult {
  data class Success(val duration: Duration, val waveform: Waveform) : MergeAudioRecordingResult

  data class Failure(val reason: MergeFailureReason) : MergeAudioRecordingResult
}

enum class MergeFailureReason {
  BaseFileMissingOrEmpty,
  BothFileMissingOrEmpty,
  BaseAudioContentCorrupted,
  PendingAudioContentCorrupted,
  FileIo,
  FilePathInvalid,
  IncompatibleFormat,
}
