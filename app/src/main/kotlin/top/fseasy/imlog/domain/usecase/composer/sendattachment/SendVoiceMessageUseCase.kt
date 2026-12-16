package top.fseasy.imlog.domain.usecase.composer.sendattachment

import javax.inject.Inject
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.repository.BackgroundTaskRunner
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.AttachmentInitialSourcePath
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.PendingAttachmentInitItem

class SendVoiceMessageUseCase
@Inject
constructor(
    private val initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
    private val backgroundTaskRunner: BackgroundTaskRunner,
) {
  suspend operator fun invoke(
      draft: VoiceDraft.Committed,
      userId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
  ): Boolean {
    val detail = draft.detail
    val indexMetadata =
        AttachmentMetadataSnapshot(
            displayName = "voice_${messageTimestamp.toEpochMilliseconds()}$SUFFIX_AAC_ADTS",
            fileSize = null,
            mimeType = MIME_TYPE_AAC_ADTS,
            duration = detail.duration,
        )

    val messageId =
        try {
          initializeAttachmentMessagesUseCase.insertSingle(
              senderId = userId,
              topicId = topicId,
              item =
                  PendingAttachmentInitItem(
                      sourcePath = AttachmentInitialSourcePath.InternalCache(detail.filePath),
                      messageTimestamp = messageTimestamp,
                      messageType = MessageType.Voice,
                      metadataSnapshot = indexMetadata,
                      waveform = detail.waveform,
                  ),
          )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.e(e, "Failed to initialize voice message")
          return false
        }

    backgroundTaskRunner.scheduleAttachmentProcessing(messageId)
    return true
  }
}

private const val MIME_TYPE_AAC_ADTS = "audio/aac"
private const val SUFFIX_AAC_ADTS = ".aac"
