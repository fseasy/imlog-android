package top.fseasy.imlog.features.home.conversation

import top.fseasy.imlog.domain.model.message.MessageId

fun toMediaInputId(messageId: MessageId) = messageId.value

/** For OverlayLayout */
fun toOverlayItemKey(messageId: MessageId) = messageId.value

/** Used for Coil async memory reuse. We need to distinguish the thumbnail & fullscreen */
fun toCoilThumbnailCacheKey(messageId: MessageId) = "${messageId.value}_thumb"

fun toCoilFullScreenImageCacheKey(messageId: MessageId) = "${messageId.value}_fs"
