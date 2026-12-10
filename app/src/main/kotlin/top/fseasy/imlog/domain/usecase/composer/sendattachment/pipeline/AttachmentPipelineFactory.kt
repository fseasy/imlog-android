package top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline

import javax.inject.Inject
import javax.inject.Provider
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.CleanupTaskStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.CopyToSharedStorageStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.GenerateThumbnailStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.RemuxVoiceAudioStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.ReviewMetadataStep

class AttachmentPipelineFactory
@Inject
constructor(
    private val reviewMetadataStep: Provider<ReviewMetadataStep>,
    private val remuxVoiceAudioStep: Provider<RemuxVoiceAudioStep>,
    private val generateThumbnailStep: Provider<GenerateThumbnailStep>,
    private val copyToSharedStorageStep: Provider<CopyToSharedStorageStep>,
    private val cleanupTaskStep: Provider<CleanupTaskStep>,
) {

  fun createSteps(type: MessageType.Attachment): List<AttachmentProcessingStep> =
      when (type) {
        MessageType.Image,
        MessageType.Video ->
            listOf(
                reviewMetadataStep.get(),
                generateThumbnailStep.get(),
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )

        MessageType.Voice ->
            listOf(
                remuxVoiceAudioStep.get(),
                reviewMetadataStep.get(), // fill the size.
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )

        MessageType.Audio,
        MessageType.GenericFile ->
            listOf(
                reviewMetadataStep.get(),
                copyToSharedStorageStep.get(),
                cleanupTaskStep.get(),
            )
      }
}
