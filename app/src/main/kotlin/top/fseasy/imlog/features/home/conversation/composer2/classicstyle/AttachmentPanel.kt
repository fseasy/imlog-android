package top.fseasy.imlog.features.home.conversation.composer2.classicstyle

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.AttachmentHint
import top.fseasy.imlog.domain.model.message.MessageType

@Composable
fun AttachmentPanel(
    onSendAttachments: (uriStrs: List<UriStr>, hint: AttachmentHint) -> Unit,
    modifier: Modifier = Modifier,
) {

  val galleryPickerLauncher =
      rememberLauncherForActivityResult(
          // getPickImagesMaxLimit() Needs R Extensions Version 2. so just set a hard limit
          contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 9),
          onResult = { uris ->
            if (uris.isNotEmpty()) {
              onSendAttachments(uris.map { u -> u.toUriStr() }, AttachmentHint.VisualMedia)
            }
          },
      )
  val audioPickerLauncher =
      rememberLauncherForActivityResult(
          contract = ActivityResultContracts.OpenMultipleDocuments(),
          onResult = { uris ->
            if (uris.isNotEmpty()) {
              onSendAttachments(
                  uris.map { u -> u.toUriStr() },
                  AttachmentHint.Exact(MessageType.Audio),
              )
            }
          },
      )
  val filePickerLauncher =
      rememberLauncherForActivityResult(
          contract = ActivityResultContracts.OpenMultipleDocuments(),
          onResult = { uris ->
            if (uris.isNotEmpty()) {
              onSendAttachments(uris.map { u -> u.toUriStr() }, AttachmentHint.AutoDetect)
            }
          },
      )

  Row(
      modifier = modifier,
      horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    SolidActionCard(
        icon = ImageVector.vectorResource(R.drawable.icon_photo_library_rounded_24),
        label = stringResource(R.string.term_gallery),
        onClick = {
          galleryPickerLauncher.launch(
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
          )
        },
    )
    SolidActionCard(
        icon = ImageVector.vectorResource(R.drawable.icon_graphic_eq_rounded_24),
        label = stringResource(R.string.term_audio),
        onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
    )
    SolidActionCard(
        icon = ImageVector.vectorResource(R.drawable.icon_attach_file_rounded_24),
        label = stringResource(R.string.term_file),
        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
    )
  }
}

@Composable
fun SolidActionCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier = modifier,
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(width = 64.dp, height = 52.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(26.dp),
        )
      }
    }

    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
  }
}
