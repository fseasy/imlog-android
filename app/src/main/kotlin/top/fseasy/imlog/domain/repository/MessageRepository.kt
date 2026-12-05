package top.fseasy.imlog.domain.repository

import androidx.paging.PagingData
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import top.fseasy.imlog.domain.media.AttachmentFile
import top.fseasy.imlog.domain.model.Statistics
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageProcessingErrorStage
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.TimelineMessage

data class AttachmentPlaybackMeta(
    val duration: Duration,
    val mimeType: String?,
)

data class AttachmentMimeTypeMeta(
    val mimeType: String?,
)

interface MessageRepository {
  /** NOTE: now we are dependent on paging-common, so it's ok for KMP */
  fun pagedTopicMessages(signInUserId: UserId, topicId: TopicId): Flow<PagingData<TimelineMessage>>

  fun observeStatistics(senderId: UserId): Flow<Statistics>

  /**
   * Main-thread safe: Run in IO file
   *
   * * NOTE: currently we just query the shared path, didn't consider the internal cache location.
   *   =>
   * * if we want to fall back to it, we have to introduce the LeaseManager to avoid background
   *   delete the cache file!
   */
  suspend fun getAttachmentFileSharedPath(
      messageId: MessageId,
      topicId: TopicId,
      signInUserId: UserId,
  ): StoragePathModel.Shared?



  // === getAttachmentXXXMetaSnapshot serials ===
  /**
   * main-thread safe
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun getAttachmentPlaybackMetaSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ): AttachmentFile<AttachmentPlaybackMeta>?

  suspend fun getAttachmentMimeTypeMetaSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ): AttachmentFile<AttachmentMimeTypeMeta>?

  suspend fun getAttachmentPathSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ): AttachmentFile<Unit>?

  fun syncInsertTextMessage(
      topicId: TopicId,
      senderId: UserId,
      quotedMessageId: MessageId?,
      text: String,
      createdAt: Instant,
  ): MessageId

  /** Run in IO */
  suspend fun delete(messageId: MessageId): Boolean

  // ==============
  // Attachment Message related Apis.
  // ==============
  /**
   * SYNC create an initial file message (without raw-file and thumbnail), insert to db and return
   * message id
   *
   * WRAP it in IO threads!
   */
  fun syncInsertInitialAttachmentMessage(
      topicId: TopicId,
      senderId: UserId,
      type: MessageType,
      quotedMessageId: MessageId?,
      createdAt: Instant,
      metadata: AttachmentMetadata,
  ): MessageId

  // 原有 Initialize 方法增加支持批量或保留单条，并把 srcPath 改为可空、支持传入 initialCachePath：
  fun syncInsertInitialAttachmentProcessingTaskState(
    messageId: MessageId,
    srcPath: StoragePathModel?,
    initialCachePath: StoragePathModel.Internal?,
    taskStartTime: Instant,
  )

  /**
   * run IN IO.
   *
   * @param filename set to null to delete the filed in db
   * @return if set success (based on affected rows)
   * @throws Throwable
   */
  suspend fun setAttachmentProcessingInternalCacheFilename(
      messageId: MessageId,
      filename: String?,
  ): Boolean

  /**
   * run IN IO.
   *
   * @param filename set to null to delete the filed in db
   * @return if set success (based on affected rows)
   * @throws Throwable
   */
  suspend fun setAttachmentMessageRawFilename(
      messageId: MessageId,
      filename: String?,
  ): Boolean

  suspend fun setAttachmentProcessingInternalCachePath(
    messageId: MessageId,
    cachePath: StoragePathModel.Internal,
  ): Boolean

  /** Voice ADTS -> M4A 后原子更新缓存路径与文件元数据（mimeType / displayName） */
  suspend fun updateVoiceRemuxedMetadataAndCachePath(
    messageId: MessageId,
    newCachePath: StoragePathModel.Internal,
    newMimeType: String,
    newDisplayName: String,
  ): Boolean

  /**
   * run IN IO.
   *
   * @param filename set to null to delete the filed in db
   * @return if set success (based on affected rows)
   * @throws Throwable
   */
  suspend fun setAttachmentMessageThumbnailFilename(
      messageId: MessageId,
      filename: String?,
  ): Boolean


  /**
   * run IN IO. update message_file_processing_task_states db.
   *
   * @return if set success (based on affected rows)
   * @throws Throwable
   */
  suspend fun setAttachmentProcessingTaskFail(
      messageId: MessageId,
      stage: MessageProcessingErrorStage,
      errorUserRetryable: Boolean,
  ): Boolean

  suspend fun getAttachmentProcessingTaskOrNull(messageId: MessageId): AttachmentProcessingTask?


  suspend fun deleteAttachmentProcessingTaskState(
      messageId: MessageId,
  ): Boolean
}
