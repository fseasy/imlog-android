package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.ui.util.byteSizeToHumanReadable
import top.fseasy.imlog.ui.util.mimeTypeToIconResId

@Composable
fun GenericFileMessageContent(
    content: MessageContent.GenericFile,
    modifier: Modifier = Modifier,
) {
  Row(
      modifier =
          modifier
              .background(
                  MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                  RoundedCornerShape(BUBBLE_MEDIA_INNER_CORNER_DP.dp),
              )
              .padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
        modifier =
            Modifier.size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          painter = painterResource(mimeTypeToIconResId(content.mimeType)),
          contentDescription = stringResource(R.string.term_file),
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(24.dp),
      )
    }

    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
          text = content.displayFilename,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
      )

      Text(
          text = content.fileByteSize.byteSizeToHumanReadable(),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
