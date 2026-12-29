package top.fseasy.imlog.data.storage.migration

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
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

  override fun startIfNeeded(userId: UserId): Flow<DataMigrationState> =
      migrationStates(
          isCurrent = {
            (userRepository.getDataMigrationVersion(userId) ?: StorageDataVersionSpec.CURRENT_VERSION) >=
                StorageDataVersionSpec.CURRENT_VERSION
          },
          schedule = { backgroundTaskRunner.scheduleDataMigration(userId) },
      )

  suspend fun executeInWorker(
      userId: UserId,
      onProgress: (DataMigrationStep, Int, Int) -> Unit,
  ): Result<Unit> =
      withContext(Dispatchers.IO) {
        try {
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
                  onProgress(step, done, total)
                },
            )

            // 每跑完一级立刻推进并持久化版本号，强杀后自动从下一级接力
            // REVIEW-IGNORE(R09): 仅 V0 → V1 → V2 开发数据允许部分文件失败后推进版本，新迁移不适用。
            // REVIEW-IGNORE(R05): 现有 SQL 仅递增版本，已达到或超过目标时零行符合预期。
            // 若初始化记录缺失则需另查，零行本身不能证明版本已达标。
            userRepository.updateDataMigrationVersion(userId, migration.toVersion)
            currentVersion = migration.toVersion
          }

          Result.success(Unit)
        } catch (e: SecurityException) {
          KermitLoggers.storage.w(e) { "SAF permission lost during migration, clearing root uri" }
          clearRootUriSafely()
          Result.failure(e)
        } catch (e: StorageException.RootUnavailable) {
          KermitLoggers.storage.w(e) {
            "Shared root unavailable during migration, clearing root uri"
          }
          clearRootUriSafely()
          Result.failure(e)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          KermitLoggers.storage.e(e) { "Storage data migration failed" }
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
