package top.fseasy.imlog.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import javax.inject.Inject
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.BackgroundTaskRunner

class AndroidBackgroundTaskRunner
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : BackgroundTaskRunner {

  override suspend fun scheduleAttachmentProcessing(messageId: MessageId) {
    val request =
        OneTimeWorkRequestBuilder<FinishSendAttachmentMessageWorker>()
            .setInputData(workDataOf(KEY_MESSAGE_ID to messageId.value))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(1))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

    // 使用 enqueueUniqueWork 按 messageId 去重，避免崩溃恢复/用户双击重试产生重复 Worker
    WorkManager.getInstance(context)
        .enqueueUniqueWork(
            "process_attachment_${messageId.value}",
            ExistingWorkPolicy.KEEP,
            request,
        )
  }
}
