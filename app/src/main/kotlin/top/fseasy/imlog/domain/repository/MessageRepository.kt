package top.fseasy.imlog.domain.repository

import androidx.paging.PagingData
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.Statistics
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AsrTranscript
import top.fseasy.imlog.domain.model.message.AttachmentFile
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.EditField
import top.fseasy.imlog.domain.model.message.MessageDetail
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.QuotedMessage
import top.fseasy.imlog.domain.model.message.TimelineMessage
import top.fseasy.imlog.domain.port.audio.Waveform

data class AttachmentPlaybackMeta(
    val duration: Duration?,
    val mimeType: String?,
)

data class AttachmentMimeTypeMeta(
    val mimeType: String?,
)

data class CaptionSnapshot(val messageId: MessageId, val caption: String?, val updatedAt: Instant)

interface MessageRepository {
  fun observeMessageDetail(
      topic: TopicId, id: MessageId, field: EditField? = null,
  ): Flow<ObserveResult<MessageDetail?>>

  /** Filename 的 input 只含主名，扩展名取自数据库。 */
  suspend fun editMessage(
      topic: TopicId, user: UserId, id: MessageId, field: EditField, input: String,
  ): Boolean

  suspend fun captionSnapshot(messageId: MessageId): CaptionSnapshot?

  /** 自动填充不传快照。主动重新生成须传入发起时的快照，过期结果返回 false。 */
  suspend fun saveGeneratedCaption(
      messageId: MessageId,
      caption: String,
      expected: CaptionSnapshot? = null,
  ): Boolean

  fun observeTranscript(messageId: MessageId): Flow<ObserveResult<AsrTranscript?>>

  /** 仅保存最终结果。空白结果无效，删除请显式调用 deleteTranscript。 */
  suspend fun saveTranscript(messageId: MessageId, transcript: AsrTranscript): Boolean

  suspend fun deleteTranscript(messageId: MessageId): Boolean

  suspend fun searchMessages(topicId: TopicId, term: String): List<MessageId>

  /** NOTE: now we are dependent on paging-common, so it's ok for KMP */
  fun pagedTopicMessages(topicId: TopicId): Flow<PagingData<TimelineMessage>>

  fun observeStatistics(senderId: UserId): Flow<Statistics>

  fun observeQuotedMessage(messageId: MessageId): Flow<ObserveResult<QuotedMessage>>

  fun syncInsertTextMessage(
      topicId: TopicId,
      senderId: UserId,
      quotedMessageId: MessageId?,
      text: String,
      createdAt: Instant,
  ): MessageId

  /** Run in IO */
  suspend fun delete(messageId: MessageId): Boolean

  // =====================
  // getAttachmentFileXXX serials
  // =====================
  /**
   * main-thread safe
   *
   * @throws kotlinx.coroutines.CancellationException
   *
   * or SQL driver related error
   */
  suspend fun getAttachmentFileWithPlaybackMeta(
      messageId: MessageId,
  ): AttachmentFile<AttachmentPlaybackMeta>?

  /**
   * main-thread safe
   *
   * @throws kotlinx.coroutines.CancellationException
   *
   * or SQL driver related error
   */
  suspend fun getAttachmentFileWithMimeType(
      messageId: MessageId,
  ): AttachmentFile<AttachmentMimeTypeMeta>?

  /**
   * main-thread safe
   *
   * @throws kotlinx.coroutines.CancellationException
   *
   * or SQL driver related error
   */
  suspend fun getAttachmentFilePath(
      messageId: MessageId,
  ): AttachmentFile<Unit>?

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
      metadata: AttachmentMetadataSnapshot,
      waveform: Waveform?,
  ): MessageId

  /**
   * 同步 插入一条新的 attachment-procecssign-task state.
   *
   * Not main-thread safe. wrap it in IO threads
   */
  fun syncInsertInitialAttachmentProcessingTaskState(
      messageId: MessageId,
      externalPickedUriStr: UriStr?,
      internalCachePath: AppManagedPathModel.Internal?,
      taskStartTime: Instant,
  )

  /**
   * run IN IO.
   *
   * @return if set success (based on affected rows)
   * @throws Throwable
   */
  suspend fun setAttachmentFilePersistedPath(
      messageId: MessageId,
      filePath: AppManagedPathModel.Shared,
  ): Boolean

  suspend fun setAttachmentProcessingInternalCachePath(
      messageId: MessageId,
      cachePath: AppManagedPathModel.Internal,
  ): Boolean

  suspend fun setWaveform(
    messageId: MessageId,
    waveform: Waveform,
  ): Boolean

  /** Voice ADTS -> M4A 后原子更新缓存路径与文件元数据（mimeType / displayName） */
  suspend fun updateVoiceRemuxedMetadataAndCachePath(
      messageId: MessageId,
      newCachePath: AppManagedPathModel.Internal,
      newMimeType: String,
      newDisplayName: String,
  ): Boolean

  suspend fun updateAttachmentMetadata(
      messageId: MessageId,
      mimeType: String?,
      fileSize: Long?,
      width: Int?,
      height: Int?,
      duration: Duration?,
      attributesUpdatedAt: Instant = Clock.System.now(),
  )

  /**
   * run IN IO.
   *
   * @return if set success (based on affected rows)
   * @throws Throwable
   */
  suspend fun setThumbnailPath(
      messageId: MessageId,
      path: AppManagedPathModel.Internal,
  ): Boolean

  /**
   * run IN IO. update message_file_processing_task_states db.
   *
   * @return if set success (based on affected rows)
   * @throws Throwable
   */
  suspend fun setAttachmentProcessingTaskFail(
      messageId: MessageId,
      stage: AttachmentProcessingStage,
      errorUserRetryable: Boolean,
  ): Boolean

  /** Retrieval all necessary fields used for attachment processing background task */
  suspend fun getAttachmentProcessingTaskOrNull(messageId: MessageId): AttachmentProcessingTask?

  suspend fun deleteAttachmentProcessingTaskState(
      messageId: MessageId,
  ): Boolean
}
