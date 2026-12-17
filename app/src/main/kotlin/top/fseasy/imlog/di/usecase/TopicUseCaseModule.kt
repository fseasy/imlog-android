package top.fseasy.imlog.di.usecase

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.di.ApplicationIoScope
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase
import top.fseasy.imlog.domain.usecase.topic.CreateTopicUseCase
import top.fseasy.imlog.domain.usecase.topic.DeleteTopicUseCase
import top.fseasy.imlog.domain.usecase.topic.UpdateTopicAvatarUseCase

@Module
@InstallIn(SingletonComponent::class)
object TopicUseCaseModule {
  @Provides
  fun provideCreateTopicUseCase(
      avatarStorageUseCase: AvatarStorageUseCase,
      topicRepository: TopicRepository,
      @ApplicationIoScope appIoScope: CoroutineScope,
  ) =
      CreateTopicUseCase(
          avatarStorageUseCase = avatarStorageUseCase,
          topicRepository = topicRepository,
          applicationIoScope = appIoScope,
      )

  @Provides
  fun provideDeleteTopicUseCase(
      avatarStorageUseCase: AvatarStorageUseCase,
      topicRepository: TopicRepository,
      @ApplicationIoScope appIoScope: CoroutineScope,
  ) =
      DeleteTopicUseCase(
          topicRepository = topicRepository,
          avatarStorageUseCase = avatarStorageUseCase,
          applicationIoScope = appIoScope,
      )

  @Provides
  fun provideUpdateTopicAvatarUseCase(
      avatarStorageUseCase: AvatarStorageUseCase,
      topicRepository: TopicRepository,
      @ApplicationIoScope appIoScope: CoroutineScope,
  ) =
      UpdateTopicAvatarUseCase(
          topicRepository = topicRepository,
          avatarStorageUseCase = avatarStorageUseCase,
          applicationIoScope = appIoScope,
      )
}
