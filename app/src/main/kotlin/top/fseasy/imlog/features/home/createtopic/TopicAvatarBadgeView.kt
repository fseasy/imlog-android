package top.fseasy.imlog.features.home.createtopic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.ui.components.TopicAvatar

@Composable
fun TopicAvatarBadgeView(
    avatar: TopicAvatarModel,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val contentDescription =
      stringResource(
          R.string.topic_avatar_content_description,
          stringResource(R.string.term_new_topic),
      )

  // 外层不要加 clip(CircleShape)，否则右下角角标会被切掉
  Box(modifier = modifier.size(72.dp)) {
    TopicAvatar(
        model = avatar,
        modifier =
            Modifier.fillMaxSize()
                .clip(CircleShape)
                .clickable(enabled = !isLoading, onClick = onClick),
        contentDescription = contentDescription,
    )

    // 右下角编辑 / 加载角标
    Box(
        modifier =
            Modifier.align(Alignment.BottomEnd)
                .size(24.dp)
                .background(MaterialTheme.colorScheme.surface, CircleShape)
                .padding(1.5.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      if (isLoading) {
        CircularProgressIndicator(
            modifier = Modifier.size(12.dp),
            strokeWidth = 1.5.dp,
            color = MaterialTheme.colorScheme.onPrimary,
        )
      } else {
        Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = stringResource(R.string.term_edit_topic_avatar),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(13.dp),
        )
      }
    }
  }
}
