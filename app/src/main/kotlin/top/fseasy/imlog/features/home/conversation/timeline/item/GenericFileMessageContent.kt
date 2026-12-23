package top.fseasy.imlog.features.home.conversation.timeline.item

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.ui.commonmain.util.byteSizeToHumanReadableOrDefault
import top.fseasy.imlog.ui.mapper.mimeTypeToIconResId

private const val FILE_MIN_HEIGHT_DP = 52
private const val FILE_INSET_X_DP = 10
private const val FILE_ICON_BOX_DP = 34
private const val FILE_ICON_ALPHA = 0.10f
private const val FILE_ICON_CORNER_DP = 8
private const val FILE_ICON_DP = 20
private const val FILE_LABEL_GAP_DP = 10
private const val FILE_INSET_Y_DP = 7

internal fun MessageContent.GenericFile.fileLabel(resources: Resources): String =
    displayFilename.toTextString(type, mimeType, resources)

@Composable
fun GenericFileMessageContent(content: MessageContent.GenericFile, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  AttachmentRow(minHeight = FILE_MIN_HEIGHT_DP.dp, modifier = modifier) {
    Box(
        modifier =
            Modifier.padding(start = FILE_INSET_X_DP.dp)
                .size(FILE_ICON_BOX_DP.dp)
                .background(
                    colors.primary.copy(alpha = FILE_ICON_ALPHA),
                    RoundedCornerShape(FILE_ICON_CORNER_DP.dp),
                ),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          painter = painterResource(content.mimeType.mimeTypeToIconResId()),
          contentDescription = stringResource(R.string.term_file),
          tint = colors.primary,
          modifier = Modifier.size(FILE_ICON_DP.dp),
      )
    }
    AttachmentLabel(
        filename = content.fileLabel(LocalResources.current),
        modifier =
            Modifier.weight(1f, fill = false)
                .padding(
                    start = FILE_LABEL_GAP_DP.dp,
                    end = FILE_INSET_X_DP.dp,
                    top = FILE_INSET_Y_DP.dp,
                    bottom = FILE_INSET_Y_DP.dp,
                ),
    ) {
      Text(
          text = content.fileByteSize.byteSizeToHumanReadableOrDefault(),
          style = TimelineTypography.Detail,
          color = colors.onSurfaceVariant,
      )
    }
  }
}
