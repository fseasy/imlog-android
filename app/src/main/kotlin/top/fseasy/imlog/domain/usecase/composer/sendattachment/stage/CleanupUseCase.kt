package top.fseasy.imlog.domain.usecase.composer.sendattachment.stage

import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.DeleteFileResult
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository

class CleanupUseCase(
    private val messageRepository: MessageRepository,
    private val storageRepository: StorageRepository,
) {
  suspend fun onSuccess(
    messageId: MessageId,
    internalCachePath: AppManagedPathModel.Internal?,
  ): StageResult {
    if (internalCachePath != null) {
      when (val deleteResult = storageRepository.deleteFile(internalCachePath)) {
        is DeleteFileResult.FileNotExist,
        is DeleteFileResult.Success,
        -> Unit
        is DeleteFileResult.Error ->
            return StageResult.Failure(
                stage = AttachmentProcessingStage.Cleanup,
                retryable = true,
                cause = deleteResult.cause,
            )
      }
    }

    try {
      messageRepository.deleteAttachmentProcessingTaskState(messageId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.i(e, "Delete attachment processing task state failed for $messageId")
      return StageResult.Failure(
          stage = AttachmentProcessingStage.Cleanup,
          retryable = true,
          cause = e,
      )
    }
    return StageResult.Success
  }

  suspend fun onFailure(
      messageId: MessageId,
      stage: AttachmentProcessingStage,
      errorUserRetryable: Boolean,
  ) {
    try {
      messageRepository.setAttachmentProcessingTaskFail(
          messageId = messageId,
          stage = stage,
          errorUserRetryable = errorUserRetryable,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.e(e, "Failed to persist processing failure for $messageId")
    }
  }
}
