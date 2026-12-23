package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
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

private const val VIDEO_PLAY_SIZE_DP = 44
private const val VIDEO_PLAY_ALPHA = 0.48f
private const val VIDEO_PLAY_ICON_DP = 26
private const val VIDEO_BADGE_MARGIN_DP = 8
private const val VIDEO_BADGE_ALPHA = 0.58f
private const val VIDEO_BADGE_INSET_X_DP = 6
private const val VIDEO_BADGE_INSET_Y_DP = 2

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
    Box(
        modifier =
            Modifier.size(VIDEO_PLAY_SIZE_DP.dp)
                .background(Color.Black.copy(alpha = VIDEO_PLAY_ALPHA), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          imageVector = Icons.Default.PlayArrow,
          contentDescription = stringResource(R.string.term_media_play),
          tint = Color.White,
          modifier = Modifier.size(VIDEO_PLAY_ICON_DP.dp),
      )
    }
    Box(
        modifier =
            Modifier.align(Alignment.BottomEnd)
                .padding(VIDEO_BADGE_MARGIN_DP.dp)
                .background(
                    Color.Black.copy(alpha = VIDEO_BADGE_ALPHA),
                    RoundedCornerShape(TimelineDefaults.ACTION_CORNER_DP.dp),
                )
                .padding(
                    horizontal = VIDEO_BADGE_INSET_X_DP.dp,
                    vertical = VIDEO_BADGE_INSET_Y_DP.dp,
                ),
    ) {
      StaticDurationText(
          duration = content.duration,
          style = TimelineTypography.Detail,
          color = Color.White,
      )
    }
  }
}
