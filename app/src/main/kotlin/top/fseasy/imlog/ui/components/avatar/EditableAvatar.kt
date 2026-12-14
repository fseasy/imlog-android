package top.fseasy.imlog.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.PresetAvatar
import top.fseasy.imlog.ui.components.avatar.AvatarImage

@Composable
fun EditableAvatar(
    avatar: AvatarModel<PresetAvatar>,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 72.dp,
    enabled: Boolean = true,
    contentDescription: String? = null,
    editActionLabel: String? = null,
    badgeRingColor: Color = MaterialTheme.colorScheme.surface,
) {
  // 外层不要加 clip(CircleShape)，否则右下角角标会被切掉
  Box(modifier = modifier.size(avatarSize)) {
    // 圆形主体容器：AvatarImage 和 Loading 遮罩共享同一个 CircleShape 裁剪与水波纹点击
    Box(
        modifier =
            Modifier.fillMaxSize()
                .clip(CircleShape)
                .clickable(
                    enabled = enabled && !isLoading,
                    onClickLabel = editActionLabel,
                    role = Role.Button,
                    onClick = onClick,
                ),
    ) {
      AvatarImage(
          model = avatar,
          contentDescription = contentDescription,
          modifier = Modifier.fillMaxSize(),
      )

      AnimatedVisibility(
          visible = isLoading,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.fillMaxSize(),
      ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)),
            contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(
              modifier = Modifier.size(24.dp),
              strokeWidth = 2.5.dp,
              color = Color.White,
          )
        }
      }
    }

    // 右下角编辑角标：Loading 时整体柔和缩回消失
    AnimatedVisibility(
        visible = !isLoading,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = Modifier.align(Alignment.BottomEnd),
    ) {
      Box(
          modifier =
              Modifier.size(24.dp)
                  .background(badgeRingColor, CircleShape)
                  .padding(1.5.dp)
                  .background(MaterialTheme.colorScheme.primary, CircleShape),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = null, //  装饰性角标置为 null，避免产生多余焦点
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(13.dp),
        )
      }
    }
  }
}
