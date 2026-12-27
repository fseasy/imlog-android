package top.fseasy.imlog.domain.port

import kotlinx.coroutines.flow.Flow
import top.fseasy.imlog.domain.port.task.BackgroundTaskState
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId

interface BackgroundTaskRunner {
  /** It may throw exceptions when schedule in rare condition */
  suspend fun scheduleAttachmentProcessing(messageId: MessageId)

  fun scheduleDataMigration(userId: UserId): Flow<BackgroundTaskState>
}
