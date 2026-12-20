package top.fseasy.imlog.domain.model.message

import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.port.audio.Waveform
import kotlin.time.Instant

enum class AttachmentProcessingPhase {
  /** 后台任务调度前（外部进缓存 / 调度后台任务）：需靠启动扫描或用户手动重试恢复 */
  PRE_BACKGROUND,

  /** 后台任务运行中：靠后台引擎自动重试，耗尽后转用户手动重试 */
  BACKGROUND,
}

/** Stages for attachment processing */
enum class AttachmentProcessingStage(
    val phase: AttachmentProcessingPhase,
) {
  // Before background task enqueue
  CopyExternalToInternalCache(AttachmentProcessingPhase.PRE_BACKGROUND),
  EnqueueBackgroundTask(AttachmentProcessingPhase.PRE_BACKGROUND),

  // In background task processing
  ReadingTask(AttachmentProcessingPhase.BACKGROUND),
  ReviewMetadata(AttachmentProcessingPhase.BACKGROUND),
  RemuxAudio(AttachmentProcessingPhase.BACKGROUND),
  ExtractWaveform(AttachmentProcessingPhase.BACKGROUND),
  GenerateThumbnail(AttachmentProcessingPhase.BACKGROUND),
  CopyToSharedStorage(AttachmentProcessingPhase.BACKGROUND),
  Cleanup(AttachmentProcessingPhase.BACKGROUND),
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

sealed interface AttachmentHint {
  /** 明确知道具体类型（如：拍照 -> Image，录像 -> Video，录音机 -> Voice） */
  data class Exact(val type: MessageType.Attachment) : AttachmentHint

  /** 来自相册/视觉媒体（PickVisualMedia）：只可能是 Image 或 Video */
  data object VisualMedia : AttachmentHint

  /** 完全未知（如：文件选择器）：按 mimeType 自动识别 */
  data object AutoDetect : AttachmentHint
}

data class PickedAttachmentInput(
    val uriStr: UriStr,
    /** 如果明确知道来自某种特定选择器（如仅图片）可传入；传 null 或 GenericFile 会自动嗅探实际类型 */
    val hintMessageType: AttachmentHint,
)

data class SendPickedAttachmentsResult(
    val totalRequested: Int,
    val acceptedCount: Int,
) {
  val failedCount: Int
    get() = (totalRequested - acceptedCount).coerceAtLeast(0)
}
