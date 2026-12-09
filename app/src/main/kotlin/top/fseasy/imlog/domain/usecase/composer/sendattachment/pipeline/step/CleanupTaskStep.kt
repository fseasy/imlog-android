package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.DeleteFileResult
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
    if (internalCachePath != null) {
      when (val deleteResult = storageRepository.deleteFile(internalCachePath)) {
        is DeleteFileResult.FileNotExist,
        is DeleteFileResult.Success -> Unit
        is DeleteFileResult.Error ->
          return StageResult.Failure(
            stage = AttachmentProcessingStage.Cleanup,
            retryable = true,
            cause = deleteResult.cause,
          )
      }
    }

    try {
      messageRepository.deleteAttachmentProcessingTaskState(task.messageId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.i(e, "Delete attachment processing task state failed for ${task.messageId}")
      return StageResult.Failure(
        stage = AttachmentProcessingStage.Cleanup,
        retryable = true,
        cause = e,
      )
    }

    return StageResult.Success
  }
}