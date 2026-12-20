package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.storage.FileLeaseManager
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.withProvisionalFiles
import top.fseasy.imlog.domain.service.AudioRemuxService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.PermanentStepException
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.requireInternalCachePath
import top.fseasy.imlog.domain.util.FilenameUtil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MIME_TYPE_AUDIO_MP4 = "audio/mp4"
private val MIN_REMUX_DURATION = 10.seconds
private val MAX_ALLOWED_TRUNCATION_GAP = 1.5.seconds
private const val MIN_VALID_DURATION_RATIO = 0.85

class RemuxAdtsVoiceToM4aStep(
    private val audioRemuxService: AudioRemuxService,
    private val storageRepository: StorageRepository,
    private val attachmentPathPolicy: AttachmentPathPolicy,
    private val messageRepository: MessageRepository,
    private val globalLeaseManager: FileLeaseManager,
) : AttachmentProcessingStep {

  override val stage: AttachmentProcessingStage = AttachmentProcessingStage.RemuxAudio

  override suspend fun execute(task: AttachmentProcessingTask) {
    val currentCachePath = task.requireInternalCachePath()
    val currentDisplayName =
        task.fileMetadata.displayName
            ?: throw PermanentStepException("Remux while voice file name displayName is null")
    val currentMimeType = task.fileMetadata.mimeType
    val expectedDuration = task.fileMetadata.duration

    // 1. 幂等跳过
    if (
        currentMimeType == MIME_TYPE_AUDIO_MP4 &&
            currentDisplayName.endsWith(".m4a", ignoreCase = true)
    ) {
      return
    }

    // 2. 短录音跳过
    if (expectedDuration != null && expectedDuration < MIN_REMUX_DURATION) {
      return
    }

    // 3. 确认源文件存在且非空
    val srcSize = storageRepository.fileSizeOrNull(currentCachePath)
    if (srcSize == null || srcSize <= 0L) {
      throw PermanentStepException("Source voice cache missing or empty: $currentCachePath")
    }

    val targetDisplayName = replaceExtensionWithM4a(currentDisplayName)

    storageRepository.withProvisionalFiles {
      val m4aCachePath =
          track(
              attachmentPathPolicy.generateInternalCachePath(
                  task.messageTimestamp,
                  targetDisplayName,
              ),
          )

      val remuxedDuration: Duration = runSuspendCatching {
        audioRemuxService.remuxAdtsToM4a(srcPath = currentCachePath, targetPath = m4aCachePath)
      }
          .getOrElse { e ->
            // Best-effort 回退：保留原 AAC 继续往下走（离开作用域时自动清理 m4aCachePath）
            KermitLoggers.usecase.w(e) {
              "Remux ADTS to M4A failed for ${task.messageId}, fallback to raw AAC"
            }
            return@withProvisionalFiles
          }

      // 4. 防静默截断检查
      if (isSignificantlyTruncated(expected = expectedDuration, actual = remuxedDuration)) {
        KermitLoggers.usecase.w {
          "Remuxed M4A truncated ($remuxedDuration vs expected $expectedDuration) for ${task.messageId}, fallback to raw AAC"
        }
        return@withProvisionalFiles
      }

      val isDbUpdated =
          commitWithDb(m4aCachePath) {
            messageRepository.updateVoiceRemuxedMetadataAndCachePath(
                messageId = task.messageId,
                newCachePath = m4aCachePath,
                newMimeType = MIME_TYPE_AUDIO_MP4,
                newDisplayName = targetDisplayName,
            )
          }

      if (!isDbUpdated) {
        throw PermanentStepException(
            "Update remuxed metadata affected 0 rows for ${task.messageId}",
        )
      }

      withContext(NonCancellable) {
        globalLeaseManager.requestDelete(currentCachePath)
      }
    }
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
