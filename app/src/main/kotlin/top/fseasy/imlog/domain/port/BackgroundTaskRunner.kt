package top.fseasy.imlog.domain.port

import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId

interface BackgroundTaskRunner {
  /** It may throw exceptions when schedule in rare condition */
  suspend fun scheduleAttachmentProcessing(messageId: MessageId)

  suspend fun scheduleDataMigration(userId: UserId, forceReplace: Boolean = false)
}
