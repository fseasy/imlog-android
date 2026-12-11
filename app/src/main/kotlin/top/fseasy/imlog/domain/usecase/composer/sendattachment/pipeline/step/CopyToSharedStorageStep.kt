package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep

private const val DEFAULT_MIME_TYPE = "application/octet-stream"

class CopyToSharedStorageStep(
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val storageRepository: StorageRepository,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    // 幂等跳过：上次重试前已写入共享存储
    if (task.persistedPath != null) return StageResult.Success
    val internalCachePath = task.internalCachePath ?: return missingCacheFailure()

    val targetStoragePath =
        attachmentPathPolicy.generateSharedPersistPath(
            messageTimestamp = task.messageTimestamp,
            originalDisplayName = task.fileMetadata.displayName,
        )

    val result = runSuspendCatching {
      storageRepository.copyFile(
          srcPath = internalCachePath,
          targetPath = targetStoragePath,
          srcMimeType = task.fileMetadata.mimeType ?: DEFAULT_MIME_TYPE,
      )
    }
        .getOrElse { e ->
          KermitLoggers.usecase.w(e) {
            "Copy internal ($internalCachePath) to shared ($targetStoragePath) failed"
          }
          return StageResult.Failure(
              stage = AttachmentProcessingStage.CopyToSharedStorage,
              retryable = isInternalToSharedStorageCopyErrorRetriable(e as? StorageException),
          )
        }

    val isSetSuccess = runSuspendCatching {
      messageRepository.setAttachmentFilePersistedPath(
          messageId = task.messageId,
          filePath = result.actualPath,
      )
    }
        .getOrElse { e ->
          KermitLoggers.usecase.w(e) { "Save raw filename failed for ${task.messageId}" }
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

  private fun isInternalToSharedStorageCopyErrorRetriable(cause: StorageException?): Boolean =
      when (cause) {
        null -> false
        is StorageException.InvalidPath -> false
        is StorageException.NotFound -> false
        is StorageException.PermissionDenied -> false
        is StorageException.RootUnavailable -> false
        is StorageException.IoFailed -> true
      }
}
