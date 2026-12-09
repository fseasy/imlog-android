package top.fseasy.imlog.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import top.fseasy.imlog.domain.port.LocalizedTimeFormatter
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.InitializeSharedStorageRootUseCase
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.usecase.pathpolicy.VoiceDraftPathPolicy

/** Build Singleton usecase for data/ui layer injection */
@Module
@InstallIn(SingletonComponent::class)
class UseCaseModule {
  @Provides
  @Singleton
  fun provideStoragePathPolicy(resourceProvider: ResourceProvider): StoragePathPolicy =
      StoragePathPolicy(
          resourceProvider = resourceProvider,
      )

  @Provides
  @Singleton
  fun provideAttachmentPathPolicy(pathPolicy: StoragePathPolicy): AttachmentPathPolicy =
      AttachmentPathPolicy(
          storagePathPolicy = pathPolicy,
      )

  @Provides
  @Singleton
  fun provideVoiceDraftPathPolicy(
      attachmentPathPolicy: AttachmentPathPolicy,
      storagePathPolicy: StoragePathPolicy,
  ): VoiceDraftPathPolicy =
      VoiceDraftPathPolicy(
          attachmentPathPolicy = attachmentPathPolicy,
          storagePathPolicy = storagePathPolicy,
      )

  @Provides
  fun provideInitializeSharedStorageRootUsecase(
      resourceProvider: ResourceProvider,
      pathPolicy: StoragePathPolicy,
      storageRepository: StorageRepository,
      localizedTimeFormatter: LocalizedTimeFormatter,
  ): InitializeSharedStorageRootUseCase {
    return InitializeSharedStorageRootUseCase(
        resourceProvider = resourceProvider,
        storagePathPolicy = pathPolicy,
        storageRepository = storageRepository,
        localizedTimeFormatter = localizedTimeFormatter,
    )
  }
}
