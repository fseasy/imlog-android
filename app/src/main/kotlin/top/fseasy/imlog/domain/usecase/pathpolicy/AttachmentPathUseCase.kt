package top.fseasy.imlog.domain.usecase.pathpolicy

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant
import top.fseasy.imlog.domain.media.AttachmentPathSnapshot
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageType

@Singleton
class AttachmentPathUseCase
@Inject
constructor(
    private val storagePathUseCase: StoragePathUseCase,
) {
  /** internal filename (for raw file) */
  fun generateInternalFilename(
      messageTimestamp: Instant,
      originalDisplayName: String,
  ) =
      storagePathUseCase.buildTimestampedFilename(
          timestamp = messageTimestamp,
          originalFilename = originalDisplayName,
      )

  /**
   * 内部临时存储位置，用作 copy 到外部的缓冲位置；底层对应 DraftPath, 因为这些缓存内容，其实可以看作 draft 也同时用来存储 voice composer draft
   * audio，这样可以省掉一个 copy 的代价（配合下面的 [isPathAlreadyInInternalCache]）
   */
  fun generateInternalCachePath(signInUserId: UserId, cacheFilename: String) =
      storagePathUseCase.buildDraftPath(
          signInUserId,
          filename = cacheFilename,
      )

  fun isPathAlreadyInInternalCache(path: StoragePathModel, userId: UserId): Boolean {
    // Trick: we make a dummy path and then compare them.
    // - if no filename, it can't be internal cache
    val filename = path.fullRelativePath.lastOrNull() ?: return false
    return path == generateInternalCachePath(userId, filename)
  }

  /** 外部持久存储的位置 */
  fun generateSharedPersistPath(
      signInUserId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      filename: String,
  ) =
      storagePathUseCase.buildMessageRawFileStoragePath(
          userId = signInUserId,
          topicId = topicId,
          timestamp = messageTimestamp,
          filename = filename,
      )

  fun generateThumbnailPath(
      signInUserId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      filename: String,
  ) =
      storagePathUseCase.buildMessageThumbnailStoragePath(
          userId = signInUserId,
          topicId = topicId,
          timestamp = messageTimestamp,
          filename = filename,
      )

  /**
   * 解析出此刻 Message Attachment **原文件**的 path snapshot （随处理流程，各个 path 的存在与否会发生改变）
   *
   * 具体分类：
   * 1. source 是 外部 picked uri(选择的文件、音频、图片、视频): 处理步骤是
   *     - db 存储 [fallbackSourcePath]
   *     - 复制到 internal cache, 数据库记录 [cacheFilename]
   *     - <做处理>(optional)，复制到外部的共享存储做持久化，写入 db [sharedPersistFilename]
   *     - 删除 [cacheFilename] 和 [fallbackSourcePath], 删除文件
   *
   *   其中 [fallbackSourcePath] 在此过程中的任意时刻都可能失效，所以留作最低优备选
   *
   * 2. source 是内部创建的文件 (录音文件，录像文件，白板文件等)
   *     - db 存储 [fallbackSourcePath] = [generateInternalCachePath] 同时存储 [cacheFilename] =
   *       [generateInternalFilename] (也就是说，此时 [fallbackSourcePath]等价于 [cacheFilename]对应的 path)
   *     - <做处理>(optional)，复制到外部的共享存储做持久化，写入 db [sharedPersistFilename]
   *     - 删除 [cacheFilename] 和 [fallbackSourcePath], 删除文件
   *
   *   两种分类，结果其实都是一致的，所以归类为这一种
   */
  fun resolveMessageAttachmentPathSnapshot(
      signInUserId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      sharedPersistFilename: String?,
      cacheFilename: String?,
      fallbackSourcePath: StoragePathModel?,
  ): AttachmentPathSnapshot? {
    val persistedPath = sharedPersistFilename?.let {
      generateSharedPersistPath(
          signInUserId = signInUserId,
          topicId = topicId,
          messageTimestamp = messageTimestamp,
          filename = it,
      )
    }
    val cachePath = cacheFilename?.let {
      generateInternalCachePath(signInUserId, it)
    }
    if (persistedPath == null && cachePath == null && fallbackSourcePath == null) {
      return null
    }
    return AttachmentPathSnapshot(
        persistedPath = persistedPath,
        cachePath = cachePath,
        fallbackSourcePath = fallbackSourcePath,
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
   *       thumbnail 的 fallbackSourcePath.
   *
   * 2. 来自内部的资源：
   *     - thumbnail: 存储在 internal, 是 persisted
   *     - raw file: 参见外部资源的处理
   *
   * 也就是说，无论内部、外部，其实也是一样的处理
   */
  fun resolveMessageThumbnailPathSnapshot(
      messageType: MessageType,
      signInUserId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      thumbnailFilename: String?,
      rawFileSharedPersistedFilename: String?,
      rawFileCacheFilename: String?,
      rawFileFallbackSourcePath: StoragePathModel?,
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

    val thumbnailPersistedPath = thumbnailFilename?.let {
      generateThumbnailPath(
          signInUserId = signInUserId,
          topicId = topicId,
          messageTimestamp = messageTimestamp,
          filename = it,
      )
    }

    // 只要缩略图已存在就直接返回，无需考虑 fallback
    if (thumbnailPersistedPath != null) {
      return AttachmentPathSnapshot(
          persistedPath = thumbnailPersistedPath,
          cachePath = null,
          fallbackSourcePath = null,
      )
    }

    // 不能降级
    if (!needRawFileFallback) return null

    // 降级走原图链路
    return resolveMessageAttachmentPathSnapshot(
        signInUserId = signInUserId,
        topicId = topicId,
        messageTimestamp = messageTimestamp,
        sharedPersistFilename = rawFileSharedPersistedFilename,
        cacheFilename = rawFileCacheFilename,
        fallbackSourcePath = rawFileFallbackSourcePath,
    )
  }

  /**
   * 在 resolve 出 snapshot 之后，确定最终用于渲染的 thumbnail path.
   *
   * 这里有一个关键点权衡： cachePath, 和 fallbackSourcePath，该谁优先？
   *
   * A: 先用 fallbackSourcePath.
   * - 优势：在 pick 场景：fallbackSourcePath 本来就在 cache 之前存在，放在 cache 之前，可以防止 cache 有了后（复制数据完成，很快），前端 ui
   *   渲染因为数据更新而被取消，打断了进行中的渲染流程； 是优势
   * - 风险点：若在 cache 已拷贝，但最终 persisted path 没有生成前，app 被杀，则 fallbackSourcePath 会失去权限；这时就算 app 重启， ui
   *   还是拿到的是 fallbackSourcePath, 会报 Error
   *
   * B: 先用 cachePath
   * - 优势：只要 cache 复制完成，就和外部权限无关了，更稳定
   * - 代价：即丢失了 A 的优势，
   *
   * 权衡：基于 AI 的推断：
   *
   * - 如果在同一时刻用协程并发做「拷贝原图到 cachePath」和「UI 渲染 fallbackSourcePath」，确实有概率撞车，但并不必然：
   * - 普通照片（2~3MB）：Coil 做缩略图只读降采样后的小尺寸，很多时候比全量复制文件更快（~20ms 就解完进了 MemoryCache）；等拷贝完推来 cachePath
   *   时，Coil 直接命中内存缓存，不会重新解码。
   * - 大图（10MB+）：如果拷贝恰好在 Coil 解码到一半时完成并更新了 DB，确实会打断并重新从 cachePath 解码，让刚发出的那 1 条气泡多等大约 20~60ms（1~3
   *   帧左右，且只影响发送瞬间那 1 条消息，不影响历史消息滑动）。
   *
   * 所以，方案 B 还是最稳当的。不能为了防止打断，就导致 UI 出现长久错误的现象。
   */
  fun decideCurrentThumbnailPath(snapshot: AttachmentPathSnapshot?) = snapshot?.run {
    persistedPath ?: cachePath ?: fallbackSourcePath
  }
}
