package top.fseasy.imlog.domain.usecase.appinit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringConstantId
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.repository.StorageRepository

class InitializeSharedStorageRootUseCase(
    private val resourceProvider: ResourceProvider,
    private val storageRepository: StorageRepository,
    private val metadataInspector: FileMetadataInspector,
    private val prepareSharedStorageLayoutUseCase: PrepareSharedStorageLayoutUseCase,
) {

  suspend operator fun invoke(
      selectedUriStr: UriStr,
  ): InitializeStorageResult {
    val setupResult = setupSharedStorageRoot(selectedUriStr).getOrThrow()
    val layoutResult = prepareSharedStorageLayoutUseCase()
    return InitializeStorageResult(
        rootSetupResult = setupResult,
        markerFilename = layoutResult.markerFilename,
    )
  }

  private suspend fun setupSharedStorageRoot(
      pickedUriStr: UriStr,
  ) = runSuspendCatching {
    withContext(Dispatchers.IO) {
      val pickedDirName = metadataInspector.queryDisplayName(pickedUriStr)

      val subDirs =
          if (pickedDirName.isNullOrBlank() || needsCreateSubDirForRoot(pickedDirName)) {
            listOf(defaultSharedStorageRootDirName)
          } else {
            emptyList()
          }

      val repoSetupResult = storageRepository.setupSharedStorageRoot(pickedUriStr, subDirs)
      SetupStorageRootUseCaseResult(
          pickedDirDisplayName = pickedDirName,
          createdSubDirNames = repoSetupResult.actualSubDirSegments,
      )
    }
  }

  private fun needsCreateSubDirForRoot(selectedDirName: String): Boolean {
    val appStaticName = resourceProvider.getConstString(StringConstantId.AppStaticName)
    return !selectedDirName.contains(appStaticName, ignoreCase = true)
  }

  private val defaultSharedStorageRootDirName =
      "${resourceProvider.getConstString(StringConstantId.AppStaticName)}-storage"
}

/**
 * @param pickedDirDisplayName 为空时表示没查到名字
 * @param createdSubDirNames 为 emptyList 时表示未创建目录
 */
data class SetupStorageRootUseCaseResult(
    val pickedDirDisplayName: String?,
    val createdSubDirNames: List<String>,
)

data class InitializeStorageResult(
    val rootSetupResult: SetupStorageRootUseCaseResult,
    val markerFilename: String?,
)
