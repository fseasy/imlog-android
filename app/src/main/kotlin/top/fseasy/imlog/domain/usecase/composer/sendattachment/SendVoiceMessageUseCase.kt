package top.fseasy.imlog.domain.usecase.composer.sendattachment

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.AttachmentInitialSourcePath
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.PendingAttachmentInitItem
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.ScheduleBackgroundTaskUseCase
import kotlin.time.Instant

class SendVoiceMessageUseCase(
    private val initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
    private val scheduleBackgroundTaskUseCase: ScheduleBackgroundTaskUseCase,
) {
  /**
   * @throws Exception when insert db failed
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend operator fun invoke(
      draft: VoiceDraft.Committed,
      quotedMessageId: MessageId?,
      userId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
  ) {
    val logger = KermitLoggers.usecase
    val detail = draft.detail
    val indexMetadata =
        AttachmentMetadataSnapshot(
            displayName = "voice_${messageTimestamp.toEpochMilliseconds()}$SUFFIX_AAC_ADTS",
            fileSize = null,
            mimeType = MIME_TYPE_AAC_ADTS,
            duration = detail.duration,
        )

    // 若协程已取消，直接退出；后面就要 NonCancel 了
    currentCoroutineContext().ensureActive()
    withContext(NonCancellable) {
      val messageId = runSuspendCatching {
        initializeAttachmentMessagesUseCase.insertSingle(
            senderId = userId,
            topicId = topicId,
            item =
                PendingAttachmentInitItem(
                    quotedMessageId = quotedMessageId,
                    sourcePath = AttachmentInitialSourcePath.InternalCache(detail.filePath),
                    messageTimestamp = messageTimestamp,
                    messageType = MessageType.Voice,
                    metadataSnapshot = indexMetadata,
                    waveform = detail.waveform,
                ),
        )
      }
          .onFailure { e -> logger.w(e) { "Failed to insert initial voice message to db" } }
          .getOrThrow()

      scheduleBackgroundTaskUseCase(messageId)
    }
  }
}

private const val MIME_TYPE_AAC_ADTS = "audio/aac"
private const val SUFFIX_AAC_ADTS = ".aac"
