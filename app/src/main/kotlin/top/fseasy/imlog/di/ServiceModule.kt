package top.fseasy.imlog.di

import android.content.Context
import coil3.ImageLoader
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import top.fseasy.imlog.data.commonmain.media.VideoThumbnailExtractor
import top.fseasy.imlog.data.commonmain.service.ThumbnailServiceImpl
import top.fseasy.imlog.data.media.AndroidVideoThumbnailExtractor
import top.fseasy.imlog.data.service.AndroidAudioRemuxService
import top.fseasy.imlog.domain.service.AudioRemuxService
import top.fseasy.imlog.domain.service.ThumbnailService
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ServiceProvideModule {

  @Provides
  @Singleton
  fun providesVideoThumbnailExtractor(
      @ApplicationContext context: Context,
  ): VideoThumbnailExtractor {
    return AndroidVideoThumbnailExtractor(
        context = context,
    )
  }

  /** ThumbnailServiceImpl 在 domain 层，没法用 singleton, 这里加上 */
  @Provides
  @Singleton
  fun provideThumbnailService(
      @ApplicationContext context: Context,
      imageLoader: ImageLoader,
      videoThumbnailExtractor: VideoThumbnailExtractor,
  ): ThumbnailService {
    return ThumbnailServiceImpl(
        platformContext = context,
        globalImageLoader = imageLoader,
        videoExtractor = videoThumbnailExtractor,
    )
  }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceBindModule {

  @Binds abstract fun bindAudioRemuxService(impl: AndroidAudioRemuxService): AudioRemuxService
}
