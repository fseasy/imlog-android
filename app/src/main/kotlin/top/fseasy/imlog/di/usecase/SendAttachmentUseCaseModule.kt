package top.fseasy.imlog.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.data.commonmain.storage.FileLeaseManager
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.port.BackgroundTaskRunner
import top.fseasy.imlog.domain.port.DbRunner
import top.fseasy.imlog.domain.port.audio.AudioWaveformExtractor
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.service.AudioRemuxService
import top.fseasy.imlog.domain.service.ThumbnailService
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ProcessAttachmentUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendPickedAttachmentsUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendVoiceMessageUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.ScheduleBackgroundTaskUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.StagePickedFileToCacheUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.AttachmentPipelineFactory
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.CleanupTaskStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.CopyToSharedStorageStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.ExtractWaveformStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.GenerateThumbnailStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.RemuxAdtsVoiceToM4aStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.pipeline.step.ReviewMetadataStep
import top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate.MarkAttachmentTaskFailedUseCase

/** Build usecase for data/ui layer injection */
@Module
@InstallIn(SingletonComponent::class)
object SendAttachmentUseCaseModule {
  @Provides
  fun provideReviewMetadataStep(
      storageRepository: StorageRepository,
      metadataInspector: FileMetadataInspector,
      messageRepository: MessageRepository,
  ): ReviewMetadataStep =
      ReviewMetadataStep(
          storageRepository = storageRepository,
          metadataInspector = metadataInspector,
          messageRepository = messageRepository,
      )

  @Provides
  fun provideRemuxAdtsVoiceToM4aStep(
      audioRemuxService: AudioRemuxService,
      storageRepository: StorageRepository,
      attachmentPathPolicy: AttachmentPathPolicy,
      messageRepository: MessageRepository,
      leaseManager: FileLeaseManager,
  ): RemuxAdtsVoiceToM4aStep =
      RemuxAdtsVoiceToM4aStep(
          audioRemuxService = audioRemuxService,
          storageRepository = storageRepository,
          attachmentPathPolicy = attachmentPathPolicy,
          messageRepository = messageRepository,
          globalLeaseManager = leaseManager,
      )

  @Provides
  fun provideGenerateThumbnailStep(
      thumbnailService: ThumbnailService,
      storageRepository: StorageRepository,
      attachmentPathPolicy: AttachmentPathPolicy,
      messageRepository: MessageRepository,
  ): GenerateThumbnailStep =
      GenerateThumbnailStep(
          thumbnailService = thumbnailService,
          storageRepository = storageRepository,
          attachmentPathPolicy = attachmentPathPolicy,
          messageRepository = messageRepository,
      )

  @Provides
  fun provideExtractWaveformStep(
      audioWaveformExtractor: AudioWaveformExtractor,
      messageRepository: MessageRepository,
  ): ExtractWaveformStep =
      ExtractWaveformStep(
          audioWaveformExtractor = audioWaveformExtractor,
          messageRepository = messageRepository,
      )

  @Provides
  fun provideCopyToSharedStorageStep(
      attachmentPathPolicy: AttachmentPathPolicy,
      storageRepository: StorageRepository,
      messageRepository: MessageRepository,
  ): CopyToSharedStorageStep =
      CopyToSharedStorageStep(
          attachmentPathPolicy = attachmentPathPolicy,
          storageRepository = storageRepository,
          messageRepository = messageRepository,
      )

  @Provides
  fun provideCleanupTaskStep(
      messageRepository: MessageRepository,
      leaseManager: FileLeaseManager,
  ): CleanupTaskStep =
      CleanupTaskStep(
          messageRepository = messageRepository,
          globalLeaseManager = leaseManager,
      )

