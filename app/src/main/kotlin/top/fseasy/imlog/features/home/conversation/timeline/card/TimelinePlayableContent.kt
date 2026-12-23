package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormatOrDefault
import top.fseasy.imlog.ui.components.waveform.WaveformSlider
import top.fseasy.imlog.ui.components.waveform.rememberProgressProvider
import top.fseasy.imlog.ui.mapper.mimeTypeToIconResId
import kotlin.time.Duration

@Composable
fun TimelineVoicePill(
    playTarget: MediaPlaybackTarget,
    content: MessageContent.Voice,
    isOwnMessage: Boolean,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val pillWidth = remember(content.duration) { calculatePlayablePillWidth(content.duration) }
  PlayableMediaCapsule(
      playTarget = playTarget,
      waveform = content.waveform,
      contentDuration = content.duration,
      isOwnMessage = isOwnMessage,
      playbackState = playbackState,
      playPositionProvider = playPositionProvider,
      onTogglePlay = onTogglePlay,
      onOpenDetail = onOpenDetail,
      modifier = modifier.width(pillWidth),
  )
}

@Composable
fun TimelineAudioPill(
    playTarget: MediaPlaybackTarget,
    content: MessageContent.Audio,
    isOwnMessage: Boolean,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val resources = LocalResources.current
  val displayName =
      content.displayFilename.toTextString(
          messageType = content.type,
          mimeType = content.mimeType,
          resources = resources,
      )
  val pillWidth = remember(content.duration) { calculatePlayablePillWidth(content.duration) }

  Column(
      modifier = modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    PlayableMediaCapsule(
        playTarget = playTarget,
        waveform = content.waveform,
        contentDuration = content.duration,
        isOwnMessage = isOwnMessage,
        playbackState = playbackState,
        playPositionProvider = playPositionProvider,
        onTogglePlay = onTogglePlay,
        onOpenDetail = onOpenDetail,
        modifier = Modifier.width(pillWidth),
    )

    // 文件名外置在胶囊下方，释放全宽阅读空间，避免挤压圆角胶囊
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onOpenDetail)
                .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
          painter = painterResource(content.mimeType.mimeTypeToIconResId()),
          contentDescription = stringResource(R.string.term_audio_message),
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
          modifier = Modifier.size(14.dp),
      )
      Text(
          text = displayName,
          style = TimelineDefaults.AudioFilenameTextStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PlayableMediaCapsule(
    playTarget: MediaPlaybackTarget,
    waveform: Waveform?,
    contentDuration: Duration?,
    isOwnMessage: Boolean,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val isActive = playbackState.isThisMediaActive(playTarget.playbackId)
  val isPlaying = playbackState.isThisMediaPlaying(playTarget.playbackId)
  val totalDuration =
      playbackState.totalDuration?.takeIf { isActive && it.isPositive() } ?: contentDuration

  val accentColor =
      if (isOwnMessage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
  // 使用 surfaceContainer 确保浅色模式下也有清晰柔和的胶囊轮廓
  val containerColor =
      if (isOwnMessage) {
        MaterialTheme.colorScheme.surfaceContainer
      } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
      }

  val progressProvider =
      rememberProgressProvider(
          progressProvider = playPositionProvider,
          totalDuration = totalDuration,
      )

  val cornerRadius = TimelineDefaults.PlayablePillCornerRadius
  Surface(
      modifier = modifier.height(TimelineDefaults.PlayablePillHeight),
      shape = RoundedCornerShape(cornerRadius),
      color = containerColor,
  ) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      // 1. 极简无圆圈播放/暂停区（左侧保持充裕热区）
      val playPauseDesc =
          stringResource(if (isPlaying) R.string.term_media_pause else R.string.term_media_play)
      Box(
          modifier =
              Modifier.fillMaxHeight()
                  .width(42.dp)
                  .clip(RoundedCornerShape(topStart = cornerRadius, bottomStart = cornerRadius))
                  .clickable(role = Role.Button, onClick = onTogglePlay),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector =
                if (isPlaying) {
                  ImageVector.vectorResource(R.drawable.icon_pause_rounded_nonfill_48)
                } else {
                  Icons.Default.PlayArrow
                },
            contentDescription = playPauseDesc,
            tint = accentColor,
            modifier = Modifier.padding(start = 4.dp).size(22.dp),
        )
      }

      // 2. 右侧整块区（波形 + 时长 + >）：点击进入详情 Bottom Sheet
      Row(
          modifier =
              Modifier.weight(1f)
                  .fillMaxHeight()
                  .clip(RoundedCornerShape(topEnd = cornerRadius, bottomEnd = cornerRadius))
                  .clickable(role = Role.Button, onClick = onOpenDetail)
                  .padding(start = 2.dp, end = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        WaveformSlider(
            progressProvider = progressProvider,
            waveform = waveform,
            tintColor = accentColor,
            onSeek = {},
            stretchToFit = true,
            barWidth = 2.dp,
            barGap = 2.dp,
            barMinHeightRatio = 0.16f,
            interactive = false,
            modifier = Modifier.weight(1f).height(24.dp),
        )

        Spacer(modifier = Modifier.width(8.dp))

        val durationText =
            if (isActive) {
              playPositionProvider().toAppMessageTimeFormatOrDefault()
            } else {
              totalDuration.toCompactVoiceDurationLabel()
            }
        Text(
            text = durationText,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 12.sp,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                ),
            color = if (isActive) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.width(5.dp))

        SmallChevronRightIcon(
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
        )
      }
    }
  }
}

@Composable
private fun SmallChevronRightIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.size(width = 6.dp, height = 10.dp)) {
    val path =
        Path().apply {
          moveTo(1.2.dp.toPx(), 1.2.dp.toPx())
          lineTo(size.width - 1.2.dp.toPx(), size.height / 2f)
          lineTo(1.2.dp.toPx(), size.height - 1.2.dp.toPx())
        }
    drawPath(
        path = path,
        color = color,
        style =
            Stroke(
                width = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
    )
  }
}
