package top.fseasy.imlog.di.usecase

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.avatar.ReplaceAvatarUseCase
import top.fseasy.imlog.domain.usecase.user.UpdateUserAvatarUseCase

@Module
@InstallIn(SingletonComponent::class)
object UserUseCaseModule {

  @Provides
  fun provideUpdateUserAvatarUseCase(
      replaceAvatar: ReplaceAvatarUseCase,
      repository: UserRepository,
  ) = UpdateUserAvatarUseCase(repository, replaceAvatar)
}
