package top.fseasy.imlog.domain.policy.pathpolicy

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.AttachmentPathSnapshot
import top.fseasy.imlog.domain.model.message.MessageType

class AttachmentPathPolicy(
    private val storagePathPolicy: StoragePathPolicy,
) {
  /** 内部临时存储位置，用作 copy 到外部的缓冲位置。放在 app temporary 下，而非 system temporary, 防止被系统删掉 */
  fun generateInternalCachePath(
      messageTimestamp: Instant,
      originalDisplayName: String?,
  ): AppManagedPathModel.Internal {
    val filename =
        storagePathPolicy.buildUserFriendlyTimestampedFilename(
            originalDisplayName,
            includeSequence = true,
            timestamp = messageTimestamp,
            tz = TimeZone.currentSystemDefault(),
        )
    return storagePathPolicy.buildAppTemporaryPath(filename)
  }

  /** @param filenameSuffix like `.webp` */
  fun generateThumbnailPath(
      messageTimestamp: Instant,
      filenameSuffix: String,
  ): AppManagedPathModel.Internal {
    val filename =
        storagePathPolicy.buildTimestampedFilename(
            originalFilename = "thumb$filenameSuffix",
            timestamp = messageTimestamp,
        )
    val path =
        storagePathPolicy.buildMessageThumbnailPath(
            timestamp = messageTimestamp,
            filename = filename,
            tz = TimeZone.currentSystemDefault(),
        )
    return path
  }

  /** 外部持久存储的位置 */
  fun generateSharedPersistPath(
      messageTimestamp: Instant,
      originalDisplayName: String?,
  ): AppManagedPathModel.Shared {
    val tz = TimeZone.currentSystemDefault()
    val filename =
        storagePathPolicy.buildUserFriendlyTimestampedFilename(
            originalFilename = originalDisplayName,
            timestamp = messageTimestamp,
            tz = tz,
        )
    return storagePathPolicy.buildMessageFilePath(
        timestamp = messageTimestamp,
        filename = filename,
        tz = tz,
    )
  }

  /**
   * 解析出此刻 Message Attachment **原文件**的 path snapshot （随处理流程，各个 path 的存在与否会发生改变）
   *
   * 具体分类：
   * 1. source 是 外部 picked uri(选择的文件、音频、图片、视频): 处理步骤是
   *     - db 存储 [fallbackSourceUriStr]
   *     - 复制到 internal cache, 数据库记录 [internalCachePath]
   *     - <做处理>(optional)，复制到外部的共享存储做持久化，写入 db [sharedPersistPath]
   *     - 删除 [internalCachePath] 和 [fallbackSourceUriStr], 删除文件
   *
   *   其中 [fallbackSourceUriStr] 在此过程中的任意时刻都可能失效，所以留作最低优备选
   *
   * 2. source 是内部创建的文件 (录音文件，录像文件，白板文件等)
   *     - db 存储 [fallbackSourceUriStr] = null 同时存储 [internalCachePath]
   *     - <做处理>(optional)，复制到外部的共享存储做持久化，写入 db [sharedPersistPath]
   *     - 删除 [internalCachePath] 和 [fallbackSourceUriStr], 删除文件
   *
   *   两种分类，结果其实都是一致的，所以归类为这一种
   */
  fun resolveMessageAttachmentPathSnapshot(
      sharedPersistPath: AppManagedPathModel.Shared?,
      internalCachePath: AppManagedPathModel.Internal?,
      fallbackSourceUriStr: UriStr?,
  ): AttachmentPathSnapshot? {
    if (sharedPersistPath == null && internalCachePath == null && fallbackSourceUriStr == null) {
      return null
    }
    return AttachmentPathSnapshot(
        persistedPath = sharedPersistPath,
        cachePath = internalCachePath,
        fallbackSourceUriStr = fallbackSourceUriStr,
    )
  }

  /**
   * 针对图片和视频类型，解析对应的 thumbnail Path snapshot.
   *
   * 规则：
   *
   * - 图片类型，可以用 thumbnail, raw file 做 thumbnail;
   * - 视频类型，只用 thumbnail 做 thumbnail; 不涉及对 raw file 的解析
   * - 其他类型，暂无 thumbnail
   *
   * 分资源类型：
   *
   * 1. 来自外部的资源(picked uri)：
   *     - thumbnail: 存储在 internal 中，是 persisted
   *     - raw file: 参见 [resolveMessageAttachmentPathSnapshot], 其 persisted path 可作为 thumbnail
   *       persisted fallback; 其 cache path 是 thumbnail 的 cache path, 其 fallbackSourcePath 是
   *       thumbnail 的 fallbackSourceUriStr.
   *
   * 2. 来自内部的资源：
   *     - thumbnail: 存储在 internal, 是 persisted
   *     - raw file: 参见外部资源的处理
   *
   * 也就是说，无论内部、外部，其实也是一样的处理
   */
  fun resolveThumbnailPathSnapshot(
      messageType: MessageType,
      thumbnailPath: AppManagedPathModel.Internal?,
      rawFileSharedPersistedPath: AppManagedPathModel.Shared?,
      rawFileInternalCachePath: AppManagedPathModel.Internal?,
      rawFileFallbackSourceUriStr: UriStr?,
  ): AttachmentPathSnapshot? {
    val needRawFileFallback =
        when (messageType) {
          MessageType.Image -> true
          MessageType.Video -> false
          MessageType.Audio,
          MessageType.GenericFile,
          MessageType.Voice,
          MessageType.Text -> return null
        }

    // 只要缩略图已存在就直接返回，无需考虑 fallback
    if (thumbnailPath != null) {
      return AttachmentPathSnapshot(
          persistedPath = thumbnailPath,
          cachePath = null,
          fallbackSourceUriStr = null,
      )
    }

    // 不能降级
    if (!needRawFileFallback) return null

    // 降级走原图链路
    return resolveMessageAttachmentPathSnapshot(
        sharedPersistPath = rawFileSharedPersistedPath,
        internalCachePath = rawFileInternalCachePath,
        fallbackSourceUriStr = rawFileFallbackSourceUriStr,
    )
  }

  /**
   * 在 resolve 出 snapshot 之后，确定最终用于渲染的 thumbnail path.
   *
   * 这里有一个关键点权衡： cachePath, 和 fallbackSourceUriStr，该谁优先？
   *
   * A: 先用 fallbackSourceUriStr.
   * - 优势：在 pick 场景：fallbackSourceUriStr 本来就在 cache 之前存在，放在 cache 之前，可以防止 cache 有了后（复制数据完成，很快），前端 ui
   *   渲染因为数据更新而被取消，打断了进行中的渲染流程； 是优势
   * - 风险点：若在 cache 已拷贝，但最终 persisted path 没有生成前，app 被杀，则 fallbackSourceUriStr 会失去权限；这时就算 app 重启， ui
   *   还是拿到的是 fallbackSourceUriStr, 会报 Error
   *
   * B: 先用 cachePath
   * - 优势：只要 cache 复制完成，就和外部权限无关了，更稳定
   * - 代价：即丢失了 A 的优势，
   *
   * 权衡：基于 AI 的推断：
   *
   * - 如果在同一时刻用协程并发做「拷贝原图到 cachePath」和「UI 渲染 fallbackSourceUriStr」，确实有概率撞车，但并不必然：
   * - 普通照片（2~3MB）：Coil 做缩略图只读降采样后的小尺寸，很多时候比全量复制文件更快（~20ms 就解完进了 MemoryCache）；等拷贝完推来 cachePath
   *   时，Coil 直接命中内存缓存，不会重新解码。
   * - 大图（10MB+）：如果拷贝恰好在 Coil 解码到一半时完成并更新了 DB，确实会打断并重新从 cachePath 解码，让刚发出的那 1 条气泡多等大约 20~60ms（1~3
   *   帧左右，且只影响发送瞬间那 1 条消息，不影响历史消息滑动）。
   *
   * 所以，方案 B 还是最稳当的。不能为了防止打断，就导致 UI 出现长久错误的现象。
   */
  fun decideCurrentThumbnailPath(snapshot: AttachmentPathSnapshot?) = snapshot?.run {
    persistedPath ?: cachePath ?: fallbackSourceUriStr
  }
}
