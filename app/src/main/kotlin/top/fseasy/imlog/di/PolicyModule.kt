package top.fseasy.imlog.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import javax.inject.Singleton

/** Build usecase for data/ui layer injection */
@Module
@InstallIn(SingletonComponent::class)
object UseCaseModule {
  @Provides @Singleton fun provideStoragePathPolicy() = StoragePathPolicy()

  @Provides
  @Singleton
  fun provideAttachmentPathPolicy(pathPolicy: StoragePathPolicy): AttachmentPathPolicy =
      AttachmentPathPolicy(storagePathPolicy = pathPolicy)

  @Provides
  @Singleton
  fun provideVoiceDraftPathPolicy(
      storagePathPolicy: StoragePathPolicy,
  ): VoiceDraftPathPolicy = VoiceDraftPathPolicy(storagePathPolicy = storagePathPolicy)
}
