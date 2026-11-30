package top.fseasy.imlog.domain.repository

import androidx.paging.PagingData
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import top.fseasy.imlog.domain.model.Statistics
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageProcessingErrorStage
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.TimelineMessage


data class RawFileStorageKey(val filename: String, val createdAt: Instant)

interface MessageRepository {
  /** NOTE: now we are dependent on paging-common, so it's ok for KMP */
  fun pagedTopicMessages(signInUserId: UserId, topicId: TopicId): Flow<PagingData<TimelineMessage>>

  fun observeStatistics(senderId: UserId): Flow<Statistics>

  /** Main-thread safe: Run in IO */
  suspend fun getRawFileStorageKey(messageId: MessageId): RawFileStorageKey?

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

  fun syncInsertInitialAttachmentProcessingTaskState(
      messageId: MessageId,
      srcPath: StoragePathModel,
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

  suspend fun deleteAttachmentProcessingTaskState(
      messageId: MessageId,
  ): Boolean
}
