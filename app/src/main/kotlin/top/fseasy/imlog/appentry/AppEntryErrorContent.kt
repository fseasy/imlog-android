import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.fseasy.imlog.R

@Composable
fun AppEntryErrorContent(
    errorText: String,
    stackTrace: String?,
    onRetry: () -> Unit,
) {
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()
  var copied by remember(stackTrace) { mutableStateOf(false) }

  Box(
      modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
      contentAlignment = Alignment.Center,
  ) {
    Column(
        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // 1. 错误图标徽章
      Box(
          modifier =
              Modifier.size(64.dp)
                  .background(
                      color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                      shape = CircleShape,
                  ),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(30.dp),
        )
      }

      Spacer(modifier = Modifier.height(20.dp))

      // 2. 错误标题
      Text(
          text = errorText,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground,
          textAlign = TextAlign.Center,
      )

      // 3. 辅助提示文案（可放到 strings.xml）
      Spacer(modifier = Modifier.height(8.dp))
      Text(
          text = stringResource(R.string.app_entry_error_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(28.dp))

      // 4. 等宽按钮区（主次分明）
      Column(
          modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Button(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.btn_retry))
        }

        if (!stackTrace.isNullOrBlank()) {
          OutlinedButton(
              onClick = {
                scope.launch {
                  clipboard.setClipEntry(
                      ClipData.newPlainText("error_stack_trace", stackTrace).toClipEntry(),
                  )
                  copied = true
                }
              },
              modifier = Modifier.fillMaxWidth().height(48.dp),
          ) {
            Icon(
                imageVector =
                    if (copied) Icons.Rounded.Check
                    else ImageVector.vectorResource(R.drawable.icon_content_copy),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                stringResource(
                    if (copied) R.string.term_error_details_copied
                    else R.string.term_copy_error_details,
                ),
            )
          }
        }
      }
    }
  }
}
