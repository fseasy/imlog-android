package top.fseasy.imlog.di

import android.content.Context
import coil3.ImageLoader
import coil3.request.crossfade
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.data.commonmain.storage.DefaultLeasedAttachmentFileResolver
import top.fseasy.imlog.data.commonmain.storage.FileLeaseManager
import top.fseasy.imlog.data.commonmain.storage.StagingFileOperator
import top.fseasy.imlog.data.commonmain.player.DefaultMediaPlaybackControllerFactory
import top.fseasy.imlog.data.commonmain.player.PlayerStateHolderFactory
import top.fseasy.imlog.data.storage.AndroidMediaUriResolver
import top.fseasy.imlog.data.media.player.ExoPlayerStateHolder
import top.fseasy.imlog.data.media.recorder.AndroidAudioRecorder
import top.fseasy.imlog.data.media.recorder.AndroidRecordingGuardian
import top.fseasy.imlog.data.storage.StorageRepositoryImpl
import top.fseasy.imlog.domain.port.storage.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.domain.port.audio.VoiceRecordingCoordinator
import top.fseasy.imlog.domain.port.player.MediaPlaybackController
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.DeleteFileResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.ui.commonmain.CoilImageMessageIdSourceFetcher
import top.fseasy.imlog.ui.commonmain.CoilImagePathSourceFetcher

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaBindModule {
  @Binds
  abstract fun bindMediaUriResolver(
      impl: AndroidMediaUriResolver, // It's already singleton
  ): MediaUriResolver
}

@Module
@InstallIn(SingletonComponent::class)
class MediaProviderModule {

  @Provides
  @Singleton
  fun provideVoiceRecordingCoordinator(
      @ApplicationContext context: Context,
      @ApplicationDefaultScope scope: CoroutineScope,
  ): VoiceRecordingCoordinator {
    return VoiceRecordingCoordinator(
        recorder = AndroidAudioRecorder(context, scope),
        guardian =
            AndroidRecordingGuardian(
                context = context,
            ),
    )
  }

  @Provides
  @Singleton
  fun provideMediaFileLeaseManager(
      androidStorage: StorageRepositoryImpl,
  ): FileLeaseManager {
    // 局部 object 实现 StagingFileOperator
    val fileOperator =
        object : StagingFileOperator {
          override suspend fun exists(path: AppManagedPathModel): Boolean {
            return androidStorage.fileExists(path)
          }

          override suspend fun delete(path: AppManagedPathModel): Boolean {
            return androidStorage.deleteFile(path) is DeleteFileResult.Success
          }
        }

    return FileLeaseManager(
        fileOperator = fileOperator,
    )
  }

  @Provides
  @Singleton
  fun provideExoPlayerStateHolderFactory(
      @ApplicationContext context: Context,
  ): PlayerStateHolderFactory {
    val factory = PlayerStateHolderFactory { scope, onPlayingStopped ->
      ExoPlayerStateHolder(
          context = context,
          scope = scope,
          onPlayingStopped = onPlayingStopped,
      )
    }
    return factory
  }

  /** 全局共享一个 lease attachment file resolver */
  @Provides
  @Singleton
  fun provideLeasedAttachmentFileResolver(
    leaseManager: FileLeaseManager,
    @ApplicationDefaultScope appScope: CoroutineScope,
  ): LeasedAttachmentFileResolver {
    return DefaultLeasedAttachmentFileResolver(
        leaseManager = leaseManager,
        appScope = appScope,
    )
  }

  @Provides
  @Singleton
  fun provideMediaPlaybackControllerFactory(
      leasedAttachmentFileResolver: LeasedAttachmentFileResolver,
      messageRepository: MessageRepository,
      mediaUriResolver: MediaUriResolver,
      holderFactory: PlayerStateHolderFactory,
  ): MediaPlaybackController.Factory =
      DefaultMediaPlaybackControllerFactory(
          leasedAttachmentResolver = leasedAttachmentFileResolver,
          mediaUriResolver = mediaUriResolver,
          messageRepository = messageRepository,
          holderFactory = holderFactory,
      )

  /** 在 Android application 里也会将其赋值给 SingletonImageLoader */
  @Provides
  @Singleton
  fun provideImageLoader(
      @ApplicationContext context: Context,
      mediaUriResolver: MediaUriResolver,
      leasedAttachmentFileResolver: LeasedAttachmentFileResolver,
      messageRepository: MessageRepository,
  ): ImageLoader =
      ImageLoader.Builder(context)
          .crossfade(true)
          .components {
            add(CoilImagePathSourceFetcher.Factory(mediaUriResolver))
            add(
                CoilImageMessageIdSourceFetcher.Factory(
                    uriResolver = mediaUriResolver,
                    leasedFileResolver = leasedAttachmentFileResolver,
                    messageRepository = messageRepository,
                ),
            )
          }
          .build()
}
