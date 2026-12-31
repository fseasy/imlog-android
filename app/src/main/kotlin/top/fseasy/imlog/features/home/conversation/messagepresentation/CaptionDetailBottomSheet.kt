package top.fseasy.imlog.features.home.conversation.messagepresentation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.features.home.conversation.timeline.item.needsReaderBlocks
import top.fseasy.imlog.features.home.conversation.timeline.item.readerBlocks

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CaptionDetailBottomSheet(caption: String, onDismiss: () -> Unit) {
  val sheet = rememberBottomSheetState(
      initialValue = SheetValue.Hidden,
      enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
  )
  ModalBottomSheet(sheetState = sheet, onDismissRequest = onDismiss) {
    // 普通描述可连续选取。超长内容沿用正文分块规则，按需排版。
    val blocks = remember(caption) {
      if (caption.needsReaderBlocks()) caption.readerBlocks() else listOf(caption)
    }
    key(caption) {
      LazyColumn(
          modifier = Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
      ) {
        items(blocks) { block ->
          SelectionContainer {
            Text(block, style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    }
  }
}
