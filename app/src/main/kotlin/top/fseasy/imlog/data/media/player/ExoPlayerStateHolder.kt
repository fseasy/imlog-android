package top.fseasy.imlog.data.media.player

import android.content.Context
import androidx.annotation.MainThread
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.fseasy.imlog.data.commonmain.media.player.PlayerMediaInput
import top.fseasy.imlog.data.commonmain.media.player.PlayerStateHolder
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.PlayerStatus
import top.fseasy.imlog.domain.port.player.VideoSurfaceSource

/** created & use must be in main thread as ExoPlayer requirements */
@androidx.annotation.OptIn(UnstableApi::class)
@MainThread
class ExoPlayerStateHolder(
    context: Context,
    private val scope: CoroutineScope,
    private val onPlayingStopped: (state: MediaPlaybackState, playPosition: Duration) -> Unit =
        { _, _ ->
        },
) : PlayerStateHolder {

  // low frequency state
  private val _playbackState = MutableStateFlow(MediaPlaybackState())
  override val playbackState: StateFlow<MediaPlaybackState> = _playbackState.asStateFlow()

  // high frequency state
  private val _playPositionState = MutableStateFlow(0.milliseconds)
  override val playPositionState: StateFlow<Duration> = _playPositionState.asStateFlow()

  private val appContext = context.applicationContext

  // 懒加载：没点过播放时完全不创建 ExoPlayer 与后台线程
  private val playerLazy =
      lazy(LazyThreadSafetyMode.NONE) {
        createExoPlayer().also(::attachPlayerListener)
      }

  private val exoPlayer: ExoPlayer by playerLazy

  override val videoSurfaceSource: VideoSurfaceSource =
      AndroidVideoSurfaceSource(
          playerProvider = { playerLazy.value },
      )

  private var progressJob: Job? = null

  override fun pauseCurrent() {
    // 缓冲阶段 isPlaying 也为 false，仍需取消就绪后的自动起播。
    if (playerLazy.isInitialized()) exoPlayer.pause()
  }

  override fun toggleCurrentPlayPause() {
    if (!playerLazy.isInitialized()) return
    if (exoPlayer.isPlaying) {
      exoPlayer.pause()
    } else {
      // 解码失败后 ExoPlayer 回到 IDLE，单独 play() 不会重新加载。
      if (exoPlayer.playerError != null) exoPlayer.prepare()
      if (exoPlayer.playbackState == Player.STATE_ENDED) {
        exoPlayer.seekTo(0)
      }
      exoPlayer.play()
    }
  }

  override fun seekCurrentToRatio(ratio: Float) {
    if (!playerLazy.isInitialized()) return
    val totalDuration = _playbackState.value.totalDuration?.takeIf { it.isPositive() } ?: return

    val targetPosition = (totalDuration.inWholeMilliseconds * ratio.coerceIn(0f, 1f)).toLong()
    val wasEnded = exoPlayer.playbackState == Player.STATE_ENDED
    exoPlayer.seekTo(targetPosition)
    _playPositionState.value = targetPosition.milliseconds
    if (wasEnded) {
      exoPlayer.play()
    }
  }

  override fun playNewTrack(input: PlayerMediaInput, initialPositionMs: Long) {
    val currentSpeed = _playbackState.value.speed
    val startPositionMs = initialPositionMs.coerceAtLeast(0L)

    exoPlayer.stop()
    exoPlayer.clearMediaItems()

    val mediaItem =
        MediaItem.Builder()
            .setMediaId(input.id)
            .setTag(input)
            .setUri(input.uriStr.value) // it can support uri string
            // 加一个 ?.takeIf { it.isNotBlank() } 只是为了防呆，避免上游传进空字符串 ""
            // 在 Media3 里只有 null 才会回退到按 URI 推断类型
            .setMimeType(input.mimeType?.takeIf { it.isNotBlank() })
            .build()

    if (startPositionMs > 0L) {
      exoPlayer.setMediaItem(mediaItem, startPositionMs)
    } else {
      exoPlayer.setMediaItem(mediaItem)
    }
    _playPositionState.value = startPositionMs.milliseconds

    exoPlayer.setPlaybackSpeed(currentSpeed)
    exoPlayer.prepare()
    exoPlayer.play()
  }

  override fun changeSpeed(speed: Float) {
    if (playerLazy.isInitialized()) {
      exoPlayer.setPlaybackSpeed(speed)
    } else {
      _playbackState.update { it.copy(speed = speed) }
    }
  }

  override fun stopAndReset() {
    stopUpdatePlayPosition()
    if (playerLazy.isInitialized()) {
      exoPlayer.stop()
      exoPlayer.clearMediaItems()
    }
    _playbackState.update { MediaPlaybackState() }
    _playPositionState.update { 0.milliseconds }
  }

  override fun close() {
    stopAndReset()
    if (playerLazy.isInitialized()) {
      exoPlayer.release()
    }
    // scope 由外层 Controller 统一 cancel
  }

  private fun createExoPlayer(): ExoPlayer {
    val renderersFactory =
        DefaultRenderersFactory(appContext).apply {
          setEnableDecoderFallback(true)
        }

    // 创建 ExtractorsFactory，并开启常数码率 Seek 预测
    // - 用于对所有支持 CBR 的格式（MP3、ADTS/AAC、AMR）做 Seek，否则 Seek 无效
    val extractorsFactory =
        DefaultExtractorsFactory().apply {
          setConstantBitrateSeekingEnabled(true)
        }
    val mediaSourceFactory = DefaultMediaSourceFactory(appContext, extractorsFactory)

    // Media3 focus & Becoming Noisy
    val audioAttributes =
        AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .setUsage(C.USAGE_MEDIA)
            .build()

    return ExoPlayer.Builder(appContext, renderersFactory)
        .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
        .setHandleAudioBecomingNoisy(true)
        .setMediaSourceFactory(mediaSourceFactory)
        .build()
  }

  /** All the PlaybackState updating will be limited to the listener! */
  private fun attachPlayerListener(player: ExoPlayer) {
    player.addListener(
        object : Player.Listener {

          override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // update all the states except the playback speed
            getInputFromMediaItemTag(mediaItem)?.let { item ->
              // Keep the speed, then reset state to another
              _playbackState.update {
                it.copy(
                    playingId = item.id,
                    status = getCurrentExoPlayerPlaybackStatus(),
                    totalDuration = item.fileDuration,
                    error = null,
                )
              }
            }
          }

          override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
              _playbackState.update { it.copy(status = PlayerStatus.Playing) }
              startUpdatePlayPosition()
            } else {
              _playbackState.update { it.copy(status = getCurrentExoPlayerPlaybackStatus()) }
              stopUpdatePlayPosition()
              val currentPosition = getExoPlayerCurrentPosition()
              _playPositionState.update { currentPosition }
              onPlayingStopped(_playbackState.value, currentPosition)
            }
          }

          override fun onPlaybackStateChanged(state: Int) {
            val status = getCurrentExoPlayerPlaybackStatus()
            when (state) {
              Player.STATE_READY -> {
                val duration = exoPlayer.duration.takeIf { it > 0L }?.milliseconds
                _playbackState.update {
                  it.copy(status = status, totalDuration = duration ?: it.totalDuration, error = null)
                }
              }
              else -> {
                _playbackState.update { it.copy(status = status) }
              }
            }
          }

          override fun onPositionDiscontinuity(
              oldPosition: Player.PositionInfo,
              newPosition: Player.PositionInfo,
              reason: Int,
          ) {
            if (
                reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
              _playPositionState.value = newPosition.positionMs.coerceAtLeast(0L).milliseconds
            }
          }

          override fun onPlayerError(error: PlaybackException) {
            stopUpdatePlayPosition()
            _playbackState.update {
              it.copy(
                  status = PlayerStatus.Error,
                  error = error.localizedMessage ?: "Playback Error",
              )
            }
          }

          override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            val speed = playbackParameters.speed
            _playbackState.update { it.copy(speed = speed) }
          }
        },
    )
  }

  private fun startUpdatePlayPosition() {
    stopUpdatePlayPosition()
    progressJob = scope.launch {
      while (isActive) {
        _playPositionState.update { getExoPlayerCurrentPosition() }
        delay(100.milliseconds)
      }
    }
  }

  private fun stopUpdatePlayPosition() {
    progressJob?.cancel()
    progressJob = null
  }

  private fun getCurrentExoPlayerPlaybackStatus(): PlayerStatus {
    return when {
      exoPlayer.playerError != null -> PlayerStatus.Error
      // play clicked (playWhenReady=true)，while ExoPlayer is still in STATE_BUFFERING
      exoPlayer.playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady ->
          PlayerStatus.Buffering
      exoPlayer.isPlaying -> PlayerStatus.Playing
      exoPlayer.playbackState == Player.STATE_READY -> PlayerStatus.Paused
      else -> PlayerStatus.Idle
    }
  }

  private fun getInputFromMediaItemTag(mediaItem: MediaItem?): PlayerMediaInput? =
      mediaItem?.localConfiguration?.tag as? PlayerMediaInput

  private fun getExoPlayerCurrentPosition() =
      exoPlayer.currentPosition.coerceAtLeast(0L).milliseconds
}
