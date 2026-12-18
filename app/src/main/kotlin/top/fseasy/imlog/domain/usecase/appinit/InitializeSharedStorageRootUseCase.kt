package top.fseasy.imlog.domain.usecase.appinit

import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.policy.StaticNameSpec
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.repository.StorageRepository

/**
 * Initializes the shared storage root directory selected by the user.
 *
 * Checks if the picked directory requires an isolated app sub-directory (e.g. when the picked
 * directory name does not contain the app name), delegates root setup to [StorageRepository], and
 * ensures the storage layout marker file is prepared via [PrepareSharedStorageLayoutUseCase].
 */
class InitializeSharedStorageRootUseCase(
    private val storageRepository: StorageRepository,
    private val metadataInspector: FileMetadataInspector,
    private val prepareSharedStorageLayoutUseCase: PrepareSharedStorageLayoutUseCase,
) {

  suspend operator fun invoke(
      selectedUriStr: UriStr,
  ): InitializeStorageResult {
    val setupResult = setupSharedStorageRoot(selectedUriStr)
    val layoutResult = prepareSharedStorageLayoutUseCase()
    return InitializeStorageResult(
        rootSetupResult = setupResult,
        markerFilename = layoutResult.markerFilename,
    )
  }

  private suspend fun setupSharedStorageRoot(
      pickedUriStr: UriStr,
  ): SetupStorageRootUseCaseResult {
    val pickedDirName = metadataInspector.queryDisplayName(pickedUriStr)

    val subDirs =
        if (isAlreadyGoodRootName(pickedDirName)) {
          emptyList()
        } else {
          listOf(DEFAULT_SHARED_STORAGE_ROOT_DIR_NAME)
        }

    val repoSetupResult = storageRepository.setupSharedStorageRoot(pickedUriStr, subDirs)
    return SetupStorageRootUseCaseResult(
        pickedDirDisplayName = pickedDirName,
        createdSubDirNames = repoSetupResult.actualSubDirSegments,
    )
  }

  companion object {
    /** If true, no need to create a sub dir */
    fun isAlreadyGoodRootName(selectedDirName: String?): Boolean {
      return !selectedDirName.isNullOrBlank() &&
          selectedDirName.contains(StaticNameSpec.APP_NAME, ignoreCase = true)
    }

    const val DEFAULT_SHARED_STORAGE_ROOT_DIR_NAME = "${StaticNameSpec.APP_NAME}-storage"
  }
}

/**
 * @param pickedDirDisplayName Null when the directory display name cannot be retrieved.
 * @param createdSubDirNames Empty list when no sub-directory was created.
 */
data class SetupStorageRootUseCaseResult(
    val pickedDirDisplayName: String?,
    val createdSubDirNames: List<String>,
)

data class InitializeStorageResult(
    val rootSetupResult: SetupStorageRootUseCaseResult,
    val markerFilename: String?,
)
