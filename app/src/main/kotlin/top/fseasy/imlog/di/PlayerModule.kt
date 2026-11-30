package top.fseasy.imlog.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import top.fseasy.imlog.data.player.ExoMediaPlaybackController
import top.fseasy.imlog.domain.player.MediaPlaybackController
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayerModule {

  @Binds
  @Singleton
  abstract fun bindMediaPlaybackControllerFactory(
    impl: ExoMediaPlaybackController.Factory,
  ): MediaPlaybackController.Factory
}