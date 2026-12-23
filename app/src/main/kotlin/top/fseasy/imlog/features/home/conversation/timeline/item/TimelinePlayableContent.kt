package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ln
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.ui.commonmain.util.secondsToAppMessageTimeFormat
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormatOrDefault
import top.fseasy.imlog.ui.components.waveform.WaveformSlider
import top.fseasy.imlog.ui.components.waveform.rememberProgressProvider

private const val OTHER_PLAYER_ALPHA = 0.72f
private const val PLAYABLE_PILL_HEIGHT_DP = 40
private const val AUDIO_MIN_HEIGHT_DP = 56
private const val VOICE_SCALE_ALLOWANCE_DP = 54
private const val PLAY_ICON_SIZE_DP = 24
private const val PLAYER_END_INSET_DP = 12
private const val VOICE_WAVE_HEIGHT_DP = 24
private const val AUDIO_WAVE_HEIGHT_DP = 16
private const val AUDIO_INSET_Y_DP = 9
private const val CHEVRON_ALPHA = 0.55f
private const val WAVE_TO_DURATION_GAP_DP = 8
private const val WAVE_BAR_WIDTH_DP = 2
internal const val WAVE_BAR_GAP_DP = 2
private const val WAVE_BAR_MIN_RATIO = 0.16f
private const val PILL_SATURATION_SECONDS = 45L
private const val PLAYABLE_PILL_MIN_WIDTH_DP = 140
private const val PLAYABLE_PILL_MAX_WIDTH_DP = 264
private const val PLAYABLE_PILL_RADIUS_DP = PLAYABLE_PILL_HEIGHT_DP / 2f
private const val VOICE_SECOND_UNIT = "s"

/** Voice 使用随时长变化的胶囊，Audio 在同一个容器中显示文件名、波形和时长。 */
@Composable
fun TimelinePlayableContent(
    playTarget: MediaPlaybackTarget,
    content: MessageContent.Playable,
    isOwnMessage: Boolean,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val isActive = playbackState.isThisMediaActive(playTarget.playbackId)
  val isPlaying = playbackState.isThisMediaPlaying(playTarget.playbackId)
  val total =
      playbackState.totalDuration?.takeIf { isActive && it.isPositive() } ?: content.duration
  val colors = MaterialTheme.colorScheme
  val accent = if (isOwnMessage) colors.primary else colors.secondary
  val background =
      if (isOwnMessage) colors.surfaceContainer else colors.surface.copy(alpha = OTHER_PLAYER_ALPHA)
  val filename =
      (content as? MessageContent.Audio)?.let {
        it.displayFilename.toTextString(it.type, it.mimeType, LocalResources.current)
      }
  val isVoice = filename == null
  val minHeight = if (isVoice) PLAYABLE_PILL_HEIGHT_DP.dp else AUDIO_MIN_HEIGHT_DP.dp
  // 大字号时给时长额外留出空间，父布局仍可约束最终宽度。
  val width =
      if (isVoice) {
        val extra =
            VOICE_SCALE_ALLOWANCE_DP.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)
        (calculatePlayablePillWidth(content.duration) + extra).coerceAtMost(
            ATTACHMENT_MAX_WIDTH_DP.dp,
        )
      } else ATTACHMENT_MAX_WIDTH_DP.dp

  AttachmentRow(
      minHeight = minHeight,
      modifier = modifier.width(width),
      radius = if (isVoice) PLAYABLE_PILL_RADIUS_DP.dp else TimelineDefaults.CARD_CORNER_DP.dp,
      color = background,
  ) {
    // 两块独立触摸区域。左侧直接播放/暂停，右侧整块打开详情。
    Box(
        modifier =
            Modifier.width(TimelineDefaults.TOUCH_SIZE_DP.dp)
                .heightIn(min = minHeight)
                .clickable(role = Role.Button, onClick = onTogglePlay),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          imageVector =
              if (isPlaying) ImageVector.vectorResource(R.drawable.icon_pause_rounded_nonfill_48)
              else Icons.Default.PlayArrow,
          contentDescription =
              stringResource(
                  if (isPlaying) R.string.term_media_pause else R.string.term_media_play,
              ),
          tint = accent,
          modifier = Modifier.size(PLAY_ICON_SIZE_DP.dp),
      )
    }

    Row(
        modifier =
            Modifier.weight(1f)
                .heightIn(min = minHeight)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.timeline_open_audio_detail),
                    onClick = onOpenDetail,
                )
                .padding(end = PLAYER_END_INSET_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TimelineDefaults.CHEVRON_GAP_DP.dp),
    ) {
      val wave: @Composable (Modifier) -> Unit = { waveModifier ->
        PlaybackWaveRow(
            waveform = content.waveform,
            duration = total,
            isActive = isActive,
            position = playPositionProvider,
            accent = accent,
            height = if (isVoice) VOICE_WAVE_HEIGHT_DP.dp else AUDIO_WAVE_HEIGHT_DP.dp,
            modifier = waveModifier,
        )
      }
      if (filename == null) {
        wave(Modifier.weight(1f))
      } else {
        AttachmentLabel(
            filename = filename,
            modifier = Modifier.weight(1f).padding(vertical = AUDIO_INSET_Y_DP.dp),
        ) {
          wave(Modifier)
        }
      }
      TimelineChevron(colors.onSurfaceVariant.copy(alpha = CHEVRON_ALPHA))
    }
  }
}

