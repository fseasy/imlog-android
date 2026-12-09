package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline

import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.StageResult

fun interface AttachmentProcessingStep {
  suspend fun execute(task: AttachmentProcessingTask): StageResult
}