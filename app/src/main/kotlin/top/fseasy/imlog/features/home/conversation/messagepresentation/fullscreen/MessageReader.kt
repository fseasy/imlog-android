package top.fseasy.imlog.features.home.conversation.messagepresentation.fullscreen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageDetail
import top.fseasy.imlog.features.home.conversation.Destination
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.MessagePresentation
import top.fseasy.imlog.features.home.conversation.textMenuActions
import top.fseasy.imlog.features.home.conversation.timeline.contextmenu.messageMenuItems
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineDefaults
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineTypography
import top.fseasy.imlog.features.home.conversation.timeline.item.needsReaderBlocks
import top.fseasy.imlog.features.home.conversation.timeline.item.readerBlocks
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter
import top.fseasy.imlog.ui.components.contextmenu.MoreContextMenuButton

private const val READER_LINE_HEIGHT_SP = 28

internal fun Context.copyMessage(text: String): Boolean =
    try {
      val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      clipboard.setPrimaryClip(ClipData.newPlainText("message", text))
      // Always show toast as some ROM doesn't show system feedback
      //  // Android 13 起由系统提供剪贴板反馈。
      //  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
      //    Toast.makeText(this, R.string.message_text_copied, Toast.LENGTH_SHORT).show()
      //  }
      Toast.makeText(this, R.string.message_text_copied, Toast.LENGTH_SHORT).show()
      true
    } catch (_: Exception) {
      Toast.makeText(this, R.string.timeline_copy_failed, Toast.LENGTH_SHORT).show()
      false
    }

/** 仅保存块号和选区端点，不保存正文或 TextFieldValue。 */
private data class ReaderSelection(val block: Int, val range: TextRange = TextRange.Zero) {
  companion object {
    val Reading = ReaderSelection(-1)
    val Saver =
        listSaver<ReaderSelection, Int>(
            save = { listOf(it.block, it.range.start, it.range.end) },
            restore = { ReaderSelection(it[0], TextRange(it[1], it[2])) },
        )
  }
}

@Composable
internal fun MessageReader(
    message: MessageDetail,
    own: Boolean,
    onExitAction: (MessageAction) -> Unit,
    startSelecting: Boolean,
    onDismiss: () -> Unit,
) {
  val text = message.text.orEmpty()
  val createdAt = message.createdAt
  val formatter = LocalImTimeFormatter.current
  val title = "${formatter.formatImDay(createdAt)}  ${formatter.formatMessageTime(createdAt)}"
  val context = LocalContext.current
  val blocks =
      remember(text) { if (text.needsReaderBlocks()) text.readerBlocks() else listOf(text) }
  var selection by
      rememberSaveable(stateSaver = ReaderSelection.Saver) {
        mutableStateOf(if (startSelecting) ReaderSelection(0) else ReaderSelection.Reading)
      }
  val selected = selection.takeIf { it.block in blocks.indices }
  val active = selected?.let { blocks[it.block] }.orEmpty()
  val range =
      selected?.range?.let {
        TextRange(it.start.coerceIn(0, active.length), it.end.coerceIn(0, active.length))
      } ?: TextRange.Zero
  val style =
      TimelineTypography.Body.copy(
          lineHeight = READER_LINE_HEIGHT_SP.sp,
          color = MaterialTheme.colorScheme.onSurface,
      )

  Surface(Modifier.fillMaxSize()) {
    Column(Modifier.safeDrawingPadding()) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onDismiss) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.timeline_back))
        }
        Text(title, Modifier.weight(1f), style = TimelineTypography.Meta)
      }
      if (blocks.size > 1) {
        Text(
            stringResource(R.string.reader_blocks),
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.labelMedium,
        )
      }
      LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f),
          verticalArrangement = Arrangement.Center,
          contentPadding =
              PaddingValues(
                  TimelineDefaults.PAGE_INSET_DP.dp,
                  TimelineDefaults.LIST_EDGE_PADDING_DP.dp,
              ),
      ) {
        items(blocks.size) { i ->
          val focus = remember { FocusRequester() }
          val hasSelection = selected?.block == i && !range.collapsed
          BasicTextField(
              value = TextFieldValue(blocks[i], if (hasSelection) range else TextRange.Zero),
              onValueChange = { value ->
                // 失焦、旋转和 LazyColumn 回收都会折叠系统选区。退出选择由用户显式操作。
                if (!value.selection.collapsed) selection = ReaderSelection(i, value.selection)
              },
              readOnly = true,
              textStyle = style,
              modifier =
                  Modifier.fillMaxWidth().focusRequester(focus).filterTextContextMenuComponents {
                    false
                  },
          )
          // 恢复高亮与手柄，不在拖动端点时重复请求焦点。
          LaunchedEffect(hasSelection) {
            if (hasSelection) focus.requestFocus()
          }
        }
      }
      // 固定菜单锚点和阅读区高度，窄窗或大字号下仅选择工具可横向滚动。
      Row(
          modifier = Modifier.fillMaxWidth().height(48.dp).padding(end = 8.dp),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        if (selected != null) {
          Row(
              Modifier.weight(1f, fill = false)
                  .horizontalScroll(rememberScrollState(), reverseScrolling = true),
          ) {
            TextButton(
                enabled = blocks.size == 1 || !range.collapsed,
                onClick = {
                  selection = ReaderSelection(selected.block, TextRange(0, active.length))
                },
            ) {
              val label = if (blocks.size > 1) R.string.select_block else R.string.term_select_all
              Text(stringResource(label), maxLines = 1)
            }
            TextButton(
                enabled = !range.collapsed,
                onClick = {
                  if (context.copyMessage(active.substring(range.min, range.max))) onDismiss()
                },
            ) {
              Text(stringResource(R.string.copy_selection), maxLines = 1)
            }
          }
        }
        MoreContextMenuButton {
          messageMenuItems(
              actions = textMenuActions(message.id, text, own),
              readerSelecting = selected != null,
          ) { action ->
            when {
              action is MessageAction.Copy -> context.copyMessage(action.text)
              action is MessagePresentation && action.destination == Destination.Reader ->
                  selection = if (selected == null) ReaderSelection(0) else ReaderSelection.Reading
              else -> onExitAction(action)
            }
          }
        }
      }
    }
  }
}
