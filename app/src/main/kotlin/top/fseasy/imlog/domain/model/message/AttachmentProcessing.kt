package top.fseasy.imlog.domain.model.message

import kotlin.time.Instant
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr

/** Stages for attachment processing */
enum class AttachmentProcessingStage {
  CopyExternalToInternalCache,
  ReviewMetadata,
  RemuxAudio,
  GenerateThumbnail,
  CopyToSharedStorage,
  Cleanup,
  PersistState,
}

data class AttachmentProcessingTask(
    val messageId: MessageId,
    val messageType: MessageType.Attachment,
    val messageTimestamp: Instant,
    val fileMetadata: AttachmentMetadataSnapshot,
    /** Playable 的 waveform. */
    val waveform: Waveform?,
    /** 外部挑选源文件（如 content://）；Voice 草稿为 null */
    val externalPickedUriStr: UriStr?,
    /** 已落盘的内部缓存相对路径；尚未拷贝完成时为 null */
    val internalCachePath: AppManagedPathModel.Internal?,
    /** 检查点：已生成缩略图文件路径（用于重试时幂等跳过） */
    val thumbnailPath: AppManagedPathModel.Internal?,
    /** 检查点：已持久化到共享存储的文件路径（用于重试时幂等跳过） */
    val persistedPath: AppManagedPathModel.Shared?,
    val lastErrorStage: AttachmentProcessingStage?,
)

sealed interface StageResult {
  data object Success : StageResult

  data class Failure(
      val stage: AttachmentProcessingStage,
      val retryable: Boolean,
      val cause: Throwable? = null,
  ) : StageResult
}
