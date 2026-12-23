package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.timeline.TimelineContentNoteUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter
import top.fseasy.imlog.ui.components.LiveDurationText
import top.fseasy.imlog.ui.components.StaticDurationText
import top.fseasy.imlog.ui.components.waveform.WaveformSlider
import top.fseasy.imlog.ui.components.waveform.rememberProgressProvider
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val HORIZONTAL_INSET_DP = 20
private const val BOTTOM_INSET_DP = 24
private const val CAPTION_LINES = 2
private const val FILENAME_MAX_HEIGHT_DP = 96
private const val TITLE_GAP_DP = 20
private const val BAR_WIDTH_DP = 2.5f
private const val WAVE_HEIGHT_DP = 48
private const val CONTROLS_TOP_GAP_DP = 16
private const val CONTROL_BUTTON_GAP_DP = 12
private const val SEEK_SECONDS = 10
private const val PLAY_SIZE_DP = 54
private const val ICON_SIZE_DP = 28
private const val SPEED_INSET_DP = 10
private const val SPEED_VERTICAL_INSET_DP = 8
private const val ASR_GAP_DP = 22
private const val STROKE_DP = 1.8f
private const val ARROW_TOP_DP = 2
private const val ARROW_WING_DP = 4
private const val ARROW_HALF_DP = 3
private const val ARROW_OFFSET_DP = 0.5f
private const val SEEK_FONT_SP = 10
private const val SEEK_TEXT_INSET_DP = 1
private const val SPEED_CORNER_DP = 10

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceDetailBottomSheet(
    message: TimelineMessageUiModel,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    onDismiss: () -> Unit,
    // 预留 ASR 转写插槽：未来接入 ASR 服务后，可直接利用 seekToPosition 实现点击时间戳跳转
    asrSection: (@Composable ColumnScope.(seekToPosition: (Duration) -> Unit) -> Unit)? = null,
) {
  val playable = message.content as? MessageContent.Playable ?: return
  // 无 ASR 内容时直接完整展开紧凑高度；有 ASR 时允许半屏起手再上拉展开
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = asrSection == null)
  val resources = LocalResources.current
  val timeFormatter = LocalImTimeFormatter.current

  val captionText =
      (message.note as? TimelineContentNoteUiModel.Caption)?.text?.takeIf { it.isNotBlank() }
  val filename =
      (playable as? MessageContent.Audio)?.let {
        it.displayFilename.toTextString(it.type, it.mimeType, resources)
      }
  val headerTitle = captionText ?: filename ?: stringResource(R.string.term_voice_detail_title)
  val headerTime =
      "${timeFormatter.formatImDay(message.createdAt)}  ${timeFormatter.formatMessageTime(message.createdAt)}"

  ModalBottomSheet(
      onDismissRequest = onDismiss,
      sheetState = sheetState,
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    ReadMediaPlaybackStateAndRenderForMessage(
        mediaPlaybackUiBridge = mediaPlaybackUiBridge,
        messageId = message.id,
        totalDuration = playable.duration,
    ) { playTarget, playbackState, playPositionProvider ->
      val isActive = playbackState.isThisMediaActive(playTarget.playbackId)
      val isPlaying = playbackState.isThisMediaPlaying(playTarget.playbackId)
      val effectiveTotalDuration =
          playbackState.totalDuration?.takeIf { isActive && it.isPositive() } ?: playable.duration

      val seekToPosition: (Duration) -> Unit = { target ->
        val totalMs = effectiveTotalDuration?.inWholeMilliseconds ?: 0L
        if (totalMs > 0L) {
          val ratio = (target.inWholeMilliseconds.toFloat() / totalMs).coerceIn(0f, 1f)
          mediaPlaybackUiBridge.onSeek(playTarget, ratio)
        }
      }

      val seekByDelta: (Duration) -> Unit = { delta ->
        val totalMs = effectiveTotalDuration?.inWholeMilliseconds ?: 0L
        if (totalMs > 0L) {
          val targetMs =
              (playPositionProvider().inWholeMilliseconds + delta.inWholeMilliseconds).coerceIn(
                  0L,
                  totalMs,
              )
          mediaPlaybackUiBridge.onSeek(playTarget, targetMs.toFloat() / totalMs)
        }
      }

      Column(
          modifier =
              Modifier.fillMaxWidth()
                  .navigationBarsPadding()
                  .padding(horizontal = HORIZONTAL_INSET_DP.dp)
                  .padding(bottom = BOTTOM_INSET_DP.dp),
      ) {
        // 1. 头部：标题 + 时间 + 关闭按钮
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
          Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(TimelineDefaults.RELATED_TEXT_GAP_DP.dp),
          ) {
            // 备注优先作为标题。音频的完整文件名始终可查、可选择，不把长文件名塞回列表。
            if (captionText != null || filename == null) {
              Text(
                  text = headerTitle,
                  style = TimelineTypography.Caption.copy(fontWeight = FontWeight.Medium),
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = CAPTION_LINES,
                  overflow = TextOverflow.Ellipsis,
              )
            }
            if (filename != null) {
              SelectionContainer(
                  modifier =
                      Modifier.heightIn(max = FILENAME_MAX_HEIGHT_DP.dp)
                          .verticalScroll(rememberScrollState()),
              ) {
                Text(
                    text = filename,
                    style =
                        if (captionText == null) TimelineTypography.Caption
                        else TimelineTypography.Secondary,
                    color =
                        if (captionText == null) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Text(
                text = headerTime,
                style = TimelineTypography.Time,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(TimelineDefaults.TOUCH_SIZE_DP.dp),
          ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.term_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Spacer(modifier = Modifier.height(TITLE_GAP_DP.dp))

        // 2. 可精拖进度波形 + 双侧时间
        val progressProvider =
            rememberProgressProvider(
                progressProvider = playPositionProvider,
                totalDuration = effectiveTotalDuration,
            )
        WaveformSlider(
            progressProvider = progressProvider,
            waveform = playable.waveform,
            tintColor = MaterialTheme.colorScheme.primary,
            onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(playTarget, ratio) },
            interactive = true,
            stretchToFit = true,
            barWidth = BAR_WIDTH_DP.dp,
            barGap = WAVE_BAR_GAP_DP.dp,
            modifier = Modifier.fillMaxWidth().height(WAVE_HEIGHT_DP.dp),
        )

        Spacer(modifier = Modifier.height(TimelineDefaults.BLOCK_GAP_DP.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          val durationStyle = TimelineTypography.Detail
          LiveDurationText(
              durationProvider = playPositionProvider,
              style = durationStyle,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          StaticDurationText(
              duration = effectiveTotalDuration,
              style = durationStyle,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Spacer(modifier = Modifier.height(CONTROLS_TOP_GAP_DP.dp))

        // 3. 播放控制栏：快退10s | 主播放按钮 | 快进10s | 倍速
        Box(modifier = Modifier.fillMaxWidth()) {
          Row(
              modifier = Modifier.align(Alignment.Center),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(CONTROL_BUTTON_GAP_DP.dp),
          ) {
            SeekStepButton(
                isForward = false,
                contentDescription = stringResource(R.string.term_media_rewind_10s),
                onClick = { seekByDelta((-SEEK_SECONDS).seconds) },
            )

            Box(
                modifier =
                    Modifier.size(PLAY_SIZE_DP.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(role = Role.Button) {
                          mediaPlaybackUiBridge.onTogglePlay(playTarget)
                        },
                contentAlignment = Alignment.Center,
            ) {
              Icon(
                  imageVector =
                      if (isPlaying) {
                        ImageVector.vectorResource(R.drawable.icon_pause_rounded_nonfill_48)
                      } else {
                        Icons.Default.PlayArrow
                      },
                  contentDescription =
                      stringResource(
                          if (isPlaying) R.string.term_media_pause else R.string.term_media_play,
                      ),
                  tint = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(ICON_SIZE_DP.dp),
              )
            }

            SeekStepButton(
                isForward = true,
                contentDescription = stringResource(R.string.term_media_forward_10s),
                onClick = { seekByDelta(SEEK_SECONDS.seconds) },
            )
          }

          val speedText =
              if (playbackState.speed % 1f == 0f) {
                "${playbackState.speed.toInt()}×"
              } else {
                "${playbackState.speed}×"
              }
          val speedDesc = stringResource(R.string.term_media_speed)
          Box(
              modifier =
                  Modifier.align(Alignment.CenterEnd)
                      .clip(RoundedCornerShape(SPEED_CORNER_DP.dp))
                      .semantics { contentDescription = speedDesc }
                      .clickable(role = Role.Button) {
                        mediaPlaybackUiBridge.onCycleSpeed(playTarget)
                      }
                      .padding(
                          horizontal = SPEED_INSET_DP.dp,
                          vertical = SPEED_VERTICAL_INSET_DP.dp,
                      ),
              contentAlignment = Alignment.Center,
          ) {
            Text(
                text = speedText,
                style = TimelineTypography.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        // 4. 预留 ASR 槽位（当前未传时为零间距、不占高度）
        if (asrSection != null) {
          Spacer(modifier = Modifier.height(ASR_GAP_DP.dp))
          asrSection(seekToPosition)
        }
      }
    }
  }
}

@Composable
private fun SeekStepButton(isForward: Boolean, contentDescription: String, onClick: () -> Unit) {
  val iconColor = MaterialTheme.colorScheme.onSurfaceVariant
  Box(
      modifier =
          Modifier.size(TimelineDefaults.TOUCH_SIZE_DP.dp)
              .clip(CircleShape)
              .semantics { this.contentDescription = contentDescription }
              .clickable(role = Role.Button, onClick = onClick),
      contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.size(ICON_SIZE_DP.dp)) {
      val stroke = STROKE_DP.dp.toPx()
      val inset = stroke
      val arcSize = size.width - inset * 2
      drawArc(
          color = iconColor,
          startAngle = if (isForward) -65f else 245f,
          sweepAngle = if (isForward) 290f else -290f,
          useCenter = false,
          topLeft = Offset(inset, inset),
          size = Size(arcSize, arcSize),
          style = Stroke(width = stroke, cap = StrokeCap.Round),
      )
      val tipX = if (isForward) size.width * 0.72f else size.width * 0.28f
      val tipY = inset + ARROW_TOP_DP.dp.toPx()
      val dir = if (isForward) 1f else -1f
      val arrow =
          Path().apply {
            moveTo(tipX - ARROW_WING_DP.dp.toPx() * dir, tipY - ARROW_HALF_DP.dp.toPx())
            lineTo(tipX, tipY + ARROW_OFFSET_DP.dp.toPx())
            lineTo(tipX - ARROW_WING_DP.dp.toPx() * dir, tipY + ARROW_HALF_DP.dp.toPx())
          }
      drawPath(
          path = arrow,
          color = iconColor,
          style = Stroke(width = stroke, cap = StrokeCap.Round),
      )
    }
    Text(
        text = SEEK_SECONDS.toString(),
        style =
            TimelineTypography.Detail.copy(
                fontSize = SEEK_FONT_SP.sp,
                fontWeight = FontWeight.Bold,
            ),
        color = iconColor,
        modifier = Modifier.padding(top = SEEK_TEXT_INSET_DP.dp),
    )
  }
}
