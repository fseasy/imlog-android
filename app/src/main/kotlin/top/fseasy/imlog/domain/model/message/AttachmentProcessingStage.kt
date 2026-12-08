package top.fseasy.imlog.domain.model.message

import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import kotlin.time.Instant

/** Stages for attachment processing */
enum class AttachmentProcessingStage {
  CopySrcToCache,
  RemuxAudio,
  GenerateThumbnail,
  CopyToSharedStorage,
  Cleanup,
  PersistState,
}

sealed interface StageResult {
  data object Success : StageResult

  data class Failure(
      val stage: AttachmentProcessingStage,
      val retryable: Boolean,
      val cause: Throwable? = null,
  ) : StageResult
}


data class AttachmentProcessingTask(
  val messageId: MessageId,
  val userId: UserId,
  val topicId: TopicId,
  val messageTimestamp: Instant,
  val messageType: MessageType.Attachment,
  val fileMetadata: AttachmentMetadata,
  /** 外部挑选源文件（如 content://）；Voice 草稿为 null */
  val srcPath: AppManagedPathModel?,
  /** 已落盘的内部缓存相对路径；尚未拷贝完成时为 null */
  val internalCachePath: AppManagedPathModel.Internal?,
  /** 检查点：已生成缩略图文件名（用于重试时幂等跳过） */
  val thumbnailFilename: String?,
  /** 检查点：已拷贝到共享存储的文件名（用于重试时幂等跳过） */
  val rawFilename: String?,
)