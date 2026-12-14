package top.fseasy.imlog.ui.components.avatar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil3.compose.AsyncImage
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.PresetAvatar
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.ui.mapper.toDrawableRes

@Composable
fun AvatarImage(
    model: AvatarModel<PresetAvatar>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
  val baseModifier = modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)

  when (model) {
    is AvatarModel.Preset -> {
      Image(
          painter = painterResource(id = model.value.toDrawableRes()),
          contentDescription = contentDescription,
          modifier = baseModifier,
          contentScale = ContentScale.Crop,
      )
    }
    is AvatarModel.StorageFile -> {
      AsyncImage(
          model = model.path, // 直接给 [CoilFetcherOnUniformPath] 处理; 已经定义好了 keyer, 所以自动缓存
          contentDescription = contentDescription,
          modifier = baseModifier,
          contentScale = ContentScale.Crop,
      )
    }
  }
}

@Composable
fun UserAvatarImage(
    model: UserAvatarModel,
    modifier: Modifier = Modifier,
    contentDescription: String? = "User Avatar",
) {
  AvatarImage(
      model = model,
      contentDescription = contentDescription,
      modifier = modifier,
  )
}

@Composable
fun TopicAvatarImage(
    model: TopicAvatarModel,
    modifier: Modifier = Modifier,
    contentDescription: String? = "Topic Avatar",
) {
  AvatarImage(
      model = model,
      contentDescription = contentDescription,
      modifier = modifier,
  )
}
