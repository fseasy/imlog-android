package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.ComposerBarAction
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.ComposerHoldToRecordAction

@Composable
internal fun InputBar(
    hasText: Boolean,
    isHoldToRecordMode: Boolean,
    isAttachmentPanelActive: Boolean,
    textFieldState: TextFieldState,
    onTextFieldFocusChanged: (focused: Boolean) -> Unit,
    onComposerBarAction: (ComposerBarAction) -> Unit,
    onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit,
    modifier: Modifier = Modifier,
) {
  var lineCount by remember { mutableIntStateOf(1) }
  // 1. 性能优化：打字时仅当「有内容 / 无内容」状态翻转时才触发重组，避免每个按键重组整个 Bar
  // 仅用于控制 Placeholder 显隐和空状态点击手势，与“是否可发送(hasText)”区分开
  val isTextEmpty by remember {
    derivedStateOf { textFieldState.text.isEmpty() }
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
    // 中间动态切换区域 (键盘文本输入 vs 按住录音)
    Box(
        modifier = Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
      if (isHoldToRecordMode) {
        HoldToRecordArea(onHoldToRecordAction = onHoldToRecordAction)
      } else {
        TextInputMixHoldToRecordArea(
            textFieldState = textFieldState,
            isTextEmpty = isTextEmpty,
            onTextFieldFocusChanged = onTextFieldFocusChanged,
            onHoldToRecordAction = onHoldToRecordAction,
            onLineCountChanged = { count -> lineCount = count },
        )
      }
    }

    // 右侧操作区 (发送 / 切换模式 / 附件切换)
    ComposerActionArea(
        hasSendableContent = hasText,
        textFieldLineCount = lineCount,
        isHoldToRecordMode = isHoldToRecordMode,
        isAttachmentActive = isAttachmentPanelActive,
        onComposerBarAction = onComposerBarAction,
        modifier = Modifier.padding(end = 12.dp),
    )
  }
}

// -------------------------------------------------------------------------------------
// 抽离的独立子组件
// -------------------------------------------------------------------------------------
