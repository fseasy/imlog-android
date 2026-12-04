package top.fseasy.imlog.features.home.conversation.composer2.classic.voicenote

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.features.home.conversation.timeline.messagebubble.WaveformSlider
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormat
import top.fseasy.imlog.ui.components.PlayerDurationText
import top.fseasy.imlog.ui.theme.ImlogTheme

@Immutable
sealed interface VoiceNoteUiState {
  data class Recording(
      val baseWaveform: Waveform? = null,
  ) : VoiceNoteUiState

  data class Paused(
      val waveform: Waveform,
      val totalDuration: Duration,
      val isPlayingPreview: Boolean,
  ) : VoiceNoteUiState
}

sealed interface VoiceNoteAction {
  data object Delete : VoiceNoteAction

  data object PauseRecording : VoiceNoteAction

  data object ResumeRecording : VoiceNoteAction

  data object TogglePlayPreview : VoiceNoteAction

  data class SeekPreview(val progress: Float) : VoiceNoteAction

  data object Send : VoiceNoteAction
}

@Composable
fun VoiceNoteBar(
    uiState: VoiceNoteUiState,
    recordingDurationProvider: () -> Duration,
    pulseProvider: () -> Float,
    playPositionProvider: () -> Duration,
    onAction: (VoiceNoteAction) -> Unit,
    modifier: Modifier = Modifier,
) {
  val isPaused = uiState is VoiceNoteUiState.Paused
  val colorScheme = MaterialTheme.colorScheme
  val durationTextStyle =
      MaterialTheme.typography.bodyLarge.copy(
          fontWeight = FontWeight.Bold,
          color = colorScheme.onSurface,
      )

  Column(
      modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    // ---------------- 顶部：录音实时波形 / 暂停试听波形 ----------------
    AnimatedContent(
        targetState = isPaused,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "VoiceNoteTopTrackTransition",
    ) { paused ->
      if (!paused) {
        val recordingState = uiState as? VoiceNoteUiState.Recording
        // [Recording 录音中]：左侧时间 + 右侧随时间向左流动的波形
        Row(
            modifier = Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          RecordingDurationText(
              durationProvider = recordingDurationProvider,
              style = durationTextStyle,
          )

          LiveRecordingWaveform(
              pulseProvider = pulseProvider,
              baseWaveform = recordingState?.baseWaveform,
              barColor = colorScheme.primary.copy(alpha = 0.75f),
              modifier = Modifier.weight(1f).height(28.dp),
          )
        }
      } else {
        val pausedState = uiState as? VoiceNoteUiState.Paused ?: return@AnimatedContent
        val progressProvider =
            remember(pausedState.totalDuration, playPositionProvider) {
              {
                val totalMs = pausedState.totalDuration.inWholeMilliseconds
                if (totalMs > 0L) {
                  (playPositionProvider().inWholeMilliseconds.toFloat() / totalMs.toFloat())
                      .coerceIn(0f, 1f)
                } else {
                  0f
                }
              }
            }

        // [Paused 试听中]：左侧播放按钮 + 中间波形进度条 + 右侧时间
        Row(
            modifier = Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          CircularIconButton(
              onClick = { onAction(VoiceNoteAction.TogglePlayPreview) },
          ) {
            Icon(
                imageVector =
                    if (pausedState.isPlayingPreview) {
                      ImageVector.vectorResource(R.drawable.icon_pause_rounded_fill_48)
                    } else {
                      Icons.Rounded.PlayArrow
                    },
                contentDescription = "Play or Pause",
                tint = colorScheme.onSurface,
                modifier = Modifier.size(ActionIconSize),
            )
          }

          WaveformSlider(
              progressProvider = progressProvider,
              waveform = pausedState.waveform,
              tintColor = colorScheme.primary,
              onSeek = { ratio -> onAction(VoiceNoteAction.SeekPreview(ratio)) },
              stretchToFit = true,
              modifier = Modifier.weight(1f).height(28.dp),
          )

          DraftPreviewDurationText(
              playPositionProvider = playPositionProvider,
              totalDuration = pausedState.totalDuration,
              style = durationTextStyle,
          )
        }
      }
    }

    // ---------------- 底部：删除 + Pause/Continue + 发送 ----------------
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      CircularIconButton(
          onClick = { onAction(VoiceNoteAction.Delete) },
          backgroundColor = colorScheme.errorContainer,
      ) {
        Icon(
            painter = painterResource(R.drawable.icon_delete_rounded_24_scale_70pct),
            contentDescription = stringResource(R.string.btn_delete),
            tint = colorScheme.error,
            modifier = Modifier.size(ActionIconSize),
        )
      }

      VoiceNoteCenterActionButton(
          isPaused = isPaused,
          onPauseClick = { onAction(VoiceNoteAction.PauseRecording) },
          onResumeClick = { onAction(VoiceNoteAction.ResumeRecording) },
      )

      CircularIconButton(
          onClick = { onAction(VoiceNoteAction.Send) },
          backgroundColor = colorScheme.primary,
      ) {
        Icon(
            painter = painterResource(R.drawable.icon_arrow_upward_alt_24px),
            contentDescription = stringResource(R.string.composer_send_btn_desc),
            tint = colorScheme.onPrimary,
            modifier = Modifier.size(ActionIconSize),
        )
      }
    }
  }
}

