package top.fseasy.imlog.domain.usecase.composer.sendattachment

import javax.inject.Inject
import timber.log.Timber
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentPipelineFactory
import top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate.MarkAttachmentTaskFailedUseCase

sealed interface ProcessAttachmentOutcome {
  data object Success : ProcessAttachmentOutcome

  data object RetryableFailure : ProcessAttachmentOutcome

  data object PermanentFailure : ProcessAttachmentOutcome
}

class ProcessAttachmentUseCase
@Inject
constructor(
  private val messageRepository: MessageRepository,
  private val pipelineFactory: AttachmentPipelineFactory,
  private val markAttachmentTaskFailedUseCase: MarkAttachmentTaskFailedUseCase,
) {

  suspend operator fun invoke(messageId: MessageId): ProcessAttachmentOutcome {
    val initialTask =
      messageRepository.getAttachmentProcessingTaskOrNull(messageId)
        ?: return ProcessAttachmentOutcome.Success

    val steps = pipelineFactory.createSteps(initialTask.messageType)

    var lastFailure: StageResult.Failure? = null
    for (step in steps) {
      val currentTask =
        messageRepository.getAttachmentProcessingTaskOrNull(messageId)
          ?: return ProcessAttachmentOutcome.Success

      when (val result = step.execute(currentTask)) {
        is StageResult.Success -> continue
        is StageResult.Failure -> {
          lastFailure = result
          break
        }
      }
    }

    if (lastFailure == null) {
      Timber.d("Attachment processing finished successfully for $messageId")
      return ProcessAttachmentOutcome.Success
    }

    return if (lastFailure.retryable) {
      ProcessAttachmentOutcome.RetryableFailure
    } else {
      markAttachmentTaskFailedUseCase(
        messageId = messageId,
        stage = lastFailure.stage,
        errorUserRetryable = false,
      )
      ProcessAttachmentOutcome.PermanentFailure
    }
  }

  /** WorkManager 重试次数耗尽时由 Worker 调用，置为“需用户手动重试”状态 */
  suspend fun onRetriesExhausted(messageId: MessageId) {
    val task = messageRepository.getAttachmentProcessingTaskOrNull(messageId)
    markAttachmentTaskFailedUseCase(
      messageId = task?.messageId ?: messageId,
      stage = task?.lastErrorStage ?: AttachmentProcessingStage.CopyToSharedStorage,
      errorUserRetryable = true,
    )
  }
}