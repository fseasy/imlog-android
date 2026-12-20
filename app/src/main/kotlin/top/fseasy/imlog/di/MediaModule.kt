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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.data.commonmain.media.audio.AdtsDraftScanner
import top.fseasy.imlog.data.commonmain.media.player.MediaPlaybackControllerImpl
import top.fseasy.imlog.data.commonmain.media.player.PlayerStateHolderFactory
import top.fseasy.imlog.data.commonmain.storage.FileLeaseManager
import top.fseasy.imlog.data.commonmain.storage.LeasedAttachmentFileResolverImpl
import top.fseasy.imlog.data.media.audio.AdtsVoiceDraftAudioProcessor
import top.fseasy.imlog.data.media.audio.AndroidAudioWaveformExtractor
import top.fseasy.imlog.data.media.player.ExoPlayerStateHolder
import top.fseasy.imlog.data.media.recorder.AndroidAudioRecorder
import top.fseasy.imlog.data.media.recorder.AndroidRecordingGuardian
import top.fseasy.imlog.domain.port.audio.AudioWaveformExtractor
import top.fseasy.imlog.domain.port.audio.VoiceDraftAudioProcessor
import top.fseasy.imlog.domain.port.audio.VoiceRecordingCoordinator
import top.fseasy.imlog.domain.port.player.MediaPlaybackController
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver
import top.fseasy.imlog.domain.port.storage.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.port.storage.MessageAttachmentFileResolver
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.ui.commonmain.CoilFetcherOnMessageIdModel
import top.fseasy.imlog.ui.commonmain.CoilFetcherOnUniformPath
import top.fseasy.imlog.ui.commonmain.CoilKeyerOnMessageIdModel
import top.fseasy.imlog.ui.commonmain.CoilKeyerOnUniformPath
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaAudioBindModule {
  // No need to be Singleton
  @Binds
  abstract fun bindVoiceDraftAudioProcessor(
      impl: AdtsVoiceDraftAudioProcessor,
  ): VoiceDraftAudioProcessor

  // No need to be Singleton
  @Binds
  abstract fun bindAudioWaveformExtractor(
      impl: AndroidAudioWaveformExtractor,
  ): AudioWaveformExtractor
}

@Module
@InstallIn(SingletonComponent::class)
object MediaProviderModule {

  /** only one class depends on this, no need to be Singleton */
  @Provides
  fun provideAdtsDraftScanner(
      fileSystem: okio.FileSystem,
      @GeneralIoDispatcher ioDispatcher: CoroutineDispatcher,
  ): AdtsDraftScanner {
    return AdtsDraftScanner(
        fileSystem = fileSystem,
        ioDispatcher = ioDispatcher,
    )
  }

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

  /** 全局共享一个 lease attachment file resolver. 在 player, coil image fetcher 里都需要用这个 */
  @Provides
  @Singleton
  fun provideLeasedAttachmentFileResolver(
      leaseManager: FileLeaseManager,
      @ApplicationDefaultScope appScope: CoroutineScope,
  ): LeasedAttachmentFileResolver {
    return LeasedAttachmentFileResolverImpl(
        leaseManager = leaseManager,
        appScope = appScope,
    )
  }

  @Provides
  @Singleton
  fun provideMediaPlaybackControllerFactory(
      leasedAttachmentFileResolver: LeasedAttachmentFileResolver,
      messageRepository: MessageRepository,
      appUniformPathUriResolver: AppUniformPathUriResolver,
      holderFactory: PlayerStateHolderFactory,
  ): MediaPlaybackController.Factory {

    // instant a local var to avoid singleton
    val messageAttachmentFileWithPlaybackMetaResolver = MessageAttachmentFileResolver { messageId ->
      messageRepository.getAttachmentFileWithPlaybackMeta(
          messageId = messageId,
      )
    }
    return MediaPlaybackController.Factory { onResolveFileFailed ->
      MediaPlaybackControllerImpl(
          leasedAttachmentFileResolver = leasedAttachmentFileResolver,
          uriResolver = appUniformPathUriResolver,
          messageAttachmentFileWithPlaybackMetaResolver =
              messageAttachmentFileWithPlaybackMetaResolver,
          playerStateHolderFactory = holderFactory,
          onResolveFileFailed = onResolveFileFailed,
      )
    }
  }

  /**
   * 为 Coil3 注册 Path 和 messageId 的 fetcher, 从而让 domain -> UI 的数据提供大大简化!
   *
   * 在 Android application 里也会将其赋值给 SingletonImageLoader，保证全局共享这一个 loader.
   */
  @Provides
  @Singleton
  fun provideCoil3ImageLoader(
      @ApplicationContext context: Context,
      leasedAttachmentFileResolver: LeasedAttachmentFileResolver,
      messageRepository: MessageRepository,
      appUniformPathUriResolver: AppUniformPathUriResolver,
  ): ImageLoader {

    val fileWithMimeResolver = MessageAttachmentFileResolver { messageId ->
      messageRepository.getAttachmentFileWithMimeType(
          messageId,
      )
    }

    return ImageLoader.Builder(context)
        .crossfade(true)
        .components {
          add(CoilKeyerOnUniformPath()) // default keyer for UniformPath
          add(CoilFetcherOnUniformPath.Factory(appUniformPathUriResolver))
          add(CoilKeyerOnMessageIdModel()) // default keyer for UniformPath
          add(
              CoilFetcherOnMessageIdModel.Factory(
                  pathUriResolver = appUniformPathUriResolver,
                  leasedFileResolver = leasedAttachmentFileResolver,
                  messageAttachmentFileWithMimeResolver = fileWithMimeResolver,
              ),
          )
        }
        .build()
  }
}
