package top.fseasy.imlog.domain.repository

import top.fseasy.imlog.domain.model.message.MessageId

interface BackgroundTaskRunner {
  suspend fun scheduleAttachmentProcessing(messageId: MessageId)
}
