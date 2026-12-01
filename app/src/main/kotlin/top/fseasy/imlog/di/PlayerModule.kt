package top.fseasy.imlog.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import top.fseasy.imlog.data.commonmain.player.MediaFileLeaseManager
import top.fseasy.imlog.data.commonmain.player.PlayerStateHolderFactory
import top.fseasy.imlog.data.commonmain.player.StagingFileOperator
import top.fseasy.imlog.data.player.ExoMediaPlaybackControllerFactory
import top.fseasy.imlog.data.player.ExoPlayerStateHolder
import top.fseasy.imlog.data.repository.StorageRepositoryImpl
import top.fseasy.imlog.domain.model.FileDeleteResult
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.player.MediaPlaybackController

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayerModule {

  /** ExoMediaPlaybackController.Factory is already singleton */
  @Binds
  abstract fun bindMediaPlaybackControllerFactory(
      impl: ExoMediaPlaybackControllerFactory,
  ): MediaPlaybackController.Factory

  @Binds
  @Singleton
  fun provideMediaFileLeaseManager(
      androidStorage: StorageRepositoryImpl,
  ): MediaFileLeaseManager {
    // 局部 object 实现 StagingFileOperator
    val fileOperator =
        object : StagingFileOperator {
          override suspend fun exists(path: StoragePathModel): Boolean {
            return androidStorage.fileExists(path)
          }

          override suspend fun delete(path: StoragePathModel): Boolean {
            return androidStorage.deleteFile(path) is FileDeleteResult.Success
          }
        }

    return MediaFileLeaseManager(
        fileOperator = fileOperator,
    )
  }

  @Binds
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
}
