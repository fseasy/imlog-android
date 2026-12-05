package top.fseasy.imlog.features.home.conversation.composer2.classic.quotedmsgbanner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey

@Composable
internal fun QuoteMediaThumbnail(
    cacheKey: String,
    thumbnailPath: StoragePathModel?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val imageRequest =
      remember(thumbnailPath, context, cacheKey) {
        ImageRequest.Builder(context)
            .data(thumbnailPath)
            .memoryCacheKey(cacheKey)
            .placeholderMemoryCacheKey(cacheKey)
            .build()
      }

  Box(
      modifier = modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
      contentAlignment = Alignment.Center,
  ) {
    AsyncImage(
        model = imageRequest,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        fallback = painterResource(R.drawable.icon_broken_image),
        error = painterResource(R.drawable.icon_error),
    )

    // 视频缩略图叠加一个小播放角标，便于和静态图片区分
    if (isVideo) {
      Box(
          modifier =
              Modifier.size(18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(12.dp),
        )
      }
    }
  }
}
