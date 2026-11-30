package top.fseasy.imlog.domain.repository

import top.fseasy.imlog.domain.usecase.composer.sendattachment.FinishSendAttachmentMessagePayload

interface BackgroundTaskRunner {
  suspend fun finishSendAttachmentMessage(
    payload: FinishSendAttachmentMessagePayload,
  )
}
