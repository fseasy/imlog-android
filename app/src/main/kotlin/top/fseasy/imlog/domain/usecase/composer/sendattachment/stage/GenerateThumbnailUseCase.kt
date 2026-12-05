package top.fseasy.imlog.domain.usecase.composer.sendattachment.stage

import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_COMPRESS_FORMAT
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_COMPRESS_QUALITY
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_MAX_HEIGHT
import top.fseasy.imlog.data.constants.TIMELINE_THUMBNAIL_MAX_WIDTH
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.model.message.VideoMetadata
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailScale
import top.fseasy.imlog.domain.service.ThumbnailService
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathUseCase

private val thumbnailFormat = TIMELINE_THUMBNAIL_COMPRESS_FORMAT

class GenerateThumbnailUseCase(
    private val thumbnailService: ThumbnailService,
    private val storageRepository: StorageRepository,
    private val storagePathUseCase: StoragePathUseCase,
    private val messageRepository: MessageRepository,
) {

  /**
   * @param srcUriStr As Ui will first render with source uri, so first try this value to share the
   *   thumbnail result if possible, which is inherent supported by Coil
   * @throws CancellationException don't cache it!
   * @throws IllegalStateException if you call this on unsupported message type
   */
  suspend operator fun invoke(
      messageId: MessageId,
      userId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      srcUriStr: UriStr?,
      cacheFilePath: StoragePathModel.Internal,
      metadata: AttachmentMetadata.WithThumbnail,
  ): StageResult {

    val thumbnailBytes = runSuspendCatching {
      generateThumbnailOnTowSources(
          srcUriStr = srcUriStr,
          cacheFilePath = cacheFilePath,
          metadata = metadata,
      )
    }
        .getOrElse { e ->
          Timber.w(e, "Failed to generate thumbnail on $messageId, metadata=$metadata")
          return StageResult.Failure(
              AttachmentProcessingStage.GenerateThumbnail,
              retryable = true,
          )
        }

    val thumbnailFilename = runSuspendCatching {
      saveThumbnail(
          userId = userId,
          topicId = topicId,
          messageTimestamp = messageTimestamp,
          content = thumbnailBytes,
      )
    }
        .getOrElse { e ->
          Timber.w(e, "Failed to save thumbnail on $messageId, metadata=$metadata")
          return StageResult.Failure(AttachmentProcessingStage.GenerateThumbnail, retryable = true)
        }

    val isSetSuccess = runSuspendCatching {
      messageRepository.setAttachmentMessageThumbnailFilename(
          filename = thumbnailFilename,
          messageId = messageId,
      )
    }
        .getOrElse { e ->
          Timber.w(e, "Failed to set thumbnail file name to db: $messageId, metadata=$metadata")
          return StageResult.Failure(
              AttachmentProcessingStage.PersistState,
              retryable = true,
          )
        }
    return if (!isSetSuccess) {
      Timber.w(
          "Set thumbnail file name to db succeeded run, while set failed, it's illegal state: $messageId, metadata=$metadata",
      )
      StageResult.Failure(AttachmentProcessingStage.PersistState, retryable = false)
    } else StageResult.Success
  }

  /** Currently the request is the same */
  private fun buildThumbnailRequest(
      input: AbsolutePathModel,
      fileMetadata: AttachmentMetadata.WithThumbnail,
  ): ThumbnailGenerateRequest {
    val inputWidth = requireNotNull(fileMetadata.width) { "width in metadata is null" }
    val inputHeight = requireNotNull(fileMetadata.height) { "height in metadata is null" }
    val scale =
        ThumbnailScale.ScaleToFit(
            TIMELINE_THUMBNAIL_MAX_WIDTH,
            TIMELINE_THUMBNAIL_MAX_HEIGHT,
        )
    val quality = TIMELINE_THUMBNAIL_COMPRESS_QUALITY
    val request =
        ThumbnailGenerateRequest(
            input = input,
            inputWidth = inputWidth,
            inputHeight = inputHeight,
            scale = scale,
            quality = quality,
            format = thumbnailFormat,
        )
    return request
  }

  /** @throws Exception */
  private suspend fun generateThumbnail(
      input: AbsolutePathModel,
      metadata: AttachmentMetadata.WithThumbnail,
  ): ByteArray {
    val request = buildThumbnailRequest(input, metadata)
    return when (metadata) {
      is ImageMetadata -> thumbnailService.generateImageThumbnail(request)
      is VideoMetadata -> thumbnailService.generateVideoThumbnail(request)
    }
  }

  /**
   * @throws Exception
   * @throws CancellationException
   */
  private suspend fun generateThumbnailOnTowSources(
      srcUriStr: UriStr?,
      cacheFilePath: StoragePathModel.Internal,
      metadata: AttachmentMetadata.WithThumbnail,
  ): ByteArray {
    // First try source, continue if none or fail
    if (srcUriStr != null) {
      try {
        return generateThumbnail(AbsolutePathModel.UriStrModel(srcUriStr), metadata)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.w(e, "Generate Thumbnail failed on source uri: $srcUriStr")
        // go to next
      }
    }
    // then try cache as input, throw when fail
    val cacheAbsolutePath = storageRepository.resolvePathOrThrow(cacheFilePath).last()
    return generateThumbnail(cacheAbsolutePath, metadata)
  }

  /**
   * @return filename
   * @throws Exception from writeFile
   */
  private suspend fun saveThumbnail(
      userId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      content: ByteArray,
  ): String {
    val filename =
        storagePathUseCase.buildUserFriendlyTimestampedFilename(
            timestamp = messageTimestamp,
            originalFilename = "thumbnail${thumbnailFormat.filenameSuffix}",
        )
    val path =
        storagePathUseCase.buildMessageThumbnailStoragePath(
            userId = userId,
            topicId = topicId,
            timestamp = messageTimestamp,
            filename = filename,
        )
    storageRepository.writeFile(path, content = content, mimeType = thumbnailFormat.mimeType)
    return filename
  }
}
