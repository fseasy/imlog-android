package top.fseasy.imlog.features.home.conversation.composer2.simplestyle

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlin.time.Duration

@OptIn(ExperimentalStdlibApi::class)
@Composable
internal fun SimpleComposerDock(
    state: ComposerDockState,
    textFieldState: TextFieldState,
    pulseProvider: () -> Float,
    recordingDurationProvider: () -> Duration,
    playPositionProvider: () -> Duration,
    onVoiceNoteAction: (VoiceNoteAction) -> Unit,
    onClearQuote: () -> Unit,
    onTextFieldFocusChanged: (focused: Boolean) -> Unit,
    onComposerBarAction: (ComposerBarAction) -> Unit,
    onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit,
    modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val focusManager = LocalFocusManager.current
  val focusRequester = remember { FocusRequester() }

  var isTextFieldFocused by remember { mutableStateOf(false) }
  var isManualTypingRequested by remember { mutableStateOf(false) }

  val readyState = state as? ComposerDockState.Ready
  val inputBarContent = readyState?.content as? ComposerDockContent.InputBar
  val hasText = inputBarContent?.hasText == true
  val isAttachmentActive = readyState?.activePanel?.isAttachmentActive() == true

  val isTextInputExpanded = isManualTypingRequested || isTextFieldFocused || hasText

  // 关键细节：用户按系统返回键收起软键盘时，Compose 的 BasicTextField 焦点不一定自动清掉，
  // 监听 IME 关闭后若输入框为空，主动清焦点以缩回三段式。
  val isImeVisible = WindowInsets.ime.getBottom(density) > 0
  var wasImeVisible by remember { mutableStateOf(false) }
  LaunchedEffect(isImeVisible) {
    if (wasImeVisible && !isImeVisible && isTextFieldFocused && !hasText) {
      focusManager.clearFocus()
    }
    wasImeVisible = isImeVisible
  }
  val maskColor = MaterialTheme.colorScheme.background
  // 直接透明悬浮，靠自身内容和 padding 撑起，不画底部整块白底
  Box(
      modifier =
          modifier
              .fillMaxWidth()
              .drawBehind {
                if (size.height <= 0f) return@drawBehind
                val fadeHeightPx = 10.dp.toPx().coerceAtMost(size.height)
                val fadeStop = (fadeHeightPx / size.height).coerceIn(0f, 1f)
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            0f to maskColor.copy(alpha = 0f),
                            fadeStop to maskColor,
                            1f to maskColor,
                        ),
                )
              }
              .navigationBarsPadding()
              .imePadding(),
  ) {
    CompositionLocalProvider(LocalComposerFocusRequester provides focusRequester) {
      DockFloatingContent(
          dockState = state,
          textFieldState = textFieldState,
          isTextInputExpanded = isTextInputExpanded,
          autoFocusOnMount = isManualTypingRequested,
          pulseProvider = pulseProvider,
          recordingDurationProvider = recordingDurationProvider,
          playPositionProvider = playPositionProvider,
          onEnterTypingClick = {
            if (isAttachmentActive) {
              onComposerBarAction(ComposerBarAction.ToggleAttachment)
            }
            isManualTypingRequested = true
          },
          onVoiceNoteAction = onVoiceNoteAction,
          onClearQuote = onClearQuote,
          onTextFieldFocusChanged = { focused ->
            isTextFieldFocused = focused
            if (focused) {
              isManualTypingRequested = false
            }
            onTextFieldFocusChanged(focused)
          },
          onHoldToRecordAction = onHoldToRecordAction,
          onComposerBarAction = onComposerBarAction,
      )
    }
  }
}
