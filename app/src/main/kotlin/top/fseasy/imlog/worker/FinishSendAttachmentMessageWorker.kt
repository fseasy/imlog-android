package top.fseasy.imlog.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import timber.log.Timber
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ProcessAttachmentOutcome
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ProcessAttachmentUseCase

@HiltWorker
class FinishSendAttachmentMessageWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    private val processAttachmentUseCase: ProcessAttachmentUseCase,
) : CoroutineWorker(appContext = context, workerParams) {

  override suspend fun doWork(): Result {
    val rawMessageId =
        inputData.getString(KEY_MESSAGE_ID)
            ?: return failureWithLog("InputData: missing $KEY_MESSAGE_ID")
    val messageId = MessageId(rawMessageId)

    return try {
      when (processAttachmentUseCase(messageId)) {
        ProcessAttachmentOutcome.Success -> Result.success()
        ProcessAttachmentOutcome.PermanentFailure ->
            failureWithLog("Permanent failure on $messageId")
        ProcessAttachmentOutcome.RetryableFailure -> {
          if (runAttemptCount >= DEFAULT_MAX_RETRIES) {
            processAttachmentUseCase.onRetriesExhausted(messageId)
            failureWithLog("Retries exhausted ($runAttemptCount) for $messageId")
          } else {
            Timber.w(
                "Retryable failure on $messageId, attempt=$runAttemptCount/$DEFAULT_MAX_RETRIES",
            )
            Result.retry()
          }
        }
      }
    } catch (e: Exception) {
      if (runAttemptCount >= DEFAULT_MAX_RETRIES) {
        processAttachmentUseCase.onRetriesExhausted(messageId)
        failureWithLog(e.message ?: "$e", throwable = e)
      } else {
        Timber.w(
            e,
            "Unexpected exception on $messageId, attempt=$runAttemptCount/$DEFAULT_MAX_RETRIES",
        )
        Result.retry()
      }
    }
  }
}
