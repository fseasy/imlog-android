package top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion

import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.DbRetryModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.port.DbRunner
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

sealed interface AttachmentInitialSourcePath {
  data class ExternalPicked(val uriStr: UriStr) : AttachmentInitialSourcePath

  data class InternalCache(val path: AppManagedPathModel.Internal) : AttachmentInitialSourcePath
}

data class PendingAttachmentInitItem(
    val quotedMessageId: MessageId?,
    val sourcePath: AttachmentInitialSourcePath,
    val messageTimestamp: Instant,
    val messageType: MessageType.Attachment,
    val metadataSnapshot: AttachmentMetadataSnapshot,
    val waveform: Waveform? = null,
)

data class InitializedAttachmentRecord(
    val messageId: MessageId,
    val item: PendingAttachmentInitItem,
)

class InitializeAttachmentMessagesUseCase
@Inject
constructor(
    private val messageRepository: MessageRepository,
    private val topicRepository: TopicRepository,
    private val dbRunner: DbRunner,
) {

  /** @throws Exception from db operation */
  suspend fun insertSingle(
      senderId: UserId,
      topicId: TopicId,
      item: PendingAttachmentInitItem,
  ): MessageId = insertBatch(senderId, topicId, listOf(item)).single().messageId

  /** @throws Exception from db operation */
  suspend fun insertBatch(
      senderId: UserId,
      topicId: TopicId,
      items: List<PendingAttachmentInitItem>,
      trailingText: String? = null,
  ): List<InitializedAttachmentRecord> {
    if (items.isEmpty()) return emptyList()

    return dbRunner.writeTransaction(DbRetryModel.AllRetriable) {
      val results = ArrayList<InitializedAttachmentRecord>(items.size)

      for (item in items) {
        val messageId =
            messageRepository.syncInsertInitialAttachmentMessage(
                topicId = topicId,
                senderId = senderId,
                type = item.messageType,
                createdAt = item.messageTimestamp,
                metadata = item.metadataSnapshot,
                waveform = item.waveform,
                quotedMessageId = item.quotedMessageId,
            )
        messageRepository.syncInsertInitialAttachmentProcessingTaskState(
            messageId = messageId,
            externalPickedUriStr =
                (item.sourcePath as? AttachmentInitialSourcePath.ExternalPicked)?.uriStr,
            internalCachePath =
                (item.sourcePath as? AttachmentInitialSourcePath.InternalCache)?.path,
            taskStartTime = item.messageTimestamp,
        )
        // Only a matching committed draft belongs to this message. A held recording has no draft.
        if (
            item.messageType == MessageType.Voice &&
                item.sourcePath is AttachmentInitialSourcePath.InternalCache
        ) {
          topicRepository.syncClearVoiceDraftIfMatching(senderId, topicId, item.sourcePath.path)
        }
        results += InitializedAttachmentRecord(messageId = messageId, item = item)
      }

      // Keep the note and all attachments atomic, with the read cursor on the final message.
      val lastMessageId =
          if (trailingText.isNullOrBlank()) {
            results.last().messageId
          } else {
            messageRepository.syncInsertTextMessage(
                topicId = topicId,
                senderId = senderId,
                quotedMessageId = null,
                text = trailingText,
                createdAt = items.last().messageTimestamp + 1.milliseconds,
            )
          }
      topicRepository.syncUpdateTopicLastReadMessageId(
          userId = senderId,
          topicId = topicId,
          messageId = lastMessageId,
      )
      results
    }
  }
}
