package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import javax.inject.Inject
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_COMPRESS_FORMAT
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_COMPRESS_QUALITY
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_MAX_HEIGHT
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_MAX_WIDTH
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailScale
import top.fseasy.imlog.domain.service.ThumbnailService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathPolicy

private val thumbnailFormat = TIMELINE_THUMBNAIL_COMPRESS_FORMAT

class GenerateThumbnailStep
@Inject
constructor(
  private val thumbnailService: ThumbnailService,
  private val storageRepository: StorageRepository,
  private val storagePathPolicy: StoragePathPolicy,
  private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    // 幂等跳过：上次重试前已生成缩略图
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

    val thumbnailBytes =
      runSuspendCatching {
        generateThumbnailOnTwoSources(
          messageType = task.messageType,
          srcUriStr = task.externalPickedUriStr,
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

    val thumbnailFilename =
      runSuspendCatching {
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

    val isSetSuccess =
      runSuspendCatching {
        messageRepository.setAttachmentMessageThumbnailFilename(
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
      Timber.w("Set thumbnail file name to db succeeded run, while affected rows = 0: ${task.messageId}")
      StageResult.Failure(AttachmentProcessingStage.PersistState, retryable = false)
    } else {
      StageResult.Success
    }
  }

  private fun buildThumbnailRequest(
    input: AbsolutePathModel,
    width: Int,
    height: Int,
  ): ThumbnailGenerateRequest =
    ThumbnailGenerateRequest(
      input = input,
      inputWidth = width,
      inputHeight = height,
      scale =
        ThumbnailScale.ScaleToFit(
          TIMELINE_THUMBNAIL_MAX_WIDTH,
          TIMELINE_THUMBNAIL_MAX_HEIGHT,
        ),
      quality = TIMELINE_THUMBNAIL_COMPRESS_QUALITY,
      format = thumbnailFormat,
    )

  private suspend fun generateThumbnail(
    messageType: MessageType.Attachment,
    input: AbsolutePathModel,
    width: Int,
    height: Int,
  ): ByteArray {
    val request = buildThumbnailRequest(input, width, height)
    return when (messageType) {
      MessageType.Image -> thumbnailService.generateImageThumbnail(request)
      MessageType.Video -> thumbnailService.generateVideoThumbnail(request)
      else -> error("Unsupported messageType for thumbnail generation: $messageType")
    }
  }

  private suspend fun generateThumbnailOnTwoSources(
    messageType: MessageType.Attachment,
    srcUriStr: UriStr?,
    cacheFilePath: AppManagedPathModel.Internal,
    width: Int,
    height: Int,
  ): ByteArray {
    if (srcUriStr != null) {
      try {
        return generateThumbnail(
          messageType = messageType,
          input = AbsolutePathModel.UriStrModel(srcUriStr),
          width = width,
          height = height,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.w(e, "Generate Thumbnail failed on source uri: $srcUriStr")
      }
    }

    val cacheAbsolutePath = storageRepository.resolvePathOrThrow(cacheFilePath).last()
    return generateThumbnail(
      messageType = messageType,
      input = cacheAbsolutePath,
      width = width,
      height = height,
    )
  }

  private suspend fun saveThumbnail(
    userId: UserId,
    topicId: TopicId,
    messageTimestamp: Instant,
    content: ByteArray,
  ): String {
    val filename =
      storagePathPolicy.buildUserFriendlyTimestampedFilename(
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
    storageRepository.writeFile(path, content = content, mimeType = thumbnailFormat.mimeType)
    return filename
  }
}