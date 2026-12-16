package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.composer.LocalComposerFocusRequester // TODO:
                                                                                        // find
                                                                                        // back!Î
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.ComposerHoldToRecordAction
import top.fseasy.imlog.features.home.conversation.composer2.holdToRecordGesture
import top.fseasy.imlog.features.home.conversation.composer2.tapOrHoldToRecordGesture

/** 语音对讲状态下的 Hold To Record 按钮 */
@Composable
internal fun HoldToRecordArea(
    onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit,
    modifier: Modifier = Modifier.Companion,
) {
  Box(
      modifier =
          modifier
              .fillMaxWidth()
              .heightIn(min = 40.dp)
              .holdToRecordGesture(
                  onHoldStart = {
                    onHoldToRecordAction(ComposerHoldToRecordAction.StartHoldToTalk(it))
                  },
                  onMove = {
                    onHoldToRecordAction(ComposerHoldToRecordAction.MoveHoldToTalkTouch(it))
                  },
                  onRelease = {
                    onHoldToRecordAction(ComposerHoldToRecordAction.ReleaseHoldToTalk(it))
                  },
              ),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = stringResource(R.string.composer_bar_btn_hold_to_record_label),
        style =
            ComposerTextBaseStyle.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            ),
    )
  }
}

/** 文本输入区组件，将聚焦和打字手势隔离在此处 */
@Composable
internal fun TextInputMixHoldToRecordArea(
    textFieldState: TextFieldState,
    isTextEmpty: Boolean,
    onTextFieldFocusChanged: (Boolean) -> Unit,
    onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit,
    onLineCountChanged: (Int) -> Unit,
    modifier: Modifier = Modifier.Companion,
) {
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusRequester = LocalComposerFocusRequester.current ?: remember { FocusRequester() }

  var isFocused by remember { mutableStateOf(false) }
  val showGestureOverlay = !isFocused && isTextEmpty

  Box(
      modifier = modifier.fillMaxWidth(),
      contentAlignment = Alignment.CenterStart,
  ) {
    BasicTextField(
        state = textFieldState,
        textStyle = ComposerTextBaseStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier =
            Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged {
              isFocused = it.isFocused
              onTextFieldFocusChanged(it.isFocused)
            },
        onTextLayout = { getLayoutResult ->
          getLayoutResult()?.let { layoutResult ->
            onLineCountChanged(layoutResult.lineCount)
          }
        },
        decorator = { innerTextField ->
          Box(contentAlignment = Alignment.CenterStart) {
            if (isTextEmpty) {
              val hintResId =
                  if (!isFocused) R.string.composer_default_stage_input_placeholder
                  else R.string.composer_text_input_placeholder
              Text(
                  text = stringResource(hintResId),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            innerTextField()
          }
        },
    )

    // 仅在未聚焦且无内容时拦截手势
    if (showGestureOverlay) {
      Box(
          modifier =
              Modifier.matchParentSize()
                  .tapOrHoldToRecordGesture(
                      onTap = {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                      },
                      onHoldStart = {
                        onHoldToRecordAction(ComposerHoldToRecordAction.StartHoldToTalk(it))
                      },
                      onMove = {
                        onHoldToRecordAction(ComposerHoldToRecordAction.MoveHoldToTalkTouch(it))
                      },
                      onRelease = {
                        onHoldToRecordAction(ComposerHoldToRecordAction.ReleaseHoldToTalk(it))
                      },
                  ),
      )
    }
  }
}
