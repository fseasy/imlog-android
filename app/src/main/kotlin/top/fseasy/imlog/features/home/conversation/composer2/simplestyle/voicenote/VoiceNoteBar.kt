package top.fseasy.imlog.features.home.conversation.composer2.simplestyle.voicenote

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.features.home.conversation.components.ActionIconSize
import top.fseasy.imlog.features.home.conversation.components.CircularIconButton
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.VoiceNoteAction
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.VoiceNoteUiState
import top.fseasy.imlog.ui.components.LiveDurationText
import top.fseasy.imlog.ui.components.waveform.LiveRecordingWaveform
import top.fseasy.imlog.ui.components.waveform.WaveformSlider
import top.fseasy.imlog.ui.components.waveform.rememberProgressProvider
import top.fseasy.imlog.ui.theme.ImlogTheme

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
          LiveDurationText(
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
            rememberProgressProvider(
                progressProvider = playPositionProvider,
                totalDuration = pausedState.totalDuration,
            )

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
              interactive = pausedState.isPlayerActive && pausedState.totalDuration.isFinite() &&
                  pausedState.totalDuration.inWholeMilliseconds > 0,
              gestureKey = pausedState.playbackId,
              stretchToFit = true,
              modifier = Modifier.weight(1f).height(28.dp),
          )

          LiveDurationText(
              durationProvider = playPositionProvider,
              style = durationTextStyle,
          )
        }
      }
    }

    // ---------------- 底部：删除 + Pause/Resume + 发送 ----------------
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
                    playbackId = "preview",
                    isPlayingPreview = false,
                    isPlayerActive = true,
                    cachedPosition = Duration.ZERO,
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
