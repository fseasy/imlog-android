package top.fseasy.imlog.data.commonmain.media.player

import androidx.annotation.MainThread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.port.player.MediaPlaybackController
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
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

  override val playbackState: StateFlow<MediaPlaybackState> = holder.playbackState
  override val playPositionState: StateFlow<Duration> = holder.playPositionState

  private var loadTrackJob: Job? = null
  private var pendingTargetId: String? = null
  private var currentSource: AcquiredAttachmentMeta<AttachmentPlaybackMeta>? = null

  override fun getCachedPlayPosition(target: MediaPlaybackTarget): Duration =
      inactivePlayPositionCache[target.playbackId] ?: 0.milliseconds

  override fun togglePlayPause(target: MediaPlaybackTarget) {
    val targetId = target.playbackId

    // 1. 当前已经在播放/暂停同一条媒体：直接操作 ExoPlayer，无需重新查库
    if (playbackState.value.playingId == targetId) {
      holder.toggleCurrentPlayPause()
      return
    }

    // 2. 切换新媒体：查库/路径 + 抢租约 + 从上次断点继续播放
    val cachedPositionMs = getCachedPlayPosition(target).inWholeMilliseconds
    loadAndPlay(target = target, initialPositionMs = cachedPositionMs)
  }

  override fun seekToRatio(target: MediaPlaybackTarget, ratio: Float) {
    val targetId = target.playbackId
    val clampedRatio = ratio.coerceIn(0f, 1f)

    // 1. 操作的是当前激活的媒体
    if (playbackState.value.playingId == targetId) {
      val source = currentSource
      // 如果当前还在播 internal ADTS，尝试看看后台是不是已经转完 M4A 了
      if (target is MediaPlaybackTarget.MessageAttachment && source?.isPersisted == false) {
        loadTrackJob?.cancel()
        pendingTargetId = targetId
        loadTrackJob = scope.launch {
          var pendingUpgrade: AcquiredAttachmentMeta<AttachmentPlaybackMeta>? = null
          try {
            val upgraded =
                leasedAttachmentFileResolver.tryUpgradeMessageAttachmentToPersisted(
                    target.messageId,
                    messageAttachmentFileWithPlaybackMetaResolver,
                )
            pendingUpgrade = upgraded
            if (!isActive) return@launch
            if (upgraded != null) {
              val uri = uriResolver.resolveExistingOrNull(upgraded.path)
              if (!isActive) return@launch
              if (uri != null) {
                val totalDuration =
                    playbackState.value.totalDuration?.takeIf { it.isPositive() }
                        ?: upgraded.metadata.duration
                val targetMs = (totalDuration.inWholeMilliseconds * clampedRatio).toLong()
                // 移交给后面的同步函数管理，置空让 finally 不做释放
                pendingUpgrade = null
                switchSourceAndPlay(
                    targetId = targetId,
                    newSource = upgraded,
                    uri = uri,
                    initialPositionMs = targetMs,
                )
                return@launch
              }
            }
            // upgraded failed or uri invalid: continue play current file
            pendingTargetId = null
            holder.seekCurrentToRatio(clampedRatio)
          } finally {
            pendingUpgrade?.release()
          }
        }
      } else {
        holder.seekCurrentToRatio(clampedRatio)
      }
      return
    }

    // 2. 直接拖拽一条未激活的媒体：查库起播并跳到指定比例位置
    loadAndPlay(
        target = target,
        initialPositionMs = null, // 等拿到准确时长后再按 ratio 计算
        seekRatioOnStart = clampedRatio,
    )
  }

  override fun cyclePlaybackSpeed(triggerTarget: MediaPlaybackTarget) {
    if (triggerTarget.playbackId != playbackState.value.playingId) return
    val newSpeed =
        when (playbackState.value.speed) {
          1.0f -> 1.5f
          1.5f -> 2.0f
          else -> 1.0f
        }
    holder.changeSpeed(newSpeed)
  }

  private fun cancelPendingLoad() {
    loadTrackJob?.cancel()
    loadTrackJob = null
    pendingTargetId = null
  }

  override fun pauseIfActive(target: MediaPlaybackTarget) {
    // 加载中的目标和正在播放的目标可能不同，分别判断，保留已播放位置。
    if (pendingTargetId == target.playbackId) cancelPendingLoad()
    if (playbackState.value.playingId == target.playbackId) holder.pauseCurrent()
  }

  override fun stopIfActive(target: MediaPlaybackTarget) {
    val targetId = target.playbackId
    if (playbackState.value.playingId == targetId || pendingTargetId == targetId) {
      stopAndReset()
    }
  }

  override fun stopAndReset() {
    cancelPendingLoad()

    holder.stopAndReset() // 必须先停掉 ExoPlayer 释放文件句柄
    currentSource?.release()
    currentSource = null
  }

  override fun close() {
    cancelPendingLoad()

    holder.close() // 先 stop + release ExoPlayer
    scope.cancel() // 统一销毁共用 scope
    currentSource?.release() // 内部通过 appScope 异步归还租约，不受上面 scope.cancel 影响
    currentSource = null
  }

  private fun loadAndPlay(
      target: MediaPlaybackTarget,
      initialPositionMs: Long?,
      seekRatioOnStart: Float? = null,
  ) {
    val targetId = target.playbackId
    loadTrackJob?.cancel()
    pendingTargetId = targetId

    loadTrackJob = scope.launch {
      var pendingSource: AcquiredAttachmentMeta<AttachmentPlaybackMeta>? = null
      try {
        val newSource = acquireAttachmentMeta(target)
        pendingSource = newSource
        if (!isActive) return@launch
        if (newSource == null) {
          pendingTargetId = null
          onResolveFileFailed.invoke()
          return@launch
        }

        val uri = uriResolver.resolveExistingOrNull(newSource.path)
        if (!isActive) return@launch
        if (uri == null) {
          pendingTargetId = null
          onResolveFileFailed.invoke()
          return@launch
        }

        val startPosMs =
            when {
              seekRatioOnStart != null ->
                  (newSource.metadata.duration.inWholeMilliseconds * seekRatioOnStart).toLong()
              initialPositionMs != null -> initialPositionMs
              else -> 0L
            }

        // 所有权即将同步移交给 switchSourceAndPlay -> currentSource，置空防止 finally 误释放
        pendingSource = null
        switchSourceAndPlay(
            targetId = targetId,
            newSource = newSource,
            uri = uri,
            initialPositionMs = startPosMs,
        )
      } finally {
        pendingSource?.release() // 防止上述任何时刻发生 CancellationException 时 acquire 泄露
      }
    }
  }

  private fun switchSourceAndPlay(
      targetId: String,
      newSource: AcquiredAttachmentMeta<AttachmentPlaybackMeta>,
      uri: UriStr,
      initialPositionMs: Long,
  ) {
    pendingTargetId = null
    val oldSource = currentSource
    currentSource = newSource

    // playNewTrack 内部会先 exoPlayer.stop() + clearMediaItems()，确保关闭旧文件句柄
    holder.playNewTrack(
        input =
            PlayerMediaInput(
                id = targetId,
                uriStr = uri,
                fileDuration = newSource.metadata.duration,
                mimeType = newSource.metadata.mimeType,
            ),
        initialPositionMs = initialPositionMs,
    )

    // 再释放旧租约（若后台已标待删，此处会安全删除旧 internal 文件）
    oldSource?.release()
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
    if (totalDuration < 1.minutes) return
    if (totalDuration - playPosition < 10.seconds) {
      inactivePlayPositionCache.remove(playingId)
    } else {
      inactivePlayPositionCache[playingId] = playPosition
    }
  }
}
