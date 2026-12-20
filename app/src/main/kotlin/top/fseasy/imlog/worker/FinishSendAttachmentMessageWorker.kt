package top.fseasy.imlog.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import top.fseasy.imlog.R
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.policy.StaticNameSpec
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ProcessAttachmentOutcome
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ProcessAttachmentUseCase

private const val ATTACHMENT_CHANNEL_ID = "${StaticNameSpec.APP_NAME}_ attachment_processing"
private const val ATTACHMENT_NOTIFICATION_ID = 2001

@HiltWorker
class FinishSendAttachmentMessageWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    private val processAttachmentUseCase: ProcessAttachmentUseCase,
) : CoroutineWorker(appContext = context, workerParams) {

  /** setExpedited 在 sdk 30 时会使用这个函数！在后续版本则不会 */
  override suspend fun getForegroundInfo(): ForegroundInfo {
    WorkerNotificationHelper.ensureLowImportanceChannel(
        context = applicationContext,
        channelId = ATTACHMENT_CHANNEL_ID,
        channelName = applicationContext.getString(R.string.notification_channel_attachment_name),
    )
    val notification =
        WorkerNotificationHelper.buildOngoingNotification(
            context = applicationContext,
            channelId = ATTACHMENT_CHANNEL_ID,
            smallIconRes = R.mipmap.ic_launcher,
            title = applicationContext.getString(R.string.notification_channel_attachment_title),
            text =
                applicationContext.getString(
                    R.string.notification_channel_attachment_processing_content,
                ),
            indeterminate = true,
        )
    return WorkerNotificationHelper.createDataSyncForegroundInfo(
        notificationId = ATTACHMENT_NOTIFICATION_ID,
        notification = notification,
    )
  }

  override suspend fun doWork(): Result {
    val rawMessageId =
        inputData.getString(KEY_MESSAGE_ID)
            ?: return failureWithLog("InputData: missing $KEY_MESSAGE_ID")
    val messageId = MessageId(rawMessageId)

    return try {
      when (val outcome = processAttachmentUseCase(messageId)) {
        ProcessAttachmentOutcome.Success -> Result.success()
        ProcessAttachmentOutcome.PermanentFailure ->
            failureWithLog("Permanent failure on $messageId")
        is ProcessAttachmentOutcome.RetryableFailure -> {
          if (runAttemptCount >= DEFAULT_MAX_RETRIES) {
            processAttachmentUseCase.onRetriesExhausted(messageId, outcome.failedStage)
            failureWithLog("Retries exhausted ($runAttemptCount) for $messageId")
          } else {
            KermitLoggers.bgTask.w {
              "Retryable failure on $messageId at ${outcome.failedStage}, attempt=$runAttemptCount/$DEFAULT_MAX_RETRIES"
            }
            Result.retry()
          }
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (runAttemptCount >= DEFAULT_MAX_RETRIES) {
        processAttachmentUseCase.onRetriesExhausted(
            messageId = messageId,
            failedStage = AttachmentProcessingStage.ReadingTask,
        )
        failureWithLog(e.message ?: "$e", throwable = e)
      } else {
        KermitLoggers.bgTask.w(e) {
          "Unexpected exception on $messageId, attempt=$runAttemptCount/$DEFAULT_MAX_RETRIES"
        }
        Result.retry()
      }
    }
  }
}
