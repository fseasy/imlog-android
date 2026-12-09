package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import javax.inject.Inject
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep

class ReviewMetadataStep
@Inject
constructor(
  private val storageRepository: StorageRepository,
  private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    val cachePath = task.internalCachePath ?: return missingCacheFailure()

    val current = task.fileMetadata
    val currentMime = current.mimeType
    val currentSize = current.fileSize
    val currentWidth = current.width
    val currentHeight = current.height
    val currentDuration = current.duration

    val needsSize = currentSize == null || currentSize < 0L
    val needsMimeType = isMissingOrGenericMime(currentMime)
    val needsDimension =
      (task.messageType == MessageType.Image || task.messageType == MessageType.Video) &&
          (currentWidth == null || currentWidth <= 0 || currentHeight == null || currentHeight <= 0)
    val needsDuration =
      (task.messageType == MessageType.Audio || task.messageType == MessageType.Video) &&
          (currentDuration == null || currentDuration <= Duration.ZERO)

    // Fast-path：前置流程已拿到全部必要字段时直接跳过，零磁盘 I/O
    if (!needsSize && !needsMimeType && !needsDimension && !needsDuration) {
      return StageResult.Success
    }

    return try {
      var resolvedSize: Long? = null
      var resolvedMime: String? = null
      var resolvedWidth: Int? = null
      var resolvedHeight: Int? = null
      var resolvedDuration: Duration? = null

      when {
        needsDimension && task.messageType == MessageType.Image -> {
          storageRepository.getImageMetadataOrNull(cachePath)?.let { meta ->
            if (needsSize && meta.fileSize >= 0L) resolvedSize = meta.fileSize
            if (needsMimeType) resolvedMime = meta.mimeType
            if (meta.width > 0 && meta.height > 0) {
              resolvedWidth = meta.width
              resolvedHeight = meta.height
            }
          }
        }

        (needsDimension || needsDuration) && task.messageType == MessageType.Video -> {
          storageRepository.getVideoMetadataOrNull(cachePath)?.let { meta ->
            if (needsSize && meta.fileSize >= 0L) resolvedSize = meta.fileSize
            if (needsMimeType) resolvedMime = meta.mimeType
            if (meta.width > 0 && meta.height > 0) {
              resolvedWidth = meta.width
              resolvedHeight = meta.height
            }
            if (meta.duration > Duration.ZERO) {
              resolvedDuration = meta.duration
            }
          }
        }

        needsDuration && task.messageType == MessageType.Audio -> {
          storageRepository.getAudioMetadataOrNull(cachePath)?.let { meta ->
            if (needsSize && meta.fileSize >= 0L) resolvedSize = meta.fileSize
            if (needsMimeType) resolvedMime = meta.mimeType
            if (meta.duration > Duration.ZERO) {
              resolvedDuration = meta.duration
            }
          }
        }

        else -> {
          if (needsSize) {
            resolvedSize = storageRepository.fileSizeOrNull(cachePath)
          }
          if (needsMimeType) {
            resolvedMime = storageRepository.getMimetypeOrNull(cachePath)
          }
        }
      }

      // 若媒体解析路径返回的 MIME 仍然是通配符兜底（如 "image/*"），用魔数方法再补一次
      if (needsMimeType && isMissingOrGenericMime(resolvedMime)) {
        val probedMime = storageRepository.getMimetypeOrNull(cachePath)
        if (!isMissingOrGenericMime(probedMime)) {
          resolvedMime = probedMime
        }
      }

      val finalSize = resolvedSize ?: currentSize
      val finalMime = selectBetterMimeType(current = currentMime, probed = resolvedMime)
      val finalWidth = resolvedWidth ?: currentWidth
      val finalHeight = resolvedHeight ?: currentHeight
      val finalDuration = resolvedDuration ?: currentDuration

      val hasChanges =
        finalSize != currentSize ||
            finalMime != currentMime ||
            finalWidth != currentWidth ||
            finalHeight != currentHeight ||
            finalDuration != currentDuration

      if (hasChanges) {
        messageRepository.updateAttachmentMetadata(
          messageId = task.messageId,
          mimeType = finalMime,
          fileSize = finalSize,
          width = finalWidth,
          height = finalHeight,
          duration = finalDuration,
        )
      }

      StageResult.Success
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.w(e, "Failed to review attachment metadata for ${task.messageId}")
      StageResult.Failure(
        stage = AttachmentProcessingStage.ReviewMetadata,
        retryable = true,
        cause = e,
      )
    }
  }

  private fun isMissingOrGenericMime(mimeType: String?): Boolean {
    if (mimeType.isNullOrBlank()) return true
    return mimeType.equals("application/octet-stream", ignoreCase = true) || mimeType.endsWith("/*")
  }

  private fun selectBetterMimeType(current: String?, probed: String?): String? {
    if (probed.isNullOrBlank()) return current
    if (isMissingOrGenericMime(probed) && !current.isNullOrBlank()) return current
    return probed
  }
}