package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import javax.inject.Inject
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep

internal fun missingCacheFailure(): StageResult.Failure =
    StageResult.Failure(
        stage = AttachmentProcessingStage.CopyExternalToInternalCache,
        retryable = false,
        cause = IllegalStateException("internalCachePath is null when background worker runs"),
    )

class CleanupTaskStep
@Inject
constructor(
    private val messageRepository: MessageRepository,
    private val storageRepository: StorageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    val internalCachePath = task.internalCachePath
    var deleteFileResult: Boolean? = null
    var deleteDbResult: Boolean? = null
    if (internalCachePath != null) {
      runSuspendCatching {
        deleteFileResult = storageRepository.deleteFile(internalCachePath)
        deleteDbResult = messageRepository.deleteAttachmentProcessingTaskState(task.messageId)
      }
          .getOrElse { e ->
            KermitLoggers.usecase.w(e) {
              "Clean up internalCache $internalCachePath failed: " +
                  "delFileResult=$deleteFileResult, delDbResult=$deleteDbResult"
            }
            return StageResult.Failure(
                stage = AttachmentProcessingStage.Cleanup,
                retryable = true,
                cause = e,
            )
          }
    }
    // here we don't need to check if file/db-row really get deleted.
    return StageResult.Success
  }
}
