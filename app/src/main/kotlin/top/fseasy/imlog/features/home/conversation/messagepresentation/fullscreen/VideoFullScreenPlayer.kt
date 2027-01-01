package top.fseasy.imlog.features.home.conversation.messagepresentation.fullscreen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.port.player.PlayerStatus
import top.fseasy.imlog.domain.port.player.VideoSurfaceSource
import top.fseasy.imlog.features.home.conversation.PlaybackActionIcon
import top.fseasy.imlog.features.home.conversation.messagepresentation.TranscriptState
import top.fseasy.imlog.features.home.conversation.messagepresentation.components.TranscriptSection
import top.fseasy.imlog.features.home.conversation.toCoilThumbnailCacheKey
import top.fseasy.imlog.features.home.conversation.toOverlayItemKey
import top.fseasy.imlog.ui.components.LiveDurationText
import top.fseasy.imlog.ui.components.MediaVideoSurface
import top.fseasy.imlog.ui.components.MonospaceText
import top.fseasy.imlog.ui.components.StaticDurationText
import top.fseasy.imlog.ui.components.gesture.DismissSource
import top.fseasy.imlog.ui.components.gesture.DismissibleBox
import top.fseasy.imlog.ui.components.gesture.ZoomableBox
import top.fseasy.imlog.ui.components.gesture.onUnconsumedTap
import top.fseasy.imlog.ui.components.gesture.rememberDismissState
import top.fseasy.imlog.ui.components.gesture.rememberTransformHandoverChain
import top.fseasy.imlog.ui.components.gesture.rememberZoomableState
import top.fseasy.imlog.ui.components.overlaylayout.OverlayLayoutScope
import top.fseasy.imlog.ui.components.overlaylayout.OverlayTransitionPhase
import top.fseasy.imlog.ui.components.overlaylayout.PreviewOverlayLayoutScope
import top.fseasy.imlog.ui.components.waveform.WaveformSlider
import top.fseasy.imlog.ui.components.waveform.rememberProgressProvider
import top.fseasy.imlog.ui.theme.ImlogTheme

@Composable
internal fun OverlayLayoutScope.VideoFullScreenPlayer(
    target: MediaPlaybackTarget,
    id: MessageId,
    thumbnail: AppManagedPathModel.Internal? = null,
    aspectRatio: Float? = null,
    duration: Duration?,
    waveform: Waveform?,
    transcript: (@Composable () -> TranscriptState)? = null,
    videoSurfaceSource: VideoSurfaceSource,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSpeedCycle: () -> Unit,
    modifier: Modifier = Modifier,
) {

  var areControlsVisible by remember { mutableStateOf(true) }
  val toggleControlsVisible = { areControlsVisible = !areControlsVisible }

  val overlayItemKey = toOverlayItemKey(id)
  val zoomState = rememberZoomableState(overlayItemKey)
  val dismissState = rememberDismissState(overlayItemKey)

  val dismissFromVisualRect =
      remember(overlayItemKey) {
        { this.dismiss(overlayItemKey) }
      }

  val coroutineScope = rememberCoroutineScope()
  var zoomJob by remember { mutableStateOf<Job?>(null) }

  val handoverChain = rememberTransformHandoverChain(zoomState, dismissState)

  DismissibleBox(
      state = dismissState,
      enabled = { !zoomState.isZoomed },
      drawBackground = false,
      onDismissRequest = dismissFromVisualRect,
      animateSwipeDismiss = false,
      modifier =
          modifier
              .fillMaxSize()
              .onUnconsumedTap(
                  key = overlayItemKey,
                  onTap = toggleControlsVisible,
                  onDoubleTap = { offset ->
                    // only reset room. this offset maybe weird as it's out of the image, so don't
                    // zoom in
                    if (zoomState.isZoomed) {
                      zoomJob?.cancel()
                      zoomJob = coroutineScope.launch { zoomState.toggleZoom(offset) }
                    }
                  },
              )
              .overlayInteractiveTarget(
                  itemKey = overlayItemKey,
                  backgroundAlphaProvider = { dismissState.backgroundAlpha },
                  dismissTransformHandoverProvider = { handoverChain },
              ),
  ) {
    ZoomableBox(
        state = zoomState,
        coroutineScope = coroutineScope,
        onSingleTap = toggleControlsVisible,
        modifier = Modifier.fillMaxSize(),
    ) {
      // 一个会话共享播放器。尚未切到目标视频时不能显示上一条视频的画面。
      val attached = playbackState.isThisMediaActive(target.playbackId)
      // 首帧属于本次挂载的 Surface。暂停和拖动进度时保留画面，重新挂载后再等首帧。
      val firstFrame = remember(id, attached) { mutableStateOf(false) }
      if (attached) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          MediaVideoSurface(
              surfaceSource = videoSurfaceSource,
              mediaId = target.playbackId,
              initialAspectRatio = aspectRatio,
              onFrameVisible = { firstFrame.value = it },
          )
        }
      }
      if (!firstFrame.value || transitionPhase == OverlayTransitionPhase.Entering) {
        val context = LocalContext.current
        val poster = remember(context, id, thumbnail) {
          ImageRequest.Builder(context).data(thumbnail)
              .placeholderMemoryCacheKey(toCoilThumbnailCacheKey(id)).build()
        }
        AsyncImage(
            model = poster,
            contentDescription = null,
            modifier = Modifier.fillMaxSize().background(Color.Black),
            fallback = painterResource(R.drawable.icon_broken_image),
            error = painterResource(R.drawable.icon_error),
        )
      }
    }

    // Hidden controls during dismissing. state is discrete, so recomposition is acceptable
    val isOverlayTransitioning = this.transitionPhase.isTransitioning
    val isInteractingDismiss = dismissState.activeSource != DismissSource.None
    val shouldShowControls = (areControlsVisible || playbackState.status == PlayerStatus.Error) &&
        !isOverlayTransitioning && !isInteractingDismiss
    AnimatedVisibility(
        visible = shouldShowControls,
        enter = fadeIn(animationSpec = tween(200)),
        exit = fadeOut(animationSpec = tween(100)),
        modifier = Modifier.fillMaxSize(),
    ) {
      ControlsOverlay(
          playTarget = target,
          duration = duration,
          waveform = waveform,
          transcript = transcript,
          playbackState = playbackState,
          playPositionProvider = playPositionProvider,
          onTogglePlay = onTogglePlay,
          onSeek = onSeek,
          onSpeedCycle = onSpeedCycle,
          onExit = dismissFromVisualRect,
      )
    }
  }
}

