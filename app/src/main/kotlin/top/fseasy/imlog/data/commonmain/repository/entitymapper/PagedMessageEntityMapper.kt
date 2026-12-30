package top.fseasy.imlog.data.commonmain.repository.entitymapper

import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageSender
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.QuotedMessage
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
      persisted = attachment_shared_file_path != null,
      quotedMessage = buildQuotedMessage(),
      createdAt = created_at,
      content = buildMessageContent(pathPolicy = pathPolicy),
  )
}

private fun PagedMessageEntity.buildQuotedMessage(): QuotedMessage? {
  if (quoted_message_id == null) {
    // No quoted message
    return null
  }

  if (quoted_type == null || quoted_created_at == null) {
    // NOT NULL fields. Null values here imply the quoted message was deleted, or corrupted
    // data.
    return QuotedMessage.Deleted
  }
  return buildMatchedQuotedMessage(
      quotedMessageId = quoted_message_id,
      quotedType = quoted_type,
      quotedCreatedAt = quoted_created_at,
      quotedSenderId = quoted_sender_id,
      quotedSenderName = quoted_sender_name,
      quotedText = quoted_text,
      quotedAttachmentDisplayFilename = quoted_attachment_display_filename,
      quotedAttachmentDuration = quoted_attachment_duration,
      quotedAttachmentMimeType = quoted_attachment_mime_type,
      quotedAttachmentThumbnailPath = quoted_attachment_thumbnail_path,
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
            caption = caption,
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
            caption = caption,
            asrPreview = asr_preview,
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
            caption = caption,
            asrPreview = asr_preview,
            displayFilename = getAttachmentDisplayFilename(),
            duration = attachment_duration,
            mimeType = attachment_mime_type,
            waveform = attachment_waveform,
        )
    MessageType.Voice ->
        MessageContent.Voice(
            caption = caption,
            asrPreview = asr_preview,
            duration = attachment_duration,
            waveform = attachment_waveform,
        )
    MessageType.GenericFile ->
        MessageContent.GenericFile(
            caption = caption,
            displayFilename = getAttachmentDisplayFilename(),
            mimeType = attachment_mime_type,
            fileByteSize = attachment_file_bytes_size,
        )
  }
}
