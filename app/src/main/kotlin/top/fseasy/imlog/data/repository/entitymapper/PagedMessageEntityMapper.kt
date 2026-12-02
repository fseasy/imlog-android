package top.fseasy.imlog.data.repository.entitymapper

import android.content.Context
import kotlin.time.Duration
import kotlin.time.Instant
import top.fseasy.imlog.R
import top.fseasy.imlog.data.util.MimeTypeUtils
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageSender
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.QuotedMessage
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.domain.model.message.QuotedMessageSender
import top.fseasy.imlog.domain.model.message.TimelineMessage
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathUseCase
import top.fseasy.imlog.sqldelight.GetPagedMessages as PagedMessageEntity

fun PagedMessageEntity.toDomain(
    context: Context,
    pathPolicy: AttachmentPathUseCase,
    signInUserId: UserId,
    topicId: TopicId,
): TimelineMessage {

  val sender =
      MessageSender(
          id = sender_id,
          name = sender_name ?: getFallbackSenderName(context, sender_id),
          avatarModel = sender_avatar ?: AvatarModel.Preset.default(),
      )

  return TimelineMessage(
      id = id,
      sender = sender,
      quotedMessage =
          buildQuotedMessage(
              context,
              pathPolicy = pathPolicy,
              signInUserId = signInUserId,
              topicId = topicId,
          ),
      createdAt = created_at,
      content =
          buildMessageContent(
              context = context,
              pathPolicy = pathPolicy,
              signInUserId = signInUserId,
              topicId = topicId,
          ),
  )
}

private fun getFallbackSenderName(context: Context, senderId: UserId?) =
    senderId?.value ?: context.getString(R.string.term_deleted_user)

private fun getFallbackDisplayFilename(context: Context) =
    context.getString(R.string.term_unknown_filename)

/**
 * Lookup in following priority:
 * 1. generated thumbnail
 * 2. raw file in shared
 * 3. raw file in source temporary uri (get when picking file)
 *
 * NOTE:
 * 1. we assume `source temporary uri` has the same life with `raw file in cache`, so we don't
 *    consider it anymore. What's more, if we introduce the cache file, we need the
 *    [top.fseasy.imlog.data.commonmain.media.MediaFileLeaseManager], it's much complex.
 * 2. for video, don't consider the raw file as it'll too big
 * 3. also for quoted-message, as when quoted, thumbnail missing should be rare
 *
 * @param rawFilePathFromSourceTemporary in thumbnail branch, it can only be
 *   [StoragePathModel.Shared], but here we just use the parent type
 */
private fun buildThumbnailPath(
    pathPolicy: AttachmentPathUseCase,
    signInUserId: UserId,
    topicId: TopicId,
    createdAt: Instant,
    thumbnailFilename: String?,
    rawFilenameInShared: String?,
    rawFilePathFromSourceTemporary: StoragePathModel?,
): StoragePathModel? {
  return if (thumbnailFilename != null) {
    pathPolicy.generateThumbnailPath(
        signInUserId = signInUserId,
        topicId = topicId,
        messageTimestamp = createdAt,
        filename = thumbnailFilename,
    )
  } else if (rawFilenameInShared != null) {
    pathPolicy.generateSharedPersistPath(
        signInUserId = signInUserId,
        topicId = topicId,
        messageTimestamp = createdAt,
        filename = rawFilenameInShared,
    )
  } else rawFilePathFromSourceTemporary
}

private fun PagedMessageEntity.buildQuotedMessage(
    context: Context,
    pathPolicy: AttachmentPathUseCase,
    signInUserId: UserId,
    topicId: TopicId,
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
  val senderName =
      quoted_sender_name
          ?: getFallbackSenderName(
              context,
              senderId = quoted_sender_id,
          )
  val createdAt = quoted_created_at
  val buildQuotedThumbnailPath = {
    buildThumbnailPath(
        pathPolicy = pathPolicy,
        signInUserId = signInUserId,
        topicId = topicId,
        createdAt = createdAt,
        thumbnailFilename = quoted_attachment_thumbnail_filename,
        rawFilenameInShared = null,
        rawFilePathFromSourceTemporary = null,
    )
  }
  val quotedContent =
      when (quoted_type) {
        MessageType.Text -> QuotedMessageContent.Text(text = quoted_text.orEmpty())
        MessageType.Image -> QuotedMessageContent.Image(buildQuotedThumbnailPath())
        MessageType.Video -> QuotedMessageContent.Video(buildQuotedThumbnailPath())
        MessageType.Audio,
        MessageType.GenericFile ->
            QuotedMessageContent.File(
                displayFilename =
                    quoted_attachment_display_filename ?: getFallbackDisplayFilename(context),
                mimeType = quoted_attachment_mime_type ?: MimeTypeUtils.getErrorDefaultMimeType(),
            )
        MessageType.Voice ->
            QuotedMessageContent.Voice(
                duration = quoted_attachment_duration ?: Duration.ZERO,
            )
      }
  return QuotedMessage.Matched(
      id = quoted_message_id,
      sender = QuotedMessageSender(quoted_sender_id, senderName),
      createdAt = createdAt,
      content = quotedContent,
  )
}

private fun PagedMessageEntity.buildMessageContent(
    context: Context,
    pathPolicy: AttachmentPathUseCase,
    signInUserId: UserId,
    topicId: TopicId,
): MessageContent {
  fun getAttachmentDisplayFilename() =
      attachment_display_filename ?: getFallbackDisplayFilename(context)

  val createdAt = created_at
  return when (type) {
    MessageType.Text -> MessageContent.Text(text = text.orEmpty())
    MessageType.Image ->
        MessageContent.Image(
            thumbnailPath =
                buildThumbnailPath(
                    pathPolicy = pathPolicy,
                    signInUserId = signInUserId,
                    topicId = topicId,
                    createdAt = createdAt,
                    thumbnailFilename = quoted_attachment_thumbnail_filename,
                    rawFilenameInShared = attachment_stored_filename,
                    rawFilePathFromSourceTemporary = attachment_src_temporary_path,
                ),
            width = attachment_width ?: 0,
            height = attachment_height ?: 0,
        )
    MessageType.Video ->
        MessageContent.Video(
            thumbnailPath =
                buildThumbnailPath(
                    pathPolicy = pathPolicy,
                    signInUserId = signInUserId,
                    topicId = topicId,
                    createdAt = createdAt,
                    thumbnailFilename = quoted_attachment_thumbnail_filename,
                    // Disable raw files in video condition
                    rawFilenameInShared = null,
                    rawFilePathFromSourceTemporary = null,
                ),
            width = attachment_width ?: 0,
            height = attachment_height ?: 0,
            duration = attachment_duration ?: Duration.ZERO,
            waveform = attachment_waveform ?: Waveform.EMPTY,
        )
    MessageType.Audio ->
        MessageContent.Audio(
            displayFilename = getAttachmentDisplayFilename(),
            duration = attachment_duration ?: Duration.ZERO,
            mimeType = attachment_mime_type ?: "audio/*",
            waveform = attachment_waveform ?: Waveform.EMPTY,
        )
    MessageType.Voice ->
        MessageContent.Voice(
            duration = attachment_duration ?: Duration.ZERO,
            waveform = attachment_waveform ?: Waveform.EMPTY,
        )
    MessageType.GenericFile ->
        MessageContent.GenericFile(
            displayFilename = getAttachmentDisplayFilename(),
            mimeType = attachment_mime_type ?: MimeTypeUtils.getErrorDefaultMimeType(),
            fileByteSize = attachment_file_bytes_size ?: 0L,
        )
  }
}
