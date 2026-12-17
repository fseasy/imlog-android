package top.fseasy.imlog.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlin.time.Clock

@Module
@InstallIn(SingletonComponent::class)
object DefaultValueModule {
  @Provides fun provideClock(): Clock = Clock.System

  @Provides fun provideOkioFileSystem(): okio.FileSystem = okio.FileSystem.SYSTEM
}
