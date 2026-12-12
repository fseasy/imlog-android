package top.fseasy.imlog.data.commonmain.repository.entitymapper

import kotlin.time.Duration
import top.fseasy.imlog.data.storage.metaresolver.MimeTypeUtils
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.LoadedDisplayName
import top.fseasy.imlog.domain.model.message.LoadedUsername
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageSender
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.QuotedMessage
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.domain.model.message.QuotedMessageSender
import top.fseasy.imlog.domain.model.message.TimelineMessage
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.sqldelight.GetPagedMessages as PagedMessageEntity

fun PagedMessageEntity.toDomain(
    pathPolicy: AttachmentPathPolicy,
): TimelineMessage {

  val sender =
      MessageSender(
          id = sender_id,
          name = buildSenderName(sender_name),
          avatarModel = sender_avatar ?: AvatarModel.Preset.default(),
      )

  return TimelineMessage(
      id = id,
      sender = sender,
      quotedMessage = buildQuotedMessage(pathPolicy = pathPolicy),
      createdAt = created_at,
      content = buildMessageContent(pathPolicy = pathPolicy),
  )
}

private fun buildSenderName(dbName: String?) =
    if (dbName != null) {
      LoadedUsername.Found(dbName)
    } else LoadedUsername.Deleted

private fun buildDisplayName(dbName: String?) =
    if (!dbName.isNullOrEmpty()) {
      LoadedDisplayName.Valid(dbName)
    } else {
      LoadedDisplayName.Empty
    }

/**
 * A shared function to build thumbnail both for QuotedContent & Content. So don't put it as ext
 * function.
 *
 * NOTE: We only return one valid path. Following the policy
 * - first build the path snapshot,
 * - then decide the final path
 *
 * 之所以这样，是因为对 thumbnail 的 path，我们不考虑 cache 文件异步被删导致的 UI 渲染出问题, 见
 * [ARD/NO.03](/design/ADR/NO.03-message-attachment-cache-file-lease.md)
 */
private fun buildThumbnailPath(
    pathPolicy: AttachmentPathPolicy,
    messageType: MessageType,
    thumbnailPath: AppManagedPathModel.Internal?,
    rawFileSharedPersistedPath: AppManagedPathModel.Shared? = null,
    rawFileInternalCachePath: AppManagedPathModel.Internal? = null,
    rawFileFallbackSourceUriStr: UriStr? = null,
): AppUniformPathModel? {

  val snapshot =
      pathPolicy.resolveThumbnailPathSnapshot(
          messageType = messageType,
          thumbnailPath = thumbnailPath,
          rawFileSharedPersistedPath = rawFileSharedPersistedPath,
          rawFileInternalCachePath = rawFileInternalCachePath,
          rawFileFallbackSourceUriStr = rawFileFallbackSourceUriStr,
      )
  return pathPolicy.decideCurrentThumbnailPath(snapshot)
}

private fun PagedMessageEntity.buildQuotedMessage(
    pathPolicy: AttachmentPathPolicy,
): QuotedMessage? {
  if (quoted_message_id == null) {
    // No quoted message
    return null
  }

  if (quoted_type == null || quoted_created_at == null) {
    // NOT NULL fields. Null values here imply the quoted message was deleted, or corrupted
    // data.
    return QuotedMessage.Deleted
  }
  val senderName = buildSenderName(quoted_sender_name)

  val buildQuotedThumbnailPath = {
    buildThumbnailPath(
        pathPolicy = pathPolicy,
        messageType = quoted_type,
        thumbnailPath = quoted_attachment_thumbnail_path,
    )
  }
  val quotedContent =
      when (quoted_type) {
        MessageType.Text -> QuotedMessageContent.Text(text = quoted_text.orEmpty())
        MessageType.Image -> QuotedMessageContent.Image(buildQuotedThumbnailPath())
        MessageType.Video -> QuotedMessageContent.Video(buildQuotedThumbnailPath())
        MessageType.Audio ->
            QuotedMessageContent.Audio(
                displayFilename = buildDisplayName(quoted_attachment_display_filename),
                duration = quoted_attachment_duration ?: Duration.ZERO,
            )
        MessageType.GenericFile ->
            QuotedMessageContent.GenericFile(
                displayFilename = buildDisplayName(quoted_attachment_display_filename),
                mimeType = quoted_attachment_mime_type ?: MimeTypeUtils.getErrorDefaultMimeType(),
            )
        MessageType.Voice ->
            QuotedMessageContent.Voice(
                duration = quoted_attachment_duration ?: Duration.ZERO,
            )
      }
  return QuotedMessage.Matched(
      id = quoted_message_id,
      sender = QuotedMessageSender(quoted_sender_id, name = senderName),
      createdAt = quoted_created_at,
      content = quotedContent,
  )
}

private fun PagedMessageEntity.buildMessageContent(
    pathPolicy: AttachmentPathPolicy,
): MessageContent {
  fun getAttachmentDisplayFilename() = buildDisplayName(attachment_display_filename)

  val createdAt = created_at
  return when (type) {
    MessageType.Text -> MessageContent.Text(text = text.orEmpty())
    MessageType.Image ->
        MessageContent.Image(
            thumbnailPath =
                buildThumbnailPath(
                    pathPolicy = pathPolicy,
                    messageType = type,
                    thumbnailPath = attachment_thumbnail_path,
                    rawFileSharedPersistedPath = attachment_shared_file_path,
                    rawFileInternalCachePath = attachment_internal_cache_file_path,
                    rawFileFallbackSourceUriStr = attachment_external_uri_str,
                ),
            width = attachment_width ?: 0,
            height = attachment_height ?: 0,
        )
    MessageType.Video ->
        MessageContent.Video(
            thumbnailPath =
                buildThumbnailPath(
                    pathPolicy = pathPolicy,
                    messageType = type,
                    thumbnailPath = attachment_thumbnail_path,
                    // Disable raw files in video condition
                ),
            width = attachment_width,
            height = attachment_height,
            duration = attachment_duration,
            waveform = attachment_waveform,
        )
    MessageType.Audio ->
        MessageContent.Audio(
            displayFilename = getAttachmentDisplayFilename(),
            duration = attachment_duration,
            mimeType = attachment_mime_type,
            waveform = attachment_waveform,
        )
    MessageType.Voice ->
        MessageContent.Voice(
            duration = attachment_duration,
            waveform = attachment_waveform,
        )
    MessageType.GenericFile ->
        MessageContent.GenericFile(
            displayFilename = getAttachmentDisplayFilename(),
            mimeType = attachment_mime_type,
            fileByteSize = attachment_file_bytes_size,
        )
  }
}
