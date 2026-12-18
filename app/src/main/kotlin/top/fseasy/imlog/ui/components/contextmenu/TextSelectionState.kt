package top.fseasy.imlog.ui.components.contextmenu

import android.content.ClipData
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class TextSelectionState(
    val textFieldState: TextFieldState,
    val clipboard: Clipboard,
    val haptic: HapticFeedback,
    val coroutineScope: CoroutineScope,
) {
  constructor(
      initialText: String,
      clipboard: Clipboard,
      haptic: HapticFeedback,
      coroutineScope: CoroutineScope,
  ) : this(
      textFieldState =
          TextFieldState(
              initialText = initialText,
              initialSelection = TextRange.Zero,
          ),
      clipboard = clipboard,
      haptic = haptic,
      coroutineScope = coroutineScope,
  )

  val isAllSelected: Boolean
    get() =
        textFieldState.selection.length == textFieldState.text.length &&
            textFieldState.text.isNotEmpty()

  val hasSelection: Boolean
    get() = textFieldState.selection.length > 0

  fun toggleSelectAll() {
    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    val shouldClear = isAllSelected
    textFieldState.edit {
      selection =
          if (shouldClear) {
            TextRange.Zero
          } else {
            TextRange(0, length)
          }
    }
  }

  fun copySelection(onCopied: () -> Unit) {
    val range = textFieldState.selection
    // 使用 min/max，兼容用户从右往左反向拖拽选中文本的情况
    val selectedText = textFieldState.text.substring(range.min, range.max)
    coroutineScope.launch {
      clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("textSelection", selectedText)))
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      onCopied()
    }
  }
}

/** State for TextSelection */
@Composable
fun rememberTextSelectionState(
    text: String,
    clipboard: Clipboard = LocalClipboard.current,
    haptic: HapticFeedback = LocalHapticFeedback.current,
    scope: CoroutineScope = rememberCoroutineScope(),
): TextSelectionState {
  // 用 rememberTextFieldState 可以自动支持配置变更（如横竖屏切换）保留选区；
  // 外层套 key(text) 保持和原先 remember(text) 一致：文本变化时重置状态。
  val textFieldState =
      key(text) {
        rememberTextFieldState(
            initialText = text,
            initialSelection = TextRange.Zero,
        )
      }
  return remember(textFieldState, clipboard, haptic, scope) {
    TextSelectionState(
        textFieldState = textFieldState,
        clipboard = clipboard,
        haptic = haptic,
        coroutineScope = scope,
    )
  }
}
