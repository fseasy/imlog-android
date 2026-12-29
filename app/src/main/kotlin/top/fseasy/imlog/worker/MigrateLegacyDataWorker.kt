package top.fseasy.imlog.worker

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import top.fseasy.imlog.debugtools.FaultInjector
import top.fseasy.imlog.debugtools.FaultPoint
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import top.fseasy.imlog.worker.common.taskProgress
import top.fseasy.imlog.R
import top.fseasy.imlog.data.storage.migration.AndroidStorageDataMigrationRunner
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.policy.StaticNameSpec
import top.fseasy.imlog.domain.port.storage.DataMigrationStep

@HiltWorker
class MigrateLegacyDataWorker
@AssistedInject
internal constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val migrationRunner: AndroidStorageDataMigrationRunner,
) : CoroutineWorker(appContext = appContext, params = workerParams) {

  override suspend fun doWork(): Result = executeSafely {
    val rawUserId = inputData.getString(KEY_MIGRATION_USER_ID) ?: return@executeSafely Result.failure()
    val userId = UserId(rawUserId)

    WorkerNotificationHelper.ensureLowImportanceChannel(
        context = applicationContext,
        channelId = CHANNEL_ID,
        channelName = applicationContext.getString(R.string.notification_channel_migration_name),
    )
    FaultInjector.check(applicationContext, FaultPoint.WORK_FOREGROUND, id)
    setForeground(createForegroundInfo(DataMigrationStep.CheckingEnvironment, 0, 0))

    FaultInjector.check(applicationContext, FaultPoint.MIGRATION_EXECUTION, id)
    var lastNotifyMs = 0L
    val result =
        migrationRunner.executeInWorker(userId) { step, done, total ->
          val now = System.currentTimeMillis()
          if (now - lastNotifyMs >= 250L || (total > 0 && done == total)) {
            lastNotifyMs = now
            setProgressAsync(taskProgress(step.name, done, total))
            updateNotification(step, done, total)
          }
        }
    result.fold(
        onSuccess = { Result.success() },
        onFailure = { failureWithLog("Migration failed", it) },
    )
  }

  private fun createForegroundInfo(step: DataMigrationStep, done: Int, total: Int): ForegroundInfo {
    val notification = buildNotification(step, done, total)
    return WorkerNotificationHelper.createDataSyncForegroundInfo(
        notificationId = NOTIFICATION_ID,
        notification = notification,
    )
  }

  private fun updateNotification(step: DataMigrationStep, done: Int, total: Int) {
    val manager = applicationContext.getSystemService(NotificationManager::class.java)
    manager.notify(NOTIFICATION_ID, buildNotification(step, done, total))
  }

  private fun buildNotification(step: DataMigrationStep, done: Int, total: Int): Notification {
    val text = if (total > 0) "${stepLabel(step)} ($done/$total)" else stepLabel(step)
    return WorkerNotificationHelper.buildOngoingNotification(
        context = applicationContext,
        channelId = CHANNEL_ID,
        smallIconRes = R.mipmap.ic_launcher,
        title = applicationContext.getString(R.string.migration_notification_title),
        text = text,
        progressMax = total,
        progressCurrent = done,
        indeterminate = total <= 0,
    )
  }

  private fun stepLabel(step: DataMigrationStep): String =
      when (step) {
        DataMigrationStep.CheckingEnvironment ->
            applicationContext.getString(R.string.migration_step_checking)
        DataMigrationStep.PreparingTargetRoot ->
            applicationContext.getString(R.string.migration_step_preparing_root)
        DataMigrationStep.MigratingThumbnails ->
            applicationContext.getString(R.string.migration_step_thumbnails)
        DataMigrationStep.MigratingMessageMedia ->
            applicationContext.getString(R.string.migration_step_media)
        DataMigrationStep.CleaningUp ->
            applicationContext.getString(R.string.migration_step_cleaning)
      }

  private companion object {
    const val CHANNEL_ID = "${StaticNameSpec.APP_NAME}_data_migration"
    const val NOTIFICATION_ID = 4001
  }
}

internal const val KEY_MIGRATION_USER_ID = "migration_user_id"
