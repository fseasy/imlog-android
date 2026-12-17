package top.fseasy.imlog.di.usecase

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.di.ApplicationIoScope
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase
import top.fseasy.imlog.domain.usecase.user.UpdateUserAvatarUseCase

@Module
@InstallIn(SingletonComponent::class)
object UserUseCaseModule {

  @Provides
  fun provideUpdateUserAvatarUseCase(
      avatarStorageUseCase: AvatarStorageUseCase,
      userRepository: UserRepository,
      @ApplicationIoScope appIoScope: CoroutineScope,
  ) =
      UpdateUserAvatarUseCase(
          avatarStorageUseCase = avatarStorageUseCase,
          userRepository = userRepository,
          applicationIoScope = appIoScope,
      )
}
