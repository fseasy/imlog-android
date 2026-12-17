package top.fseasy.imlog.di.usecase

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.port.LocalizedTimeFormatter
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.domain.repository.DbRunner
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.appinit.InitializeSharedStorageRootUseCase
import top.fseasy.imlog.domain.usecase.appinit.SignInUpUseCase
import top.fseasy.imlog.domain.usecase.appinit.WelcomeUseCase

@Module
@InstallIn(SingletonComponent::class)
object AppInitUseCaseModule {
  /** one time usage. No singleton */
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

  @Provides
  fun provideSignInUpUseCase(
      resourceProvider: ResourceProvider,
      userRepository: UserRepository,
      appStateRepository: AppStateRepository,
  ): SignInUpUseCase =
      SignInUpUseCase(
          resourceProvider = resourceProvider,
          userRepository = userRepository,
          appStateRepository = appStateRepository,
      )

  @Provides
  fun provideWelcomeUseCase(
      resourceProvider: ResourceProvider,
      userRepository: UserRepository,
      topicRepository: TopicRepository,
      dbRunner: DbRunner,
  ) =
      WelcomeUseCase(
          resourceProvider = resourceProvider,
          topicRepository = topicRepository,
          userRepository = userRepository,
          dbRunner = dbRunner,
      )
}
