package top.fseasy.imlog.data.storage.migration

import android.net.Uri
import top.fseasy.imlog.data.commonmain.migration.StorageDataVersionSpec
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.repository.SharedStorageRootStore
import top.fseasy.imlog.data.storage.saf.EnsureUriResult
import top.fseasy.imlog.data.storage.saf.SafDocumentQueries
import top.fseasy.imlog.data.storage.saf.SafTreeUriResolver
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringConstantId
import top.fseasy.imlog.domain.port.storage.DataMigrationStep
import javax.inject.Inject

/**
 * V0 -> V1: 修复旧版 `needsCreateSubDirForRoot` 漏写 `!` 的历史问题。 若当前 Root 目录名不含 appStaticName，则在其中创建
 * `${appStaticName}-storage`， 将 marker 与 `ownerUserId/` 迁入并切换 SharedStorageRootStore。
 */
internal class Migration0To1WrapSharedRoot
@Inject
constructor(
    private val safFileOps: SafMigrationFileOps,
    private val safTreeUriResolver: SafTreeUriResolver,
    private val sharedStorageRootStore: SharedStorageRootStore,
    private val storagePathPolicy: StoragePathPolicy,
    private val resourceProvider: ResourceProvider,
) : StorageDataMigration {

  override val fromVersion: Int = StorageDataVersionSpec.V0_LEGACY
  override val toVersion: Int = StorageDataVersionSpec.V1_ROOT_SUBDIR_WRAPPED

  override suspend fun migrate(
      ownerUserId: UserId,
      activeRootUri: Uri,
      onProgress: (step: DataMigrationStep, completed: Int, total: Int) -> Unit,
  ) {
    onProgress(DataMigrationStep.PreparingTargetRoot, 0, 0)

    val currentDocUri = SafDocumentQueries.toQueryableDocumentUri(activeRootUri)
    val currentName = SafDocumentQueries.queryDisplayName(safFileOps.resolver, currentDocUri)
    val appStaticName = resourceProvider.getConstString(StringConstantId.AppStaticName)

    if (!currentName.isNullOrBlank() && currentName.contains(appStaticName, ignoreCase = true)) {
      return
    }

    val subDirName = "${appStaticName}-storage"
    val subDirUri =
        when (
            val ensured = safTreeUriResolver.ensureDirectoryUri(activeRootUri, listOf(subDirName))
        ) {
          is EnsureUriResult.Success -> ensured.uri
          is EnsureUriResult.Error.PermissionDenied -> throw ensured.cause
          is EnsureUriResult.Error.Unexpected -> throw ensured.cause
        }

    val markerName =
        storagePathPolicy.buildSharedStorageRootMarkerFilePath().fullRelativePath.single()
    safFileOps.moveTopLevelChildIntoDir(
        sourceParentRootUri = activeRootUri,
        targetParentDirUri = subDirUri,
        childName = markerName,
        isDirectory = false,
    )

    safFileOps.moveTopLevelChildIntoDir(
        sourceParentRootUri = activeRootUri,
        targetParentDirUri = subDirUri,
        childName = ownerUserId.value,
        isDirectory = true,
    )

    sharedStorageRootStore.save(uriStr = subDirUri.toUriStr(), verifiedUri = subDirUri)
    safTreeUriResolver.invalidateCache(activeRootUri)
  }
}
