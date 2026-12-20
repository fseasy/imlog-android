package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline

import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask

interface AttachmentProcessingStep {
  val stage: AttachmentProcessingStage

  /**
   * Rule:
   * 1. 如果是不可重试的异常，抛出 [top.fseasy.imlog.domain.usecase.composer.sendattachment.PermanentStepException]
   * 2. 否则，可重试异常，直接抛出即可 => 由外部的
   *    [top.fseasy.imlog.domain.usecase.composer.sendattachment.ProcessAttachmentUseCase] 来记录
   *    failure stage
   * 3. 成功也不必返回内容
   */
  suspend fun execute(task: AttachmentProcessingTask)
}
