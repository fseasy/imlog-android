package top.fseasy.imlog.data.commonmain.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.common.safeObserveFlow
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.repository.entitymapper.toDomain
import top.fseasy.imlog.data.commonmain.repository.entitymapper.toMatchedDomain
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.DbRetryModel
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
import top.fseasy.imlog.domain.model.message.displayNameParts
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.repository.AttachmentMimeTypeMeta
import top.fseasy.imlog.domain.repository.AttachmentPlaybackMeta
import top.fseasy.imlog.domain.repository.CaptionSnapshot
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.sqldelight.Message_attachment_processing_task_states as AttachmentProcessingTaskStateEntity
import top.fseasy.imlog.sqldelight.Messages as MessageEntity
import top.fseasy.imlog.sqldelight.SqlDelightDb

class MessageRepositoryImpl(
    private val database: SqlDelightDb,
    private val dbRunner: SqlDelightRunner,
    private val attachmentPathPolicy: AttachmentPathPolicy,
) : MessageRepository {

  private val notes = database.messageNoteQueries

  override fun observeMessageDetail(topic: TopicId, id: MessageId, field: EditField?) =
      safeObserveFlow({ "Failed to load message detail" }) {
        notes.messageDetail(if (field == EditField.Filename) 0L else 1L, topic, id, ::MessageDetail)
            .asFlow()
            .mapToOneOrNull(dbRunner.readDbDispatcher)
      }

  override suspend fun editMessage(
      topic: TopicId, user: UserId, id: MessageId, field: EditField, input: String,
  ): Boolean {
    if (!field.valid(input)) return false
    return dbRunner.writeTransaction {
      val row = notes.editMetadata(topic, id, user).executeAsOneOrNull()
          ?: return@writeTransaction false
      val now = maxOf(Clock.System.now(), row.attributes_updated_at + 1.milliseconds)
      val result = when (field) {
        EditField.Body -> notes.editBody(input, now, topic, id, user, MessageType.Text)
        EditField.Caption -> notes.editDescription(
            input.ifBlank { "" }, now, topic, id, user, MessageType.Attachment.entries,
        )
        EditField.Filename -> {
          val suffix = row.display_filename.orEmpty().displayNameParts().second
          notes.renameFile(input + suffix, now, topic, id, user, EditField.renameTypes)
        }
      }
      result.value == 1L
    }
  }

  private fun readCaption(id: MessageId) =
      notes
          .captionSnapshot(id, MessageType.Attachment.entries) { caption, updatedAt ->
            CaptionSnapshot(id, caption, updatedAt)
          }
          .executeAsOneOrNull()

  override suspend fun captionSnapshot(messageId: MessageId) =
      dbRunner.read { readCaption(messageId) }

  override suspend fun saveGeneratedCaption(
      messageId: MessageId,
      caption: String,
      expected: CaptionSnapshot?,
  ): Boolean {
    if (caption.isBlank() || !EditField.Caption.valid(caption)) return false
    return dbRunner.writeTransaction {
      val current = readCaption(messageId) ?: return@writeTransaction false
      val canReplace = if (expected == null) current.caption == null else current == expected
      if (!canReplace) return@writeTransaction false
      // 数据库时间戳精确到毫秒。同一毫秒内改回原值也应使重新生成的快照失效。
      val now = maxOf(Clock.System.now(), current.updatedAt + 1.milliseconds)
      notes.updateCaption(caption, now, messageId, MessageType.Attachment.entries).value == 1L
    }
  }

  override fun observeTranscript(messageId: MessageId) =
      safeObserveFlow({ "Failed to read transcript" }) {
        notes.getTranscript(messageId, ::decodeTranscript)
            .asFlow()
            .mapToOneOrNull(dbRunner.readDbDispatcher)
      }

  override suspend fun saveTranscript(messageId: MessageId, transcript: AsrTranscript): Boolean {
    if (transcript.fullText.isBlank()) return false
    return writeTranscript(messageId, transcript)
  }

  override suspend fun deleteTranscript(messageId: MessageId) = writeTranscript(messageId, null)

  private suspend fun writeTranscript(messageId: MessageId, result: AsrTranscript?): Boolean {
    // 序列化大段文本时不占用写事务。
    val segments = result?.let { dbRunner.read { it.encodeSegments() } }
    return dbRunner.writeTransaction {
      val now = Clock.System.now()
      val updated =
          notes.updatePreview(result?.preview(), now, messageId, MessageType.Playable.entries)
      if (updated.value == 0L) return@writeTransaction false

      // 主表命中后，第二步必须恰好写入一行。抛错让事务回滚，避免只更新预览。
      val changed =
          if (result == null) notes.deleteTranscript(messageId)
          else notes.saveTranscript(messageId, result.fullText, segments, now)
      check(changed.value == 1L)
      true
    }
  }

  override suspend fun searchMessages(topicId: TopicId, term: String): List<MessageId> =
      dbRunner.read {
        if (term.isBlank()) emptyList()
        else notes.searchMessages(topicId, MessageType.Text, term).executeAsList()
      }

  /** To render the timeline message list. */
  override fun pagedTopicMessages(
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

  override fun observeQuotedMessage(messageId: MessageId): Flow<ObserveResult<QuotedMessage>> =
      safeObserveFlow({ "observe quoted message failed" }) {
        database.messageQueries
            .getQuotedMessageSnapshot(messageId = messageId)
            .asFlow()
            .mapToOneOrNull(dbRunner.readDbDispatcher)
            .map { e -> if (e == null) QuotedMessage.Deleted else e.toMatchedDomain(messageId) }
      }

  override suspend fun getAttachmentFileWithPlaybackMeta(
      messageId: MessageId,
  ): AttachmentFile<AttachmentPlaybackMeta>? = dbRunner.read {
    val entity =
        database.messageQueries.getAttachmentPlaybackMeta(messageId).executeAsOneOrNull()
            ?: return@read null
    val validDuration = entity.duration ?: return@read null
    val metadata =
        AttachmentPlaybackMeta(
            duration = validDuration,
            mimeType = entity.mime_type,
        )
    val pathSnapshot =
        attachmentPathPolicy.resolveMessageAttachmentPathSnapshot(
            sharedPersistPath = entity.file_path,
            internalCachePath = entity.internal_cached_file_path,
            fallbackSourceUriStr = entity.external_picked_uri_str,
        ) ?: return@read null

    AttachmentFile(
        paths = pathSnapshot,
        metadata = metadata,
    )
  }

  override suspend fun getAttachmentFileWithMimeType(
      messageId: MessageId,
  ): AttachmentFile<AttachmentMimeTypeMeta>? = dbRunner.read {
    val entity =
        database.messageQueries.getAttachmentMimeTypeSnapshot(messageId).executeAsOneOrNull()
            ?: return@read null

    val paths =
        attachmentPathPolicy.resolveMessageAttachmentPathSnapshot(
            sharedPersistPath = entity.file_path,
            internalCachePath = entity.internal_cached_file_path,
            fallbackSourceUriStr = entity.external_picked_uri_str,
        ) ?: return@read null
    AttachmentFile(
        paths = paths,
        metadata = AttachmentMimeTypeMeta(mimeType = entity.mime_type),
    )
  }

  override suspend fun getAttachmentFilePath(
      messageId: MessageId,
  ) = dbRunner.read {
    val entity =
        database.messageQueries.getAttachmentPathSnapshot(messageId).executeAsOneOrNull()
            ?: return@read null
    val paths =
        attachmentPathPolicy.resolveMessageAttachmentPathSnapshot(
            sharedPersistPath = entity.file_path,
            internalCachePath = entity.internal_cached_file_path,
            fallbackSourceUriStr = entity.external_picked_uri_str,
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
            external_picked_uri_str = externalPickedUriStr,
            internal_cached_file_path = internalCachePath,
            task_start_time = taskStartTime,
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

  override suspend fun setWaveform(
      messageId: MessageId,
      waveform: Waveform,
  ): Boolean = dbRunner.write {
    database.messageQueries.updateWaveform(waveform = waveform, messageId = messageId).value > 0L
  }

  override suspend fun updateVoiceRemuxedMetadataAndCachePath(
      messageId: MessageId,
      newCachePath: AppManagedPathModel.Internal,
      newMimeType: String,
      newDisplayName: String,
  ): Boolean =
      dbRunner.writeTransaction() {
        // R06：返回 false 不会回滚事务。先更新任务，任务已清理时直接退出，避免改写消息元数据。
        val processingTableUpdated =
            database.messageAttachmentProcessingQueries
                .setInternalCacheFilepath(
                    newCachePath,
                    messageId = messageId,
                )
                .value > 0L
        if (!processingTableUpdated) return@writeTransaction false

        // 任务的 message_id 外键保证同一写事务内消息存在，按主键更新必然命中。
        // 若增加过滤条件（如 is_deleted = 0）或移除外键保证，消息未命中时须显式回滚。
        database.messageQueries
            .updateVoiceRemuxedMimeAndDisplayName(
                mimeType = newMimeType,
                displayName = newDisplayName,
                attributesUpdatedAt = Clock.System.now(),
                messageId = messageId,
            )
            .value > 0L
      }

  override suspend fun setAttachmentFilePersistedPath(
      messageId: MessageId,
      filePath: AppManagedPathModel.Shared,
  ): Boolean =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageQueries
            .updateAttachmentFilePath(
                file_path = filePath,
                messageId = messageId,
            )
            .value > 0L
      }

  override suspend fun setThumbnailPath(
      messageId: MessageId,
      path: AppManagedPathModel.Internal,
  ): Boolean =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageQueries
            .updateThumbnailPath(
                thumbnailPath = path,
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
      stage: AttachmentProcessingStage,
      errorUserRetryable: Boolean,
  ) =
      dbRunner.write(DbRetryModel.TransientError) {
        database.messageAttachmentProcessingQueries
            .updateProcessingError(
                errorStage = stage,
                errorUserRetryable = errorUserRetryable,
                messageId = messageId,
            )
            .value > 0L
      }

  override suspend fun getAttachmentProcessingTaskOrNull(
      messageId: MessageId,
  ): AttachmentProcessingTask? = dbRunner.read {
    val row =
        database.messageAttachmentProcessingQueries
            .getAttachmentProcessingTask(messageId)
            .executeAsOneOrNull() ?: return@read null

    val attachmentType = row.type as? MessageType.Attachment ?: return@read null
    val displayFileName =
        row.display_filename
            ?: run {
              KermitLoggers.database.w {
                "Read AttachmentProcessingTask while displayName is null: $row"
              }
              return@read null
            }

    AttachmentProcessingTask(
        messageId = row.id,
        messageTimestamp = row.created_at,
        messageType = attachmentType,
        fileMetadata =
            AttachmentMetadataSnapshot(
                displayName = displayFileName,
                fileSize = row.file_size,
                mimeType = row.mime_type,
                width = row.width,
                height = row.height,
                duration = row.duration,
            ),
        waveform = row.waveform,
        externalPickedUriStr = row.external_picked_uri_str,
        internalCachePath = row.internal_cached_file_path,
        thumbnailPath = row.thumbnail_path,
        persistedPath = row.file_path,
        lastErrorStage = row.error_stage,
    )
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
        file_path = null,
        thumbnail_path = null,
        attributes_updated_at = createdAt,
        is_deleted = false,
        caption = null,
        asr_preview = null,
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
          file_path = null,
          thumbnail_path = null,
          attributes_updated_at = createdAt,
          is_deleted = false,
          caption = null,
          asr_preview = null,
          waveform = null,
      )
}
