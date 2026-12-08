package top.fseasy.imlog.data.commonmain.repository.entitymapper

import kotlin.time.Duration
import kotlin.time.Instant
import top.fseasy.imlog.data.media.metaresolver.MimeTypeUtils
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.LoadedDisplayName
import top.fseasy.imlog.domain.model.message.LoadedUsername
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageSender
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.QuotedMessage
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.domain.model.message.QuotedMessageSender
import top.fseasy.imlog.domain.model.message.TimelineMessage
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.sqldelight.GetPagedMessages as PagedMessageEntity

fun PagedMessageEntity.toDomain(
  pathPolicy: AttachmentPathPolicy,
  signInUserId: UserId,
  topicId: TopicId,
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
      quotedMessage =
          buildQuotedMessage(
              pathPolicy = pathPolicy,
              signInUserId = signInUserId,
              topicId = topicId,
          ),
      createdAt = created_at,
      content =
          buildMessageContent(
              pathPolicy = pathPolicy,
              signInUserId = signInUserId,
              topicId = topicId,
          ),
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
 * 子所以这样，是因为对 thumbnail 的 path，我们不考虑 cache 文件异步被删导致的 UI 渲染出问题：
 *
 * 1. UI 是基于此字段渲染的； db 字段的更新，会推送到 UI 侧，所以 UI 总是能拿到当前合法的path
 * 2. 在删除文件前，我们总是先向 db 插入新数据字段，所以 UI 能先一步拿到新字段更新，此时我们才会删文件；万一 UI 更新的延迟比后台删除更快， 我们会在后台删除前 delay
 *    一段时间，这基本可以消除大部分竞态
 * 3. 此外，UI 是用 memory cache，所以其实字段更新，ui 不一定会重新渲染
 */
private fun buildThumbnailPath(
  pathPolicy: AttachmentPathPolicy,
  messageType: MessageType,
  signInUserId: UserId,
  topicId: TopicId,
  messageTimestamp: Instant,
  thumbnailFilename: String?,
  rawFileSharedPersistedFilename: String? = null,
  rawFileCacheFilename: String? = null,
  rawFileFallbackSourcePath: AppManagedPathModel? = null,
): AppManagedPathModel? {

  val snapshot =
      pathPolicy.resolveMessageThumbnailPathSnapshot(
          messageType = messageType,
          signInUserId = signInUserId,
          topicId = topicId,
          messageTimestamp = messageTimestamp,
          thumbnailFilename = thumbnailFilename,
          rawFileSharedPersistedFilename = rawFileSharedPersistedFilename,
          rawFileCacheFilename = rawFileCacheFilename,
          rawFileFallbackSourcePath = rawFileFallbackSourcePath,
      )
  return pathPolicy.decideCurrentThumbnailPath(snapshot)
}

private fun PagedMessageEntity.buildQuotedMessage(
  pathPolicy: AttachmentPathPolicy,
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
  val senderName = buildSenderName(quoted_sender_name)

  val buildQuotedThumbnailPath = {
    buildThumbnailPath(
        pathPolicy = pathPolicy,
        messageType = this.type,
        signInUserId = signInUserId,
        topicId = topicId,
        messageTimestamp = quoted_created_at,
        thumbnailFilename = quoted_attachment_thumbnail_filename,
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
      sender = QuotedMessageSender(quoted_sender_id, senderName),
      createdAt = quoted_created_at,
      content = quotedContent,
  )
}

private fun PagedMessageEntity.buildMessageContent(
  pathPolicy: AttachmentPathPolicy,
  signInUserId: UserId,
  topicId: TopicId,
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
                    signInUserId = signInUserId,
                    topicId = topicId,
                    messageTimestamp = createdAt,
                    thumbnailFilename = quoted_attachment_thumbnail_filename,
                    rawFileSharedPersistedFilename = attachment_stored_filename,
                    rawFileCacheFilename = attachment_internal_cache_filename,
                    rawFileFallbackSourcePath = attachment_src_temporary_path,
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
                    signInUserId = signInUserId,
                    topicId = topicId,
                    messageTimestamp = createdAt,
                    thumbnailFilename = quoted_attachment_thumbnail_filename,
                    // Disable raw files in video condition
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
