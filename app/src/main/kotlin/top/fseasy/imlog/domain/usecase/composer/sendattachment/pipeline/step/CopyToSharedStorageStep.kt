package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.withProvisionalFiles
import top.fseasy.imlog.domain.usecase.composer.sendattachment.PermanentStepException
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.requireInternalCachePath

private const val DEFAULT_MIME_TYPE = "application/octet-stream"

class CopyToSharedStorageStep(
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val storageRepository: StorageRepository,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override val stage: AttachmentProcessingStage = AttachmentProcessingStage.CopyToSharedStorage

  override suspend fun execute(task: AttachmentProcessingTask) {
    // 幂等跳过：上次重试前已写入共享存储
    if (task.persistedPath != null) return
    val internalCachePath = task.requireInternalCachePath()

    val targetStoragePath =
        attachmentPathPolicy.generateSharedPersistPath(
            messageTimestamp = task.messageTimestamp,
            originalDisplayName = task.fileMetadata.displayName,
        )

    storageRepository.withProvisionalFiles {
      val result =
          storageRepository.copyFile(
              srcPath = internalCachePath,
              targetPath = targetStoragePath,
              srcMimeType = task.fileMetadata.mimeType ?: DEFAULT_MIME_TYPE,
          )
      track(result.actualPath)

      val isSetSuccess =
          commitWithDb(result.actualPath) {
            messageRepository.setAttachmentFilePersistedPath(
                messageId = task.messageId,
                filePath = result.actualPath,
            )
          }

      if (!isSetSuccess) {
        throw PermanentStepException("Set persistedPath affected 0 rows for ${task.messageId}")
      }
    }
  }
}
