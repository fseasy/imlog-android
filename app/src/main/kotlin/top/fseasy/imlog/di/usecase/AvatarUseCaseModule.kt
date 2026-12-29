package top.fseasy.imlog.di.usecase

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase
import top.fseasy.imlog.domain.usecase.avatar.ReplaceAvatarUseCase

@Module
@InstallIn(SingletonComponent::class)
object AvatarUseCaseModule {
  @Provides
  fun provideAvatarStorageUseCase(
      storagePathPolicy: StoragePathPolicy,
      storageRepository: StorageRepository,
  ) =
      AvatarStorageUseCase(
          storagePathPolicy = storagePathPolicy,
          storageRepository = storageRepository,
      )

  @Provides
  fun provideReplaceAvatarUseCase(avatars: AvatarStorageUseCase, storage: StorageRepository) =
      ReplaceAvatarUseCase(avatars, storage)
}
