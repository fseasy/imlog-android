package top.fseasy.imlog.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.BackgroundTaskRunner
import java.time.Duration
import javax.inject.Inject

class AndroidBackgroundTaskRunner
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : BackgroundTaskRunner {

  /**
   * @throws IllegalStateException - If worker isn't initialized properly. generally, it can't
   *   happen
   */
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

  override suspend fun scheduleDataMigration(userId: UserId, forceReplace: Boolean) {
    val request =
        OneTimeWorkRequestBuilder<MigrateLegacyDataWorker>()
            .setInputData(workDataOf(KEY_MIGRATION_USER_ID to userId.value))
            .build()
    val policy = if (forceReplace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
    WorkManager.getInstance(context)
        .enqueueUniqueWork("legacy_data_migration_${userId.value}", policy, request)
  }
}
