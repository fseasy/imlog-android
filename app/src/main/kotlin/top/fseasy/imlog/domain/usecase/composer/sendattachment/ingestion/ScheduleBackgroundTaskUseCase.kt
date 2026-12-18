package top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion

import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.BackgroundTaskRunner
import top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate.MarkAttachmentTaskFailedUseCase

/** @throws kotlin.coroutines.cancellation.CancellationException */
class ScheduleBackgroundTaskUseCase(
    private val backgroundTaskRunner: BackgroundTaskRunner,
    private val markAttachmentTaskFailedUseCase: MarkAttachmentTaskFailedUseCase,
) {

  /**
   * if enqueue worker failed, will mark task failure and return without throwing exception
   *
   * @throws kotlin.coroutines.cancellation.CancellationException the other exception will be
   *   swallowed
   */
  suspend operator fun invoke(messageId: MessageId) {
    runSuspendCatching {
      backgroundTaskRunner.scheduleAttachmentProcessing(messageId)
    }
        .onFailure { e ->
          KermitLoggers.usecase.w(e) { "Failed to schedule background processing attachment task" }
          markAttachmentTaskFailedUseCase(
              messageId = messageId,
              stage = AttachmentProcessingStage.EnqueueBackgroundTask,
              errorUserRetryable = true,
          )
        }
  }
}
