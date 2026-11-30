package top.fseasy.imlog.domain.usecase.composer.sendattachment

import top.fseasy.imlog.domain.model.message.MessageType

/** Helper function to map mimetype to MessageType. Mainly for GenericFile */
fun fileMimeTypeToMessageType(mimeType: String): MessageType.Attachment =
    if (mimeType.startsWith("video")) {
      MessageType.Video
    } else if (mimeType.startsWith("audio")) {
      MessageType.Audio
    } else if (mimeType.startsWith("image")) {
      MessageType.Image
    } else MessageType.GenericFile
