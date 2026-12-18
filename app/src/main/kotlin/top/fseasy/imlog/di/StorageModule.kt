package top.fseasy.imlog.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.storage.FileLeaseManager
import top.fseasy.imlog.data.commonmain.storage.StagingFileOperator
import top.fseasy.imlog.data.commonmain.storage.TempFileCleaner
import top.fseasy.imlog.data.storage.AndroidFileMetadataInspector
import top.fseasy.imlog.data.storage.AndroidSharedMediaIndexingGuard
import top.fseasy.imlog.data.storage.AndroidStorageRepository
import top.fseasy.imlog.data.storage.AndroidUniformPathResolver
import top.fseasy.imlog.data.storage.migration.AndroidStorageDataMigrationRunner
import top.fseasy.imlog.data.storage.migration.Migration0To1WrapSharedRoot
import top.fseasy.imlog.data.storage.migration.Migration1To2FlattenStorageLayout
import top.fseasy.imlog.data.storage.migration.StorageDataMigration
import top.fseasy.imlog.data.storage.migration.StorageDataMigrationRegistry
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.port.storage.SharedMediaIndexingGuard
import top.fseasy.imlog.domain.port.storage.StorageDataMigrationRunner
import top.fseasy.imlog.domain.repository.StorageRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageProvideModule {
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

  @Provides // 注意：不加 @Singleton，每次注入都是全新实例
  fun provideTempFileCleaner(
      storageRepository: StorageRepository,
      @ApplicationIoScope applicationIoScope: CoroutineScope,
  ): TempFileCleaner = TempFileCleaner(storageRepository, applicationIoScope)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StorageBindsModule {

  @Binds
  abstract fun bindStorageRepository(
      impl: AndroidStorageRepository,
  ): StorageRepository

  @Binds
  abstract fun bindAppUniformPathUriResolver(
      impl: AndroidUniformPathResolver,
  ): AppUniformPathUriResolver

  @Binds
  abstract fun bindFileMetadataInspector(impl: AndroidFileMetadataInspector): FileMetadataInspector

  @Binds
  abstract fun bindSharedMediaIndexingGuard(
      impl: AndroidSharedMediaIndexingGuard,
  ): SharedMediaIndexingGuard
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class StorageDataMigrationModule {

  @Binds
  abstract fun bindStorageDataMigrationRunner(
      impl: AndroidStorageDataMigrationRunner,
  ): StorageDataMigrationRunner

  @Binds
  @IntoSet
  abstract fun bindMigration0To1(impl: Migration0To1WrapSharedRoot): StorageDataMigration

  @Binds
  @IntoSet
  abstract fun bindMigration1To2(impl: Migration1To2FlattenStorageLayout): StorageDataMigration

  companion object {
    @Provides
    @Singleton
    fun provideStorageDataMigrationRegistry(
        migrations: Set<@JvmSuppressWildcards StorageDataMigration>,
    ): StorageDataMigrationRegistry = StorageDataMigrationRegistry(migrations)
  }
}
