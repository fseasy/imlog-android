package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.policy.TimelineMediaSpec
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.withProvisionalFiles
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailScale
import top.fseasy.imlog.domain.service.ThumbnailService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.PermanentStepException
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.requireInternalCachePath
import kotlin.time.Instant

class GenerateThumbnailStep(
    private val thumbnailService: ThumbnailService,
    private val storageRepository: StorageRepository,
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override val stage: AttachmentProcessingStage = AttachmentProcessingStage.GenerateThumbnail

  private val thumbnailFormat = TimelineMediaSpec.thumbnailCompressFormat

  override suspend fun execute(task: AttachmentProcessingTask) {
    if (task.thumbnailPath != null) return

    val cacheFilePath = task.requireInternalCachePath()
    val width = task.fileMetadata.width
    val height = task.fileMetadata.height
    if (width == null || width <= 0 || height == null || height <= 0) {
      // Best-effort 跳过：尺寸缺失时不阻断原文件持久化到共享存储
      KermitLoggers.usecase.w {
        "Skip thumbnail generation as dimensions invalid (${width}x$height) for ${task.messageId}"
      }
      return
    }

    val thumbnailBytes =
        generateThumbnailBytes(
            messageType = task.messageType,
            cacheFilePath = cacheFilePath,
            width = width,
            height = height,
        )

    storageRepository.withProvisionalFiles {
      val thumbnailPath =
          track(
              saveThumbnail(
                  messageTimestamp = task.messageTimestamp,
                  content = thumbnailBytes,
              ),
          )

      val isSetSuccess =
          commitWithDb(thumbnailPath) {
            messageRepository.setThumbnailPath(
                messageId = task.messageId,
                path = thumbnailPath,
            )
          }

      if (!isSetSuccess) {
        throw PermanentStepException("Set thumbnailPath affected 0 rows for ${task.messageId}")
      }
    }
  }

  private suspend fun generateThumbnailBytes(
      messageType: MessageType.Attachment,
      cacheFilePath: AppManagedPathModel.Internal,
      width: Int,
      height: Int,
  ): ByteArray {
    val request =
        ThumbnailGenerateRequest(
            input = cacheFilePath,
            inputWidth = width,
            inputHeight = height,
            scale =
                ThumbnailScale.ScaleToFit(
                    maxWidth = TimelineMediaSpec.thumbnailMaxWidthPx,
                    maxHeight = TimelineMediaSpec.thumbnailMaxHeightPx,
                    minShortEdge = TimelineMediaSpec.thumbnailMinShortEdgePx,
                    maxLongEdge = TimelineMediaSpec.THUMBNAIL_MAX_LONG_EDGE_PX,
                ),
            quality = TimelineMediaSpec.THUMBNAIL_COMPRESS_QUALITY,
            format = thumbnailFormat,
        )
    return when (messageType) {
      MessageType.Image -> thumbnailService.generateImageThumbnail(request)
      MessageType.Video -> thumbnailService.generateVideoThumbnail(request)
      else -> error("Unsupported messageType for thumbnail generation: $messageType")
    }
  }

  private suspend fun saveThumbnail(
      messageTimestamp: Instant,
      content: ByteArray,
  ): AppManagedPathModel.Internal {
    val path =
        attachmentPathPolicy.generateThumbnailPath(
            messageTimestamp,
            filenameSuffix = thumbnailFormat.filenameSuffix,
        )
    return storageRepository.writeFile(
        path,
        content = content,
        mimeType = thumbnailFormat.mimeType,
    )
  }
}
