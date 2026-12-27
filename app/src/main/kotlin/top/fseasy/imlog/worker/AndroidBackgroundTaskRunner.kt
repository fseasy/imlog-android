package top.fseasy.imlog.worker

import androidx.work.BackoffPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.BackgroundTaskRunner
import top.fseasy.imlog.domain.port.task.BackgroundTaskState
import top.fseasy.imlog.worker.common.WorkScheduler
import java.time.Duration
import javax.inject.Inject

class AndroidBackgroundTaskRunner
@Inject
constructor(
    private val scheduler: WorkScheduler,
) : BackgroundTaskRunner {

  override suspend fun scheduleAttachmentProcessing(messageId: MessageId) {
    val request =
        OneTimeWorkRequestBuilder<FinishSendAttachmentMessageWorker>()
            .setInputData(workDataOf(KEY_MESSAGE_ID to messageId.value))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(1))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

    // 使用 enqueueUniqueWork 按 messageId 去重，避免崩溃恢复/用户双击重试产生重复 Worker
    scheduler.enqueueUnique("process_attachment_${messageId.value}", request)
  }

  override fun scheduleDataMigration(userId: UserId): Flow<BackgroundTaskState> {
    val request =
        OneTimeWorkRequestBuilder<MigrateLegacyDataWorker>()
            .setInputData(workDataOf(KEY_MIGRATION_USER_ID to userId.value))
            .build()
    return scheduler.enqueueOrResume("legacy_data_migration_${userId.value}", request)
  }
}
