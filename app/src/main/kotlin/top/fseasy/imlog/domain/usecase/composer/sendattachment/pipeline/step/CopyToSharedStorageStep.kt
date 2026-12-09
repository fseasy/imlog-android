package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.FileCopyResult
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathPolicy

private const val DEFAULT_MIME_TYPE = "application/octet-stream"

class CopyToSharedStorageStep
@Inject
constructor(
  private val storagePathPolicy: StoragePathPolicy,
  private val storageRepository: StorageRepository,
  private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    // 幂等跳过：上次重试前已写入共享存储
    if (task.rawFilename != null) return StageResult.Success
    val internalCachePath = task.internalCachePath ?: return missingCacheFailure()

    val requestedFilename =
      storagePathPolicy.buildUserFriendlyTimestampedFilename(
        task.messageTimestamp,
        originalFilename = task.fileMetadata.displayName,
      )
    val targetStoragePath =
      storagePathPolicy.buildMessageRawFileStoragePath(
        userId = task.userId,
        topicId = task.topicId,
        timestamp = task.messageTimestamp,
        filename = requestedFilename,
      )

    val result =
      storageRepository.copyFile(
        srcPath = internalCachePath,
        targetPath = targetStoragePath,
        srcMimeType = task.fileMetadata.mimeType ?: DEFAULT_MIME_TYPE,
      )
    if (result is FileCopyResult.Error) {
      return StageResult.Failure(
        stage = AttachmentProcessingStage.CopyToSharedStorage,
        retryable = isInternalToSharedStorageCopyErrorRetriable(result),
      )
    }

    val actualFilename = (result as? FileCopyResult.Success)?.actualFilename ?: requestedFilename

    val isSetSuccess =
      try {
        messageRepository.setAttachmentMessageRawFilename(
          filename = actualFilename,
          messageId = task.messageId,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.w(e, "Save raw filename failed for ${task.messageId}")
        return StageResult.Failure(
          stage = AttachmentProcessingStage.PersistState,
          retryable = true,
          cause = e,
        )
      }

    return if (isSetSuccess) {
      StageResult.Success
    } else {
      StageResult.Failure(
        stage = AttachmentProcessingStage.PersistState,
        retryable = false,
      )
    }
  }

  private fun isInternalToSharedStorageCopyErrorRetriable(error: FileCopyResult.Error): Boolean =
    when (error) {
      is FileCopyResult.Error.CopyIOError,
      is FileCopyResult.Error.CopyUnexpected -> true
      is FileCopyResult.Error.TgtOpenUnexpected,
      is FileCopyResult.Error.TgtNotFound,
      is FileCopyResult.Error.TgtPermissionDenied,
      is FileCopyResult.Error.SrcNotFound,
      is FileCopyResult.Error.SrcOpenUnexpected,
      is FileCopyResult.Error.SrcPermissionDenied -> false
    }
}