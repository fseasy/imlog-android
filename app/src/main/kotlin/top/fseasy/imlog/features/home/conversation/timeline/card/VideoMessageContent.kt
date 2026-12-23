package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey
import top.fseasy.imlog.features.home.conversation.toOverlayItemKey
import top.fseasy.imlog.ui.components.StaticDurationText

@Composable
fun VideoMessageContent(
    messageId: MessageId,
    content: MessageContent.Video,
    modifier: Modifier = Modifier,
) {

  MediaThumbnailContent(
      content = content,
      coilCacheKey = toCoilThumbnailCacheKey(messageId),
      overlayItemKey = toOverlayItemKey(messageId),
      modifier = modifier,
  ) {
    // Play button
    Box(
        modifier = Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.48f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          imageVector = Icons.Default.PlayArrow,
          contentDescription = stringResource(R.string.term_media_play),
          tint = Color.White,
          modifier = Modifier.size(26.dp),
      )
    }

    // duration
    Box(
        modifier =
            Modifier.align(Alignment.BottomEnd)
                .padding(8.dp)
                .background(Color.Black.copy(alpha = 0.58f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
      StaticDurationText(
          duration = content.duration,
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
      )
    }
  }
}