@Composable
private fun PlaybackWaveRow(
    waveform: Waveform?,
    duration: Duration?,
    isActive: Boolean,
    position: () -> Duration,
    accent: Color,
    height: Dp,
    modifier: Modifier = Modifier,
) {
  val progress = rememberProgressProvider(progressProvider = position, totalDuration = duration)
  Row(
      modifier = modifier,
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(WAVE_TO_DURATION_GAP_DP.dp),
  ) {
    // 列表中的波形只显示进度。精确拖动和倍速控制留给详情页。
    WaveformSlider(
        progressProvider = progress,
        waveform = waveform,
        tintColor = accent,
        onSeek = {},
        stretchToFit = true,
        barWidth = WAVE_BAR_WIDTH_DP.dp,
        barGap = WAVE_BAR_GAP_DP.dp,
        barMinHeightRatio = WAVE_BAR_MIN_RATIO,
        interactive = false,
        modifier = Modifier.weight(1f).height(height),
    )
    PlaybackTime(isActive, duration, position, accent)
  }
}

@Composable
private fun PlaybackTime(
    isActive: Boolean,
    total: Duration?,
    position: () -> Duration,
    accent: Color,
) {
  // 在最小作用域内读进度。仅当整秒改变时重新格式化，避免高频重组整个消息。
  val label =
      if (isActive) {
        val currentPosition by rememberUpdatedState(position)
        val second by remember { derivedStateOf { currentPosition().inWholeSeconds } }
        second.seconds.toAppMessageTimeFormatOrDefault()
      } else {
        total.toCompactVoiceDurationLabel()
      }
  Text(
      text = label,
      style = TimelineTypography.Detail,
      fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
      color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
  )
}

fun Duration?.toCompactVoiceDurationLabel(): String {
  if (this == null) return "--"
  if (inWholeMilliseconds < 1_000L) return "<1$VOICE_SECOND_UNIT"
  val totalSeconds = inWholeSeconds
  return if (totalSeconds < 60L) {
    "$totalSeconds$VOICE_SECOND_UNIT"
  } else {
    totalSeconds.secondsToAppMessageTimeFormat()
  }
}

/** 仅语音随时长变化。延续原来的对数曲线，达到上限后保持宽度稳定。 */
fun calculatePlayablePillWidth(duration: Duration?): Dp {
  val secs = (duration?.inWholeSeconds ?: 1L).coerceAtLeast(1L)
  val ratio = (ln(secs + 1.0) / ln(PILL_SATURATION_SECONDS + 1.0)).toFloat().coerceIn(0f, 1f)
  return (PLAYABLE_PILL_MIN_WIDTH_DP +
          (PLAYABLE_PILL_MAX_WIDTH_DP - PLAYABLE_PILL_MIN_WIDTH_DP) * ratio)
      .dp
}
