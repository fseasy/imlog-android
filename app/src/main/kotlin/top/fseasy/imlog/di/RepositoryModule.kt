package top.fseasy.imlog.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.repository.AppStateRepositoryImpl
import top.fseasy.imlog.data.commonmain.repository.MessageRepositoryImpl
import top.fseasy.imlog.data.commonmain.repository.TopicRepositoryImpl
import top.fseasy.imlog.data.commonmain.repository.UserRepositoryImpl
import top.fseasy.imlog.data.repository.ResourceProviderImpl
import top.fseasy.imlog.data.repository.StorageRepositoryImpl
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.ResourceProvider
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.usecase.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.sqldelight.SqlDelightDb

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

  /** TopicRepository is in commonMain */
  @Provides
  @Singleton
  fun provideTopicRepository(
      database: SqlDelightDb,
      voiceDraftPathPolicy: VoiceDraftPathPolicy,
      dbRunner: SqlDelightRunner,
  ): TopicRepository {
    return TopicRepositoryImpl(
        database = database,
        voiceDraftPathPolicy = voiceDraftPathPolicy,
        dbRunner = dbRunner,
    )
  }

  /** [AppStateRepository] is in commonMain */
  @Provides
  @Singleton
  fun provideAppStateRepository(
      database: SqlDelightDb,
      dbRunner: SqlDelightRunner,
  ): AppStateRepository {
    return AppStateRepositoryImpl(
        database = database,
        dbRunner = dbRunner,
    )
  }

  /** [UserRepository] is in commonMain */
  @Provides
  @Singleton
  fun provideUserRepository(
      database: SqlDelightDb,
      appStateRepository: AppStateRepository,
      dbRunner: SqlDelightRunner,
      @ApplicationIoScope applicationIoScope: CoroutineScope,
  ): UserRepository {
    return UserRepositoryImpl(
        database = database,
        appStateRepository = appStateRepository,
        dbRunner = dbRunner,
        applicationIoScope = applicationIoScope,
    )
  }

  /** [MessageRepository] is in commonMain */
  @Provides
  @Singleton
  fun provideMessageRepository(
      database: SqlDelightDb,
      attachmentPathPolicy: AttachmentPathPolicy,
      dbRunner: SqlDelightRunner,
  ): MessageRepository {
    return MessageRepositoryImpl(
        database = database,
        dbRunner = dbRunner,
        attachmentPathPolicy = attachmentPathPolicy,
    )
  }

  @Binds
  abstract fun bindStorageRepository(
      storageRepositoryImpl: StorageRepositoryImpl,
  ): StorageRepository

  @Binds
  abstract fun bindResourceProvider(
      resourceProviderImpl: ResourceProviderImpl,
  ): ResourceProvider
}