  @Provides
  @Singleton // Factory 可以是单例；但上面的 Step 没加 @Singleton，所以每次 .get() 仍会创建新 Step 实例
  fun provideAttachmentPipelineFactory(
      reviewMetadataStep: Provider<ReviewMetadataStep>,
      remuxAdtsVoiceToM4aStep: Provider<RemuxAdtsVoiceToM4aStep>,
      extractWaveformStep: Provider<ExtractWaveformStep>,
      generateThumbnailStep: Provider<GenerateThumbnailStep>,
      copyToSharedStorageStep: Provider<CopyToSharedStorageStep>,
      cleanupTaskStep: Provider<CleanupTaskStep>,
  ): AttachmentPipelineFactory {
    return AttachmentPipelineFactory(
        reviewMetadataStep = reviewMetadataStep,
        remuxAdtsVoiceToM4aStep = remuxAdtsVoiceToM4aStep,
        generateThumbnailStep = generateThumbnailStep,
        extractWaveformStep = extractWaveformStep,
        copyToSharedStorageStep = copyToSharedStorageStep,
        cleanupTaskStep = cleanupTaskStep,
    )
  }

  @Provides
  fun provideMarkAttachmentTaskFailedUseCase(
      messageRepository: MessageRepository,
  ): MarkAttachmentTaskFailedUseCase =
      MarkAttachmentTaskFailedUseCase(
          messageRepository = messageRepository,
      )

  @Provides
  fun provideProcessAttachmentUseCase(
      messageRepository: MessageRepository,
      pipelineFactory: AttachmentPipelineFactory,
      markAttachmentUseCase: MarkAttachmentTaskFailedUseCase,
  ): ProcessAttachmentUseCase {
    return ProcessAttachmentUseCase(
        messageRepository = messageRepository,
        pipelineFactory = pipelineFactory,
        markAttachmentTaskFailedUseCase = markAttachmentUseCase,
    )
  }

  @Provides
  fun provideInitializeAttachmentMessagesUseCase(
      messageRepository: MessageRepository,
      topicRepository: TopicRepository,
      dbRunner: DbRunner,
  ) =
      InitializeAttachmentMessagesUseCase(
          messageRepository = messageRepository,
          topicRepository = topicRepository,
          dbRunner = dbRunner,
      )

  @Provides
  fun provideStagePickedFileToCacheUseCase(
      attachmentPathPolicy: AttachmentPathPolicy,
      storageRepository: StorageRepository,
      messageRepository: MessageRepository,
  ) =
      StagePickedFileToCacheUseCase(
          attachmentPathPolicy = attachmentPathPolicy,
          storageRepository = storageRepository,
          messageRepository = messageRepository,
      )

  @Provides
  fun provideScheduleBackgroundTaskUseCase(
      backgroundTaskRunner: BackgroundTaskRunner,
      markAttachmentFailedUseCase: MarkAttachmentTaskFailedUseCase,
  ) =
      ScheduleBackgroundTaskUseCase(
          backgroundTaskRunner = backgroundTaskRunner,
          markAttachmentTaskFailedUseCase = markAttachmentFailedUseCase,
      )

  @Provides
  fun provideSendPickedAttachmentUseCase(
      metadataInspector: FileMetadataInspector,
      initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
      stagePickedFileToCacheUseCase: StagePickedFileToCacheUseCase,
      markAttachmentFailedUseCase: MarkAttachmentTaskFailedUseCase,
      scheduleBackgroundTaskUseCase: ScheduleBackgroundTaskUseCase,
      @ApplicationDefaultScope applicationScope: CoroutineScope,
  ): SendPickedAttachmentsUseCase =
      SendPickedAttachmentsUseCase(
          metadataInspector = metadataInspector,
          initializeAttachmentMessagesUseCase = initializeAttachmentMessagesUseCase,
          stagePickedFileToCacheUseCase = stagePickedFileToCacheUseCase,
          scheduleBackgroundTaskUseCase = scheduleBackgroundTaskUseCase,
          markAttachmentTaskFailedUseCase = markAttachmentFailedUseCase,
          applicationScope = applicationScope,
      )

  @Provides
  fun provideSendVoiceMessageUseCase(
      initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
      scheduleBackgroundTaskUseCase: ScheduleBackgroundTaskUseCase,
  ) =
      SendVoiceMessageUseCase(
          initializeAttachmentMessagesUseCase = initializeAttachmentMessagesUseCase,
          scheduleBackgroundTaskUseCase = scheduleBackgroundTaskUseCase,
      )
}
