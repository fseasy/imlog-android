package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline

import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.CleanupTaskStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.CopyToSharedStorageStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.ExtractWaveformStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.GenerateThumbnailStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.RemuxAdtsVoiceToM4aStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.ReviewMetadataStep
import javax.inject.Provider

class AttachmentPipelineFactory(
  private val reviewMetadataStep: Provider<ReviewMetadataStep>,
  private val remuxAdtsVoiceToM4aStep: Provider<RemuxAdtsVoiceToM4aStep>,
  private val generateThumbnailStep: Provider<GenerateThumbnailStep>,
  private val extractWaveformStep: Provider<ExtractWaveformStep>,
  private val copyToSharedStorageStep: Provider<CopyToSharedStorageStep>,
  private val cleanupTaskStep: Provider<CleanupTaskStep>,
) {

  fun createSteps(type: MessageType.Attachment): List<AttachmentProcessingStep> =
      when (type) {
        MessageType.Image ->
            listOf(
                reviewMetadataStep.get(),
                generateThumbnailStep.get(),
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )

        MessageType.Video ->
            listOf(
                reviewMetadataStep.get(),
                generateThumbnailStep.get(),
                extractWaveformStep.get(),
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )

        MessageType.Voice ->
            listOf(
                remuxAdtsVoiceToM4aStep.get(),
                reviewMetadataStep.get(), // fill the size.
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )

        MessageType.Audio ->
            listOf(
                reviewMetadataStep.get(),
                extractWaveformStep.get(),
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )

        MessageType.GenericFile ->
            listOf(
                reviewMetadataStep.get(),
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )
      }
}
