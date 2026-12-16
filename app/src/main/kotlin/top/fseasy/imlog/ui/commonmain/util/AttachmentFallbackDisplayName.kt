package top.fseasy.imlog.ui.commonmain.util

import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.ui.commonmain.model.MimeCategory
import top.fseasy.imlog.ui.commonmain.model.resolveMimeCategory

fun buildAttachmentFallbackDisplayName(
    messageType: MessageType.Attachment,
    mimeType: String?,
    resolveNameOnMimeCategory: (MimeCategory) -> String,
): String {
  val category = resolveFallbackMimeCategory(messageType, mimeType)
  return resolveNameOnMimeCategory(category)
}

fun resolveFallbackMimeCategory(
    messageType: MessageType.Attachment,
    mimeType: String?,
): MimeCategory =
    when (messageType) {
      MessageType.Image -> MimeCategory.IMAGE
      MessageType.Video -> MimeCategory.VIDEO
      MessageType.Audio,
      MessageType.Voice -> MimeCategory.AUDIO
      MessageType.GenericFile -> resolveMimeCategory(mimeType)
    }
