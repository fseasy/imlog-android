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
import top.fseasy.imlog.data.media.recorder.AndroidRecordingGuardian
import top.fseasy.imlog.data.media.recorder.AndroidAudioRecorder
import top.fseasy.imlog.data.commonmain.media.DefaultLeasedAttachmentFileResolver
import top.fseasy.imlog.data.commonmain.media.MediaFileLeaseManager
import top.fseasy.imlog.data.commonmain.media.StagingFileOperator
import top.fseasy.imlog.data.commonmain.media.player.DefaultMediaPlaybackControllerFactory
import top.fseasy.imlog.data.commonmain.media.player.PlayerStateHolderFactory
import top.fseasy.imlog.data.media.AndroidMediaUriResolver
import top.fseasy.imlog.data.media.player.ExoPlayerStateHolder
import top.fseasy.imlog.data.repository.StorageRepositoryImpl
import top.fseasy.imlog.domain.media.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.domain.media.audio.VoiceRecordingCoordinator
import top.fseasy.imlog.domain.media.player.MediaPlaybackController
import top.fseasy.imlog.domain.model.DeleteFileResult
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.ui.commonmain.CoilImageMessageIdSourceFetcher
import top.fseasy.imlog.ui.commonmain.CoilImagePathSourceFetcher

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaModule {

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
  ): MediaFileLeaseManager {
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

    return MediaFileLeaseManager(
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

  @Binds
  abstract fun bindMediaUriResolver(
      impl: AndroidMediaUriResolver, // It's already singleton
  ): MediaUriResolver

  /** 全局共享一个 lease attachment file resolver */
  @Provides
  @Singleton
  fun provideLeasedAttachmentFileResolver(
      leaseManager: MediaFileLeaseManager,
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
