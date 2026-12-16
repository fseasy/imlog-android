package top.fseasy.imlog.features.home.conversation.composer2.classicstyle

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar.IdleThreeActionDock
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar.InputBar
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.quotedmsgbanner.QuotedMessageBanner
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.voicenote.VoiceNoteBar

@Composable
internal fun DockFloatingContent(
    dockState: ComposerDockState,
    textFieldState: TextFieldState,
    isTextInputExpanded: Boolean,
    autoFocusOnMount: Boolean,
    pulseProvider: () -> Float,
    recordingDurationProvider: () -> Duration,
    playPositionProvider: () -> Duration,
    onEnterTypingClick: () -> Unit,
    onVoiceNoteAction: (VoiceNoteAction) -> Unit,
    onClearQuote: () -> Unit,
    onTextFieldFocusChanged: (focused: Boolean) -> Unit,
    onComposerBarAction: (ComposerBarAction) -> Unit,
    onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit,
    modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme
  val cardShape = RoundedCornerShape(20.dp)
  val cardBorder = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.45f))

  AnimatedContent(
      targetState = dockState,
      transitionSpec = {
        val transition =
            if (initialState is ComposerDockState.Initializing) {
              EnterTransition.None togetherWith ExitTransition.None
            } else {
              (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith
                  (fadeOut() + scaleOut(targetScale = 0.96f))
            }
        // 用 SizeTransform(clip = false) 替代外层 animateContentSize，
        // 既能平滑过渡高度，又不会裁切卡片四周的 dropShadow
        transition using
            SizeTransform(clip = false) { _, _ ->
              spring(stiffness = Spring.StiffnessMediumLow)
            }
      },
      contentKey = { state ->
        when (state) {
          is ComposerDockState.Initializing -> "Initializing"
          is ComposerDockState.Ready ->
              when (state.content) {
                is ComposerDockContent.VoiceNote -> "VoiceNote"
                is ComposerDockContent.InputBar ->
                    if (isTextInputExpanded) "InputBarExpanded" else "IdleThreeActionDock"
              }
        }
      },
      modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      label = "ComposerDockFloatingContentTransition",
  ) { targetState ->
    when (targetState) {
      is ComposerDockState.Initializing -> {
        Spacer(modifier = Modifier.fillMaxWidth().height(52.dp))
      }

      is ComposerDockState.Ready -> {
        val content = targetState.content
        val isIdleMode = content is ComposerDockContent.InputBar && !isTextInputExpanded

        if (isIdleMode) {
          // 1. 空闲态：Quote 独立悬浮在上方 + 下方 8.dp 居中三段式按钮
          Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(visible = targetState.quotedMessage != null) {
              targetState.quotedMessage?.let { quoted ->
                val quoteCardShape = RoundedCornerShape(18.dp)
                Surface(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .dropShadow(
                                shape = quoteCardShape,
                                blur = 10.dp,
                                offsetY = 3.dp,
                                color = colorScheme.onSurface.copy(alpha = 0.06f),
                            ),
                    shape = quoteCardShape,
                    color = colorScheme.surface,
                    border = cardBorder,
                ) {
                  // 单独悬浮时 bottom 多留一点对称边距
                  QuotedMessageBanner(
                      quotedMessage = quoted,
                      onDismiss = onClearQuote,
                      onQuotedMessageClick = {},
                      modifier = Modifier.padding(bottom = 6.dp),
                  )
                }
              }
            }

            IdleThreeActionDock(
                isAttachmentActive = targetState.activePanel.isAttachmentActive(),
                onEnterTypingClick = onEnterTypingClick,
                onToggleAttachmentClick = {
                  onComposerBarAction(ComposerBarAction.ToggleAttachment)
                },
                onHoldToRecordAction = onHoldToRecordAction,
            )
          }
        } else {
          // 2. 输入态 / VoiceNote 态：QuotedMessageBanner 无缝嵌在整张大圆角卡片内
          Surface(
              modifier =
                  Modifier.fillMaxWidth()
                      .dropShadow(
                          shape = cardShape,
                          blur = 10.dp,
                          offsetY = 3.dp,
                          color = colorScheme.onSurface.copy(alpha = 0.06f),
                      ),
              shape = cardShape,
              color = colorScheme.surface,
              border = cardBorder,
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              AnimatedVisibility(visible = targetState.quotedMessage != null) {
                targetState.quotedMessage?.let { quoted ->
                  QuotedMessageBanner(
                      quotedMessage = quoted,
                      onDismiss = onClearQuote,
                      onQuotedMessageClick = {},
                  )
                }
              }

              when (content) {
                is ComposerDockContent.VoiceNote -> {
                  VoiceNoteBar(
                      uiState = content.voiceNoteState,
                      recordingDurationProvider = recordingDurationProvider,
                      pulseProvider = pulseProvider,
                      playPositionProvider = playPositionProvider,
                      onAction = onVoiceNoteAction,
                  )
                }

                is ComposerDockContent.InputBar -> {
                  InputBar(
                      hasText = content.hasText,
                      autoFocusOnMount = autoFocusOnMount,
                      isAttachmentPanelActive = targetState.activePanel.isAttachmentActive(),
                      textFieldState = textFieldState,
                      onTextFieldFocusChanged = onTextFieldFocusChanged,
                      onComposerBarAction = onComposerBarAction,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
