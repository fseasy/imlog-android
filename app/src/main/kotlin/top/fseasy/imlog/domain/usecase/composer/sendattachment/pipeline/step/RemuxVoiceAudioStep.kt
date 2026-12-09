package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.service.AudioRemuxService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathPolicy

private const val MIME_TYPE_AUDIO_MP4 = "audio/mp4"

class RemuxVoiceAudioStep
@Inject
constructor(
  private val audioRemuxService: AudioRemuxService,
  private val storageRepository: StorageRepository,
  private val attachmentPathPolicy: AttachmentPathPolicy,
  private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    val currentCachePath = task.internalCachePath ?: return missingCacheFailure()
    val currentDisplayName = task.fileMetadata.displayName
    val currentMimeType = task.fileMetadata.mimeType

    // 幂等检查：若之前重试前已成功转完 M4A，直接跳过
    if (
      currentMimeType == MIME_TYPE_AUDIO_MP4 &&
      currentDisplayName.endsWith(".m4a", ignoreCase = true)
    ) {
      return StageResult.Success
    }

    val targetDisplayName = replaceExtensionWithM4a(currentDisplayName)
    val m4aCacheFilename =
      attachmentPathPolicy.generateInternalFilename(task.messageTimestamp, targetDisplayName)
    val m4aCachePath =
      attachmentPathPolicy.generateInternalCachePath(task.userId, m4aCacheFilename)

    try {
      val srcAbsPath = storageRepository.resolvePathOrThrow(currentCachePath).last()
      val tgtAbsPath = storageRepository.resolvePathOrThrow(m4aCachePath).last()
      audioRemuxService.remuxAdtsToM4a(srcPath = srcAbsPath, targetPath = tgtAbsPath)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.w(e, "Remux ADTS to M4A failed for ${task.messageId}")
      runCatching { storageRepository.deleteFile(m4aCachePath) }
      return StageResult.Failure(
        stage = AttachmentProcessingStage.RemuxAudio,
        retryable = true,
        cause = e,
      )
    }

    val isDbUpdated =
      try {
        messageRepository.updateVoiceRemuxedMetadataAndCachePath(
          messageId = task.messageId,
          newCachePath = m4aCachePath,
          newMimeType = MIME_TYPE_AUDIO_MP4,
          newDisplayName = targetDisplayName,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.w(e, "Failed to update remuxed metadata to DB for ${task.messageId}")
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