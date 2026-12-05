package top.fseasy.imlog.domain.usecase.composer.sendattachment.stage

import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.service.AudioRemuxService
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathUseCase

private const val MIME_TYPE_AUDIO_MP4 = "audio/mp4"

class RemuxVoiceAudioUseCase(
    private val audioRemuxService: AudioRemuxService,
    private val storageRepository: StorageRepository,
    private val attachmentPathUseCase: AttachmentPathUseCase,
    private val messageRepository: MessageRepository,
) {

  suspend operator fun invoke(
      messageId: MessageId,
      userId: UserId,
      messageTimestamp: Instant,
      currentCachePath: StoragePathModel.Internal,
      currentDisplayName: String,
      currentMimeType: String,
  ): StageResult {
    // 幂等检查：如果已经是 M4A（比如之前重试前已成功转完），直接跳过
    if (
        currentMimeType == MIME_TYPE_AUDIO_MP4 &&
            currentDisplayName.endsWith(".m4a", ignoreCase = true)
    ) {
      return StageResult.Success
    }

    val targetDisplayName = replaceExtensionWithM4a(currentDisplayName)
    val m4aCacheFilename =
        attachmentPathUseCase.generateInternalFilename(messageTimestamp, targetDisplayName)
    val m4aCachePath = attachmentPathUseCase.generateInternalCachePath(userId, m4aCacheFilename)

    try {
      val srcAbsPath = storageRepository.resolvePathOrThrow(currentCachePath).last()
      val tgtAbsPath = storageRepository.resolvePathOrThrow(m4aCachePath).last()
      audioRemuxService.remuxAdtsToM4a(srcPath = srcAbsPath, targetPath = tgtAbsPath)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.w(e, "Remux ADTS to M4A failed for $messageId")
      // 清理可能残余的半成品 m4a
      runCatching { storageRepository.deleteFile(m4aCachePath) }
      return StageResult.Failure(
          stage = AttachmentProcessingStage.RemuxAudio,
          retryable = true,
          cause = e,
      )
    }

    // 先原子更新 DB 指向新 M4A 文件及新 metadata，再删旧 ADTS 草稿，防止崩溃产生悬空指针
    val isDbUpdated =
        try {
          messageRepository.updateVoiceRemuxedMetadataAndCachePath(
              messageId = messageId,
              newCachePath = m4aCachePath,
              newMimeType = MIME_TYPE_AUDIO_MP4,
              newDisplayName = targetDisplayName,
          )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.w(e, "Failed to update remuxed metadata to DB for $messageId")
          return StageResult.Failure(
              stage = AttachmentProcessingStage.PersistState,
              retryable = true,
              cause = e,
          )
        }

    if (!isDbUpdated) {
      return StageResult.Failure(
          stage = AttachmentProcessingStage.PersistState,
          retryable = false,
      )
    }

    // 旧 ADTS 文件删除失败不影响主流程，记日志即可
    runCatching { storageRepository.deleteFile(currentCachePath) }
        .onFailure { Timber.w(it, "Failed to delete old ADTS draft $currentCachePath") }

    return StageResult.Success
  }

  private fun replaceExtensionWithM4a(name: String): String {
    val dotIndex = name.lastIndexOf('.')
    val base = if (dotIndex > 0) name.substring(0, dotIndex) else name
    return "$base.m4a"
  }
}
