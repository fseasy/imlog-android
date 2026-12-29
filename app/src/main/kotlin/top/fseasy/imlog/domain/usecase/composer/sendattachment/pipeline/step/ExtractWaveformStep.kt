package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step

import kotlin.time.Duration
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.AttachmentProcessingTask
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.port.audio.AudioWaveformExtractor
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.PermanentStepException
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentProcessingStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.requireInternalCachePath

class ExtractWaveformStep(
    private val audioWaveformExtractor: AudioWaveformExtractor,
    private val messageRepository: MessageRepository,
) : AttachmentProcessingStep {

  override val stage: AttachmentProcessingStage = AttachmentProcessingStage.ExtractWaveform

  override suspend fun execute(task: AttachmentProcessingTask) {
    // it supports Audio/Video/Voice, but voice should already have the waveform
    if (task.messageType !is MessageType.Playable) return
    if (task.waveform != null) return

    val cachePath = task.requireInternalCachePath()
    val knownDuration = task.fileMetadata.duration?.takeIf { it > Duration.ZERO }

    // extractOrNull 自身为 best-effort（仅透传 CancellationException，其余异常/无音轨返回 null）
    val result =
        audioWaveformExtractor.extractOrNull(
            path = cachePath,
            knownDuration = knownDuration,
        )
    if (result == null) {
      KermitLoggers.usecase.d {
        "No waveform extracted for ${task.messageId} (type=${task.messageType}), skip"
      }
      return
    }

    // REVIEW-IGNORE(R33): 音频时长由 ReviewMetadataStep 补全。已有波形时会跳过本步骤，
    // 因此这里只保存波形，即使时长缺失也不从解码结果回填。
    val isSetSuccess =
        messageRepository.setWaveform(messageId = task.messageId, waveform = result.waveform)
    if (!isSetSuccess) {
      throw PermanentStepException("Set waveform affected 0 rows for ${task.messageId}")
    }
  }
}
