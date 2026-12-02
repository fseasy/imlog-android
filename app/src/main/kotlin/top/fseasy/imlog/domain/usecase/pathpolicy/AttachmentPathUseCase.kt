package top.fseasy.imlog.domain.usecase.pathpolicy

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant
import top.fseasy.imlog.domain.media.AttachmentPathSnapshot
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId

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

  /** 对可播放文件（audio/video）, 解析出此刻的 path snapshot */
  fun resolvePlaybackPathSnapshot(
      signInUserId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      sharedFilename: String?,
      cacheFilename: String?,
      fallbackSourcePath: StoragePathModel?,
  ): AttachmentPathSnapshot? {
    val persistedPath = sharedFilename?.let {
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
}
