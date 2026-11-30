package top.fseasy.imlog.data.player

import android.content.Context
import android.net.Uri
import androidx.annotation.MainThread
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.fseasy.imlog.data.commonmain.player.AcquiredMediaSource
import top.fseasy.imlog.data.commonmain.player.PlayableAttachmentSourceResolver
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.player.MediaPlaybackController
import top.fseasy.imlog.domain.player.MediaPlaybackState
import top.fseasy.imlog.domain.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.repository.StorageRepository

@MainThread
class ExoMediaPlaybackController
private constructor(
    context: Context,
    private val sourceResolver: PlayableAttachmentSourceResolver, // 单例：内部持有 LeaseManager + appScope
    private val storagePathToUri: suspend (StoragePathModel) -> Uri?, // 封装你原有的路径转 Uri 逻辑
    private val onResolveFileFailed: (() -> Unit)? = null, // 可选：解析失败时通知 UI 弹 Snackbar
) : MediaPlaybackController, AutoCloseable {

  @Singleton
  class Factory
  @Inject
  constructor(
      @param:ApplicationContext private val context: Context,
      private val sourceResolver: PlayableAttachmentSourceResolver,
      private val storageRepository: StorageRepository,
  ) : MediaPlaybackController.Factory {

    override fun create(onResolveFileFailed: () -> Unit): MediaPlaybackController =
        ExoMediaPlaybackController(
            context = context,
            sourceResolver = sourceResolver,
            storagePathToUri = storageRepository::toUri,
            onResolveFileFailed = onResolveFileFailed,
        )
  }

  // 与 ExoPlayerStateHolder 共用同一个生命周期作用域
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val inactivePlayPositionCache = mutableMapOf<String, Duration>()

  private val holder =
      ExoPlayerStateHolder(
          context = context,
          scope = scope,
          onPlayingStopped = { state, playPosition ->
            val playingId = state.playingId ?: return@ExoPlayerStateHolder
            val totalDuration = state.totalDuration
            if (totalDuration < 1.minutes) return@ExoPlayerStateHolder
            if (totalDuration - playPosition < 10.seconds) {
              inactivePlayPositionCache.remove(playingId)
            } else {
              inactivePlayPositionCache[playingId] = playPosition
            }
          },
      )

  override val videoSurfaceSource =
      AndroidVideoSurfaceSource(
          playerProvider = { holder.exoPlayer },
      )

  override val playbackState: StateFlow<MediaPlaybackState> = holder.playbackState
  override val playPositionState: StateFlow<Duration> = holder.playPositionState

  private var loadTrackJob: Job? = null
  private var pendingTargetId: String? = null
  private var currentSource: AcquiredMediaSource? = null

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
      if (target is MediaPlaybackTarget.MessageAttachment && source?.isFinalShared == false) {
        loadTrackJob?.cancel()
        pendingTargetId = targetId
        loadTrackJob = scope.launch {
          val upgraded = sourceResolver.tryUpgradeToShared(target.messageId)
          if (!isActive) {
            upgraded?.release()
            return@launch
          }
          if (upgraded != null) {
            val uri = storagePathToUri(upgraded.path)
            if (uri != null) {
              val durationMs =
                  playbackState.value.totalDuration.inWholeMilliseconds.takeIf { it > 0L }
                      ?: upgraded.duration.inWholeMilliseconds
              val targetMs = (durationMs * clampedRatio).toLong()
              switchSourceAndPlay(
                  targetId = targetId,
                  newSource = upgraded,
                  uri = uri,
                  initialPositionMs = targetMs,
              )
              return@launch
            } else {
              upgraded.release()
            }
          }
          pendingTargetId = null
          holder.seekCurrentToRatio(clampedRatio)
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

  override fun stopIfActive(target: MediaPlaybackTarget) {
    val targetId = target.playbackId
    if (playbackState.value.playingId == targetId || pendingTargetId == targetId) {
      stopAndReset()
    }
  }

  override fun stopAndReset() {
    loadTrackJob?.cancel()
    loadTrackJob = null
    pendingTargetId = null

    holder.stopAndReset() // 必须先停掉 ExoPlayer 释放文件句柄
    currentSource?.release()
    currentSource = null
  }

  override fun close() {
    loadTrackJob?.cancel()
    loadTrackJob = null
    pendingTargetId = null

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
      val newSource = sourceResolver.acquire(target)
      if (!isActive) {
        newSource?.release()
        return@launch
      }
      if (newSource == null) {
        pendingTargetId = null
        onResolveFileFailed?.invoke()
        return@launch
      }

      val uri = storagePathToUri(newSource.path)
      if (!isActive || uri == null) {
        newSource.release()
        if (uri == null) {
          pendingTargetId = null
          onResolveFileFailed?.invoke()
        }
        return@launch
      }

      val startPosMs =
          when {
            seekRatioOnStart != null ->
                (newSource.duration.inWholeMilliseconds * seekRatioOnStart).toLong()
            initialPositionMs != null -> initialPositionMs
            else -> 0L
          }

      switchSourceAndPlay(
          targetId = targetId,
          newSource = newSource,
          uri = uri,
          initialPositionMs = startPosMs,
      )
    }
  }

  private fun switchSourceAndPlay(
      targetId: String,
      newSource: AcquiredMediaSource,
      uri: Uri,
      initialPositionMs: Long,
  ) {
    pendingTargetId = null
    val oldSource = currentSource
    currentSource = newSource

    // playNewTrack 内部会先 exoPlayer.stop() + clearMediaItems()，确保关闭旧文件句柄
    holder.playNewTrack(
        input = MediaInput(id = targetId, uri = uri, fileDuration = newSource.duration),
        initialPositionMs = initialPositionMs,
    )

    // 再释放旧租约（若后台已标待删，此处会安全删除旧 internal 文件）
    oldSource?.release()
  }
}
