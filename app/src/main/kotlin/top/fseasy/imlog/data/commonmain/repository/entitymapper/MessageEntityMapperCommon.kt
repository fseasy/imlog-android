package top.fseasy.imlog.data.commonmain.repository.entitymapper

import kotlin.time.Duration
import kotlin.time.Instant
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.LoadedDisplayName
import top.fseasy.imlog.domain.model.message.LoadedUsername
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.QuotedMessage
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.domain.model.message.QuotedMessageSender
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy

internal fun buildSenderName(dbName: String?) =
    if (dbName != null) {
      LoadedUsername.Found(dbName)
    } else LoadedUsername.Deleted

internal fun buildDisplayName(dbName: String?) =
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
internal fun buildThumbnailPath(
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

/**
 * A general function for common use. Kotlin isn't a ducking type language, have to do this.
 *
 * To avoid unnecessary param passing, here we only share the build matched part.
 */
internal fun buildMatchedQuotedMessage(
    quotedMessageId: MessageId,
    quotedType: MessageType,
    quotedCreatedAt: Instant,
    quotedSenderId: UserId?,
    quotedSenderName: String?,
    quotedText: String?,
    quotedAttachmentDisplayFilename: String?,
    quotedAttachmentDuration: Duration?,
    quotedAttachmentMimeType: String?,
    quotedAttachmentThumbnailPath: AppManagedPathModel.Internal?,
): QuotedMessage.Matched {

  val senderName = buildSenderName(quotedSenderName)

  val quotedContent =
      when (quotedType) {
        MessageType.Text -> QuotedMessageContent.Text(text = quotedText.orEmpty())
        MessageType.Image -> QuotedMessageContent.Image(quotedAttachmentThumbnailPath)
        MessageType.Video -> QuotedMessageContent.Video(quotedAttachmentThumbnailPath)
        MessageType.Audio ->
            QuotedMessageContent.Audio(
                displayFilename = buildDisplayName(quotedAttachmentDisplayFilename),
                duration = quotedAttachmentDuration,
            )
        MessageType.GenericFile ->
            QuotedMessageContent.GenericFile(
                displayFilename = buildDisplayName(quotedAttachmentDisplayFilename),
                mimeType = quotedAttachmentMimeType,
            )
        MessageType.Voice ->
            QuotedMessageContent.Voice(
                duration = quotedAttachmentDuration,
            )
      }

  return QuotedMessage.Matched(
      id = quotedMessageId,
      sender = QuotedMessageSender(quotedSenderId, name = senderName),
      createdAt = quotedCreatedAt,
      content = quotedContent,
  )
}
