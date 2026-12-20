package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import top.fseasy.imlog.data.commonmain.storage.FileLeaseManager
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep

class CleanupTaskStep(
    private val messageRepository: MessageRepository,
    private val globalLeaseManager: FileLeaseManager,
) : AttachmentProcessingStep {

  override val stage: AttachmentProcessingStage = AttachmentProcessingStage.Cleanup

  override suspend fun execute(task: AttachmentProcessingTask) {
    // 先删 DB 行，确保即使后续租约释放异常也不会触发整条流水线重试误伤已发消息
    messageRepository.deleteAttachmentProcessingTaskState(task.messageId)

    val internalCachePath = task.internalCachePath ?: return
    globalLeaseManager.requestDelete(internalCachePath)
  }
}
