package top.fseasy.imlog.data.commonmain.repository.entitymapper

import top.fseasy.imlog.domain.media.AttachmentFile
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.AttachmentPlaybackMeta
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.sqldelight.GetAttachmentPlaybackMeta as AttachmentPlaybackMetaEntity

fun AttachmentPlaybackMetaEntity.toDomain(
  pathPolicy: AttachmentPathPolicy,
  signInUserId: UserId,
): AttachmentFile<AttachmentPlaybackMeta>? {
  val validDuration = duration ?: return null
  val metadata =
      AttachmentPlaybackMeta(
          duration = validDuration,
          mimeType = mime_type,
      )
  val pathSnapshot =
      pathPolicy.resolveMessageAttachmentPathSnapshot(
          signInUserId = signInUserId,
          topicId = topic_id,
          messageTimestamp = created_at,
          sharedPersistFilename = raw_filename,
          cacheFilename = internal_cache_filename,
          fallbackSourcePath = src_temporary_path,
      ) ?: return null

  return AttachmentFile(
      paths = pathSnapshot,
      metadata = metadata,
  )
}
