package top.fseasy.imlog.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo

internal object WorkerNotificationHelper {

  fun ensureLowImportanceChannel(
      context: Context,
      channelId: String,
      channelName: String,
  ) {
    val manager = context.getSystemService(NotificationManager::class.java)
    val channel =
        NotificationChannel(
            channelId,
            channelName,
            NotificationManager.IMPORTANCE_LOW,
        )
    manager.createNotificationChannel(channel)
  }

  fun buildOngoingNotification(
      context: Context,
      channelId: String,
      smallIconRes: Int,
      title: String,
      text: String,
      progressMax: Int = 0,
      progressCurrent: Int = 0,
      indeterminate: Boolean = false,
  ): Notification =
      NotificationCompat.Builder(context, channelId)
          .setSmallIcon(smallIconRes)
          .setContentTitle(title)
          .setContentText(text)
          .setOngoing(true)
          .setOnlyAlertOnce(true)
          .apply {
            if (progressMax > 0 || indeterminate) {
              setProgress(progressMax, progressCurrent, indeterminate)
            }
          }
          .build()

  fun createDataSyncForegroundInfo(
      notificationId: Int,
      notification: Notification,
  ): ForegroundInfo =
      ForegroundInfo(
          notificationId,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
      )
}
