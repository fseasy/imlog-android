package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.ComposerBarAction
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.LocalComposerFocusRequester

@Composable
internal fun InputBar(
    hasText: Boolean,
    autoFocusOnMount: Boolean,
    isAttachmentPanelActive: Boolean,
    textFieldState: TextFieldState,
    onTextFieldFocusChanged: (focused: Boolean) -> Unit,
    onComposerBarAction: (ComposerBarAction) -> Unit,
    modifier: Modifier = Modifier,
) {
  var lineCount by remember { mutableIntStateOf(1) }
  val isTextEmpty by remember { derivedStateOf { textFieldState.text.isEmpty() } }

  val keyboardController = LocalSoftwareKeyboardController.current
  val focusRequester = LocalComposerFocusRequester.current ?: remember { FocusRequester() }

  // 从 T 点击展开时，确保 BasicTextField 挂载完成后立即聚焦并弹出键盘
  LaunchedEffect(autoFocusOnMount) {
    if (autoFocusOnMount) {
      focusRequester.requestFocus()
      keyboardController?.show()
    }
  }

  Row(
      modifier =
          modifier
              .fillMaxWidth()
              .height(IntrinsicSize.Min)
              .heightIn(min = ComposerBarMinHeight, max = 120.dp)
              .padding(vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicTextField(
        state = textFieldState,
        textStyle = ComposerTextBaseStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier =
            Modifier.weight(1f)
                .padding(start = 16.dp, end = 6.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { onTextFieldFocusChanged(it.isFocused) },
        onTextLayout = { getLayoutResult ->
          getLayoutResult()?.let { lineCount = it.lineCount }
        },
        decorator = { innerTextField ->
          Box(contentAlignment = Alignment.CenterStart) {
            if (isTextEmpty) {
              Text(
                  text = stringResource(R.string.composer_text_input_placeholder),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            innerTextField()
          }
        },
    )

    // 右侧只留：有字 -> 发送(↑)，无字 -> 附件(+)
    ComposerActionArea(
        hasSendableContent = hasText,
        textFieldLineCount = lineCount,
        isAttachmentActive = isAttachmentPanelActive,
        onComposerBarAction = onComposerBarAction,
        modifier = Modifier.padding(end = 10.dp),
    )
  }
}
