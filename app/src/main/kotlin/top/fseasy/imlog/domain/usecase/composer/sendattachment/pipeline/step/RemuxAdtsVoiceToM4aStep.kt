package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.service.AudioRemuxService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.util.FilenameUtil

private const val MIME_TYPE_AUDIO_MP4 = "audio/mp4"
private val MIN_REMUX_DURATION = 10.seconds
private val MAX_ALLOWED_TRUNCATION_GAP = 1.5.seconds
private const val MIN_VALID_DURATION_RATIO = 0.85

class RemuxAdtsVoiceToM4aStep(
    private val audioRemuxService: AudioRemuxService,
    private val storageRepository: StorageRepository,
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override suspend fun execute(task: AttachmentProcessingTask): StageResult {
    val currentCachePath = task.internalCachePath ?: return missingCacheFailure()
    val currentDisplayName =
        task.fileMetadata.displayName
            ?: return StageResult.Failure(
                stage = AttachmentProcessingStage.RemuxAudio,
                retryable = false,
                cause = IllegalStateException("Remux while voice file name displayName is null"),
            )
    val currentMimeType = task.fileMetadata.mimeType
    val expectedDuration = task.fileMetadata.duration

    // 1. 幂等检查：若之前重试前已成功转完 M4A，直接跳过
    if (
        currentMimeType == MIME_TYPE_AUDIO_MP4 &&
            currentDisplayName.endsWith(".m4a", ignoreCase = true)
    ) {
      return StageResult.Success
    }

    // 2. 短录音跳过：直接沿用原 ADTS AAC（若 duration 未知则不跳过，交由下面尝试封装）
    if (expectedDuration != null && expectedDuration < MIN_REMUX_DURATION) {
      return StageResult.Success
    }

    // 3. 确认源文件确实可读（如果源文件本身没了，不能假装成功）
    val srcSize = storageRepository.fileSizeOrNull(currentCachePath)
    if (srcSize == null || srcSize <= 0L) {
      return StageResult.Failure(
          stage = AttachmentProcessingStage.RemuxAudio,
          retryable = false,
          cause = IllegalStateException("Source voice cache missing or empty: $currentCachePath"),
      )
    }

    val targetDisplayName = replaceExtensionWithM4a(currentDisplayName)
    val m4aCachePath =
        attachmentPathPolicy.generateInternalCachePath(task.messageTimestamp, targetDisplayName)

    val remuxedDuration: Duration = runSuspendCatching {
      audioRemuxService.remuxAdtsToM4a(srcPath = currentCachePath, targetPath = m4aCachePath)
    }
        .getOrElse { e ->
          // Best-effort 回退：流损坏或机型 Muxer 异常时，保留原 .aac 继续发送
          KermitLoggers.usecase.w(e) {
            "Remux ADTS to M4A failed for ${task.messageId}, fallback to raw AAC"
          }
          runSuspendCatching { storageRepository.deleteFile(m4aCachePath) }
          return StageResult.Success
        }

    // 4. 防静默截断检查：若 MediaExtractor 遇到中间坏区段提前退出，放弃截断版 M4A，保住原 AAC
    if (isSignificantlyTruncated(expected = expectedDuration, actual = remuxedDuration)) {
      KermitLoggers.usecase.w {
        "Remuxed M4A truncated ($remuxedDuration vs expected $expectedDuration) for ${task.messageId}, fallback to raw AAC"
      }
      runSuspendCatching { storageRepository.deleteFile(m4aCachePath) }
      return StageResult.Success
    }

    val isDbUpdated = runSuspendCatching {
      messageRepository.updateVoiceRemuxedMetadataAndCachePath(
          messageId = task.messageId,
          newCachePath = m4aCachePath,
          newMimeType = MIME_TYPE_AUDIO_MP4,
          newDisplayName = targetDisplayName,
      )
    }
        .getOrElse { e ->
          KermitLoggers.usecase.w(e) {
            "Failed to update remuxed metadata to DB for ${task.messageId}"
          }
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

    runSuspendCatching { storageRepository.deleteFile(currentCachePath) }
        .onFailure {
          KermitLoggers.usecase.w(it) {
            "Failed to delete old ADTS draft $currentCachePath"
          }
        }

    return StageResult.Success
  }

  private fun isSignificantlyTruncated(expected: Duration?, actual: Duration): Boolean {
    if (expected == null || expected <= MAX_ALLOWED_TRUNCATION_GAP) return false
    val diff = expected - actual
    return diff > MAX_ALLOWED_TRUNCATION_GAP && actual < expected * MIN_VALID_DURATION_RATIO
  }

  private fun replaceExtensionWithM4a(name: String): String {
    val (base, _) = FilenameUtil.splitNameAndExtension(name)
    return "$base.m4a"
  }
}
