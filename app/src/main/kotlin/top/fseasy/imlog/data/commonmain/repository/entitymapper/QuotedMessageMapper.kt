package top.fseasy.imlog.data.commonmain.repository.entitymapper

import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.QuotedMessage
import top.fseasy.imlog.sqldelight.GetQuotedMessageSnapshot as GetQuotedMessageEntity

/** here we only process Matched condition. DELETE/null should be processed inside the parent */
internal fun GetQuotedMessageEntity.toMatchedDomain(messageId: MessageId): QuotedMessage.Matched {
  return buildMatchedQuotedMessage(
      quotedMessageId = messageId,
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
