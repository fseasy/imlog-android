package top.fseasy.imlog.domain.usecase.composer.sendattachment

import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask

/**
 * 附件处理步骤中明确不可自动重试的异常（数据缺失、消息已删等）。
 *
 * @param overrideStage 需跨阶段归因时显式指定（如缺少内部缓存需归因到
 *   [AttachmentProcessingStage.CopyExternalToInternalCache]）；为 null 时默认归属当前 step.stage。
 */
class PermanentStepException(
    message: String,
    val overrideStage: AttachmentProcessingStage? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

internal fun AttachmentProcessingTask.requireInternalCachePath(): AppManagedPathModel.Internal =
    internalCachePath
        ?: throw PermanentStepException(
            message = "internalCachePath is null when background task runs for $messageId",
            overrideStage = AttachmentProcessingStage.CopyExternalToInternalCache,
        )

internal fun Throwable.isAttachmentStepRetryable(): Boolean =
    when (this) {
      is PermanentStepException -> false
      is StorageException ->
          when (this) {
            is StorageException.RootUnavailable,
            is StorageException.InvalidPath,
            is StorageException.NotFound,
            is StorageException.PermissionDenied -> false
            is StorageException.IoFailed -> true
          }
      else -> true
    }
