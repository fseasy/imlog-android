package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import javax.inject.Inject
import kotlin.time.Instant
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.policy.TimelineMediaSpec
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailScale
import top.fseasy.imlog.domain.service.ThumbnailService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep

class GenerateThumbnailStep
@Inject
constructor(
    private val thumbnailService: ThumbnailService,
    private val storageRepository: StorageRepository,
    private val storagePathPolicy: StoragePathPolicy,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    if (task.thumbnailFilename != null) return StageResult.Success

    val cacheFilePath = task.internalCachePath ?: return missingCacheFailure()
    val width = task.fileMetadata.width
    val height = task.fileMetadata.height
    if (width == null || width <= 0 || height == null || height <= 0) {
      Timber.w(
          "Skip/fail thumbnail generation as dimensions invalid (${width}x$height) for ${task.messageId}",
      )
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
          Timber.w(e, "Failed to generate thumbnail on ${task.messageId}")
          return StageResult.Failure(
              stage = AttachmentProcessingStage.GenerateThumbnail,
              retryable = true,
              cause = e,
          )
        }

    val thumbnailPath = runSuspendCatching {
      saveThumbnail(
          userId = task.userId,
          topicId = task.topicId,
          messageTimestamp = task.messageTimestamp,
          content = thumbnailBytes,
      )
    }
        .getOrElse { e ->
          Timber.w(e, "Failed to save thumbnail on ${task.messageId}")
          return StageResult.Failure(
              stage = AttachmentProcessingStage.GenerateThumbnail,
              retryable = true,
              cause = e,
          )
        }

    val isSetSuccess = runSuspendCatching {
      messageRepository.setAttachmentThumbnailPath(
          filename = thumbnailFilename,
          messageId = task.messageId,
      )
    }
        .getOrElse { e ->
          Timber.w(e, "Failed to set thumbnail file name to db: ${task.messageId}")
          return StageResult.Failure(
              stage = AttachmentProcessingStage.PersistState,
              retryable = true,
              cause = e,
          )
        }

    return if (!isSetSuccess) {
      Timber.w("Set thumbnail file name affected rows = 0: ${task.messageId}")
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
   * @throws top.fseasy.imlog.domain.StorageException
   * @throws kotlinx.coroutines.CancellationException
   */
  private suspend fun saveThumbnail(
      userId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      content: ByteArray,
  ): AppManagedPathModel.Internal {
    val filename =
        storagePathPolicy.buildTimestampedFilename(
            timestamp = messageTimestamp,
            originalFilename = "thumbnail${thumbnailFormat.filenameSuffix}",
        )
    val path =
        storagePathPolicy.buildMessageThumbnailStoragePath(
            userId = userId,
            topicId = topicId,
            timestamp = messageTimestamp,
            filename = filename,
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
