package top.fseasy.imlog.data.commonmain.player

import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.repository.AttachmentPlaybackInfo

/**
 * 在 [AttachmentPlaybackDataSource] 解析 messageId -> source 基础之上，增加一个 LeaseManager, 用于解决播放 internal
 * cache 文件的同时，cache 文件可能被后台 worker 删除的问题。
 *
 * 通过**全局**的 leaseManager 来让它在播放完之后，释放资源——内部在释放时，检查是否已经被申请 release，若申请则直接删除 cache file.
 *
 * @param leaseManager A singleton will be injected by DI
 */
class PlayableAttachmentSourceResolver(
    private val dataSource: AttachmentPlaybackDataSource,
    private val leaseManager: MediaFileLeaseManager,
    private val appScope: CoroutineScope, // 全局持久化作用域，专用于兜底释放租约
) {

  suspend fun acquire(target: MediaPlaybackTarget): AcquiredMediaSource? =
      when (target) {
        is MediaPlaybackTarget.MessageAttachment -> acquireMessageAttachment(target.messageId)
        is MediaPlaybackTarget.LocalFile -> acquireLocalFile(target)
      }

  /**
   * 仅在当前正播 internal 文件（如 ADTS）且用户拖 Seekbar 时调用：
   * - 后台已生成 shared 文件（M4A）：返回新的 Source，供播放器无缝切过去再精确 Seek
   * - 后台还没好：返回 null，播放器继续用原文件的 CBR 估算 Seek
   */
  suspend fun tryUpgradeToShared(messageId: MessageId): AcquiredMediaSource? {
    val info = dataSource.getPlaybackInfo(messageId) ?: return null
    val shared = info.sharedPath ?: return null
    return AcquiredMediaSource(
        path = shared,
        duration = info.duration,
        mimeType = info.mimeType,
        isFinalShared = true,
        onRelease = {},
    )
  }

  private suspend fun acquireMessageAttachment(messageId: MessageId): AcquiredMediaSource? {
    val info = dataSource.getPlaybackInfo(messageId) ?: return null

    // 1. 优先用最终的 sharedPath（永久存储，不会被删，无需租约）
    info.sharedPath?.let { shared ->
      return AcquiredMediaSource(
          path = shared,
          duration = info.duration,
          mimeType = info.mimeType,
          isFinalShared = true,
          onRelease = {},
      )
    }

    // 2. 其次尝试抢占 internalPath 的租约
    val internal = info.internalPath
    if (internal != null) {
      val lease = leaseManager.acquireIfExists(internal)
      if (lease != null) {
        return AcquiredMediaSource(
            path = internal,
            duration = info.duration,
            mimeType = info.mimeType,
            isFinalShared = false,
            onRelease = { appScope.launch { lease.release() } },
        )
      }

      // 走到这里说明“查 DB”和“抢租约”之间，后台刚写完 shared 并删掉了 internal -> 重查拿 shared
      val latestShared = dataSource.getPlaybackInfo(messageId)?.sharedPath
      if (latestShared != null) {
        return AcquiredMediaSource(
            path = latestShared,
            duration = info.duration,
            mimeType = info.mimeType,
            isFinalShared = true,
            onRelease = {},
        )
      }
    }

    // 3. 兜底外部 sourcePath（如文件刚发送还在往 internal 拷贝）
    return info.sourcePath?.let { source ->
      AcquiredMediaSource(
          path = source,
          duration = info.duration,
          mimeType = info.mimeType,
          isFinalShared = false,
          onRelease = {},
      )
    }
  }

  private suspend fun acquireLocalFile(
      target: MediaPlaybackTarget.LocalFile,
  ): AcquiredMediaSource? {
    val lease = leaseManager.acquireIfExists(target.path) ?: return null
    return AcquiredMediaSource(
        path = target.path,
        duration = target.duration,
        mimeType = target.mimeType,
        isFinalShared = false,
        onRelease = { appScope.launch { lease.release() } },
    )
  }
}

/** 定义一个用于 messageId -> PlaybackInfo 的 interface, 由 */
fun interface AttachmentPlaybackDataSource {
  suspend fun getPlaybackInfo(
      messageId: MessageId,
  ): AttachmentPlaybackInfo?
}

class AcquiredMediaSource(
    val path: StoragePathModel,
    val duration: Duration,
    val mimeType: String?,
    val isFinalShared: Boolean,
    private val onRelease: () -> Unit,
) {
  fun release() = onRelease()
}
