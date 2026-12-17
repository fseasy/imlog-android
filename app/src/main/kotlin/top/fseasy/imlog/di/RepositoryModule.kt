package top.fseasy.imlog.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.repository.AppStateRepositoryImpl
import top.fseasy.imlog.data.commonmain.repository.MessageRepositoryImpl
import top.fseasy.imlog.data.commonmain.repository.TopicRepositoryImpl
import top.fseasy.imlog.data.commonmain.repository.UserRepositoryImpl
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.sqldelight.SqlDelightDb
import javax.inject.Singleton

// 一个模块不能既包含 Provides, 又是 abstract 的 @Binds, 这里正好按位置拆开
@Module
@InstallIn(SingletonComponent::class)
object CommonMainRepositoryModule {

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
}
