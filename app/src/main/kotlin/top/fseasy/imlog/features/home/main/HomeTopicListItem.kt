package top.fseasy.imlog.features.home.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.ui.components.avatar.TopicAvatarImage
import top.fseasy.imlog.ui.components.avatar.topicAvatarContentDescription
import top.fseasy.imlog.ui.util.ImTimeUtils

@Composable
fun HomeTopicListItem(
    topic: HomeTopicUiModel,
    modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val formattedUpdatedAt =
      remember(topic.messageUpdatedAt, context) {
        ImTimeUtils.formatImTimeSummary(context, instant = topic.messageUpdatedAt)
      }

  val containerColor =
      if (topic.isPinned) {
        MaterialTheme.colorScheme.surfaceContainerLow
      } else {
        Color.Transparent
      }

  Row(
      modifier =
          modifier
              .fillMaxWidth()
              .background(containerColor)
              .padding(horizontal = 16.dp, vertical = 13.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    TopicAvatarImage(
        model = topic.avatarModel,
        modifier = Modifier.size(52.dp),
        contentDescription =
            topicAvatarContentDescription(avatar = topic.avatarModel, topicName = topic.name),
    )

    Spacer(modifier = Modifier.width(14.dp))

    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.Center,
    ) {
      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
            text = topic.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = formattedUpdatedAt,
            style = MaterialTheme.typography.labelSmall,
            color =
                if (topic.hasUnread) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                },
        )
      }

      Spacer(modifier = Modifier.height(4.dp))

      Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
            text = topic.snippet.toAnnotatedString(),
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (topic.hasUnread) {
                  MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (topic.isPinned || topic.hasUnread) {
          Spacer(modifier = Modifier.width(8.dp))
          Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (topic.isPinned) {
              Icon(
                  painter = painterResource(R.drawable.icon_keep),
                  contentDescription = stringResource(R.string.term_pinned),
                  modifier = Modifier.size(15.dp),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
              )
            }

            if (topic.hasUnread) {
              Box(
                  modifier =
                      Modifier.size(8.dp)
                          .clip(CircleShape)
                          .background(MaterialTheme.colorScheme.primary),
              )
            }
          }
        }
      }
    }
  }
}
