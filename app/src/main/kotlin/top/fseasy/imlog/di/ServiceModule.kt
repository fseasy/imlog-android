package top.fseasy.imlog.di

import android.content.Context
import coil3.ImageLoader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import top.fseasy.imlog.data.commonmain.media.VideoThumbnailExtractor
import top.fseasy.imlog.data.commonmain.service.ThumbnailServiceImpl
import top.fseasy.imlog.domain.service.ThumbnailService

@Module
@InstallIn(SingletonComponent::class)
class ServiceProvideModule {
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
