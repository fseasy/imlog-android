package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Duration
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.features.home.conversation.timeline.MessageSenderUiModel
import top.fseasy.imlog.ui.components.avatar.UserAvatarImage
import top.fseasy.imlog.ui.components.waveform.WaveformWithProgressColumn
import top.fseasy.imlog.ui.mapper.mimeTypeToIconResId

@Composable
fun AudioMessageContent(
    playTarget: MediaPlaybackTarget,
    content: MessageContent.Audio,
    isOwnMessage: Boolean,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSpeedChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val accentColor =
      if (isOwnMessage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary

  PlayableAudioContent(
      playTarget = playTarget,
      waveform = content.waveform,
      contentDuration = content.duration,
      isOwnMessage = isOwnMessage,
      playbackState = playbackState,
      playPositionProvider = playPositionProvider,
      onTogglePlay = onTogglePlay,
      onSeek = onSeek,
      onSpeedChange = onSpeedChange,
      modifier = modifier,
      inactiveLeadingContent = {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(accentColor.copy(alpha = 0.12f), CircleShape)
                    .padding(7.dp),
            contentAlignment = Alignment.Center,
        ) {
          Icon(
              painter = painterResource(content.mimeType.mimeTypeToIconResId()),
              contentDescription = stringResource(R.string.term_audio_message),
              tint = accentColor,
              modifier = Modifier.fillMaxSize(),
          )
        }
      },
  )
}

@Composable
fun VoiceMessageContent(
    playTarget: MediaPlaybackTarget,
    sender: MessageSenderUiModel,
    content: MessageContent.Voice,
    isOwnMessage: Boolean,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSpeedChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val accentColor =
      if (isOwnMessage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary

  PlayableAudioContent(
      playTarget = playTarget,
      waveform = content.waveform,
      contentDuration = content.duration,
      isOwnMessage = isOwnMessage,
      playbackState = playbackState,
      playPositionProvider = playPositionProvider,
      onTogglePlay = onTogglePlay,
      onSeek = onSeek,
      onSpeedChange = onSpeedChange,
      modifier = modifier,
      inactiveLeadingContent = {
        if (isOwnMessage) {
          // 自己记录的语音直接显示干净的麦克风图标，不重复绘制个人头像
          Box(
              modifier =
                  Modifier.fillMaxSize()
                      .background(accentColor.copy(alpha = 0.12f), CircleShape)
                      .padding(7.dp),
              contentAlignment = Alignment.Center,
          ) {
            Icon(
                painter = painterResource(R.drawable.icon_mic_rounded_24),
                contentDescription = stringResource(R.string.term_voice_message),
                tint = accentColor,
                modifier = Modifier.fillMaxSize(),
            )
          }
        } else {
          // AI Bot 语音保留头像 + 麦克风角标增强区分度
          Box(modifier = Modifier.fillMaxSize()) {
            UserAvatarImage(
                model = sender.avatar,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
            Box(
                modifier =
                    Modifier.size(14.dp)
                        .align(Alignment.BottomEnd)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .padding(2.dp),
                contentAlignment = Alignment.Center,
            ) {
              Icon(
                  painter = painterResource(R.drawable.icon_mic_rounded_24),
                  contentDescription = stringResource(R.string.term_voice_message),
                  tint = accentColor,
                  modifier = Modifier.fillMaxSize(),
              )
            }
          }
        }
      },
  )
}

/** @param contentDuration duration from message content metadata */
@Composable
private fun PlayableAudioContent(
    playTarget: MediaPlaybackTarget,
    waveform: Waveform?,
    contentDuration: Duration?,
    isOwnMessage: Boolean,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSpeedChange: () -> Unit,
    inactiveLeadingContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
  val isActive = playbackState.isThisMediaActive(playTarget.playbackId)
  val isPlaying = playbackState.isThisMediaPlaying(playTarget.playbackId)

  val totalDuration =
      playbackState.totalDuration?.takeIf { isActive && it.isPositive() } ?: contentDuration

  // 新版卡片为中性浅底色，不能再使用 onPrimary（白色会隐形），改用 primary / secondary
  val tintColor =
      if (isOwnMessage) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.secondary
      }

  Row(
      modifier = modifier.padding(vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // 1. Leftmost area (Speed badge when active / custom leading icon when inactive)
    Box(
        modifier = Modifier.size(36.dp),
        contentAlignment = Alignment.Center,
    ) {
      if (isActive) {
        PlaybackSpeedBadge(
            playbackSpeed = playbackState.speed,
            tintColor = tintColor,
            onClick = onSpeedChange,
        )
      } else {
        inactiveLeadingContent()
      }
    }

    // 2. Play / Pause Button
    val playPauseDescription =
        stringResource(if (isPlaying) R.string.term_media_pause else R.string.term_media_play)
    IconButton(
        onClick = onTogglePlay,
        modifier = Modifier.size(40.dp),
    ) {
      Icon(
          imageVector =
              if (isPlaying) {
                ImageVector.vectorResource(R.drawable.icon_pause_rounded_nonfill_48)
              } else {
                Icons.Default.PlayArrow
              },
          contentDescription = playPauseDescription,
          tint = tintColor,
          modifier = Modifier.size(28.dp),
      )
    }

    Spacer(modifier = Modifier.width(4.dp))

    // 3. Waveform + Time info
    WaveformWithProgressColumn(
        waveform = waveform,
        totalDuration = totalDuration,
        playPositionProvider = playPositionProvider,
        onSeek = onSeek,
        tintColor = tintColor,
        modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun PlaybackSpeedBadge(
    playbackSpeed: Float,
    tintColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val speedText =
      if (playbackSpeed % 1.0f == 0f) {
        "${playbackSpeed.toInt()}X"
      } else {
        "${playbackSpeed}X"
      }

  Box(
      modifier =
          modifier
              .fillMaxSize()
              .clip(CircleShape)
              .background(tintColor.copy(alpha = 0.14f))
              .clickable(role = Role.Button, onClick = onClick),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = speedText,
        style =
            MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
            ),
        color = tintColor,
    )
  }
}
