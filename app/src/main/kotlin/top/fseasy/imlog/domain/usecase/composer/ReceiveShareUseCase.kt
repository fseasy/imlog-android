package top.fseasy.imlog.domain.usecase.composer

import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.withProvisionalFiles
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.AttachmentInitialSourcePath.InternalCache
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.PendingAttachmentInitItem
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.ScheduleBackgroundTaskUseCase

class ReceiveShareUseCase @Inject constructor(
    private val storage: StorageRepository,
    private val inspector: FileMetadataInspector,
    private val paths: AttachmentPathPolicy,
    private val initialize: InitializeAttachmentMessagesUseCase,
    private val schedule: ScheduleBackgroundTaskUseCase,
    private val sendText: SendTextMessageUseCase,
) {
  suspend operator fun invoke(userId: UserId, topicId: TopicId, images: List<UriStr>, text: String) {
    val now = Clock.System.now()
    if (images.isEmpty()) {
      require(text.isNotBlank())
      sendText(topicId, userId, null, text, now)
      return
    }

    // The sender's read grant can expire as soon as the receiving activity finishes.
    storage.withProvisionalFiles {
      val items = images.mapIndexed { index, uri ->
        val timestamp = now + (index * 10).milliseconds
        val metadata = requireNotNull(inspector.queryIndexMetadataOrNull(uri))
        val mime = metadata.mimeType
        require(mime == null || mime == "application/octet-stream" || mime.startsWith("image/"))
        val target = paths.generateInternalCachePath(timestamp, metadata.displayName)
        val copy = storage.copyFromUri(uri, target)
        val path = track(copy.actualPath)
        check(copy.bytesCopied > 0)
        PendingAttachmentInitItem(
            quotedMessageId = null,
            sourcePath = InternalCache(path),
            messageTimestamp = timestamp,
            messageType = MessageType.Image,
            metadataSnapshot = metadata.copy(fileSize = copy.bytesCopied),
        )
      }

      currentCoroutineContext().ensureActive()
      withContext(NonCancellable) {
        val records = commitBatchWithDb {
          initialize.insertBatch(userId, topicId, items, trailingText = text)
        }
        records.forEach { schedule(it.messageId) }
      }
    }
  }
}
