package top.fseasy.imlog.features.home.conversation.composer2.simplestyle

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import kotlin.time.Duration
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.inputbar.InputBar
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.quotedmsgbanner.QuotedMessageBanner
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.voicenote.VoiceNoteBar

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
      targetState = dockState to isTextInputExpanded,
      transitionSpec = {
        val transition =
            if (initialState.first is ComposerDockState.Initializing) {
              EnterTransition.None togetherWith ExitTransition.None
            } else {
              (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith
                  (fadeOut() + scaleOut(targetScale = 0.96f))
            }
        transition using
            SizeTransform(clip = false) { _, _ ->
              spring(stiffness = Spring.StiffnessMediumLow)
            }
      },
      contentKey = { (state, expanded) ->
        when (state) {
          is ComposerDockState.Initializing -> "Initializing"
          is ComposerDockState.DraftLoadFailed -> "DraftLoadFailed"
          is ComposerDockState.Ready ->
              when (state.content) {
                is ComposerDockContent.VoiceNote -> "VoiceNote"
                is ComposerDockContent.InputBar ->
                    if (expanded) "InputBarExpanded" else "IdleThreeActionDock"
              }
        }
      },
      modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      label = "ComposerDockFloatingContentTransition",
      contentAlignment = Alignment.BottomCenter,
  ) { (targetState, expanded) ->
    when (targetState) {
      is ComposerDockState.Initializing -> {
        Spacer(modifier = Modifier.fillMaxWidth().height(52.dp))
      }

      is ComposerDockState.DraftLoadFailed -> {
        Surface(shape = cardShape, color = colorScheme.errorContainer) {
          Text(
              text = stringResource(R.string.basic_draft_load_failed),
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              textAlign = TextAlign.Center,
              style = MaterialTheme.typography.bodyMedium,
              color = colorScheme.onErrorContainer,
          )
        }
      }

      is ComposerDockState.Ready -> {
        val content = targetState.content
        val isIdleMode = content is ComposerDockContent.InputBar && !expanded

        if (isIdleMode) {
          Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedContent(
                targetState = targetState.quotedMessage,
                transitionSpec = {
                  (fadeIn(tween(180)) togetherWith fadeOut(tween(140))).using(
                      SizeTransform(clip = true) { _, _ ->
                        spring(stiffness = Spring.StiffnessMediumLow)
                      },
                  )
                },
                contentAlignment = Alignment.BottomCenter,
                label = "IdleQuotedBannerTransition",
            ) { quoted ->
              quoted?.let {
                QuotedMessageBanner(
                    quotedMessage = it,
                    onDismiss = onClearQuote,
                    onQuotedMessageClick = {},
                    modifier = Modifier.padding(bottom = 6.dp),
                    outerPadding = PaddingValues(bottom = 14.dp),
                )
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
              AnimatedContent(
                  targetState = targetState.quotedMessage,
                  transitionSpec = {
                    (fadeIn(tween(180)) togetherWith fadeOut(tween(140))).using(
                        SizeTransform(clip = true) { _, _ ->
                          spring(stiffness = Spring.StiffnessMediumLow)
                        },
                    )
                  },
                  contentAlignment = Alignment.BottomCenter,
                  label = "ExpandedQuotedBannerTransition",
              ) { quoted ->
                quoted?.let {
                  QuotedMessageBanner(
                      quotedMessage = it,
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
