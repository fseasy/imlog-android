package top.fseasy.imlog.data.storage.migration

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.data.commonmain.migration.StorageDataVersionSpec
import top.fseasy.imlog.data.repository.SharedStorageRootStore
import top.fseasy.imlog.data.storage.saf.SafDocumentQueries
import top.fseasy.imlog.data.storage.saf.SafTreeUriResolver
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.port.BackgroundTaskRunner
import top.fseasy.imlog.domain.port.storage.DataMigrationState
import top.fseasy.imlog.domain.port.storage.DataMigrationStep
import top.fseasy.imlog.domain.port.storage.StorageDataMigrationRunner
import top.fseasy.imlog.domain.repository.UserRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class AndroidStorageDataMigrationRunner
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val backgroundTaskRunner: BackgroundTaskRunner,
    private val userRepository: UserRepository,
    private val sharedStorageRootStore: SharedStorageRootStore,
    private val safTreeUriResolver: SafTreeUriResolver,
    private val migrationsByFromVersion: StorageDataMigrationRegistry,
) : StorageDataMigrationRunner {

  private val _state = MutableStateFlow<DataMigrationState>(DataMigrationState.Idle)
  override val state: StateFlow<DataMigrationState> = _state.asStateFlow()

  override suspend fun startIfNeeded(userId: UserId) {
    if (_state.value is DataMigrationState.Running) return
    _state.value = DataMigrationState.Running(DataMigrationStep.CheckingEnvironment)
    backgroundTaskRunner.scheduleDataMigration(userId, forceReplace = false)
  }

  override suspend fun retry(userId: UserId) {
    if (_state.value is DataMigrationState.Running) return
    _state.value = DataMigrationState.Running(DataMigrationStep.CheckingEnvironment)
    backgroundTaskRunner.scheduleDataMigration(userId, forceReplace = true)
  }

  suspend fun executeInWorker(
      userId: UserId,
      onProgress: (DataMigrationStep, Int, Int) -> Unit,
  ): Result<Unit> =
      withContext(Dispatchers.IO) {
        try {
          _state.value = DataMigrationState.Running(DataMigrationStep.CheckingEnvironment)
          onProgress(DataMigrationStep.CheckingEnvironment, 0, 0)

          var currentVersion =
              userRepository.getDataMigrationVersion(userId)
                  ?: StorageDataVersionSpec.CURRENT_VERSION

          while (currentVersion < StorageDataVersionSpec.CURRENT_VERSION) {
            val migration =
                migrationsByFromVersion[currentVersion]
                    ?: error("Missing StorageDataMigration from version $currentVersion")

            val activeRootUri = ensureValidRootOrThrow()

            migration.migrate(
                ownerUserId = userId,
                activeRootUri = activeRootUri,
                onProgress = { step, done, total ->
                  _state.value = DataMigrationState.Running(step, done, total)
                  onProgress(step, done, total)
                },
            )

            // 每跑完一级立刻推进并持久化版本号，强杀后自动从下一级接力
            userRepository.updateDataMigrationVersion(userId, migration.toVersion)
            currentVersion = migration.toVersion
          }

          _state.value = DataMigrationState.Completed
          Result.success(Unit)
        } catch (e: SecurityException) {
          Timber.w(e, "SAF permission lost during migration, clearing root uri")
          clearRootUriSafely()
          _state.value = DataMigrationState.Failed(e.message)
          Result.failure(e)
        } catch (e: StorageException.RootUnavailable) {
          Timber.w(e, "Shared root unavailable during migration, clearing root uri")
          clearRootUriSafely()
          _state.value = DataMigrationState.Failed(e.message)
          Result.failure(e)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.e(e, "Storage data migration failed")
          _state.value = DataMigrationState.Failed(e.message)
          Result.failure(e)
        }
      }

  private suspend fun ensureValidRootOrThrow(): Uri {
    val rootUri =
        sharedStorageRootStore.get()
            ?: throw StorageException.RootUnavailable("Shared storage root URI is null")
    val docUri = SafDocumentQueries.toQueryableDocumentUri(rootUri)
    if (!SafDocumentQueries.checkAccessibleOrThrow(context.contentResolver, docUri)) {
      throw StorageException.RootUnavailable("Shared storage root is inaccessible: $rootUri")
    }
    return rootUri
  }

  private suspend fun clearRootUriSafely() {
    runCatching {
      val oldUri = runCatching { sharedStorageRootStore.get() }.getOrNull()
      sharedStorageRootStore.save(uriStr = null, verifiedUri = null)
      if (oldUri != null) safTreeUriResolver.invalidateCache(oldUri)
    }
  }
}
