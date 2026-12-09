package top.fseasy.imlog.domain.usecase.composer.sendattachment.stage

import kotlin.time.Instant
import top.fseasy.imlog.domain.model.DbRetryModel
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.PartialAttachmentMetadata
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.repository.DbRunner
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.TopicRepository

sealed interface AttachmentInitialSourcePath {

  data class ExternalPicked(val uriStr: UriStr) : AttachmentInitialSourcePath

  data class InternalCache(val path: AppManagedPathModel.Internal) : AttachmentInitialSourcePath
}

/** @param indexMetadata only need the necessary metadata to speed up the db-insert */
data class PendingAttachmentInitItem(
  val sourcePath: AttachmentInitialSourcePath,
  val messageTimestamp: Instant,
  val messageType: MessageType.Attachment,
  val indexMetadata: PartialAttachmentMetadata,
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

  /**
   * 单个 DB 事务顺序写入全部消息 + 任务状态，最后更新一次 topic.lastReadMessageId， 保证时间线绝对有序且 UI 只刷新一次不跳动。
   *
   * 注意：我们是在 transaction 内部 for in insert-one, 这个是 sqlDelight 推荐的方式！不要想在 sqlite 维度做 batch 插入，
   * 因为那种方式，它的 value 数是固定的(batch-size 要提前写死在 sql 里面）！而且，二者效率也差异不大。
   */
  suspend fun insertBatch(
      senderId: UserId,
      topicId: TopicId,
      items: List<PendingAttachmentInitItem>,
  ): List<InitializedAttachmentRecord> {
    if (items.isEmpty()) return emptyList()

    return dbRunner.writeTransaction(DbRetryModel.AllRetriable) {
      val results = ArrayList<InitializedAttachmentRecord>(items.size)
      var lastMessageId: MessageId? = null

      for (item in items) {
        val messageId =
            messageRepository.syncInsertInitialAttachmentMessage(
                topicId = topicId,
                senderId = senderId,
                type = item.messageType,
                createdAt = item.messageTimestamp,
                metadata = item.indexMetadata,
                quotedMessageId = null,
            )
        messageRepository.syncInsertInitialAttachmentProcessingTaskState(
          messageId = messageId,
          externalPickedUriStr =
                (item.sourcePath as? AttachmentInitialSourcePath.ExternalPicked)?.uriStr,
          internalCachePath =
                (item.sourcePath as? AttachmentInitialSourcePath.InternalCache)?.path,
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