@Composable
private fun RecordingDurationText(
    durationProvider: () -> Duration,
    style: TextStyle,
) {
  // 只有秒数文本真正变化时，才重组这一个 Text
  val formattedText by
      remember(durationProvider) {
        derivedStateOf { durationProvider().toAppMessageTimeFormat() }
      }
  PlayerDurationText(text = formattedText, style = style)
}

@Composable
private fun DraftPreviewDurationText(
    playPositionProvider: () -> Duration,
    totalDuration: Duration,
    style: TextStyle,
) {
  val formattedText by
      remember(playPositionProvider, totalDuration) {
        derivedStateOf {
          val pos = playPositionProvider()
          val displayDuration = if (pos > Duration.ZERO) pos else totalDuration
          displayDuration.toAppMessageTimeFormat()
        }
      }
  PlayerDurationText(text = formattedText, style = style)
}

@Composable
fun VoiceNoteCenterActionButton(
    isPaused: Boolean,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme

  val buttonBgColor by
      animateColorAsState(
          targetValue =
              if (isPaused) colorScheme.secondaryContainer else colorScheme.surfaceContainerHigh,
          animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
          label = "VoiceNoteButtonBgColor",
      )

  val buttonContentColor by
      animateColorAsState(
          targetValue = if (isPaused) colorScheme.onSecondaryContainer else colorScheme.onSurface,
          animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
          label = "VoiceNoteButtonContentColor",
      )

  val borderStroke =
      if (!isPaused) {
        BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.6f))
      } else {
        null
      }

  FilledTonalButton(
      onClick = { if (isPaused) onResumeClick() else onPauseClick() },
      modifier = modifier.height(ActionButtonSize).widthIn(min = 146.dp),
      shape = RoundedCornerShape(8.dp),
      border = borderStroke,
      colors =
          ButtonDefaults.filledTonalButtonColors(
              containerColor = buttonBgColor,
              contentColor = buttonContentColor,
          ),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
  ) {
    AnimatedContent(
        targetState = isPaused,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "VoiceNoteButtonContentTransition",
    ) { paused ->
      val icon =
          if (paused) painterResource(R.drawable.icon_mic_rounded_24)
          else painterResource(R.drawable.icon_pause_rounded_nonfill_24)
      val label =
          if (paused) stringResource(R.string.composer_voice_note_btn_resume)
          else stringResource(R.string.composer_voice_note_btn_pause)
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
            painter = icon,
            contentDescription = label,
            modifier = Modifier.size(18.dp),
        )
        Text(text = label, maxLines = 1)
      }
    }
  }
}

@Preview(name = "VoiceNote - Light", showBackground = true)
@Preview(
    name = "VoiceNote - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun VoiceNoteBarPreview() {
  val sampleWaveform = remember {
    Waveform(floatArrayOf(0.2f, 0.5f, 0.8f, 0.4f, 0.9f, 0.6f, 0.3f, 0.7f, 0.5f, 0.2f))
  }
  ImlogTheme {
    Surface {
      Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        VoiceNoteBar(
            uiState = VoiceNoteUiState.Recording(),
            recordingDurationProvider = { 12.seconds },
            pulseProvider = { 0.6f },
            playPositionProvider = { Duration.ZERO },
            onAction = {},
        )
        VoiceNoteBar(
            uiState =
                VoiceNoteUiState.Paused(
                    waveform = sampleWaveform,
                    totalDuration = 12.seconds,
                    isPlayingPreview = false,
                ),
            recordingDurationProvider = { Duration.ZERO },
            pulseProvider = { 0f },
            playPositionProvider = { 4.seconds },
            onAction = {},
        )
      }
    }
  }
}
