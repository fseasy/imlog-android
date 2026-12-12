package top.fseasy.imlog.data.commonmain.storage

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.port.storage.AcquiredAttachmentMeta
import top.fseasy.imlog.domain.port.storage.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.port.storage.MessageAttachmentFileResolver
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.MessageId

/** 在 commonMain data 上对 LeasedAttachmentFileResolver 的实现 */
class LeasedAttachmentFileResolverImpl(
  private val leaseManager: FileLeaseManager,
  private val appScope: CoroutineScope,
) : LeasedAttachmentFileResolver {

  override suspend fun <Meta> acquireMessageAttachment(
    messageId: MessageId,
    fileResolver: MessageAttachmentFileResolver<Meta>,
  ): AcquiredAttachmentMeta<Meta>? {
    val snapshot = fileResolver.resolve(messageId) ?: return null
    val loc = snapshot.paths

    // 1. 优先用最终持久化路径（无需租约）
    loc.persistedPath?.let { persisted ->
      return AcquiredAttachmentMeta(
          path = persisted,
          metadata = snapshot.metadata,
          isPersisted = true,
          onRelease = {},
      )
    }

    // 2. 尝试抢占受控 cachePath 的租约
    val cache = loc.cachePath
    if (cache != null) {
      // 注意，若 lease 已经申请，则必须保证返回前不再有 suspend 调用（否则就包住 NonCancellable），否则抛出 CancellationException 时
      // lease 就无法释放了。目前是 OK 的
      val lease = leaseManager.acquireIfExists(cache)
      if (lease != null) {
        return AcquiredAttachmentMeta(
            path = cache,
            metadata = snapshot.metadata,
            isPersisted = false,
            onRelease = { appScope.launch { lease.release() } },
        )
      }
      // 走到这里， lease 是 null, 说明 path 对应的文件已经不存在
      // 查库到抢租约之间，后台刚好写完 persistedPath 并删了 cache -> 重查拿最新 persistedPath
      val latest = fileResolver.resolve(messageId)
      val latestPersisted = latest?.paths?.persistedPath
      if (latestPersisted != null) {
        return AcquiredAttachmentMeta(
            path = latestPersisted,
            metadata = latest.metadata,
            isPersisted = true,
            onRelease = {},
        )
      }
    }

    // 3. 兜底外部临时来源（如 Picker URI，内部相机场景这里为 null）
    return loc.fallbackSourceUriStr?.let { fallback ->
      AcquiredAttachmentMeta(
          path = fallback,
          metadata = snapshot.metadata,
          isPersisted = false,
          onRelease = {},
      )
    }
  }

  /** 仅给需要升级切换的业务调用（如播放器 Seek 时尝试切到持久化 M4A）；图片直接不调即可 */
  override suspend fun <Meta> tryUpgradeMessageAttachmentToPersisted(
    messageId: MessageId,
    fileResolver: MessageAttachmentFileResolver<Meta>,
  ): AcquiredAttachmentMeta<Meta>? {
    val snapshot = fileResolver.resolve(messageId) ?: return null
    val persisted = snapshot.paths.persistedPath ?: return null
    return AcquiredAttachmentMeta(
        path = persisted,
        metadata = snapshot.metadata,
        isPersisted = true,
        onRelease = {},
    )
  }

  /** 直接对已知的本地受控临时文件抢租约（如草稿录音/刚拍完还没入库的相机临时文件） */
  override suspend fun <Meta> acquireLocalCache(
    path: AppManagedPathModel.Internal,
    metadata: Meta,
  ): AcquiredAttachmentMeta<Meta>? {
    val lease = leaseManager.acquireIfExists(path) ?: return null
    return AcquiredAttachmentMeta(
        path = path,
        metadata = metadata,
        isPersisted = false,
        onRelease = { appScope.launch { lease.release() } },
    )
  }
}
