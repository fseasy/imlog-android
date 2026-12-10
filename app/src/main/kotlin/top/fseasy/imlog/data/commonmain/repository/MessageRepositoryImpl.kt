package top.fseasy.imlog.data.commonmain.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.repository.entitymapper.toDomain
import top.fseasy.imlog.domain.media.AttachmentFile
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.DbRetryModel
import top.fseasy.imlog.domain.model.Statistics
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.TimelineMessage
import top.fseasy.imlog.domain.repository.AttachmentMimeTypeMeta
import top.fseasy.imlog.domain.repository.AttachmentPlaybackMeta
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.sqldelight.Message_attachment_processing_task_states as AttachmentProcessingTaskStateEntity
import top.fseasy.imlog.sqldelight.Messages as MessageEntity
import top.fseasy.imlog.sqldelight.SqlDelightDb
import kotlin.time.Duration

class MessageRepositoryImpl(
    private val database: SqlDelightDb,
    private val dbRunner: SqlDelightRunner,
    private val attachmentPathPolicy: AttachmentPathPolicy,
) : MessageRepository {

  /** To render the timeline message list. */
  override fun pagedTopicMessages(
      signInUserId: UserId,
      topicId: TopicId,
  ): Flow<PagingData<TimelineMessage>> =
      Pager(
              config = PagingConfig(pageSize = 20, enablePlaceholders = false),
              pagingSourceFactory = {
                QueryPagingSource(
                    countQuery = database.messagePagingQueries.getTopicMessageCount(topicId),
                    transacter = database.messagePagingQueries,
                    context = dbRunner.readDbDispatcher,
                    queryProvider = { limit, offset ->
                      database.messagePagingQueries.getPagedMessages(
                          topicId = topicId,
                          limit = limit,
                          offset = offset,
                      )
                    },
                )
              },
          )
          .flow
          .map { pagingData ->
            pagingData.map { messageEntity ->
              messageEntity.toDomain(
                  pathPolicy = attachmentPathPolicy,
                  signInUserId = signInUserId,
                  topicId = topicId,
              )
            }
          }

  override fun observeStatistics(senderId: UserId): Flow<Statistics> =
      database.messageStatQueries
          .statOneUserUsage(senderId)
          .asFlow()
          .mapToOne(dbRunner.readDbDispatcher)
          .map {
            Statistics(totalDays = it.total_days, totalMessages = it.total_messages)
          }

  override suspend fun getAttachmentFileSharedPath(
      messageId: MessageId,
      topicId: TopicId,
      signInUserId: UserId,
  ): AppManagedPathModel.Shared? = dbRunner.read {
    val entity =
        database.messageQueries.getMessageRawFileStorageKey(messageId).executeAsOneOrNull()
            ?: return@read null
    val filename = entity.raw_filename ?: return@read null
    attachmentPathPolicy.generateSharedPersistPath(
        signInUserId = signInUserId,
        topicId = topicId,
        messageTimestamp = entity.created_at,
        filename = filename,
    )
  }

  override suspend fun getAttachmentPlaybackMetaSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ): AttachmentFile<AttachmentPlaybackMeta>? = dbRunner.read {
    val entity =
        database.messageQueries.getAttachmentPlaybackMeta(messageId).executeAsOneOrNull()
            ?: return@read null
    entity.toDomain(
        pathPolicy = attachmentPathPolicy,
        signInUserId = signInUserId,
    )
  }

  override suspend fun getAttachmentMimeTypeMetaSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ): AttachmentFile<AttachmentMimeTypeMeta>? = dbRunner.read {
    val entity =
        database.messageQueries.getAttachmentMimeTypeSnapshot(messageId).executeAsOneOrNull()
            ?: return@read null

    val paths =
        attachmentPathPolicy.resolveMessageAttachmentPathSnapshot(
            signInUserId = signInUserId,
            topicId = entity.topic_id,
            messageTimestamp = entity.created_at,
            sharedPersistFilename = entity.raw_filename,
            cacheFilename = entity.internal_cache_filename,
            fallbackSourcePath = entity.src_temporary_path,
        ) ?: return@read null
    AttachmentFile(
        paths = paths,
        metadata = AttachmentMimeTypeMeta(mimeType = entity.mime_type),
    )
  }

  override suspend fun getAttachmentPathSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ) = dbRunner.read {
    val entity =
        database.messageQueries.getAttachmentPathSnapshot(messageId).executeAsOneOrNull()
            ?: return@read null

    val paths =
        attachmentPathPolicy.resolveMessageAttachmentPathSnapshot(
            signInUserId = signInUserId,
            topicId = entity.topic_id,
            messageTimestamp = entity.created_at,
            sharedPersistFilename = entity.raw_filename,
            cacheFilename = entity.internal_cache_filename,
            fallbackSourcePath = entity.src_temporary_path,
        ) ?: return@read null
    AttachmentFile(
        paths = paths,
        metadata = Unit,
    )
  }

  override fun syncInsertInitialAttachmentMessage(
    topicId: TopicId,
    senderId: UserId,
    type: MessageType,
    quotedMessageId: MessageId?,
    createdAt: Instant,
    metadata: AttachmentMetadataSnapshot,
    waveform: Waveform?,
  ): MessageId {
    val initialMessage =
        createInitialAttachmentMessageEntity(
            topicId = topicId,
            senderId = senderId,
            messageType = type,
            quotedMessageId = quotedMessageId,
            createdAt = createdAt,
            metadata = metadata,
            waveform = waveform,
        )
    database.messageQueries.insertMessage(initialMessage)
    return initialMessage.id
  }

  override fun syncInsertInitialAttachmentProcessingTaskState(
      messageId: MessageId,
      externalPickedUriStr: UriStr?,
      internalCachePath: AppManagedPathModel.Internal?,
      taskStartTime: Instant,
  ) {
    val initialStateEntity =
        AttachmentProcessingTaskStateEntity(
            message_id = messageId,
            external_picked_uristr = externalPickedUriStr,
            internal_cached_filepath = internalCachePath,
            task_tart_time = taskStartTime,
            error_stage = null,
            error_user_retryable = null,
        )

    database.messageAttachmentProcessingQueries.insertAttachmentProcessingState(
        initialStateEntity,
    )
  }

  override fun syncInsertTextMessage(
      topicId: TopicId,
      senderId: UserId,
      quotedMessageId: MessageId?,
      text: String,
      createdAt: Instant,
  ): MessageId {
    val messageEntity =
        createTextMessageEntity(
            topicId = topicId,
            senderId = senderId,
            quotedMessageId = quotedMessageId,
            text = text,
            createdAt = createdAt,
        )
    database.messageQueries.insertMessage(messageEntity)
    return messageEntity.id
  }

  override suspend fun delete(messageId: MessageId): Boolean =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageQueries.deleteMessageLogical(id = messageId).value > 0L
      }

  override suspend fun setAttachmentProcessingInternalCachePath(
      messageId: MessageId,
      cachePath: AppManagedPathModel.Internal,
  ): Boolean =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageAttachmentProcessingQueries
            .setInternalCacheFilepath(
                internalCachedFilepath = cachePath,
                messageId = messageId,
            )
            .value > 0L
      }

  override suspend fun setAttachmentMessageRawFilename(
      messageId: MessageId,
      filename: String?,
  ): Boolean =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageQueries
            .updateMessageRawFilename(
                filename = filename,
                messageId = messageId,
            )
            .value > 0L
      }

  override suspend fun setAttachmentThumbnailPath(
      messageId: MessageId,
      path: AppManagedPathModel.Internal
  ): Boolean =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageQueries
            .updateMessageThumbnailFilename(
                filename = filename,
                messageId = messageId,
            )
            .value > 0L
      }

  override suspend fun updateAttachmentMetadata(
    messageId: MessageId,
    mimeType: String?,
    fileSize: Long?,
    width: Int?,
    height: Int?,
    duration: Duration?,
    attributesUpdatedAt: Instant,
  ) {
    dbRunner.write {
      database.messageQueries.updateAttachmentMetadata(
        mimeType = mimeType,
        fileSize = fileSize,
        width = width,
        height = height,
        duration = duration,
        attributesUpdatedAt = attributesUpdatedAt,
        messageId = messageId,
      )
    }
  }

  override suspend fun setAttachmentProcessingTaskFail(
      messageId: MessageId,
      stage: MessageProcessingErrorStage,
      errorUserRetryable: Boolean,
  ) =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageAttachmentProcessingQueries
            .updateProcessingError(
                errorStage = stage.value,
                errorUserRetryable = errorUserRetryable,
                messageId = messageId,
            )
            .value > 0L
      }

  override suspend fun deleteAttachmentProcessingTaskState(
      messageId: MessageId,
  ) =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageAttachmentProcessingQueries
            .deleteAttachmentProcessingState(messageId)
            .value > 0L
      }

  private fun createInitialAttachmentMessageEntity(
    topicId: TopicId,
    senderId: UserId,
    messageType: MessageType,
    quotedMessageId: MessageId?,
    createdAt: Instant,
    metadata: AttachmentMetadataSnapshot,
    waveform: Waveform?,
  ): MessageEntity {
    return MessageEntity(
        id = MessageId.random(),
        topic_id = topicId,
        sender_id = senderId,
        type = messageType,
        quoted_message_id = quotedMessageId,
        text = null,
        created_at = createdAt,
        mime_type = metadata.mimeType,
        width = metadata.width,
        height = metadata.height,
        duration = metadata.duration,
        file_size = metadata.fileSize,
        display_filename = metadata.displayName,
        raw_filename = null,
        thumbnail_filename = null,
        attributes_updated_at = createdAt,
        is_deleted = false,
        waveform = waveform,
    )
  }

  private fun createTextMessageEntity(
      topicId: TopicId,
      senderId: UserId,
      quotedMessageId: MessageId?,
      text: String,
      createdAt: Instant,
  ) =
      MessageEntity(
          id = MessageId.random(),
          topic_id = topicId,
          sender_id = senderId,
          type = MessageType.Text,
          quoted_message_id = quotedMessageId,
          text = text,
          created_at = createdAt,
          mime_type = null,
          width = null,
          height = null,
          duration = null,
          file_size = null,
          display_filename = null,
          raw_filename = null,
          thumbnail_filename = null,
          attributes_updated_at = createdAt,
          is_deleted = false,
          waveform = null,
      )
}
