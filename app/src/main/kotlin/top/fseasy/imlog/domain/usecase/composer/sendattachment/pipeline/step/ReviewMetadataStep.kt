package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.requireInternalCachePath
import kotlin.time.Duration

class ReviewMetadataStep(
    private val storageRepository: StorageRepository,
    private val metadataInspector: FileMetadataInspector,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override val stage: AttachmentProcessingStage = AttachmentProcessingStage.ReviewMetadata

  override suspend fun execute(task: AttachmentProcessingTask) {
    val cachePath = task.requireInternalCachePath()
    val current = task.fileMetadata

    val needsSize = current.fileSize == null || current.fileSize <= 0L
    val needsMime = isMissingOrGenericMime(current.mimeType)
    val needsDim =
        task.messageType is MessageType.WithDimension &&
            (current.width == null ||
                current.width <= 0 ||
                current.height == null ||
                current.height <= 0)
    val needsDuration =
        task.messageType is MessageType.Playable &&
            (current.duration == null || current.duration <= Duration.ZERO)

    if (!needsSize && !needsMime && !needsDim && !needsDuration) return

    val finalSize =
        if (needsSize) {
          storageRepository.fileSizeOrNull(cachePath)?.takeIf { it > 0L } ?: current.fileSize
        } else {
          current.fileSize
        }

    val finalMime =
        if (needsMime) {
          metadataInspector.readMimetypeOrNull(cachePath)?.takeUnless(::isMissingOrGenericMime)
              ?: current.mimeType
        } else {
          current.mimeType
        }

    var finalWidth = current.width
    var finalHeight = current.height
    var finalDuration = current.duration

    when (task.messageType) {
      MessageType.Image -> {
        if (needsDim) {
          metadataInspector
              .readImageDimensionOrNull(cachePath)
              ?.takeIf { it.width > 0 && it.height > 0 }
              ?.let {
                finalWidth = it.width
                finalHeight = it.height
              }
        }
      }

      MessageType.Video -> {
        if (needsDim || needsDuration) {
          metadataInspector.readVideoStreamInfoOrNull(cachePath)?.let { info ->
            if (needsDim && info.width > 0 && info.height > 0) {
              finalWidth = info.width
              finalHeight = info.height
            }
            if (needsDuration && info.duration > Duration.ZERO) {
              finalDuration = info.duration
            }
          }
        }
      }

      MessageType.Audio,
      MessageType.Voice -> {
        if (needsDuration) {
          metadataInspector
              .probeMediaDurationOrNull(cachePath)
              ?.takeIf { it > Duration.ZERO }
              ?.let { finalDuration = it }
        }
      }

      MessageType.GenericFile -> Unit
    }

    val hasChanges =
        finalSize != current.fileSize ||
            finalMime != current.mimeType ||
            finalWidth != current.width ||
            finalHeight != current.height ||
            finalDuration != current.duration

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
  }

  private fun isMissingOrGenericMime(mimeType: String?): Boolean {
    return mimeType.isNullOrBlank() ||
        mimeType.equals("application/octet-stream", ignoreCase = true) ||
        mimeType.endsWith("/*")
  }
}
