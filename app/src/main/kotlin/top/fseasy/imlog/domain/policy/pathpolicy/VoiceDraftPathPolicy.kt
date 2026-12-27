package top.fseasy.imlog.domain.policy.pathpolicy

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import top.fseasy.imlog.domain.model.AppManagedPathModel

/**
 * It must be lightweight enough as it will be used in VoiceDraft domain-data mapping logic. so we
 * extract it as a single usecase.
 *
 * NOT singleton yet as it's relatively not-common.
 */
class VoiceDraftPathPolicy(
    private val storagePathPolicy: StoragePathPolicy,
) {
  /**
   * VoiceDraft file location follows the attachment path rule. Since it's related to the attachment
   * processing flow, put it here to keep things cohesive.
   */
  fun newVoiceDraftPath(
      messageTimestamp: Instant,
      audioFileExtension: String,
  ): AppManagedPathModel.Internal {
    val filename =
        storagePathPolicy.buildUserFriendlyTimestampedFilename(
            "voice-note$audioFileExtension",
            timestamp = messageTimestamp,
            tz = TimeZone.currentSystemDefault(),
            includeSequence = true,
        )
    return storagePathPolicy.buildDraftPath(filename)
  }

  /**
   * We just copy(move) the broken audio to the shared storage, so user can keep it by themselves.
   */
  fun newQuarantinePath(filename: String): AppManagedPathModel.Shared {
    return storagePathPolicy.buildQuarantinePath(filename)
  }
}
