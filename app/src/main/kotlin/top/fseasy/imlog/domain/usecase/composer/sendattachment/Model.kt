package top.fseasy.imlog.domain.usecase.composer.sendattachment

import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageProcessingErrorStage
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CopyStageFailureType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CleanupStageFailureType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.GenerateThumbnailStageFailureType
import kotlin.time.Instant

internal data class ProcessingFailureTypeMapper(
  val mapCacheCopyFailure: (CopyStageFailureType) -> MessageProcessingErrorStage,
  val mapSharedStorageCopyFailure: (CopyStageFailureType) -> MessageProcessingErrorStage,
  val mapThumbnailFailure: (GenerateThumbnailStageFailureType) -> MessageProcessingErrorStage,
  val mapFinishTaskFailure: (CleanupStageFailureType) -> MessageProcessingErrorStage,
)

data class FinishSendAttachmentMessagePayload(
  val messageId: MessageId,
  val userId: UserId,
  val topicId: TopicId,
  val messageTimestamp: Instant,
  val messageType: MessageType.Attachment,
  val srcPath: StoragePathModel,
  val internalCacheFilename: String,
  val fileMetadata: AttachmentMetadata,
)