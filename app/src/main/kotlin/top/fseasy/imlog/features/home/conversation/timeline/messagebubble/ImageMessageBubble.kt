package top.fseasy.imlog.features.home.conversation.timeline.messagebubble

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey
import top.fseasy.imlog.features.home.conversation.toOverlayItemKey
import top.fseasy.imlog.ui.commonmain.CoilMediaInputModel

@Composable
fun ImageMessageBubble(
    messageId: MessageId,
    content: MessageContent.Image,
    modifier: Modifier = Modifier,
) {
  val model =
      content.thumbnailPath?.let {
        CoilMediaInputModel(
            cacheKey = toCoilThumbnailCacheKey(messageId),
            path = it,
        )
      }
  MediaThumbnailBubble(
      model = model,
      content = content,
      overlayItemKey = toOverlayItemKey(messageId),
      modifier = modifier,
  )
}
