package top.fseasy.imlog.features.home.conversation.composer2.classicstyle

import android.graphics.BlurMaskFilter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar.InputBar
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.quotedmsgbanner.QuotedMessageBanner
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.voicenote.VoiceNoteBar

fun Modifier.dropShadow(
    shape: Shape,
    color: Color = Color.Black.copy(alpha = 0.08f), // 调淡，太浓会假
    blur: Dp = 12.dp,
    offsetY: Dp = 3.dp,
    offsetX: Dp = 0.dp,
) =
    this.drawBehind {
      val radiusPx = blur.toPx()
      if (radiusPx <= 0f) return@drawBehind

      drawIntoCanvas { canvas ->
        val paint =
            Paint().apply {
              this.color = color
              isAntiAlias = true
              nativePaint.isAntiAlias = true
              // 使用 NORMAL：中心被 Surface 遮住，外圈柔焦漫反射
              nativePaint.maskFilter = BlurMaskFilter(radiusPx, BlurMaskFilter.Blur.NORMAL)
            }

        canvas.save()
        // 偏移量
        canvas.translate(offsetX.toPx(), offsetY.toPx())

        // 关键点：将 Outline 转化为 Path 绘制
        // Android 硬件加速只对 Path 执行 BlurMaskFilter，直接画 RoundRect 会被显卡吞掉滤镜
        val path = Path()
        when (val outline = shape.createOutline(size, layoutDirection, this)) {
          is Outline.Rectangle -> path.addRect(outline.rect)
          is Outline.Rounded -> path.addRoundRect(outline.roundRect)
          is Outline.Generic -> path.addPath(outline.path)
        }

        canvas.drawPath(path, paint)
        canvas.restore()
      }
    }

@Composable
internal fun DockFloatingContent(
    dockState: ComposerDockState,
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
  val shape = RoundedCornerShape(20.dp)

  Surface(
      modifier =
          modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .dropShadow(
                  shape = shape,
                  blur = 10.dp,
                  offsetY = 3.dp,
                  color = Color.Black.copy(alpha = 0.06f),
              ),
      shape = shape,
      color = MaterialTheme.colorScheme.surface,
      border =
          BorderStroke(
              width = 0.8.dp,
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
          ),
  ) {
    AnimatedContent(
        targetState = dockState,
        transitionSpec = {
          // Initializing -> Ready 瞬间就位，不做多余渐变动画
          if (initialState is ComposerDockState.Initializing) {
            EnterTransition.None togetherWith ExitTransition.None
          } else {
            fadeIn() togetherWith fadeOut()
          }
        },
        contentKey = { state ->
          when (state) {
            is ComposerDockState.Initializing -> "Initializing"
            is ComposerDockState.Ready ->
                when (state.content) {
                  is ComposerDockContent.VoiceNote -> "VoiceNote"
                  is ComposerDockContent.InputBar -> "ComposerBar"
                }
          }
        },
        label = "ComposerDockFloatingContentTransition",
    ) { targetState ->
      when (targetState) {
        is ComposerDockState.Initializing -> {
          // 保持与 ComposerBar 一致的最小高度，防止冷启动高度跳变
          Spacer(modifier = Modifier.fillMaxWidth().height(62.dp))
        }
        is ComposerDockState.Ready -> {
          Column(modifier = Modifier.fillMaxWidth()) {
            // 1. 顶部引用消息条：InputBar 与 VoiceNote 模式下共用
            AnimatedVisibility(visible = targetState.quotedMessage != null) {
              targetState.quotedMessage?.let { quoted ->
                QuotedMessageBanner(
                    quotedMessage = quoted,
                    onDismiss = onClearQuote,
                    onQuotedMessageClick = {},
                )
              }
            }
            // 2. 下方主体切换区
            when (val content = targetState.content) {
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
                    isHoldToRecordMode = content.isHoldToRecordMode,
                    isAttachmentPanelActive = targetState.activePanel.isAttachmentActive(),
                    textFieldState = textFieldState,
                    onTextFieldFocusChanged = onTextFieldFocusChanged,
                    onHoldToRecordAction = onHoldToRecordAction,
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