/** For single hand operation convenience */
private const val EXTRA_START_PADDING_IN_DP = 12

@Composable
private fun ControlsOverlay(
    playTarget: MediaPlaybackTarget,
    duration: Duration?,
    waveform: Waveform?,
    transcript: (@Composable () -> TranscriptState)?,
    playbackState: MediaPlaybackState,
    playPositionProvider: () -> Duration,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSpeedCycle: () -> Unit,
    onExit: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize()) {
    if (playbackState.status == PlayerStatus.Error) {
      Text(
          stringResource(R.string.video_play_failed),
          modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.75f))
              .padding(12.dp),
          color = Color.White,
      )
    }
    // close button
    IconButton(
        onClick = onExit,
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Transparent),
        modifier =
            Modifier.align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(8.dp)
                .padding(start = EXTRA_START_PADDING_IN_DP.dp)
                .size(48.dp), // 保持 48dp 的点击手感
    ) {
      Box(
          modifier =
              Modifier.size(32.dp) // 视觉小黑圈
                  .background(
                      color = Color.Black.copy(alpha = 0.5f),
                      shape = CircleShape,
                  ),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.term_close),
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
      }
    }

    if (transcript != null) {
      var expanded by rememberSaveable { mutableStateOf(false) }
      Surface(
          modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding()
              .padding(start = 80.dp, end = 12.dp, top = 12.dp),
          shape = RoundedCornerShape(16.dp),
      ) {
        Column(horizontalAlignment = Alignment.End) {
          TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(R.string.message_transcript) + if (expanded) " ▴" else " ▾")
          }
          if (expanded) {
            TranscriptSection(
                state = transcript(),
                seekEnabled = playbackState.canSeek(playTarget.playbackId),
                seek = { position ->
                  val total = playbackState.totalDuration?.takeIf { it.isPositive() } ?: duration
                  if (total != null && total.isPositive() && total.isFinite()) {
                    onSeek((position / total).toFloat().coerceIn(0f, 1f))
                  }
                },
                modifier = Modifier.heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.4f)
                    .padding(horizontal = 12.dp).padding(bottom = 12.dp),
            )
          }
        }
      }
    }

    PlayControllerDock(
        target = playTarget,
        playbackState = playbackState,
        waveform = waveform,
        onTogglePlay = onTogglePlay,
        onSeek = onSeek,
        onSpeedCycle = onSpeedCycle,
        positionProvider = playPositionProvider,
        modifier =
            Modifier.fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 24.dp),
    )
  }
}

