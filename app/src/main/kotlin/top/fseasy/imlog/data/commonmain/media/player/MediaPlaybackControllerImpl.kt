package top.fseasy.imlog.data.commonmain.media.player

import androidx.annotation.MainThread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.port.player.MediaPlaybackController
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.port.player.PlayerStatus
import top.fseasy.imlog.domain.port.player.VideoSurfaceSource
import top.fseasy.imlog.domain.port.storage.AcquiredAttachmentMeta
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver
import top.fseasy.imlog.domain.port.storage.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.port.storage.MessageAttachmentFileResolver
import top.fseasy.imlog.domain.repository.AttachmentPlaybackMeta

/**
 * 通过对底层依赖的抽象, 我们将 controller 实现到了 common main 层。
 *
 * 注意：当前对内部状态的操作是没有加锁的——全部依赖结构化并发；同时 ExoPlayer 也要求必须在 MainThread 操作，所以这里必须限定它在 MainThread.
 *
 * `@MainThread` 已经是 KMP 的 annotation 了。
 */
@MainThread
class MediaPlaybackControllerImpl
internal constructor(
    private val leasedAttachmentFileResolver: LeasedAttachmentFileResolver,
    private val uriResolver: AppUniformPathUriResolver,
    private val messageAttachmentFileWithPlaybackMetaResolver:
        MessageAttachmentFileResolver<AttachmentPlaybackMeta>,
    playerStateHolderFactory: PlayerStateHolderFactory,
    private val onResolveFileFailed: () -> Unit,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : MediaPlaybackController {

  // 与 PlayerStateHolder 共用同一个生命周期作用域
  private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

  private val inactivePlayPositionCache = mutableMapOf<String, Duration>()

  private val holder =
      playerStateHolderFactory.create(scope = scope, onPlayingStopped = ::onPlayingStopped)

  override val videoSurfaceSource: VideoSurfaceSource
    get() = holder.videoSurfaceSource

  override val playbackState = holder.playbackState
  override val playPositionState = holder.playPositionState

  private var loadTrackJob: Job? = null
  private var currentSource: AcquiredAttachmentMeta<AttachmentPlaybackMeta>? = null

  override fun getCachedPlayPosition(target: MediaPlaybackTarget): Duration =
      inactivePlayPositionCache[target.playbackId] ?: Duration.ZERO

  override fun play(target: MediaPlaybackTarget) {
    val state = playbackState.value
    val id = target.playbackId
    if (state.hasPlayIntent(id)) return
    if (state.isThisMediaActive(id)) {
      holder.playCurrent()
      return
    }

    // 选中 B 立即结束 A。解析失败也不会恢复 A。
    reset(MediaPlaybackState(playingId = id, status = PlayerStatus.Loading, wantsPlayback = true))
    loadTrackJob = scope.launch {
      var pending: AcquiredAttachmentMeta<AttachmentPlaybackMeta>? = null
      try {
        val loaded = runSuspendCatching {
          val source = acquireAttachmentMeta(target) ?: return@runSuspendCatching false
          pending = source
          if (!isActive) return@launch
          val uri = uriResolver.resolveExistingOrNull(source.path) ?: return@runSuspendCatching false
          if (!isActive) return@launch
          holder.playNewTrack(
              input = PlayerMediaInput(id, uri, source.metadata.mimeType, source.metadata.duration),
              initialPositionMs = getCachedPlayPosition(target).inWholeMilliseconds,
          )
          currentSource = source
          pending = null
          true
        }.getOrDefault(false)
        if (!loaded && isActive) {
          holder.reset(MediaPlaybackState(playingId = id, status = PlayerStatus.Error))
          onResolveFileFailed()
        }
      } finally {
        pending?.release()
      }
    }
  }

  override fun togglePlayPause(target: MediaPlaybackTarget) {
    if (playbackState.value.hasPlayIntent(target.playbackId)) pauseAll() else play(target)
  }

  override fun pauseAll() {
    if (playbackState.value.status == PlayerStatus.Loading) stopAndReset()
    else holder.pauseCurrent()
  }

  override fun pauseIfActive(target: MediaPlaybackTarget) {
    if (playbackState.value.playingId == target.playbackId) pauseAll()
  }

  override fun stopIfActive(target: MediaPlaybackTarget) {
    if (playbackState.value.playingId == target.playbackId) stopAndReset()
  }

  override fun seekToRatio(target: MediaPlaybackTarget, ratio: Float) {
    if (ratio.isFinite() && playbackState.value.canSeek(target.playbackId)) {
      holder.seekCurrentToRatio(ratio.coerceIn(0f, 1f))
    }
  }

  override fun cyclePlaybackSpeed(triggerTarget: MediaPlaybackTarget) {
    if (!playbackState.value.isThisMediaActive(triggerTarget.playbackId)) return
    val newSpeed =
        when (playbackState.value.speed) {
          1.0f -> 1.5f
          1.5f -> 2.0f
          else -> 1.0f
        }
    holder.changeSpeed(newSpeed)
  }

  private fun reset(next: MediaPlaybackState) {
    loadTrackJob?.cancel()
    loadTrackJob = null
    holder.reset(next)
    currentSource?.release()
    currentSource = null
  }

  override fun stopAndReset() = reset(MediaPlaybackState())

  override fun close() {
    scope.cancel()
    holder.close()
    currentSource?.release()
    currentSource = null
  }

  private suspend fun acquireAttachmentMeta(
      target: MediaPlaybackTarget,
  ): AcquiredAttachmentMeta<AttachmentPlaybackMeta>? =
      when (target) {
        is MediaPlaybackTarget.MessageAttachment ->
            leasedAttachmentFileResolver.acquireMessageAttachment(
                target.messageId,
                fileResolver = messageAttachmentFileWithPlaybackMetaResolver,
            )
        is MediaPlaybackTarget.LocalFile ->
            leasedAttachmentFileResolver.acquireLocalCache(
                target.path,
                metadata =
                    AttachmentPlaybackMeta(
                        duration = target.duration,
                        mimeType = target.mimeType,
                    ),
            )
      }

  private fun onPlayingStopped(state: MediaPlaybackState, playPosition: Duration) {
    val playingId = state.playingId ?: return
    val totalDuration = state.totalDuration ?: return
    if (!totalDuration.isFinite() || totalDuration < 1.minutes) return
    if (totalDuration - playPosition < 10.seconds) {
      inactivePlayPositionCache.remove(playingId)
    } else {
      inactivePlayPositionCache[playingId] = playPosition
    }
  }
}
