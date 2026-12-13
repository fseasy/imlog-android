package top.fseasy.imlog.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.storage.FileLeaseManager
import top.fseasy.imlog.data.commonmain.storage.StagingFileOperator
import top.fseasy.imlog.data.storage.AndroidStorageRepository
import top.fseasy.imlog.data.storage.AndroidUniformPathResolver
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver
import top.fseasy.imlog.domain.repository.StorageRepository

@Module
@InstallIn(SingletonComponent::class)
class StorageModule {
  @Provides
  @Singleton
  fun provideFileLeaseManager(
      storageRepository: StorageRepository,
  ): FileLeaseManager {
    // 局部 object 实现 StagingFileOperator
    val fileOperator =
        object : StagingFileOperator {
          /**
           * main-thread safe
           *
           * @throws CancellationException
           */
          override suspend fun exists(path: AppManagedPathModel.Internal): kotlin.Boolean {
            return storageRepository.fileExists(path)
          }

          /**
           * main-thread safe
           *
           * @throws CancellationException
           */
          override suspend fun delete(path: AppManagedPathModel.Internal): Boolean {
            return runSuspendCatching { storageRepository.deleteFile(path) }.getOrDefault(false)
          }
        }

    return FileLeaseManager(fileOperator = fileOperator)
  }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AndroidRepositoryModule {

  @Binds
  abstract fun bindStorageRepository(
      impl: AndroidStorageRepository,
  ): StorageRepository

  @Binds
  abstract fun bindAppUniformPathUriResolver(
      impl: AndroidUniformPathResolver,
  ): AppUniformPathUriResolver
}
