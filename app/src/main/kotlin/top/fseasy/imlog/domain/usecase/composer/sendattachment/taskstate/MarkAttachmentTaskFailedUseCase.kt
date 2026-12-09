package top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate

import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.MessageRepository

class MarkAttachmentTaskFailedUseCase
@Inject
constructor(
  private val messageRepository: MessageRepository,
) {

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
      Timber.e(e, "Failed to persist processing failure for $messageId")
    }
  }
}