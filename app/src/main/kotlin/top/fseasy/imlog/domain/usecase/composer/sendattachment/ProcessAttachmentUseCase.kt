package top.fseasy.imlog.domain.usecase.composer.sendattachment

import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentPipelineFactory
import top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate.MarkAttachmentTaskFailedUseCase
import kotlin.coroutines.cancellation.CancellationException

sealed interface ProcessAttachmentOutcome {
  data object Success : ProcessAttachmentOutcome

  data class RetryableFailure(
      val failedStage: AttachmentProcessingStage,
  ) : ProcessAttachmentOutcome

  data object PermanentFailure : ProcessAttachmentOutcome
}

/** 该类会在 backgroundTaskRunner 中运行。 */
class ProcessAttachmentUseCase(
    private val messageRepository: MessageRepository,
    private val pipelineFactory: AttachmentPipelineFactory,
    private val markAttachmentTaskFailedUseCase: MarkAttachmentTaskFailedUseCase,
) {

  suspend operator fun invoke(messageId: MessageId): ProcessAttachmentOutcome {
    val initialTask =
        try {
          messageRepository.getAttachmentProcessingTaskOrNull(messageId)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          KermitLoggers.usecase.w(e) { "Failed to load task state for $messageId" }
          return ProcessAttachmentOutcome.RetryableFailure(AttachmentProcessingStage.ReadingTask)
        } ?: return ProcessAttachmentOutcome.Success // null -> already deleted, return

    val steps = pipelineFactory.createSteps(initialTask.messageType)

    // 即使重试，也是从 pipeline 第一步开始的——每步里面会有幂等跳过，若成功则直接跳过。这样就不必在这里去 skip 了
    for (step in steps) {
      val currentTask =
          try {
            messageRepository.getAttachmentProcessingTaskOrNull(messageId)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            KermitLoggers.usecase.w(e) {
              "Failed to reload task state before ${step.stage} for $messageId"
            }
            return ProcessAttachmentOutcome.RetryableFailure(AttachmentProcessingStage.ReadingTask)
          } ?: return ProcessAttachmentOutcome.Success

      try {
        step.execute(currentTask)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        val failedStage = (e as? PermanentStepException)?.overrideStage ?: step.stage
        if (e.isAttachmentStepRetryable()) {
          KermitLoggers.usecase.w(e) { "Retryable failure at $failedStage for $messageId" }
          return ProcessAttachmentOutcome.RetryableFailure(failedStage)
        } else {
          KermitLoggers.usecase.w(e) { "Permanent failure at $failedStage for $messageId" }
          markAttachmentTaskFailedUseCase(
              messageId = messageId,
              stage = failedStage,
              errorUserRetryable = false,
          )
          return ProcessAttachmentOutcome.PermanentFailure
        }
      }
    }

    KermitLoggers.usecase.d { "Attachment processing finished successfully for $messageId" }
    return ProcessAttachmentOutcome.Success
  }

  /** 后台任务重试次数耗尽时调用，置为“需用户手动重试”状态 */
  suspend fun onRetriesExhausted(
      messageId: MessageId,
      failedStage: AttachmentProcessingStage,
  ) {
    markAttachmentTaskFailedUseCase(
        messageId = messageId,
        stage = failedStage,
        errorUserRetryable = true,
    )
  }
}
