package top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate

import kotlinx.coroutines.CancellationException
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.MessageRepository
import javax.inject.Inject

class MarkAttachmentTaskFailedUseCase
@Inject
constructor(
    private val messageRepository: MessageRepository,
) {

  /**
   * insert failure to db, without throwing exception.
   *
   * @throws CancellationException
   */
  suspend operator fun invoke(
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
      KermitLoggers.usecase.w(e) { "Failed to persist processing failure for $messageId" }
    }
  }
}
