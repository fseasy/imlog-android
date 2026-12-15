package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R

@Composable
fun EmptyTimelinePlaceholder(
    modifier: Modifier = Modifier,
    onStartWriting: (() -> Unit)? = null, // 可选：点击引导直接聚焦底部输入框
) {
  Column(
      modifier =
          modifier
              .padding(horizontal = 32.dp, vertical = 24.dp)
              .then(
                  if (onStartWriting != null) {
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onStartWriting,
                        )
                        .padding(12.dp)
                  } else {
                    Modifier
                  },
              ),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 柔和图标底座
    Box(
        modifier =
            Modifier.size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          // TODO: 换成笔记/气泡向量图标
          imageVector = Icons.Default.Edit,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
          modifier = Modifier.size(22.dp),
      )
    }

    Text(
        text = stringResource(R.string.topic_log_empty_text),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
        textAlign = TextAlign.Center,
    )

    // 轻量副标题 => TODO: 这里是否可以给出一些使用的提示？
    //    Text(
    //      text = "支持文字、语音、图片或文件，按时间自动归档",
    //      style = MaterialTheme.typography.bodySmall,
    //      color = MaterialTheme.colorScheme.onSurfaceVariant,
    //      textAlign = TextAlign.Center,
    //    )
  }
}
