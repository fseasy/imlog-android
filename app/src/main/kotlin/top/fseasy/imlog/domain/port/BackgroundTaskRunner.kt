package top.fseasy.imlog.domain.port

import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId

interface BackgroundTaskRunner {
  suspend fun scheduleAttachmentProcessing(messageId: MessageId)
  suspend fun scheduleDataMigration(userId: UserId, forceReplace: Boolean = false)
}