@Composable
private fun PlayControllerDock(
    target: MediaPlaybackTarget,
    playbackState: MediaPlaybackState,
    waveform: Waveform?,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSpeedCycle: () -> Unit,
    positionProvider: () -> Duration,
    modifier: Modifier = Modifier,
) {
  val totalDuration = playbackState.totalDuration
  val tintColor = Color.White

  // 记录用户是否点击过倍速（初始未点击显示“倍速”，点击后显示数值）
  var hasInteractedSpeed by rememberSaveable { mutableStateOf(false) }

  // 统一行高与间距参数，用于右侧实现严格的上下镜像对称
  val timeLineHeight = 14.dp
  val verticalSpacing = 4.dp

  Row(
      modifier = modifier.height(IntrinsicSize.Min), // 左右两列等高
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // 左侧：足够大的播放大按钮，填满高度且为正方形
    // 因右列上下对称，大按钮垂直居中时，其尖尖自然对准波形中轴，上沿与 time/duration 平齐
    IconButton(
        onClick = onTogglePlay,
        modifier =
            Modifier.fillMaxHeight().aspectRatio(1f).padding(start = EXTRA_START_PADDING_IN_DP.dp),
    ) {
      PlaybackActionIcon(
          state = playbackState,
          playbackId = target.playbackId,
          filled = true,
          tint = tintColor,
          modifier = Modifier.fillMaxSize(), // 图标视觉比例适中居中
      )
    }

    // 右侧列：三段式布局（顶部时间 - 中间波形 - 底部镜像占位）
    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
    ) {
      // 1. 顶部行：time / duration（靠左对齐）
      Row(
          modifier = Modifier.fillMaxWidth().height(timeLineHeight),
          horizontalArrangement = Arrangement.Start,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        val durationTextStyle = MaterialTheme.typography.labelSmall
        val durationTextColor = tintColor.copy(alpha = 0.7f)
        LiveDurationText(positionProvider, style = durationTextStyle, color = durationTextColor)
        MonospaceText(text = "/", style = durationTextStyle, color = durationTextColor)
        StaticDurationText(totalDuration, style = durationTextStyle, color = durationTextColor)
      }

      // 2. 中间行：amplitudes
      val progressProvider =
          rememberProgressProvider(
              progressProvider = positionProvider,
              totalDuration = totalDuration,
          )
      WaveformSlider(
          progressProvider = progressProvider,
          waveform = waveform,
          tintColor = tintColor,
          onSeek = onSeek,
          interactive = playbackState.canSeek(target.playbackId),
          gestureKey = target.playbackId,
          stretchToFit = true,
          modifier = Modifier.fillMaxWidth().height(12.dp),
      )
      // 3. 底部占位行：高度与顶部 timeLineHeight 完全一致，构成垂直镜像平衡
      Spacer(modifier = Modifier.height(timeLineHeight))
    }

    // 倍速展示：未点击显示“倍速”，点击后显示数字
    val speed = playbackState.speed
    val speedText =
        if (!hasInteractedSpeed) {
          stringResource(R.string.term_media_play_speed)
        } else {
          if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
        }

    Text(
        text = speedText,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = tintColor,
        modifier =
            Modifier.clip(RoundedCornerShape(4.dp))
                .clickable {
                  hasInteractedSpeed = true
                  onSpeedCycle()
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun VideoFullScreenPlayerPreview() {
  val msgId = MessageId.random()
  ImlogTheme {
    with(PreviewOverlayLayoutScope) {
      VideoFullScreenPlayer(
          target = MediaPlaybackTarget.fromMessageId(msgId),
          id = msgId,
          duration = 10.22.seconds,
          waveform = Waveform.getSilencePlaceholder(10.seconds),
          playbackState =
              MediaPlaybackState(
                  status = PlayerStatus.Ready,
                  wantsPlayback = true,
                  speed = 1.0f,
              ),
          playPositionProvider = remember { { 5.seconds } },
          onTogglePlay = {},
          onSeek = {},
          onSpeedCycle = {},
          videoSurfaceSource = object : VideoSurfaceSource {},
      )
    }
  }
}
