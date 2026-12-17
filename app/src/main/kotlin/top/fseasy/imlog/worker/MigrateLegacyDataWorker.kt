package top.fseasy.imlog.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import top.fseasy.imlog.R
import top.fseasy.imlog.data.storage.migration.AndroidStorageDataMigrationRunner
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.port.storage.DataMigrationStep

@HiltWorker
class MigrateLegacyDataWorker
@AssistedInject
internal constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val migrationRunner: AndroidStorageDataMigrationRunner,
) : CoroutineWorker(appContext = appContext, params = workerParams) {

  override suspend fun doWork(): Result {
    val rawUserId = inputData.getString(KEY_MIGRATION_USER_ID) ?: return Result.failure()
    val userId = UserId(rawUserId)

    ensureNotificationChannel()
    setForeground(createForegroundInfo(DataMigrationStep.CheckingEnvironment, 0, 0))

    return try {
      var lastNotifyMs = 0L
      val result =
          migrationRunner.executeInWorker(userId) { step, done, total ->
            val now = System.currentTimeMillis()
            if (now - lastNotifyMs >= 250L || (total > 0 && done == total)) {
              lastNotifyMs = now
              updateNotification(step, done, total)
            }
          }
      if (result.isSuccess) Result.success() else Result.failure()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      Result.failure()
    }
  }

  private fun createForegroundInfo(step: DataMigrationStep, done: Int, total: Int): ForegroundInfo {
    val notification = buildNotification(step, done, total)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(NOTIFICATION_ID, notification)
    }
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = applicationContext.getSystemService(NotificationManager::class.java)
      val channel =
          NotificationChannel(
              CHANNEL_ID,
              applicationContext.getString(R.string.notification_channel_migration_name),
              NotificationManager.IMPORTANCE_LOW,
          )
      manager.createNotificationChannel(channel)
    }
  }

  private fun updateNotification(step: DataMigrationStep, done: Int, total: Int) {
    val manager = applicationContext.getSystemService(NotificationManager::class.java)
    manager.notify(NOTIFICATION_ID, buildNotification(step, done, total))
  }

  private fun buildNotification(step: DataMigrationStep, done: Int, total: Int): Notification {
    val text = if (total > 0) "${stepLabel(step)} ($done/$total)" else stepLabel(step)
    return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(applicationContext.getString(R.string.migration_notification_title))
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(total, done, total <= 0)
        .build()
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
    const val CHANNEL_ID = "imlog_data_migration"
    const val NOTIFICATION_ID = 4001
  }
}

internal const val KEY_MIGRATION_USER_ID = "migration_user_id"
