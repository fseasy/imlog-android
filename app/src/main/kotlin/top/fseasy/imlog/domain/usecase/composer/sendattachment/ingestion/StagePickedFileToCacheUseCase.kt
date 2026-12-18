package top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion

import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import javax.inject.Inject
import kotlin.time.Instant

class StagePickedFileToCacheUseCase
@Inject
constructor(
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val storageRepository: StorageRepository,
    private val messageRepository: MessageRepository,
) {

  /** 把外部选择的 [srcUriStr] 拷贝进 internal cache 并落库 */
  suspend operator fun invoke(
      messageId: MessageId,
      userId: UserId,
      srcUriStr: UriStr,
      messageTimestamp: Instant,
      originalDisplayName: String?,
  ): StageResult {
    val cachePath =
        attachmentPathPolicy.generateInternalCachePath(
            messageTimestamp,
            originalDisplayName = originalDisplayName,
        )

    val copyResult = runSuspendCatching {
      storageRepository.copyFromUri(
          srcUriStr = srcUriStr,
          targetPath = cachePath,
      )
    }
        .getOrElse { e ->
          return StageResult.Failure(
              stage = AttachmentProcessingStage.CopyExternalToInternalCache,
              retryable =
                  (e as? StorageException)?.let(::isSrcToInternalCopyErrorRetriable) ?: false,
              cause = e,
          )
        }

    val isSetSuccess = runSuspendCatching {
      messageRepository.setAttachmentProcessingInternalCachePath(
          messageId = messageId,
          cachePath = copyResult.actualPath,
      )
    }
        .getOrElse { e ->
          KermitLoggers.usecase.w(e) { "Save internal cache path failed for $messageId" }
          return StageResult.Failure(
              stage = AttachmentProcessingStage.PersistState,
              retryable = true,
              cause = e,
          )
        }

    return if (isSetSuccess) {
      StageResult.Success
    } else {
      StageResult.Failure(
          stage = AttachmentProcessingStage.PersistState,
          retryable = false,
          cause = IllegalStateException("Save InternalCachePath db run ok, while no affected rows"),
      )
    }
  }

  private fun isSrcToInternalCopyErrorRetriable(cause: StorageException): Boolean =
      when (cause) {
        is StorageException.RootUnavailable,
        is StorageException.InvalidPath,
        is StorageException.NotFound,
        is StorageException.PermissionDenied -> false
        is StorageException.IoFailed -> true
      }
}
