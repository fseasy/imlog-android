package top.fseasy.imlog.domain.usecase.composer.sendattachment

import javax.inject.Inject
import timber.log.Timber
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CleanupUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CopyFileAndUpdateDbUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.GenerateThumbnailUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.RemuxVoiceAudioUseCase

sealed interface ProcessAttachmentOutcome {
  data object Success : ProcessAttachmentOutcome

  data object RetryableFailure : ProcessAttachmentOutcome

  data object PermanentFailure : ProcessAttachmentOutcome
}

class ProcessAttachmentUseCase
@Inject
constructor(
    private val messageRepository: MessageRepository,
    private val remuxVoiceAudioUseCase: RemuxVoiceAudioUseCase,
    private val generateThumbnailUseCase: GenerateThumbnailUseCase,
    private val copyFileAndUpdateDbUseCase: CopyFileAndUpdateDbUseCase,
    private val cleanupUseCase: CleanupUseCase,
) {

  suspend operator fun invoke(messageId: MessageId): ProcessAttachmentOutcome {
    val initialTask =
        messageRepository.getAttachmentProcessingTaskOrNull(messageId)
            ?: return ProcessAttachmentOutcome.Success // 幂等：已完成或已被用户删除

    val steps: List<suspend (AttachmentProcessingTask) -> StageResult> =
        when (initialTask.messageType) {
          MessageType.Image,
          MessageType.Video,
          -> listOf(::stepGenerateThumbnail, ::stepCopyToSharedStorage, ::stepCleanup)
          MessageType.Voice ->
              listOf(::stepRemuxVoiceToM4a, ::stepCopyToSharedStorage, ::stepCleanup)
          MessageType.Audio,
          MessageType.GenericFile,
          -> listOf(::stepCopyToSharedStorage, ::stepCleanup)
        }

    var lastFailure: StageResult.Failure? = null
    for (step in steps) {
      // 每次执行前拿最新快照，这样前一步更新的 internalCachePath / mimeType 会立刻传递到下一步
      val currentTask =
          messageRepository.getAttachmentProcessingTaskOrNull(messageId)
              ?: return ProcessAttachmentOutcome.Success

      when (val result = step(currentTask)) {
        is StageResult.Success -> continue
        is StageResult.Failure -> {
          lastFailure = result
          break
        }
      }
    }

    if (lastFailure == null) {
      Timber.d("Attachment processing finished successfully for $messageId")
      return ProcessAttachmentOutcome.Success
    }

    return if (lastFailure.retryable) {
      // 先把当前阶段记成可重试态（或交由 Worker 重试耗尽后再落最终失败）
      ProcessAttachmentOutcome.RetryableFailure
    } else {
      cleanupUseCase.onFailure(
          messageId = messageId,
          stage = lastFailure.stage,
          errorUserRetryable = false,
      )
      ProcessAttachmentOutcome.PermanentFailure
    }
  }

  /** WorkManager 重试次数耗尽时由 Worker 调用，置为“需用户手动重试”状态 */
  suspend fun onRetriesExhausted(messageId: MessageId) {
    cleanupUseCase.onFailure(
        messageId = messageId,
        stage = AttachmentProcessingStage.CopyToSharedStorage, // 若想精确定位，也可把 lastStage 存 task 表
        errorUserRetryable = true,
    )
  }

  private suspend fun stepRemuxVoiceToM4a(task: AttachmentProcessingTask): StageResult {
    val cachePath = task.internalCachePath ?: return missingCacheFailure()
    return remuxVoiceAudioUseCase(
        messageId = task.messageId,
        userId = task.userId,
        messageTimestamp = task.messageTimestamp,
        currentCachePath = cachePath,
        currentDisplayName = task.fileMetadata.displayName,
        currentMimeType = task.fileMetadata.mimeType,
    )
  }

  private suspend fun stepGenerateThumbnail(task: AttachmentProcessingTask): StageResult {
    // 幂等跳过：上次重试前已生成缩略图
    if (task.thumbnailFilename != null) return StageResult.Success
    val cachePath = task.internalCachePath ?: return missingCacheFailure()

    val srcUriStr = (task.srcPath as? AppManagedPathModel.ExternalUri)?.uriStr // 按你实际的 Uri 子类调整
    return generateThumbnailUseCase(
        messageId = task.messageId,
        userId = task.userId,
        topicId = task.topicId,
        messageTimestamp = task.messageTimestamp,
        messageType = task.messageType,
        srcUriStr = srcUriStr,
        cacheFilePath = cachePath,
        fileMetadata = task.fileMetadata,
    )
  }

  private suspend fun stepCopyToSharedStorage(task: AttachmentProcessingTask): StageResult {
    // 幂等跳过：上次重试前已写入共享存储（比如仅 Cleanup 失败了）
    if (task.rawFilename != null) return StageResult.Success
    val cachePath = task.internalCachePath ?: return missingCacheFailure()

    return copyFileAndUpdateDbUseCase.copyInternalToSharedStorage(
        messageId = task.messageId,
        userId = task.userId,
        topicId = task.topicId,
        messageTimestamp = task.messageTimestamp,
        originalDisplayName = task.fileMetadata.displayName,
        internalCachePath = cachePath,
        mimeType = task.fileMetadata.mimeType,
    )
  }

  private suspend fun stepCleanup(task: AttachmentProcessingTask): StageResult =
      cleanupUseCase.onSuccess(
          messageId = task.messageId,
          internalCachePath = task.internalCachePath,
      )

  private fun missingCacheFailure() =
      StageResult.Failure(
          stage = AttachmentProcessingStage.CopySrcToCache,
          retryable = false,
          cause = IllegalStateException("internalCachePath is null when background worker runs"),
      )
}
