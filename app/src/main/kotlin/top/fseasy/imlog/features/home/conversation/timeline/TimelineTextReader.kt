package top.fseasy.imlog.features.home.conversation.timeline

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineDefaults
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineTypography
import top.fseasy.imlog.features.home.conversation.timeline.item.readerBlocks
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter
import kotlin.time.Instant

private const val READER_LINE_HEIGHT_SP = 28

/** 保留底层 Timeline 和它的 LazyListState。全文不传入路由参数，也不写入 Bundle。 */
@Composable
internal fun TimelineTextReader(text: String, createdAt: Instant, onDismiss: () -> Unit) {
  val formatter = LocalImTimeFormatter.current
  val title = "${formatter.formatImDay(createdAt)}  ${formatter.formatMessageTime(createdAt)}"
  val readerStyle = TimelineTypography.Body.copy(lineHeight = READER_LINE_HEIGHT_SP.sp)
  val blocks = remember(text) { text.readerBlocks() }
  Dialog(
      onDismissRequest = onDismiss,
      properties =
          DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    val context = LocalContext.current
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
      Column(modifier = Modifier.safeDrawingPadding()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onDismiss) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.timeline_back))
          }
          Text(text = title, style = TimelineTypography.Meta, modifier = Modifier.weight(1f))
          TextButton(
              onClick = {
                // 极大的日志可能超过系统剪贴板的传输限制。失败时保留阅读位置。
                try {
                  val clipboard =
                      context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  clipboard.setPrimaryClip(ClipData.newPlainText(title, text))
                } catch (_: Exception) {
                  Toast.makeText(context, R.string.timeline_copy_failed, Toast.LENGTH_SHORT).show()
                }
              },
          ) {
            Text(
                stringResource(R.string.timeline_copy_all),
                style = TimelineTypography.Emphasis,
            )
          }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding =
                PaddingValues(
                    horizontal = TimelineDefaults.PAGE_INSET_DP.dp,
                    vertical = TimelineDefaults.LIST_EDGE_PADDING_DP.dp,
                ),
        ) {
          items(count = blocks.size) { index ->
            // 选择范围与已组合的文本块一致。跨块复制使用顶部的全文操作。
            SelectionContainer {
              Text(
                  text = blocks[index],
                  modifier = Modifier.fillMaxWidth(),
                  style = readerStyle,
                  color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }
    }
  }
}
