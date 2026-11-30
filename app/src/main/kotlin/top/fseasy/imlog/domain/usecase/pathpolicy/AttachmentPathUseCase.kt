package top.fseasy.imlog.domain.usecase.pathpolicy

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.MessageRepository

@Singleton
class AttachmentPathUseCase
@Inject
constructor(
    private val storagePathUseCase: StoragePathUseCase,
    private val messageRepository: MessageRepository,
) {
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
  fun generateInternalCachePath(userId: UserId, cacheFilename: String) =
      storagePathUseCase.buildDraftPath(
          userId,
          filename = cacheFilename,
      )

  fun isPathAlreadyInInternalCache(path: StoragePathModel, userId: UserId): Boolean {
    // Trick: we make a dummy path and then compare them.
    // - if no filename, it can't be internal cache
    val filename = path.fullRelativePath.lastOrNull() ?: return false
    return path == generateInternalCachePath(userId, filename)
  }

  /**
   * main-thread safe. run io in io thread
   *
   * NOTE: currently we just query the shared path, didn't consider the internal cache location. =>
   * if we want to fall back to it, we have to introduce the LeaseManager to avoid background delete
   * the cache file!
   */
  suspend fun queryStoredRawFilePath(
      messageId: MessageId,
      userId: UserId,
      topicId: TopicId,
  ): StoragePathModel? {
    val storageKey = messageRepository.getRawFileStorageKey(messageId) ?: return null
    return storagePathUseCase.buildMessageRawFileStoragePath(
        userId = userId,
        topicId = topicId,
        timestamp = storageKey.createdAt,
        filename = storageKey.filename,
    )
  }
}
