package top.fseasy.imlog.data.repository.entitymapper

import android.content.Context
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.player.AttachmentPlaybackInfo
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathUseCase
import top.fseasy.imlog.sqldelight.GetAttachmentMessagePlaybackInfo as AttachmentMessagePlaybackInfoEntity

fun AttachmentMessagePlaybackInfoEntity.toDomain(
    messageId: MessageId,
    pathPolicy: AttachmentPathUseCase,
    signInUserId: UserId,
    topicId: TopicId,
): AttachmentPlaybackInfo? {
  val validDuration = duration ?: return null
  if (raw_filename == null && internal_cache_filename == null && src_temporary_path == null)
      return null

  val sharedPath = raw_filename?.let { name ->
    pathPolicy.generateSharedPersistPath(
        signInUserId = signInUserId,
        topicId = topicId,
        messageTimestamp = created_at,
        filename = name,
    )
  }
  val internalPath = internal_cache_filename?.let { name ->
    pathPolicy.generateInternalCachePath(
        signInUserId = signInUserId,
        cacheFilename = name,
    )
  }

  return AttachmentPlaybackInfo(
      messageId = messageId,
      duration = validDuration,
      mimeType = mime_type,
      sharedPath = sharedPath,
      internalPath = internalPath,
      sourcePath = src_temporary_path,
  )
}
