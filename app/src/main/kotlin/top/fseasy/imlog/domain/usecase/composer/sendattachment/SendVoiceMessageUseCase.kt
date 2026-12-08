package top.fseasy.imlog.domain.usecase.composer.sendattachment

import javax.inject.Inject
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.repository.BackgroundTaskRunner
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.PendingAttachmentInitItem

private const val MIME_TYPE_AAC_ADTS = "audio/aac"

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
    // 请核对你项目中 AttachmentMetadata 对应 Voice 的具体构造器字段
    val metadata =
        AttachmentMetadata.Voice(
            displayName = "voice_${messageTimestamp.toEpochMilliseconds()}.aac",
            mimeType = MIME_TYPE_AAC_ADTS,
            duration = detail.duration,
            waveform = detail.waveform,
        )

    val messageId =
        try {
          initializeAttachmentMessagesUseCase.insertSingle(
              senderId = userId,
              topicId = topicId,
              item =
                  PendingAttachmentInitItem(
                    externalPickedPath = null, // 语音草稿直接位于 internal cache，无外部 srcPath
                    internalCachePath = detail.filePath,
                    messageTimestamp = messageTimestamp,
                    messageType = MessageType.Voice,
                    indexMetadata = metadata,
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
