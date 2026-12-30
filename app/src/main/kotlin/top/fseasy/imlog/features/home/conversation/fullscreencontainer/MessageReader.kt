package top.fseasy.imlog.features.home.conversation.fullscreencontainer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Instant
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineDefaults
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineTypography
import top.fseasy.imlog.features.home.conversation.timeline.item.needsReaderBlocks
import top.fseasy.imlog.features.home.conversation.timeline.item.readerBlocks
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter

private const val READER_LINE_HEIGHT_SP = 28

internal fun Context.copyMessage(text: String): Boolean = try {
  val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
  clipboard.setPrimaryClip(ClipData.newPlainText("message", text))
  true
} catch (_: Exception) {
  Toast.makeText(this, R.string.timeline_copy_failed, Toast.LENGTH_SHORT).show()
  false
}

@Composable
internal fun MessageReader(text: String, createdAt: Instant, onDismiss: () -> Unit) {
  val formatter = LocalImTimeFormatter.current
  val title = "${formatter.formatImDay(createdAt)}  ${formatter.formatMessageTime(createdAt)}"
  val context = LocalContext.current
  val blocks = remember(text) { if (text.needsReaderBlocks()) text.readerBlocks() else listOf(text) }
  // 仅保存块号和选区，TextFieldValue 本身不进入 Saved State。
  var index by rememberSaveable { mutableIntStateOf(0) }
  var start by rememberSaveable { mutableIntStateOf(0) }
  var end by rememberSaveable { mutableIntStateOf(0) }
  val active = blocks.getOrNull(index).orEmpty()
  val range = TextRange(start.coerceIn(0, active.length), end.coerceIn(0, active.length))
  val style = TimelineTypography.Body.copy(lineHeight = READER_LINE_HEIGHT_SP.sp,
      color = MaterialTheme.colorScheme.onSurface)

  Surface(Modifier.fillMaxSize()) {
    Column(Modifier.safeDrawingPadding()) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onDismiss) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.timeline_back))
        }
        Text(title, Modifier.weight(1f), style = TimelineTypography.Meta)
        TextButton(onClick = { context.copyMessage(text) }) {
          Text(stringResource(R.string.timeline_copy_all))
        }
      }
      if (blocks.size > 1) {
        Text(stringResource(R.string.reader_blocks), Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.labelMedium)
      }
      LazyColumn(
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(TimelineDefaults.PAGE_INSET_DP.dp, TimelineDefaults.LIST_EDGE_PADDING_DP.dp),
      ) {
        items(blocks.size) { i ->
          BasicTextField(
              value = TextFieldValue(blocks[i], if (i == index) range else TextRange.Zero),
              onValueChange = {
                index = i
                start = it.selection.start
                end = it.selection.end
              },
              readOnly = true,
              textStyle = style,
              modifier = Modifier.fillMaxWidth().filterTextContextMenuComponents { false },
          )
        }
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
        TextButton(enabled = blocks.size == 1 || !range.collapsed, onClick = {
          if (index !in blocks.indices) index = 0
          start = 0
          end = blocks[index].length
        }) {
          Text(stringResource(if (blocks.size > 1) R.string.select_block else R.string.term_select_all))
        }
        TextButton(enabled = !range.collapsed, onClick = {
          if (context.copyMessage(active.substring(range.min, range.max))) onDismiss()
        }) { Text(stringResource(R.string.copy_selection)) }
      }
    }
  }
}
