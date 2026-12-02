package top.fseasy.imlog.data.repository.entitymapper

import top.fseasy.imlog.domain.media.AttachmentFile
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.AttachmentPlaybackMeta
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathUseCase
import top.fseasy.imlog.sqldelight.GetAttachmentPlaybackMeta as AttachmentPlaybackMetaEntity

fun AttachmentPlaybackMetaEntity.toDomain(
    messageId: MessageId,
    pathPolicy: AttachmentPathUseCase,
    signInUserId: UserId,
): AttachmentFile<AttachmentPlaybackMeta>? {
  val validDuration = duration ?: return null
  val metadata =
      AttachmentPlaybackMeta(
          messageId = messageId,
          duration = validDuration,
          mimeType = mime_type,
      )
  val pathSnapshot =
      pathPolicy.resolvePlaybackPathSnapshot(
          signInUserId = signInUserId,
          topicId = topic_id,
          messageTimestamp = created_at,
          sharedFilename = raw_filename,
          cacheFilename = internal_cache_filename,
          fallbackSourcePath = src_temporary_path,
      ) ?: return null

  return AttachmentFile(
      paths = pathSnapshot,
      metadata = metadata,
  )
}
