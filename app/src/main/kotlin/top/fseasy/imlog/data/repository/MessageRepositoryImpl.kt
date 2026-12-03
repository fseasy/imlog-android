package top.fseasy.imlog.data.repository

import android.content.Context
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.paging3.QueryPagingSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.commonmain.mapper.toDto
import top.fseasy.imlog.data.repository.entitymapper.toDomain
import top.fseasy.imlog.data.util.retryOnAnyException
import top.fseasy.imlog.domain.media.AttachmentFile
import top.fseasy.imlog.domain.model.Statistics
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageProcessingErrorStage
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.TimelineMessage
import top.fseasy.imlog.domain.repository.AttachmentMimeTypeMeta
import top.fseasy.imlog.domain.repository.AttachmentPlaybackMeta
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathUseCase
import top.fseasy.imlog.sqldelight.Message_attachment_processing_task_states as FileProcessingTaskStateEntity
import top.fseasy.imlog.sqldelight.Messages as MessageEntity
import top.fseasy.imlog.sqldelight.SqlDelightDb

@Singleton
class MessageRepositoryImpl
@Inject
constructor(
    @param:ApplicationContext val context: Context,
    private val database: SqlDelightDb,
    private val dispatcher: CoroutineDispatcher,
    private val pathPolicy: AttachmentPathUseCase,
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
                    context = dispatcher,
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
                  context = context,
                  pathPolicy = pathPolicy,
                  signInUserId = signInUserId,
                  topicId = topicId,
              )
            }
          }

  override fun observeStatistics(senderId: UserId): Flow<Statistics> =
      database.messageStatQueries.statOneUserUsage(senderId).asFlow().mapToOne(dispatcher).map {
        Statistics(totalDays = it.total_days, totalMessages = it.total_messages)
      }

  override suspend fun getAttachmentFileSharedPath(
      messageId: MessageId,
      topicId: TopicId,
      signInUserId: UserId,
  ): StoragePathModel.Shared? =
      withContext(dispatcher) {
        val entity =
            database.messageQueries.getMessageRawFileStorageKey(messageId).executeAsOneOrNull()
                ?: return@withContext null
        val filename = entity.raw_filename ?: return@withContext null
        pathPolicy.generateSharedPersistPath(
            signInUserId = signInUserId,
            topicId = topicId,
            messageTimestamp = entity.created_at,
            filename = filename,
        )
      }

  override suspend fun getAttachmentPlaybackMetaSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ): AttachmentFile<AttachmentPlaybackMeta>? =
      withContext(dispatcher) {
        val entity =
            database.messageQueries.getAttachmentPlaybackMeta(messageId).executeAsOneOrNull()
                ?: return@withContext null
        entity.toDomain(
            pathPolicy = pathPolicy,
            signInUserId = signInUserId,
        )
      }

  override suspend fun getAttachmentMimeTypeMetaSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ): AttachmentFile<AttachmentMimeTypeMeta>? =
      withContext(dispatcher) {
        val entity =
            database.messageQueries.getAttachmentMimeTypeSnapshot(messageId).executeAsOneOrNull()
                ?: return@withContext null

        val paths =
            pathPolicy.resolveMessageAttachmentPathSnapshot(
                signInUserId = signInUserId,
                topicId = entity.topic_id,
                messageTimestamp = entity.created_at,
                sharedPersistFilename = entity.raw_filename,
                cacheFilename = entity.internal_cache_filename,
                fallbackSourcePath = entity.src_temporary_path,
            ) ?: return@withContext null
        AttachmentFile(
            paths = paths,
            metadata = AttachmentMimeTypeMeta(mimeType = entity.mime_type),
        )
      }

  override suspend fun getAttachmentPathSnapshot(
      messageId: MessageId,
      signInUserId: UserId,
  ) =
      withContext(dispatcher) {
        val entity =
            database.messageQueries.getAttachmentPathSnapshot(messageId).executeAsOneOrNull()
                ?: return@withContext null

        val paths =
            pathPolicy.resolveMessageAttachmentPathSnapshot(
                signInUserId = signInUserId,
                topicId = entity.topic_id,
                messageTimestamp = entity.created_at,
                sharedPersistFilename = entity.raw_filename,
                cacheFilename = entity.internal_cache_filename,
                fallbackSourcePath = entity.src_temporary_path,
            ) ?: return@withContext null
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
      metadata: AttachmentMetadata,
  ): MessageId {
    val initialMessage =
        createInitialAttachmentMessageEntity(
            topicId = topicId,
            senderId = senderId,
            messageType = type,
            quotedMessageId = quotedMessageId,
            createdAt = createdAt,
            metadata = metadata,
        )
    database.messageQueries.insertMessage(initialMessage)
    return initialMessage.id
  }

  override fun syncInsertInitialAttachmentProcessingTaskState(
      messageId: MessageId,
      srcPath: StoragePathModel,
      taskStartTime: Instant,
  ) {
    val initialStateEntity =
        FileProcessingTaskStateEntity(
            message_id = messageId,
            src_path = srcPath,
            internal_cached_filename = null,
            task_tart_time = taskStartTime.toEpochMilliseconds(),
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
      withContext(dispatcher) {
        database.messageQueries.deleteMessageLogical(id = messageId).value > 0L
      }

  override suspend fun setAttachmentProcessingInternalCacheFilename(
      messageId: MessageId,
      filename: String?,
  ): Boolean =
      withContext(dispatcher) {
        retryOnAnyException {
          database.messageAttachmentProcessingQueries
              .setInternalCacheFilename(
                  internalCachedFilename = filename,
                  messageId = messageId,
              )
              .value > 0L
        }
      }

  override suspend fun setAttachmentMessageRawFilename(
      messageId: MessageId,
      filename: String?,
  ): Boolean =
      withContext(dispatcher) {
        retryOnAnyException {
          database.messageQueries
              .updateMessageRawFilename(
                  filename = filename,
                  messageId = messageId,
              )
              .value > 0L
        }
      }

  override suspend fun setAttachmentMessageThumbnailFilename(
      messageId: MessageId,
      filename: String?,
  ): Boolean =
      withContext(dispatcher) {
        retryOnAnyException {
          database.messageQueries
              .updateMessageThumbnailFilename(
                  filename = filename,
                  messageId = messageId,
              )
              .value > 0L
        }
      }

  override suspend fun setAttachmentProcessingTaskFail(
      messageId: MessageId,
      stage: MessageProcessingErrorStage,
      errorUserRetryable: Boolean,
  ) =
      withContext(dispatcher) {
        retryOnAnyException {
          database.messageAttachmentProcessingQueries
              .updateProcessingError(
                  errorStage = stage.value,
                  errorUserRetryable = errorUserRetryable,
                  messageId = messageId,
              )
              .value > 0L
        }
      }

  override suspend fun deleteAttachmentProcessingTaskState(
      messageId: MessageId,
  ) =
      withContext(dispatcher) {
        retryOnAnyException {
          database.messageAttachmentProcessingQueries
              .deleteAttachmentProcessingState(messageId)
              .value > 0L
        }
      }

  private fun createInitialAttachmentMessageEntity(
      topicId: TopicId,
      senderId: UserId,
      messageType: MessageType,
      quotedMessageId: MessageId?,
      createdAt: Instant,
      metadata: AttachmentMetadata,
  ): MessageEntity {
    val metadataDto = metadata.toDto()
    return MessageEntity(
        id = MessageId.random(),
        topic_id = topicId,
        sender_id = senderId,
        type = messageType,
        quoted_message_id = quotedMessageId,
        text = null,
        created_at = createdAt,
        mime_type = metadataDto.mimeType,
        width = metadataDto.width,
        height = metadataDto.height,
        duration = metadataDto.duration,
        file_size = metadataDto.fileSize,
        display_filename = metadataDto.displayName,
        raw_filename = null,
        thumbnail_filename = null,
        attributes_updated_at = createdAt,
        is_deleted = false,
        waveform = metadataDto.waveform,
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
