package top.fseasy.imlog.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.domain.port.FileMetadataInspector
import top.fseasy.imlog.domain.port.LocalizedTimeFormatter
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.InitializeSharedStorageRootUseCase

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
      storagePathPolicy: StoragePathPolicy,
  ): VoiceDraftPathPolicy =
      VoiceDraftPathPolicy(
          storagePathPolicy = storagePathPolicy,
      )

  @Provides
  fun provideInitializeSharedStorageRootUsecase(
      resourceProvider: ResourceProvider,
      pathPolicy: StoragePathPolicy,
      storageRepository: StorageRepository,
      localizedTimeFormatter: LocalizedTimeFormatter,
      metadataInspector: FileMetadataInspector,
  ): InitializeSharedStorageRootUseCase {
    return InitializeSharedStorageRootUseCase(
        resourceProvider = resourceProvider,
        storagePathPolicy = pathPolicy,
        storageRepository = storageRepository,
        localizedTimeFormatter = localizedTimeFormatter,
        metadataInspector = metadataInspector,
    )
  }
}
