package top.fseasy.imlog.features.home.conversation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.ui.theme.ImlogTheme

internal val ActionButtonSize = 30.dp // 按钮外径
internal val ActionIconSize = 24.dp // 图标尺寸（保证充足内部留白）
internal val ActionBorderWidth = 1.5.dp // 增强黑色外框粗细感

@Composable
internal fun CircularIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ActionButtonSize, // 视觉尺寸
    backgroundColor: Color = Color.Transparent,
    borderColor: Color? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
  // 外层透明 Box 负责拦截触摸事件与热区

  Box(
      modifier =
          modifier
              .height(48.dp) // Try to follow the Material design specification.
              .width(38.dp) // but have to reduce the width
              .clickable(
                  enabled = enabled,
                  role = androidx.compose.ui.semantics.Role.Button,
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null, // 点击水波纹可根据需要决定在内圈还是外圈
                  onClick = onClick,
              ),
      contentAlignment = Alignment.Center,
  ) {
    // 内层 Box 负责视觉渲染（圆形背景/边框）
    Box(
        modifier =
            Modifier.size(size)
                .clip(CircleShape)
                .then(
                    if (borderColor != null)
                        Modifier.border(ActionBorderWidth, borderColor, CircleShape)
                    else Modifier,
                )
                .background(backgroundColor),
        contentAlignment = Alignment.Center,
    ) {
      content()
    }
  }
}

@Preview("Circular Icon Preview")
@Composable
fun CircularIconPreview() {
  ImlogTheme {
    Surface {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        CircularIconButton(
            onClick = {},
            borderColor = Color.Black,
        ) {
          val iconRes = R.drawable.icon_keyboard_keys_24px_refactor

          Icon(
              painter = painterResource(iconRes),
              contentDescription = "Toggle Input Mode",
              tint = Color.Black,
              modifier = Modifier.size(ActionIconSize),
          )
        }

        CircularIconButton(
            onClick = {},
            borderColor = Color.Black,
        ) {
          val iconRes = R.drawable.icon_hold_to_record_24px_scaled
          Icon(
              painter = painterResource(iconRes),
              contentDescription = "Toggle Input Mode",
              tint = Color.Black,
              modifier = Modifier.size(ActionIconSize),
          )
        }

        // 附件展开/收起按钮
        CircularIconButton(
            onClick = {},
            borderColor = Color.Black,
        ) {
          Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = "Toggle Attachment",
              tint = Color.Black,
              modifier = Modifier.size(ActionIconSize),
          )
        }
      }
    }
  }
}
