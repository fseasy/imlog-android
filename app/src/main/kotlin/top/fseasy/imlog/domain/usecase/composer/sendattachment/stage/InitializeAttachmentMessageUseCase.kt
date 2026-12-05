package top.fseasy.imlog.domain.usecase.composer.sendattachment.stage

import kotlin.time.Instant
import top.fseasy.imlog.domain.model.RetryModel
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.repository.DbRunner
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.TopicRepository

data class PendingAttachmentInitItem(
    val srcPath: StoragePathModel?,
    val initialCachePath: StoragePathModel.Internal?,
    val messageTimestamp: Instant,
    val messageType: MessageType.Attachment,
    val fileMetadata: AttachmentMetadata,
)

data class InitializedAttachmentRecord(
    val messageId: MessageId,
    val item: PendingAttachmentInitItem,
)

class InitializeAttachmentMessagesUseCase(
    private val messageRepository: MessageRepository,
    private val topicRepository: TopicRepository,
    private val dbRunner: DbRunner,
) {

  /** 单条插入（如 Voice 消息） */
  suspend fun insertSingle(
      senderId: UserId,
      topicId: TopicId,
      item: PendingAttachmentInitItem,
  ): MessageId = insertBatch(senderId, topicId, listOf(item)).single().messageId

  /** 单个 DB 事务顺序写入全部消息 + 任务状态，最后更新一次 topic.lastReadMessageId， 保证时间线绝对有序且 UI 只刷新一次不跳动。 */
  suspend fun insertBatch(
      senderId: UserId,
      topicId: TopicId,
      items: List<PendingAttachmentInitItem>,
  ): List<InitializedAttachmentRecord> {
    if (items.isEmpty()) return emptyList()

    return dbRunner.runTransactionInIOThread(retry = RetryModel.OnAnyException) {
      val results = ArrayList<InitializedAttachmentRecord>(items.size)
      var lastMessageId: MessageId? = null

      for (item in items) {
        val messageId =
            messageRepository.syncInsertInitialAttachmentMessage(
                topicId = topicId,
                senderId = senderId,
                type = item.messageType,
                createdAt = item.messageTimestamp,
                metadata = item.fileMetadata,
                quotedMessageId = null,
            )
        messageRepository.syncInsertInitialAttachmentProcessingTaskState(
            messageId = messageId,
            srcPath = item.srcPath,
            initialCachePath = item.initialCachePath,
            taskStartTime = item.messageTimestamp,
        )
        results += InitializedAttachmentRecord(messageId = messageId, item = item)
        lastMessageId = messageId
      }

      if (lastMessageId != null) {
        topicRepository.syncUpdateTopicLastReadMessageId(
            userId = senderId,
            topicId = topicId,
            messageId = lastMessageId,
        )
      }
      results
    }
  }
}
