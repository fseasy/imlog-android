package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import kotlin.time.Instant
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.policy.TimelineMediaSpec
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailScale
import top.fseasy.imlog.domain.service.ThumbnailService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep

class GenerateThumbnailStep(
    private val thumbnailService: ThumbnailService,
    private val storageRepository: StorageRepository,
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    if (task.thumbnailPath != null) return StageResult.Success

    val cacheFilePath = task.internalCachePath ?: return missingCacheFailure()
    val width = task.fileMetadata.width
    val height = task.fileMetadata.height
    if (width == null || width <= 0 || height == null || height <= 0) {
      KermitLoggers.usecase.w {
        "Skip/fail thumbnail generation as dimensions invalid (${width}x$height) for ${task.messageId}"
      }
      return StageResult.Failure(
          stage = AttachmentProcessingStage.GenerateThumbnail,
          retryable = false,
          cause = IllegalStateException("Missing valid dimensions for thumbnail generation"),
      )
    }

    val thumbnailBytes = runSuspendCatching {
      generateThumbnailBytes(
          messageType = task.messageType,
          cacheFilePath = cacheFilePath,
          width = width,
          height = height,
      )
    }
        .getOrElse { e ->
          KermitLoggers.usecase.w(e) { "Failed to generate thumbnail on ${task.messageId}" }
          return StageResult.Failure(
              stage = AttachmentProcessingStage.GenerateThumbnail,
              retryable = true,
              cause = e,
          )
        }

    val thumbnailPath = runSuspendCatching {
      saveThumbnail(
          messageTimestamp = task.messageTimestamp,
          content = thumbnailBytes,
      )
    }
        .getOrElse { e ->
          KermitLoggers.usecase.w(e) { "Failed to save thumbnail on ${task.messageId}" }
          return StageResult.Failure(
              stage = AttachmentProcessingStage.GenerateThumbnail,
              retryable = true,
              cause = e,
          )
        }

    val isSetSuccess = runSuspendCatching {
      messageRepository.setThumbnailPath(
          messageId = task.messageId,
          path = thumbnailPath,
      )
    }
        .getOrElse { e ->
          KermitLoggers.usecase.w(e) {
            "Failed to set thumbnail file name to db: ${task.messageId}"
          }
          return StageResult.Failure(
              stage = AttachmentProcessingStage.PersistState,
              retryable = true,
              cause = e,
          )
        }

    return if (!isSetSuccess) {
      KermitLoggers.usecase.w { "Set thumbnail file name affected rows = 0: ${task.messageId}" }
      StageResult.Failure(AttachmentProcessingStage.PersistState, retryable = false)
    } else {
      StageResult.Success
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

  /**
   * save bytes to internal path
   *
   * @throws top.fseasy.imlog.domain.StorageException
   * @throws kotlinx.coroutines.CancellationException
   */
  private suspend fun saveThumbnail(
      messageTimestamp: Instant,
      content: ByteArray,
  ): AppManagedPathModel.Internal {
    val path =
        attachmentPathPolicy.generateThumbnailPath(
            messageTimestamp,
            filenameSuffix = thumbnailFormat.filenameSuffix,
        )
    val resultActualPath =
        storageRepository.writeFile(
            path,
            content = content,
            mimeType = thumbnailFormat.mimeType,
        )
    return resultActualPath
  }

  private val thumbnailFormat = TimelineMediaSpec.thumbnailCompressFormat
}
