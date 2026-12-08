package top.fseasy.imlog.domain.usecase.pathpolicy

import kotlin.time.Instant
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UserId

/**
 * It must be lightweight enough as it will be used in VoiceDraft domain-data mapping logic. so we
 * extract it as a single usecase.
 *
 * NOT singleton yet as it's relatively not-common.
 */
class VoiceDraftPathPolicy(
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val storagePathPolicy: StoragePathPolicy,
) {
  /**
   * VoiceDraft file location follows the attachment path rule. Since it's related to the attachment
   * processing flow, put it here to keep things cohesive.
   */
  fun newVoiceDraftPath(
      userId: UserId,
      messageTimestamp: Instant,
      audioFileExtension: String,
  ): AppManagedPathModel.Internal {
    val filename =
        attachmentPathPolicy.generateInternalFilename(
            messageTimestamp,
            "voice${audioFileExtension}",
        )
    return attachmentPathPolicy.generateInternalCachePath(userId, filename)
  }

  fun restoreDraftPath(userId: UserId, filename: String) =
      attachmentPathPolicy.generateInternalCachePath(userId, filename)

  /**
   * We just copy(move) the broken audio to the shared storage, so user can keep it by themselves.
   */
  fun newQuarantinePath(userId: UserId, filename: String): AppManagedPathModel.Shared {
    return storagePathPolicy.buildQuarantinePath(userId, filename)
  }

  companion object {
    fun getRestorableDraftFilename(draftPath: AppManagedPathModel.Internal): String =
        draftPath.fullRelativePath.last() // assert it's valid
  }
}
