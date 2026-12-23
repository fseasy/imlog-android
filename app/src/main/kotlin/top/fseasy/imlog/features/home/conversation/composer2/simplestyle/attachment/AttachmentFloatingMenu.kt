package top.fseasy.imlog.features.home.conversation.composer2.simplestyle.attachment

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.AttachmentHint
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.dropShadow

/** 向上展开的悬浮附件菜单（放在 ClassicComposer 的全屏 Box 中，独立于 Dock 高度之外， 避免展开时导致列表 bottomPadding 跳动）。 */
@Composable
fun AttachmentFloatingMenuOverlay(
    visible: Boolean,
    dockPadding: PaddingValues,
    onDismiss: () -> Unit,
    onSendAttachments: (uriStrs: List<UriStr>, hint: AttachmentHint) -> Unit,
    modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme

  // 即使菜单不可见时，Launcher 也要保持注册在树上，避免配置变化或回调丢失
  val galleryPickerLauncher =
      rememberLauncherForActivityResult(
          contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 9),
          onResult = { uris ->
            if (uris.isNotEmpty()) {
              onSendAttachments(uris.map { it.toUriStr() }, AttachmentHint.VisualMedia)
            }
          },
      )
  val audioPickerLauncher =
      rememberLauncherForActivityResult(
          contract = ActivityResultContracts.OpenMultipleDocuments(),
          onResult = { uris ->
            if (uris.isNotEmpty()) {
              onSendAttachments(uris.map { it.toUriStr() }, AttachmentHint.Exact(MessageType.Audio))
            }
          },
      )
  val filePickerLauncher =
      rememberLauncherForActivityResult(
          contract = ActivityResultContracts.OpenMultipleDocuments(),
          onResult = { uris ->
            if (uris.isNotEmpty()) {
              onSendAttachments(uris.map { it.toUriStr() }, AttachmentHint.AutoDetect)
            }
          },
      )

  BackHandler(enabled = visible) { onDismiss() }

  Box(modifier = modifier.fillMaxSize()) {
    // 1. 背景遮罩：点击空白关闭菜单
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160)),
        modifier = Modifier.matchParentSize(),
    ) {
      Box(
          modifier =
              Modifier.fillMaxSize()
                  .background(colorScheme.scrim.copy(alpha = 0.28f))
                  .clickable(
                      interactionSource = remember { MutableInteractionSource() },
                      indication = null,
                      onClick = onDismiss,
                  ),
      )
    }

    // 2. 紧贴 Dock 上方右侧弹出的 3 个胶囊
    AnimatedVisibility(
        visible = visible,
        enter =
            fadeIn(tween(160)) +
                slideInVertically(
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    initialOffsetY = { it / 2 },
                ) +
                scaleIn(
                    initialScale = 0.86f,
                    transformOrigin = TransformOrigin(0.85f, 1f),
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
        exit =
            fadeOut(tween(130)) +
                slideOutVertically(targetOffsetY = { it / 3 }) +
                scaleOut(
                    targetScale = 0.9f,
                    transformOrigin = TransformOrigin(0.85f, 1f),
                ),
        modifier =
            Modifier.align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 8.dp)
                .padding(dockPadding),
    ) {
      Column(
          horizontalAlignment = Alignment.End,
          verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        AttachmentMenuPill(
            icon = ImageVector.vectorResource(R.drawable.icon_photo_library_rounded_24),
            label = stringResource(R.string.term_gallery),
            onClick = {
              galleryPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
              )
            },
        )
        AttachmentMenuPill(
            icon = ImageVector.vectorResource(R.drawable.icon_graphic_eq_rounded_24),
            label = stringResource(R.string.term_audio),
            onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
        )
        AttachmentMenuPill(
            icon = ImageVector.vectorResource(R.drawable.icon_attach_file_rounded_24),
            label = stringResource(R.string.term_file),
            onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
        )
      }
    }
  }
}

@Composable
private fun AttachmentMenuPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme
  val shape = CircleShape

  Surface(
      onClick = onClick,
      modifier =
          modifier.dropShadow(
              shape = shape,
              blur = 12.dp,
              offsetY = 4.dp,
              color = colorScheme.onSurface.copy(alpha = 0.08f),
          ),
      shape = shape,
      color = colorScheme.surface,
      border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
  ) {
    Row(
        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
          text = label,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = colorScheme.onSurface,
      )
      Box(
          modifier = Modifier.size(32.dp).background(colorScheme.primaryContainer, CircleShape),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = colorScheme.onPrimaryContainer,
            modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}
