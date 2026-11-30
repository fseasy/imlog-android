package top.fseasy.imlog.domain.usecase.composer.sendattachment

import top.fseasy.imlog.domain.model.message.GenericFileMessageProcessingErrorStage
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CopyStageFailureType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CleanupStageFailureType
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.GenerateThumbnailStageFailureType
import javax.inject.Inject

class SendGenericFileMessageUseCase
@Inject
constructor(
  dependencies: SendAttachmentDependencies,
) : SendAttachmentUseCaseBase(dependencies) {

  override val messageTypeFromSendAction: MessageType.GenericFile
    get() = MessageType.GenericFile

  override val failureTypeMapper: ProcessingFailureTypeMapper
    get() = genericFileProcessingFailureTypeMapper
}

internal val genericFileProcessingFailureTypeMapper =
    ProcessingFailureTypeMapper(
        mapCacheCopyFailure = { copyFailureType ->
          when (copyFailureType) {
            CopyStageFailureType.CopyFile ->
                GenericFileMessageProcessingErrorStage.CopySrcToInternalCache
            CopyStageFailureType.SaveFilenameToDb ->
                GenericFileMessageProcessingErrorStage.SetInternalFilenameToDb
            CopyStageFailureType.UpdateDbIllegalState ->
                GenericFileMessageProcessingErrorStage.IllegalState
          }
        },
        mapSharedStorageCopyFailure = { copyFailureType ->
          when (copyFailureType) {
            CopyStageFailureType.CopyFile ->
                GenericFileMessageProcessingErrorStage.CopyToSharedStorage
            CopyStageFailureType.SaveFilenameToDb ->
                GenericFileMessageProcessingErrorStage.SetRawFilenameToDb
            CopyStageFailureType.UpdateDbIllegalState ->
                GenericFileMessageProcessingErrorStage.IllegalState
          }
        },
        mapThumbnailFailure = { thumbnailFailureType ->
          when (thumbnailFailureType) {
            GenerateThumbnailStageFailureType.Generate ->
                GenericFileMessageProcessingErrorStage.GenerateThumbnail
            GenerateThumbnailStageFailureType.SaveFile ->
                GenericFileMessageProcessingErrorStage.SaveThumbnailFile
            GenerateThumbnailStageFailureType.SetFilenameToDb ->
                GenericFileMessageProcessingErrorStage.SetThumbnailFilenameToDb
            GenerateThumbnailStageFailureType.UpdateDbIllegalState ->
                GenericFileMessageProcessingErrorStage.IllegalState
          }
        },
        mapFinishTaskFailure = { finishFailureType ->
          when (finishFailureType) {
            CleanupStageFailureType.DeleteCacheFile ->
                GenericFileMessageProcessingErrorStage.DeleteInternalFileCache
            CleanupStageFailureType.DeleteTaskStateFromDb ->
                GenericFileMessageProcessingErrorStage.DeleteTaskStateFromDb
          }
        },
    )
