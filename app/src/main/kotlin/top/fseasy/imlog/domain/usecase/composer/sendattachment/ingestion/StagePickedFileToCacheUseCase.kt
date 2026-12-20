package top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion

import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.withProvisionalFiles
import top.fseasy.imlog.domain.usecase.composer.sendattachment.PermanentStepException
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
  ) {
    val cachePath =
        attachmentPathPolicy.generateInternalCachePath(
            messageTimestamp,
            originalDisplayName = originalDisplayName,
        )

    storageRepository.withProvisionalFiles {
      val copyResult =
          storageRepository.copyFromUri(
              srcUriStr = srcUriStr,
              targetPath = cachePath,
          )
      track(copyResult.actualPath)

      val isSetSuccess =
          commitWithDb(copyResult.actualPath) {
            messageRepository.setAttachmentProcessingInternalCachePath(
                messageId = messageId,
                cachePath = copyResult.actualPath,
            )
          }

      if (!isSetSuccess) {
        throw PermanentStepException("Save internalCachePath affected 0 rows for $messageId")
      }
    }
  }
}
